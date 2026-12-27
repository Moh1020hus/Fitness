package app.offlinefit

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.offlinefit.core.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws every exercise figure to build/figures and checks that each exercise has one with working muscles. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1000dp-h1290dp-mdpi")
class FigureTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun everyExerciseHasAFigure() {
        val app = ApplicationProvider.getApplicationContext<FitApplication>()
        for (e in ExerciseLibrary.all) { assertNotNull(e.id, Moves.of(app, e.id)); assertTrue("${e.id} ${e.muscleKeys}", e.parts().isNotEmpty()) }
        ExerciseLibrary.all.chunked(24).forEachIndexed { n, page ->
            rule.runOnUiThread { rule.activity.setContent { FitTheme(false) {
                Column { page.chunked(4).forEach { row -> Row { row.forEach { e -> Column(Modifier.width(250.dp).padding(4.dp)) {
                    Text(e.id, style = Type.note)
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { val k = poseCount(app, e).coerceAtMost(4); repeat(k) { MoveStill(e, it, Modifier.weight(1f).height(185.dp)) } }
                } } } } }
            } } }
            rule.waitForIdle()
            val v = rule.activity.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
            File("build/figures").apply { mkdirs() }.resolve("page$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
