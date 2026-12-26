package app.offlinefit.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable enum class Meal(val label: String) { BREAKFAST("Breakfast"), LUNCH("Lunch"), DINNER("Dinner"), SNACK("Snacks") }
@Serializable enum class Source { LABEL, PHOTO, SEARCH, MANUAL }

@Serializable
data class FoodEntry(
    val id: Long, val epochDay: Long, val meal: Meal, val name: String, val amount: String,
    val nutrients: Nutrients, val source: Source,
)

/** Everything the app remembers. It is one file on the phone, which is also the backup format. */
@Serializable
data class AppData(
    val version: Int = 1,
    val profile: Profile? = null,
    val entries: List<FoodEntry> = emptyList(),
    val weighIns: List<WeighIn> = emptyList(),
    /** Products from scanned labels, so they can be logged again without scanning. */
    val myFoods: List<Food> = emptyList(),
    val trainingPlan: TrainingPlan? = null,
    val workouts: List<Workout> = emptyList(),
    /** A workout in progress, kept so that closing the app does not lose it. */
    val draft: Workout? = null,
) {
    fun on(day: Long) = entries.filter { it.epochDay == day }
    fun totals(day: Long) = on(day).map { it.nutrients }.total()

    /** Profile with the newest weigh-in, so the plan follows the person's real weight. */
    val currentProfile get() = profile?.let { p -> weighIns.maxByOrNull { it.epochDay }?.let { p.copy(weightKg = it.kg) } ?: p }

    fun withWeighIn(w: WeighIn) = copy(weighIns = (weighIns.filter { it.epochDay != w.epochDay } + w).sortedBy { it.epochDay })

    /** The planned day after the last finished one, looping round. */
    fun nextTrainingDay(): Int {
        val days = trainingPlan?.days ?: return 0
        val last = workouts.lastOrNull { w -> days.any { it.name == w.dayName } } ?: return 0
        return (days.indexOfFirst { it.name == last.dayName } + 1) % days.size
    }

    fun toJson() = json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        fun fromJson(s: String): AppData = json.decodeFromString(s)
    }
}
