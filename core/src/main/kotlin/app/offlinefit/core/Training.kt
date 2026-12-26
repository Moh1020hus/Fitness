package app.offlinefit.core

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
enum class TrainingGoal(val label: String, val detail: String) {
    MUSCLE("Build muscle", "Moderate weights, 8 to 12 reps"),
    STRENGTH("Get stronger", "Heavy main lifts, low reps, long rests"),
    FAT_LOSS("Burn fat", "Higher reps, short rests and a cardio finish"),
    ENDURANCE("Improve endurance", "Cardio days mixed with full-body days"),
    GENERAL("General fitness", "Balanced strength and cardio"),
    MOBILITY("Mobility", "Stretching and control, easy on the joints"),
}
@Serializable enum class Level(val label: String) { BEGINNER("Beginner"), INTERMEDIATE("Intermediate"), ADVANCED("Advanced") }
@Serializable enum class Equipment(val label: String) { NONE("No equipment"), DUMBBELLS("Dumbbells"), GYM("Full gym") }
@Serializable enum class Measure { REPS, SECONDS, MINUTES }
enum class Pattern { SQUAT, HINGE, LUNGE, H_PUSH, V_PUSH, H_PULL, V_PULL, CORE, CALVES, BICEPS, TRICEPS, SHOULDERS, CARDIO, MOBILITY }

data class Exercise(
    val id: String, val name: String, val pattern: Pattern, val equipment: Equipment, val minLevel: Level,
    val measure: Measure, val muscles: String, val how: String,
)

@Serializable
data class PlannedExercise(val exerciseId: String, val sets: Int, val low: Int, val high: Int, val restSec: Int)
@Serializable
data class PlannedDay(val name: String, val exercises: List<PlannedExercise>)
@Serializable
data class TrainingPlan(
    val goal: TrainingGoal, val level: Level, val equipment: Equipment, val minutes: Int, val days: List<PlannedDay>,
)

@Serializable
data class SetLog(val amount: Int, val weightKg: Double = 0.0)
@Serializable
data class ExerciseLog(val exerciseId: String, val sets: List<SetLog>)
@Serializable
data class Workout(val epochDay: Long, val dayName: String, val exercises: List<ExerciseLog>, val durationMin: Int = 0) {
    val volumeKg get() = exercises.sumOf { e -> e.sets.sumOf { it.amount * it.weightKg } }
    val setCount get() = exercises.sumOf { it.sets.size }
}

object TrainingPlanner {
    fun create(goal: TrainingGoal, level: Level, equipment: Equipment, daysPerWeek: Int, minutes: Int): TrainingPlan {
        val days = daysPerWeek.coerceIn(1, 6)
        val used = HashMap<String, Int>()
        val size = when { minutes <= 30 -> 4; minutes <= 45 -> 6; else -> 8 }
        val list = template(goal, days).map { (name, patterns) ->
            val picked = mutableListOf<Exercise>()
            val finisher = patterns.lastOrNull() == Pattern.CARDIO && patterns.size > 1
            val chosen = if (finisher) patterns.dropLast(1).take(size - 1) + Pattern.CARDIO else patterns.take(size)
            for (pt in chosen) {
                val e = pick(pt, level, equipment, used, picked) ?: continue
                picked += e
                used.merge(e.id, 1, Int::plus)
            }
            PlannedDay(name, picked.mapIndexed { i, e -> dose(e, goal, level, i < 2, minutes, finisher, picked.size) })
        }
        return TrainingPlan(goal, level, equipment, minutes, list)
    }

    private fun template(goal: TrainingGoal, days: Int): List<Pair<String, List<Pattern>>> {
        val p = Pattern.entries.associateBy { it.name }
        fun d(name: String, s: String) = name to s.split(' ').map { p.getValue(it) }
        val cardioTail = if (goal == TrainingGoal.FAT_LOSS || goal == TrainingGoal.GENERAL) " CARDIO" else ""
        val fullA = d("Full body A", "SQUAT H_PUSH H_PULL HINGE CORE SHOULDERS BICEPS CALVES$cardioTail")
        val fullB = d("Full body B", "HINGE V_PUSH V_PULL LUNGE CORE H_PUSH TRICEPS CALVES$cardioTail")
        val fullC = d("Full body C", "LUNGE H_PUSH V_PULL SQUAT CORE H_PULL SHOULDERS BICEPS$cardioTail")
        val upperA = d("Upper body A", "H_PUSH H_PULL V_PUSH V_PULL BICEPS TRICEPS SHOULDERS CORE$cardioTail")
        val upperB = d("Upper body B", "V_PUSH V_PULL H_PUSH H_PULL SHOULDERS TRICEPS BICEPS CORE$cardioTail")
        val lowerA = d("Lower body A", "SQUAT HINGE LUNGE CALVES CORE SQUAT HINGE CORE$cardioTail")
        val lowerB = d("Lower body B", "HINGE SQUAT LUNGE CORE CALVES HINGE LUNGE CORE$cardioTail")
        val push = d("Push", "H_PUSH V_PUSH H_PUSH TRICEPS SHOULDERS TRICEPS CORE$cardioTail")
        val pull = d("Pull", "V_PULL H_PULL V_PULL BICEPS H_PULL BICEPS CORE$cardioTail")
        val legs = d("Legs", "SQUAT HINGE LUNGE CALVES CORE SQUAT HINGE$cardioTail")
        return when (goal) {
            TrainingGoal.MOBILITY -> List(days) { d("Mobility ${it + 1}", List(8) { "MOBILITY" }.joinToString(" ")) }
            TrainingGoal.ENDURANCE -> {
                val names = listOf("Steady cardio", "Intervals", "Long cardio")
                var c = 0
                List(days) { i -> if (i % 2 == 0) d(names[c++ % 3], "CARDIO") else if (i % 4 == 1) fullA else fullB }
            }
            else -> when (days) {
                1 -> listOf(fullA)
                2 -> listOf(fullA, fullB)
                3 -> listOf(fullA, fullB, fullC)
                4 -> listOf(upperA, lowerA, upperB, lowerB)
                5 -> listOf(push, pull, legs, upperA, lowerB)
                else -> listOf(push, pull, legs, push.copy(first = "Push 2"), pull.copy(first = "Pull 2"), legs.copy(first = "Legs 2"))
            }
        }
    }

    private fun pick(pt: Pattern, level: Level, eq: Equipment, used: Map<String, Int>, today: List<Exercise>): Exercise? =
        ExerciseLibrary.all.filter { it.pattern == pt && it.equipment <= eq && it.minLevel <= level && it !in today }
            .minWithOrNull(compareBy({ used[it.id] ?: 0 }, { -it.equipment.ordinal }, { -it.minLevel.ordinal }))

    private fun dose(e: Exercise, goal: TrainingGoal, level: Level, main: Boolean, minutes: Int, finisher: Boolean, count: Int): PlannedExercise {
        val extra = when (level) { Level.BEGINNER -> 0; Level.INTERMEDIATE -> 0; Level.ADVANCED -> 1 }
        if (e.measure == Measure.MINUTES) {
            val m = if (finisher || count > 1) (minutes / 4).coerceIn(8, 20) else (minutes * 0.85).roundToInt()
            return PlannedExercise(e.id, 1, (m * 0.8).roundToInt(), m, 0)
        }
        if (e.pattern == Pattern.MOBILITY) return PlannedExercise(e.id, 2, 30, 45, 15)
        if (e.measure == Measure.SECONDS) return PlannedExercise(e.id, 3, 20, if (level == Level.BEGINNER) 40 else 60, 45)
        val small = e.pattern in setOf(Pattern.CORE, Pattern.CALVES, Pattern.BICEPS, Pattern.TRICEPS, Pattern.SHOULDERS)
        // Low reps need real load, so bodyweight moves keep higher reps in a strength plan.
        val loaded = e.equipment != Equipment.NONE
        return when (goal) {
            TrainingGoal.STRENGTH -> if (main && loaded) PlannedExercise(e.id, (if (level == Level.BEGINNER) 3 else 4) + extra, 3, 6, 180)
            else PlannedExercise(e.id, 3, 6, 10, if (small) 75 else 120)
            TrainingGoal.MUSCLE -> PlannedExercise(e.id, 3 + if (main) extra else 0, if (small) 10 else 8, if (small) 15 else 12, if (small) 60 else 90)
            TrainingGoal.FAT_LOSS -> PlannedExercise(e.id, 3, 10, 15, 45)
            TrainingGoal.ENDURANCE -> PlannedExercise(e.id, 2 + extra, 12, 20, 45)
            else -> PlannedExercise(e.id, 3, 8, 12, 60)
        }
    }
}

data class NextTarget(val weightKg: Double, val amount: Int, val advice: String)

object Progression {
    /** Epley estimate. Unreliable for long sets, so those are left out. */
    fun oneRepMax(s: SetLog): Double? =
        if (s.weightKg <= 0 || s.amount !in 1..12) null else if (s.amount == 1) s.weightKg else s.weightKg * (1 + s.amount / 30.0)

    fun lastLog(history: List<Workout>, exerciseId: String): ExerciseLog? =
        history.sortedByDescending { it.epochDay }.firstNotNullOfOrNull { w -> w.exercises.firstOrNull { it.exerciseId == exerciseId && it.sets.isNotEmpty() } }

    /** Reach the top of the range in every set, then add weight and start again at the bottom. */
    fun next(planned: PlannedExercise, exercise: Exercise, history: List<Workout>): NextTarget {
        val last = lastLog(history, planned.exerciseId)
            ?: return NextTarget(0.0, planned.low, if (exercise.equipment == Equipment.NONE) "First time: stop 2 short of your limit." else "First time: pick a weight you could lift 2 more times.")
        val weight = last.sets.maxOf { it.weightKg }
        val atWeight = last.sets.filter { it.weightKg == weight }
        val worst = atWeight.minOf { it.amount }
        val full = last.sets.size >= planned.sets
        val unit = when (exercise.measure) { Measure.REPS -> "reps"; Measure.SECONDS -> "seconds"; Measure.MINUTES -> "minutes" }
        return when {
            full && last.sets.all { it.amount >= planned.high } && weight > 0 -> {
                val step = if (exercise.pattern in setOf(Pattern.SQUAT, Pattern.HINGE) && exercise.equipment == Equipment.GYM) 5.0 else if (exercise.equipment == Equipment.DUMBBELLS) 2.0 else 2.5
                NextTarget(weight + step, planned.low, "You hit every set last time. Go up ${fmt(step)} kg.")
            }
            full && last.sets.all { it.amount >= planned.high } ->
                NextTarget(0.0, planned.high + if (exercise.measure == Measure.SECONDS) 5 else 1, "You hit every set last time. Add a little more, or go slower.")
            weight > 0 && worst < planned.low - 2 ->
                NextTarget(((weight * 0.9) / 0.5).roundToInt() * 0.5, planned.low, "Last time was too heavy. Drop about 10%.")
            else -> NextTarget(weight, (worst + 1).coerceIn(planned.low, planned.high), "Beat last time by one or two $unit.")
        }
    }

    private fun fmt(d: Double) = if (d % 1.0 == 0.0) d.toInt().toString() else d.toString()
}
