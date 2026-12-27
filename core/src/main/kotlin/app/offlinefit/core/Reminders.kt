package app.offlinefit.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalDateTime

@Serializable
enum class ReminderKind(private val en: String, private val ar: String) {
    BREAKFAST("Breakfast", "الفطور"), LUNCH("Lunch", "الغداء"), DINNER("Dinner", "العشاء"), WATER("Water", "الماء"), TRAINING("Training", "التدريب"), WEIGH_IN("Weigh-in", "قياس الوزن"), CHECK_IN("Weekly check-in", "المراجعة الأسبوعية");

    val label get() = t(en, ar)
}

/** Times are minutes of the day. Days count from Monday = 1. Water repeats every [every] minutes until [until]. */
@Serializable
data class Reminder(val kind: ReminderKind, val on: Boolean, val minute: Int, val days: Set<Int> = (1..7).toSet(), val every: Int = 0, val until: Int = 0) {
    fun times(): List<Int> = if (every <= 0) listOf(minute) else (minute..maxOf(minute, until) step every).toList()

    companion object {
        val defaults = listOf(
            Reminder(ReminderKind.BREAKFAST, false, 8 * 60), Reminder(ReminderKind.LUNCH, false, 12 * 60 + 30), Reminder(ReminderKind.DINNER, false, 19 * 60),
            Reminder(ReminderKind.WATER, false, 10 * 60, every = 120, until = 20 * 60), Reminder(ReminderKind.TRAINING, false, 18 * 60, setOf(1, 3, 5)), Reminder(ReminderKind.WEIGH_IN, false, 7 * 60 + 30, setOf(1)), Reminder(ReminderKind.CHECK_IN, false, 9 * 60, setOf(1)),
        )
    }
}

object Reminders {
    /** Every reminder of one day with its time. While fasting, meals and water move to the hours between sunset and dawn. */
    fun on(d: AppData, date: LocalDate): List<Pair<Reminder, Int>> {
        val on = d.reminders.filter { it.on && date.dayOfWeek.value in it.days }
        val f = d.fasting; val fast = d.fastDay(date.toEpochDay()) ?: return on.flatMap { r -> r.times().map { r to it } }
        return on.flatMap { r -> when (r.kind) {
            ReminderKind.BREAKFAST, ReminderKind.LUNCH, ReminderKind.DINNER -> emptyList()
            ReminderKind.WATER -> (fast.sunset + 45..1410 step 60).toList() + (fast.dawn - 25).coerceAtLeast(0)
            ReminderKind.TRAINING -> listOf(fast.train(f!!.trainAfter))
            else -> r.times()
        }.map { r to it } } + if (f!!.remind) listOf(Reminder(ReminderKind.BREAKFAST, true, 0) to (fast.dawn - f.wake).coerceAtLeast(0), Reminder(ReminderKind.DINNER, true, 0) to fast.sunset) else emptyList()
    }

    /** The next moment at which something is due, strictly after [now]. */
    fun next(d: AppData, now: LocalDateTime): LocalDateTime? = (0L..7L).firstNotNullOfOrNull { ahead ->
        val day = now.toLocalDate().plusDays(ahead)
        on(d, day).map { (_, m) -> day.atStartOfDay().plusMinutes(m.toLong()) }.filter { it > now }.minOrNull()
    }

    /** What is due at this minute and still open: nobody needs a nudge for lunch after logging it. */
    fun due(d: AppData, at: LocalDateTime): List<Reminder> {
        val day = at.toLocalDate().toEpochDay()
        val minute = at.hour * 60 + at.minute
        val fasting = d.fasting?.covers(day) == true
        return on(d, at.toLocalDate()).filter { (r, time) ->
            minute - time in 0..10 && when (r.kind) {
                ReminderKind.BREAKFAST -> d.on(day).none { it.meal == Meal.BREAKFAST }
                ReminderKind.LUNCH -> d.on(day).none { it.meal == Meal.LUNCH }
                ReminderKind.DINNER -> fasting || d.on(day).none { it.meal == Meal.DINNER }
                ReminderKind.WATER -> (d.water[day] ?: 0) < d.waterGoal
                ReminderKind.TRAINING -> d.workouts.none { it.epochDay == day } && d.draft == null
                ReminderKind.CHECK_IN -> d.program?.let { it.nextCheck() <= day } ?: false
                ReminderKind.WEIGH_IN -> d.weighIns.none { it.epochDay == day }
            }
        }.map { it.first }.distinct()
    }
}
