package app.emeraldgarden

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Against a stand-in that does what the decompiled box does each frame. The places in memory are made up. */
class HeldBoxTest {
    private val p = GardenProfile(File("../profiles/sa2b-gamecube-usa.json").readText())
    private val b = p.statsBox
    private val ram = Bytes()
    private val log = ArrayList<String>()
    private val box = HeldBox(p, ram, ChaoReader(p, ram), log::add)
    private val bss = 0x81350000.toInt()
    private val task = 0x80900000.toInt()
    private val work = 0x80910000.toInt()
    private val player = 0x80A00000.toInt()
    private val chao = 0x80A10000.toInt()
    private val chaoWork = 0x80A20000.toInt()
    /** The first chao's, see ChaoTest. */
    private val record = bss + 0x3E80 + 0xA64

    init {
        ram.write(p.moduleBss, bss, 4)
        ram.write(p.record.player, player, 4)
        ram.write(chao + p.record.heldWork, chaoWork, 4)
        ram.write(chaoWork + p.record.heldRecord, record, 4)
    }

    private fun put(at: Int, v: Float) = ram.write(at, v.toRawBits(), 4)
    private fun x() = Float.fromBits(ram.i32(work + b.x))
    private fun hold(on: Boolean) = ram.write(player + p.record.held, if (on) chao else 0, 4)
    private fun open(of: Int, at: Float = 120f, y: Float = 216f) {
        ram.write(bss + b.task, task, 4); ram.write(task + b.work, work, 4); ram.write(work + b.record, of, 4)
        put(work + b.x, at); put(work + b.goalX, at); put(work + b.y, y)
    }
    private fun close() = ram.write(bss + b.task, 0, 4)
    private fun game() = put(work + b.x, x() + 0.04f * (Float.fromBits(ram.i32(work + b.goalX)) - x()))

    @Test fun comesAndGoesWithTheGamesOwn() {
        assertEquals(0, box.onField(true))
        hold(true)
        assertEquals("picked up, but the game's box is not there yet", 0, box.onField(true))
        open(record)
        assertEquals(record, box.onField(true))
        repeat(200) { frame ->
            // The game wants it on the other side of Sonic.
            if (frame == 100) put(work + b.goalX, 520f)
            game()
            assertEquals(record, box.onField(true))
            assertTrue("out of the picture, with its 160 of width", x() < -100)
        }
        // The game closes it when the camera looks away, but Sonic still holds the chao.
        close(); assertEquals(record, box.onField(true))
        hold(false); assertEquals(0, box.onField(true))
        assertEquals(emptyList<String>(), log)
    }

    /** Sonic gives something to a chao that he does not hold: the game opens the box and closes it a while after. */
    @Test fun aChaoThatEats() {
        val other = record + 0x800
        open(other, 520f)
        assertEquals(other, box.onField(true)); assertEquals(HeldBox.AWAY, x())
        game(); assertEquals(other, box.onField(true)); assertTrue(x() < -100)
        close(); assertEquals(0, box.onField(true))
        // And to one after he picked up another.
        hold(true); open(record); assertEquals(record, box.onField(true))
        open(other); assertEquals(other, box.onField(true))
        close(); assertEquals("back to the one in his hands", record, box.onField(true))
    }

    @Test fun leavesOtherBoxesAlone() {
        open(record + 0x7F0, 520f)
        assertEquals("not a chao of the garden", 0, box.onField(true))
        assertEquals(520f, x())
    }

    @Test fun withoutCardsTheGameKeepsItsBox() {
        hold(true); open(record)
        assertEquals(0, box.onField(false)); assertEquals(120f, x())
        assertEquals(record, box.onField(true)); assertEquals(HeldBox.AWAY, x())
        assertEquals(0, box.onField(false)); assertEquals(120f, x())
    }

    @Test fun writesNothingWhenItIsNotTheBox() {
        hold(true); open(record, y = 3f)
        assertEquals(0, box.onField(true)); assertEquals(120f, x())
        assertEquals(1, log.size)
    }
}
