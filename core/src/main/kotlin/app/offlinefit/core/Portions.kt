package app.offlinefit.core

object Portions {
    /** What the person usually has of a food: the middle of the last five times at this meal, or at any meal. Null if it was never logged by weight. */
    fun usual(d: AppData, foodId: String, meal: Meal?): Double? {
        val all = d.entries.filter { it.foodId == foodId && (it.grams ?: 0.0) > 0 }
        val same = all.filter { it.meal == meal }
        val list = (if (same.size >= 2) same else all).sortedBy { it.id }.takeLast(5).map { it.grams!! }.sorted()
        return if (list.isEmpty()) null else (list[(list.size - 1) / 2] + list[list.size / 2]) / 2
    }
}
