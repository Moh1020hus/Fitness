package app.offlinefit.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random
import kotlin.test.*

class NewPartsTest {
    private fun asset(n: String) = File("../app/src/main/assets/$n").readLines().asSequence()
    private val catalogue = FoodDatabase.parseCatalogue(asset("catalogue.tsv"))
    private val planner = MealPlanner.load(asset("meals.txt"), catalogue.associateBy { it.name })
    private val shopping = Shopping.load(asset("shopping.txt"))
    private val profile = Profile(Sex.MALE, 1996, 180.0, 85.0, Activity.MODERATE, Goal.LOSE, 0.5)
    private val plan = Planner.plan(profile, 2026)
    private val berlin = Ramadan.places.first { it.name == "Berlin" }
    private val zone = ZoneId.of("Europe/Berlin")
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()

    // ---- backup
    private fun folder() = java.nio.file.Files.createTempDirectory("b").toFile()
    private fun source() = folder().apply {
        File(this, "progress").mkdirs(); File(this, "pictures").mkdirs()
        File(this, "progress/20000-FRONT.jpg").writeBytes(Random(1).nextBytes(900_000)); File(this, "progress/20000-SIDE.jpg").writeBytes(ByteArray(0))
        File(this, "pictures/abc-1.jpg").writeBytes(Random(2).nextBytes(1000)); File(this, "progress/readme.txt").writeText("no")
    }
    private val data = AppData(water = mapOf(5L to 250))
    private fun bytes(root: File, key: BackupKey?) = ByteArrayOutputStream().also { Backup.write(it, data.toJson(), root, key) }.toByteArray()

    @Test fun backupWithAndWithoutPassword() {
        val root = source()
        for (pass in listOf(null, "geheim ١٢٣")) {
            val b = bytes(root, pass?.let { BackupKey.make(it) }); val to = folder()
            assertEquals(data.water, Backup.read(ByteArrayInputStream(b), pass, to).water)
            assertContentEquals(File(root, "progress/20000-FRONT.jpg").readBytes(), File(to, "progress/20000-FRONT.jpg").readBytes())
            assertContentEquals(File(root, "pictures/abc-1.jpg").readBytes(), File(to, "pictures/abc-1.jpg").readBytes()); assertTrue(File(to, "progress/20000-SIDE.jpg").exists()); assertFalse(File(to, "progress/readme.txt").exists())
        }
        assertEquals(data.water, Backup.read(ByteArrayInputStream(data.toJson().toByteArray()), null, folder()).water)
    }

    @Test fun backupRefusesWrongPasswordDamageAndCutFiles() {
        val b = bytes(source(), BackupKey.make("right"))
        assertFailsWith<WrongPassword> { Backup.read(ByteArrayInputStream(b), "wrong", folder()) }
        assertFailsWith<PasswordNeeded> { Backup.read(ByteArrayInputStream(b), null, folder()) }
        assertFails { Backup.read(ByteArrayInputStream(b.copyOf().also { it[600_000] = (it[600_000] + 1).toByte() }), "right", folder()) }
        assertFails { Backup.read(ByteArrayInputStream(b.copyOf(500_000)), "right", folder()) }
        assertFails { Backup.read(ByteArrayInputStream("hello".toByteArray()), null, folder()) }
        assertFalse(String(b, Charsets.ISO_8859_1).contains("data.json"))
    }

    @Test fun backupNeverWritesOutsideItsFolder() {
        val evil = ByteArrayOutputStream(); java.util.zip.ZipOutputStream(evil).use { z -> listOf("data.json" to data.toJson(), "../evil.jpg" to "x", "progress/../../evil.jpg" to "x").forEach { (n, t) -> z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(t.toByteArray()) } }
        val to = File(folder(), "in").apply { mkdirs() }
        Backup.read(ByteArrayInputStream(evil.toByteArray()), null, to); assertEquals(0, to.listFiles()!!.size); assertEquals(1, to.parentFile.listFiles()!!.size)
    }

    // ---- portions
    private fun AppData.withEntry(m: Meal, day: Long, f: Food, g: Double, s: Source, id: Long) = copy(entries = entries + FoodEntry(id, day, m, f.name, "", f.forGrams(g), s, foodId = f.id, grams = g))
    @Test fun usualPortion() {
        val rice = catalogue.first { it.name == "White rice" }
        var d = AppData(); listOf(150.0, 200.0, 210.0, 900.0, 200.0).forEachIndexed { i, g -> d = d.withEntry(Meal.LUNCH, i.toLong(), rice, g, Source.SEARCH, i + 1L) }
        assertEquals(200.0, Portions.usual(d, rice.id, Meal.LUNCH)); assertEquals(200.0, Portions.usual(d, rice.id, Meal.DINNER)); assertNull(Portions.usual(d, "x", null))
        d = d.withEntry(Meal.DINNER, 7, rice, 100.0, Source.SEARCH, 10).withEntry(Meal.DINNER, 8, rice, 110.0, Source.SEARCH, 11)
        assertEquals(105.0, Portions.usual(d, rice.id, Meal.DINNER)); assertEquals(200.0, Portions.usual(d, rice.id, Meal.LUNCH))
    }

    // ---- week of meals
    @Test fun weekFitsThePlanAndVaries() {
        for (cook in listOf(false, true)) {
            val w = WeekPlanner.make(planner, shopping, AppData(), 21000, 7, cook) { plan }
            assertEquals(7, w.days.size)
            w.days.forEach { d -> assertEquals(4, d.size); val n = d.values.map { it.nutrients }.total(); assertTrue(n.kcal in plan.targetKcal * 0.88..plan.targetKcal * 1.12, "${n.kcal} of ${plan.targetKcal}"); assertTrue(n.protein > plan.proteinG * 0.7, "${n.protein} of ${plan.proteinG}") }
            val things = shopping.list(w.days.flatMap { it.values }).size; println("$things things to buy " + w.days.map { d -> d.values.sumOf { it.nutrients.protein }.toInt() }); assertTrue(things <= 36, "$things things")
            if (cook) assertEquals(w.days[0][Meal.LUNCH], w.days[1][Meal.LUNCH]) else assertTrue(w.days.flatMap { it.values }.map { it.id }.toSet().size >= 16)
        }
    }

    @Test fun swapGivesSomethingElse() {
        val w = WeekPlanner.make(planner, shopping, AppData(), 21000, 7, false) { plan }; val old = w.on(21002).getValue(Meal.DINNER)
        val new = WeekPlanner.swap(planner, AppData(), w, 21002, Meal.DINNER, 1, plan)!!
        assertNotEquals(old.id, new.id); assertEquals(new, w.with(21002, Meal.DINNER, new).on(21002)[Meal.DINNER]); assertEquals(w.on(21003), w.with(21002, Meal.DINNER, new).on(21003))
        assertEquals(w, AppData.fromJson(AppData(mealWeek = w).toJson()).mealWeek)
    }

    @Test fun shoppingListKnowsEveryIdeaFood() {
        val foods = asset("meals.txt").filter { '|' in it && it[0] != '#' }.flatMap { l -> l.split('|')[3].split(';').map { it.trim().substringBeforeLast(' ') } }.toSet()
        assertEquals(emptyList(), foods.filterNot { shopping.knows(it) })
        val rice = catalogue.first { it.name == "White rice" }; val egg = catalogue.first { it.name == "Boiled egg" }; val own = Food("u-1", "My bar", rice.per100)
        val meal = PlannedMeal("x", "x", "x", listOf(MealItem(rice, 250.0), MealItem(egg, 150.0), MealItem(own, 60.0)))
        val list = shopping.list(listOf(meal, meal)).associateBy { it.name }
        assertEquals("180 g", list.getValue("White rice").amount); assertEquals("6", list.getValue("Eggs").amount); assertEquals("120 g", list.getValue("My bar").amount)
        assertEquals("1.25 kg", ToBuy("a", "a", Aisle.OTHER, 1230.0).amount)
    }

    // ---- coach
    private val bench = PlannedExercise("bench", 3, 8, 12, 90)
    private val training = TrainingPlan(TrainingGoal.MUSCLE, Level.BEGINNER, Equipment.GYM, 45, listOf(PlannedDay("Push", listOf(bench))))
    private fun bench(day: Long, kg: Double, reps: Int, easy: Boolean = false, effort: Effort? = null) = Workout(day, "Push", listOf(ExerciseLog("bench", List(3) { SetLog(reps, kg) })), 40, easy, effort)

    @Test fun coachSaysWhenToAdd() {
        fun move(vararg w: Workout) = Coach.advise(training, w.toList()).single().move
        assertEquals(CoachMove.START, move()); assertEquals(CoachMove.WEIGHT, move(bench(1, 60.0, 12))); assertEquals(CoachMove.REPS, move(bench(1, 60.0, 9)))
        assertEquals(CoachMove.STUCK, move(*(1L..6L).map { bench(it, 60.0, 9) }.toTypedArray()))
        assertEquals(CoachMove.WEIGHT, move(bench(1, 60.0, 12), bench(2, 40.0, 8, easy = true)))
    }

    @Test fun easyWeek() {
        val hard = (0 until 14).map { bench(100L - it * 3, 60.0 , 9) }
        val d = AppData(workouts = hard); assertEquals(6, Coach.hardWeeks(hard, 100)); assertNotNull(Coach.needsRest(d, 100))
        assertNull(Coach.needsRest(d.copy(easyWeek = 98), 100)); assertTrue(Coach.resting(d.copy(easyWeek = 98), 104)); assertFalse(Coach.resting(d.copy(easyWeek = 98), 105))
        assertNull(Coach.needsRest(AppData(workouts = hard.take(6)), 100))
        assertNotNull(Coach.needsRest(AppData(workouts = hard.take(6).map { it.copy(effort = Effort.HARD) }), 100))
        assertEquals(2, Coach.easy(training.days[0]).exercises[0].sets)
        assertEquals(51.0, Coach.lighter(NextTarget(62.5, 8, ""), bench, hard[0].exercises[0]).weightKg)
    }

    // ---- fasting
    private fun near(h: Int, m: Int, got: Int, tol: Int = 2) = assertTrue(kotlin.math.abs(h * 60 + m - got) <= tol, "expected $h:$m got ${got / 60}:${got % 60}")
    @Test fun sunset() {
        near(21, 33, Sun.day(day(2027, 6, 21), berlin, zone, 18.0).sunset); near(15, 54, Sun.day(day(2027, 12, 21), berlin, zone, 18.0).sunset)
        val mecca = Ramadan.places.first { it.name == "Mecca" }; near(18, 32, Sun.day(day(2027, 3, 20), mecca, ZoneId.of("Asia/Riyadh"), 18.5).sunset, 3)
        near(5, 9, Sun.day(day(2027, 3, 20), mecca, ZoneId.of("Asia/Riyadh"), 18.5).dawn, 4)
        (0L..364L).forEach { n -> Ramadan.places.forEach { p -> val x = Sun.day(day(2027, 1, 1) + n, p, ZoneId.of("UTC"), 18.0); assertTrue(x.sunset >= 0) } }
        // No real darkness in June: dawn still comes after midnight and before sunrise at 4:43.
        assertTrue(Sun.day(day(2027, 6, 21), berlin, zone, 18.0).dawn in 60..283)
    }

    @Test fun ramadanDates() {
        assertEquals(day(2027, 2, 8), Ramadan.next(day(2026, 12, 27)).first); assertTrue(Ramadan.next(day(2026, 12, 27)).count() in 29..30)
        assertEquals(day(2027, 2, 8), Ramadan.next(day(2027, 2, 20)).first); assertEquals(2028, LocalDate.ofEpochDay(Ramadan.next(day(2027, 4, 1)).first).year)
    }

    @Test fun fastingMovesMealsAndReminders() {
        val r = Ramadan.next(day(2026, 12, 27)); val f = Fasting(start = r.first, end = r.last, place = berlin); val on = Reminder.defaults.map { it.copy(on = true) }
        val d = AppData(fasting = f, reminders = on); val x = d.fastDay(r.first, zone)!!
        assertNull(d.fastDay(r.first - 1, zone)); assertEquals("Iftar", d.mealName(Meal.DINNER, r.first)); assertEquals("Dinner", d.mealName(Meal.DINNER, r.first - 1))
        assertEquals(Meal.BREAKFAST, x.at(x.dawn - 30)); assertEquals(Meal.DINNER, x.at(x.sunset + 5)); assertTrue(x.fasting(x.sunset - 1)); assertFalse(x.fasting(x.sunset))
        val today = Reminders.on(d, LocalDate.ofEpochDay(r.first)); val fast = d.fastDay(r.first)!!
        today.filter { it.first.kind in listOf(ReminderKind.WATER, ReminderKind.DINNER, ReminderKind.BREAKFAST, ReminderKind.TRAINING) }.forEach { (k, m) -> assertFalse(fast.fasting(m), "$k at $m") }
        assertTrue(today.none { it.first.kind == ReminderKind.LUNCH }); assertEquals(1, today.count { it.first.kind == ReminderKind.DINNER })
        val sunset = LocalDate.ofEpochDay(r.first).atStartOfDay().plusMinutes(fast.sunset.toLong())
        assertTrue(Reminders.due(d, sunset).any { it.kind == ReminderKind.DINNER }); assertNotNull(Reminders.next(AppData(fasting = f), sunset.minusHours(1)))
        assertTrue(x.usual(Meal.BREAKFAST) < x.dawn); listOf(Meal.DINNER, Meal.SNACK, Meal.LUNCH).forEach { assertTrue(x.usual(it) >= x.sunset) }
    }
}
