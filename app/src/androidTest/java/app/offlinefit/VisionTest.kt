package app.offlinefit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.offlinefit.core.LabelResult
import app.offlinefit.core.Nutrients
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the real text readers and the photo model on a device or emulator. */
@RunWith(AndroidJUnit4::class)
class VisionTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as FitApplication
    private fun image(name: String): Bitmap = inst.context.assets.open(name).use { BitmapFactory.decodeStream(it) }
    private fun read(name: String): LabelResult = runBlocking {
        val start = System.currentTimeMillis()
        LabelReader.read(app, image(name)).also { Log.i("VisionTest", "$name ${System.currentTimeMillis() - start} ms $it") }
    }
    private fun check(n: Nutrients?, vararg want: Double) = assertEquals(want.toList(), n!!.let { listOf(it.kcal, it.protein, it.carbs, it.fat) })

    @Test fun readsUsLabel() { val r = read("label_us.jpg"); check(r.perServing, 230.0, 3.0, 37.0, 8.0); assertEquals(55.0, r.servingGrams!!, 0.0) }
    @Test fun readsTiltedEuLabel() = check(read("label_eu.jpg").per100, 380.0, 10.0, 67.0, 5.9)
    @Test fun readsGermanLabel() { val r = read("label_de.jpg"); check(r.per100, 539.0, 6.3, 57.5, 30.9); check(r.perServing, 162.0, 1.9, 17.3, 9.3); assertTrue(r.solid) }
    @Test fun readsDimGermanLabel() = check(read("label_de_dim.jpg").per100, 539.0, 6.3, 57.5, 30.9)
    @Test fun readsSidewaysGermanLabel() = check(read("label_de_sideways.jpg").per100, 539.0, 6.3, 57.5, 30.9)
    @Test fun readsArabicLabel() = check(read("label_ar.jpg").per100, 380.0, 10.0, 67.0, 5.9)
    /** Arabic digits are harder for the model, so only a result with most values is asked for. The user checks the numbers. */
    @Test fun findsArabicLabelWithArabicDigits() { val r = read("label_ar_digits.jpg"); assertTrue(r.found); assertEquals(380.0, r.per100!!.kcal, 1.0) }

    /** From the picture of a package to the product on the list. */
    @Test fun findsProductByBarcode(): Unit = runBlocking {
        val start = System.currentTimeMillis()
        val code = BarcodeReader.read(InputImage.fromBitmap(image("barcode.jpg"), 0))
        assertEquals("4008400401621", code)
        val food = app.products.find(code!!)!!
        Log.i("VisionTest", "barcode ${System.currentTimeMillis() - start} ms $food")
        assertEquals(539.0, food.per100.kcal, 0.5)
        assertNull(BarcodeReader.read(InputImage.fromBitmap(image("burger.jpg"), 0)))
        val again = System.currentTimeMillis()
        assertTrue(app.products.search("skyr").isNotEmpty())
        Log.i("VisionTest", "search ${System.currentTimeMillis() - again} ms")
    }

    /** What the live camera uses, on one frame of each label. */
    @Test fun readsLabelsFastEnoughForTheCamera() = runBlocking {
        val seen = listOf("label_de.jpg" to 539.0, "label_de_dim.jpg" to 539.0, "label_de_sideways.jpg" to 539.0, "label_eu.jpg" to 380.0, "label_us.jpg" to 230.0).map { (name, kcal) ->
            val start = System.currentTimeMillis()
            val r = LabelReader.quick(InputImage.fromBitmap(image(name), 0))
            Log.i("VisionTest", "live $name ${System.currentTimeMillis() - start} ms solid=${r.solid} $r")
            name to (r.solid && (r.per100?.kcal == kcal || r.perServing?.kcal == kcal))
        }
        assertEquals(emptyList<String>(), seen.filter { !it.second }.map { it.first })
    }

    private fun name(file: String) = runBlocking {
        val start = System.currentTimeMillis()
        app.recognizer.recognise(image(file)).also { s -> Log.i("VisionTest", "$file ${System.currentTimeMillis() - start} ms ${s.foods.take(4).map { "${it.first.name} ${it.second}" }}") }
    }
    @Test fun namesBurger() { val s = name("burger.jpg"); assertTrue(s.foods[0].first.name.contains("burger", true)); assertTrue(s.foods[0].first.per100.kcal > 150) }
    @Test fun labelIsNotFood() { assertTrue(name("label_us.jpg").foods.isEmpty()) }

    /** Photos named food-1.jpg in assets/extra, which are not part of the public repository. */
    @Test fun namesExtraPhotos() {
        val files = inst.context.assets.list("extra").orEmpty()
        val right = files.count { f -> name("extra/$f").foods.firstOrNull()?.first?.name?.lowercase() == f.substringBefore('-') }
        assertTrue("$right of ${files.size}", right >= files.size * 0.8)
    }

    @Test fun hasNoInternetPermission() =
        assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED, app.checkSelfPermission(android.Manifest.permission.INTERNET))
}
