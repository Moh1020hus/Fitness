package app.offlinefit.core

import kotlinx.serialization.Serializable
import kotlin.math.ceil

@Serializable
data class PlannedMeal(val id: String, val name: String, val nameAr: String, val items: List<MealItem>) {
    val label get() = t(name, nameAr)
    val nutrients get() = items.map { it.food.forGrams(it.grams) }.total()
    fun idea(meal: Meal) = MealIdea(id, name, nameAr, setOf(meal), items.map { Ingredient(it.food, it.grams) })
}

/** Meals for the days from [start] on. [bought] holds the names of what is already in the basket, [extra] what the user wrote on the list. */
@Serializable
data class MealWeek(val start: Long, val days: List<Map<Meal, PlannedMeal>>, val bought: Set<String> = emptySet(), val extra: List<String> = emptyList(), val cookTwice: Boolean = false) {
    fun on(day: Long): Map<Meal, PlannedMeal> = days.getOrNull((day - start).toInt()).orEmpty()
    val end get() = start + days.size - 1
    fun with(day: Long, meal: Meal, m: PlannedMeal?) = copy(days = days.mapIndexed { i, x -> if (start + i == day) (if (m == null) x - meal else x + (meal to m)) else x })
}

object WeekPlanner {
    /** Tries a number of weeks and keeps the one with the shortest shopping list, as long as its protein fits. */
    fun make(planner: MealPlanner, shopping: Shopping, d: AppData, start: Long, count: Int, cookTwice: Boolean, plan: (Long) -> WeightPlan): MealWeek =
        (0 until 40).map { one(planner, d, start, count, cookTwice, it * 1009, plan) }.minBy { w ->
            val short = (start..w.end).sumOf { day -> (0.9 - w.on(day).values.sumOf { it.nutrients.protein } / plan(day).proteinG).coerceAtLeast(0.0) }
            shopping.list(w.days.flatMap { it.values }).size + short * 60
        }

    private fun one(planner: MealPlanner, d: AppData, start: Long, count: Int, cookTwice: Boolean, mix: Int, plan: (Long) -> WeightPlan): MealWeek {
        val days = mutableListOf<Map<Meal, PlannedMeal>>()
        for (i in 0 until count) {
            val day = start + i
            // The same dish does not come back within three days, unless it is meant to be cooked once and eaten twice.
            val recent = days.takeLast(3).flatMap { it.values }.map { it.id }.toSet()
            // Three breakfasts and snacks take turns, which keeps the shopping list short.
            val again = buildMap {
                if (cookTwice && i % 2 == 1) days.last()[Meal.LUNCH]?.let { put(Meal.LUNCH, it) }
                if (i >= 3) for (m in listOf(Meal.BREAKFAST, Meal.SNACK)) days[i - 3][m]?.let { x -> put(m, x.idea(m).scaled(plan(day).targetKcal / plan(day - 3).targetKcal.toDouble()).planned()) }
            }
            val empty = d.copy(entries = d.entries.filter { it.epochDay != day })
            days += again + planner.suggest(empty, plan(day), day, emptyMap(), Meal.entries - again.keys, recent, again.values.map { it.nutrients }.total(), days.flatMap { it.values }.flatMap { m -> m.items.map { it.food.id } }.toSet(), mix).associate { it.meal to it.idea.planned() }
        }
        return MealWeek(start, days, cookTwice = cookTwice)
    }

    /** Something else for one meal of the week, near the same calories. */
    fun swap(planner: MealPlanner, d: AppData, week: MealWeek, day: Long, meal: Meal, turn: Int, plan: WeightPlan): PlannedMeal? {
        val others = week.on(day) - meal
        val near = (day - 3..day + 3).flatMap { week.on(it).values }.map { it.id }.toSet()
        return planner.suggest(d.copy(entries = d.entries.filter { it.epochDay != day }), plan, day, mapOf(meal to turn), listOf(meal), near, others.values.map { it.nutrients }.total()).firstOrNull()?.idea?.planned()
    }
}
fun MealIdea.planned() = PlannedMeal(id, en, ar, items.map { MealItem(it.food, it.grams) })

enum class Aisle(private val en: String, private val ar: String, val key: Char) {
    GREEN("Vegetables and fruit", "خضار وفواكه", 'v'), PROTEIN("Meat, fish and tofu", "لحوم وأسماك وتوفو", 'p'), DAIRY("Milk, cheese and eggs", "حليب وجبن وبيض", 'd'), GRAIN("Bread and grains", "خبز وحبوب", 'g'), OTHER("Everything else", "أصناف أخرى", 'o');
    val label get() = t(en, ar)
}
data class ToBuy(val name: String, val nameAr: String, val aisle: Aisle, val grams: Double) {
    val label get() = t(name, nameAr)
    /** Eggs are counted, everything else is weighed and rounded up to what one can buy. */
    val amount: String get() = if (name == "Eggs") ceil(grams / 55).toInt().toString() else {
        val step = when { grams < 50 -> 5.0; grams < 250 -> 10.0; else -> 50.0 }
        val g = (ceil(grams / step - 1e-9) * step).toInt()
        if (g >= 1000) "%.2f".format(java.util.Locale.US, g / 1000.0).trimEnd('0').trimEnd('.') + t(" kg", " كغ") else "$g" + t(" g", " غ")
    }
}

/** Turns eaten food into what has to be bought: dry rice for cooked rice, tomatoes and cucumber for a salad. */
class Shopping(private val things: Map<String, Pair<String, Aisle>>, private val recipes: Map<String, List<Pair<String, Double>>>) {
    fun list(meals: List<PlannedMeal>): List<ToBuy> {
        val sums = LinkedHashMap<String, ToBuy>()
        fun add(name: String, ar: String, aisle: Aisle, g: Double) { sums[name] = sums[name]?.let { it.copy(grams = it.grams + g) } ?: ToBuy(name, ar, aisle, g) }
        meals.flatMap { it.items }.forEach { x ->
            val parts = recipes[x.food.name].takeIf { x.food.id.startsWith("c-") }
            if (parts == null) add(x.food.name, x.food.nameAr ?: x.food.name, Aisle.OTHER, x.grams)
            else parts.forEach { (n, f) -> val (ar, aisle) = things.getValue(n); add(n, ar, aisle, x.grams * f) }
        }
        return sums.values.sortedWith(compareBy({ it.aisle }, { it.name }))
    }
    fun knows(food: String) = food in recipes

    companion object {
        fun load(text: Sequence<String>): Shopping {
            val lines = text.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
            val things = lines.filter { it[0] == '+' }.associate { l -> val (n, ar, a) = l.drop(1).split('|'); n to (ar to Aisle.entries.first { it.key == a[0] }) }
            val recipes = lines.filter { it[0] != '+' }.associate { l ->
                val (food, parts) = l.split(" = ")
                food to parts.split("; ").map { p -> val n = p.substringBeforeLast(' '); require(n in things) { "Unknown thing to buy: $n" }; n to p.substringAfterLast(' ').toDouble() }
            }
            return Shopping(things, recipes)
        }
    }
}
