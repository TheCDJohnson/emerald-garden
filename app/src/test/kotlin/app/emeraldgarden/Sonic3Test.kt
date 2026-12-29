package app.emeraldgarden

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * The Sonic 3 profile against a stand-in that follows docs/phase3/sonic3.md. It proves the guide against that description,
 * not against the real game.
 */
class Sonic3Test {
    companion object {
        private val json = File("../profiles/sonic3-genesis.json").readText()
        const val EXPLOSION = 0x11110
        const val RUNNING = 0x22220
        const val LAMP = 0x33330

        /** Made up. It has only the few instructions the profile looks for. */
        fun fakeRom() = ByteArray(0x200000).also { b ->
            "SEGA GENESIS".toByteArray().copyInto(b, 0x100)
            "SONIC THE HEDGEHOG 3".toByteArray().copyInto(b, 0x150)
            "GM MK-1079 -00".toByteArray().copyInto(b, 0x180)
            val code = JSONObject(json).getJSONObject("code")
            listOf("explosion" to EXPLOSION, "explosion running" to RUNNING, "checkpoint" to LAMP).forEachIndexed { i, (name, address) ->
                val o = code.getJSONObject(name)
                val at = 0x1000 * (i + 1)
                o.getString("find").filter { it != ' ' }.replace('?', '1').chunked(2).forEachIndexed { n, hex -> b[at + n] = hex.toInt(16).toByte() }
                ByteBuffer.wrap(b).putInt(at + o.getInt("offset"), address)
            }
        }
    }

    private val p = Profile(json, fakeRom())
    private val o = p.player
    private fun act(name: String) = p.acts.first { it.name == name }

    private inner class FakeSonic3 : GameRam, LevelEvents {
        val bytes = ByteBuffer.allocate(0x10000)
        val seen = mutableListOf<Any>()
        val log = mutableListOf<String>()
        val guide = LevelGuide(p, this, this) { log += it }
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
                mode == 4 && clock > 200 && guide.pressStart -> write(p.gameMode, 0x4C, 1)
                mode == 0x4C && clock > 300 && guide.pressStart -> { write(p.zone, 0, 2); write(p.shownAct, 0, 2); load() }
                loading > 0 -> if (--loading == 10) write(p.frameCounter, 0, 2) else if (loading == 0) {
                    for (i in p.tableStart until p.tableStart + p.slots * p.stride) write(i, 0, 1)
                    write(p.restart, 0, 2); write(p.gameMode, p.levelMode, 1); write(o.routine, o.playing, 1)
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
        fun slot(n: Int, code: Int, place: Int = 0, status: Int = 0, parent: Int = 0) {
            write(at(n), code shr 16, 2); write(at(n) + 2, code, 2)
            write(at(n) + p.spawnOffset, place, 2); write(at(n) + p.statusOffset, status, 1); write(at(n) + p.parentOffset, parent, 2)
        }
    }

    @Test fun findsTheCodeInThePlayersFile() {
        assertEquals(setOf(EXPLOSION, RUNNING), p.becomes)
        assertEquals(listOf(LAMP to 8), p.removeObjects)
        assertThrows(IllegalArgumentException::class.java) { Profile(json, ByteArray(0x10000)) }
        val twice = fakeRom().also { it.copyInto(it, 0x9000, 0x1000, 0x1040) }
        assertEquals("the same thing in two places", p.becomes, Profile(json, twice).becomes)
        ByteBuffer.wrap(twice).putInt(0x9000 + 8, EXPLOSION + 2)
        assertThrows("two places fit", IllegalArgumentException::class.java) { Profile(json, twice) }
    }

    @Test fun startsAnyAct() {
        for (act in p.acts) {
            val game = FakeSonic3().play(act)
            assertEquals(act.name, listOf(act.zone shl 8 or act.act, act.zone shl 8 or act.act), listOf(game.u16(p.zone), game.u16(p.shownAct)))
            assertEquals("no way into a special stage", listOf(0xFFFF, 0xFFFF), listOf(game.u16(0xFF92), game.u16(0xFF94)))
        }
    }

    @Test fun theNextMapDoesNotEndTheAct() {
        val a = act("Angel Island Act 1")
        val game = FakeSonic3().play(a)
        game.write(o.x, 0x2F00, 2); game.frame()
        val before = game.guide.progress
        game.write(p.zone, 0x0001, 2); game.write(o.x, 0x0080, 2); game.frames(10)
        assertEquals(LevelPhase.PLAYING, game.guide.phase)
        assertTrue("the marker goes on", game.guide.progress > before)
        game.write(p.shownAct, 0x0001, 2); game.frame()
        assertEquals(LevelPhase.CLEARED, game.guide.phase)
        game.play(act("Launch Base Act 2"))
        assertEquals(0x0601, game.u16(p.zone))
    }

    @Test fun everyActLeadsToTheNext() {
        assertEquals(p.acts.drop(1).map { it.zone shl 8 or it.act } + Profile.ENDING, p.acts.map { it.next })
        for (act in p.acts) {
            val game = FakeSonic3().play(act)
            if (act.next == Profile.ENDING) game.write(p.gameMode, p.endingMode, 1) else { game.write(p.shownAct, act.next, 2); game.write(p.zone, act.next, 2) }
            game.guide.onFrame()
            assertEquals(act.name, LevelPhase.CLEARED, game.guide.phase)
            assertTrue(act.name, act.checkpoints.all { it in act.startX..act.endX } && act.enemyCount > 0)
        }
    }

    @Test fun countsEachEnemyByItsPlaceInTheLevel() {
        val game = FakeSonic3().play(act("Angel Island Act 1"))
        val list = p.spawnList!!.first
        game.slot(3, 0x50000, list + 7); game.frame()
        game.slot(3, RUNNING, list + 7, p.byPlayer); game.frames(3)
        assertEquals(listOf<Any>(8), game.seen)
        // It broke itself on the player: the explosion starts a frame later, and still pays once.
        game.slot(4, 0x50100, list + 9); game.frame()
        game.slot(4, EXPLOSION, list + 9, p.byPlayer); game.frame()
        game.slot(4, RUNNING, list + 9, p.byPlayer); game.frame()
        assertEquals(listOf<Any>(8, 10), game.seen)
        // A part goes by its enemy.
        game.slot(5, 0x50200, list + 20); game.slot(6, 0x50300, parent = game.at(5)); game.frame()
        game.slot(6, RUNNING, status = p.byPlayer, parent = game.at(5)); game.frame()
        assertEquals(listOf<Any>(8, 10, 21), game.seen)
        // The same place in the map of act 2 is another enemy.
        game.write(p.act, 1, 1); game.slot(3, 0x50000, list + 7); game.frame()
        game.slot(3, RUNNING, list + 7, p.byPlayer); game.frame()
        assertEquals(4, game.seen.toSet().size)
    }

    @Test fun ignoresEverythingElseThatExplodes() {
        val game = FakeSonic3().play(p.firstAct)
        game.slot(3, 0); game.frame(); game.slot(3, RUNNING); game.frame() // a monitor's explosion
        game.slot(4, 0x50000, p.spawnList!!.first); game.frame(); game.slot(4, RUNNING, p.spawnList!!.first); game.frame() // not by the player
        game.slot(5, 0x50000); game.frame(); game.slot(5, RUNNING, status = p.byPlayer); game.frame() // cannot be told apart
        assertEquals(emptyList<Any>(), game.seen)
    }

    @Test fun checkpointsAndTheirStars() {
        val a = act("Carnival Night Act 2")
        val game = FakeSonic3().play(a)
        game.write(p.lastCheckpoint, 4, 1); game.frame()
        assertEquals("the first of this act has number 4", 1, game.guide.checkpoints)
        for ((n, routine) in listOf(5 to 8, 6 to 2)) { game.slot(n, LAMP); game.write(game.at(n) + p.routineOffset, routine, 1) }
        game.frame()
        assertEquals(listOf(0, LAMP), listOf(game.u32(game.at(5)), game.u32(game.at(6))))
    }

    @Test fun invincibleKeepsToOneByteAndToOneMap() {
        val game = FakeSonic3().play(p.firstAct)
        game.guide.invincible = true
        game.write(o.safeTime + 1, 0x14, 1)
        game.write(o.x, 0x2E00, 2); game.write(o.y, 0x300, 2); game.frames(20)
        assertEquals("the timer next to it stays", listOf(p.invincible.safeTime, 0x14), listOf(game.u8(o.safeTime), game.u8(o.safeTime + 1)))
        game.write(o.routine, o.dead, 1); game.frame()
        assertEquals(listOf(o.playing, 0x2E00), listOf(game.u8(o.routine), game.u16(o.x)))
        // In the next map the old places mean something else.
        game.write(p.act, 1, 1); game.write(o.x, 0x100, 2); game.write(o.status, o.inAir, 1); game.frame()
        game.write(o.routine, o.dead, 1); game.frame()
        assertEquals(listOf<Any>("death"), game.seen)
    }

    @Test fun aGameOnTopOfAnotherIsFound() {
        val both = ByteArray(0x400000).also { b -> "SEGA".toByteArray().copyInto(b, 0x100); "GM MK-1563 -00".toByteArray().copyInto(b, 0x180); fakeRom().copyInto(b, 0x200000) }
        val rom = Rom.read(both.inputStream())
        assertEquals("GM MK-1563 -00", rom.version)
        assertArrayEquals(fakeRom(), rom.lockedOn()!!.bytes)
        assertNull(Rom(fakeRom()).lockedOn())
        assertEquals("the two together, and not also Sonic 3", listOf("GM MK-1563 -00" to 0x400000), rom.games().map { it.version to it.bytes.size })
        assertNull("nothing on top", Rom(both.copyOf(0x300000).also { it.fill(0, 0x200000) }).lockedOn())
    }

    @Test fun randomLevelsComeFromAllGames() {
        val two = Profile(File("../profiles/sonic2-genesis-rev00.json").readText())
        val all = two.acts + p.acts
        assertEquals(two.firstAct, LevelPicker.next(all, two.firstAct, false, emptySet(), emptyList(), 5))
        // Someone who did all of Sonic 2 and then adds Sonic 3 gets the new levels.
        val done = two.acts.map { it.key }.toSet()
        assertEquals(p.acts.map { it.key }.toSet(), (1..300).map { LevelPicker.next(all, two.firstAct, true, done, emptyList(), 5).key }.toSet())
    }
}
