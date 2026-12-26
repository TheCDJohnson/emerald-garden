package app.emeraldgarden.phase0

/** Collects one time per frame without allocating. Times are in nanoseconds, results in milliseconds. */
class FrameStats(private val budgetNs: Long) {
    private val buckets = IntArray(BUCKETS)
    private var sum = 0L
    private var longest = 0L
    var count = 0; private set
    /** Frames that took longer than the time one frame has. */
    var late = 0; private set

    fun add(ns: Long) {
        buckets[(ns / BUCKET_NS).coerceIn(0, BUCKETS - 1L).toInt()]++
        sum += ns
        count++
        if (ns > longest) longest = ns
        if (ns > budgetNs) late++
    }

    fun clear() {
        buckets.fill(0)
        sum = 0
        longest = 0
        count = 0
        late = 0
    }

    val mean get() = if (count == 0) 0.0 else sum / 1e6 / count
    val max get() = longest / 1e6

    /** The time that [percent] of frames stayed within, rounded up to 0.05 ms. */
    fun percentile(percent: Double): Double {
        if (count == 0) return 0.0
        val target = Math.ceil(count * percent / 100).toInt().coerceAtLeast(1)
        var seen = 0
        for (i in buckets.indices) {
            seen += buckets[i]
            if (seen >= target) return if (i == BUCKETS - 1) max else (i + 1) * BUCKET_NS / 1e6
        }
        return max
    }

    private companion object {
        const val BUCKET_NS = 50_000L
        const val BUCKETS = 2000
    }
}
