package app.offlinefit.core

import java.nio.ByteBuffer
import java.util.zip.Inflater

/**
 * Packaged foods from Open Food Facts, found by the number under the barcode or by name.
 * The file is described in tools/build_products.py. Only the blocks that are needed get unpacked.
 */
class ProductList(file: ByteBuffer) {
    private val data = file.duplicate()
    private val blocks: Int

    init {
        require(data.getInt(0) == 0x4F465031) { "not a product file" }
        blocks = data.getInt(4)
    }

    private fun firstCode(i: Int) = data.getLong(8 + i * 16)

    private fun block(i: Int): String {
        val packed = ByteArray(data.getInt(8 + i * 16 + 12))
        data.duplicate().apply { position(data.getInt(8 + i * 16 + 8)) }.get(packed)
        val z = Inflater(true)
        try {
            z.setInput(packed)
            var out = ByteArray(packed.size * 4)
            var n = 0
            while (!z.finished()) {
                if (n == out.size) out = out.copyOf(n * 2)
                val k = z.inflate(out, n, out.size - n)
                if (k == 0 && (z.needsInput() || z.needsDictionary())) break
                n += k
            }
            return String(out, 0, n, Charsets.UTF_8)
        } finally { z.end() }
    }

    fun find(barcode: String): Food? {
        val code = codeOf(barcode) ?: return null
        var low = 0; var high = blocks - 1
        while (low < high) { val mid = (low + high + 1) / 2; if (firstCode(mid) <= code) low = mid else high = mid - 1 }
        return block(low).lineSequence().firstOrNull { it.startsWith("$code\t") }?.let(::food)
    }

    /** Products whose name or brand has every word of the query. [stop] ends the search early when the query has changed. */
    fun search(query: String, limit: Int = 30, stop: () -> Boolean = { false }): List<Food> {
        val words = fold(query).split(' ').filter { it.isNotEmpty() }
        if (words.sumOf { it.length } < 3) return emptyList()
        val asked = words.joinToString(" ") // a product called just like its brand tells nobody what it is
        // All processor cores look at once, because there are tens of megabytes to go through.
        val found = (0 until blocks).toList().parallelStream().map { i ->
            val here = mutableListOf<Pair<Int, String>>()
            if (stop()) return@map here
            val all = block(i)
            // Most blocks do not have the words at all.
            val folded = fold(all)
            if (words.any { it !in folded }) return@map here
            for (line in all.lineSequence()) {
                val a = line.indexOf('\t'); val b = line.indexOf('\t', a + 1); val c = line.indexOf('\t', b + 1); val d = line.indexOf('\t', c + 1)
                val text = fold(line.substring(a + 1, d))
                if (words.all { text.contains(it) }) {
                    val name = fold(line.substring(a + 1, b))
                    val starts = words.count { w -> Regex("(^| )${Regex.escape(w)}").containsMatchIn(text) }
                    here += (text.length + (if (name != asked) 0 else if (text == name || fold(line.substring(b + 1, c)) == name) 60 else -40) - starts * 25 + (if (line.endsWith("d")) 60 else 0)) to line
                }
            }
            here
        }.toList().flatten()
        if (stop()) return emptyList()
        return found.sortedBy { it.first }.map { food(it.second) }.distinctBy { fold(it.name) }.take(limit)
    }

    companion object {
        const val SERVING = "1 serving"
        const val PACKAGE = "package"

        /** 12-digit American codes are 13-digit codes without the leading zero, so numbers are compared, not text. */
        private fun codeOf(barcode: String) = barcode.filter { it.isDigit() }.takeIf { it.length in 7..14 }?.toLongOrNull()?.takeIf { it > 0 }

        /** The id under which a product is kept, also for one that the user scanned from its label. */
        fun idOf(barcode: String) = codeOf(barcode)?.let { "b-$it" }

        /** Whether the last digit fits the others. A blurred frame can give a wrong number. */
        fun valid(barcode: String): Boolean {
            if (barcode.length !in setOf(8, 12, 13, 14) || !barcode.all { it.isDigit() }) return false
            val sum = barcode.dropLast(1).reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum()
            return (10 - sum % 10) % 10 == barcode.last() - '0'
        }

/** Lower case, without accents and signs. Written out by hand because a search does this for every product. */
        private fun fold(s: String): String {
            val b = StringBuilder(s.length + 4)
            for (c in plainArabic(s)) when (val l = c.lowercaseChar()) {
                in 'a'..'z', in '0'..'9' -> b.append(l)
                'ä', 'à', 'á', 'â' -> b.append('a')
                'ö', 'ô', 'ó' -> b.append('o')
                'ü', 'û', 'ú' -> b.append('u')
                'é', 'è', 'ê', 'ë' -> b.append('e')
                'ß' -> b.append("ss")
                'ç' -> b.append('c')
                'ı', 'î', 'ï', 'í' -> b.append('i')
                'ş' -> b.append('s')
                'ğ' -> b.append('g')
                else -> if (l.isLetterOrDigit()) b.append(l) else if (l != '\u0307' && b.isNotEmpty() && b.last() != ' ') b.append(' ')
            }
            return b.toString().trim()
        }

        private fun food(line: String): Food {
            val c = line.split('\t')
            fun opt(i: Int) = c[i].toDoubleOrNull()
            fun num(i: Int) = opt(i) ?: 0.0
            val name = if (c[2].isEmpty()) c[1] else "${c[2]} ${c[1]}"
            return Food(
                "b-${c[0]}", name, Nutrients(num(4), num(5), num(6), num(7), opt(8), opt(9), opt(10), opt(11)?.times(400)),
                listOfNotNull(opt(12)?.let { Portion(SERVING, it) }, opt(13)?.let { Portion(PACKAGE, it) }), c[3].ifEmpty { null }, doubtful = 'd' in c[14],
            )
        }
    }
}
