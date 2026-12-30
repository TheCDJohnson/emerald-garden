package app.emeraldgarden

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/** The Sonic 1 profile against a stand-in that follows docs/phase3/sonic1.md. It proves the guide against that description, not against the real game. */
class Sonic1Test {
    companion object {
        private val json = File("../profiles/sonic1-genesis-rev00.json").readText()
        private const val HUD = 0x1C000
        private const val PYLON = 0x10000
        private const val SPIKES = 0xC000
        private const val OBJECTS = 0xD000
        private val PLACES = listOf(0xD800, 0xD900, 0xDA00, 0xDB00)
        private fun bytes(hex: String) = hex.filter { it != ' ' }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        /** Made up. It has only the few instructions the changes for 16:9 look for. */
        fun fakeRom() = ByteArray(0x80000).also { b ->
            "SEGA MEGA DRIVE".toByteArray().copyInto(b, 0x100)
            "SONIC THE HEDGEHOG".toByteArray().copyInto(b, 0x150)
            "GM 00001009-00".toByteArray().copyInto(b, 0x180)
            bytes("0007FFFF").copyInto(b, 0x1A4)
            bytes("7000 1028 0019 3628 0008 9651 3203 D240 6B00 0082 3203 9240 0C41 0140 6C76").copyInto(b, OBJECTS)
            for (at in PLACES) bytes("0240 01FF 6602 5240 34C0").copyInto(b, at)
            bytes("4A38 FE2D 662A 2F08 2448 41F8 D000 0C28 0004 0024 6418").copyInto(b, SPIKES)
            bytes("2238 F700 D281 4841 4441 3141 0008").copyInto(b, PYLON)
            bytes("7000 1028 0024 323B 0006 4EFB 1002 0004 002E 5428 0024 317C 0090 0008 317C 0108 000A").copyInto(b, HUD)
        }
    }

    private val p = Profile(json, fakeRom())
    private val o = p.player
    private fun act(name: String) = p.acts.first { it.name == name }

    private inner class FakeSonic1 : GameRam, LevelEvents {
        val bytes = ByteBuffer.allocate(0x10000)
        val seen = mutableListOf<Any>()
        val guide = LevelGuide(p, this, this) {}
        var loading = 0
        var clock = 0

        override fun u8(address: Int) = bytes.get(address).toInt() and 0xFF
        override fun u16(address: Int) = bytes.getShort(address).toInt() and 0xFFFF
        override fun write(address: Int, value: Int, size: Int) { if (size == 2) bytes.putShort(address, value.toShort()) else bytes.put(address, value.toByte()) }
        override fun enemyDefeated(spawnId: Int) { seen += spawnId }
        override fun checkpoint() { seen += "checkpoint" }
        override fun death() { seen += "death" }

        fun load() { write(p.gameMode, p.levelMode or p.titleCardFlag, 1); loading = 20 }
        fun frame() {
            clock++
            val mode = u8(p.gameMode)
            when {
                mode == 0 && clock > 100 -> write(p.gameMode, 4, 1)
                mode == 4 && clock > 200 && guide.pressStart -> { write(p.zone, 0, 2); load() }
                loading > 0 -> if (--loading == 0) {
                    for (i in p.tableStart until p.tableStart + p.slots * p.stride) write(i, 0, 1)
                    write(p.restart, 0, 2); write(p.frameCounter, 0, 2); write(p.gameMode, p.levelMode, 1)
                    write(o.base, 1, 1); write(o.routine, o.playing, 1)
                }
                mode == p.levelMode && u16(p.restart) != 0 -> load()
                mode == p.levelMode -> write(p.frameCounter, u16(p.frameCounter) + 1, 2)
            }
            guide.onFrame()
        }
        fun frames(n: Int) = repeat(n) { frame() }
        fun play(act: Act) = apply {
            guide.start(act)
            var n = 0
            while (guide.phase == LevelPhase.STARTING) { frame(); check(++n < 4000) }
            frames(40)
            assertEquals(LevelPhase.PLAYING, guide.phase)
        }
        fun at(n: Int) = p.tableStart + n * p.stride
        fun slot(n: Int, id: Int, spawn: Int = 0, status: Int = 0, routine: Int = 0) {
            write(at(n), id, 1); write(at(n) + p.spawnOffset, spawn, 1); write(at(n) + p.statusOffset, status, 1); write(at(n) + p.routineOffset, routine, 1)
        }
    }

    @Test fun startsAndEndsEveryAct() {
        assertEquals(19, p.acts.size)
        assertEquals(p.acts.drop(1).map { it.zone shl 8 or it.act } + Profile.ENDING, p.acts.map { it.next })
        for (act in p.acts) {
            val game = FakeSonic1().play(act)
            assertEquals(act.name, act.zone shl 8 or act.act, game.u16(p.zone))
            assertTrue(act.name, act.startX < act.endX && act.checkpoints.all { it in act.startX..act.endX } && (act.enemyCount > 0 || !act.random))
            if (act.next == Profile.ENDING) game.write(p.gameMode, p.endingMode, 1) else game.write(p.zone, act.next, 2)
            game.guide.onFrame()
            assertEquals(act.name, LevelPhase.CLEARED, game.guide.phase)
        }
    }

    @Test fun greenHillIsTheVeryFirstLevel() {
        val two = Profile(File("../profiles/sonic2-genesis-rev00.json").readText())
        val all = p.acts + two.acts
        assertEquals("Green Hill Act 1", LevelPicker.next(all, p.firstAct, false, emptySet(), emptyList(), 5).name)
        assertTrue("nothing else is open before it", all.none { p.open(it, emptySet()) || two.open(it, emptySet()) })
    }

    @Test fun countsEnemiesOnlyOnce() {
        val game = FakeSonic1().play(p.firstAct)
        game.slot(3, 0x40, 7); game.frame()
        game.slot(3, 0x27, 7, p.byPlayer); game.frames(3)
        game.slot(4, 0x27); game.frame()                                         // a monitor's explosion
        game.slot(5, 0x3E, 9); game.frame(); game.slot(5, 0x27, 9, p.byPlayer); game.frame() // not an enemy
        assertEquals(listOf<Any>(7), game.seen)
    }

    @Test fun noWayIntoTheSpecialStage() {
        val game = FakeSonic1().play(p.firstAct)
        game.slot(3, 0x4B, routine = 2); game.slot(4, 0x0D, routine = 2); game.frame()
        assertEquals(listOf(0, 0x0D), listOf(game.u8(game.at(3)), game.u8(game.at(4))))
    }

    @Test fun checkpointsCountFromTheFirstOfTheAct() {
        val game = FakeSonic1().play(act("Marble Act 2"))
        game.write(p.lastCheckpoint, 5, 1); game.frame()
        assertEquals(1, game.guide.checkpoints)
        assertEquals(listOf<Any>("checkpoint"), game.seen)
    }

    @Test fun invinciblePutsThePlayerBack() {
        val game = FakeSonic1().play(act("Labyrinth Act 1"))
        game.guide.invincible = true
        game.write(o.x, 0x500, 2); game.write(o.y, 0x300, 2); game.write(o.base + 1, 0x44, 1); game.frames(20)
        assertEquals("cannot be hurt, and has air", listOf(p.invincible.safeTime, 30), listOf(game.u16(o.safeTime), game.u16(0xFE14)))
        // Drowned: the game holds the player and the camera.
        game.write(0xF7C8, 0x81, 1); game.write(p.scrollLock, 1, 1); game.write(o.x, 0x520, 2); game.write(o.base + 1, 4, 1); game.write(o.routine, o.dead, 1); game.frame()
        assertEquals(listOf(o.playing, 0x500, 0, 0), listOf(game.u8(o.routine), game.u16(o.x), game.u8(0xF7C8), game.u8(p.scrollLock)))
        assertEquals("still Sonic, and on the same side of a loop", 0x0144, game.u16(o.base))
    }

    @Test fun spikesAreFixedInTheNarrowPictureToo() {
        val rom = fakeRom()
        val out = p.wide!!.apply(rom, wide = false)
        assertTrue(p.wide!!.alwaysChanges)
        assertArrayEquals(bytes("41F8 D000 4EB9 0008 0000 6418"), out.copyOfRange(SPIKES + 10, SPIKES + 22))
        assertArrayEquals(bytes("4A68 0030 6606 0C28 0004 0024 4E75"), out.copyOfRange(0x80000, 0x8000E))
        for (at in PLACES + OBJECTS + PYLON + HUD) assertArrayEquals("the picture stays as it is", rom.copyOfRange(at, at + 16), out.copyOfRange(at, at + 16))
    }

    @Test fun wideCopy() {
        val rom = fakeRom()
        val out = p.wide!!.apply(rom)
        assertEquals(0x100000, out.size)
        for (at in listOf(SPIKES + 14, OBJECTS, PYLON + 8, HUD)) assertArrayEquals(bytes("4EB9 0008"), out.copyOfRange(at, at + 4))
        for (at in PLACES) assertArrayEquals(bytes("4A00 6602 5240 4E71 34C0"), out.copyOfRange(at, at + 10))
        assertEquals("F600 C FE10 F700 F704 F708 F70C F710 A400 B000 0 0 1 0 7B2 0 0 0", p.wide!!.numbers.joinToString(" ") { "%X".format(it) })
        assertThrows(IllegalArgumentException::class.java) { p.wide!!.apply(ByteArray(0x80000)) }
    }
}
