package app.emeraldgarden

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The three Sonic Advance games: their files, with made-up ones, and their acts against a stand-in for what gba/advance.c tells the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdvanceTest {
    companion object {
        /** The header of a cartridge, and nothing else. */
        fun header(title: String, code: String, revision: Int = 0, size: Int = AdvanceGame.HEADER) = ByteArray(size).also { b ->
            title.toByteArray().copyInto(b, 0xA0); code.toByteArray().copyInto(b, 0xAC); "8P".toByteArray().copyInto(b, 0xB0)
            b[0xB2] = 0x96.toByte(); b[0xBC] = revision.toByte()
            b[0xBD] = (-(0x19 + (0xA0..0xBC).sumOf { b[it].toInt() })).toByte()
        }
        private fun profile(n: Int) = Profile(File("../profiles/sonicadvance${if (n == 1) "" else "$n"}-gba-usa.json").readText())
    }

    private inner class FakeCore(val p: Profile) : GameRam, LevelEvents {
        val bytes = ByteBuffer.allocate(0x10000)
        val seen = mutableListOf<Any>()
        val guide = LevelGuide(p, this, this) {}
        val o = p.player
        var loading = 30
        var asked = 0
        override fun u8(address: Int) = bytes.get(address).toInt() and 0xFF
        override fun u16(address: Int) = bytes.getShort(address).toInt() and 0xFFFF
        override fun write(address: Int, value: Int, size: Int) { if (size == 2) bytes.putShort(address, value.toShort()) else bytes.put(address, value.toByte()) }
        override fun enemyDefeated(spawnId: Int) { seen += spawnId }
        override fun checkpoint() { seen += "checkpoint" }
        override fun death() { seen += "death" }
        fun frame() {
            val asks = u16(p.request)
            when {
                asks != 0 -> { asked++; write(p.zone, asks and 0x7FFF, 2); write(p.request, 0, 2); write(p.gameMode, p.levelMode or p.titleCardFlag, 1); write(p.frameCounter, 0, 2); loading = 20 }
                u8(p.gameMode) == 0 -> if (--loading == 0) write(p.gameMode, p.waitMode, 1)
                u8(p.gameMode) == p.waitMode -> Unit
                loading > 0 -> if (--loading == 0) { write(p.gameMode, p.levelMode, 1); write(p.lives, 3, 1); write(o.routine, o.playing, 1); write(o.x, 0x60, 2); write(o.y, 0x200, 2) }
                else -> write(p.frameCounter, u16(p.frameCounter) + 1, 2)
            }
            guide.onFrame()
        }
        fun play(act: Act, runner: Runner = Runner.SONIC) { guide.start(act, runner = runner); until(LevelPhase.PLAYING); repeat(60) { frame() } }
        fun until(phase: LevelPhase) { var n = 0; while (guide.phase != phase) { frame(); assertTrue("never $phase", n++ < 2000) } }
    }

    @Test fun startsEveryActWithWhoeverPlays() {
        for (n in 1..3) {
            val p = profile(n); val g = FakeCore(p)
            for ((i, act) in p.acts.withIndex()) {
                val who = Runner.entries[i % 3]
                g.play(act, who)
                assertEquals(act.name, act.zone shl 8 or act.act, g.u16(p.zone)); assertEquals(i + 1, g.asked)
                val number = mapOf(Runner.SONIC to 0, Runner.TAILS to if (n == 1) 1 else 2, Runner.KNUCKLES to if (n == 1) 2 else 3)
                assertEquals(act.name, number[p.runner(act, who)], g.u16(0x114))
                g.write(p.zone, 0x7F00, 2); g.guide.onFrame()
                assertEquals(act.name, LevelPhase.CLEARED, g.guide.phase)
            }
        }
    }

    @Test fun paysEachEnemyByItsNumber() {
        val p = profile(3); val g = FakeCore(p); g.play(p.acts.first())
        fun broken(slot: Int, number: Int, byPlayer: Boolean = true) {
            val at = p.tableStart + slot * p.stride
            g.write(at + 4, number, 2); g.write(at, 1, 1); g.write(at + 1, 0, 1); g.frame()
            g.write(at, 0x27, 1); g.write(at + 1, if (byPlayer) p.byPlayer else 0, 1); g.frame()
            g.write(at, 0, 1); g.frame()
        }
        broken(0, 12); broken(1, 80); broken(15, 1); broken(2, 0); broken(3, 9, byPlayer = false)
        assertEquals("a part of a boss has no number, and one that broke by itself does not count", listOf<Any>(12, 80, 1), g.seen)
    }

    @Test fun endsWithTheLivesAndRescues() {
        val p = profile(2); val g = FakeCore(p); g.play(p.acts.first())
        g.write(p.lastCheckpoint, 1, 1); g.frame(); assertEquals(listOf<Any>("checkpoint"), g.seen)
        g.guide.invincible = true; repeat(40) { g.frame() }
        assertEquals("tells the core to look after the player", 0x3C, g.u16(p.player.safeTime))
        g.write(p.player.y, 0x900, 2); g.write(p.player.routine, p.player.dead, 1); g.frame()
        assertEquals(p.player.playing, g.u8(p.player.routine)); assertEquals(0x200, g.u16(p.player.y))
        g.guide.invincible = false; g.write(p.player.routine, p.player.dead, 1); g.frame(); assertEquals("death", g.seen.last())
        g.write(p.gameMode, p.waitMode, 1); g.until(LevelPhase.GAME_OVER)
    }

    @Test fun hasEveryAct() {
        assertEquals(listOf(14, 23, 30), (1..3).map { profile(it).acts.size })
        for (p in (1..3).map(::profile)) {
            assertEquals(p.acts.size, p.acts.map { it.key }.toSet().size)
            for (a in p.acts) {
                assertEquals(a.name, a.random, a.enemyCount > 0); assertTrue(a.name, a.endX > a.startX && a.enemyCount < 256)
                assertTrue(a.name, a.checkpoints.all { it > a.startX } && a.checkpoints == a.checkpoints.sorted())
            }
            assertNull(p.wide); assertTrue(p.sha1.length == 40)
            val lines = String(p.advance!!.lines).lines()
            assertTrue(lines.all { Regex("[A-Za-z0-9]+=[0-9A-F]+").matches(it) })
            for (name in listOf("game", "mainLoop", "startLevel", "player", "killed", "death", "buttons").filter { it != "buttons" || p.game == "sonicadvance3" }) assertTrue(name, lines.any { it.startsWith("$name=") })
        }
        assertTrue("twice", String(profile(3).advance!!.lines).lines().count { it.startsWith("death=") } == 2)
    }

    @Test fun saysWhatIsWrongWithAFile() {
        val c = RuntimeEnvironment.getApplication()
        fun said(b: ByteArray) = assertThrows(IllegalArgumentException::class.java) { App.add(c, b.inputStream()) }.message!!
        fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { z -> for ((name, b) in files) { z.putNextEntry(ZipEntry(name)); z.write(b) } } }.toByteArray()
        val short = header("SONICADVANCE", "ASOE", size = 5000)
        assertTrue(said(short).contains("Sonic Advance is not complete"))
        assertTrue(said(zip("read me.txt" to ByteArray(20), "game.gba" to short)).contains("Sonic Advance is not complete"))
        assertTrue(said(header("SONICADVANCE", "ASOP")).contains("SONICADVANCE (GBA ASOP-00) is not supported"))
        assertTrue(said(zip("read me.txt" to ByteArray(2000))).contains("no game for the Genesis or the Game Boy Advance"))
        assertTrue(said(ByteArray(3)).contains("not a game the app knows"))
        assertTrue("nothing stays behind", c.noBackupFilesDir.listFiles().orEmpty().none { it.name.startsWith("game") })
        assertFalse(AdvanceGame.isOne(short.copyOf().also { it[0xA0] = 0 }))
    }

    /** With the player's own files in the folder EG_ADVANCE, and skipped without them. */
    @Test fun takesTheRealGames() {
        val from = System.getenv("EG_ADVANCE"); org.junit.Assume.assumeTrue(from != null)
        val c = RuntimeEnvironment.getApplication()
        val added = File(from!!).listFiles { f -> f.name.endsWith(".gba") }!!.sorted().map { f -> f.inputStream().use { App.add(c, it).single().title } }
        assertEquals(listOf("Sonic Advance", "Sonic Advance 2", "Sonic Advance 3"), added)
        assertEquals(added, App.games(c).map { it.profile.title })
        App.games(c).forEach { assertEquals(it.profile.sha1, it.rom.sha1); it.file.delete() }
    }
}
