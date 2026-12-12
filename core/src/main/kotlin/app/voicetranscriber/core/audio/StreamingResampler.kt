package app.voicetranscriber.core.audio

/**
 * Converts decoded audio block by block to 16 kHz mono without holding the
 * original (e.g. 48 kHz stereo) recording in memory. Internally the input is
 * processed in windows of [blockSeconds] with enough context on both sides so the
 * result is identical to resampling the whole signal at once.
 */
class StreamingResampler(
    private val inRate: Int,
    private val outRate: Int,
    private val blockSeconds: Int = 10,
) {
    private val context = 64 * maxOf(1, inRate / outRate + 1) // >= filter half width in input samples
    private var pending = FloatArray(0)   // input samples not yet fully consumed
    private var pendingOffset = 0L        // absolute index of pending[0]
    private var nextOut = 0L              // absolute index of the next output sample
    private val out = FloatAccumulator()
    private var finished = false

    /** Adds mono samples at [inRate]. */
    fun push(samples: FloatArray, length: Int = samples.size) {
        check(!finished)
        if (length == 0) return
        val merged = FloatArray(pending.size + length)
        System.arraycopy(pending, 0, merged, 0, pending.size)
        System.arraycopy(samples, 0, merged, pending.size, length)
        pending = merged
        val block = blockSeconds * inRate
        while (pending.size >= block + 2 * context) process(final = false)
    }

    /** Flushes the remaining input and returns all output produced so far. */
    fun finish(): FloatArray {
        if (!finished) {
            process(final = true)
            finished = true
        }
        return out.toArray()
    }

    val outputSize: Int get() = out.size

    private fun process(final: Boolean) {
        if (inRate == outRate) {
            val take = if (final) pending.size else pending.size - context
            out.add(pending, 0, take)
            nextOut += take
            pending = pending.copyOfRange(take, pending.size)
            pendingOffset += take
            return
        }
        val ratio = outRate.toDouble() / inRate
        // Output samples whose filter support lies fully inside the buffer (or all, if final).
        val lastInputAbs = pendingOffset + pending.size
        val totalOutIfFinal = Math.floor((lastInputAbs) * ratio).toLong()
        val limitOut = if (final) totalOutIfFinal else Math.floor((lastInputAbs - context) * ratio).toLong()
        if (limitOut <= nextOut) return
        // Resample the pending window and pick the outputs that map to [nextOut, limitOut).
        val windowStartAbs = pendingOffset
        val resampled = Resampler.resampleRange(pending, inRate, outRate, windowStartAbs, nextOut, limitOut)
        out.add(resampled, 0, resampled.size)
        nextOut = limitOut
        // Keep only what is still needed as left context for the next outputs.
        val neededFromAbs = (Math.floor(nextOut / ratio).toLong() - context).coerceAtLeast(pendingOffset)
        val drop = (neededFromAbs - pendingOffset).toInt()
        if (drop > 0) {
            pending = pending.copyOfRange(drop, pending.size)
            pendingOffset += drop
        }
    }
}

/** Growable float buffer. */
class FloatAccumulator(initial: Int = 1 shl 16) {
    private var data = FloatArray(initial)
    var size = 0
        private set

    fun add(src: FloatArray, from: Int, length: Int) {
        if (length <= 0) return
        if (size + length > data.size) {
            var cap = data.size
            while (cap < size + length) cap *= 2
            data = data.copyOf(cap)
        }
        System.arraycopy(src, from, data, size, length)
        size += length
    }

    fun toArray(): FloatArray = data.copyOf(size)
}
