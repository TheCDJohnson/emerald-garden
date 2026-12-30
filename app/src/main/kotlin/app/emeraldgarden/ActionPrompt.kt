package app.emeraldgarden

/**
 * The game's hint at the top right of the garden: the B button and a word for what it does right now, such as picking up. The game
 * looks each action up in a list to find its word. Where the app shows the hint itself, this empties that list, so that the game
 * finds no word and draws nothing, and gives the app the game's own word. Call [onField] while the game stands still.
 */
class ActionPrompt(private val p: GardenProfile, private val memory: GameMemory, private val onLog: (String) -> Unit = {}) {
    private val a = p.prompt
    /** The game's list as it was: an action and its word in each place. */
    private var list: List<Pair<Int, Int>>? = null
    private var empty = false
    private var told = false
    private var missing = 0
    /** What B does, or null. */
    @Volatile var word: String? = null; private set

    fun onField(ours: Boolean) {
        val known = if (ours) list ?: read().also { list = it } else list
        if (ours && known == null && !told) { told = true; onLog("the game's list of actions is not where the profile says") }
        if (known != null && ours != empty) {
            for (at in a.starts) memory.write(a.list + at * 8, if (ours) END else known[at].first, 4)
            empty = ours
        }
        val now = if (ours && known != null) wordNow(known) else null
        // The game makes its list of what Sonic can do anew in each picture, so one look may find it empty.
        if (now != null) { word = now; missing = 0 } else if (!ours || ++missing > PATIENCE) word = null
    }

    /** As the game does it in HudActionPromptDisp. */
    private fun wordNow(list: List<Pair<Int, Int>>): String? {
        if (memory.u8(a.shown) == 0 || memory.u8(a.covered) != 0) return null
        val player = memory.i32(p.record.player)
        if (!inRam(player)) return null
        val count = memory.u8(player + a.count)
        if (count !in 1..MOST) return null
        val can = List(count) { memory.u8(player + a.actions + it).toByte().toInt() }
        val picked = memory.u8(player + a.selected).toByte().toInt()
        val base = memory.u8(player + a.base)
        val action = if (picked in can) picked else can[0].also { if (base to it in SILENT) return null }
        // Nothing to say while the button is down, but for a few moves.
        if (memory.i32(a.button) and memory.i32(a.pad) != 0 && base to action !in WHILE_DOWN) return null
        val start = if (action < OWN) 0 else a.own[memory.u8(player + a.character)] ?: return null
        val found = list.drop(start).takeWhile { it.first != END }.firstOrNull { it.first == action } ?: return null
        return text(found.second)
    }

    private fun text(number: Int): String? {
        val bank = memory.i32(a.words)
        if (!inRam(bank)) return null
        val at = bank + memory.i32(bank + number * 4)
        if (!inRam(at)) return null
        val said = StringBuilder()
        for (i in 0 until LONGEST) {
            val c = memory.u8(at + i)
            if (c == 0) return said.toString().trim().replace(Regex(" +"), " ").ifEmpty { null }
            // What is not a letter tells the game how to set the line.
            said.append(if (c in 0x20..0x7E) c.toChar() else ' ')
        }
        return null
    }

    /** Null when what is there cannot be the list. */
    private fun read(): List<Pair<Int, Int>>? {
        val all = List(a.length) { memory.i32(a.list + it * 8) to memory.i32(a.list + it * 8 + 4) }
        val good = all.all { (action, word) -> action == END || action in 0..0x7F && word in 0..0xFFF } &&
            all.last().first == END && all.count { it.first == END } >= a.own.values.distinct().size
        return all.takeIf { good }
    }

    private fun inRam(at: Int) = at ushr 24 in 0x80..0x81

    private companion object {
        const val END = -1
        const val MOST = 8
        const val LONGEST = 40
        const val PATIENCE = 4
        /** From here on a character has a list of its own. */
        const val OWN = 0x3B
        /** By the character's kind: moves the game only names once the player has picked them, and moves it names while B is down. */
        val SILENT = setOf(4 to 0x47, 5 to 0x47, 4 to 0x4D, 5 to 0x4D, 2 to 0x3C, 3 to 0x3C)
        val WHILE_DOWN = setOf(0 to 0x3C, 1 to 0x3C, 6 to 0x42, 7 to 0x42)
    }
}
