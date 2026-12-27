package app.offlinefit

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.util.Size
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.offlinefit.core.*
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.*
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** What the live label reader has seen so far, for the hints on screen. */
data class LiveLabel(val kcal: Boolean = false, val protein: Boolean = false, val carbs: Boolean = false, val fat: Boolean = false)

/** Reads camera frames until two of them agree. One frame alone can hold a misread digit. */
class LabelWatcher(private val onProgress: (LiveLabel) -> Unit, private val onFound: (LabelResult) -> Unit) {
    private var last: LabelResult? = null
    private var done = false

    fun offer(r: LabelResult) {
        if (done) return
        val n = r.per100 ?: r.perServing
        onProgress(if (n == null) LiveLabel() else LiveLabel(n.kcal > 0, t("protein", "البروتين") !in r.missing, t("carbs", "الكربوهيدرات") !in r.missing, t("fat", "الدهون") !in r.missing))
        if (!r.solid) return
        val before = last
        last = r
        if (before != null && same(before, r)) { done = true; onFound(r) }
    }

    fun restart() { last = null; done = false }

    private fun same(a: LabelResult, b: LabelResult): Boolean {
        val x = a.normalisedPer100() ?: a.perServing ?: return false
        val y = b.normalisedPer100() ?: b.perServing ?: return false
        fun near(p: Double, q: Double) = kotlin.math.abs(p - q) < 0.15 + 0.01 * p
        return near(x.kcal, y.kcal) && near(x.protein, y.protein) && near(x.carbs, y.carbs) && near(x.fat, y.fat)
    }
}

/** Takes a barcode only after two frames read the same number. */
class BarcodeWatcher(private val onFound: (String) -> Unit) {
    private var last: String? = null
    private var done = false
    fun offer(code: String?) {
        if (done || code == null) return
        if (code == last) { done = true; onFound(code) } else last = code
    }
    fun restart() { last = null; done = false }
}

internal sealed interface Outcome {
    /** [food] is null when the product is not on the list. */
    data class Pack(val code: String, val food: Food?, val grams: Double) : Outcome
    data class Foods(val photo: Bitmap, val seen: Sighting) : Outcome
    data class Label(val result: LabelResult) : Outcome
    data class Problem(val title: String, val text: String) : Outcome
}

@Composable
fun ScanScreen(vm: FitViewModel, s: Screen.Scan) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    fun allowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(allowed()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    LaunchedEffect(Unit) { if (!granted && !asked) permission.launch(Manifest.permission.CAMERA) }
    // The user may switch the permission on in the phone's settings and come back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = allowed() }
    LaunchedEffect(s.mode) { if (s.mode == ScanMode.FOOD) runCatching { vm.recognizer.warmUp() } }

    var busy by remember { mutableStateOf(false) }
    var still by remember { mutableStateOf<Bitmap?>(null) }
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var live by remember { mutableStateOf(LiveLabel()) }
    var torch by remember { mutableStateOf(false) }
    var broken by remember { mutableStateOf<String?>(null) }
    val camera = remember { CameraHandle() }
    // A package that is not on the list: its number is kept while the user goes on to the nutrition table.
    var unknown by rememberSaveable { mutableStateOf<String?>(null) }
    // What the user saved or corrected for this package counts more than the list.
    suspend fun lookUp(code: String): Outcome.Pack {
        val mine = vm.data.history.firstOrNull { it.food.id == ProductList.idOf(code) }
        val food = mine?.food ?: withContext(Dispatchers.IO) { vm.products.find(code) }
        return Outcome.Pack(code, food, mine?.grams ?: food?.let(::usual) ?: 100.0)
    }
    val barcodes = remember { BarcodeWatcher { code -> haptic.performHapticFeedback(HapticFeedbackType.LongPress); still = camera.view?.bitmap; scope.launch { outcome = lookUp(code) } } }
    val watcher = remember { LabelWatcher({ live = it }) { r -> haptic.performHapticFeedback(HapticFeedbackType.LongPress); still = camera.view?.bitmap; outcome = Outcome.Label(r) } }

    suspend fun analyse(photo: Bitmap) {
        still = photo
        outcome = try {
            if (s.mode == ScanMode.FOOD) {
                val seen = vm.recognizer.recognise(photo)
                // Someone may photograph the label without switching over, so an unknown picture is also tried as one.
                val label = if (seen.foods.isEmpty()) LabelReader.read(context, photo) else null
                if (label != null && label.found) Outcome.Label(label)
                else if (seen.foods.isEmpty()) Outcome.Problem(t("No food found", "لم يُعثر على طعام"), t("Get closer so the food fills the picture, and make sure there is light.", "اقترب حتى يملأ الطعام الصورة وتأكد من وجود إضاءة."))
                else Outcome.Foods(photo, seen)
            } else {
                val code = if (unknown == null) runCatching { BarcodeReader.read(InputImage.fromBitmap(photo, 0)) }.getOrNull() else null
                val r = if (code == null) LabelReader.read(context, photo) else null
                if (code != null) lookUp(code)
                else if (r!!.found) Outcome.Label(r)
                else Outcome.Problem(t("The table could not be read", "تعذرت قراءة الجدول"), t("Hold the phone straight above the nutrition table, close enough that it fills the frame. Smooth out curved packs and avoid glare.", "أمسك الهاتف مباشرة فوق جدول القيم الغذائية وقريبًا بحيث يملأ الإطار. افرد العبوات المنحنية وتجنب الانعكاس."))
            }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            Outcome.Problem(t("Something went wrong", "حدث خطأ"), t("The picture could not be analysed on this phone. Please send this line to get it fixed: ", "تعذر تحليل الصورة على هذا الهاتف. أرسل هذا السطر لإصلاح المشكلة: ") + "${e.javaClass.simpleName}: ${e.message?.take(160)}")
        }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    fun work(photo: suspend () -> Bitmap) = scope.launch {
        if (busy) return@launch
        busy = true
        try { analyse(photo()) } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            outcome = Outcome.Problem(t("No picture", "لا توجد صورة"), t("The camera gave no picture. Try again, or choose one from your photos. ", "لم تُرجع الكاميرا صورة. حاول مجددًا أو اختر صورة من صورك. ") + "(${e.javaClass.simpleName}: ${e.message?.take(120)})")
        } finally { busy = false }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? -> if (uri != null) work { withContext(Dispatchers.IO) { loadPhoto(context, uri, 2400) } } }
    fun again() { outcome = null; still = null; live = LiveLabel(); watcher.restart(); barcodes.restart() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            CameraView(camera, s.mode, { torch = false; broken = it }) { r, code -> if (outcome == null && !busy && still == null) { if (unknown == null && code != null) barcodes.offer(code) else watcher.offer(r) } }
            LaunchedEffect(torch) { camera.control?.enableTorch(torch) }
        }
        still?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (granted && still == null) Frame(s.mode)

        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), Arrangement.SpaceBetween) {
            RoundButton(Icons.Rounded.Close, t("Close", "إغلاق"), tint = Color.White, back = Color(0x99000000), size = 40.dp) { vm.back() }
            if (granted && camera.hasTorch) RoundButton(if (torch) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, t("Light", "الضوء"), tint = if (torch) Color(0xFFFDD663) else Color.White, back = Color(0x99000000), size = 40.dp) { torch = !torch }
        }

        if (!granted || broken != null) Column(Modifier.align(Alignment.Center).padding(32.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.CameraAlt, null, Modifier.size(52.dp), tint = Color.White)
            Text(if (!granted) t("The app needs your camera", "يحتاج التطبيق إلى الكاميرا") else t("The camera did not start", "لم تعمل الكاميرا"), style = Type.title, color = Color.White, textAlign = TextAlign.Center)
            Text(
                if (!granted) t("Pictures are analysed on this phone and never leave it.", "تُحلَّل الصور على هذا الهاتف ولا تغادره أبدًا.")
                else t("Close other apps that use the camera and try again. ", "أغلق التطبيقات الأخرى التي تستخدم الكاميرا وحاول مجددًا. ") + "(${broken})",
                style = Type.sub, color = Color(0xFFD0D0D5), textAlign = TextAlign.Center,
            )
            if (!granted) MainButton(if (asked) t("Open phone settings", "فتح إعدادات الهاتف") else t("Allow camera", "السماح بالكاميرا")) {
                if (asked) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) else permission.launch(Manifest.permission.CAMERA)
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x8C000000)).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            AnimatedVisibility(s.mode == ScanMode.PACK && granted && !busy && outcome == null, enter = fadeIn(), exit = fadeOut()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(t("Calories", "سعرات") to live.kcal, t("Protein", "بروتين") to live.protein, t("Carbs", "كارب") to live.carbs, t("Fat", "دهون") to live.fat).forEach { (label, ok) ->
                        Row(Modifier.clip(CircleShape).background(if (ok) Color(0xFF65D9B2) else Color(0x40FFFFFF)).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (ok) Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = Color.Black)
                            Text(label, style = Type.note.copy(fontWeight = FontWeight.SemiBold), color = if (ok) Color.Black else Color.White)
                        }
                    }
                }
            }
            Text(
                if (busy) t("Looking at the picture", "جارٍ تحليل الصورة") else if (s.mode == ScanMode.FOOD) t("Fill the frame with the food and press the button", "املأ الإطار بالطعام واضغط الزر")
                else if (unknown != null) t("Now hold over the nutrition table of the same package", "وجّه الكاميرا الآن إلى جدول القيم الغذائية للعبوة نفسها")
                else t("Hold over the barcode or the nutrition table. It reads by itself. For Arabic labels, press the button.", "وجّه الكاميرا إلى الباركود أو جدول القيم الغذائية وستتم القراءة تلقائيًا. للملصقات العربية اضغط الزر."),
                style = Type.sub, color = Color.White, textAlign = TextAlign.Center,
            )
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                RoundButton(Icons.Rounded.PhotoLibrary, t("Choose from photos", "اختيار من الصور"), tint = Color.White, back = Color(0x40FFFFFF), size = 44.dp) { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                Box(
                    Modifier.size(76.dp).border(4.dp, Color.White, CircleShape).padding(8.dp).press(granted && !busy && broken == null) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); work { camera.takePhoto(context) } }
                        .clip(CircleShape).background(Color.White).semantics { contentDescription = t("Take picture", "التقاط صورة") }, Alignment.Center,
                ) { if (busy) CircularProgressIndicator(Modifier.size(34.dp), color = Color.Black, strokeWidth = 3.dp) }
                Spacer(Modifier.size(44.dp))
            }
            Segments(ScanMode.entries, s.mode, { if (it == ScanMode.FOOD) t("Food", "طعام") else t("Package", "عبوة") }, Modifier.widthIn(max = 280.dp), back = Color(0x40FFFFFF), chosen = Color(0xFF5F6368), ink = Color.White) { m -> again(); unknown = null; vm.replace(s.copy(mode = m)) }
        }
    }

    when (val o = outcome) {
        is Outcome.Foods -> GuessSheet(vm, s, o, ::again)
        is Outcome.Label -> ValuesSheet(vm, o.result, "", unknown, ::again) { food, g, src -> still?.let { vm.keepPicture(food.id, it) }; vm.log(s.meal, s.day, food, g, src); outcome = null; vm.diary(s.day) }
        is Outcome.Pack -> PackSheet(vm, s, o, ::again) { unknown = o.code; again() }
        is Outcome.Problem -> Sheet(::again) {
            Empty(Icons.Rounded.SearchOff, o.title, o.text)
            MainButton(t("Try again", "حاول مجددًا")) { again() }
            LinkButton(t("Search by name instead", "ابحث بالاسم بدلًا من ذلك"), Modifier.fillMaxWidth()) { vm.replace(Screen.AddFood(s.meal, s.day)) }
        }
        null -> {}
    }
}

/** A package found by its barcode, or the way to add one that is not on the list. */
@Composable
internal fun PackSheet(vm: FitViewModel, s: Screen.Scan, o: Outcome.Pack, again: () -> Unit, onTable: () -> Unit) {
    val food = o.food
    if (food != null) FoodSheet(vm, food, o.grams, s.meal, t("Add", "أضف"), again, extra = {
        LinkButton(t("Values differ? Scan the table", "القيم مختلفة؟ امسح الجدول"), Modifier.fillMaxWidth(), onClick = onTable)
        if (vm.data.history.none { it.food.id == food.id }) Soft(t("Product data: Open Food Facts", "بيانات المنتجات: Open Food Facts"), Modifier.fillMaxWidth(), Type.note, TextAlign.Center)
    }) { g, m -> vm.log(m, s.day, food, g, Source.BARCODE); vm.diary(s.day) }
    else Sheet(again) {
        Empty(Icons.Rounded.QrCodeScanner, t("Not on the list yet", "غير موجود في القائمة بعد"), t("Scan the nutrition table on the same package once. From then on the barcode finds it.", "امسح جدول القيم الغذائية على العبوة نفسها مرة واحدة، وبعدها سيتعرف عليها الباركود."))
        MainButton(t("Scan the table", "امسح الجدول"), onClick = onTable)
        LinkButton(t("Search by name instead", "ابحث بالاسم بدلًا من ذلك"), Modifier.fillMaxWidth()) { vm.replace(Screen.AddFood(s.meal, s.day)) }
    }
}

/** The best guess large, the other likely foods as chips, one tap to correct it. */
@Composable
internal fun GuessSheet(vm: FitViewModel, s: Screen.Scan, o: Outcome.Foods, again: () -> Unit) {
    var food by remember { mutableStateOf(o.seen.foods[0].first) }
    LaunchedEffect(food.id) { vm.keepPicture(food.id, o.photo) }
    val grams = food.portions.firstOrNull()?.grams ?: 150.0
    key(food.id) {
        FoodSheet(vm, food, grams, s.meal, t("Add", "أضف"), again, top = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (o.seen.sure) t("This looks like", "يبدو أن هذا") else t("Not sure. Is it one of these?", "غير متأكد. هل هو أحد هذه؟"), style = Type.sub.copy(fontWeight = FontWeight.SemiBold), color = pal.accent)
                val names = o.seen.foods.take(6).map { it.first }
                Chips(names.map { it.label }, setOf(food.label)) { n -> food = names.first { it.label == n } }
            }
        }, extra = { LinkButton(t("Something else, search by name", "شيء آخر، ابحث بالاسم"), Modifier.fillMaxWidth()) { vm.replace(Screen.AddFood(s.meal, s.day)) } }) { g, m ->
            vm.log(m, s.day, food, g, Source.PHOTO); vm.diary(s.day)
        }
    }
}

/** Dims everything outside the area to aim at. */
@Composable
private fun Frame(mode: ScanMode) = Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
    val w = size.width * if (mode == ScanMode.FOOD) 0.86f else 0.9f
    val h = if (mode == ScanMode.FOOD) w else w * 1.12f
    val at = Offset((size.width - w) / 2, (size.height * 0.42f - h / 2).coerceAtLeast(72.dp.toPx()))
    val r = CornerRadius(30.dp.toPx())
    drawRect(Color(0x66000000))
    drawRoundRect(Color.Black, at, androidx.compose.ui.geometry.Size(w, h), r, blendMode = BlendMode.Clear)
    drawRoundRect(Color(0xE6FFFFFF), at, androidx.compose.ui.geometry.Size(w, h), r, style = Stroke(2.5.dp.toPx()))
}

/** The parts of the running camera that the screen needs. */
class CameraHandle {
    var control by mutableStateOf<CameraControl?>(null)
    var hasTorch by mutableStateOf(false)
    var capture: ImageCapture? = null
    var view: PreviewView? = null

    suspend fun takePhoto(context: android.content.Context): Bitmap = suspendCancellableCoroutine { cont ->
        val c = capture ?: return@suspendCancellableCoroutine cont.resumeWithException(IllegalStateException("camera not ready"))
        c.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                runCatching { image.use { it.toBitmap().upright(it.imageInfo.rotationDegrees, 2400) } }.fold({ cont.resume(it) }, { cont.resumeWithException(it) })
            }
            override fun onError(e: ImageCaptureException) = cont.resumeWithException(e)
        })
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraView(handle: CameraHandle, mode: ScanMode, onProblem: (String) -> Unit, onLabel: (LabelResult, String?) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { layoutParams = ViewGroup.LayoutParams(-1, -1); scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val report by rememberUpdatedState(onLabel)
    val live by rememberUpdatedState(mode == ScanMode.PACK)
    LaunchedEffect(Unit) {
        val frames = Executors.newSingleThreadExecutor()
        var provider: ProcessCameraProvider? = null
        try {
            provider = ProcessCameraProvider.awaitInstance(context)
            fun near(w: Int, h: Int) = ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(w, h), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
            val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).setResolutionSelector(near(2560, 1920)).build()
            // Small print needs more pixels than the 640 x 480 that analysis gets by default.
            val analysis = ImageAnalysis.Builder().setResolutionSelector(near(1920, 1080)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analysis.setAnalyzer(frames) { frame ->
                val image = frame.image
                if (!live || image == null) { frame.close(); return@setAnalyzer }
                launch(Dispatchers.Default) {
                    try {
                        val input = InputImage.fromMediaImage(image, frame.imageInfo.rotationDegrees)
                        val code = async { runCatching { BarcodeReader.read(input) }.getOrNull() }
                        val r = LabelReader.quick(input)
                        val c = code.await()
                        withContext(Dispatchers.Main) { report(r, c) }
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { /* the next frame may do better */ } finally { frame.close() }
                }
            }
            val which = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
            provider.unbindAll()
            val camera = try { provider.bindToLifecycle(owner, which, preview, capture, analysis) } catch (e: IllegalArgumentException) {
                // Simple cameras cannot run three streams at these sizes; let the phone choose the frame size.
                provider.unbindAll()
                provider.bindToLifecycle(owner, which, preview, capture, ImageAnalysis.Builder().build().also { a -> a.setAnalyzer(frames) { it.close() } })
            }
            handle.capture = capture
            handle.view = view
            handle.control = camera.cameraControl
            handle.hasTorch = camera.cameraInfo.hasFlashUnit()
            awaitCancellation()
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            onProblem("${e.javaClass.simpleName}: ${e.message?.take(120)}")
        } finally {
            handle.capture = null; handle.control = null; handle.view = null
            provider?.unbindAll()
            frames.shutdown()
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize().pointerInput(Unit) {
        detectTapGestures { p -> handle.control?.startFocusAndMetering(FocusMeteringAction.Builder(view.meteringPointFactory.createPoint(p.x, p.y)).build()) }
    })
}
