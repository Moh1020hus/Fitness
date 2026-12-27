package app.offlinefit

import android.graphics.Bitmap
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.setContent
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
    @After fun clearData() { rule.waitForIdle(); Thread.sleep(300); vm.getApplication<FitApplication>().filesDir.listFiles()?.forEach { it.deleteRecursively() }; Lang.arabic = false }

    /** Draws the app window and any sheet above it. */
    private fun shot(name: String) {
        rule.waitForIdle()
        val main = rule.activity.window.decorView
        val b = Bitmap.createBitmap(main.width, main.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread {
            val g = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)!!
            @Suppress("UNCHECKED_CAST") val views = g.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(g) as List<View>
            val c = android.graphics.Canvas(b)
            views.forEach { v ->
                if (v !== main) { val lp = v.layoutParams as? WindowManager.LayoutParams; if (lp != null) c.drawColor(0x55000000) }
                v.draw(c)
            }
        }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun SemanticsNodeInteraction.near() = apply { runCatching { performScrollTo() } }
    // The action itself, not a finger: a button that floats above the page would catch the touch.
    private fun SemanticsNodeInteraction.click() { near(); performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); rule.waitForIdle() }
    private fun tap(text: String) { rule.onAllNodes(hasClickAction() and (hasText(text) or hasAnyDescendant(hasText(text)))).onLast().click() }
    private fun touch(label: String) { rule.onAllNodesWithContentDescription(label).onLast().click() }
    private fun type(label: String, value: String) { rule.onAllNodes(hasContentDescription(label) and hasSetTextAction()).onLast().near().performTextReplacement(value); rule.waitForIdle() }
    private fun see(text: String) = rule.onAllNodesWithText(text, substring = true).onFirst().assertExists()

    private fun setUpProfile() = rule.runOnUiThread { vm.update { it.copy(profile = Profile(Sex.MALE, 1996, 180.0, 85.0, Activity.MODERATE, Goal.LOSE, 0.5, 78.0)) } }
    private fun show(c: @Composable () -> Unit) = rule.runOnUiThread { rule.activity.setContent { FitTheme(vm.arabic, vm.data.look != Look.LIGHT) { c() } } }

    @Test fun setUp() {
        rule.onAllNodesWithText("Make my plan").onLast().performClick(); assertNull(vm.data.profile)
        shot("01-welcome"); type("Age", "30"); type("Height", "18"); see("height 120 to 230"); type("Height", "180"); type("Weight", "٨٥"); type("Target weight", "78")
        tap("Make my plan")
        assertEquals(85.0, vm.data.profile!!.weightKg, 0.0); assertEquals(Goal.LOSE, vm.plan!!.goal); shot("02-today")
    }

    @Test fun foodFlow() {
        setUpProfile(); rule.waitForIdle(); rule.runOnUiThread { vm.diary(vm.today) }
        rule.waitUntil(20000) { rule.onAllNodesWithText("Suggestion").fetchSemanticsNodes().isNotEmpty() }
        val first = vm.suggestions(vm.today).first(); see(first.idea.name)
        rule.onAllNodesWithText("Another").onFirst().click()
        assertNotEquals(first.idea.id, vm.suggestions(vm.today).first().idea.id)
        tap(vm.suggestions(vm.today).first().idea.name); shot("03-suggestion"); tap("Add to Breakfast")
        assertEquals(vm.suggestions(vm.today).size, 3); assertTrue(vm.data.on(vm.today).isNotEmpty()); assertTrue(vm.data.history.isNotEmpty()); shot("04-today-eaten")

        touch("Add to Snacks"); shot("05-add-food"); type("Search food", "banana")
        rule.waitUntil(20000) { rule.onAllNodesWithText("Banana, raw").fetchSemanticsNodes().isNotEmpty() }
        shot("06-search"); tap("Banana"); tap("Large"); shot("07-food"); tap("Add")
        val banana = vm.data.entries.last(); assertEquals("Banana", banana.name); assertEquals(Meal.SNACK, banana.meal); assertEquals(175.0, banana.grams!!, 0.1)

        touch("Add to Snacks"); tap("Type it in"); type("Name, such as Skyr", "Shake"); type("Calories", "60"); type("Protein", "11"); type("Amount", "250"); tap("Save and add")
        assertEquals(150.0, vm.data.entries.last().nutrients.kcal, 0.01)
        touch("Food history"); shot("08-history"); see("Shake"); touch("Add Shake"); assertEquals(2, vm.data.history.first { it.food.name == "Shake" }.count)
        touch("Back"); tap("Shake"); type("Amount", "100"); tap("Save"); assertEquals(1, vm.data.entries.count { it.name == "Shake" && it.grams == 100.0 })
        rule.waitUntil(5000) { File(vm.getApplication<FitApplication>().filesDir, "data.json").let { it.exists() && AppData.fromJson(it.readText()).entries == vm.data.entries } }
    }

    private val label = LabelParser.parseLines(listOf("je 100 g pro Portion (30 g)", "Brennwert 1604 kJ / 380 kcal 481kJ / 114kcal", "Fett 5,9g 1,8g", "Kohlenhydrate 67g 20g", "davon Zucker 22g 6.6g", "Eiweiß 10g 3.0g", "Salz 0.75g 0.23g"))

    @Test fun labelAndPhotoResults() {
        setUpProfile(); rule.waitForIdle()
        val added = mutableListOf<Triple<Food, Double, Source>>()
        show { ValuesSheet(vm, label, "", close = {}) { f, g, s -> added += Triple(f, g, s) } }
        type("Name, such as Skyr", "Haferflocken"); shot("09-label"); tap("Save and add")
        assertEquals("Haferflocken", added[0].first.name); assertEquals(114.0, added[0].first.forGrams(added[0].second).kcal, 0.5); assertEquals(Source.LABEL, added[0].third)
        show { ValuesSheet(vm, LabelParser.parseLines(listOf("je 100 g", "Brennwert 380 kcal", "Fett 5,9 g")), "", close = {}) { _, _, _ -> } }
        see("Not found: protein, carbs"); shot("10-label-partial")

        val cat = vm.getApplication<FitApplication>().catalogue
        val seen = Sighting(listOf("Banana" to 0.93f, "Mango" to 0.03f, "Lemon" to 0.02f).map { (n, p) -> cat.first { it.name == n } to p })
        val photo = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFFE135.toInt()) }
        show { GuessSheet(vm, Screen.Scan(ScanMode.FOOD, Meal.SNACK, vm.today), Outcome.Foods(photo, seen)) {} }
        see("This looks like"); shot("11-photo"); tap("Mango"); tap("Add"); assertEquals("Mango", vm.data.entries.last().name); assertEquals(Source.PHOTO, vm.data.history[0].source)
    }

    @Test fun cameraWithoutPermission() {
        setUpProfile(); rule.waitForIdle(); touch("Add"); shot("12-plus-menu"); tap("Photo of food"); see("The app needs your camera"); shot("12-camera-permission"); tap("Package"); see("Hold over the barcode"); touch("Close"); see("Food today")
    }

    @Test fun ownTrainingPlan() {
        setUpProfile(); rule.waitForIdle(); touch("Training"); shot("13-training-empty")
        tap("Make your own plan"); type("Name of the plan", "Summer"); tap("Add an empty day"); type("Name of the day", "Monday"); tap("Add exercise")
        type("Search, such as pull-up", "pull-up"); shot("14-picker"); tap("Pull-up"); type("Search, such as pull-up", "wall sit"); tap("Wall sit"); tap("Done, 2 chosen")
        tap("Wall sit"); touch("More: Sets"); shot("15-dose"); tap("Move up"); tap("Done")
        tap("Add a ready workout"); tap("Leg day at home"); shot("16-own-plan"); tap("Save plan")
        val p = vm.data.trainingPlan!!; assertEquals("Summer", p.label); assertEquals(listOf("Monday", "Leg day at home"), p.days.map { it.name })
        assertEquals(listOf("wall_sit" to 4, "pullup" to 3), p.days[0].exercises.map { it.exerciseId to it.sets }); shot("17-training")

        tap("Calisthenics for beginners"); shot("18-program"); tap("Use this plan"); assertEquals("Summer", vm.data.otherPlans.single().name); tap("Summer"); assertEquals("Summer", vm.data.trainingPlan!!.name)
        tap("All workouts"); shot("19-ideas"); tap("Way to your first pull-up"); tap("Add to my plan"); assertEquals(3, vm.data.trainingPlan!!.days.size)
    }

    @Test fun workoutAndProgress() {
        setUpProfile(); rule.waitForIdle(); touch("Training"); tap("Build a plan for my goal"); tap("Full gym"); shot("20-build-plan"); tap("Build plan"); tap("Start workout")
        val first = vm.data.trainingPlan!!.days[0].exercises[0]
        rule.onAllNodes(hasContentDescription("Weight") and hasSetTextAction()).onFirst().performTextReplacement("60")
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithText("Set 1 done").onFirst().performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(500)
        shot("21-workout"); assertEquals(60.0, vm.data.draft!!.exercises.single { it.exerciseId == first.exerciseId }.sets.single().weightKg, 0.0)
        shot("21-workout"); rule.onAllNodesWithText("Skip").onLast().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); rule.mainClock.advanceTimeBy(500); rule.mainClock.autoAdvance = true
        tap("Finish workout"); assertEquals(1, vm.data.workouts.size); assertNull(vm.data.draft); assertNull(vm.data.draftDay)
        fillProgress(); shot("22-progress"); rule.onNodeWithText("Records").performScrollTo(); shot("23-progress-2"); touch("Back")
        shot("24-home"); rule.onNodeWithText("Your weekly target").performScrollTo(); shot("25-home-2"); rule.onAllNodesWithText("Calories eaten").onLast().performScrollTo(); shot("26-home-3")
        tap("Weight"); shot("27-weight"); tap("Change my target"); assertNotEquals(0, vm.data.profile!!.kcalAdjustment); touch("Back")
        tap("Calories eaten"); shot("28-calories"); touch("Back"); touch("Journal"); shot("29-journal"); touch("Profile"); shot("30-profile"); tap("Steps and activity"); shot("31-steps"); touch("Back")
    }

    private fun fillProgress() { rule.runOnUiThread {
        val t = vm.today
        vm.update { d -> d.copy(
            weighIns = (0..9).map { WeighIn(t - 27 + it * 3, 86.0 - it * 0.12 + if (it % 2 == 0) 0.4 else -0.3) },
            entries = (0..12).filter { it != 4 }.map { FoodEntry(it.toLong(), t - it, Meal.LUNCH, "Chicken curry", "300 g", Nutrients(1900.0 + it * 53 % 600, 130.0, 180.0, 60.0), Source.MANUAL, "دجاج بالكاري") },
            workouts = d.workouts + (1..4).map { Workout(t - 20 + it * 4, "Full body A", listOf(ExerciseLog("bench", listOf(SetLog(8, 50.0 + it * 2.5)))), 42) }) }
    }; rule.waitForIdle() }

    @Test fun arabicTour() {
        rule.runOnUiThread { vm.update { it.copy(language = "ar") } }; shot("a01-welcome")
        setUpProfile(); rule.waitForIdle()
        shot("a00-home"); rule.runOnUiThread { vm.diary(vm.today) }
        rule.waitUntil(20000) { rule.onAllNodesWithText("اقتراح").fetchSemanticsNodes().isNotEmpty() }; shot("a02-today")
        tap(vm.suggestions(vm.today).first().idea.ar); shot("a03-suggestion"); tap("أضف إلى الفطور")
        touch("أضف إلى الغداء"); type("ابحث عن طعام", "كبسه"); rule.waitUntil(20000) { rule.onAllNodesWithText("كبسة").fetchSemanticsNodes().isNotEmpty() }; tap("كبسة"); shot("a04-food"); tap("أضف")
        assertEquals("Kabsa", vm.data.entries.last().name); shot("a05-today-eaten")
        touch("رجوع"); touch("التدريب"); tap("كاليسثنكس للمبتدئين"); shot("a06-program"); tap("استخدم هذه الخطة"); shot("a07-training"); tap("ابدأ التمرين"); shot("a08-workout"); touch("رجوع")
        fillProgress(); touch("الرئيسية"); shot("a09-home"); rule.onNodeWithText("هدفك الأسبوعي").performScrollTo(); shot("a09-home-2"); touch("اليوميات"); shot("a09-journal"); touch("الملف"); shot("a10-me")
        tap("التذكيرات"); tap("الماء"); shot("a13-reminders"); touch("رجوع"); touch("إضافة"); shot("a14-plus"); tap("باركود أو ملصق"); shot("a11-camera"); touch("إغلاق")
        show { ValuesSheet(vm, label, "", close = {}) { _, _, _ -> } }; shot("a12-label")
    }

    @Test fun lightLook() {
        setUpProfile(); fillProgress(); touch("Profile"); tap("Light"); assertEquals(Look.LIGHT, vm.data.look); shot("l03-profile"); touch("Home"); shot("l01-home"); touch("Training"); shot("l02-training")
        tap("All workouts"); tap("Leg day at home"); see("Reverse lunge")
        rule.mainClock.autoAdvance = false; show { Page("", {}) { Explained(ExerciseLibrary["reverse_lunge"]!!) } }; rule.mainClock.advanceTimeBy(1700); shot("l04-how-to")
        rule.runOnUiThread { vm.update { it.copy(look = Look.DARK) }; rule.activity.setContent { FitTheme(vm.arabic) { Page("", {}) { Explained(ExerciseLibrary["burpee"] ?: ExerciseLibrary["pushup"]!!) } } } }; rule.mainClock.advanceTimeBy(1700); shot("l05-how-to-dark")
    }

    /** The rest timer rings through an alarm, and reminders respect what was logged already. */
    @Test fun timerAndReminders() {
        setUpProfile(); rule.waitForIdle()
        val app = vm.getApplication<FitApplication>()
        val bar = app.getSystemService(android.app.NotificationManager::class.java)
        fun titles() = bar.activeNotifications.map { it.notification.extras.getString("android.title") }
        rule.runOnUiThread { Rest.start(app, 60); Rest.add(app, 15) }; assertEquals(listOf("Rest"), titles()); assertEquals(75, Rest.all)
        rule.runOnUiThread { Rest.over(app) }; assertEquals(listOf("Rest is over"), titles()); assertEquals(0L, Rest.until)
        rule.runOnUiThread { Rest.stop(app) }; assertTrue(titles().isEmpty())
        ReminderKind.entries.forEach { k -> Notices.remind(app, Reminder(k, true, 0), vm.data) }; assertEquals(6, titles().size)
    }

    /** Barcode results, a saved recipe, and steps that change the target. */
    @Test fun newInThisVersion() {
        setUpProfile(); rule.waitForIdle()
        val product = vm.products.find("4008400401621") ?: vm.products.search("skyr", 1).first()
        show { PackSheet(vm, Screen.Scan(ScanMode.PACK, Meal.SNACK, vm.today), Outcome.Pack("4008400401621", product, usual(product)), {}) {} }
        see(product.name); shot("n01-barcode"); tap("Add"); assertEquals(Source.BARCODE, vm.data.history[0].source); assertEquals(product.id, vm.data.entries.last().foodId)
        show { PackSheet(vm, Screen.Scan(ScanMode.PACK, Meal.SNACK, vm.today), Outcome.Pack("4006381333931", null, 100.0), {}) {} }; see("Not on the list yet"); shot("n02-unknown")
        val saved = mutableListOf<Food>()
        show { ValuesSheet(vm, label, "", "4006381333931", {}) { f, _, _ -> saved += f } }; tap("Save and add"); assertEquals("b-4006381333931", saved[0].id)

        show { FitApp(vm) }; rule.runOnUiThread { vm.tab(Screen.Home); vm.open(Screen.Meals) }; rule.waitForIdle(); tap("Make a meal"); type("Name, such as Oats with berries", "Porridge")
        for (f in listOf("oats", "banana")) { tap("Add a food"); type("Search food", f); rule.waitUntil(20000) { rule.onAllNodesWithText("Food list", ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }; if (f == "banana") tap("Banana") else rule.onAllNodes(hasClickAction() and hasText("oat", substring = true, ignoreCase = true) and !hasSetTextAction()).onLast().click(); tap("Add to the meal") }
        touch("More servings"); shot("n03-recipe"); assertEquals(2, (vm.screen as Screen.EditMeal).meal.items.size); tap("Save and eat")
        val e = vm.data.entries.last(); assertEquals(Source.MEAL, e.source); assertEquals("Porridge", e.name); assertEquals(vm.data.savedMeals.single().total.kcal / 2, e.nutrients.kcal, 0.01); shot("n04-diary")
        rule.runOnUiThread { vm.open(Screen.AddFood(Meal.LUNCH, vm.today)) }; rule.waitForIdle(); shot("n05-add"); type("Search food", "milka"); rule.waitUntil(30000) { rule.onAllNodesWithText("Products", ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }; shot("n06-products")

        val before = vm.plan!!.targetKcal
        rule.runOnUiThread { vm.steps.put(MoveLog((0..6).associate { (vm.today - it) to DayMoves(counted = 11000 - it * 1300) })); vm.update { it.copy(followActivity = true) }; vm.tab(Screen.Home) }; rule.waitForIdle()
        assertNotEquals(before, vm.plan!!.targetKcal); shot("n07-home-steps")
        touch("Reminders"); tap("Water"); assertTrue(vm.data.reminders.single { it.kind == ReminderKind.WATER }.on); tap("Weigh-in"); shot("n08-reminders"); touch("Back")
        rule.runOnUiThread { rule.activity.setContentView(FitWidget.views(rule.activity).apply(rule.activity, android.widget.FrameLayout(rule.activity)), android.view.ViewGroup.LayoutParams(520, 170)) }; shot("n09-widget")
    }
}
