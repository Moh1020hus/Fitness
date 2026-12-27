package app.offlinefit.core

import kotlinx.serialization.Serializable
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
    /** The next moment at which something is due, strictly after [now]. */
    fun next(all: List<Reminder>, now: LocalDateTime): LocalDateTime? = (0L..7L).firstNotNullOfOrNull { ahead ->
        val day = now.toLocalDate().plusDays(ahead)
        all.filter { it.on && day.dayOfWeek.value in it.days }.flatMap { it.times() }.map { day.atStartOfDay().plusMinutes(it.toLong()) }.filter { it > now }.minOrNull()
    }

    /** What is due at this minute and still open: nobody needs a nudge for lunch after logging it. */
    fun due(d: AppData, at: LocalDateTime): List<Reminder> {
        val day = at.toLocalDate().toEpochDay()
        val minute = at.hour * 60 + at.minute
        return d.reminders.filter { r ->
            r.on && at.dayOfWeek.value in r.days && r.times().any { minute - it in 0..10 } && when (r.kind) {
                ReminderKind.BREAKFAST -> d.on(day).none { it.meal == Meal.BREAKFAST }
                ReminderKind.LUNCH -> d.on(day).none { it.meal == Meal.LUNCH }
                ReminderKind.DINNER -> d.on(day).none { it.meal == Meal.DINNER }
                ReminderKind.WATER -> (d.water[day] ?: 0) < d.waterGoal
                ReminderKind.TRAINING -> d.workouts.none { it.epochDay == day } && d.draft == null
                ReminderKind.CHECK_IN -> d.program?.let { it.nextCheck() <= day } ?: false
                ReminderKind.WEIGH_IN -> d.weighIns.none { it.epochDay == day }
            }
        }
    }
}
