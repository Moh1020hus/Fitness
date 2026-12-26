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
        for (g in TrainingGoal.entries) for (l in Level.entries) for (q in Equipment.entries) for (d in 1..6) for (m in listOf(30, 45, 60)) {
            val plan = TrainingPlanner.create(g, l, q, d, m); val at = "$g $l $q $d $m"
            assertEquals(d, plan.days.size, at); assertEquals(d, plan.days.map { it.name }.distinct().size.let { if (g == TrainingGoal.ENDURANCE) d else it }, at)
            for (day in plan.days) {
                assertTrue(day.exercises.size >= if (g == TrainingGoal.ENDURANCE) 1 else 4, "$at ${day.name} ${day.exercises.size}")
                assertEquals(day.exercises.size, day.exercises.distinctBy { it.exerciseId }.size)
                day.exercises.forEach { val e = ExerciseLibrary[it.exerciseId]!!; assertTrue(e.equipment <= q && e.minLevel <= l); assertTrue(it.low <= it.high) }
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
