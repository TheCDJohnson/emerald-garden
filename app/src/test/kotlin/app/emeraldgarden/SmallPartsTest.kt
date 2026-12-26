package app.emeraldgarden

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SmallPartsTest {
    private val game = ByteArray(0x400).also { b ->
        "SEGA MEGA DRIVE ".toByteArray().copyInto(b, 0x100)
        "MADE   UP GAME".toByteArray().copyInto(b, 0x150)
        "GM 00000000-01".toByteArray().copyInto(b, 0x180)
    }

    @Test fun `frame times are summed up`() {
        val s = FrameStats(16_700_000)
        repeat(99) { s.add(2_000_000) }
        s.add(20_000_000)
        assertEquals(2.18, s.mean, 0.001)
        assertEquals(2.05, s.percentile(99.0), 0.001)
        assertEquals(20.0, s.max, 0.001)
        assertEquals(1, s.late)
        s.clear()
        assertEquals(0.0, s.percentile(99.0), 0.0)
    }

    @Test fun `the countdown runs from ten to nothing`() {
        val c = Countdown(10.0, 5000)
        assertEquals(listOf(10L, 10L, 9L, 1L, 0L, 0L), listOf(5000L, 5001L, 6000L, 14_999L, 15_000L, 99_000L).map(c::secondsLeft))
        assertEquals(listOf(0f, 0.5f, 1f), listOf(5000L, 10_000L, 99_000L).map(c::progress))
        assertEquals(listOf(false, true), listOf(14_999L, 15_000L).map(c::done))
    }

    @Test fun `a plain game file is read`() {
        val rom = Rom.read(game.inputStream())
        assertEquals("MADE UP GAME", rom.title)
        assertEquals("GM 00000000-01", rom.version)
        assertEquals(40, rom.sha1.length)
    }

    @Test fun `a game inside a zip is found`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("readme.txt")); z.write("hello".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("game.md")); z.write(game); z.closeEntry()
        }
        assertArrayEquals(game, Rom.read(out.toByteArray().inputStream()).bytes)
    }

    @Test fun `other files are refused`() {
        assertThrows(IllegalArgumentException::class.java) { Rom.read(ByteArray(5000).inputStream()) }
    }
}
