package app.offlinefit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the real text recogniser and photo model on a device or emulator. */
@RunWith(AndroidJUnit4::class)
class VisionTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun image(name: String): Bitmap = inst.context.assets.open(name).use { BitmapFactory.decodeStream(it) }

    @Test fun readsUsLabel() = runBlocking {
        val r = LabelReader.read(image("label_us.jpg")); Log.i("VisionTest", "us $r")
        val n = r.perServing!!
        assertEquals(listOf(230.0, 3.0, 37.0, 8.0), listOf(n.kcal, n.protein, n.carbs, n.fat))
        assertEquals(55.0, r.servingGrams!!, 0.0)
    }

    @Test fun readsTiltedEuLabel() = runBlocking {
        val r = LabelReader.read(image("label_eu.jpg")); Log.i("VisionTest", "eu $r")
        val n = r.per100!!
        assertEquals(listOf(380.0, 10.0, 67.0, 5.9), listOf(n.kcal, n.protein, n.carbs, n.fat))
    }

    @Test fun namesFood() = runBlocking {
        val g = DishRecognizer(inst.targetContext).recognise(image("burger.jpg")); Log.i("VisionTest", "food $g")
        assertTrue(g.first().dish.name.contains("burger")); assertNotNull(g.first().dish.foodId)
    }

    @Test fun hasNoInternetPermission() {
        val c = inst.targetContext
        assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED, c.checkSelfPermission(android.Manifest.permission.INTERNET))
    }
}
