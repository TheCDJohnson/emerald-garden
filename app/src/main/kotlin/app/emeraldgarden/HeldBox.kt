package app.emeraldgarden

/**
 * The box in which the game shows the stats of a chao: while Sonic holds one, and while one takes what he gives it. Where the app
 * shows its own cards, this keeps that box beside the picture, where nobody sees it. The game opens, moves and closes it as ever.
 * Call [onField] while the game stands still.
 */
class HeldBox(private val p: GardenProfile, private val memory: GameMemory, private val reader: ChaoReader, private val onLog: (String) -> Unit = {}) {
    /** The record of the chao whose box opened while Sonic holds it. */
    private var open = 0
    private var moved = false
    private var told = false

    /**
     * [ours] is whether the app shows its cards. Gives the record of the chao they are about, or 0: the one whose box the game has
     * open, and until Sonic lets go of it the one in his hands, for the game closes that box when the camera looks away.
     */
    fun onField(ours: Boolean): Int {
        val held = reader.held()
        if (held != open) open = 0
        val box = box()
        val of = if (box != 0) memory.i32(box + p.statsBox.record) else 0
        if (of != 0 && of == held) open = held
        when {
            box == 0 -> moved = false
            // The game may want it on the other side of Sonic, so this says so each time.
            ours -> { put(box, AWAY); moved = true }
            moved -> { put(box, LEFT); moved = false }
        }
        return if (!ours) 0 else if (of != 0) of else open
    }

    /** The game's work for its box, or 0. */
    private fun box(): Int {
        val b = p.statsBox
        val task = memory.i32(memory.i32(p.moduleBss) + b.task)
        if (!inRam(task)) return 0
        val work = memory.i32(task + b.work)
        if (!inRam(work) || !reader.isRecord(memory.i32(work + b.record))) return 0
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
