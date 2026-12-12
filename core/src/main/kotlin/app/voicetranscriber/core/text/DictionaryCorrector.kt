package app.voicetranscriber.core.text

/** A user defined term ("Tingeltangel GmbH") plus optional known misrecognitions ("Tingel Tangel"). */
data class DictionaryTerm(val term: String, val variants: List<String> = emptyList())

enum class CorrectionKind {
    /** A variant the user explicitly listed for this term was found. */
    VARIANT,
    /** Same letters, only capitalisation, spaces or hyphens differ ("chat gpt" -> "ChatGPT"). */
    SPELLING,
    /** Sounds the same (Kölner Phonetik) and is spelled very similarly ("Maier" -> "Meyer"). */
    PHONETIC,
}

/** One replacement. [start]/[end] refer to the uncorrected text. */
data class Correction(
    val start: Int,
    val end: Int,
    val original: String,
    val replacement: String,
    val kind: CorrectionKind,
)

data class CorrectionResult(val originalText: String, val correctedText: String, val corrections: List<Correction>)

/**
 * Careful, traceable post-correction with the personal dictionary.
 *
 * Principles:
 *  - Only whole words are replaced, never sentence parts or word order.
 *  - Frequent German words are never replaced phonetically (meaning could change).
 *  - Phonetic matches need the same Kölner-Phonetik code AND a high spelling similarity.
 *  - Every change is returned as a [Correction] so the UI can show and undo it.
 */
class DictionaryCorrector(
    terms: List<DictionaryTerm>,
    private val minPhoneticSimilarity: Double = 0.7,
) {
    private class Entry(
        val term: String,
        val norm: String,
        val code: String,
        val wordCount: Int,
        val variantNorms: Set<String>,
    )

    private val entries: List<Entry> = terms.filter { it.term.isNotBlank() }.map { t ->
        val termWords = Tokens.words(t.term)
        val norm = termWords.joinToString("") { Tokens.normalize(it.text) }
        Entry(
            term = t.term.trim(),
            norm = norm,
            code = ColognePhonetics.encode(norm),
            wordCount = termWords.size.coerceAtLeast(1),
            variantNorms = t.variants.map { v -> Tokens.words(v).joinToString("") { Tokens.normalize(it.text) } }
                .filter { it.isNotEmpty() }.toSet(),
        )
    }.filter { it.norm.isNotEmpty() }

    private val allTermNorms = entries.map { it.norm }.toSet()

    fun correct(text: String): CorrectionResult {
        if (entries.isEmpty() || text.isBlank()) return CorrectionResult(text, text, emptyList())
        val words = Tokens.words(text)
        val corrections = ArrayList<Correction>()
        var i = 0
        while (i < words.size) {
            val match = bestMatchAt(text, words, i)
            if (match != null) {
                corrections.add(match.first)
                i += match.second
            } else {
                i++
            }
        }
        val sb = StringBuilder()
        var pos = 0
        for (c in corrections) {
            sb.append(text, pos, c.start).append(c.replacement)
            pos = c.end
        }
        sb.append(text, pos, text.length)
        return CorrectionResult(text, sb.toString(), corrections)
    }

    /** Returns the correction starting at word [i] and the number of words it consumes. */
    private fun bestMatchAt(text: String, words: List<Token>, i: Int): Pair<Correction, Int>? {
        var best: Pair<Correction, Int>? = null
        var bestRank = Int.MAX_VALUE
        for (e in entries) {
            val minLen = (e.wordCount - 1).coerceAtLeast(1)
            val maxLen = (e.wordCount + 1).coerceAtMost(4)
            for (len in maxLen downTo minLen) {
                if (i + len > words.size) continue
                val span = words.subList(i, i + len)
                // Spans never cross sentence punctuation.
                if (len > 1 && crossesPunctuation(text, span)) continue
                val start = span.first().start
                val end = span.last().end
                val original = text.substring(start, end)
                val spanNorm = span.joinToString("") { Tokens.normalize(it.text) }
                val kind = classify(e, original, spanNorm, span, len) ?: continue
                val rank = kind.ordinal * 10 + (4 - len)
                if (rank < bestRank) {
                    bestRank = rank
                    best = Correction(start, end, original, e.term, kind) to len
                }
            }
        }
        return best
    }

    private fun classify(e: Entry, original: String, spanNorm: String, span: List<Token>, len: Int): CorrectionKind? {
        if (original == e.term) return null
        if (spanNorm in e.variantNorms) return CorrectionKind.VARIANT
        if (spanNorm == e.norm) {
            // Do not "correct" the capitalisation of ordinary words the user happened to add.
            if (len == 1 && CommonGermanWords.contains(spanNorm)) return null
            return CorrectionKind.SPELLING
        }
        // Phonetic matching: strict conditions.
        if (len != e.wordCount && len != e.wordCount + 1) return null
        if (e.norm.length < 4) return null
        if (span.any { CommonGermanWords.contains(it.text) }) return null
        if (span.any { it.text.any(Char::isDigit) }) return null
        if (spanNorm in allTermNorms) return null
        val ratio = spanNorm.length.toDouble() / e.norm.length
        if (ratio < 0.75 || ratio > 1.34) return null
        if (ColognePhonetics.encode(spanNorm) != e.code || e.code.isEmpty()) return null
        if (EditDistance.similarity(spanNorm, e.norm) < minPhoneticSimilarity) return null
        return CorrectionKind.PHONETIC
    }

    private fun crossesPunctuation(text: String, span: List<Token>): Boolean {
        for (k in 0 until span.size - 1) {
            val between = text.substring(span[k].end, span[k + 1].start)
            if (between.any { it in ".,;:!?()\"\n" }) return true
        }
        return false
    }
}
