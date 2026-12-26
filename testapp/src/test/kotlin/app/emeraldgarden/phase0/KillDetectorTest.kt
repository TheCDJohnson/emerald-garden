package app.emeraldgarden.phase0

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/** Uses the real Sonic 2 profile and a made-up memory image. */
class KillDetectorTest {
    private val profile = Profile(File("../profiles/sonic2-genesis-rev01.json").readText())
    private val ram = ByteBuffer.allocate(0x10000)
    private val detector = KillDetector(profile)
    private val kills = mutableListOf<Kill>()

    private fun set(at: Int, v: Int) { ram.put(at, v.toByte()) }
    private fun slot(n: Int, id: Int, spawn: Int = 0) {
        set(profile.tableStart + n * profile.stride, id)
        set(profile.tableStart + n * profile.stride + profile.spawnOffset, spawn)
    }
    private fun step() = detector.update(ram) { kills += it }
    private fun mode(v: Int) = set(profile.gameMode, v)

    @Before fun startLevel() { mode(profile.levelMode); step() }

    @Test fun `an enemy that becomes the explosion counts once`() {
        slot(3, 0x4B, 7); step()
        slot(3, 0x27, 7); step(); step()
        assertEquals(listOf(KillKind.NEW), kills.map { it.kind })
        assertEquals(1, detector.found)
        assertEquals(7, kills[0].spawnId)
    }

    @Test fun `an explosion in an empty slot is a monitor, not a kill`() {
        slot(3, 0); step()
        slot(3, 0x27); step()
        assertTrue(kills.isEmpty())
    }

    @Test fun `an enemy that leaves the screen is not a kill`() {
        slot(3, 0x4B, 7); step()
        slot(3, 0); step()
        assertTrue(kills.isEmpty())
    }

    @Test fun `the same enemy after a death is a repeat`() {
        slot(3, 0x4B, 7); step(); slot(3, 0x27, 7); step()
        mode(profile.levelMode or profile.titleCardFlag); slot(3, 0); step()
        mode(profile.levelMode); step()
        slot(9, 0x4B, 7); step(); slot(9, 0x27, 7); step()
        assertEquals(listOf(KillKind.NEW, KillKind.REPEAT), kills.map { it.kind })
        assertEquals(1, detector.found)
    }

    @Test fun `a new act starts from zero`() {
        slot(3, 0x4B, 7); step(); slot(3, 0x27, 7); step()
        set(profile.act, 1); slot(3, 0x4B, 7); step()
        assertEquals(0, detector.found)
        slot(3, 0x27, 7); step()
        assertEquals(listOf(KillKind.NEW, KillKind.NEW), kills.map { it.kind })
    }

    @Test fun `loading a level does not turn old objects into kills`() {
        slot(3, 0x4B, 7); step()
        mode(0x04); step()
        slot(3, 0x27, 7); mode(profile.levelMode); step()
        assertTrue(kills.isEmpty())
    }

    @Test fun `the demo does not count`() {
        mode(0x08); slot(3, 0x4B, 7); step(); slot(3, 0x27, 7); step()
        assertTrue(kills.isEmpty())
    }

    @Test fun `an object that is not on the list is reported apart`() {
        slot(3, 0xA4, 7); step(); slot(3, 0x27, 7); step()
        assertEquals(listOf(KillKind.UNLISTED), kills.map { it.kind })
        assertEquals(0, detector.found)
    }
}
