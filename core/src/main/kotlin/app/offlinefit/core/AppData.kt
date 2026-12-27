package app.offlinefit.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable enum class Meal(val en: String, val ar: String) {
    BREAKFAST("Breakfast", "الفطور"), LUNCH("Lunch", "الغداء"), DINNER("Dinner", "العشاء"), SNACK("Snacks", "وجبات خفيفة");

    val label get() = t(en, ar)
    /** Minute of the day at which it is eaten when nothing else is known. */
    val usual get() = when (this) { BREAKFAST -> 8 * 60; LUNCH -> 13 * 60; DINNER -> 19 * 60; SNACK -> 16 * 60 }

    companion object { fun at(minute: Int) = when (minute / 60) { in 4..10 -> BREAKFAST; in 11..15 -> LUNCH; in 17..22 -> DINNER; else -> SNACK } }
}
@Serializable enum class Source { LABEL, PHOTO, SEARCH, MANUAL, BARCODE, MEAL }

@Serializable
data class FoodEntry(
    val id: Long, val epochDay: Long, val meal: Meal, val name: String, val amount: String,
    val nutrients: Nutrients, val source: Source, val nameAr: String? = null,
    /** Set when the food is also in the history, so the entry can be repeated or changed. */
    val foodId: String? = null, val grams: Double? = null,
    /** Time of day it was eaten, in minutes. */
    val minute: Int? = null,
) {
    val label get() = t(name, nameAr ?: name)

    /** Entries from before version 2.2 have no time. Their id is the moment they were logged, which is right if it was the same day. */
    fun time(zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Int = minute
        ?: java.time.Instant.ofEpochMilli(id).atZone(zone).takeIf { it.toLocalDate().toEpochDay() == epochDay }?.let { it.hour * 60 + it.minute } ?: meal.usual
}

/** A food the person has scanned, photographed or logged, with the amount they last had. */
@Serializable
data class HistoryItem(val food: Food, val source: Source, val grams: Double, val lastUsed: Long, val count: Int = 1)

@Serializable
data class MealItem(val food: Food, val grams: Double)

/** A usual meal or a recipe. A recipe can make several servings; one is logged at a time. */
@Serializable
data class SavedMeal(val id: Long, val name: String, val items: List<MealItem>, val servings: Double = 1.0) {
    val total get() = items.map { it.food.forGrams(it.grams) }.total()
    val perServing get() = total * (1 / servings.coerceAtLeast(0.1))
}

@Serializable enum class Look { DARK, LIGHT, PHONE }
/** What asks for a fingerprint: nothing, the pages with photos and body numbers, or the whole app. */
@Serializable enum class Lock { OFF, BODY, APP }

/** Everything the app remembers. It is one file on the phone, which is also the backup format. */
@Serializable
data class AppData(
    val version: Int = 2,
    val profile: Profile? = null,
    val entries: List<FoodEntry> = emptyList(),
    val weighIns: List<WeighIn> = emptyList(),
    /** Products from scanned labels, so they can be logged again without scanning. */
    val myFoods: List<Food> = emptyList(),
    /** Newest first. */
    val history: List<HistoryItem> = emptyList(),
    val trainingPlan: TrainingPlan? = null,
    /** Plans that are saved but not in use. */
    val otherPlans: List<TrainingPlan> = emptyList(),
    /** "en" or "ar"; null follows the phone. */
    val language: String? = null,
    val workouts: List<Workout> = emptyList(),
    /** A workout in progress, kept so that closing the app does not lose it. */
    val draft: Workout? = null,
    /** What the workout in progress asks for. It need not be part of a plan. */
    val draftDay: PlannedDay? = null,
    /** Newest first. */
    val savedMeals: List<SavedMeal> = emptyList(),
    /** Millilitres drunk, by day. */
    val water: Map<Long, Int> = emptyMap(),
    val waterGoal: Int = 2000,
    val stepGoal: Int = 8000,
    /** Daily calories follow the steps and workouts of the day instead of the activity level in the profile. */
    val followActivity: Boolean = false,
    val reminders: List<Reminder> = Reminder.defaults,
    val look: Look = Look.DARK,
    /** Cards on the home screen that were closed. */
    val hidden: Set<String> = emptySet(),
    val mealWeek: MealWeek? = null,
    /** First day of the last easy training week. */
    val easyWeek: Long? = null,
    val fasting: Fasting? = null,
    val lock: Lock = Lock.OFF,
    /** Minutes away from the app after which it locks again. */
    val lockAfter: Int = 1,
    /** Order of the home page, by card and page id. Unknown and missing ids are allowed. */
    val homeOrder: List<String> = emptyList(),
    /** The food log runs along the hours of the day; otherwise it is sorted by meals. */
    val foodByHour: Boolean = true,
    val program: FoodProgram? = null,
    /** Oldest first. The last one without an end is the goal now. */
    val goals: List<GoalRecord> = emptyList(),
    val bodyFat: List<BodyFat> = emptyList(),
    val sizes: List<BodySize> = emptyList(),
) {
    fun on(day: Long) = entries.filter { it.epochDay == day }
    fun totals(day: Long) = on(day).map { it.nutrients }.total()

    /** Profile with the newest weigh-in, so the plan follows the person's real weight. */
    val currentProfile get() = profile?.let { p -> weighIns.maxByOrNull { it.epochDay }?.let { p.copy(weightKg = it.kg) } ?: p }

    /** Puts a food at the top of the history. A scan that was not eaten does not count as eaten. */
    fun remember(food: Food, source: Source, grams: Double, now: Long, eaten: Boolean = true): AppData {
        val old = history.firstOrNull { it.food.id == food.id }
        // How a food was first found says more than that it was later picked from a list.
        val from = if (old != null && source == Source.SEARCH) old.source else source
        val item = HistoryItem(food, from, grams, now, (old?.count ?: 0) + if (eaten) 1 else 0)
        return copy(history = (listOf(item) + history.filter { it.food.id != food.id }).take(500))
    }

    /** Version 1 kept scanned products in a list of their own. */
    fun migrated(): AppData = foodsMoved().let { d ->
        // Kinds of reminder that did not exist when the data was saved.
        d.copy(reminders = Reminder.defaults.map { r -> d.reminders.firstOrNull { it.kind == r.kind } ?: r })
    }

    private fun foodsMoved() = if (myFoods.isEmpty()) this else copy(
        version = 2, myFoods = emptyList(),
        history = history + myFoods.filter { f -> history.none { it.food.id == f.id } }
            .map { HistoryItem(it, Source.LABEL, it.portions.firstOrNull()?.grams ?: 100.0, 0, 1) },
    )

    /** Makes a plan the active one and keeps the one it replaces. */
    fun withActivePlan(p: TrainingPlan): AppData {
        val rest = (listOfNotNull(trainingPlan) + otherPlans).filter { it.id != p.id }
        return copy(trainingPlan = p, otherPlans = rest)
    }

    /** Closes the goal that runs now and starts [goal]. A goal changed on the day it was set is replaced. */
    fun withGoal(goal: GoalRecord): AppData = copy(goals = goals.filter { it.end != null || it.start != goal.start }.map { if (it.end == null) it.copy(end = goal.start, endKg = goal.startKg) else it } + goal)
    val goalNow get() = goals.lastOrNull { it.end == null }

    fun withBodyFat(b: BodyFat) = copy(bodyFat = (bodyFat.filter { it.epochDay != b.epochDay } + b).sortedBy { it.epochDay })

    fun withSize(b: BodySize) = copy(sizes = (sizes.filter { it.epochDay != b.epochDay || it.part != b.part } + b).sortedBy { it.epochDay })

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
        fun fromJson(s: String): AppData = json.decodeFromString<AppData>(s).migrated()
    }
}
