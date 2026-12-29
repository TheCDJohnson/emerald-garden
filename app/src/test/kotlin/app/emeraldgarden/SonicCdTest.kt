package app.emeraldgarden

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer

/** The Sonic CD profile against a stand-in that follows docs/phase3/soniccd.md, and the look into a .chd file with made-up ones. */
class SonicCdTest {
    companion object {
        /** A .chd with only a header and a list of tracks. */
        fun fakeDisc(tracks: List<Int>, version: Int = 5): ByteArray {
            val texts = tracks.mapIndexed { i, n -> "TRACK:${i + 1} TYPE:${if (i == 0) "MODE1_RAW" else "AUDIO"} SUBTYPE:NONE FRAMES:$n PREGAP:0\u0000".toByteArray() }
            val b = ByteBuffer.allocate(124 + texts.sumOf { it.size + 16 })
            b.put("MComprHD".toByteArray()).putInt(124).putInt(version)
            b.putLong(48, if (texts.isEmpty()) 0 else 124)
            b.position(124)
            for ((i, t) in texts.withIndex()) {
                val next = b.position() + 16L + t.size
                b.put("CHT2".toByteArray()).putInt(0x01000000 or t.size).putLong(if (i == texts.lastIndex) 0 else next).put(t)
            }
            return b.array()
        }
        val sonicCd get() = fakeDisc(listOf(59261) + List(34) { 300 })
    }

    @get:Rule val folder = TemporaryFolder()
    private val p = Profile(File("../profiles/soniccd-segacd-usa.json").readText(), ByteArray(0))
    private val o = p.player
    private fun act(name: String) = p.acts.first { it.name == name }

    private inner class FakeCd : GameRam, LevelEvents {
        val bytes = ByteBuffer.allocate(0x10000)
        val seen = mutableListOf<Any>()
        val guide = LevelGuide(p, this, this) {}
        var loading = 30
        var asked = 0
        override fun u8(address: Int) = bytes.get(address).toInt() and 0xFF
        override fun u16(address: Int) = bytes.getShort(address).toInt() and 0xFFFF
        override fun write(address: Int, value: Int, size: Int) { if (size == 2) bytes.putShort(address, value.toShort()) else bytes.put(address, value.toByte()) }
        override fun enemyDefeated(spawnId: Int) { seen += spawnId }
        override fun checkpoint() { seen += "checkpoint" }
        override fun death() { seen += "death" }
        fun load() { write(p.gameMode, p.levelMode or p.titleCardFlag, 1); write(p.frameCounter, 0, 2); loading = 20 }
        fun frame() {
            val mode = u8(p.gameMode)
            when {
                mode == 0 -> if (--loading == 0) write(p.gameMode, p.waitMode, 1)
                mode == p.waitMode -> u16(p.request).takeIf { it != 0 }?.let { asked++; write(p.zone, it and 0x7FFF, 2); write(p.request, 0, 2); write(p.lives, 3, 1); load() }
                loading > 0 -> if (--loading == 0) {
                    for (i in p.tableStart until p.tableStart + p.slots * p.stride) write(i, 0, 1)
                    write(o.base, 1, 1); write(o.routine, o.playing, 1); write(o.x, 0x60, 2); write(o.y, 0x200, 2)
                    write(p.restart, 0, 2); write(p.frameCounter, 0, 2); write(p.gameMode, p.levelMode, 1)
                }
                u16(p.restart) == 1 -> if (u8(p.lives) == 0) write(p.gameMode, p.waitMode, 1) else load()
                else -> write(p.frameCounter, u16(p.frameCounter) + 1, 2)
            }
            guide.onFrame()
        }
        fun until(phase: LevelPhase) { var n = 0; while (guide.phase != phase) { frame(); assertTrue("never $phase", n++ < 2000) } }
    }

    @Test fun startsTheActTheAppAsksForAndNoOther() {
        val g = FakeCd(); g.guide.start(act("Tidal Tempest Act 2"))
        g.until(LevelPhase.PLAYING)
        assertEquals(0x0201, g.u16(p.zone)); assertEquals(1, g.asked)
        // Another act while this one runs.
        g.guide.start(act("Metallic Madness Act 3")); repeat(3) { g.frame() }
        g.until(LevelPhase.PLAYING)
        assertEquals(0x0602, g.u16(p.zone)); assertEquals(2, g.asked); assertEquals(3, g.u8(p.lives))
    }

    @Test fun paysARobotOnceAcrossTime() {
        val g = FakeCd(); g.guide.start(act("Palmtree Panic Act 1")); g.until(LevelPhase.PLAYING)
        repeat(80) { g.frame() }
        val at = p.tableStart + 3 * p.stride
        fun robot() { g.write(at, 0x3E, 1); g.write(at + p.spawnOffset, 7, 1); g.write(at + p.statusOffset, 0, 1); repeat(3) { g.frame() } }
        fun pop() { g.write(at, 0x18, 1); g.write(at + p.statusOffset, 0x80, 1); repeat(3) { g.frame() } }
        robot(); pop()
        assertEquals(listOf<Any>(7), g.seen)
        g.load(); repeat(40) { g.frame() }
        assertEquals("a time trip goes on with the act", LevelPhase.PLAYING, g.guide.phase)
        robot(); pop()
        assertEquals("the haul pays each number once, so it has to be the same", listOf<Any>(7, 7), g.seen)
        assertEquals(1, g.asked)
    }

    @Test fun endsWithTheActAndWithTheLives() {
        val g = FakeCd(); g.guide.start(act("Collision Chaos Act 1")); g.until(LevelPhase.PLAYING); repeat(80) { g.frame() }
        // The game counts on to its own next act and fades out before it says that this one is over.
        g.write(p.act, 1, 1); g.write(p.gameMode, p.levelMode or p.titleCardFlag, 1); repeat(24) { g.guide.onFrame() }
        assertEquals(LevelPhase.PLAYING, g.guide.phase)
        g.write(p.gameMode, p.levelMode, 1); g.write(p.zone, 0x7F00, 2); g.guide.onFrame()
        assertEquals(LevelPhase.CLEARED, g.guide.phase)
        // On to the next one from there, which the game takes from its waiting place.
        g.guide.start(act("Wacky Workbench Act 2"))
        assertEquals(0x8401, g.u16(p.request))
        g.write(p.gameMode, p.waitMode, 1); g.until(LevelPhase.PLAYING); assertEquals(0x0401, g.u16(p.zone))
        // An act that never comes back is a crash.
        g.write(p.act, 2, 1); g.write(p.gameMode, p.levelMode or p.titleCardFlag, 1); repeat(300) { g.guide.onFrame() }
        assertEquals(LevelPhase.BROKEN, g.guide.phase)
        val h = FakeCd(); h.guide.start(act("Collision Chaos Act 1")); h.until(LevelPhase.PLAYING); repeat(80) { h.frame() }
        h.write(o.routine, o.dead, 1); h.write(p.lives, 0, 1); h.frame(); h.write(p.gameMode, p.waitMode, 1)
        h.until(LevelPhase.GAME_OVER)
        assertEquals(1, h.asked)
    }

    @Test fun hasEveryAct() {
        assertEquals(21, p.acts.size)
        for (a in p.acts) {
            assertEquals(a.name, a.act == 2, !a.random); assertEquals(a.name, a.act < 2, a.enemyCount > 0)
            assertTrue(a.name, a.endX > a.startX)
        }
        for (a in p.acts) assertEquals(listOf(Runner.SONIC), p.runners(a).toList())
    }

    @Test fun changesAreInTheCoresForm() {
        for (wide in listOf(true, false)) {
            val b = ByteBuffer.wrap(p.disc!!.list(wide)); var code = 0; var patches = 0
            while (b.hasRemaining()) {
                val n = b.short.toInt(); val at = b.short.toInt(); val m = b.short.toInt()
                b.position(b.position() + 2 * n + m)
                if (n == 0) { code++; assertTrue(at >= 0x1000 && at + m <= 0x2000) } else { patches++; assertTrue(at + m <= n) }
            }
            assertEquals(7, code); assertEquals(if (wide) 8 else 4, patches)
        }
    }

    private fun read(bytes: ByteArray) = CdFile.read(folder.newFile().apply { writeBytes(bytes) })
    private fun refused(bytes: ByteArray) = assertThrows(IllegalArgumentException::class.java) { read(bytes) }.message!!

    @Test fun readsTheListOfTracks() {
        assertEquals("CD 35-59261", read(sonicCd).version); assertEquals(org.json.JSONObject(File("../profiles/soniccd-segacd-usa.json").readText()).getString("headerVersion"), read(sonicCd).version)
        assertTrue(CdFile.isOne(sonicCd)); assertFalse(CdFile.isOne(ByteArray(8)))
        assertTrue("old format" in refused(fakeDisc(listOf(5), 4)))
        assertTrue("not a CD" in refused(fakeDisc(emptyList())))
        assertTrue("damaged" in refused(sonicCd.copyOf(150))); assertTrue("damaged" in refused(sonicCd.copyOf(20)))
    }
}
