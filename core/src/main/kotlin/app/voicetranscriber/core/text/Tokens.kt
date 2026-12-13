package app.voicetranscriber.core.text

/** A word or punctuation token with its character range in the source text. */
data class Token(val text: String, val start: Int, val end: Int) {
    val isWord: Boolean get() = text.any { it.isLetterOrDigit() }
}

object Tokens {

    /** Splits text into word tokens (letters, digits, inner apostrophes/hyphens). */
    fun words(text: String): List<Token> {
        val result = ArrayList<Token>()
        var i = 0
        while (i < text.length) {
            if (text[i].isLetterOrDigit()) {
                val start = i
                while (i < text.length && (text[i].isLetterOrDigit() ||
                        ((text[i] == '-' || text[i] == '\'' || text[i] == '’') &&
                            i + 1 < text.length && text[i + 1].isLetterOrDigit()))
                ) i++
                result.add(Token(text.substring(start, i), start, i))
            } else {
                i++
            }
        }
        return result
    }

    /** Splits text into whitespace separated chunks, keeping punctuation attached (for display diffs). */
    fun chunks(text: String): List<Token> {
        val result = ArrayList<Token>()
        var i = 0
        while (i < text.length) {
            if (text[i].isWhitespace()) { i++; continue }
            val start = i
            while (i < text.length && !text[i].isWhitespace()) i++
            result.add(Token(text.substring(start, i), start, i))
        }
        return result
    }

    /** Lower case, umlauts and ß folded, everything except letters/digits removed. */
    fun normalize(word: String): String {
        val sb = StringBuilder(word.length)
        for (c in word.lowercase()) {
            when (c) {
                'ä' -> sb.append("ae")
                'ö' -> sb.append("oe")
                'ü' -> sb.append("ue")
                'ß' -> sb.append("ss")
                else -> if (c.isLetterOrDigit()) sb.append(c)
            }
        }
        return sb.toString()
    }

    /** Joins segment transcripts into one text with clean spacing. */
    fun joinSegments(parts: List<String>): String =
        tidySpacing(parts.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" "))

    /**
     * Purely typographic cleanup, the words are never changed: removes spaces before
     * punctuation ("Anna ." -> "Anna.", some NeMo models emit this) and collapses repeated spaces.
     */
    fun tidySpacing(text: String): String =
        text.replace(Regex("[ \\t]+([.,!?;:])(?=\\s|$)"), "$1")
            .replace(Regex("[ \\t]{2,}"), " ")
            .trim()
}
