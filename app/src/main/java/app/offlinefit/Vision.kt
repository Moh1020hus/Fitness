package app.offlinefit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import app.offlinefit.core.LabelParser
import app.offlinefit.core.LabelResult
import app.offlinefit.core.OcrWord
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
    val scale = minOf(1f, maxSide.toFloat() / maxOf(raw.width, raw.height))
    val m = Matrix().apply { postScale(scale, scale); postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
}

object LabelReader {
    suspend fun read(photo: Bitmap): LabelResult = suspendCancellableCoroutine { cont ->
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        client.process(InputImage.fromBitmap(photo, 0))
            .addOnSuccessListener { text ->
                val lines = text.textBlocks.flatMap { it.lines }
                val words = lines.flatMap { it.elements }.mapNotNull { e ->
                    e.boundingBox?.let { OcrWord(e.text, it.left.toDouble(), it.top.toDouble(), it.right.toDouble(), it.bottom.toDouble()) }
                }
                val tilt = lines.filter { it.text.length > 5 }.map { it.angle.toDouble() }.sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 2] }
                cont.resume(LabelParser.parse(words, tilt))
            }
            .addOnFailureListener { cont.resumeWithException(it) }
            .addOnCompleteListener { client.close() }
    }
}

/** A dish the photo model knows, linked to the built-in food list. */
data class Dish(val name: String, val foodId: String?, val grams: Double)
data class Guess(val dish: Dish, val confidence: Float)

/** Names the dish in a photo with a model stored in the app. It cannot see weight, so the user picks the portion. */
class DishRecognizer(private val context: Context) {
    private val dishes: List<Dish> by lazy {
        context.assets.open("dishes.tsv").bufferedReader().readLines().filter { it.isNotEmpty() }.map { l ->
            val c = l.split('\t')
            Dish(c[0], c.getOrNull(1)?.ifEmpty { null }, c.getOrNull(2)?.toDoubleOrNull() ?: 250.0)
        }
    }
    private val interpreter: Interpreter by lazy {
        val model = context.assets.openFd("food.tflite").use { fd ->
            fd.createInputStream().channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
        }
        Interpreter(model, Interpreter.Options().setNumThreads(4))
    }

    suspend fun recognise(photo: Bitmap): List<Guess> = withContext(Dispatchers.Default) {
        synchronized(this@DishRecognizer) {
            val size = interpreter.getInputTensor(0).shape()[1]
            // The whole photo and its middle: food usually sits in the centre, plates often fill the frame.
            val side = minOf(photo.width, photo.height)
            val scores = FloatArray(dishes.size)
            for (part in listOf(side, side * 3 / 4)) {
                val crop = Bitmap.createBitmap(photo, (photo.width - part) / 2, (photo.height - part) / 2, part, part)
                run(crop, size).forEachIndexed { i, v -> scores[i] += v / 2 }
            }
            // Dishes that share nutrition values count as one answer.
            scores.indices.filter { dishes[it].name.isNotEmpty() }
                .groupBy { dishes[it].foodId ?: dishes[it].name }.values
                .map { same -> Guess(dishes[same.maxBy { scores[it] }], same.sumOf { scores[it].toDouble() }.toFloat()) }
                .sortedByDescending { it.confidence }.take(6).filter { it.confidence > 0.01f }
        }
    }

    private fun run(crop: Bitmap, size: Int): FloatArray {
        val small = Bitmap.createScaledBitmap(crop, size, size, true)
        val px = IntArray(size * size).also { small.getPixels(it, 0, size, 0, 0, size, size) }
        val input = ByteBuffer.allocateDirect(size * size * 3).order(ByteOrder.nativeOrder())
        for (p in px) { input.put((p shr 16).toByte()); input.put((p shr 8).toByte()); input.put(p.toByte()) }
        input.rewind()
        val out = Array(1) { ByteArray(dishes.size) }
        interpreter.run(input, out)
        return FloatArray(dishes.size) { (out[0][it].toInt() and 0xff) / 256f }
    }
}
