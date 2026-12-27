package app.offlinefit.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/** What was measured on one day. [counted] comes from the step sensor of the phone, the rest from Health Connect, which also has watches. */
@Serializable
data class DayMoves(val counted: Int = 0, val shared: Int = 0, val km: Double = 0.0, val activeKcal: Int = 0) {
    val steps get() = maxOf(counted, shared)
}

/** Steps by day, kept apart from the user's own data because it is written in the background. */
@Serializable
data class MoveLog(val days: Map<Long, DayMoves> = emptyMap(), val lastCount: Long = -1, val lastTime: Long = 0) {
    operator fun get(day: Long) = days[day] ?: DayMoves()

    /**
     * Takes a reading of the phone's step sensor, which counts from the last restart.
     * @param dayStart first millisecond of [today]
     */
    fun counted(count: Long, now: Long, today: Long, dayStart: Long): MoveLog {
        if (lastCount < 0) return copy(lastCount = count, lastTime = now)
        val new = if (count >= lastCount) count - lastCount else count
        // Steps since a reading on an earlier day are shared out by time. Nobody walked for longer than two days unread.
        val here = if (lastTime >= dayStart || now <= lastTime) new else (new * ((now - dayStart).toDouble() / (now - lastTime))).toLong()
        fun Map<Long, DayMoves>.plus(day: Long, n: Long) = this + (day to (this[day] ?: DayMoves()).let { it.copy(counted = (it.counted + n).coerceIn(0, 200_000).toInt()) })
        var d = days.plus(today, here)
        if (new > here) d = d.plus(today - 1, new - here)
        return copy(days = d.filterKeys { it > today - 400 }, lastCount = count, lastTime = now)
    }

    fun shared(day: Long, steps: Int, km: Double, kcal: Int) = copy(days = days + (day to this[day].copy(shared = steps, km = km, activeKcal = kcal)))

    fun toJson() = Json.encodeToString(this)
    companion object { fun fromJson(s: String) = Json { ignoreUnknownKeys = true }.decodeFromString<MoveLog>(s) }
}

object Burned {
    /** Sitting people walk a little too, and the resting estimate already has that in it. */
    private const val USUAL_STEPS = 2000

    fun km(steps: Int, heightCm: Double) = steps * heightCm * 0.415 / 100_000

    fun bySteps(steps: Int, kg: Double) = ((steps - USUAL_STEPS).coerceAtLeast(0) * kg * 0.00057).roundToInt()

    /** Energy above resting: about 3 times resting for strength work and 6 for cardio. */
    fun byWorkout(w: Workout, kg: Double): Int {
        val cardio = w.exercises.sumOf { e -> if (ExerciseLibrary[e.exerciseId]?.measure == Measure.MINUTES) e.sets.sumOf { it.amount } else 0 }
        val all = w.durationMin.coerceIn(0, 180)
        return ((minOf(cardio, 180) * 6.0 + (all - cardio).coerceAtLeast(0) * 3.0) / 60 * kg).roundToInt()
    }

    /** A watch measures better than an estimate, so its number is used when it is higher. */
    fun on(day: Long, moves: DayMoves, workouts: List<Workout>, kg: Double) =
        maxOf(moves.activeKcal, bySteps(moves.steps, kg) + workouts.filter { it.epochDay == day }.sumOf { byWorkout(it, kg) })
}
