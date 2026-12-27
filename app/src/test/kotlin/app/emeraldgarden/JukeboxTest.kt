package app.emeraldgarden

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Follows the music part of the game as the decompilation has it. It proves the jukebox's own logic, not the addresses. */
class JukeboxTest {
    private val music = GardenProfile(File("../profiles/${GardenActivity.PROFILE}").readText()).music
    private val ram = Bytes()
    private val work = 0x80400000.toInt()
    private val list = 0x80173538.toInt()
    private val started = ArrayList<String>()
    private val box = Jukebox(music, ram) {}
    private var heap = 0x80500000.toInt()

    init {
        ram.write(music.work, work, 4)
        ram.write(work + 0x10, 0x80410000.toInt(), 4)
        for (i in 0 until 156) { text(list + i * 32, "song_$i.adx"); ram.write(music.names + i * 4, list + i * 32, 4) }
        request("chao_hall.adx")
    }

    private fun text(at: Int, s: String) = (s + "\u0000").forEachIndexed { i, c -> ram.write(at + i, c.code, 1) }
    private fun read(at: Int) = generateSequence(at) { it + 1 }.map(ram::u8).takeWhile { it != 0 }.joinToString("") { it.toChar().toString() }

    /** BGM_ReplaceAndRestart */
    private fun request(name: String) {
        heap += 64
        text(heap, name)
        ram.write(work + 0x14, heap, 4)
        ram.write(work, 0, 1); ram.write(work + 2, 5, 2)
    }

    /** ADX_TaskLoop and UpdatePendingBgmTrack */
    private fun run(fields: Int = 30, walking: Boolean = true) = repeat(fields) {
        box.onField(walking)
        if (ram.u8(work) == 0) {
            val timer = ram.u16(work + 2)
            if (timer > 0) ram.write(work + 2, timer - 1, 2) else {
                val short = ram.i32(work + 0x18)
                started += read(if (short != 0) short else ram.i32(work + 0x14))
                ram.write(work + 0x1C, short, 4); ram.write(work + 0x18, 0, 4)
                ram.write(work, 1, 1)
            }
        } else ram.write(work + 0xC, 3, 4)
    }

    @Test fun leavesTheMusicAloneUntilAsked() {
        run()
        assertEquals(listOf("chao_hall.adx"), started)
    }

    @Test fun playsASongOnceAndGoesBack() {
        run(); box.want = 126; run(300)
        box.want = 5; run(300)
        box.want = null; run(300)
        assertEquals(listOf("chao_hall.adx", "song_126.adx", "song_5.adx", "chao_hall.adx"), started)
    }

    @Test fun keepsTheSongInTheNextArea() {
        box.want = 9; run()
        request("chao_g_bgm_n.adx"); run()
        box.want = null; run()
        assertEquals(listOf("song_9.adx", "song_9.adx", "chao_g_bgm_n.adx"), started)
    }

    @Test fun staysOutOfRaces() {
        box.want = 9; run()
        request("chao_r_a.adx"); run(walking = false)
        assertEquals(listOf("song_9.adx", "chao_r_a.adx"), started)
    }

    @Test fun waitsForAShortTune() {
        run()
        text(0x80600000.toInt(), "birth.adx")
        ram.write(work + 0x18, 0x80600000.toInt(), 4); ram.write(work, 0, 1); ram.write(work + 2, 5, 2)
        run(20)
        box.want = 9; run(100)
        assertEquals(listOf("chao_hall.adx", "birth.adx"), started)
        // The short tune ends, and the game goes back to the song it was asked for.
        ram.write(work, 0, 1); ram.write(work + 0x1C, 0, 4); run()
        assertEquals("song_9.adx", started.last())
    }

    @Test fun startsASongAgainThatEnds() {
        box.want = 9; run()
        repeat(100) { ram.write(work + 0xC, 5, 4); box.onField(true) }
        run()
        assertEquals(listOf("song_9.adx", "song_9.adx"), started)
    }

    @Test fun writesNothingWhenTheListIsNotThere() {
        run(); ram.write(music.names + 36, 0, 4); box.want = 9
        val before = HashMap(ram.ram)
        run(1)
        assertEquals(before, ram.ram)
    }

    @Test fun hasEverySongOnce() {
        assertEquals((0 until music.count).toList(), Songs.groups.flatMap { it.second }.map { it.number }.sorted())
        assertTrue(Songs.groups.all { (_, songs) -> songs.map { it.title }.distinct().size == songs.size })
    }
}
