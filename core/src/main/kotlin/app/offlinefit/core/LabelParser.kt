package app.offlinefit.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** One recognised word and its box in image pixels. */
data class OcrWord(val text: String, val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val height get() = bottom - top
    val cx get() = (left + right) / 2
    val cy get() = (top + bottom) / 2
}

data class LabelResult(
    val perServing: Nutrients?,
    val per100: Nutrients?,
    val servingGrams: Double?,
    /** Nutrients that could not be read, by display name. */
    val missing: List<String>,
    val warnings: List<String>,
) {
    val found get() = perServing != null || per100 != null

    /** Values per 100 g, worked out from the serving when the label only lists that. */
    fun normalisedPer100(): Nutrients? =
        per100 ?: servingGrams?.takeIf { it > 0 }?.let { g -> perServing?.times(100 / g) }
}

/** Turns the words found on a nutrition label into numbers. Handles US and UK/EU layouts in English. */
object LabelParser {
    private enum class Field { KCAL, FAT, SAT, CARBS, SUGAR, FIBER, PROTEIN, SODIUM, SALT, IGNORE }

    private val keywords: List<Pair<Regex, Field>> = listOf(
        "calories from fat|includes|added sugars?|trans(?:[ -]?fat)?|(?:of which )?(?:poly|mono)[ -]?unsaturate[sd]?(?: fat)?|" +
            "cholesterol|sugar alcohols?|polyols|starch|soluble fib(?:er|re)|insoluble fib(?:er|re)|vitamin \\w+|" +
            "calcium|iron|potassium|omega[ -]?\\d" to Field.IGNORE,
        "saturated fat|(?:of which )?saturate[sd]?(?: fat)?|sat\\.? fat" to Field.SAT,
        "total sugars?|(?:of which )?sugars?" to Field.SUGAR,
        "total carbohydrates?|carbohydrates?|total carbs?\\.?|carbs?\\b" to Field.CARBS,
        "dietary fib(?:er|re)|fib(?:er|re)" to Field.FIBER,
        "total fat|fat\\b" to Field.FAT,
        "proteins?" to Field.PROTEIN,
        "sodium" to Field.SODIUM,
        "salt" to Field.SALT,
        "calories|energy(?: value)?|energie" to Field.KCAL,
    ).map { Regex(it.first) to it.second }

    private class Value(val number: Double, val unit: String?, val raw: String)
    private val valueRegex = Regex("(\\d+(?:[.,]\\d+)*)\\s*(kcals?|cals?|kj|mg|mcg|µg|g|ml|%)?(?![a-z])")

    fun parse(words: List<OcrWord>, tiltDegrees: Double = 0.0): LabelResult = parseLines(rows(words, tiltDegrees))

    /** Rebuilds the printed rows: text recognisers often return the name and value columns separately. */
    fun rows(words: List<OcrWord>, tiltDegrees: Double = 0.0): List<String> {
        val a = Math.toRadians(-tiltDegrees)
        val straight = words.filter { it.text.isNotBlank() }.map { w ->
            val x = w.cx * cos(a) - w.cy * sin(a)
            val y = w.cx * sin(a) + w.cy * cos(a)
            val hw = (w.right - w.left) / 2
            OcrWord(w.text, x - hw, y - w.height / 2, x + hw, y + w.height / 2)
        }.sortedBy { it.cy }
        val rows = mutableListOf<MutableList<OcrWord>>()
        for (w in straight) {
            val row = rows.takeLast(3).minByOrNull { r -> abs(r.map { it.cy }.average() - w.cy) }
            val fits = row != null && run {
                val cy = row.map { it.cy }.average()
                val h = row.map { it.height }.average()
                val ref = if (max(h, w.height) > 1.6 * min(h, w.height)) max(h, w.height) * 0.45 else min(h, w.height) * 0.55
                abs(cy - w.cy) < ref
            }
            if (fits) row!!.add(w) else rows.add(mutableListOf(w))
        }
        return rows.map { r -> r.sortedBy { it.left }.joinToString(" ") { it.text } }
    }

    fun parseLines(lines: List<String>): LabelResult {
        val clean = lines.map(::clean).filter { it.isNotBlank() }
        val columns = columnOrder(clean)
        val nCols = columns.size
        val got = HashMap<Field, List<Value>>()

        clean.forEachIndexed { i, line ->
            if (isReferenceLine(line)) return@forEachIndexed
            for ((field, segment) in segments(line)) {
                if (field == Field.IGNORE || field in got) continue
                var values = values(segment, field)
                // The number can sit on the next printed line, as with a large US calorie count.
                if (values.isEmpty() && i + 1 < clean.size && !isReferenceLine(clean[i + 1]) && segments(clean[i + 1]).isEmpty()) {
                    values = values(clean[i + 1], field)
                }
                if (field == Field.KCAL && values.isNotEmpty() && values.all { it.unit == "kj" } && i + 1 < clean.size) {
                    val next = values(clean[i + 1], field).filter { it.unit?.startsWith("k") == true && it.unit != "kj" }
                    if (next.isNotEmpty() && segments(clean[i + 1]).none { it.first != Field.KCAL }) values = next
                }
                if (values.isNotEmpty()) got[field] = values
            }
        }

        val serving = servingGrams(clean)
        val warnings = mutableListOf<String>()
        fun column(index: Int): Nutrients? = build(got, index, warnings)

        var perServing: Nutrients? = null
        var per100: Nutrients? = null
        if (nCols >= 2) {
            columns.forEachIndexed { i, c -> if (c == 100 && per100 == null) per100 = column(i) else if (c == 1 && perServing == null) perServing = column(i) }
        } else if (columns.firstOrNull() == 100) per100 = column(0)
        else perServing = column(0)

        val base = perServing ?: per100
        val missing = buildList {
            if (Field.KCAL !in got) add("calories")
            if (Field.PROTEIN !in got) add("protein")
            if (Field.CARBS !in got) add("carbs")
            if (Field.FAT !in got) add("fat")
        }
        if (base == null || missing.size >= 3) return LabelResult(null, null, serving, missing, warnings.distinct())
        if (missing.isEmpty() && mismatch(base) > 0.2 && abs(base.kcal - base.kcalFromMacros) > 25) {
            warnings += "The calories do not match the protein, carbs and fat. Check the numbers against the label."
        }
        return LabelResult(perServing, per100, serving, missing, warnings.distinct())
    }

    private fun clean(s: String) = s.lowercase()
        .replace('’', '\'').replace('|', ' ')
        .replace(Regex("(?<![a-z0-9])o\\s*(?=(?:m?g|%)(?![a-z]))"), "0")
        .replace(Regex("(?<=\\d)o(?=\\s*(?:m?g|%|kcal|kj)?(?![a-z]))"), "0")
        .replace(Regex("(?<![a-z0-9])[li](?=\\d*\\s*m?g(?![a-z]))"), "1")
        .replace(Regex("(?<=\\d)\\s+(?=[.,]\\d)"), "")
        .replace(Regex("\\s+"), " ").trim()

    private fun isReferenceLine(l: String) =
        Regex("2[.,]?000|8[.,]?400").containsMatchIn(l) || Regex("daily value \\(|% ?dv|calories a day|reference intake").containsMatchIn(l)

    private fun segments(line: String): List<Pair<Field, String>> {
        val hits = mutableListOf<Pair<IntRange, Field>>()
        for ((rx, field) in keywords) for (m in rx.findAll(line)) {
            val before = line.getOrNull(m.range.first - 1)
            if (before?.isLetter() == true) continue
            if (hits.none { it.first.first <= m.range.last && m.range.first <= it.first.last }) hits += m.range to field
        }
        hits.sortBy { it.first.first }
        return hits.mapIndexed { i, h ->
            h.second to line.substring(h.first.last + 1, hits.getOrNull(i + 1)?.first?.first ?: line.length)
        }
    }

    private fun number(s: String): Double? {
        val thousands = Regex("[1-9]\\d{0,2}(?:[.,]\\d{3})+")
        val t = if (thousands.matches(s) && s.contains(',')) s.replace(",", "") else s.replace(',', '.')
        return t.toDoubleOrNull()
    }

    private fun values(segment: String, field: Field): List<Value> {
        // "per 100 g" and "(30 g)" describe an amount of food, not a nutrient.
        val s = segment.replace(Regex("(?:per|/)\\s*\\d+\\s*(?:g|ml)\\b"), " ")
        val all = valueRegex.findAll(s).mapNotNull { m ->
            number(m.groupValues[1])?.let { Value(it, m.groupValues[2].ifEmpty { null }, m.groupValues[1]) }
        }.filter { it.unit != "%" && it.unit != "ml" }.toList()
        return when (field) {
            Field.KCAL -> {
                val kcal = all.filter { it.unit?.contains("cal") == true }
                kcal.ifEmpty { all.filter { it.unit == null || it.unit == "kj" }.let { v -> if (v.any { it.unit == "kj" }) v.filter { it.unit == "kj" } else v } }
            }
            Field.SODIUM -> all
            else -> all.filter { it.unit == null || it.unit == "g" || it.unit == "mg" }
        }
    }

    /** 100 for a "per 100 g" column and 1 for a "per serving" column, left to right. */
    private fun columnOrder(lines: List<String>): List<Int> {
        val hundred = Regex("(?:per|/|je|pour)?\\s*\\b100\\s*(?:g|ml)\\b")
        val serving = Regex("(?:per|each|/)\\s*(?:\\d+\\s*(?:g|ml)\\s*)?(?:serving|portion|bar|pack|slice|biscuit|piece|bowl|can|bottle|pot)|(?:per|each)\\s*\\(?(?!100\\b)\\d+\\s*(?:g|ml)\\b")
        var best = emptyList<Int>()
        for (line in lines) {
            if (Regex("servings? (?:per|size)").containsMatchIn(line)) continue
            val hits = (hundred.findAll(line).map { it.range.first to 100 } + serving.findAll(line).map { it.range.first to 1 })
                .sortedBy { it.first }.map { it.second }.distinct().toList()
            if (hits.size > best.size) best = hits
        }
        if (best.size == 1) {
            // Headers split over two printed lines: "per 100g" above or below "per serving".
            val other = lines.filterNot { Regex("servings? (?:per|size)").containsMatchIn(it) }
                .any { if (best[0] == 100) serving.containsMatchIn(it) else hundred.containsMatchIn(it) }
            if (other) return listOf(100, 1)
        }
        return best
    }

    private fun servingGrams(lines: List<String>): Double? {
        val grams = Regex("(\\d+(?:[.,]\\d+)?)\\s*(?:g|ml)(?![a-z])")
        for (l in lines) {
            if (!Regex("serving|portion|per (?:bar|pack|slice|biscuit|piece)").containsMatchIn(l)) continue
            grams.findAll(l).mapNotNull { number(it.groupValues[1]) }.firstOrNull { it != 100.0 && it in 1.0..1500.0 }?.let { return it }
            // "(55g)" is often read as "(559)".
            Regex("\\((\\d{2,4})9\\)").find(l)?.let { m -> m.groupValues[1].toDoubleOrNull()?.let { return it } }
        }
        return null
    }

    private fun build(got: Map<Field, List<Value>>, col: Int, warnings: MutableList<String>): Nutrients? {
        fun v(f: Field) = got[f]?.let { it.getOrNull(col) ?: if (col == 0) it.firstOrNull() else null }
        fun grams(x: Value?) = x?.let { if (it.unit == "mg") it.number / 1000 else it.number }
        val energy = v(Field.KCAL)
        val kcal = energy?.let { if (it.unit == "kj") it.number / 4.184 else it.number }

        // A printed "8g" is often read as "89". Try dropping that 9 when it makes the energy add up.
        fun options(f: Field): List<Double> {
            val x = v(f) ?: return listOf(0.0)
            val cut = if (x.unit == null && x.raw.length >= 2 && x.raw.endsWith("9")) x.raw.dropLast(1).trimEnd('.', ',').let(::number) else null
            return listOfNotNull(grams(x), cut)
        }
        val complete = listOf(Field.FAT, Field.CARBS, Field.PROTEIN).all { v(it) != null }
        var fat = options(Field.FAT)[0]
        var carbs = options(Field.CARBS)[0]
        var protein = options(Field.PROTEIN)[0]
        if (kcal != null && complete) {
            fun err(f: Double, c: Double, p: Double) = abs(9 * f + 4 * c + 4 * p - kcal)
            val tolerance = max(15.0, kcal * 0.15)
            if (err(fat, carbs, protein) > tolerance) {
                val best = options(Field.FAT).flatMap { f -> options(Field.CARBS).flatMap { c -> options(Field.PROTEIN).map { p -> Triple(f, c, p) } } }
                    .minBy { err(it.first, it.second, it.third) }
                if (err(best.first, best.second, best.third) <= tolerance) { fat = best.first; carbs = best.second; protein = best.third }
            }
        }
        fun part(f: Field, whole: Double) = v(f)?.let { options(f).firstOrNull { o -> o <= whole + 0.5 } }

        val sodium = v(Field.SODIUM)?.let { if (it.unit == "g") it.number * 1000 else it.number }
            ?: grams(v(Field.SALT))?.let { it * 400 }
        if (kcal == null && !(complete)) return if (listOf(Field.FAT, Field.CARBS, Field.PROTEIN).any { v(it) != null })
            Nutrients(0.0, protein, carbs, fat) else null
        val n = Nutrients(kcal ?: 0.0, protein, carbs, fat, v(Field.FIBER)?.let { options(Field.FIBER).firstOrNull { o -> o <= max(carbs, 50.0) } },
            part(Field.SUGAR, carbs), part(Field.SAT, fat), sodium)
        if (kcal == null) {
            warnings += "The calories could not be read, so they were worked out from protein, carbs and fat."
            return n.copy(kcal = n.kcalFromMacros)
        }
        return n
    }

    private fun mismatch(n: Nutrients) = if (n.kcal <= 0) 0.0 else abs(n.kcal - n.kcalFromMacros) / n.kcal
}
