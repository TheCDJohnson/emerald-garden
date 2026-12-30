package app.emeraldgarden

/**
 * Keeps what lies on the garden floor when the player leaves.
 *
 * The game notes where things lie just before it saves or changes the area. It goes through its list only as far as
 * there are things in it, although the list has gaps once a fruit is eaten or a chao has put on a hat. So it misses the
 * things at the end. One that was never noted has no garden in the save, and the game throws it away on the next
 * visit. This notes the missed ones, the same way.
 */
class GardenFloor(private val p: GardenProfile, private val memory: GameMemory, private val log: (String) -> Unit) {
    private var last = 0

    /** Call while Sonic is in [garden] and the game stands still. */
    fun noteMissed(garden: Int) {
        val w = p.world
        val bss = memory.i32(p.moduleBss)
        val saves = bss + p.saveRecord + (if (memory.i32(p.saveCardChannel) == 1) 1 else 0) * p.floorCard
        var missed = 0
        for (category in w.categories) {
            val count = memory.i32(bss + w.count + category * 4)
            if (count !in 1 until w.places) continue
            for (i in count until w.places) {
                val entry = bss + w.list + (category * w.places + i) * w.stride
                val task = memory.i32(entry + w.task)
                val record = memory.i32(entry + w.record)
                // No record: the save has no room for it.
                if (task ushr 28 != 8 || record - saves !in 0 until p.floorCard || memory.u16(record).toShort() < 0) continue
                val work = memory.i32(task + w.work)
                if (work ushr 28 != 8) continue
                missed++
                if (category == w.fruit) memory.write(record + w.state, memory.i32(work + w.size), 2)
                // Something that fell out of the garden stays where it was last noted.
                if (Float.fromBits(memory.i32(work + w.position + 4)) >= LOWEST) {
                    for (axis in 0 until 12 step 4) memory.write(record + w.at + axis, memory.i32(work + w.position + axis), 4)
                }
                memory.write(record + w.area, garden, 2)
            }
        }
        if (missed != last) log("noted $missed things on the floor that the game would forget")
        last = missed
    }

    /** Whether the thing with this [record] is in the garden already. Then its record is not free to take. */
    fun isThere(category: Int, record: Int): Boolean {
        val w = p.world
        val list = memory.i32(p.moduleBss) + w.list + category * w.places * w.stride
        return (0 until w.places).any { memory.i32(list + it * w.stride + w.task) != 0 && memory.i32(list + it * w.stride + w.record) == record }
    }

    private companion object { const val LOWEST = -100f }
}
