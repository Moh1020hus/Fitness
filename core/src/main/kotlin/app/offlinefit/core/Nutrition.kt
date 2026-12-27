package app.offlinefit.core

import kotlinx.serialization.Serializable

/** Amounts for some quantity of food. Optional values are null when they are not known. */
@Serializable
data class Nutrients(
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
    val fiber: Double? = null,
    val sugar: Double? = null,
    val satFat: Double? = null,
    val sodiumMg: Double? = null,
) {
    operator fun times(f: Double) = Nutrients(
        kcal * f, protein * f, carbs * f, fat * f,
        fiber?.times(f), sugar?.times(f), satFat?.times(f), sodiumMg?.times(f),
    )

    operator fun plus(o: Nutrients) = Nutrients(
        kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat,
        add(fiber, o.fiber), add(sugar, o.sugar), add(satFat, o.satFat), add(sodiumMg, o.sodiumMg),
    )

    /** Energy implied by the macros: 4 kcal/g protein and carbs, 9 kcal/g fat. */
    val kcalFromMacros get() = 4 * protein + 4 * carbs + 9 * fat

    private fun add(a: Double?, b: Double?) = if (a == null && b == null) null else (a ?: 0.0) + (b ?: 0.0)
}

fun Iterable<Nutrients>.total() = fold(Nutrients()) { a, b -> a + b }

@Serializable
data class Portion(val label: String, val grams: Double)

/** A food with values per 100 g. */
@Serializable
data class Food(
    val id: String, val name: String, val per100: Nutrients, val portions: List<Portion> = emptyList(), val nameAr: String? = null,
    /** The calories in the product list do not fit the other values. */
    val doubtful: Boolean = false,
) {
    val label get() = t(name, nameAr ?: name)

    fun forGrams(grams: Double) = per100 * (grams / 100.0)
}

/** The food list that ships inside the app. */
class FoodDatabase(val foods: List<Food>) {
    private val byId = foods.associateBy { it.id }
    private val words = foods.map { tokens(it.name) }
    private val arabicWords = foods.map { f -> f.nameAr?.let(::tokens).orEmpty() }

    operator fun get(id: String) = byId[id]

    /** Every query word must start some word of the name. Plain, short names rank first. */
    fun search(query: String, limit: Int = 40): List<Food> {
        val q = tokens(query)
        if (q.isEmpty()) return emptyList()
        val arabic = query.any { it in '\u0600'..'\u06ff' }
        return foods.indices.mapNotNull { i ->
            val w = if (arabic) arabicWords[i] else words[i]
            var score = 0
            for (t in q) {
                val at = w.indices.filter { w[it].startsWith(t) || (t.endsWith("s") && w[it] == t.dropLast(1)) }
                if (at.isEmpty()) return@mapNotNull null
                val exact = at.firstOrNull { w[it] == t || w[it].trimEnd('s') == t.trimEnd('s') }
                score += (exact ?: (at.first() + 4)) * 3
            }
            // The short everyday foods come before the thousands of detailed ones.
            i to score + w.size - if (foods[i].id.startsWith("c-")) 4 else 0
        }.sortedBy { it.second }.take(limit).map { foods[it.first] }
    }

    companion object {
        /** id, English, Arabic, 8 nutrients per 100 g, grams of a medium portion */
        fun parseCatalogue(lines: Sequence<String>): List<Food> = lines.filter { it.isNotBlank() }.map { line ->
            val c = line.split('\t')
            fun opt(i: Int) = c[i].toDoubleOrNull()
            fun num(i: Int) = opt(i) ?: 0.0
            Food(c[0], c[1], Nutrients(num(3), num(4), num(5), num(6), opt(7), opt(8), opt(9), opt(10)), listOf(Portion(MEDIUM, num(11))), c[2])
        }.toList()

        const val MEDIUM = "medium"

        private fun tokens(s: String) = plainArabic(s.lowercase()).split(Regex("[^\\p{L}\\p{N}%]+")).filter { it.isNotEmpty() }

        /** id, name, kcal, protein, carbs, fat, fiber, sugar, satFat, sodiumMg, "label=grams|label=grams" */
        fun parseTsv(lines: Sequence<String>) = FoodDatabase(
            lines.filter { it.isNotBlank() }.map { line ->
                val c = line.split('\t')
                fun opt(i: Int) = c.getOrNull(i)?.toDoubleOrNull()
                fun num(i: Int) = opt(i) ?: 0.0
                Food(
                    c[0], c[1],
                    Nutrients(num(2), num(3), num(4), num(5), opt(6), opt(7), opt(8), opt(9)),
                    c.getOrNull(10).orEmpty().split('|').mapNotNull { p ->
                        val k = p.lastIndexOf('=')
                        val g = if (k > 0) p.substring(k + 1).toDoubleOrNull() else null
                        if (g != null && g > 0) Portion(p.substring(0, k), g) else null
                    },
                )
            }.toList(),
        )
    }
}

/** Spelling variants that people type interchangeably, reduced to one. Also turns Arabic digits into 0 to 9. */
fun plainArabic(s: String): String = buildString(s.length) {
    for (c in s) when (c) {
        'أ', 'إ', 'آ', 'ٱ' -> append('ا')
        'ى', 'ی', 'ئ' -> append('ي')
        'ة' -> append('ه')
        'ؤ' -> append('و')
        'ک' -> append('ك')
        'ـ', in '\u064b'..'\u0652' -> {}
        in '٠'..'٩' -> append('0' + (c - '٠'))
        in '۰'..'۹' -> append('0' + (c - '۰'))
        '٫' -> append('.')
        '٬' -> append(',')
        else -> append(c)
    }
}
