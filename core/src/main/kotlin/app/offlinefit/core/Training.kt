package app.offlinefit.core

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
enum class TrainingGoal(private val en: String, private val ar: String, private val enDetail: String, private val arDetail: String) {
    MUSCLE("Build muscle", "بناء العضلات", "Moderate weights, 8 to 12 reps", "أوزان متوسطة، من 8 إلى 12 تكرارًا"),
    STRENGTH("Get stronger", "زيادة القوة", "Heavy main lifts, low reps, long rests", "تمارين أساسية ثقيلة، تكرارات قليلة وراحة طويلة"),
    FAT_LOSS("Burn fat", "حرق الدهون", "Higher reps, short rests and a cardio finish", "تكرارات أكثر، راحة قصيرة وكارديو في النهاية"),
    ENDURANCE("Endurance", "التحمل", "Cardio days mixed with full-body days", "أيام كارديو مع أيام لكامل الجسم"),
    GENERAL("General fitness", "لياقة عامة", "Balanced strength and cardio", "توازن بين القوة والكارديو"),
    MOBILITY("Mobility", "المرونة", "Stretching and control, easy on the joints", "تمدد وتحكم، لطيف على المفاصل"),
    CUSTOM("My own", "خطتي الخاصة", "Built by you", "من تصميمك");

    val label get() = t(en, ar)
    val detail get() = t(enDetail, arDetail)
}
@Serializable
enum class Level(private val en: String, private val ar: String) {
    BEGINNER("Beginner", "مبتدئ"), INTERMEDIATE("Intermediate", "متوسط"), ADVANCED("Advanced", "متقدم");

    val label get() = t(en, ar)
}
@Serializable
enum class Equipment(private val en: String, private val ar: String) {
    NONE("No equipment", "بدون معدات"), BAR("Pull-up bar", "عارضة"), DUMBBELLS("Dumbbells", "دمبلز"), GYM("Full gym", "نادٍ كامل");

    val label get() = t(en, ar)

    /** Whether someone who has this can do an exercise that needs [other]. */
    fun covers(other: Equipment) = this == GYM || other == NONE || other == this
}
@Serializable enum class Measure { REPS, SECONDS, MINUTES }
enum class Pattern(private val en: String, private val ar: String) {
    SQUAT("Squat", "سكوات"), HINGE("Hips and hamstrings", "الورك والخلفية"), LUNGE("Single leg", "ساق واحدة"),
    H_PUSH("Chest", "الصدر"), V_PUSH("Overhead press", "الضغط العلوي"), H_PULL("Rows", "التجديف"), V_PULL("Pull-ups and pulldowns", "العقلة والسحب"),
    CORE("Core", "البطن والجذع"), CALVES("Calves", "السمانة"), BICEPS("Biceps", "البايسبس"), TRICEPS("Triceps", "الترايسبس"),
    SHOULDERS("Shoulders", "الأكتاف"), CARDIO("Cardio", "كارديو"), MOBILITY("Mobility", "المرونة");

    val label get() = t(en, ar)
}

data class Exercise(
    val id: String, private val en: String, val pattern: Pattern, val equipment: Equipment, val minLevel: Level,
    val measure: Measure, private val enMuscles: String, private val enHow: String,
    /** False for skills and specials that a generated plan should not pick by itself. */
    val auto: Boolean = true,
) {
    val name get() = t(en, ExerciseArabic.names[id]?.first ?: en)
    val how get() = t(enHow, ExerciseArabic.names[id]?.second ?: enHow)
    val muscleKeys get() = enMuscles.split(", ").map { m -> m.replaceFirstChar(Char::uppercase) }
    val muscles get() = if (Lang.arabic) enMuscles.split(", ").joinToString("، ") { ExerciseArabic.muscles[it] ?: it } else enMuscles
    fun matches(q: String) = plainArabic("$en ${ExerciseArabic.names[id]?.first} $enMuscles ${pattern.name}".lowercase()).contains(plainArabic(q.trim().lowercase()))
}

@Serializable
data class PlannedExercise(val exerciseId: String, val sets: Int, val low: Int, val high: Int, val restSec: Int)
@Serializable
data class PlannedDay(val name: String, val exercises: List<PlannedExercise>) {
    val label get() = dayLabel(name)
}
@Serializable
data class TrainingPlan(
    val goal: TrainingGoal, val level: Level, val equipment: Equipment, val minutes: Int, val days: List<PlannedDay>,
    val id: Long = 0,
    /** Given by the user. Empty for plans the app built. */
    val name: String = "",
) {
    val label get() = name.ifEmpty { goal.label }
}

@Serializable
data class SetLog(val amount: Int, val weightKg: Double = 0.0)
@Serializable
data class ExerciseLog(val exerciseId: String, val sets: List<SetLog>)
@Serializable
data class Workout(val epochDay: Long, val dayName: String, val exercises: List<ExerciseLog>, val durationMin: Int = 0, /** Part of an easy week, so it says nothing about strength */ val easy: Boolean = false, val effort: Effort? = null) {
    val volumeKg get() = exercises.sumOf { e -> e.sets.sumOf { it.amount * it.weightKg } }
    val label get() = dayLabel(dayName)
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
        ExerciseLibrary.all.filter { it.pattern == pt && it.auto && eq.covers(it.equipment) && it.minLevel <= level && it !in today }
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
        history.filter { !it.easy }.sortedByDescending { it.epochDay }.firstNotNullOfOrNull { w -> w.exercises.firstOrNull { it.exerciseId == exerciseId && it.sets.isNotEmpty() } }

    /** Reach the top of the range in every set, then add weight and start again at the bottom. */
    fun next(planned: PlannedExercise, exercise: Exercise, history: List<Workout>): NextTarget {
        val last = lastLog(history, planned.exerciseId)
            ?: return NextTarget(0.0, planned.low, if (exercise.equipment <= Equipment.BAR) t("First time: stop 2 short of your limit.", "أول مرة: توقف قبل حدك الأقصى بتكرارين.") else t("First time: pick a weight you could lift 2 more times.", "أول مرة: اختر وزنًا تستطيع رفعه مرتين إضافيتين."))
        val weight = last.sets.maxOf { it.weightKg }
        val atWeight = last.sets.filter { it.weightKg == weight }
        val worst = atWeight.minOf { it.amount }
        val full = last.sets.size >= planned.sets
        val unit = when (exercise.measure) { Measure.REPS -> "reps"; Measure.SECONDS -> "seconds"; Measure.MINUTES -> "minutes" }
        return when {
            full && last.sets.all { it.amount >= planned.high } && weight > 0 -> {
                val step = if (exercise.pattern in setOf(Pattern.SQUAT, Pattern.HINGE) && exercise.equipment == Equipment.GYM) 5.0 else if (exercise.equipment == Equipment.DUMBBELLS) 2.0 else 2.5
                NextTarget(weight + step, planned.low, t("You hit every set last time. Go up ${fmt(step)} kg.", "أكملت كل المجموعات في المرة السابقة. زد ${fmt(step)} كغ."))
            }
            full && last.sets.all { it.amount >= planned.high } ->
                NextTarget(0.0, planned.high + if (exercise.measure == Measure.SECONDS) 5 else 1, t("You hit every set last time. Add a little more, or go slower.", "أكملت كل المجموعات في المرة السابقة. زد قليلًا أو أبطئ الحركة."))
            weight > 0 && worst < planned.low - 2 ->
                NextTarget(((weight * 0.9) / 0.5).roundToInt() * 0.5, planned.low, t("Last time was too heavy. Drop about 10%.", "كان الوزن ثقيلًا في المرة السابقة. خفّضه نحو 10٪."))
            else -> NextTarget(weight, (worst + 1).coerceIn(planned.low, planned.high), t("Beat last time by one or two $unit.", "حاول أن تزيد قليلًا عن المرة السابقة."))
        }
    }

    private fun fmt(d: Double) = if (d % 1.0 == 0.0) d.toInt().toString() else d.toString()
}

private val dayNames = mapOf(
    "Full body" to "كامل الجسم", "Upper body" to "الجزء العلوي", "Lower body" to "الجزء السفلي", "Push" to "الدفع", "Pull" to "السحب", "Legs" to "الأرجل",
    "Mobility" to "المرونة", "Steady cardio" to "كارديو ثابت", "Intervals" to "فترات متقطعة", "Long cardio" to "كارديو طويل",
)
private val letters = mapOf("A" to "أ", "B" to "ب", "C" to "ج")

/** Generated day names are stored in English and shown in the language of the app. Names the user typed stay as they are. */
fun dayLabel(name: String): String {
    if (!Lang.arabic) return name
    WorkoutIdeas.all.firstOrNull { it.en == name }?.let { return it.ar }
    val base = dayNames.keys.firstOrNull { name == it || name.startsWith("$it ") } ?: return name
    val rest = name.removePrefix(base).trim()
    return (dayNames.getValue(base) + " " + (letters[rest] ?: rest)).trim()
}
