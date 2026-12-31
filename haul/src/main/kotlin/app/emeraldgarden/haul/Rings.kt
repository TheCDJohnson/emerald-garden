package app.emeraldgarden.haul

/**
 * Writes what the player wins and spends in the tiny garden into the [journal]. The rings of a small game come one by one,
 * so it waits until there were none for half a second.
 */
class RingSlip(private val journal: Journal) {
    private var joined = journal.tinyJoined
    private var sum = 0
    private var quiet = 0

    /** Once for each picture. [change] is null while the tiny garden has not got the rings yet. */
    @Synchronized fun turn(change: Int?) {
        if (change == null) return
        if (change != 0) { sum += change; quiet = 0 } else quiet++
        if (!joined || sum != 0 && quiet >= WAIT) flush()
    }

    @Synchronized fun flush() {
        if (sum == 0 && quiet == 0) return
        if (sum != 0 || !joined) journal.tinyRings(sum)
        joined = true
        sum = 0
        quiet = 0
    }

    private companion object { const val WAIT = 30 }
}

/**
 * Keeps the rings of the big Chao Garden and of the tiny one on its controller port the same: what the player wins or spends
 * in one also comes into or goes out of the other. [game] is the big one's total at the start. The tiny one shows [max] at most.
 */
class RingPurse(game: Int, private val max: Int) {
    var game = game; private set
    /** What the tiny garden shows. */
    var tiny = game.coerceIn(0, max); private set
    private var sinceLink = LINK_TURNS
    /** How often a chao came with rings that the player had already. */
    var refused = 0; private set

    /**
     * [now] is the big one's total, and [won] what the player won and spent in the tiny one since the last turn. Afterwards
     * the big one's total has to be [game], and the tiny one needs as many rings more as this gives.
     */
    fun turn(now: Int, won: Int, linked: Boolean): Int {
        sinceLink = if (linked) 0 else minOf(sinceLink + 1, LINK_TURNS)
        // A chao from the tiny garden brings the rings from there along. They are the same rings, so they do not count again.
        val again = sinceLink < LINK_TURNS && tiny > 0 && now - game == tiny
        if (again) refused++ else game = now
        game = (game + won).coerceAtLeast(0)
        val shown = (tiny + won).coerceIn(0, max)
        tiny = game.coerceAtMost(max)
        return tiny - shown
    }

    private companion object {
        /** Half a minute. */
        const val LINK_TURNS = 1800
    }
}
