package app.offlinefit.core

import kotlin.math.abs
import kotlin.math.roundToInt

data class Ingredient(val food: Food, val grams: Double) {
    val nutrients get() = food.forGrams(grams)
}

data class MealIdea(val id: String, val en: String, val ar: String, val meals: Set<Meal>, val items: List<Ingredient>) {
    val name get() = t(en, ar)
    val nutrients get() = items.map { it.nutrients }.total()

    /** Bigger or smaller portions of the same meal, in amounts one can weigh. */
    fun scaled(f: Double) = copy(items = items.map { it.copy(grams = roundGrams(it.grams * f)) })

    private fun roundGrams(g: Double) = when { g < 20 -> g.roundToInt().coerceAtLeast(3).toDouble(); g < 100 -> (g / 5).roundToInt() * 5.0; else -> (g / 10).roundToInt() * 10.0 }
}

data class MealSuggestion(val meal: Meal, val idea: MealIdea, val fromHistory: Boolean, /** From the week of meals */ val planned: Boolean = false)

/** Suggests what to eat for the rest of a day so that the day ends near the plan. */
class MealPlanner(private val ideas: List<MealIdea>) {
    /**
     * @param shuffle how often the user asked for something else, per meal
     * @param have foods that are bought anyway, so ideas with them come first
     * @param mix gives another order of ideas that fit equally well
     * @param left which meals still need a suggestion
     */
    fun suggest(data: AppData, plan: WeightPlan, day: Long, shuffle: Map<Meal, Int>, left: List<Meal>, avoid: Set<String> = emptySet(), planned: Nutrients = Nutrients(), have: Set<String> = emptySet(), mix: Int = 0): List<MealSuggestion> {
        val eaten = data.totals(day) + planned
        val share = if (data.fasting?.covers(day) == true) FAST_SHARE else SHARE
        var kcal = plan.targetKcal - eaten.kcal
        var protein = plan.proteinG - eaten.protein
        val counts = data.history.associate { it.food.id to it.count }
        val favourites = favourites(data)
        val taken = avoid.toMutableSet()
        val result = mutableListOf<MealSuggestion>()
        val open = left.sortedBy { ORDER.indexOf(it) }
        for ((i, meal) in open.withIndex()) {
            val weight = open.drop(i).sumOf { share.getValue(it) }
            val goalKcal = kcal * share.getValue(meal) / weight
            val goalProtein = protein * share.getValue(meal) / weight
            if (goalKcal < 60) continue
            val ranked = (favourites[meal].orEmpty() + ideas.filter { meal in it.meals }).filter { it.id !in taken }.map { idea ->
                val fitted = idea.scaled((goalKcal / idea.nutrients.kcal).coerceIn(0.6, 2.2))
                val n = fitted.nutrients
                val known = fitted.items.sumOf { (counts[it.food.id] ?: 0).coerceAtMost(3) }.coerceAtMost(4)
                val score = abs(n.kcal - goalKcal) / goalKcal * 3 +
                    (abs(n.protein - goalProtein) / goalProtein.coerceAtLeast(8.0)).coerceAtMost(1.5) -
                    known * 0.15 - fitted.items.count { it.food.id in have } * 0.9 / fitted.items.size - (if (idea.id.startsWith("h-")) 0.1 else 0.0) +
                    // A daily change of order between ideas that fit about equally well.
                    ((idea.id.hashCode() * 31 + (day + mix) * 7919).mod(100)) / 100.0
                Triple(fitted, score, known > 0)
            }.sortedBy { it.second }
            if (ranked.isEmpty()) continue
            val (idea, _, known) = ranked[(shuffle[meal] ?: 0) % minOf(ranked.size, 12)]
            taken += idea.id
            kcal -= idea.nutrients.kcal
            protein -= idea.nutrients.protein
            result += MealSuggestion(meal, idea, known)
        }
        return result
    }

    /** Foods the user really eats at a meal come back as suggestions of their own. */
    private fun favourites(data: AppData): Map<Meal, List<MealIdea>> {
        val foods = data.history.associateBy { it.food.id }
        return data.entries.filter { it.foodId in foods && it.grams != null }.groupBy { it.meal }.mapValues { (meal, list) ->
            list.groupBy { it.foodId!! }.filter { it.value.size >= 2 || foods.getValue(it.key).source == Source.LABEL }.entries
                .sortedByDescending { it.value.size }.take(6).map { (id, same) ->
                    val f = foods.getValue(id).food
                    MealIdea("h-$id", f.name, f.nameAr ?: f.name, setOf(meal), listOf(Ingredient(f, same.last().grams!!)))
                }.filter { it.nutrients.kcal >= 60 }
        }
    }

    companion object {
        val ORDER = listOf(Meal.BREAKFAST, Meal.LUNCH, Meal.DINNER, Meal.SNACK)
        private val SHARE = mapOf(Meal.BREAKFAST to 0.25, Meal.LUNCH to 0.33, Meal.DINNER to 0.30, Meal.SNACK to 0.12)
        /** Suhoor, a later evening meal, iftar and something in between. */
        private val FAST_SHARE = mapOf(Meal.BREAKFAST to 0.32, Meal.LUNCH to 0.18, Meal.DINNER to 0.40, Meal.SNACK to 0.10)

        /** meals | English | Arabic | catalogue food grams, catalogue food grams... */
        fun load(text: Sequence<String>, catalogue: Map<String, Food>) = MealPlanner(
            text.filter { '|' in it && !it.startsWith("#") }.map { line ->
                val (m, en, ar, items) = line.split('|').map { it.trim() }
                MealIdea(
                    "m-" + en.lowercase().replace(Regex("[^a-z]+"), "-"), en, ar,
                    m.flatMap { when (it) { 'b' -> listOf(Meal.BREAKFAST); 'm' -> listOf(Meal.LUNCH, Meal.DINNER); else -> listOf(Meal.SNACK) } }.toSet(),
                    items.split(';').map { part ->
                        val at = part.trim().lastIndexOf(' ')
                        val name = part.trim().substring(0, at)
                        Ingredient(catalogue[name] ?: error("Unknown food in meals.txt: $name"), part.trim().substring(at + 1).toDouble())
                    },
                )
            }.toList(),
        )
    }
}
