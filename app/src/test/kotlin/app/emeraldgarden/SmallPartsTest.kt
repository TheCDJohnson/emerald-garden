package app.emeraldgarden

import org.junit.Assert.*
import org.junit.Test
import app.emeraldgarden.haul.HaulConfig
import java.io.File
import kotlin.random.Random
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SmallPartsTest {
    private val game = ByteArray(0x400).also { b ->
        "SEGA MEGA DRIVE ".toByteArray().copyInto(b, 0x100)
        "MADE   UP GAME".toByteArray().copyInto(b, 0x150)
        "GM 00000000-01".toByteArray().copyInto(b, 0x180)
    }

    @Test fun `a bug report fits into a link and keeps both ends`() {
        val short = BugReport("0.31", "Game: A & B #1\nEvents: 100%")
        assertFalse(short.cut)
        assertTrue(short.address, short.address.startsWith("https://github.com/TheCDJohnson/emerald-garden/issues/new?title=Bug%20in%200.31%3A%20&body="))
        assertTrue("A%20%26%20B%20%231%0AEvents%3A%20100%25" in short.address)
        assertFalse(BugReport("0.31", null).address.contains("Report"))
        val long = BugReport("0.31", "FIRST" + "\nline, 1.0: é".repeat(5000) + "LAST")
        assertTrue(long.cut)
        assertTrue(long.address.length < 7000)
        assertTrue("FIRST" in long.address && "LAST" in long.address)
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

    @Test fun theReelStopsOnThePrizeAndNeverRunsBack() {
        val items = HaulConfig(File("../config/haul.json").readText()).special
        for (seed in 1..300) {
            val prize = items.roll(Random(seed))
            val reel = Reel.of(prize, items, 5000, Random(seed))
            assertEquals(prize, reel.strip.last())
            assertTrue("never the same thing twice in a row", reel.strip.zipWithNext().none { it.first == it.second })
            val places = (5000L..9000L step 16).map(reel::position)
            assertEquals(places.sorted(), places)
            assertEquals(0f, places.first(), 0f)
            assertEquals((reel.strip.size - 1).toFloat(), places.last(), 0f)
            assertFalse(reel.done(8400)); assertTrue(reel.done(8500))
        }
    }

    @Test fun saysWhatSonicBrings() {
        assertEquals("1 item and 2 special items", App.haul(1, 0, 2))
        assertEquals("3 items, 1 special item and 1,200 rings", App.haul(3, 1200, 1))
        assertEquals("1 ring", App.haul(0, 1))
    }

    private val wides = listOf("00", "01", "02").map { Profile(File("../profiles/sonic2-genesis-rev$it.json").readText()).wide!! }
    private fun bytes(hex: String) = hex.filter { it != ' ' }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** Made up, with the few instructions the changes look for, in the order of the real game. */
    private fun fakeGame() = ByteArray(0x100000) { (it * 7).toByte() }.also { b ->
        bytes("000FFFFF").copyInto(b, 0x1A4)
        val x = "0240 01FF 6602 5240 34C0"
        listOf(
            0xC660 to "323C 000E 32C4 32C3 32C4 32C3 32C4 32C3 4843 D680 D680 D680 4843 51C9 FFE8 4E75",
            0x16600 to "43F8 EEF0 7000 1028 0019 3628 0008 9651", 0x16700 to "49F8 EE00 3668 0002 2A68 0004 7000 1028 000E 3628 0008 9654",
            0x16840 to x, 0x16880 to x, 0x168C0 to x, 0x16900 to x, 0x16A00 to x,
            0x16FA0 to "43F8 E800 3838 EE00 5144", 0x16FC0 to "0644 0150", 0x17000 to "3278 F712 3838 EE00 5144", 0x17040 to "0644 0150",
            0x17080 to "3278 F716 3838 EE20 5144", 0x170C0 to "0644 0150", 0x40840 to "363C 0090 343C 0108 43F9", 0x40900 to "363C 0090 343C 0108 43F9",
        ).forEach { (at, code) -> bytes(code).copyInto(b, at) }
    }

    @Test fun changesTheGameForAWidePicture() {
        for (wide in wides) {
            val rom = fakeGame()
            val kept = rom.copyOf()
            val out = wide.apply(rom)
            assertArrayEquals("the user's game stays as it is", kept, rom)
            assertEquals(0x200000, out.size)
            val changed = (0 until 0x100000).filter { out[it] != rom[it] }
            fun at(place: Int, code: String) = assertArrayEquals("%X".format(place), bytes(code), out.copyOfRange(place, place + bytes(code).size))
            // Each call goes to a routine that begins like the instructions it replaced and ends with a return.
            for ((place, begins) in listOf(0x16604 to "7000 1028 0019", 0x1670C to "7000 1028 000E", 0x16FA4 to "3838 EE00", 0x17004 to "3838 EE00", 0x40840 to "3638 EE00")) {
                at(place, "4EB9 0010")
                val target = (0..3).fold(0) { n, i -> n shl 8 or (out[place + 2 + i].toInt() and 0xFF) }
                at(target, begins)
                if (target > 0x100000) at(target - 2, "4E75")
            }
            at(0x40846, "4E71 43F9")
            at(0xC660, "323C 000F 32C4")
            for (place in listOf(0x16840, 0x16880, 0x168C0, 0x16900)) at(place, "4A00 6602 5240 4E71 34C0")
            at(0x16FC0, "0644 01C8"); at(0x17040, "0644 01C8")
            val touched = listOf(0x18E..0x18F, 0xC660..0xC663, 0x16604..0x16609, 0x1670C..0x16711, 0x16840..0x16847, 0x16880..0x16887, 0x168C0..0x168C7, 0x16900..0x16907,
                0x16FA4..0x16FA9, 0x16FC0..0x16FC3, 0x17004..0x17009, 0x17040..0x17043, 0x40840..0x40847)
            assertTrue("nothing else changed, such as the two player code", changed.all { c -> touched.any { c in it } })
            // The sum as the game takes it at the start.
            var sum = 0
            for (i in 0x200 until 0x100000 step 2) sum = sum + (out[i].toInt() and 0xFF shl 8) + (out[i + 1].toInt() and 0xFF) and 0xFFFF
            assertEquals(sum, (out[0x18E].toInt() and 0xFF shl 8) + (out[0x18F].toInt() and 0xFF))
        }
    }

    @Test fun allLinesOfEmeraldHillInANarrowPictureToo() {
        for (wide in wides) {
            assertTrue(wide.alwaysChanges)
            val rom = fakeGame()
            val out = wide.apply(rom, false)
            assertEquals(listOf(0xC663), (0x200 until 0x100000).filter { out[it] != rom[it] })
        }
    }

    @Test fun leavesAnUnknownGameAlone() {
        val other = fakeGame().also { it[0x40840] = 0 ; it[0x40900] = 0 }
        assertTrue(assertThrows(IllegalArgumentException::class.java) { wides[0].apply(other) }.message!!.contains("score"))
        assertThrows(IllegalArgumentException::class.java) { wides[0].apply(ByteArray(0x80000)) }
    }

    @Test fun tellsTheCoreWhereTheGameKeepsItsLevel() {
        assertEquals("F600 C FE10 EE00 EE04 EE08 EE0C EE10 8000 9000 1E0F0 0 0 0 6BC 0 0 0", wides[0].numbers.joinToString(" ") { "%X".format(it) })
    }
}
