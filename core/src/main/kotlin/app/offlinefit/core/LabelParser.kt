package app.offlinefit.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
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

    /** All main values were read and they agree with each other, so the camera can stop looking. */
    val solid: Boolean get() {
        val n = perServing ?: per100 ?: return false
        val p = normalisedPer100()
        return missing.isEmpty() && warnings.isEmpty() && n.kcal > 0 &&
            (p == null || (p.kcal <= 910 && p.protein + p.carbs + p.fat <= 105))
    }

    /** Values per 100 g, worked out from the serving when the label only lists that. */
    fun normalisedPer100(): Nutrients? =
        per100 ?: servingGrams?.takeIf { it > 0 }?.let { g -> perServing?.times(100 / g) }
}

/**
 * Turns the words found on a nutrition label into numbers. Handles US and EU layouts. German and English are the main
 * languages; French, Italian, Spanish, Dutch, Polish, Turkish and Arabic names are known too.
 */
object LabelParser {
    private enum class Field { KCAL, FAT, SAT, CARBS, SUGAR, FIBER, PROTEIN, SODIUM, SALT, IGNORE }

    private val keywords: List<Pair<Regex, Field>> = listOf(
        // Lines that look like one of the wanted nutrients but are not.
        "calories from fat|includes|added sugars?|trans(?:[ -]?fat)?|(?:of which )?(?:poly|mono)[ -]?unsaturate[sd]?(?: fat)?|" +
            "cholesterol|sugar alcohols?|polyols|starch|soluble fib(?:er|re)|insoluble fib(?:er|re)|vitamin \\w+|" +
            "calcium|iron|potassium|omega[ -]?\\d|" +
            "(?:einfach|mehrfach)[ -]*unges[aä]ttigte?\\w*(?: fetts[aä]uren)?|unges[aä]ttigte?\\w*(?: fetts[aä]uren)?|mehrwertige \\w+|st[aä]rke|cholesterin|" +
            "acides gras (?:mono|poly|trans)\\w*|amidon|cholesterolo?|colesterolo?|monoinsatur\\w+|poliinsatur\\w+|polialcoholes|poliolen|zetmeel|" +
            "دهون متحوله|الدهون المتحوله|كوليسترول|الكوليسترول|سكريات مضافه|السكريات المضافه|سكر مضاف|دهون (?:احاديه|متعدده)[^\\d]*|كالسيوم|الكالسيوم|حديد|الحديد|بوتاسيوم|البوتاسيوم|فيتامين \\S+" to Field.IGNORE,
        "saturated fat|(?:of which )?saturate[sd]?(?: fat)?|sat\\.? fat|ges[aäà]t+igt\\w*(?: ?-? ?fett?s[aäà]ur\\w*)?|fetts[aäà]ur\\w*|" +
            "(?:acides gras )?satur[ée]s|(?:acidi grassi )?satur[io]\\b|(?:[aá]cidos grasos )?saturad[ao]s|verzadigd\\w*(?: vetzuren)?|kwasy \\w*(?: \\w*nasycone)?|doymu[sş] ya[gğ]|" +
            "(?:ال)?دهون (?:ال)?مشبعه|احماض دهنيه مشبعه" to Field.SAT,
        "total sugars?|(?:of which )?sugars?|zucker\\b|sucres?\\b|zuccheri|az[uú]cares|suikers?|cukry|[sş]eker(?:ler)?|(?:ال)?سكريات|(?:ال)?سكر" to Field.SUGAR,
        "total carbohydrates?|carbohydrates?|total carbs?\\.?|carbs?\\b|kohlen?hydrate?|kohle?n?hydr\\w+|glucides|carboidrati|hidratos(?: de carbono)?|carbohidratos|koolhydraten|w[eę]glowodany|karbonhidrat|" +
            "(?:ال)?كربوهي?درات|(?:ال)?كاربوهيدرات|(?:ال)?نشويات" to Field.CARBS,
        "dietary fib(?:er|re)|fib(?:er|re)s?(?: alimentaires?| alimentari)?|fibra(?: alimentaria)?|bal+aststof+e?|vezels|b[lł]onnik|\\blif\\b|(?:ال)?الياف(?: (?:ال)?غذائيه)?" to Field.FIBER,
        "total fat|fat\\b|fett\\b|mati[eè]res grasses|lipides|grass[io]\\b|grasas|vetten|vet\\b|t[lł]uszcz|ya[gğ]\\b|(?:مجموع |اجمالي )?(?:ال)?دهون(?: (?:ال)?كليه)?|(?:ال)?دسم" to Field.FAT,
        "prot[eé]ine?n?s?|proteine|prote[ií]nas|eiwei\\w*|eiwitten|bia[lł]ko|(?:ال)?بروتينات|(?:ال)?بروتين" to Field.PROTEIN,
        "sodium|natrium|(?:ال)?صوديوم" to Field.SODIUM,
        "salt|salz|\\bsel\\b|\\bsale\\b|\\bsal\\b|\\bzout\\b|\\bs[oó]l\\b|\\btuz\\b|(?:ال)?ملح" to Field.SALT,
        "calories|brennwert|energie\\w*|energy(?: value)?|energia|valeur [eé]nerg[eé]tique|[eé]nergie|valore energetico|valor energ[eé]tico|warto[sś][cć] energetyczna|enerji|" +
            "(?:ال)?سعرات(?: (?:ال)?حراريه)?|(?:ال)?طاقه|القيمه الحراريه" to Field.KCAL,
    ).map { Regex(it.first, RegexOption.IGNORE_CASE) to it.second }

    private class Value(val number: Double, val unit: String?, val raw: String)
    private val valueRegex = Regex("(\\d+(?:[.,]\\d+)*)\\s*(kcals?|cals?|kj|mg|mcg|µg|g|ml|%)?(?![a-z])")

    fun parse(words: List<OcrWord>, tiltDegrees: Double = 0.0): LabelResult {
        val tilt = straighten(words, tiltDegrees)
        val plain = parseLines(rows(words, tilt))
        if (words.none { isArabic(it.text) }) return plain
        // On an Arabic label the name stands to the right of its number.
        val rightToLeft = parseLines(rows(words, tilt, rightToLeft = true))
        return listOf(plain, rightToLeft).minBy { (if (it.found) 0 else 10) + it.missing.size + it.warnings.size * 0.5 }
    }

    /**
     * The tilt at which the words line up best in rows, near the one that the text reader reports. A table is wide and its
     * rows are close together, so even one degree of error moves a number to the next row.
     */
    private fun straighten(words: List<OcrWord>, reported: Double): Double {
        val sideways = abs(reported) % 180 in 45.0..135.0
        val w = words.filter { it.text.any(Char::isLetterOrDigit) }.take(250)
        if (w.size < 4) return reported
        val cx = DoubleArray(w.size) { (w[it].left + w[it].right) / 2 }
        val cy = DoubleArray(w.size) { (w[it].top + w[it].bottom) / 2 }
        val heights = w.map { if (sideways) it.right - it.left else it.bottom - it.top }.sorted()
        val near = heights[heights.size / 2] * 0.25
        fun score(tilt: Double): Double {
            val a = Math.toRadians(-tilt)
            val y = DoubleArray(w.size) { cx[it] * sin(a) + cy[it] * cos(a) }.also { it.sort() }
            var sum = 0.0
            for (i in y.indices) {
                var j = i + 1
                while (j < y.size && y[j] - y[i] < near * 3) { val d = (y[j] - y[i]) / near; sum += exp(-d * d); j++ }
            }
            return sum
        }
        return (-20..20).map { reported + it * 0.25 }.maxByOrNull { score(it) - abs(it - reported) * 1e-3 } ?: reported
    }

    private fun isArabic(s: String) = s.any { it in '\u0600'..'\u06ff' }

    /** Rebuilds the printed rows: text recognisers often return the name and value columns separately. */
    fun rows(words: List<OcrWord>, tiltDegrees: Double = 0.0, rightToLeft: Boolean = false): List<String> {
        val a = Math.toRadians(-tiltDegrees)
        val straight = words.filter { it.text.isNotBlank() }.map { w ->
            val x = w.cx * cos(a) - w.cy * sin(a)
            val y = w.cx * sin(a) + w.cy * cos(a)
            // A phone held sideways gives boxes that are tall instead of wide.
            val sideways = abs(tiltDegrees) % 180 in 45.0..135.0
            val hw = (if (sideways) w.height else w.right - w.left) / 2
            val hh = (if (sideways) w.right - w.left else w.height) / 2
            OcrWord(w.text, x - hw, y - hh, x + hw, y + hh)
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
        return rows.map { r ->
            if (!rightToLeft) r.sortedBy { it.left }.joinToString(" ") { it.text }
            // Latin units inside Arabic text still read left to right: turn "g 8" back into "8 g".
            else r.sortedByDescending { it.right }.joinToString(" ") { it.text }.replace(Regex("(?<![\\w.])(kcal|kj|mg|g)\\s+([\\d٠-٩][\\d٠-٩.,٫]*)", RegexOption.IGNORE_CASE), "$2 $1")
        }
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
                // "57,5 g  17,3 g" is often read as "57,5 9 17,3 9". A bare 9 after a bare number is that g.
                if (field != Field.KCAL && values.size > max(1, nCols)) values = values.filterIndexed { k, v -> !(k > 0 && v.raw == "9" && v.unit == null && values[k - 1].unit == null) }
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
        // Europe must print values per 100 g, so that is the best guess when the header was not read.
        else if (columns.isEmpty() && clean.none { "calories" in it || "serving" in it }) per100 = column(0)
        else perServing = column(0)

        val base = perServing ?: per100
        val missing = buildList {
            if (Field.KCAL !in got) add(t("calories", "السعرات"))
            if (Field.PROTEIN !in got) add(t("protein", "البروتين"))
            if (Field.CARBS !in got) add(t("carbs", "الكربوهيدرات"))
            if (Field.FAT !in got) add(t("fat", "الدهون"))
        }
        if (base == null || missing.size >= 3) return LabelResult(null, null, serving, missing, warnings.distinct())
        if (missing.isEmpty() && mismatch(base) > 0.2 && abs(base.kcal - base.kcalFromMacros) > 25) {
            warnings += t("The calories do not match the protein, carbs and fat. Check the numbers against the label.", "السعرات لا تتوافق مع البروتين والكربوهيدرات والدهون. قارن الأرقام مع الملصق.")
        }
        return LabelResult(perServing, per100, serving, missing, warnings.distinct())
    }

    private fun clean(s: String) = plainArabic(s.lowercase()).replace('ß', 's')
        // Arabic units after a number.
        .replace(Regex("(?<=\\d)\\s*(?:كيلو ?كالوري|كالوري|كيلو سعر\\S*|سعر\\S*(?: حراري\\S*)?|ك\\.? ?سعر\\S*)"), " kcal ")
        .replace(Regex("(?<=\\d)\\s*(?:كيلو ?جول|ك\\.? ?جول|كج)(?!\\p{L})"), " kj ")
        .replace(Regex("(?<=\\d)\\s*(?:ملليجرام|مليجرام|ملغرام|ملي ?غرام|ملغم|ملجم|ملغ|ملج|مجم|مغ)(?!\\p{L})"), " mg ")
        .replace(Regex("(?<=\\d)\\s*(?:غرام|جرام|جم|غم|غ|ج)(?!\\p{L})"), " g ")
        .replace(Regex("(?<=\\d)\\s*(?:ملل|مل)(?!\\p{L})"), " ml ")
        .replace('’', '\'').replace('|', ' ')
        .replace(Regex("(?<![a-z0-9])o\\s*(?=(?:m?g|%)(?![a-z]))"), "0")
        .replace(Regex("(?<=\\d)o(?=\\s*(?:m?g|%|kcal|kj)?(?![a-z]))"), "0")
        .replace(Regex("(?<![a-z0-9])[li](?=\\d*\\s*m?g(?![a-z]))"), "1")
        .replace(Regex("(?<=\\d)\\s+(?=[.,]\\d)"), "")
        .replace(Regex("\\s+"), " ").trim()

    private fun isReferenceLine(l: String) =
        Regex("2[., ]?000 ?(?:kcal|calor|cal\\b)|8[., ]?400 ?kj|daily value \\(|% ?dv|calories a day|reference intake (?:of|for)|referenzmenge f|durchschnittlichen erwachsenen|adulte type|قيمه اليوميه").containsMatchIn(l)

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

    private fun number(s: String, energy: Boolean = false): Double? {
        val thousands = Regex("[1-9]\\d{0,2}(?:[.,]\\d{3})+")
        val t = if (thousands.matches(s) && (energy || s.contains(','))) s.replace(Regex("[.,]"), "") else s.replace(',', '.')
        return t.toDoubleOrNull()
    }

    private fun values(segment: String, field: Field): List<Value> {
        // "per 100 g" and "(30 g)" describe an amount of food, not a nutrient.
        val s = segment.replace(Regex("(?:\\b(?:per|pro|je|par|por|لكل|في)|/)\\s*\\d+\\s*(?:g|ml)\\b"), " ")
        val all = valueRegex.findAll(s).mapNotNull { m ->
            number(m.groupValues[1], field == Field.KCAL)?.let { Value(it, m.groupValues[2].ifEmpty { null }, m.groupValues[1]) }
        }.filter { it.unit != "%" && it.unit != "ml" }.toList()
        return when (field) {
            Field.KCAL -> {
                // "1604/380 kJ/kcal": two numbers 4.18 apart are kJ and kcal, whatever the units next to them say.
                val pairs = all.zipWithNext().filter { (a, b) -> b.number >= 5 && a.number / b.number in 4.0..4.4 }.map { Value(it.second.number, "kcal", it.second.raw) }
                if (pairs.isNotEmpty()) return pairs
                val kcal = all.filter { it.unit?.contains("cal") == true }
                kcal.ifEmpty { all.filter { it.unit == null || it.unit == "kj" }.let { v -> if (v.any { it.unit == "kj" }) v.filter { it.unit == "kj" } else v } }
            }
            Field.SODIUM -> all
            else -> all.filter { it.unit == null || it.unit == "g" || it.unit == "mg" }
        }
    }

    /** 100 for a "per 100 g" column and 1 for a "per serving" column, left to right. */
    private fun columnOrder(lines: List<String>): List<Int> {
        val hundred = Regex("\\b100\\s*(?:g|ml)\\b")
        val unit = "(?:serving|portion|porzione|porci[oó]n|portie|porsiyon|bar|pack|slice|biscuit|piece|bowl|can|bottle|pot|st[uü]ck|riegel|scheibe|becher|packung|glas|keks|beutel|flasche|dose|حصه|الحصه)"
        val serving = Regex("(?:\\b(?:per|each|pro|je|par|por|لكل)|/)\\s*(?:\\d+\\s*(?:g|ml)\\s*)?(?:1 |une? )?$unit|\\b(?:per|each|pro|je|par|por|لكل)\\s*\\(?(?!100(?!\\d))\\d+\\s*(?:g|ml)\\b|حصه")
        var best = emptyList<Int>()
        for (line in lines) {
            if (Regex("servings? (?:per|size)").containsMatchIn(line)) continue
            val hits = (hundred.findAll(line).map { it.range.first to 100 } + serving.findAll(line).map { it.range.first to 1 })
                .sortedBy { it.first }.map { it.second }.distinct().toList().let { h ->
                    // "100 g   30 g" as a bare header.
                    if (h == listOf(100) && segments(line).isEmpty() && Regex("\\b(?!100(?!\\d))\\d{2,3}\\s*(?:g|ml)\\b").containsMatchIn(line)) listOf(100, 1) else h
                }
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
            if (!Regex("serving|portion|porzione|porci[oó]n|حصه|(?:per|pro|je) (?:bar|pack|slice|biscuit|piece|st[uü]ck|riegel|scheibe|becher|glas|keks|beutel|\\d)").containsMatchIn(l)) continue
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
            warnings += t("The calories could not be read, so they were worked out from protein, carbs and fat.", "تعذرت قراءة السعرات، فتم حسابها من البروتين والكربوهيدرات والدهون.")
            return n.copy(kcal = n.kcalFromMacros)
        }
        return n
    }

    private fun mismatch(n: Nutrients) = if (n.kcal <= 0) 0.0 else abs(n.kcal - n.kcalFromMacros) / n.kcal
}
