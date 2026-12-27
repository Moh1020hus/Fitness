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

    private fun setUpProfile() = rule.runOnUiThread { vm.update { it.copy(profile = Profile(Sex.MALE, 1996, 180.0, 85.0, Activity.MODERATE, Goal.LOSE, 0.5, 78.0), foodByHour = false) } }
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
        shot("24-home"); rule.onNodeWithText("Your weekly target").performScrollTo(); shot("25-home-2"); rule.onNodeWithText("Water").performScrollTo(); shot("26-home-3")
        rule.runOnUiThread { vm.open(Screen.Weight) }; rule.waitForIdle(); shot("27-weight"); tap("Change my target"); assertNotEquals(0, vm.data.profile!!.kcalAdjustment); touch("Back")
        tap("Your daily goals"); shot("28-calories"); touch("Back"); touch("Journal"); shot("29-journal"); touch("Profile"); shot("30-profile"); tap("Steps and activity"); shot("31-steps"); touch("Back")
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
        ReminderKind.entries.forEach { k -> Notices.remind(app, Reminder(k, true, 0), vm.data) }; assertEquals(7, titles().size)
    }

    /** Barcode results, a saved recipe, and steps that change the target. */
    @Test fun newInThisVersion() {
        setUpProfile(); rule.waitForIdle()
        val product = vm.products.find("4008400401621") ?: vm.products.search("skyr", 1).first()
        show { PackSheet(vm, Screen.Scan(ScanMode.PACK, Meal.SNACK, vm.today), Outcome.Pack("4008400401621", product, vm.usual(product)), {}) {} }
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

    /** Two full weeks and some more of food and weight, for someone who really burns about 2,400. */
    private fun live(days: Int) = rule.runOnUiThread {
        val t = vm.today; val r = java.util.Random(7)
        val foods = listOf(Triple("Oats with berries", "شوفان مع التوت", 8 * 60 + 15), Triple("Chicken with rice", "دجاج مع أرز", 12 * 60 + 40), Triple("Skyr", "سكير", 16 * 60 + 5), Triple("Lentil soup", "شوربة عدس", 19 * 60 + 30))
        vm.update { d -> d.copy(
            entries = (0 until days).flatMap { x -> foods.mapIndexed { i, f -> val k = listOf(420, 720, 180, 640)[i] * (0.9 + r.nextDouble() * 0.2)
                FoodEntry(x * 10L + i + 1, t - x, Meal.entries.first { it.usual == listOf(8, 13, 16, 19)[i] * 60 }, f.first, "", Nutrients(k, k * 0.075, k * 0.11, k * 0.03, k * 0.013, k * 0.03, k * 0.01, k * 0.9), Source.MANUAL, f.second, minute = f.third) } },
            weighIns = (0 until days).filter { it % 6 != 2 }.map { WeighIn(t - it, 85.0 + it * 0.06 + r.nextGaussian() * 0.3) }.sortedBy { it.epochDay }) }
    }.also { rule.waitForIdle() }
    private fun go(s: Screen) { rule.runOnUiThread { vm.tab(Screen.Home); vm.open(s) }; rule.waitForIdle() }

    @Test fun programAndCheckIn() {
        setUpProfile(); rule.waitForIdle(); touch("Strategy"); shot("p01-strategy-empty"); tap("Set up my program")
        shot("p02-goal"); type("Target weight", "90"); see("does not fit the goal"); rule.onNodeWithText("Next").performClick(); see("What is your goal?"); type("Target weight", "78"); tap("Next")
        shot("p03-diet"); tap("Low in carbs"); tap("Next"); tap("Lower limit"); shot("p04-floor"); tap("Usual limit"); tap("Next"); tap("Strength"); tap("Next")
        tap("More on some days"); shot("p05-days"); tap("Next"); tap("High"); shot("p06-protein"); tap("Finish")
        val g = vm.data.program!!; assertEquals(Diet.LOW_CARB, g.diet); assertEquals(setOf(6, 7), g.highDays); assertEquals(ProteinLevel.HIGH, g.protein); assertEquals(vm.today, vm.data.goalNow!!.start)
        shot("p07-ready"); rule.onNodeWithText("How it was made").performScrollTo(); shot("p08-ready-2"); tap("What happens next"); shot("p09-first-days"); tap("Done"); shot("p10-strategy")
        val old = vm.data.program!!.targets.single()

        // Three weeks later: the own data says that less is burned than the formula thought.
        live(21); rule.runOnUiThread { vm.update { d -> d.copy(program = g.copy(start = vm.today - 21, lastCheck = vm.today - 12, targets = listOf(old.copy(from = vm.today - 21))), goals = listOf(GoalRecord(vm.today - 21, 86.3, Goal.LOSE, 78.0))) } }; rule.waitForIdle()
        assertTrue(vm.checkDue); touch("Home"); see("Your weekly check-in is ready"); touch("Strategy"); shot("p11-strategy-due"); tap("Start the check-in"); shot("p12-check-in")
        assertTrue(vm.plans.burn(vm.today).kcal < old.burn - 100); tap("Use the new")
        assertEquals(2, vm.data.program!!.targets.size); assertTrue(vm.data.program!!.targets[1].kcal in old.kcal - WEEKLY_LIMIT until old.kcal); assertFalse(vm.checkDue); assertEquals(old.kcal, vm.data.program!!.on(vm.today - 1).kcal)
        tap("Goal progress"); shot("p13-goal"); touch("Back"); tap("Calories you burn"); shot("p14-burn"); touch("Back")
        tap("Edit goal"); type("Target weight", "80"); tap("Finish"); assertEquals(80.0, vm.data.goals.single().targetKg!!, 0.0); assertEquals(vm.today - 21, vm.data.program!!.start); touch("Back")
        tap("New goal"); tap("Gain"); type("Target weight", "88"); repeat(5) { tap("Next") }; tap("Finish"); assertEquals(2, vm.data.goals.size); assertEquals(Goal.GAIN, vm.plan!!.goal); assertTrue(vm.plan!!.targetKcal > 2000)
        touch("Back"); see("Goal history".uppercase()); shot("p15-history")
    }

    @Test fun homeAndBody() {
        setUpProfile(); live(33); shot("h01-home")
        val pager = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
        // A swipe that begins on something that can be tapped turns the page and does not tap: from the number of km, then back from the middle of the rings' place.
        fun page(n: Int) { assertEquals(Screen.Home, vm.screen); rule.onNodeWithContentDescription("Page $n of 4").assertExists() }
        for (height in listOf(0.9f, 0.4f)) for (ms in listOf(120L, 400L)) {
            pager.performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * 0.9f, this.height * height), androidx.compose.ui.geometry.Offset(width * 0.15f, this.height * height), ms) }; rule.waitForIdle(); page(2)
            pager.performTouchInput { swipeRight() }; rule.waitForIdle(); page(1)
        }
        for (i in 1..3) { pager.performTouchInput { swipeLeft() }; rule.onNodeWithContentDescription("Page ${i + 1} of 4").assertExists(); shot("h0${i + 1}-page") }
        rule.onNodeWithText("INSIGHTS").performScrollTo(); shot("h05-insights"); rule.onNodeWithText("HABITS").performScrollTo(); shot("h06-habits"); rule.onAllNodesWithText("Change this page").onLast().performScrollTo(); shot("h06-end")
        touch("Change this page"); touch("Down: Food today"); assertEquals("insights", vm.data.homeOrder.first()); touch("Down: Rings"); touch("Up: Rings")
        rule.onNode(hasContentDescription("Water") and isToggleable()).performScrollTo().performClick(); tap("Weight trend"); assertEquals(setOf("water", "i-trend"), vm.data.hidden); shot("h07-edit"); touch("Back"); rule.onNodeWithText("Water").assertDoesNotExist()
        go(Screen.NutritionPage); shot("h08-nutrition"); rule.onNodeWithText("CARB BREAKDOWN").performScrollTo(); shot("h09-nutrition-2"); tap("Fiber"); shot("h10-fiber")

        go(Screen.Body); shot("b01-body"); for ((name, v) in listOf("Neck" to "38", "Waist" to "90")) { tap(name); touch("Add for today"); type(name, v); tap("Save"); touch("Back") }
        assertEquals(2, vm.data.sizes.size); shot("b02-body"); tap("Body fat"); see("From a tape measure"); rule.onAllNodesWithText("for today", substring = true).onLast().click(); assertEquals(19.5, vm.data.bodyFat.single().percent, 1.0); shot("b03-fat"); touch("Back"); tap("Full body"); shot("b04-full")
        go(Screen.WeighDays); shot("b05-calendar"); tap("Year"); shot("b06-year"); tap("Month"); touch("${shortDate(vm.today)}, logged"); shot("b07-weigh"); type("Weight", "84.2"); tap("Save"); assertEquals(84.2, vm.data.weighIns.last().kg, 0.0)
        fun picture(c: Int) = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
        rule.runOnUiThread { vm.photos.save(vm.today - 30, Side.FRONT, picture(0xFF8899AA.toInt())); vm.photos.save(vm.today, Side.FRONT, picture(0xFF99BBAA.toInt())) 
            // The simulated Android stops if a picture is first read on another thread than this one.
            android.graphics.BitmapFactory.decodeFile(vm.photos.file(vm.today, Side.FRONT).path) }
        go(Screen.Photos); rule.waitForIdle(); Thread.sleep(500); shot("b08-photos"); touch("Add photos"); touch("Side, ${longDate(vm.today)}"); rule.runOnUiThread { vm.photos.save(vm.today, Side.SIDE, picture(0xFFCC8877.toInt())) }; rule.waitForIdle(); Thread.sleep(500); shot("b09-photo-sheet"); tap("Remove this photo"); touch("Front, ${longDate(vm.today)}"); tap("Remove this photo"); assertEquals(listOf(vm.today - 30), vm.photos.days)
        go(Screen.Weight); shot("b10-weight")
    }

    @Test fun foodByHours() {
        setUpProfile(); live(10); rule.runOnUiThread { vm.update { it.copy(foodByHour = true) }; vm.diary(vm.today) }; rule.waitForIdle(); shot("f01-hours")
        touch("Add at 10:00"); assertEquals(Meal.BREAKFAST, (vm.screen as Screen.AddFood).meal); type("Search food", "banana"); rule.waitUntil(20000) { rule.onAllNodesWithText("Banana, raw").fetchSemanticsNodes().isNotEmpty() }; tap("Banana"); tap("Add")
        assertEquals(600, vm.data.entries.last().minute); assertNull(vm.at); rule.onAllNodesWithText("Banana").onFirst().performScrollTo(); shot("f02-hours-2"); tap("Banana"); see("10:00"); shot("f03-entry"); tap("Save"); touch("Choose a day"); shot("f04-days")
        rule.runOnUiThread { vm.diary(vm.today - 1) }; rule.waitForIdle(); touch("Add at 13:00"); touch("Back"); assertNull(vm.at)
        rule.runOnUiThread { vm.log(Meal.DINNER, vm.today - 1, vm.foods.search("Banana").first(), 100.0, Source.SEARCH) }; assertEquals(Meal.DINNER.usual, vm.data.entries.last().minute)
    }

    @Test fun arabicNewPages() {
        rule.runOnUiThread { vm.update { it.copy(language = "ar") } }; setUpProfile(); live(33)
        rule.runOnUiThread { val burn = 2700; vm.update { d -> d.copy(program = Programs.retarget(FoodProgram(vm.today - 12, Diet.BALANCED, false, TrainingKind.BOTH, setOf(6, 7)), d.profile!!, Goal.LOSE, burn, vm.today - 12, 86.0), goals = listOf(GoalRecord(vm.today - 100, 84.0, Goal.GAIN, 87.0, vm.today - 30, 87.1), GoalRecord(vm.today - 30, 87.0, Goal.LOSE, 78.0)),
            sizes = listOf(BodySize(vm.today - 20, BodyPart.WAIST, 92.0), BodySize(vm.today, BodyPart.WAIST, 90.0), BodySize(vm.today, BodyPart.NECK, 38.0)), foodByHour = true) } }; rule.waitForIdle()
        rule.runOnUiThread { vm.tab(Screen.Home) }; rule.waitForIdle(); shot("ar01-home")
        val pager = rule.onAllNodes(hasScrollToIndexAction()).onFirst(); for (i in 1..3) { pager.performScrollToIndex(i); shot("ar02-page$i") }
        for ((n, x) in listOf(Screen.Strategy, Screen.Setup(SetupMode.NEW), Screen.ProgramReady(false), Screen.FirstDays, Screen.CheckIn, Screen.GoalPage, Screen.BurnPage, Screen.WeighDays, Screen.Body, Screen.BodyOverview, Screen.BodyFatPage, Screen.Photos, Screen.NutritionPage, Screen.EditHome, Screen.Diary).withIndex()) { go(x); shot("ar${n + 10}") }
    }

    // ---- version 2.3
    private fun picture(c: Int) = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
    private fun files() = vm.getApplication<FitApplication>().filesDir
    private fun addPhotos() = rule.runOnUiThread { for ((d, c) in listOf(60L to 0xFF8899AA, 30L to 0xFF99BBAA, 0L to 0xFFCC8877)) vm.photos.save(vm.today - d, Side.FRONT, picture(c.toInt())); android.graphics.BitmapFactory.decodeFile(vm.photos.file(vm.today, Side.FRONT).path) }

    @Test fun dailyBackupAndRestore() {
        setUpProfile(); live(10); addPhotos(); go(Screen.BackupPage); shot("n01-backup")
        val dir = java.nio.file.Files.createTempDirectory("tree").toFile(); File(dir, "holiday.txt").writeText("mine")
        org.robolectric.Robolectric.buildContentProvider(FolderProvider::class.java).create(android.content.pm.ProviderInfo().apply { authority = "test.docs"; exported = true; grantUriPermissions = true; readPermission = "android.permission.MANAGE_DOCUMENTS"; writePermission = readPermission })
        FolderProvider.dir = dir
        val b = vm.backups; val tree = android.provider.DocumentsContract.buildTreeDocumentUri("test.docs", "root:Backups")
        fun wait(what: () -> Boolean) = rule.waitUntil(30000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); what() }
        fun mine() = dir.list()!!.filter { it.endsWith(".backup") }.sorted()
        rule.runOnUiThread { vm.backupInto(tree) }; wait { b.last > 0 && !b.busy }; assertFalse(b.failed); assertEquals(1, mine().size); see("Backups"); rule.runOnUiThread { vm.message = null }; shot("n02-backup-on")
        // Nothing is due right after a backup, three stay, and other files are left alone.
        kotlinx.coroutines.runBlocking { b.auto() }; assertEquals(1, mine().size)
        repeat(4) { Thread.sleep(1100); kotlinx.coroutines.runBlocking { assertTrue(b.auto(now = true)) } }; assertEquals(3, mine().size); assertTrue(File(dir, "holiday.txt").exists())
        tap("Set a password"); type("Password", "kurz"); see("at least 8"); type("Password", "langes Wort"); type("Password again", "langes Wort"); shot("n03-password"); tap("Save"); wait { b.hasPassword }; wait { !b.busy && File(dir, mine().last()).readBytes().decodeToString(0, 6) == "OFFIT1" }

        val saved = vm.data; val file = android.net.Uri.fromFile(File(dir, mine().last()))
        rule.runOnUiThread { for (d in listOf(60L, 30L, 0L)) vm.photos.delete(vm.today - d, Side.FRONT); vm.photos.save(vm.today - 5, Side.SIDE, picture(1)); vm.update { AppData(profile = it.profile) } }; assertEquals(1, vm.photos.days.size)
        rule.runOnUiThread { vm.restore(file, null) }; wait { vm.locked != null }; type("Password", "falsch123"); tap("Restore"); wait { vm.wrong && !vm.reading }; shot("n04-restore"); type("Password", "langes Wort"); tap("Restore"); wait { vm.locked == null && !vm.reading }
        assertEquals(saved.entries, vm.data.entries); assertEquals(4, vm.photos.days.size); assertEquals(0, File(vm.getApplication<FitApplication>().cacheDir, "restore").list()?.size ?: 0)
        // A folder that is gone is said, and nothing is lost.
        FolderProvider.dir = File("/nowhere"); kotlinx.coroutines.runBlocking { assertFalse(b.auto(now = true)) }; assertTrue(b.failed); rule.waitForIdle(); see("did not work"); assertEquals(3, mine().size)
        tap("Remove the password"); wait { !b.hasPassword }; rule.runOnUiThread { b.stop() }
    }

    @Test fun usualPortionAndWeekPlan() {
        setUpProfile(); val rice = vm.getApplication<FitApplication>().catalogue.first { it.name == "White rice" }
        rule.runOnUiThread { for (i in 1..3) vm.log(Meal.LUNCH, vm.today - i, rice, 235.0, Source.SEARCH) }
        go(Screen.AddFood(Meal.LUNCH, vm.today)); type("Search food", "White rice"); rule.waitUntil(20000) { rule.onAllNodesWithText("White rice").fetchSemanticsNodes().size > 1 }; tap("White rice"); rule.onNode(hasContentDescription("Amount") and hasSetTextAction()).assertTextContains("235"); see("Your usual"); shot("n05-usual")
        go(Screen.WeekMeals); shot("n06-week-empty"); tap("Plan my week"); rule.waitUntil(10000) { vm.data.mealWeek != null }; shot("n07-week")
        val lunch = vm.data.mealWeek!!.on(vm.today).getValue(Meal.LUNCH); tap(lunch.label); shot("n08-planned"); tap("Something else"); assertNotEquals(lunch.id, vm.data.mealWeek!!.on(vm.today).getValue(Meal.LUNCH).id)
        val now = vm.data.mealWeek!!.on(vm.today).getValue(Meal.LUNCH); assertEquals(now.id, vm.suggestions(vm.today).first { it.meal == Meal.LUNCH }.idea.id); tap("I ate this"); assertTrue(vm.data.on(vm.today).any { it.meal == Meal.LUNCH })
        tap("Shopping list"); shot("n09-shopping"); val first = vm.toBuy().first(); tap(first.label); assertEquals(setOf(first.name), vm.data.mealWeek!!.bought); type("Add something", "Coffee"); touch("Add to the list"); assertEquals(listOf("Coffee"), vm.data.mealWeek!!.extra); shot("n10-shopping-end")
        rule.runOnUiThread { vm.diary(vm.today) }; rule.waitForIdle(); see("From your week of meals"); shot("n11-diary")
    }

    @Test fun comparePhotos() {
        setUpProfile(); live(70); addPhotos(); go(Screen.Photos); Thread.sleep(500); tap("Choose the dates"); Thread.sleep(500); see("60 days between"); shot("n12-compare"); tap("After"); Thread.sleep(500); shot("n13-pick"); touch("Front, ${longDate(vm.today - 30)}"); see("30 days between"); tap("Slider"); Thread.sleep(500); shot("n14-slider")
    }

    @Test fun coachAndEasyWeek() {
        setUpProfile(); fun w(day: Long, kg: Double, reps: Int) = Workout(day, "Push", listOf(ExerciseLog("bench", List(3) { SetLog(reps, kg) }), ExerciseLog("back_squat", List(3) { SetLog(12, 80.0) })), 40)
        rule.runOnUiThread { vm.update { d -> d.copy(trainingPlan = TrainingPlan(TrainingGoal.MUSCLE, Level.BEGINNER, Equipment.GYM, 45, listOf(PlannedDay("Push", listOf(PlannedExercise("bench", 3, 8, 12, 90), PlannedExercise("back_squat", 3, 8, 12, 90))))), workouts = (14 downTo 0).map { w(vm.today - it * 3, 60.0, 9) }) }; vm.tab(Screen.Train) }; rule.waitForIdle()
        see("Time for an easier week"); shot("n15-train"); tap("Training coach"); see("No progress in three workouts"); shot("n16-coach"); tap("Start an easy week"); assertTrue(Coach.resting(vm.data, vm.today)); touch("Back"); shot("n17-easy"); tap("Start workout")
        assertEquals(2, vm.data.draftDay!!.exercises[0].sets); see("Easy week: lighter"); shot("n17-workout")
    }

    @Test fun ramadan() {
        setUpProfile(); go(Screen.FastingPage); shot("n18-ramadan"); tap("Your city"); shot("n19-city"); tap("Berlin"); tap("Turn on for this Ramadan"); see("Begins in"); shot("n20-ramadan-on")
        rule.runOnUiThread { vm.update { it.copy(fasting = it.fasting!!.copy(start = vm.today - 3, end = vm.today + 20)) } }; rule.waitForIdle(); touch("Dawn later"); assertEquals(1, vm.data.fasting!!.dawnShift); shot("n21-fasting")
        rule.runOnUiThread { vm.tab(Screen.Home) }; rule.waitForIdle(); see("Dawn "); shot("n22-home"); rule.runOnUiThread { vm.diary(vm.today) }; rule.waitForIdle(); see("Suhoor"); see("Iftar"); shot("n23-diary")
        go(Screen.RemindersPage); see("Ramadan times are used")
    }

    @Test fun lock() {
        val real = Guard.ask; var finger = true; var asked = 0; Guard.ask = { _, done -> asked++; done(finger) }
        org.robolectric.Shadows.shadowOf(rule.activity.getSystemService(android.app.KeyguardManager::class.java)).setIsDeviceSecure(true)
        try {
            setUpProfile(); live(33); addPhotos(); go(Screen.LockPage); finger = false; tap("Photos and body data"); assertEquals(Lock.OFF, vm.data.lock); finger = true; tap("Photos and body data"); assertEquals(Lock.BODY, vm.data.lock); shot("n24-lock")
            finger = false; rule.runOnUiThread { Guard.open = false }; go(Screen.Photos); see("Locked"); rule.onNodeWithText("Compare").assertDoesNotExist(); shot("n25-locked"); val n = asked; finger = true; tap("Unlock"); assertTrue(asked > n); see("Compare"); finger = false
            rule.runOnUiThread { Guard.open = false; vm.tab(Screen.Home) }; rule.waitForIdle(); see("Locked. Tap to show"); go(Screen.WeekMeals); see("Plan seven days")
            // The whole app: what was open is still there after unlocking.
            rule.runOnUiThread { Guard.open = true; vm.update { it.copy(lock = Lock.APP) } }; go(Screen.AddFood(Meal.LUNCH, vm.today)); type("Search food", "banana"); finger = false
            rule.runOnUiThread { Guard.open = false }; rule.waitForIdle(); see("Locked"); rule.onNodeWithContentDescription("Search food").assertDoesNotExist(); finger = true; tap("Unlock"); rule.onNode(hasContentDescription("Search food") and hasSetTextAction()).assertTextContains("banana")
            // Away for longer than allowed.
            Guard.leave(); org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(30)); Guard.comeBack(1); assertTrue(Guard.open); Guard.leave(); org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(61)); Guard.comeBack(1); assertFalse(Guard.open)
        } finally { Guard.ask = real; Guard.open = false }
    }

    @Test fun arabicNewest() {
        rule.runOnUiThread { vm.update { it.copy(language = "ar") } }; setUpProfile(); live(70); addPhotos(); rule.runOnUiThread { vm.update { it.copy(fasting = Fasting(start = vm.today - 1, end = vm.today + 20, place = Ramadan.places[0])) }; vm.planWeek(vm.today, true) }; rule.waitUntil(10000) { vm.data.mealWeek != null }
        for ((n, x) in listOf(Screen.BackupPage, Screen.WeekMeals, Screen.ShoppingPage, Screen.Compare, Screen.FastingPage, Screen.Coach, Screen.LockPage, Screen.Diary, Screen.Me).withIndex()) { go(x); Thread.sleep(400); shot("arn$n") }
        rule.runOnUiThread { vm.tab(Screen.Home) }; rule.waitForIdle(); shot("arn9")
    }
}

/** A folder on the disk behind the interface that Android's folder picker hands out. */
class FolderProvider : android.provider.DocumentsProvider() {
    companion object { lateinit var dir: File }
    override fun onCreate() = true
    override fun queryRoots(p: Array<String>?) = android.database.MatrixCursor(arrayOf("root_id"))
    override fun queryDocument(id: String, p: Array<String>?) = android.database.MatrixCursor(arrayOf("document_id"))
    override fun queryChildDocuments(id: String, p: Array<String>?, sort: String?) = android.database.MatrixCursor(arrayOf("document_id"))
    override fun isChildDocument(parent: String, id: String) = true
    override fun openDocument(id: String, mode: String, s: android.os.CancellationSignal?): android.os.ParcelFileDescriptor = android.os.ParcelFileDescriptor.open(File(dir, id), android.os.ParcelFileDescriptor.parseMode(mode))
    override fun createDocument(parent: String, type: String, name: String): String { if (!File(dir, name).createNewFile()) error("exists"); return name }
    override fun renameDocument(id: String, name: String): String { File(dir, id).renameTo(File(dir, name)); return name }
    override fun deleteDocument(id: String) { File(dir, id).delete() }
}
