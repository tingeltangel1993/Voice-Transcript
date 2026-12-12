package app.voicetranscriber.core.text

/** One displayed word of a compared text; [changed] = not present at that position in the other text. */
data class DiffWord(val text: String, val changed: Boolean)

data class DiffResult(
    val left: List<DiffWord>,
    val right: List<DiffWord>,
) {
    /** Share of words that both texts have in common (0..1). */
    val similarity: Double
        get() {
            val total = left.size + right.size
            if (total == 0) return 1.0
            val same = left.count { !it.changed } + right.count { !it.changed }
            return same.toDouble() / total
        }
}

/**
 * Word level diff based on the longest common subsequence.
 * Words are compared case-insensitively and without punctuation, so
 * "Hallo," and "hallo" count as equal while "Haus" and "Maus" differ.
 */
object WordDiff {

    /** Above this size the exact LCS table would be too big; a banded fallback is used. */
    private const val MAX_CELLS = 12_000_000L

    fun diff(leftText: String, rightText: String): DiffResult {
        val a = Tokens.chunks(leftText)
        val b = Tokens.chunks(rightText)
        val na = a.map { Tokens.normalize(it.text) }
        val nb = b.map { Tokens.normalize(it.text) }
        val (matchA, matchB) = if (a.size.toLong() * b.size <= MAX_CELLS) lcs(na, nb) else greedy(na, nb)
        return DiffResult(
            left = a.mapIndexed { i, t -> DiffWord(t.text, !matchA[i]) },
            right = b.mapIndexed { i, t -> DiffWord(t.text, !matchB[i]) },
        )
    }

    /**
     * Marks every word of [texts] that differs from the [referenceIndex] text.
     * The reference itself is marked against the first other text.
     */
    fun diffAgainstReference(texts: List<String>, referenceIndex: Int = 0): List<List<DiffWord>> {
        if (texts.size < 2) return texts.map { t -> Tokens.chunks(t).map { DiffWord(it.text, false) } }
        val ref = texts[referenceIndex]
        return texts.mapIndexed { i, t ->
            if (i == referenceIndex) {
                val other = if (referenceIndex == 0) 1 else 0
                diff(ref, texts[other]).left
            } else {
                diff(ref, t).right
            }
        }
    }

    private fun lcs(a: List<String>, b: List<String>): Pair<BooleanArray, BooleanArray> {
        val n = a.size
        val m = b.size
        val width = m + 1
        val table = IntArray((n + 1) * width)
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                table[i * width + j] = if (a[i] == b[j]) {
                    table[(i + 1) * width + j + 1] + 1
                } else {
                    maxOf(table[(i + 1) * width + j], table[i * width + j + 1])
                }
            }
        }
        val matchA = BooleanArray(n)
        val matchB = BooleanArray(m)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> { matchA[i] = true; matchB[j] = true; i++; j++ }
                table[(i + 1) * width + j] >= table[i * width + j + 1] -> i++
                else -> j++
            }
        }
        return matchA to matchB
    }

    /** Linear-memory fallback for very long texts: matches words within a sliding window. */
    private fun greedy(a: List<String>, b: List<String>): Pair<BooleanArray, BooleanArray> {
        val matchA = BooleanArray(a.size)
        val matchB = BooleanArray(b.size)
        var j = 0
        for (i in a.indices) {
            val limit = minOf(b.size, j + 20)
            for (k in j until limit) {
                if (a[i] == b[k]) { matchA[i] = true; matchB[k] = true; j = k + 1; break }
            }
        }
        return matchA to matchB
    }
}
