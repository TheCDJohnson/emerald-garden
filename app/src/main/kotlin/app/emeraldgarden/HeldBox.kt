package app.emeraldgarden

/**
 * The box in which the game shows the stats of a chao. While Sonic holds one and the app shows its own cards, this keeps that
 * box beside the picture, where nobody sees it. The game opens, moves and closes it as ever. Call [onField] while the game
 * stands still.
 */
class HeldBox(private val p: GardenProfile, private val memory: GameMemory, private val reader: ChaoReader, private val onLog: (String) -> Unit = {}) {
    /** The record of the chao whose box opened while Sonic holds it. */
    private var open = 0
    private var moved = false
    private var told = false

    /** [ours] is whether the app shows its cards. Gives true from the moment the game opens the box until Sonic lets go of the chao. */
    fun onField(ours: Boolean): Boolean {
        val held = reader.held()
        if (held == 0) { open = 0; moved = false; return false }
        if (held != open) { open = 0; moved = false }
        val box = box(held)
        if (box != 0) {
            open = held
            if (ours) {
                // The game may want it on the other side of Sonic, so this says so each time.
                put(box, AWAY)
                moved = true
            } else if (moved) { put(box, LEFT); moved = false }
        }
        return ours && open != 0
    }

    /** The game's work for the box of the chao with this record, or 0. */
    private fun box(record: Int): Int {
        val b = p.statsBox
        val task = memory.i32(memory.i32(p.moduleBss) + b.task)
        if (!inRam(task)) return 0
        val work = memory.i32(task + b.work)
        if (!inRam(work) || memory.i32(work + b.record) != record) return 0
        // It never moves up or down, so anything else is not the box.
        val sure = Float.fromBits(memory.i32(work + b.y)) == b.usualY && memory.u8(work + b.mode) <= b.lastMode
        if (!sure && !told) { told = true; onLog("the game's stats box is not where the profile says") }
        return if (sure) work else 0
    }

    private fun put(box: Int, x: Float) { for (at in listOf(p.statsBox.x, p.statsBox.goalX)) memory.write(box + at, x.toRawBits(), 4) }
    private fun inRam(at: Int) = at ushr 24 in 0x80..0x81

    companion object {
        /** In the game's own picture, which is 640 wide. */
        const val AWAY = -2000f
        const val LEFT = 120f
    }
}
