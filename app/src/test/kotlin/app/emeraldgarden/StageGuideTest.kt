package app.emeraldgarden

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** With the same stand-in for the game as [GardenGuideTest]. It proves the guide's own logic, not that the addresses are right. */
class StageGuideTest {
    private val map = GardenProfile(File("../profiles/${GardenActivity.PROFILE}").readText())
    private val m = map.stages
    private val stages = Profile(File("../profiles/sa2b-stages-gamecube-usa.json").readText())
    private val city = stages.acts.first { it.name == "City Escape" }
    private val log = ArrayList<String>()
    private val seen = ArrayList<String>()
    private val events = object : LevelEvents {
        override fun enemyDefeated(spawnId: Int) { seen += "enemy $spawnId" }
        override fun checkpoint() { seen += "checkpoint" }
        override fun death() { seen += "death" }
    }

    private inner class Play(val act: Act = city, known: Boolean = true, begins: Int = 0x7C0802A6) {
        val game = FakeGame(map)
        val guide = StageGuide(map, game, act, events, game::button, { true }, { log += it })
        var loading = 60
        init {
            if (known) game.write(m.function, begins, 4)
            game.write(m.chaoKey, 1, 1); game.write(m.goesOn, 1, 1); game.write(m.story, 2, 1)
        }
        fun fields(n: Int) = apply { repeat(n) {
            guide.onField()
            // The stand-in only knows Chao World, so a stage loads here.
            if (game.i32(map.topMode) == map.modeStageStart || game.i32(map.topMode) == map.modeStage) {
                if (game.i32(map.topMode) == map.modeStageStart) { game.write(map.topMode, map.modeStage, 4); game.write(m.checkpoint, -1, 2); game.write(m.lives, 1, 2) }
                if (loading > 0 && --loading == 0) step(m.play)
            } else game.frame()
        } }
        fun start() = fields(1500).also { assertEquals(log.toString(), LevelPhase.PLAYING, guide.phase) }
        fun step(n: Int) = game.write(map.stageStep, n, 2)
        /** What the instructions of the app do in the game. */
        fun beat(x: Int, z: Int) { val n = game.i32(m.box); game.write(m.box, n + 1, 4); game.write(m.box + 4 + n % 8 * 4, x xor z, 4) }
    }

    @Test fun startsTheStageOfTheAct() {
        for (act in stages.acts) {
            val p = Play(act).start()
            assertEquals(act.zone, p.game.u16(map.stageNumber))
            assertEquals(act.act, p.game.i32(map.playerCharacter))
            assertEquals("no story, no Chao World, no stage before it", listOf(0, 0, 0), listOf(m.story, m.chaoKey, m.goesOn).map(p.game::u8))
            assertTrue(m.upgrades.all { p.game.u8(it) == 1 })
            assertEquals("the game has no card to save to", -1, p.game.i32(map.saveCardChannel))
            assertEquals(3, p.game.u16(m.lives))
            assertEquals(3, p.guide.lives)
        }
        assertEquals(19, stages.acts.size)
        assertEquals(8, stages.acts.count { it.boss })
        assertEquals("every one has its own name and key", 38, stages.acts.flatMap { listOf(it.name, it.key) }.toSet().size)
    }

    @Test fun countsWhatIsBeaten() {
        val p = Play().start()
        p.beat(0x1234, 0x10); p.fields(1)
        p.beat(7, 1); p.beat(9, 1); p.fields(1)
        assertEquals(listOf("enemy ${0x1224}", "enemy 6", "enemy 8"), seen)
        assertEquals(3, p.guide.defeated)
        repeat(30) { p.beat(it + 1, 0) }; p.fields(1)
        assertEquals("the box only has the last eight", 11, seen.size)
    }

    @Test fun takesCheckpointsRingsAndDeaths() {
        val p = Play().start()
        p.game.write(m.rings, 41, 2); p.game.write(m.checkpoint, 1, 2); p.fields(2)
        assertEquals(41, p.guide.rings)
        p.step(m.again); p.game.write(m.rings, 0, 2); p.fields(30)
        assertEquals(listOf("checkpoint", "death"), seen)
        p.step(m.play); p.fields(5)
        assertEquals(LevelPhase.PLAYING, p.guide.phase)
        assertEquals(listOf("checkpoint", "death"), seen)
    }

    @Test fun theGoalEndsIt() {
        val p = Play().start()
        p.game.write(m.rings, 88, 2); p.fields(1)
        p.game.write(m.cleared, 1, 1); p.fields(2)
        assertFalse("the buttons no longer count", p.guide.playing)
        assertEquals(LevelPhase.PLAYING, p.guide.phase)
        // The game hands the rings out while it counts the score.
        p.game.write(m.rings, 0, 2); p.step(8); p.fields(300)
        assertEquals(LevelPhase.CLEARED, p.guide.phase)
        assertEquals(88, p.guide.rings)
    }

    @Test fun everyOtherWayOutEndsIt() {
        for (step in m.over + m.away) {
            val p = Play().start()
            p.step(step); p.fields(2)
            assertEquals("step $step", LevelPhase.GAME_OVER, p.guide.phase)
        }
        val menu = Play().start()
        menu.game.write(map.topMode, map.modeMenu, 4); menu.fields(2)
        assertEquals(LevelPhase.GAME_OVER, menu.guide.phase)
        val other = Play().start()
        other.game.write(map.stageNumber, map.chaoStage, 2); other.fields(2)
        assertEquals(LevelPhase.GAME_OVER, other.guide.phase)
    }

    @Test fun theChaoKeyLeadsNowhere() {
        val p = Play().start()
        p.game.write(m.chaoKey, 1, 1); p.fields(1)
        assertEquals(0, p.game.u8(m.chaoKey))
    }

    @Test fun holdsTheInvincibilityOnlyWhileItIsOn() {
        val p = Play().start()
        val player = 0x80D00000.toInt()
        p.game.write(m.player, player, 4); p.game.write(player + m.item, 0x0003, 2)
        p.fields(2); assertEquals(0x0003, p.game.u16(player + m.item))
        p.guide.invincible = true
        p.fields(2); assertEquals(0x8003, p.game.u16(player + m.item))
        p.guide.invincible = false
        p.fields(2); assertEquals(0x0003, p.game.u16(player + m.item))
        p.game.write(m.player, 0, 4); p.guide.invincible = true; p.fields(2)
    }

    @Test fun goesOnWhereTheConsoleWasKept() {
        val p = Play().start()
        p.beat(5, 0); p.game.write(m.checkpoint, 2, 2); p.fields(2)
        val said = p.guide.toJson()
        seen.clear()
        val again = Play()
        again.fields(30)
        again.game.ram.clear(); again.game.ram.putAll(p.game.ram)
        assertTrue(again.guide.back(said))
        assertEquals(listOf(1, 1), listOf(again.guide.checkpoints, again.guide.defeated))
        again.fields(2)
        assertEquals("nothing counts twice", emptyList<String>(), seen)
        again.beat(6, 0); again.fields(1)
        assertEquals(listOf("enemy 6"), seen)
        assertFalse("not in the stage", Play().guide.back(said))
    }

    @Test fun countsInAGameOfANewerCompiler() {
        val p = Play(begins = 0x9421FFC0.toInt()).start()
        assertEquals(0x9421FFC0.toInt(), p.game.i32(m.code + 11 * 4))
        p.beat(7, 1); p.fields(1)
        assertEquals(1, p.guide.defeated)
    }

    @Test fun anUnknownGameStaysAsItIsAndStillPlays() {
        val p = Play(begins = 0x38600000).start()
        assertEquals(0x38600000, p.game.i32(m.function))
        assertEquals(0, p.game.i32(m.code))
        p.game.write(m.box, 1234, 4); p.fields(2)
        assertEquals("what is there means nothing", 0, p.guide.defeated)
        p.game.write(m.cleared, 1, 1); p.fields(300)
        assertEquals(LevelPhase.CLEARED, p.guide.phase)
        assertTrue(log.toString(), log.any { "38600000" in it })
    }

    @Test fun neverWaitsForEver() {
        val p = Play()
        repeat(18_010) { p.guide.onField() }
        assertEquals(LevelPhase.STUCK, p.guide.phase)
    }

    /** As a disassembler reads them: lis, ori, lwz, rlwinm, addi, stw, add, lwz, lwz, xor, stw, the game's own, and back. */
    @Test fun theInstructionsAreRight() {
        assertEquals(listOf(0x3D808000, 0x618C2F80, 0x816C0000, 0x556016FA, 0x396B0001, 0x916C0000, 0x7D8C0214, 0x81640058, 0x80040060, 0x7D6B0278, 0x916C0004, 0x9421FFC0, 0x480135D0).map { it.toInt() },
            StageGuide.counter(m, 0x9421FFC0.toInt()))
        assertEquals(0x4BFECA04, StageGuide.jump(m.function, m.code))
    }
}
