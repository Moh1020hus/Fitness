package app.offlinefit.core

import kotlin.test.*

class LabelParserTest {
    private fun near(a: Double, b: Double?, tol: Double = 0.06) = assertTrue(b != null && kotlin.math.abs(a - b) <= tol, "expected $a got $b")

    private val us = listOf("Nutrition Facts", "8 servings per container", "Serving size 2/3 cup (55g)", "Amount per serving", "Calories 230",
        "% Daily Value*", "Total Fat 8g 10%", "Saturated Fat 1g 5%", "Trans Fat 0g", "Cholesterol 0mg 0%", "Sodium 160mg 7%",
        "Total Carbohydrate 37g 13%", "Dietary Fiber 4g 14%", "Total Sugars 12g", "Includes 10g Added Sugars 20%", "Protein 3g",
        "Vitamin D 2mcg 10%", "Calcium 260mg 20%", "* The % Daily Value (DV) tells you how much a nutrient", "2,000 calories a day is used for general nutrition advice.")

    @Test fun usLabel() {
        val r = LabelParser.parseLines(us)
        assertEquals(Nutrients(230.0, 3.0, 37.0, 8.0, 4.0, 12.0, 1.0, 160.0), r.perServing)
        assertNull(r.per100); near(55.0, r.servingGrams); assertEquals(emptyList(), r.missing); assertEquals(emptyList(), r.warnings)
        near(418.18, r.normalisedPer100()!!.kcal)
    }

    @Test fun gReadAsNine() {
        val r = LabelParser.parseLines(us.map { it.replace("Fat 8g", "Fat 89").replace("(55g)", "(559)").replace("Protein 3g", "Protein 39").replace("Saturated Fat 1g", "Saturated Fat 19").replace("Trans Fat 0g", "Trans Fat Og") })
        near(8.0, r.perServing!!.fat); near(3.0, r.perServing!!.protein); near(37.0, r.perServing!!.carbs); near(1.0, r.perServing!!.satFat); near(55.0, r.servingGrams)
    }

    @Test fun euTwoColumns() {
        val r = LabelParser.parseLines(listOf("Nutrition information", "Typical values Per 100g Per 30g serving", "Energy 1604 kJ / 380 kcal 481kJ / 114kcal",
            "Fat 5,9g 1,8g", "of which saturates 1.0g 0.3g", "Carbohydrate 67g 20g", "of which sugars 22g 6.6g", "Fibre 8.5g 2.6g", "Protein 10g 3.0g", "Salt 0.75g 0.23g",
            "Reference intake of an average adult (8400kJ/2000kcal)"))
        near(380.0, r.per100!!.kcal); near(5.9, r.per100!!.fat); near(67.0, r.per100!!.carbs); near(300.0, r.per100!!.sodiumMg)
        near(114.0, r.perServing!!.kcal); near(1.8, r.perServing!!.fat); near(6.6, r.perServing!!.sugar); near(30.0, r.servingGrams)
    }

    @Test fun euOnly100AndKjOnSeparateLine() {
        val r = LabelParser.parseLines(listOf("Nutritional values per 100 g", "Energy 2,252 kJ", "539 kcal", "Fat 30.9 g", "of which saturated 10.6 g", "Carbohydrates 57.5 g", "of which sugars 56.3 g", "Protein 6.3 g", "Salt 0.107 g"))
        near(539.0, r.per100!!.kcal); near(30.9, r.per100!!.fat); near(10.6, r.per100!!.satFat); assertNull(r.perServing)
    }

    @Test fun kjOnlyIsConverted() = near(250.0, LabelParser.parseLines(listOf("per 100g", "Energy 1046 kJ", "Fat 10g", "Carbohydrate 30g", "Protein 10g")).per100!!.kcal, 0.1)

    @Test fun compactOneLineLabel() {
        val r = LabelParser.parseLines(listOf("Serving size 1 bar (40g) Calories 190 Total Fat 7g 9% Sat. Fat 2.5g Sodium 90mg Total Carb. 22g Fiber 3g Total Sugars 8g Protein 10g"))
        near(190.0, r.perServing!!.kcal); near(7.0, r.perServing!!.fat); near(2.5, r.perServing!!.satFat); near(22.0, r.perServing!!.carbs); near(10.0, r.perServing!!.protein)
    }

    @Test fun rowsRebuiltFromColumnsAndTilt() {
        val names = listOf("Calories", "Fat", "Carbohydrate", "Protein"); val vals = listOf("200", "8g", "20g", "12g")
        val flat = names.mapIndexed { i, n -> OcrWord(n, 0.0, i * 30.0, 100.0, i * 30.0 + 20) } + vals.mapIndexed { i, n -> OcrWord(n, 400.0, i * 30.0, 440.0, i * 30.0 + 20) }
        near(12.0, LabelParser.parse(flat).perServing!!.protein)
        val t = Math.toRadians(6.0)
        val tilted = flat.map { w -> val x = w.cx * Math.cos(t) - w.cy * Math.sin(t); val y = w.cx * Math.sin(t) + w.cy * Math.cos(t); OcrWord(w.text, x - 30, y - 10, x + 30, y + 10) }
        val r = LabelParser.parse(tilted, 6.0).perServing!!
        assertEquals(listOf(200.0, 8.0, 20.0, 12.0), listOf(r.kcal, r.fat, r.carbs, r.protein))
    }

    @Test fun germanTwoColumns() {
        val r = LabelParser.parseLines(listOf("Durchschnittliche Nährwerte", "je 100 g pro Portion (30 g) %RM*", "Brennwert 2.252 kJ / 539 kcal 676 kJ / 162 kcal 8 %", "Fett 30,9 g 9,3 g 13 %",
            "davon gesättigte Fettsäuren 10,6 g 3,2 g 16 %", "Kohlenhydrate 57,5 g 17,3 g 7 %", "davon Zucker 56,3 g 16,9 g 19 %", "Ballaststoffe 3,4 g 1,0 g", "Eiweiß 6,3 g 1,9 g 4 %", "Salz 0,107 g 0,03 g 1 %",
            "* Referenzmenge für einen durchschnittlichen Erwachsenen (8400 kJ / 2000 kcal)"))
        val n = r.per100!!; near(539.0, n.kcal); near(30.9, n.fat); near(10.6, n.satFat); near(57.5, n.carbs); near(56.3, n.sugar); near(3.4, n.fiber); near(6.3, n.protein); near(42.8, n.sodiumMg)
        near(162.0, r.perServing!!.kcal); near(1.9, r.perServing!!.protein); near(30.0, r.servingGrams); assertTrue(r.solid)
    }
    @Test fun germanVariants() {
        val a = LabelParser.parseLines(listOf("Nährwertangaben", "Brennwert kJ/kcal 265/63", "Fett 0,2g", "davon ges. Fettsäuren 0,1g", "Kohlenhydrate 4,0g", "davon Zucker 4,0g", "EiweiB 11g", "Salz 0,09g"))
        near(63.0, a.per100!!.kcal); near(11.0, a.per100!!.protein); near(0.2, a.per100!!.fat); assertTrue(a.solid)
        val b = LabelParser.parseLines(listOf("100 g enthalten:", "Energie 1.523 kJ", "360 kcal", "Fett", "1,5 g", "davon", "gesättigte Fettsäuren", "0,3 g", "Kohlenhydrate", "72 g", "davon Zucker", "3,2 g", "Eiweiss", "12 g", "Salz", "0,01 g"))
        near(360.0, b.per100!!.kcal); near(1.5, b.per100!!.fat); near(0.3, b.per100!!.satFat); near(72.0, b.per100!!.carbs); near(12.0, b.per100!!.protein)
        val c = LabelParser.parseLines(listOf("Nährwerte/Nutrition/Valeurs nutritionnelles per/pro/pour 100 ml", "Energie/Energy 180 kJ/42 kcal", "Fett/Fat/Matières grasses 0 g", "davon gesättigte Fettsäuren/of which saturates/dont acides gras saturés 0 g",
            "Kohlenhydrate/Carbohydrate/Glucides 10,6 g", "davon Zucker/of which sugars/dont sucres 10,6 g", "Eiweiß/Protein/Protéines 0 g", "Salz/Salt/Sel 0 g"))
        near(42.0, c.per100!!.kcal); near(10.6, c.per100!!.carbs); near(0.0, c.per100!!.fat); assertTrue(c.missing.isEmpty())
    }
    @Test fun arabicLabel() {
        val lines = listOf("القيمة الغذائية لكل 100 غ", "الطاقة ٢٢٥٢ كيلو جول / ٥٣٩ سعرة حرارية", "الدهون ٣٠٫٩ غ", "الدهون المشبعة ١٠٫٦ غ", "الكربوهيدرات ٥٧٫٥ جم", "السكريات ٥٦٫٣ جم", "ألياف غذائية ٣ غ", "البروتين ٦٫٣ غم", "الصوديوم ٤٣ ملغ")
        val n = LabelParser.parseLines(lines).per100!!
        near(539.0, n.kcal); near(30.9, n.fat); near(10.6, n.satFat); near(57.5, n.carbs); near(56.3, n.sugar); near(3.0, n.fiber); near(6.3, n.protein); near(43.0, n.sodiumMg)
        // Names on the right, numbers on the left, as printed.
        val words = lines.drop(1).flatMapIndexed { i, l -> l.split(' ').mapIndexed { k, w -> OcrWord(w, 900.0 - k * 100, i * 40.0, 980.0 - k * 100, i * 40.0 + 24) } }
        near(6.3, LabelParser.parse(words).per100!!.protein); near(539.0, LabelParser.parse(words).per100!!.kcal)
    }
    @Test fun sidewaysPhoto() {
        val names = listOf("Brennwert", "Fett", "Kohlenhydrate", "Eiweiß"); val vals = listOf("245 kcal", "9 g", "20 g", "21 g")
        val upright = names.mapIndexed { i, n -> OcrWord(n, 0.0, i * 30.0, 200.0, i * 30.0 + 20) } + vals.mapIndexed { i, n -> OcrWord(n, 400.0, i * 30.0, 460.0, i * 30.0 + 20) }
        val turned = upright.map { w -> val x = -w.cy; val y = w.cx; val hw = w.height / 2; val hh = (w.right - w.left) / 2; OcrWord(w.text, x - hw, y - hh, x + hw, y + hh) }
        near(21.0, LabelParser.parse(turned, 90.0).per100!!.protein); near(9.0, LabelParser.parse(turned, 90.0).per100!!.fat)
    }

    @Test fun nonLabelIsRejected() = assertFalse(LabelParser.parseLines(listOf("Fresh milk", "Best before 12 2026", "Keep cold")).found)
    @Test fun wrongNumbersAreFlagged() = assertTrue(LabelParser.parseLines(listOf("Calories 500", "Fat 1g", "Carbohydrate 5g", "Protein 2g")).warnings.isNotEmpty())
}

class PlannerTest {
    private val p = Profile(Sex.MALE, 1996, 180.0, 85.0, Activity.MODERATE, Goal.LOSE, 0.5, 78.0)
    @Test fun knownBmr() = assertEquals(1830.0, Planner.bmr(Sex.MALE, 30, 180.0, 85.0))
    @Test fun loseMaintainGain() {
        val l = Planner.plan(p, 2026); val m = Planner.plan(p.copy(goal = Goal.MAINTAIN), 2026); val g = Planner.plan(p.copy(goal = Goal.GAIN, targetWeightKg = 90.0), 2026)
        assertEquals(2837, m.targetKcal.let { m.maintenanceKcal }); assertEquals(2290, l.targetKcal); assertEquals(3390, g.targetKcal)
        assertEquals(14, l.weeksToTarget); assertEquals(10, g.weeksToTarget)
        assertTrue(kotlin.math.abs(l.proteinG * 4 + l.carbsG * 4 + l.fatG * 9 - l.targetKcal) < 15)
    }
    @Test fun unsafePaceIsSlowed() {
        val r = Planner.plan(Profile(Sex.FEMALE, 1980, 155.0, 55.0, Activity.SEDENTARY, Goal.LOSE, 1.0), 2026)
        assertTrue(r.targetKcal >= 1200); assertTrue(r.notes.isNotEmpty()); assertTrue(r.weeklyChangeKg > -0.4)
    }
    @Test fun noCutWhenUnderweightOrMinor() {
        assertEquals(Goal.MAINTAIN, Planner.plan(p.copy(weightKg = 55.0), 2026).goal)
        assertEquals(Goal.MAINTAIN, Planner.plan(p.copy(birthYear = 2011), 2026).goal)
    }
    @Test fun smoothLineRunsThroughTheMiddle() {
        val w = (0..9L).map { WeighIn(it, if (it % 2 == 0L) 80.0 else 81.0) }
        assertTrue(WeightTrend.smooth(w).all { it.kg in 80.3..80.7 })
    }
    @Test fun trend() {
        val w = (0..4).map { WeighIn(100L + it * 7, 85 - it * 0.2) }
        val t = WeightTrend.kgPerWeek(w, 128)!!
        assertEquals(-0.2, t, 1e-6); assertEquals(-250, WeightTrend.suggestedAdjustment(t, -0.5)); assertNull(WeightTrend.suggestedAdjustment(t, -0.25))
        assertNull(WeightTrend.kgPerWeek(w.take(3), 128))
    }
}

class TrainingTest {
    @Test fun everyCombinationIsUsable() {
        for (g in TrainingGoal.entries - TrainingGoal.CUSTOM) for (l in Level.entries) for (q in Equipment.entries) for (d in 1..6) for (m in listOf(30, 45, 60)) {
            val plan = TrainingPlanner.create(g, l, q, d, m); val at = "$g $l $q $d $m"
            assertEquals(d, plan.days.size, at); assertEquals(d, plan.days.map { it.name }.distinct().size.let { if (g == TrainingGoal.ENDURANCE) d else it }, at)
            for (day in plan.days) {
                assertTrue(day.exercises.size >= if (g == TrainingGoal.ENDURANCE) 1 else 4, "$at ${day.name} ${day.exercises.size}")
                assertEquals(day.exercises.size, day.exercises.distinctBy { it.exerciseId }.size)
                day.exercises.forEach { val e = ExerciseLibrary[it.exerciseId]!!; assertTrue(q.covers(e.equipment) && e.minLevel <= l && e.auto); assertTrue(it.low <= it.high) }
            }
        }
    }
    @Test fun idsUnique() = assertEquals(ExerciseLibrary.all.size, ExerciseLibrary.all.distinctBy { it.id }.size)
    @Test fun progression() {
        val pe = PlannedExercise("bench", 3, 8, 12, 90); val e = ExerciseLibrary["bench"]!!
        fun h(vararg reps: Int) = listOf(Workout(1, "Push", listOf(ExerciseLog("bench", reps.map { SetLog(it, 50.0) }))))
        assertEquals(52.5, Progression.next(pe, e, h(12, 12, 12)).weightKg); assertEquals(8, Progression.next(pe, e, h(12, 12, 12)).amount)
        assertEquals(10, Progression.next(pe, e, h(11, 10, 9)).amount); assertEquals(45.0, Progression.next(pe, e, h(7, 5, 4)).weightKg)
        assertEquals(60.0, Progression.oneRepMax(SetLog(6, 50.0)))
    }
}

class DataTest {
    @Test fun roundTripAndNextDay() {
        val plan = TrainingPlanner.create(TrainingGoal.MUSCLE, Level.BEGINNER, Equipment.GYM, 3, 45)
        var d = AppData(profile = Profile(Sex.FEMALE, 1990, 165.0, 60.0, Activity.LIGHT, Goal.GAIN), trainingPlan = plan).withWeighIn(WeighIn(5, 61.0)).withWeighIn(WeighIn(5, 62.0))
        assertEquals(d, AppData.fromJson(d.toJson())); assertEquals(1, d.weighIns.size); assertEquals(62.0, d.currentProfile!!.weightKg)
        assertEquals(0, d.nextTrainingDay()); d = d.copy(workouts = listOf(Workout(1, "Full body C", emptyList()))); assertEquals(0, d.nextTrainingDay())
        d = d.copy(workouts = d.workouts + Workout(2, "Full body A", emptyList())); assertEquals(1, d.nextTrainingDay())
    }
    @Test fun foodSearch() {
        val db = FoodDatabase.parseTsv(sequenceOf("1\tApple pie, slice\t237\t2\t34\t11", "2\tApples, raw\t52\t0.3\t14\t0.2\t2.4\t10\t0\t1\t1 medium=182|1 cup=109", "3\tPineapple\t50\t1\t13\t0"))
        assertEquals("2", db.search("apple").first().id); assertEquals(2, db.search("apples").size); assertEquals(182.0, db["2"]!!.portions[0].grams)
        assertEquals(94.64, db["2"]!!.forGrams(182.0).kcal, 0.01)
    }
}

class MealsAndHistoryTest {
    private fun asset(n: String) = java.io.File("../app/src/main/assets/$n").readLines().asSequence()
    private val catalogue = FoodDatabase.parseCatalogue(asset("catalogue.tsv"))
    private val meals = MealPlanner.load(asset("meals.txt"), catalogue.associateBy { it.name })
    private val base = AppData(profile = Profile(Sex.MALE, 1996, 180.0, 85.0, Activity.MODERATE, Goal.LOSE, 0.5))

    @Test fun catalogueIsUsable() {
        assertTrue(catalogue.size > 300); assertEquals(catalogue.size, catalogue.distinctBy { it.id }.size); assertTrue(catalogue.all { !it.nameAr.isNullOrBlank() && it.portions[0].grams > 0 })
        val banana = catalogue.first { it.name == "Banana" }; assertTrue(banana.per100.kcal in 85.0..100.0)
        val db = FoodDatabase(catalogue); assertEquals("Banana", db.search("موز").first().name); assertEquals("Banana", db.search("banan").first().name); assertEquals("Eggplant, grilled", db.search("باذنجان").first().name)
    }
    @Test fun aDayOfSuggestionsMeetsThePlan() {
        for (goal in Goal.entries) for (kg in listOf(55.0, 85.0, 110.0)) for (day in 20000L..20013L) {
            val d = base.copy(profile = base.profile!!.copy(goal = goal, weightKg = kg)); val plan = Planner.plan(d.profile!!, 2026)
            val s = meals.suggest(d, plan, day, emptyMap(), Meal.entries); val n = s.map { it.idea.nutrients }.total()
            assertEquals(4, s.size); assertTrue(kotlin.math.abs(n.kcal - plan.targetKcal) < plan.targetKcal * 0.12, "$goal $kg $day ${n.kcal} for ${plan.targetKcal}")
            assertTrue(n.protein > plan.proteinG * 0.7, "$goal $kg $day protein ${n.protein} for ${plan.proteinG}")
        }
    }
    @Test fun suggestionsFollowWhatWasEatenAndHistory() {
        val plan = Planner.plan(base.profile!!, 2026)
        val a = meals.suggest(base, plan, 20000, emptyMap(), Meal.entries); assertEquals(a, meals.suggest(base, plan, 20000, emptyMap(), Meal.entries))
        assertNotEquals(a[0].idea.id, meals.suggest(base, plan, 20000, mapOf(Meal.BREAKFAST to 1), Meal.entries)[0].idea.id)
        val skyr = Food("s1", "Skyr", Nutrients(63.0, 11.0, 4.0, 0.2), nameAr = null); var d = base
        repeat(3) { d = d.remember(skyr, Source.LABEL, 300.0, it.toLong()); d = d.copy(entries = d.entries + FoodEntry(it.toLong(), 19990L + it, Meal.SNACK, "Skyr", "300 g", skyr.forGrams(300.0), Source.LABEL, foodId = "s1", grams = 300.0)) }
        assertEquals(1, d.history.size); assertEquals(3, d.history[0].count)
        assertTrue((0..11).any { meals.suggest(d, plan, 20000, mapOf(Meal.SNACK to it), listOf(Meal.SNACK))[0].idea.id == "h-s1" })
        val full = base.copy(entries = listOf(FoodEntry(1, 20000, Meal.LUNCH, "Feast", "", Nutrients(plan.targetKcal.toDouble(), 150.0), Source.MANUAL)))
        assertTrue(meals.suggest(full, plan, 20000, emptyMap(), listOf(Meal.DINNER)).isEmpty())
    }
    @Test fun version1DataStillLoads() {
        val v1 = """{"version":1,"profile":{"sex":"MALE","birthYear":1996,"heightCm":180.0,"weightKg":85.0,"activity":"MODERATE","goal":"LOSE"},"entries":[{"id":1,"epochDay":5,"meal":"LUNCH","name":"Rice","amount":"100 g","nutrients":{"kcal":130.0},"source":"SEARCH"}],
            "myFoods":[{"id":"my1","name":"Bar","per100":{"kcal":400.0},"portions":[{"label":"1 serving","grams":40.0}]}],"trainingPlan":{"goal":"MUSCLE","level":"BEGINNER","equipment":"GYM","minutes":45,"days":[{"name":"Full body A","exercises":[]}]}}"""
        val d = AppData.fromJson(v1); assertEquals("Bar", d.history.single().food.name); assertEquals(40.0, d.history[0].grams); assertEquals(1, d.entries.size); assertEquals("Build muscle", d.trainingPlan!!.label)
    }
}

class IdeasTest {
    @Test fun ideasAndArabicAreComplete() {
        for (i in WorkoutIdeas.all) for (x in i.exercises) { val e = assertNotNull(ExerciseLibrary[x.exerciseId], "${i.id} ${x.exerciseId}"); assertTrue(i.equipment.covers(e.equipment), "${i.id} ${e.id}"); assertTrue(x.low <= x.high) }
        for (p in WorkoutIdeas.programs) { val plan = p.toPlan(1); assertEquals(p.sessions.size, plan.days.size); assertTrue(p.sessions.all { p.equipment.covers(WorkoutIdeas[it].equipment) }) }
        val latin = Regex("[A-Za-z]{3,}")
        Lang.arabic = true
        try {
            for (e in ExerciseLibrary.all) for (s in listOf(e.name, e.how, e.muscles)) assertFalse(latin.containsMatchIn(s), "${e.id}: $s")
            assertEquals("الجزء العلوي أ", dayLabel("Upper body A")); assertEquals("الدفع 2", dayLabel("Push 2")); assertEquals("My day", dayLabel("My day"))
            assertTrue(ExerciseLibrary["pullup"]!!.matches("عقله")); assertTrue(ExerciseLibrary["pullup"]!!.matches("pull"))
        } finally { Lang.arabic = false }
    }
    @Test fun restedMusclesComeFirst() {
        val fresh = WorkoutIdeas.suggest(emptyList(), Equipment.GYM, Level.ADVANCED, 100); assertEquals(4, fresh.size)
        fun w(day: Long, vararg ids: String) = Workout(day, "x", ids.map { ExerciseLog(it, listOf(SetLog(8))) })
        val s = WorkoutIdeas.suggest(listOf(w(99, "bench"), w(98, "pullup"), w(92, "back_squat"), w(99, "plank"), w(99, "bike"), w(99, "cobra")), Equipment.GYM, Level.INTERMEDIATE, 100)
        assertTrue(s[0].first.group == IdeaGroup.LEGS || s[0].first.id == "cali_legs", s[0].first.id); assertTrue("8 days" in s[0].second)
        assertTrue(WorkoutIdeas.suggest(emptyList(), Equipment.NONE, Level.BEGINNER, 100).all { it.first.equipment == Equipment.NONE })
    }
    @Test fun plansCanBeSwapped() {
        val a = WorkoutIdeas.programs[0].toPlan(1); val b = WorkoutIdeas.programs[1].toPlan(2)
        val d = AppData(trainingPlan = a).withActivePlan(b); assertEquals(b, d.trainingPlan); assertEquals(listOf(a), d.otherPlans)
        assertEquals(listOf(b), d.withActivePlan(a).otherPlans)
    }
}

/** Words and boxes that ML Kit returned on Android for the label pictures of the app tests. */
class RealReadingTest {
    private fun parse(name: String, off: Double = 0.0): LabelResult {
        val rows = javaClass.getResource("/$name.tsv")!!.readText().lines().filter { it.isNotBlank() }.map { it.split('\t') }
        // The app takes the middle of the angles that ML Kit reports.
        val angles = rows.filter { it[5].length > 3 }.map { it[0].toDouble() }.sorted()
        val r = LabelParser.parse(rows.map { OcrWord(it[5], it[1].toDouble(), it[2].toDouble(), it[3].toDouble(), it[4].toDouble()) }, angles[angles.size / 2] + off)
        println("$name $off $r"); return r
    }
    private fun check(n: Nutrients?, vararg want: Double) = assertEquals(want.toList(), n?.let { listOf(it.kcal, it.protein, it.carbs, it.fat, it.satFat, it.sugar) })
    @Test fun germanLabels() {
        for (n in listOf("label_de", "label_de_dim", "label_de_sideways")) for (off in listOf(-2.0, 0.0, 2.0)) {
            val r = parse(n, off)
            check(r.per100, 539.0, 6.3, 57.5, 30.9, 10.6, 56.3); check(r.perServing, 162.0, 1.9, 17.3, 9.3, 3.2, 16.9); assertTrue(r.solid)
        }
    }
    @Test fun usLabel() { val r = parse("label_us"); check(r.perServing, 230.0, 3.0, 37.0, 8.0, 1.0, 12.0); assertTrue(r.solid) }
}

class NewFeaturesTest {
    private val products = ProductList(java.nio.ByteBuffer.wrap(java.io.File("../app/src/main/assets/products.bin").readBytes()))
    private fun workout(day: Long, min: Int) = Workout(day, "x", listOf(ExerciseLog("bench", listOf(SetLog(8, 60.0)))), min)

    @Test fun barcodes() {
        val nutella = products.find("4008400401621")!!; assertEquals(539.0, nutella.per100.kcal); assertEquals(30.9, nutella.per100.fat); assertTrue(nutella.portions.isNotEmpty())
        assertEquals("b-4000417025005", products.find("4000417025005")!!.id); assertEquals(372.0, products.find("20003166")!!.per100.kcal)
        assertNull(products.find("4008400401622")); assertNull(products.find("abc")); assertNull(products.find("0000000000000")); assertNull(products.find("99999999999999"))
        assertTrue(ProductList.valid("4008400401621")); assertFalse(ProductList.valid("4008400401622")); assertTrue(ProductList.valid("20003166"))
        assertEquals(ProductList.idOf("012345678905"), ProductList.idOf("0012345678905"))
    }
    @Test fun productSearch() {
        val t = System.nanoTime(); val r = products.search("skyr natur"); println("search ${(System.nanoTime() - t) / 1_000_000} ms ${r.take(4).map { it.name }}")
        assertTrue(r.size > 5 && r.all { "skyr" in it.name.lowercase() }); assertTrue(products.search("a").isEmpty()); assertTrue(products.search("Müsli").isNotEmpty()); assertTrue(products.search("skyr") { true }.isEmpty())
    }
    @Test fun steps() {
        val h = 3_600_000L; val d = 24 * h
        var m = MoveLog().counted(5000, 10 * d + 8 * h, 10, 10 * d); assertEquals(0, m[10].steps)
        m = m.counted(6000, 10 * d + 9 * h, 10, 10 * d); assertEquals(1000, m[10].steps)
        m = m.counted(300, 10 * d + 21 * h, 10, 10 * d); assertEquals(1300, m[10].steps)
        m = m.counted(900, 11 * d + 3 * h, 11, 11 * d); assertEquals(1600, m[10].steps); assertEquals(300, m[11].steps)
        m = m.shared(11, 4000, 3.1, 210); assertEquals(4000, m[11].steps); assertEquals(m, MoveLog.fromJson(m.toJson()))
        assertEquals(0, Burned.bySteps(1500, 80.0)); assertEquals(365, Burned.bySteps(10000, 80.0)); assertEquals(240, Burned.byWorkout(workout(11, 60), 80.0)); assertEquals(454, Burned.on(11, DayMoves(shared = 6700, activeKcal = 210), listOf(workout(11, 60)), 80.0))
        val p = Profile(Sex.MALE, 1996, 180.0, 80.0, Activity.MODERATE, Goal.MAINTAIN); assertTrue(Planner.plan(p, 2026, 0).targetKcal < Planner.plan(p, 2026).targetKcal); assertEquals(300, Planner.plan(p, 2026, 300).maintenanceKcal - Planner.plan(p, 2026, 0).maintenanceKcal)
    }
    @Test fun reminders() {
        fun at(day: Int, h: Int, m: Int = 0) = java.time.LocalDateTime.of(2026, 12, day, h, m) // 28 December 2026 is a Monday
        assertNull(Reminders.next(AppData(reminders = Reminder.defaults), at(28, 9)))
        val on = Reminder.defaults.map { it.copy(on = true) }
        assertEquals(at(28, 7, 30), Reminders.next(AppData(reminders = on), at(28, 5))); assertEquals(at(28, 12, 0), Reminders.next(AppData(reminders = on), at(28, 10))); assertEquals(at(29, 8), Reminders.next(AppData(reminders = on), at(28, 20)))
        assertEquals(java.time.LocalDateTime.of(2027, 1, 4, 7, 30), Reminders.next(AppData(reminders = on.filter { it.kind == ReminderKind.WEIGH_IN }), at(28, 7, 30)))
        val d = AppData(reminders = on); val day = at(28, 0).toLocalDate().toEpochDay()
        assertEquals(listOf(ReminderKind.TRAINING, ReminderKind.WATER), Reminders.due(d, at(28, 18, 2)).map { it.kind }.sorted().reversed()); assertTrue(Reminders.due(d.copy(water = mapOf(day to 2500), workouts = listOf(workout(day, 30))), at(28, 18)).isEmpty())
    }
    @Test fun savedMealsAndOldData() {
        val m = SavedMeal(1, "Pasta", listOf(MealItem(Food("a", "a", Nutrients(100.0, 10.0)), 200.0), MealItem(Food("b", "b", Nutrients(50.0)), 100.0)), 2.0); assertEquals(125.0, m.perServing.kcal); assertEquals(10.0, m.perServing.protein)
        val d = AppData(savedMeals = listOf(m), water = mapOf(5L to 250)); assertEquals(d, AppData.fromJson(d.toJson())); assertEquals(Look.DARK, AppData.fromJson("{\"version\":2}").look)
    }
    @Test fun figuresStandOnTheFloor() {
        val moves = Move.load(java.io.File("../app/src/main/assets/moves.txt").readLines().asSequence())
        val sunk = ExerciseLibrary.all.mapNotNull { e ->
            val m = moves.getValue(e.id)
            if (m.view == View.TOP) null else (0..m.span * 8).minOf { i -> m.at(i / 8.0).let { b -> (b.knees + b.ankles + b.hands + b.elbows + b.head + b.hip).minOf { it.y } } }.takeIf { it < -2 }?.let { "${e.id} %.1f".format(it) }
        }
        assertEquals(emptyList<String>(), sunk)
    }
}

class ProgramTest {
    private val man = Profile(Sex.MALE, 1996, 180.0, 85.0, Activity.MODERATE, Goal.LOSE, 0.5, 78.0)
    private val base = Planner.plan(man, 2026)
    private val monday = java.time.LocalDate.of(2026, 1, 5).toEpochDay()
    private fun program(diet: Diet = Diet.BALANCED, high: Set<Int> = emptySet(), low: Boolean = false, burn: Int = 2800) =
        Programs.retarget(FoodProgram(monday, diet, low, TrainingKind.BOTH, high, ProteinLevel.HIGH), man, Goal.LOSE, burn, monday, 85.0)

    @Test fun macrosAddUpForEveryDiet() = Diet.entries.forEach { diet ->
        val w = Programs.plan(base, man, program(diet), monday)
        assertEquals(2250, w.targetKcal); assertEquals(170, w.proteinG)
        assertEquals(w.targetKcal.toDouble(), w.proteinG * 4.0 + w.carbsG * 4 + w.fatG * 9, 12.0, diet.name)
        if (diet == Diet.KETO) assertEquals(30, w.carbsG)
        if (diet == Diet.LOW_FAT) assertTrue(w.fatG < 55)
    }

    @Test fun shiftedWeekKeepsItsAverageAndFloor() {
        val g = program(high = setOf(6, 7))
        val week = (0..6L).map { Programs.plan(base, man, g, monday + it).targetKcal }
        assertEquals(2250.0, week.average(), 6.0); assertTrue(week[5] > week[0] + 300)
        assertTrue((1..7).all { Programs.shifted(1500, it, setOf(6), 1500) >= 1500 })
    }

    @Test fun floorsHold() {
        assertEquals(1500, Programs.weekly(man.copy(weeklyRateKg = 1.0), Goal.LOSE, 1800, false))
        assertEquals(1200, Programs.weekly(man.copy(weeklyRateKg = 1.0), Goal.LOSE, 1800, true))
        assertEquals(1000, Programs.weekly(man.copy(sex = Sex.FEMALE, weeklyRateKg = 1.0), Goal.LOSE, 1500, true))
    }

    /** Someone who burns 2500 while the formula says 2900, with a scale that jumps about. */
    private fun life(days: Int, eats: Int = 2000, burns: Int = 2500): AppData {
        val r = java.util.Random(4)
        return AppData(
            entries = (0 until days).map { FoodEntry(it.toLong(), monday + it, Meal.LUNCH, "x", "", Nutrients(eats + r.nextGaussian() * 200), Source.MANUAL) },
            weighIns = (0..days).map { WeighIn(monday + it, 85 - it * (burns - eats) / 7700.0 + r.nextGaussian() * 0.4) },
        )
    }

    @Test fun learnsTheRealBurn() {
        assertEquals(2900, Expenditure.on(monday + 2, life(2), 2900).kcal)
        val week = Expenditure.on(monday + 7, life(7), 2900); val month = Expenditure.on(monday + 28, life(28), 2900)
        assertTrue(week.trust < 0.3 && month.trust > 0.7, "$week $month")
        assertEquals(2500.0, month.kcal.toDouble(), 170.0)
        // Days that were barely logged do not count as fasting.
        val gaps = life(28).let { d -> d.copy(entries = d.entries.mapIndexed { i, e -> if (i % 4 == 0) e.copy(nutrients = Nutrients(300.0)) else e }) }
        assertEquals(2500.0, Expenditure.on(monday + 28, gaps, 2900).kcal.toDouble(), 250.0)
    }

    @Test fun checkInsComeOnMondays() {
        val g = program(); assertEquals(monday + 7, g.nextCheck())
        assertEquals(monday + 14, g.copy(lastCheck = monday + 5).nextCheck()) // Saturday: the Monday after next
        val after = Programs.retarget(g, man, Goal.LOSE, 2300, monday + 7, 84.5, 250)
        assertEquals(2000, after.on(monday + 8).kcal); assertEquals(2250, after.on(monday + 3).kcal); assertEquals(monday + 14, after.nextCheck())
    }

    @Test fun goalsStreaksAndTimes() {
        val d = AppData().withGoal(GoalRecord(1, 90.0, Goal.LOSE, 80.0)).withGoal(GoalRecord(1, 90.0, Goal.LOSE, 79.0)).withGoal(GoalRecord(40, 86.0, Goal.GAIN, 88.0))
        assertEquals(2, d.goals.size); assertEquals(79.0, d.goals[0].targetKg); assertEquals(86.0, d.goals[0].endKg); assertEquals(Goal.GAIN, d.goalNow!!.goal)
        assertEquals(3, Habits.streak(setOf(8, 9, 10, 5), 11)); assertEquals(0, Habits.streak(setOf(8), 11))
        val noon = java.time.LocalDate.of(2026, 1, 5).atTime(12, 20).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        fun e(day: Long, minute: Int?) = FoodEntry(noon, day, Meal.DINNER, "x", "", Nutrients(), Source.MANUAL, minute = minute)
        assertEquals(740, e(monday, null).time(java.time.ZoneOffset.UTC)); assertEquals(19 * 60, e(monday - 1, null).time(java.time.ZoneOffset.UTC)); assertEquals(5, e(monday, 5).time())
        // Data from 2.1 gets the new reminder and keeps the old ones.
        val old = AppData(reminders = Reminder.defaults.dropLast(1).map { it.copy(on = true) })
        val now = AppData.fromJson(old.toJson()); assertEquals(ReminderKind.entries.size, now.reminders.size); assertEquals(6, now.reminders.count { it.on })
    }

    @Test fun dayPlansFollowTheProgramAndTheSteps() {
        val d = AppData(profile = man, program = program(), followActivity = true)
        val usual = DayPlans(d, 2026) { 300 }; val busy = DayPlans(d, 2026) { if (it == monday + 20) 700 else 300 }
        assertEquals(2250, usual.of(monday + 20)!!.targetKcal); assertEquals(2650, busy.of(monday + 20)!!.targetKcal)
        assertEquals(Planner.plan(man, 2026, 300), usual.of(monday - 1))
        // Weight loss stops when the weight is already low.
        val thin = d.copy(weighIns = listOf(WeighIn(monday, 58.0)))
        assertEquals(2800, DayPlans(thin, 2026) { 300 }.of(monday + 1)!!.targetKcal)
        assertEquals(thin, AppData.fromJson(thin.toJson()))
    }

    @Test fun bodyFatFromTape() {
        fun s(part: BodyPart, cm: Double) = BodySize(1, part, cm)
        assertNull(BodyFatEstimate.fromTape(man, listOf(s(BodyPart.WAIST, 90.0))))
        assertEquals(19.5, BodyFatEstimate.fromTape(man, listOf(s(BodyPart.WAIST, 90.0), s(BodyPart.NECK, 38.0)))!!, 1.0)
        assertEquals(27.0, BodyFatEstimate.fromTape(man.copy(sex = Sex.FEMALE, heightCm = 165.0), listOf(s(BodyPart.WAIST, 74.0), s(BodyPart.NECK, 32.0), s(BodyPart.HIPS, 98.0)))!!, 2.0)
    }
}
