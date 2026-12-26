package app.offlinefit

import android.graphics.Bitmap

import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.offlinefit.core.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Walks through the real app on the JVM and saves a picture of each screen to build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class AppFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val vm get() = androidx.lifecycle.ViewModelProvider(rule.activity)[FitViewModel::class.java]

    // The view model factory keeps the first test's Application, so all tests share one data file.
    @After fun clearData() { rule.waitForIdle(); Thread.sleep(300); vm.getApplication<FitApplication>().filesDir.listFiles()?.forEach { it.delete() } }

    private fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun tap(text: String) { rule.onAllNodesWithText(text).filterToOne(hasClickAction()).performScrollToIfNeeded().performClick() }
    private fun SemanticsNodeInteraction.performScrollToIfNeeded() = apply { runCatching { performScrollTo() } }
    private fun type(label: String, value: String) { rule.onNode(hasText(label) and hasSetTextAction()).performScrollToIfNeeded().performTextReplacement(value) }

    private fun setUpProfile() {
        tap("Male"); type("Age", "30"); type("Height", "180"); type("Weight", "85"); tap("Lose weight"); type("Target weight kg (optional)", "78")
        shot("01-setup"); tap("Make my plan")
    }

    @Test fun setupRefusesEmptyForm() {
        tap("Make my plan")
        assertNull(vm.data.profile)
        rule.onNodeWithText("Pick one. The calorie formula differs by sex.").assertExists()
    }

    @Test fun foodFlow() {
        setUpProfile()
        assertEquals(Goal.LOSE, vm.plan!!.goal); shot("02-plan")
        tap("Food"); shot("03-today-empty"); tap("Add food")
        shot("04-add-label")
        tap("Search"); type("Food name", "banana raw")
        rule.waitUntil(20000) { rule.onAllNodesWithText("Banana, raw").fetchSemanticsNodes().isNotEmpty() }
        shot("05-search"); tap("Banana, raw"); shot("06-amount"); tap("Add")
        assertEquals(1, vm.data.entries.size)
        tap("Type in"); type("Name", "Shake"); type("Protein g", "25"); type("Carbs g", "10"); type("Fat g", "2"); tap("Add")
        assertEquals(158.0, vm.data.entries.last().nutrients.kcal, 0.01)
        rule.onNodeWithContentDescription("Back").performClick(); shot("07-today")
        rule.waitUntil(5000) { File(vm.getApplication<FitApplication>().filesDir, "data.json").let { it.exists() && AppData.fromJson(it.readText()).entries.size == 2 } }
    }

    @Test fun labelAndPhotoReview() {
        setUpProfile()
        val label = LabelParser.parseLines(listOf("Per 100g Per 30g serving", "Energy 1604 kJ / 380 kcal 481kJ / 114kcal", "Fat 5.9g 1.8g", "Carbohydrate 67g 20g", "of which sugars 22g 6.6g", "Protein 10g 3.0g", "Salt 0.75g 0.23g"))
        val added = mutableListOf<Pair<String, Nutrients>>()
        rule.runOnUiThread { rule.activity.setContentForTest { Page("Label") { LabelReview(vm, label) { n, _, x, _ -> added += n to x } } } }
        type("Product name", "Oat cereal"); shot("08-label-review"); tap("Add")
        assertEquals(114.0, added[0].second.kcal, 0.5); assertEquals("Oat cereal", vm.data.myFoods.single().name)
        val dishes = rule.activity.assets.open("dishes.tsv").bufferedReader().readLines().map { it.split('\t') }.filter { it[0] in listOf("Lasagne", "Moussaka", "Pastitsio") }
        val guesses = dishes.mapIndexed { i, d -> Guess(Dish(d[0], d[1].ifEmpty { null }, d[2].toDoubleOrNull() ?: 250.0), listOf(0.6f, 0.2f, 0.1f)[i]) }
        rule.runOnUiThread { rule.activity.setContentForTest { Page("Photo") { DishReview(vm, guesses, { n, _, x, _ -> added += n to x }) {} } } }
        shot("09-photo-review"); tap("Add"); assertTrue(added[1].second.kcal > 200)
    }

    @Test fun trainingAndProgress() {
        setUpProfile(); tap("Training"); tap("Create a plan"); tap("Full gym"); shot("10-training-form"); tap("Build plan"); shot("11-training")
        rule.onAllNodesWithText("Start").onFirst().performClick()
        val first = vm.data.trainingPlan!!.days[0].exercises[0]
        rule.onAllNodes(hasText("Kg") and hasSetTextAction()).onFirst().performTextReplacement("60")
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithText("Done").onFirst().performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(500)
        assertEquals(60.0, vm.data.draft!!.exercises.single { it.exerciseId == first.exerciseId }.sets.single().weightKg, 0.0)
        shot("12-workout"); rule.onNodeWithText("Skip").performClick(); rule.mainClock.advanceTimeBy(500); rule.mainClock.autoAdvance = true
        tap("Finish workout"); assertEquals(1, vm.data.workouts.size); assertNull(vm.data.draft)
        rule.runOnUiThread {
            val t = vm.today
            vm.update { d -> d.copy(
                weighIns = (0..9).map { WeighIn(t - 27 + it * 3, 86.0 - it * 0.12 + if (it % 2 == 0) 0.4 else -0.3) },
                entries = (0..12).filter { it != 4 }.map { FoodEntry(it.toLong(), t - it, Meal.LUNCH, "x", "1", Nutrients(1900.0 + it * 53 % 600), Source.MANUAL) },
                workouts = d.workouts + (1..4).map { Workout(t - 20 + it * 4, "Full body A", listOf(ExerciseLog("bench", listOf(SetLog(8, 50.0 + it * 2.5)))), 42) }) }
        }
        shot("13-progress"); rule.onNodeWithText("Training").let { }; rule.onNodeWithText("Estimated best single lift").performScrollTo(); shot("14-progress-2")
        tap("Change my target"); assertNotEquals(0, vm.data.profile!!.kcalAdjustment)
    }
}

private fun MainActivity.setContentForTest(c: @Composable () -> Unit) = setContent { FitTheme { Surface { c() } } }
