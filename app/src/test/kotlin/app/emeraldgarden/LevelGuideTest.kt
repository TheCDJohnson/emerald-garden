package app.emeraldgarden

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import kotlin.random.Random

/**
 * The real Sonic 2 profile against a stand-in that follows the level logic described in docs/phase1/levels.md. It proves
 * the guide against that description, not against the real game.
 */
class LevelGuideTest {
    private val p = Profile(File("../profiles/sonic2-genesis-rev00.json").readText())
    private val o = p.player
    private fun act(name: String) = p.acts.first { it.name == name }

    private inner class FakeSonic : GameRam, LevelEvents {
        val bytes = ByteBuffer.allocate(0x10000)
        val seen = mutableListOf<String>()
        val log = mutableListOf<String>()
        val guide = LevelGuide(p, this, this) { log += it }
        var loading = 0
        var loads = 0
        var clock = 0
        var frozen = false

        override fun u8(address: Int) = bytes.get(address).toInt() and 0xFF
        override fun u16(address: Int) = bytes.getShort(address).toInt() and 0xFFFF
        override fun write(address: Int, value: Int, size: Int) { if (size == 2) bytes.putShort(address, value.toShort()) else bytes.put(address, value.toByte()) }
        override fun enemyDefeated(spawnId: Int) { seen += "enemy $spawnId" }
        override fun checkpoint() { seen += "checkpoint" }
        override fun death() { seen += "death" }

        fun load() {
            write(p.gameMode, p.levelMode or p.titleCardFlag, 1)
            loading = 20
        }

        /** One frame of the game, then the guide, as the app does it. */
        fun frame() {
            clock++
            val mode = u8(p.gameMode)
            when {
                mode == 0 && clock > 100 -> write(p.gameMode, 4, 1)
                mode == 4 && clock > 200 && guide.pressStart -> { write(p.zone, 0, 2); load() }
                loading > 0 -> if (--loading == 0) {
                    for (i in p.tableStart until p.tableStart + p.slots * p.stride) write(i, 0, 1)
                    loads++
                    write(p.restart, 0, 2)
                    write(p.gameMode, p.levelMode, 1)
                    write(o.routine, o.playing, 1)
                }
                // A paused game looks at nothing but the Start button.
                mode == p.levelMode && u16(p.paused) != 0 && guide.pressStart -> write(p.paused, 0, 2)
                mode == p.levelMode && u16(p.paused) == 0 && u16(p.restart) != 0 -> load()
                mode == p.levelMode && u16(p.paused) == 0 && !frozen -> u16(o.safeTime).let { write(p.frameCounter, u16(p.frameCounter) + 1, 2); if (it > 0) write(o.safeTime, it - 1, 2) }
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
            assertEquals(p.levelMode, u8(p.gameMode))
        }
        fun slot(n: Int, id: Int, spawn: Int = 0, status: Int = 0) {
            val at = p.tableStart + n * p.stride
            write(at + p.idOffset, id, 1); write(at + p.spawnOffset, spawn, 1); write(at + p.statusOffset, status, 1)
        }
        fun beat(n: Int, id: Int, spawn: Int, status: Int = p.byPlayer) { slot(n, id, spawn); frame(); slot(n, p.becomes.first(), spawn, status); frames(3) }
        fun stand(x: Int, y: Int) { write(o.x, x, 2); write(o.y, y, 2); write(o.status, 0, 1) }
        /** What the game's own code does when something kills the player. */
        fun kill() { write(o.routine, o.dead, 1); write(o.ySpeed, -0x700, 2); write(o.status, o.inAir, 1); write(o.artTile, 0x8780, 2); frame() }
        /** The end of the score screen. */
        fun clear(zone: Int, act: Int) { write(p.zone, zone, 1); write(p.act, act, 1); write(p.lastCheckpoint, 0, 1); write(p.restart, 1, 2); load(); guide.onFrame() }
    }

    @Test fun startsTheFirstActWithoutLoadingItTwice() {
        val game = FakeSonic().play(p.firstAct)
        assertEquals(1, game.loads)
        assertEquals(3, game.u8(p.lives))
        assertFalse(game.guide.pressStart)
    }

    @Test fun startsAnyAct() {
        for (act in p.acts.drop(1)) {
            val game = FakeSonic().play(act)
            assertEquals(act.name, listOf(act.zone, act.act, 2), listOf(game.u8(p.zone), game.u8(p.act), game.loads))
        }
    }

    @Test fun givesUpWhenTheGameNeverStarts() {
        val game = FakeSonic()
        game.guide.start(p.firstAct)
        repeat(4000) { game.guide.onFrame() }
        assertEquals(LevelPhase.STUCK, game.guide.phase)
    }

    @Test fun clearingAnActLeadsStraightToTheNextOne() {
        val game = FakeSonic().play(p.firstAct)
        game.write(p.lastCheckpoint, 2, 1)
        game.frame()
        game.clear(0, 1)
        assertEquals(LevelPhase.CLEARED, game.guide.phase)
        val next = act("Oil Ocean Act 1")
        game.play(next)
        assertEquals(next.zone, game.u8(p.zone))
        assertEquals("Emerald Hill Act 2 never loads", 2, game.loads)
        assertEquals(0, game.guide.checkpoints)
        assertEquals(listOf("checkpoint"), game.seen)
    }

    /** From a report of 2026-12-26: at 23% of Aquatic Ruin the game's own memory was overwritten. */
    @Test fun aGameThatWentWrongIsNotACleared() {
        for (act in p.acts) {
            val good = FakeSonic().play(act)
            if (act.next == Profile.ENDING) { good.write(p.gameMode, p.endingMode, 1); good.guide.onFrame() } else good.clear(act.next shr 8, act.next and 0xFF)
            assertEquals(act.name, LevelPhase.CLEARED, good.guide.phase)
            val bad = FakeSonic().play(act)
            bad.write(p.zone, 0x9D, 1); bad.guide.onFrame()
            assertEquals(act.name, LevelPhase.BROKEN, bad.guide.phase)
        }
    }

    @Test fun noticesAFrozenGameButNotAPause() {
        val game = FakeSonic().play(p.firstAct)
        game.write(p.paused, 1, 2); game.frames(2000)
        assertEquals(LevelPhase.PLAYING, game.guide.phase)
        game.write(p.paused, 0, 2); game.frozen = true; game.frames(150)
        assertEquals(LevelPhase.PLAYING, game.guide.phase)
        game.frames(60)
        assertEquals(LevelPhase.BROKEN, game.guide.phase)
        game.frozen = false
        game.guide.restarted(); game.frames(400)
        assertEquals("a new try works", LevelPhase.PLAYING, game.guide.phase)
    }

    @Test fun remembersTheRingsHeldAtTheEnd() {
        val game = FakeSonic().play(p.firstAct)
        game.write(p.rings, 120, 2); game.frame()
        game.write(p.rings, 87, 2); game.frame()
        game.write(p.rings, 0, 2)
        game.clear(0, 1)
        assertEquals(87, game.guide.rings)
        game.play(p.firstAct)
        assertEquals(0, game.guide.rings)
    }

    @Test fun countsEnemiesThePlayerBroke() {
        val game = FakeSonic().play(p.firstAct)
        game.beat(3, 0x4B, 7)
        game.beat(4, 0x5C, 8)
        assertEquals(listOf("enemy 7", "enemy 8"), game.seen)
        assertEquals(2, game.guide.defeated)
    }

    @Test fun ignoresEverythingElseThatExplodesOrLeaves() {
        val game = FakeSonic().play(act("Metropolis Act 1"))
        game.slot(3, 0); game.frame(); game.slot(3, p.becomes.first()); game.frame() // a monitor's explosion
        game.slot(4, 0x9F, 7); game.frame(); game.slot(4, 0); game.frame() // left the screen
        game.beat(5, 0xA4, 9, status = 0) // the starfish blew itself up
        game.beat(6, 0xC2, 9) // not an enemy
        game.beat(7, 0x9F, 0) // cannot be told apart
        assertEquals(emptyList<String>(), game.seen)
        game.beat(8, 0xA4, 10)
        assertEquals(listOf("enemy 10"), game.seen)
    }

    @Test fun aRexonHeadCountsAsItsBody() {
        val game = FakeSonic().play(act("Hill Top Act 1"))
        game.slot(20, 0x96, 33)
        game.slot(21, 0x97)
        game.write(p.tableStart + 21 * p.stride + p.parentOffset, p.tableStart + 20 * p.stride, 2)
        game.frame()
        game.slot(21, p.becomes.first(), 0, p.byPlayer)
        game.frame()
        assertEquals(listOf("enemy 33"), game.seen)
    }

    @Test fun reportsCheckpointsAndDeathsOnce() {
        val game = FakeSonic().play(p.firstAct)
        game.write(p.lastCheckpoint, 1, 1); game.frames(5)
        game.kill(); game.frames(30)
        game.write(p.restart, 1, 2); game.frames(40)
        assertEquals(LevelPhase.PLAYING, game.guide.phase)
        game.kill()
        assertEquals(listOf("checkpoint", "death", "death"), game.seen)
        assertEquals(1, game.guide.checkpoints)
    }

    @Test fun leavingForAnotherScreenIsAGameOver() {
        val game = FakeSonic().play(p.firstAct)
        game.write(p.gameMode, 0, 1); game.guide.onFrame()
        assertEquals(LevelPhase.GAME_OVER, game.guide.phase)
    }

    @Test fun removesTheSpecialStageStars() {
        val game = FakeSonic().play(p.firstAct)
        val at = p.tableStart + 5 * p.stride
        for ((slot, routine) in listOf(5 to 8, 6 to 2)) { game.slot(slot, 0x79); game.write(p.tableStart + slot * p.stride + p.routineOffset, routine, 1) }
        game.frame()
        assertEquals(0, game.u8(at))
        assertEquals("the checkpoint itself stays", 0x79, game.u8(at + p.stride))
    }

    @Test fun invincibleNeverDies() {
        val game = FakeSonic().play(p.firstAct)
        game.guide.invincible = true
        game.write(o.artTile, 0x0780, 2)
        game.stand(0x500, 0x300); game.frames(20)
        assertEquals(p.invincible.safeTime, game.u16(o.safeTime))
        assertTrue("rings can still be picked up", p.invincible.safeTime < 0x5A)
        assertTrue("the sprite does not blink", p.invincible.safeTime and 4 != 0)
        game.write(o.status, o.inAir, 1); game.write(o.x, 0x540, 2); game.write(o.y, 0x7FF, 2); game.frames(30)
        game.kill()
        assertEquals(listOf(o.playing, 0x500, 0x300, 0, 0x0780), listOf(game.u8(o.routine), game.u16(o.x), game.u16(o.y), game.u16(o.ySpeed), game.u16(o.artTile)))
        assertEquals(emptyList<String>(), game.seen)
        game.write(p.timerMinute, 9, 1); game.write(p.timerSecond, 58, 1); game.frame()
        assertEquals(50, game.u8(p.timerSecond))
        game.guide.invincible = false
        game.kill()
        assertEquals(listOf("death"), game.seen)
    }

    @Test fun invincibleGoesFurtherBackWhenAPlaceIsNotSafe() {
        val game = FakeSonic().play(p.firstAct)
        game.guide.invincible = true
        for (x in listOf(0x100, 0x200, 0x300)) { game.stand(x, 0x300); game.frames(15) }
        val put = (1..4).map { game.kill(); game.write(o.status, o.inAir, 1); game.u16(o.x) }
        assertEquals(listOf(0x300, 0x200, 0x100, 0x100), put)
    }

    @Test fun allRevisionsListTheSameActs() {
        for (n in 1..2) {
            val other = Profile(File("../profiles/sonic2-genesis-rev0$n.json").readText())
            assertEquals("GM 00001051-0$n", other.headerVersion)
            assertEquals(p.game, other.game)
            assertEquals(p.acts.map { it.key to it.enemyCount }, other.acts.map { it.key to it.enemyCount })
        }
        assertEquals("all of the game", 20, p.acts.size)
        assertEquals(p.acts.size, p.acts.map { it.key }.toSet().size)
        // Oil Ocean Act 2 numbers its first two the other way round.
        assertTrue(p.acts.all { a -> a.checkpoints.all { it in a.startX..a.endX } && (a.checkpoints == a.checkpoints.sorted() || a.name == "Oil Ocean Act 2") })
        // Each act leads to the one after it in the game.
        assertEquals(p.acts.drop(1).map { (it.zone shl 8) or it.act } + Profile.ENDING, p.acts.map { it.next })
    }

    @Test fun onlyTheVeryFirstLevelIsFixed() {
        repeat(50) { assertEquals(p.firstAct, LevelPicker.next(p.acts, p.firstAct, false, emptySet(), emptyList(), 5, random = Random(it))) }
        val first = (1..500).map { LevelPicker.next(p.acts, p.firstAct, true, emptySet(), emptyList(), 5, random = Random(it)).key }.toSet()
        assertEquals("Death Egg has no enemies, so it does not come up", p.acts.filter { it.name != "Death Egg" }.map { it.key }.toSet(), first)
    }

    /** A player had both acts of Chemical Plant from random levels, and Aquatic Ruin stayed shut. */
    @Test fun aClearedActOpensTheNext() {
        val cleared = listOf("Emerald Hill Act 1", "Emerald Hill Act 2", "Chemical Plant Act 1", "Chemical Plant Act 2", "Hill Top Act 2", "Sky Chase").map { act(it).key }.toSet()
        assertEquals(listOf("Aquatic Ruin Act 1", "Mystic Cave Act 1", "Wing Fortress"), p.acts.filter { p.open(it, cleared) && it.key !in cleared }.map { it.name })
        assertEquals("step by step to the end", p.acts.drop(1), p.acts.dropLast(1).map { done -> p.acts.single { it != done && p.open(it, setOf(done.key)) } })
    }

    @Test fun deathEggOpensAfterWingFortress() {
        val egg = act("Death Egg")
        assertFalse(p.open(egg, setOf(act("Sky Chase").key)))
        assertTrue(p.open(egg, setOf(act("Wing Fortress").key)))
        assertTrue(p.open(act("Wing Fortress"), setOf(act("Sky Chase").key)))
        assertTrue(p.open(egg, setOf(egg.key)))
    }

    @Test fun noLevelComesBackWithinFive() {
        val random = Random(3)
        val played = mutableListOf<String>()
        repeat(2000) { played += LevelPicker.next(p.acts, p.firstAct, true, emptySet(), played, 5, random = random).key }
        assertTrue(played.windowed(6).all { it.toSet().size == 6 })
        assertEquals("all of them still come up", p.acts.count { it.random }, played.toSet().size)
    }

    /** As the app does it: clearing knocks out, and an empty list begins anew. */
    @Test fun everyLevelComesOnceBeforeAnyComesBack() {
        val all = p.acts.filter { it.random }.map { it.key }.toSet()
        for (seed in 1..50) {
            val random = Random(seed)
            val played = mutableListOf(p.firstAct.key)
            var done = setOf(p.firstAct.key)
            repeat(all.size * 4 - 1) {
                if (LevelPicker.left(p.acts, done).isEmpty()) done = emptySet()
                val act = LevelPicker.next(p.acts, p.firstAct, true, done, played, 5, random = random).key
                assertFalse(act in done)
                played += act
                done = done + act
            }
            played.chunked(all.size).forEach { assertEquals(all, it.toSet()) }
            assertTrue("also not right after the list began anew", played.windowed(6).all { it.toSet().size == 6 })
        }
    }

    @Test fun aLevelLeftUnfinishedStaysOnTheList() {
        val keys = p.acts.filter { it.random }.map { it.key }
        val done = keys.drop(2).toSet()
        // Two are left. The one played last waits, and the other comes.
        assertEquals(keys[1], LevelPicker.next(p.acts, p.firstAct, true, done, listOf(keys[0]), 5).key)
        assertEquals(keys[0], LevelPicker.next(p.acts, p.firstAct, true, done, listOf(keys[0], keys[1]), 5, listOf(keys[1])).key)
        // Only one is left, so it comes again whatever happened to it.
        assertEquals(keys[0], LevelPicker.next(p.acts, p.firstAct, true, done + keys[1], listOf(keys[0]), 5, listOf(keys[0])).key)
    }

    @Test fun rerollsGoThroughWhatIsLeftBeforeAnythingComesBack() {
        val keys = p.acts.filter { it.random }.map { it.key }
        val recent = keys.take(5)
        for (seed in 1..100) {
            val random = Random(seed)
            val skipped = mutableListOf<String>()
            repeat(keys.size - 5) { skipped += LevelPicker.next(p.acts, p.firstAct, true, emptySet(), recent, 5, skipped, random).key }
            assertEquals("each of the others once", keys.drop(5).toSet(), skipped.toSet())
            val again = LevelPicker.next(p.acts, p.firstAct, true, emptySet(), recent, 5, skipped, random).key
            assertTrue("still none of the last five, and not the one just turned down", again !in recent && again != skipped.last())
        }
        // More levels to keep apart than there are.
        assertEquals(keys.first(), LevelPicker.next(p.acts, p.firstAct, true, emptySet(), keys, 50).key)
    }

    @Test fun skyChasePaysForEveryEnemyThoughTheyHaveNoNumbers() {
        val game = FakeSonic().play(act("Sky Chase"))
        game.beat(20, 0x99, 0)
        game.beat(20, 0xAC, 0)
        game.beat(21, 0x9B, 0, status = 0)
        val seen = game.seen.filter { it.startsWith("enemy") }
        assertEquals(2, seen.size)
        assertEquals("each its own drop", 2, seen.toSet().size)
        assertEquals(2, game.guide.defeated)
        game.clear(6, 0)
        assertEquals(LevelPhase.CLEARED, game.guide.phase)
    }

    @Test fun invincibleComesBackAboveThePlaneInSkyChase() {
        val game = FakeSonic()
        game.guide.invincible = true
        game.play(act("Sky Chase"))
        game.slot(30, 0xB2)
        val at = p.tableStart + 30 * p.stride
        game.write(at + 8, 0x700, 2); game.write(at + 0xC, 0x120, 2)
        game.stand(0x6F0, 0x300)
        game.kill()
        assertEquals(listOf(0x700, 0x120 - 0x30), listOf(game.u16(o.x), game.u16(o.y)))
        assertFalse("death" in game.seen)
    }

    @Test fun theEndingClearsDeathEggAndALevelCanFollow() {
        val game = FakeSonic().play(act("Death Egg"))
        val start = game.bytes.array().copyOf()
        game.write(p.gameMode, p.endingMode, 1)
        game.guide.onFrame()
        assertEquals(LevelPhase.CLEARED, game.guide.phase)
        assertTrue(game.guide.needsReset)
        // The app loads the state from the start of the act before it goes on.
        game.bytes.position(0); game.bytes.put(start)
        val other = act("Wing Fortress")
        game.guide.start(other, loaded = true)
        var n = 0
        while (game.guide.phase == LevelPhase.STARTING) { game.frame(); check(++n < 4000) }
        assertEquals(LevelPhase.PLAYING, game.guide.phase)
        assertEquals(other.zone, game.u8(p.zone))
        assertFalse(game.guide.needsReset)
    }

    @Test fun theEndingAfterAnyOtherLevelIsNotACleared() {
        val game = FakeSonic().play(act("Wing Fortress"))
        game.write(p.gameMode, p.endingMode, 1)
        game.guide.onFrame()
        assertEquals(LevelPhase.GAME_OVER, game.guide.phase)
    }

    @Test fun anotherLevelCanStartInTheMiddleOfOne() {
        for (paused in listOf(false, true)) {
            val game = FakeSonic().play(p.firstAct)
            if (paused) game.write(p.paused, 1, 2)
            val other = act("Hill Top Act 1")
            game.play(other)
            assertEquals(other, game.guide.act)
            assertEquals("the first level and the new one", 2, game.loads)
            assertEquals(other.zone, game.u8(p.zone))
        }
    }

    @Test fun aRequestDuringATitleCardIsNotLost() {
        val game = FakeSonic()
        game.guide.start(p.firstAct)
        while (game.guide.phase == LevelPhase.STARTING) game.frame()
        assertTrue("the title card is up", game.u8(p.gameMode) != p.levelMode)
        val other = act("Hill Top Act 1")
        game.play(other)
        assertEquals(other.zone, game.u8(p.zone))
        assertFalse(game.guide.phase == LevelPhase.BROKEN)
    }
}
