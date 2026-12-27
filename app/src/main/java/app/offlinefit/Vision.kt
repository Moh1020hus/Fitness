package app.offlinefit

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import app.offlinefit.core.Food
import app.offlinefit.core.LabelParser
import app.offlinefit.core.LabelResult
import app.offlinefit.core.OcrWord
import app.offlinefit.core.ProductList
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Loads a photo upright, no larger than [maxSide]. */
fun loadPhoto(context: Context, uri: Uri, maxSide: Int): Bitmap {
    val cr = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val raw = cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        ?: error("not an image")
    val degrees = cr.openInputStream(uri)!!.use { ExifInterface(it).rotationDegrees }
    return raw.upright(degrees, maxSide)
}

fun Bitmap.upright(degrees: Int, maxSide: Int): Bitmap {
    val scale = minOf(1f, maxSide.toFloat() / maxOf(width, height))
    if (degrees == 0 && scale == 1f) return this
    return Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postScale(scale, scale); postRotate(degrees.toFloat()) }, true)
}

/** The models inside the APK, opened once and used in place without copying them out. */
private object Models {
    val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    fun map(context: Context, name: String): ByteBuffer = context.assets.openFd(name).use { fd ->
        fd.createInputStream().use { it.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength) }
    }

    fun open(context: Context, name: String): OrtSession =
        env.createSession(map(context, name), OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
            addConfigEntry("session.intra_op.allow_spinning", "0") // waiting threads sleep, which leaves room for the camera
        })
}

/** Runs a model that takes one picture-shaped tensor and gives one back. */
private fun OrtSession.run(input: FloatBuffer, vararg shape: Long, output: String? = null): Pair<FloatArray, LongArray> =
    OnnxTensor.createTensor(Models.env, input, shape).use { tensor ->
        run(mapOf(inputNames.first() to tensor), setOf(output ?: outputNames.first())).use { result ->
            val t = result[0] as OnnxTensor
            val buffer = t.floatBuffer
            FloatArray(buffer.remaining()).also { buffer.get(it) } to t.info.shape
        }
    }

/** Colour planes one after the other, scaled as (value / 255 - mean) / std. */
private fun Bitmap.planes(mean: FloatArray, std: FloatArray, blueFirst: Boolean): FloatBuffer {
    val px = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    val out = ByteBuffer.allocateDirect(px.size * 3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    for (c in 0..2) {
        val shift = if (blueFirst) c * 8 else 16 - c * 8
        for (p in px) out.put(((p shr shift and 0xff) / 255f - mean[c]) / std[c])
    }
    out.rewind()
    return out
}

/** Finds the barcode of a package. The model is part of the app. */
object BarcodeReader {
    private val scanner by lazy {
        BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E).build())
    }

    /** The product number, when its check digit is right. */
    suspend fun read(image: InputImage): String? = suspendCancellableCoroutine { cont ->
        scanner.process(image).addOnSuccessListener { l -> cont.resume(l.firstNotNullOfOrNull { b -> (b.upcE() ?: b.rawValue)?.takeIf { ProductList.valid(it) } }) }.addOnFailureListener { cont.resumeWithException(it) }
    }

    /** Short American codes leave out zeros. The full number is what product lists use. */
    private fun Barcode.upcE(): String? {
        val c = rawValue?.takeIf { format == Barcode.FORMAT_UPC_E && it.length == 8 && it.all(Char::isDigit) } ?: return null
        val d = c.substring(1, 7)
        val body = when (val last = d[5]) { '0', '1', '2' -> "${d.substring(0, 2)}${last}0000${d.substring(2, 5)}"; '3' -> "${d.substring(0, 3)}00000${d.substring(3, 5)}"; '4' -> "${d.substring(0, 4)}00000${d[4]}"; else -> "${d.substring(0, 5)}0000$last" }
        return "${c[0]}$body${c[7]}"
    }
}

object LabelReader {
    private val latin by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** Fast reading for live camera frames: Latin letters only. */
    suspend fun quick(image: InputImage): LabelResult = parse(recognise(image))

    /**
     * Careful reading of one photo. Tries the photo as it is and, when the numbers do not come out complete,
     * looks for Arabic print as well.
     */
    suspend fun read(context: Context, photo: Bitmap): LabelResult = withContext(Dispatchers.Default) {
        val text = recognise(InputImage.fromBitmap(photo, 0))
        val plain = parse(text)
        if (plain.solid) return@withContext plain
        val arabic = LabelParser.parse(ArabicReader.words(context, photo, words(text)))
        if (rank(arabic) < rank(plain)) arabic else plain
    }

    private fun rank(r: LabelResult) = (if (r.found) 0 else 100) + r.missing.size * 10 + r.warnings.size

    private suspend fun recognise(image: InputImage): Text = suspendCancellableCoroutine { cont ->
        latin.process(image).addOnSuccessListener { cont.resume(it) }.addOnFailureListener { cont.resumeWithException(it) }
    }

    private fun words(text: Text) = text.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { e ->
        e.boundingBox?.let { OcrWord(e.text, it.left.toDouble(), it.top.toDouble(), it.right.toDouble(), it.bottom.toDouble()) }
    }

    private fun parse(text: Text): LabelResult {
        val tilt = text.textBlocks.flatMap { it.lines }.filter { it.text.length > 5 }.map { it.angle.toDouble() }.sorted()
        return LabelParser.parse(words(text), if (tilt.isEmpty()) 0.0 else tilt[tilt.size / 2])
    }
}

/**
 * Reads Arabic print with two small PaddleOCR models (Apache-2.0). One finds lines of text, the other reads a line.
 * It is weak at Western digits, so those come from the Latin reader.
 */
object ArabicReader {
    private var finder: OrtSession? = null
    private var reader: OrtSession? = null
    private var letters = emptyList<String>()
    private val lock = Mutex()

    private class Line(val cx: Double, val cy: Double, val w: Double, val h: Double, val angle: Double)

    suspend fun words(context: Context, photo: Bitmap, latin: List<OcrWord>): List<OcrWord> = lock.withLock {
        if (finder == null) {
            letters = listOf("") + context.assets.open("arabic_chars.txt").bufferedReader().readLines() + " "
            finder = Models.open(context, "text_find.onnx")
            reader = Models.open(context, "arabic_read.onnx")
        }
        val numbers = latin.filter { w -> w.text.any { it in '0'..'9' } }.toMutableList()
        val lines = find(photo).map { line ->
            val inside = numbers.filter { kotlin.math.abs(it.cy - line.cy) < line.h * 0.6 && kotlin.math.abs(it.cx - line.cx) < line.w * 0.5 }
            numbers -= inside.toSet()
            val text = mergeNumbers(logicalOrder(read(photo, line)), inside.sortedByDescending { it.cx }.map { it.text })
            OcrWord(text, line.cx - line.w / 2, line.cy - line.h / 2, line.cx + line.w / 2, line.cy + line.h / 2)
        }
        lines + numbers
    }

    private fun find(photo: Bitmap): List<Line> {
        val r = minOf(1.0, 1280.0 / maxOf(photo.width, photo.height))
        val w = maxOf(32, (photo.width * r / 32).roundToInt() * 32)
        val h = maxOf(32, (photo.height * r / 32).roundToInt() * 32)
        val input = Bitmap.createScaledBitmap(photo, w, h, true)
            .planes(floatArrayOf(0.485f, 0.456f, 0.406f), floatArrayOf(0.229f, 0.224f, 0.225f), blueFirst = true)
        val (map, _) = finder!!.run(input, 1, 3, h.toLong(), w.toLong())
        val seen = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val lines = mutableListOf<Line>()
        for (start in map.indices) {
            if (seen[start] || map[start] <= 0.3f) continue
            // Collect the connected spot, then fit a turned rectangle around it.
            var head = 0
            var tail = 0
            queue[tail++] = start
            seen[start] = true
            var sum = 0.0; var sx = 0.0; var sy = 0.0
            while (head < tail) {
                val at = queue[head++]
                val x = at % w
                val y = at / w
                sum += map[at]; sx += x; sy += y
                fun visit(n: Int) { if (!seen[n] && map[n] > 0.3f) { seen[n] = true; queue[tail++] = n } }
                if (x > 0) visit(at - 1)
                if (x < w - 1) visit(at + 1)
                if (y > 0) visit(at - w)
                if (y < h - 1) visit(at + w)
            }
            if (tail < 30 || sum / tail < 0.6) continue
            val mx = sx / tail
            val my = sy / tail
            var xx = 0.0; var yy = 0.0; var xy = 0.0
            for (i in 0 until tail) { val dx = queue[i] % w - mx; val dy = queue[i] / w - my; xx += dx * dx; yy += dy * dy; xy += dx * dy }
            val angle = atan2(2 * xy, xx - yy) / 2
            val c = cos(angle); val s = sin(angle)
            var u0 = 1e9; var u1 = -1e9; var v0 = 1e9; var v1 = -1e9
            for (i in 0 until tail) {
                val dx = queue[i] % w - mx; val dy = queue[i] / w - my
                val u = dx * c + dy * s; val v = dy * c - dx * s
                if (u < u0) u0 = u; if (u > u1) u1 = u; if (v < v0) v0 = v; if (v > v1) v1 = v
            }
            val lw = u1 - u0; val lh = v1 - v0
            // The model marks the core of each line, so grow the box back to the full letters.
            val grow = 1.5 * lw * lh / (2 * (lw + lh) + 1e-6)
            val cu = (u0 + u1) / 2; val cv = (v0 + v1) / 2
            val kx = photo.width.toDouble() / w; val ky = photo.height.toDouble() / h
            lines += Line((mx + cu * c - cv * s) * kx, (my + cu * s + cv * c) * ky, (lw + 2 * grow) * kx, (lh + 2 * grow) * ky, angle)
        }
        return lines.sortedByDescending { it.w * it.h }.take(60)
    }

    private fun read(photo: Bitmap, l: Line): String {
        val w = (48 * l.w / l.h).toInt().coerceIn(16, 1600)
        val scale = (48 / l.h).toFloat()
        val strip = Bitmap.createBitmap(w, 48, Bitmap.Config.ARGB_8888)
        Canvas(strip).drawBitmap(photo, Matrix().apply {
            postTranslate(-l.cx.toFloat(), -l.cy.toFloat())
            postRotate(Math.toDegrees(-l.angle).toFloat())
            postScale(scale, scale)
            postTranslate(w / 2f, 24f)
        }, Paint(Paint.FILTER_BITMAP_FLAG))
        val (p, shape) = reader!!.run(strip.planes(HALF, HALF, blueFirst = true), 1, 3, 48, w.toLong())
        val classes = shape[2].toInt()
        val out = StringBuilder()
        var last = 0
        for (step in 0 until shape[1].toInt()) {
            var best = 0
            for (k in 1 until classes) if (p[step * classes + k] > p[step * classes + best]) best = k
            if (best != 0 && best != last) out.append(letters[best])
            last = best
        }
        return out.toString()
    }

    private val HALF = floatArrayOf(0.5f, 0.5f, 0.5f)

    /** The model returns letters from left to right as printed. Arabic is read the other way, but numbers are not. */
    internal fun logicalOrder(printed: String): String =
        printed.reversed().replace(Regex("[0-9٠-٩A-Za-z.,٫،%/]*[0-9٠-٩A-Za-z][0-9٠-٩A-Za-z.,٫،%/]*")) { it.value.reversed().replace('،', '.') }.trim()

    private val unit = Regex("غ|جم|غم|ج(?=\\s|$)|مل|مجم|ملجم|كيلو|سعر|كالوري")

    internal fun mergeNumbers(text: String, numbers: List<String>): String {
        if (numbers.isEmpty() || text.any { it in '٠'..'٩' }) return text
        val bare = text.replace(Regex("[0-9][0-9.,]*"), " ").replace(Regex("\\s+"), " ").trim()
        val n = " " + numbers.joinToString(" ") + " "
        val at = unit.find(bare)?.range?.first
        return (if (at == null) "$n$bare" else bare.substring(0, at) + n + bare.substring(at)).trim().replace(Regex("\\s+"), " ")
    }
}

/** What the photo model thinks a picture shows. */
data class Sighting(val foods: List<Pair<Food, Float>>) {
    /** The first guess stands out clearly. */
    val sure get() = foods.isNotEmpty() && foods[0].second > 0.35f
}

/**
 * Names the food in a photo with the image half of SigLIP 2 (Apache-2.0). Each food of the catalogue has a vector made
 * from its name by tools/build_food_model.py; the photo gets one too, and the closest names win.
 * It cannot see weight, so the user picks the portion.
 */
class FoodRecognizer(private val context: Context, private val catalogue: List<Food>) {
    private val lock = Mutex()
    private var session: OrtSession? = null
    private val vectors: FloatArray by lazy {
        val b = Models.map(context, "food_vectors.bin").order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        FloatArray(b.remaining()).also { b.get(it) }
    }

    suspend fun warmUp() = withContext(Dispatchers.Default) { lock.withLock { open() } }
    private fun open() = session ?: Models.open(context, "food_image.onnx").also { session = it }

    suspend fun recognise(photo: Bitmap): Sighting = withContext(Dispatchers.Default) {
        lock.withLock {
            val model = open()
            // The whole photo and its middle, because food usually sits in the centre.
            val cw = photo.width * 3 / 4
            val ch = photo.height * 3 / 4
            val middle = Bitmap.createBitmap(photo, (photo.width - cw) / 2, (photo.height - ch) / 2, cw, ch)
            val sum = FloatArray(SIZE)
            for (view in listOf(photo, middle)) {
                val half = floatArrayOf(0.5f, 0.5f, 0.5f)
                val input = view.shrink(224, 224).planes(half, half, blueFirst = false)
                val (v, _) = model.run(input, 1, 3, 224, 224, output = "pooler_output")
                val length = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
                for (i in sum.indices) sum[i] += v[i] / length / 2
            }
            val scores = FloatArray(vectors.size / SIZE) { row -> var s = 0f; for (i in 0 until SIZE) s += sum[i] * vectors[row * SIZE + i]; s }
            val order = catalogue.indices.sortedByDescending { scores[it] }
            val notFood = (catalogue.size until scores.size).maxOf { scores[it] }
            if (notFood > scores[order[0]] + 0.02f) return@withLock Sighting(emptyList())
            val top = scores[order[0]]
            val total = scores.sumOf { exp((it - top) * 100.0) }
            Sighting(order.take(8).map { catalogue[it] to (exp((scores[it] - top) * 100.0) / total).toFloat() })
        }
    }

    private companion object { const val SIZE = 768 }
}

/** Halves the picture until it is near the wanted size. A single big step would skip most of the pixels. */
private fun Bitmap.shrink(w: Int, h: Int): Bitmap {
    var b = this
    while (b.width >= w * 2 && b.height >= h * 2) b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
    return Bitmap.createScaledBitmap(b, w, h, true)
}
