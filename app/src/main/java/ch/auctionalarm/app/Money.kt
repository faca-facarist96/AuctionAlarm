package ch.auctionalarm.app

import kotlin.math.roundToLong

object Money {
    /** Copper -> "4g 20s 5c". */
    fun format(copper: Double): String {
        val c = copper.roundToLong()
        val g = c / 10000
        val s = (c % 10000) / 100
        val k = c % 100
        val parts = mutableListOf<String>()
        if (g > 0) parts.add("${g}g")
        if (s > 0 || (g > 0 && k > 0)) parts.add("${s}s")
        if (k > 0 || parts.isEmpty()) parts.add("${k}c")
        return parts.joinToString(" ")
    }

    /**
     * Parses "4g 20s 5c", "20s", "75c", "1g50s" or a plain number (= gold).
     * Returns copper or null.
     */
    fun parse(text: String): Double? {
        val t = text.trim().lowercase().replace(",", ".")
        if (t.isEmpty()) return null
        t.toDoubleOrNull()?.let { return it * 10000 }
        val re = Regex("""(\d+(?:\.\d+)?)\s*([gsck])""")
        var total = 0.0
        var matched = false
        for (m in re.findAll(t)) {
            matched = true
            val v = m.groupValues[1].toDouble()
            total += when (m.groupValues[2]) {
                "g" -> v * 10000
                "s" -> v * 100
                else -> v
            }
        }
        val leftover = re.replace(t, "").trim()
        return if (matched && leftover.isEmpty()) total else null
    }
}
