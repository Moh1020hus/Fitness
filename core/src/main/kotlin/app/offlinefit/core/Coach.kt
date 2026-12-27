package app.offlinefit.core

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.roundToInt

@Serializable
enum class Effort(private val en: String, private val ar: String) { EASY("Easy", "سهل"), RIGHT("Just right", "مناسب"), HARD("Too hard", "صعب جدًا"); val label get() = t(en, ar) }

enum class CoachMove(private val en: String, private val ar: String) {
    WEIGHT("Add weight", "زد الوزن"), REPS("Add reps", "زد التكرارات"), LESS("Go lighter", "خفف الوزن"), STUCK("Try something new", "جرّب تغييرًا"), START("First time", "أول مرة");
    val label get() = t(en, ar)
}
data class Advice(val exercise: Exercise, val planned: PlannedExercise, val move: CoachMove, val next: NextTarget, /** Change of the best set over the last weeks, in percent */ val gain: Int?)

/** Tells when to do more and when to do less. */
object Coach {
    private const val EASY_DAYS = 7

    /** How strong one session was: the estimated single lift, or the longest set for exercises without weight. */
    private fun strength(x: ExerciseLog): Double? = x.sets.mapNotNull(Progression::oneRepMax).maxOrNull() ?: x.sets.maxOfOrNull { it.amount.toDouble() }?.takeIf { x.sets.all { s -> s.weightKg <= 0 } }

    private fun history(all: List<Workout>, id: String) = all.filter { !it.easy }.sortedBy { it.epochDay }.mapNotNull { w -> w.exercises.firstOrNull { it.exerciseId == id }?.let { x -> strength(x)?.let { w.epochDay to it } } }

    fun advise(plan: TrainingPlan, workouts: List<Workout>): List<Advice> = plan.days.flatMap { it.exercises }.distinctBy { it.exerciseId }.mapNotNull { p ->
        val e = ExerciseLibrary[p.exerciseId] ?: return@mapNotNull null
        val next = target(p, e, workouts); val h = history(workouts, p.exerciseId).map { it.second }
        val last = Progression.lastLog(workouts, p.exerciseId)
        val before = last?.sets?.maxOfOrNull { it.weightKg } ?: 0.0
        val full = last != null && last.sets.size >= p.sets && last.sets.all { it.amount >= p.high }
        val move = when {
            last == null -> CoachMove.START
            next.weightKg < before -> CoachMove.LESS
            full && next.weightKg > before -> CoachMove.WEIGHT
            stuck(h) -> CoachMove.STUCK
            else -> CoachMove.REPS
        }
        Advice(e, p, move, next, if (h.size >= 3) ((h.takeLast(3).max() / h.takeLast(8).first() - 1) * 100).roundToInt() else null)
    }.sortedBy { listOf(CoachMove.WEIGHT, CoachMove.LESS, CoachMove.STUCK, CoachMove.REPS, CoachMove.START).indexOf(it.move) }

    /** Three sessions in a row that did not beat the best one before them. */
    private fun stuck(h: List<Double>) = h.size >= 5 && h.takeLast(3).max() <= h.dropLast(3).takeLast(3).max() * 1.001
    private fun falling(h: List<Double>) = h.size >= 4 && h.takeLast(2).max() < h.dropLast(2).takeLast(4).max() * 0.95

    /** The target for the next workout, with a hint if an exercise has not moved for a while. */
    fun target(p: PlannedExercise, e: Exercise, workouts: List<Workout>, easy: Boolean = false): NextTarget {
        val next = Progression.next(p, e, workouts)
        if (easy) return lighter(next, p, Progression.lastLog(workouts, p.exerciseId))
        val last = Progression.lastLog(workouts, p.exerciseId) ?: return next
        val rising = next.weightKg != last.sets.maxOf { it.weightKg } || last.sets.all { it.amount >= p.high }
        return if (rising || !stuck(history(workouts, p.exerciseId).map { it.second })) next
        else next.copy(advice = t("No progress in three workouts. Rest a minute longer, add a set, or swap the exercise for a few weeks.", "لا تقدم في ثلاثة تمارين. أطل الراحة دقيقة أو أضف مجموعة أو بدّل التمرين لبضعة أسابيع."))
    }

    /** Why an easier week would do good now, or null. */
    fun needsRest(d: AppData, today: Long): String? {
        if (resting(d, today) || d.easyWeek?.let { today - it < 21 } == true) return null
        val recent = d.workouts.filter { it.epochDay in today - 21..today && !it.easy }.sortedBy { it.epochDay }
        if (recent.size < 4) return null
        if (recent.takeLast(3).count { it.effort == Effort.HARD } == 3) return t("Your last three workouts felt too hard.", "شعرت أن آخر ثلاثة تمارين صعبة جدًا.")
        val weaker = recent.flatMap { it.exercises }.map { it.exerciseId }.distinct().filter { falling(history(d.workouts, it).map { x -> x.second }) }
        if (weaker.size >= 2) return t("You got weaker in ${weaker.size} exercises. That is usually tiredness.", "تراجعت قوتك في ${weaker.size} تمارين، وغالبًا يكون السبب التعب.")
        val weeks = hardWeeks(d.workouts, today)
        return if (weeks >= 6) t("You trained $weeks weeks in a row without a break.", "تدربت $weeks أسابيع متتالية دون راحة.") else null
    }

    /** Weeks in a row with two or more workouts, up to now. A week that was easy or empty ends the row. */
    fun hardWeeks(all: List<Workout>, today: Long): Int {
        fun full(i: Int) = all.count { !it.easy && it.epochDay in today - 7 * i - 6..today - 7 * i } >= 2
        return generateSequence(0) { it + 1 }.takeWhile { it < 52 && full(it) }.count()
    }

    fun resting(d: AppData, today: Long) = d.easyWeek?.let { today in it until it + EASY_DAYS } == true
    fun endOfRest(d: AppData) = d.easyWeek?.plus(EASY_DAYS - 1)

    /** About 60% of the sets. The weight goes down through [lighter]. */
    fun easy(day: PlannedDay) = day.copy(exercises = day.exercises.map { it.copy(sets = ceil(it.sets * 0.6).toInt().coerceAtLeast(1)) })
    fun lighter(n: NextTarget, p: PlannedExercise, last: ExerciseLog?): NextTarget {
        val weight = last?.sets?.maxOf { it.weightKg } ?: 0.0
        return NextTarget((weight * 0.85 / 0.5).roundToInt() * 0.5, if (weight > 0 || last == null) p.low else (last.sets.maxOf { it.amount } * 0.7).roundToInt().coerceAtLeast(1), t("Easy week: lighter and fewer sets. It should feel comfortable.", "أسبوع خفيف: وزن أقل ومجموعات أقل. يجب أن تشعر بالراحة."))
    }
}
