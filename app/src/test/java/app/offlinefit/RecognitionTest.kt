package app.offlinefit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import app.offlinefit.core.LabelParser
import app.offlinefit.core.OcrWord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The photo model and the Arabic reader with the app's own code. The Latin reader needs a phone, see VisionTest. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecognitionTest {
    private val app = ApplicationProvider.getApplicationContext<FitApplication>()
    private val pictures = File("src/androidTest/assets")
    private fun image(f: File): Bitmap = BitmapFactory.decodeFile(f.path)

    @Test fun namesFoodAndRefusesOtherThings() = runBlocking {
        val burger = app.recognizer.recognise(image(File(pictures, "burger.jpg")))
        assertTrue(burger.foods[0].first.name.contains("burger", true))
        for (l in listOf("label_us.jpg", "label_eu.jpg", "label_de.jpg")) println("$l ${app.recognizer.recognise(image(File(pictures, l))).foods.take(4).map { it.first.name to it.second }}")
        assertTrue(app.recognizer.recognise(image(File(pictures, "label_us.jpg"))).foods.isEmpty())
        val extra = File(pictures, "extra").listFiles().orEmpty()
        val right = extra.count { f -> app.recognizer.recognise(image(f)).also { s -> println("${f.name} ${s.foods.take(3).map { "${it.first.name} %.2f".format(it.second) }}") }.foods.firstOrNull()?.first?.name?.lowercase() == f.name.substringBefore('-') }
        println("extra photos right: $right of ${extra.size}"); assertTrue(right >= extra.size * 0.8)
    }

    @Test fun readsArabic() = runBlocking {
        // The Latin reader finds the Western digits on a phone; here they are given.
        for ((file, latin) in listOf("label_ar_digits.jpg" to emptyList(), "label_ar.jpg" to digits)) {
            val words = ArabicReader.words(app, image(File(pictures, file)), latin)
            val r = LabelParser.parse(words)
            println("$file ${words.map { it.text }}\n$r")
            assertEquals(380.0, r.per100!!.kcal, 1.0)
            if (latin.isNotEmpty()) { val n = r.per100!!; assertEquals(listOf(10.0, 67.0, 5.9), listOf(n.protein, n.carbs, n.fat)) }
        }
    }
    private val digits = listOf("100" to 179, "1604" to 230, "380" to 281, "5.9" to 334, "1.2" to 386, "67" to 439, "22" to 491, "8.5" to 542, "10" to 595, "300" to 645).map { (t, y) -> OcrWord(t, 290.0, y - 14.0, 350.0, y + 14.0) }

    @Test fun printedOrderBecomesReadingOrder() {
        assertEquals("الدهون", ArabicReader.logicalOrder("نوهدلا")); assertEquals("5.9 غ", ArabicReader.logicalOrder("غ 5.9"))
        assertEquals("لكل 100 غ", ArabicReader.mergeNumbers("لكل غ", listOf("100"))); assertEquals("٥٫٩ غ", ArabicReader.mergeNumbers("٥٫٩ غ", listOf("0.9")))
    }
}
