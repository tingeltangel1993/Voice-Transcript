package app.voicetranscriber.core.text

/**
 * "Kölner Phonetik": phonetic code for German words.
 * Words that sound alike ("Meier", "Mayer", "Maier") get the same code ("67").
 */
object ColognePhonetics {

    fun encode(word: String): String {
        val s = word.uppercase()
            .replace("Ä", "A").replace("Ö", "O").replace("Ü", "U").replace("ß", "S")
            .filter { it in 'A'..'Z' }
        if (s.isEmpty()) return ""
        val raw = StringBuilder()
        for (i in s.indices) {
            val c = s[i]
            val prev = if (i > 0) s[i - 1] else ' '
            val next = if (i + 1 < s.length) s[i + 1] else ' '
            val code = when (c) {
                'A', 'E', 'I', 'J', 'O', 'U', 'Y' -> "0"
                'H' -> "-"
                'B' -> "1"
                'P' -> if (next == 'H') "3" else "1"
                'D', 'T' -> if (next in "CSZ") "8" else "2"
                'F', 'V', 'W' -> "3"
                'G', 'K', 'Q' -> "4"
                'C' -> if (i == 0) {
                    if (next in "AHKLOQRUX") "4" else "8"
                } else {
                    if (next in "AHKOQUX" && prev !in "SZ") "4" else "8"
                }
                'X' -> if (prev in "CKQ") "8" else "48"
                'L' -> "5"
                'M', 'N' -> "6"
                'R' -> "7"
                'S', 'Z' -> "8"
                else -> ""
            }
            raw.append(code)
        }
        // Remove "-" (H), collapse repeated digits, drop zeros except at the start.
        val noH = raw.toString().replace("-", "")
        val collapsed = StringBuilder()
        for (ch in noH) if (collapsed.isEmpty() || collapsed.last() != ch) collapsed.append(ch)
        if (collapsed.isEmpty()) return ""
        val result = StringBuilder().append(collapsed[0])
        for (i in 1 until collapsed.length) if (collapsed[i] != '0') result.append(collapsed[i])
        return result.toString()
    }
}

object EditDistance {
    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** 1.0 = identical, 0.0 = completely different. */
    fun similarity(a: String, b: String): Double {
        val longest = maxOf(a.length, b.length)
        if (longest == 0) return 1.0
        return 1.0 - levenshtein(a, b).toDouble() / longest
    }
}
