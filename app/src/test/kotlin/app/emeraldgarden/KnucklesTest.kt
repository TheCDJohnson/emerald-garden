package app.emeraldgarden

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/** Sonic & Knuckles alone, with Sonic 3 and with Sonic 2 on it, and who plays. */
class KnucklesTest {
    companion object {
        /** Made up: the half that is Sonic & Knuckles, with what its profile looks for. */
        fun fakeRom() = Sonic3Test.fakeRom().also { "GM MK-1563 -00".toByteArray().copyInto(it, 0x180) }
        fun sonic2(size: Int = 0x100000) = ByteArray(size).also { "SEGA GENESIS".toByteArray().copyInto(it, 0x100); "GM 00001051-01".toByteArray().copyInto(it, 0x180) }
    }

    private fun profile(name: String) = Profile(File("../profiles/$name.json").readText(), fakeRom())
    private val both = profile("sonic3k-genesis")
    private val alone = profile("sonicknuckles-genesis")
    private val two = profile("sonic2-genesis-rev01")
    private val knuckles2 = profile("knuckles2-genesis")
    private val three = profile("sonic3-genesis")
    private val one = profile("sonic1-genesis-rev00")
    private fun Profile.act(name: String) = acts.first { it.name == name }

    @Test fun eachPlayerGoesTheirOwnWayToTheEnd() {
        fun way(p: Profile, runner: Runner): List<String> {
            val way = ArrayList<Act>()
            var act: Act? = p.firstAct
            while (act != null) {
                assertFalse("${act.name} comes only once", act in way)
                assertTrue("${runner.label} is in ${act.name}", runner in p.runners(act))
                way += act
                val next = act.next(runner)
                act = p.acts.firstOrNull { it.zone shl 8 or it.act == next }
                if (act == null) assertEquals("the ending", 0x0D01, next)
            }
            return way.map { it.name }
        }
        val sonic = way(both, Runner.SONIC)
        assertEquals(both.acts.map { it.name } - "Sky Sanctuary Act 2" - "Doomsday", sonic)
        assertEquals(sonic, way(both, Runner.TAILS))
        val knuckles = way(both, Runner.KNUCKLES)
        assertEquals(sonic.takeWhile { it != "Lava Reef Act 3" } + "Hidden Palace" + "Sky Sanctuary Act 2", knuckles)
        assertEquals(sonic.dropWhile { it != "Mushroom Hill Act 1" }, way(alone, Runner.SONIC))
        assertEquals(knuckles.dropWhile { it != "Mushroom Hill Act 1" }, way(alone, Runner.KNUCKLES))
    }

    @Test fun theLargeGameHasTheSmallOneInIt() {
        assertEquals(both.game, alone.game)
        for (a in alone.acts) both.acts.single { it.key == a.key }.let {
            assertEquals(listOf(it.name, it.enemyCount, it.checkpoints, it.endX, it.random), listOf(a.name, a.enemyCount, a.checkpoints, a.endX, a.random))
        }
        assertEquals(28, both.acts.size)
        assertEquals(both.acts.size, both.acts.map { it.key }.toSet().size)
        for (a in three.acts) assertTrue(a.name, both.acts.any { it.name == a.name && it.color == a.color && it.startX == a.startX && it.endX == a.endX })
        // Some lamps are to the left of where the act begins.
        for (a in both.acts) assertTrue("${a.name} ${a.checkpoints}", a.checkpoints.all { it <= a.endX })
        assertEquals("only one fight, or a fight and its way there", listOf("Lava Reef Act 3", "Hidden Palace", "Sky Sanctuary Act 2", "Death Egg Act 3", "Doomsday"), both.acts.filter { !it.random }.map { it.name })
    }

    @Test fun lampsCountByTheirNumbers() {
        val act = both.act("Mushroom Hill Act 2")
        assertEquals(listOf(0, 0, 1, 1, 2, 4), listOf(0, 8, 9, 10, 11, 13).map(act::passed))
        assertEquals(listOf(0, 1, 2), listOf(0, 1, 2).map(both.act("Hydrocity Act 1")::passed))
    }

    @Test fun knucklesInSonic2HasTheLevelsOfSonic2() {
        assertEquals(two.acts.map { it.name }, knuckles2.acts.map { it.name })
        assertNotEquals(two.game, knuckles2.game)
        assertEquals("Emerald Hill Act 1", knuckles2.firstAct.name)
    }

    @Test fun whoPlays() {
        val s1 = one.firstAct
        assertEquals(Runner.SONIC, one.runner(s1, Runner.KNUCKLES))
        assertEquals(Runner.TAILS, two.runner(two.firstAct, Runner.TAILS))
        assertEquals(Runner.SONIC, three.runner(three.firstAct, Runner.KNUCKLES))
        assertEquals(Runner.KNUCKLES, knuckles2.runner(knuckles2.firstAct, Runner.SONIC))
        assertEquals("no Tails without Sonic 3", Runner.SONIC, alone.runner(alone.firstAct, Runner.TAILS))
        assertEquals(Runner.SONIC, both.runner(both.act("Doomsday"), Runner.TAILS))
        assertEquals(Runner.KNUCKLES, both.runner(both.act("Sky Sanctuary Act 2"), Runner.SONIC))
        assertEquals(listOf(0xFF0A to 0), both.choose(Runner.SONIC))
        assertEquals(listOf(0xFF0A to 1), alone.choose(Runner.SONIC))
        assertEquals(listOf(0xFF0A to 3), alone.choose(Runner.KNUCKLES))
        assertEquals(emptyList<Any>(), one.choose(Runner.SONIC))
        for (n in 0..2) assertEquals(2, profile("sonic2-genesis-rev0$n").choose(Runner.TAILS).size)
    }

    @Test fun randomLevelsAreOnesThePlayerCanBeIn() {
        val all = listOf(one, two, three)
        assertEquals("nobody has Knuckles, so everything counts", all.flatMap { it.acts }, Runner.acts(all, Runner.KNUCKLES))
        assertEquals(two.acts + three.acts, Runner.acts(all, Runner.TAILS))
        val more = all + both + knuckles2
        assertEquals(setOf("sonic3k", "knuckles2"), Runner.acts(more, Runner.KNUCKLES).map { it.key.substringBefore(':') }.toSet())
        assertFalse(Runner.acts(more, Runner.KNUCKLES).any { it.name == "Death Egg Act 1" })
        assertFalse(Runner.acts(more, Runner.SONIC).any { it.key.startsWith("knuckles2") })
    }

    @Test fun aFightOpensOnceAnActThatLeadsToItIsCleared() {
        fun open(name: String, vararg cleared: String) = both.open(both.act(name), cleared.map { both.act(it).key }.toSet())
        assertTrue(open("Lava Reef Act 3", "Lava Reef Act 2"))
        assertTrue("Knuckles goes straight there", open("Hidden Palace", "Lava Reef Act 2"))
        assertTrue(open("Sky Sanctuary Act 2", "Hidden Palace"))
        assertTrue(open("Doomsday", "Death Egg Act 3"))
        assertFalse(open("Doomsday", "Death Egg Act 2"))
        assertTrue(open("Flying Battery Act 1", "Mushroom Hill Act 2"))
        assertFalse(open("Flying Battery Act 2", "Mushroom Hill Act 2"))
    }

    @Test fun theGuideAsksForThePlayer() {
        val bytes = ByteBuffer.allocate(0x10000)
        val ram = object : GameRam {
            override fun u8(address: Int) = bytes.get(address).toInt() and 0xFF
            override fun u16(address: Int) = bytes.getShort(address).toInt() and 0xFFFF
            override fun write(address: Int, value: Int, size: Int) { if (size == 2) bytes.putShort(address, value.toShort()) else bytes.put(address, value.toByte()) }
        }
        val nobody = object : LevelEvents { override fun enemyDefeated(spawnId: Int) = Unit; override fun checkpoint() = Unit; override fun death() = Unit }
        val p = Profile(File("../profiles/sonic3k-genesis.json").readText(), fakeRom() + Sonic3Test.fakeRom())
        val guide = LevelGuide(p, ram, nobody) {}
        guide.start(p.act("Lava Reef Act 2"), runner = Runner.KNUCKLES)
        assertEquals(Runner.KNUCKLES, guide.runner)
        ram.write(p.gameMode, p.levelMode, 1); ram.write(0xEE5E, 1, 1)
        repeat(400) { ram.write(p.frameCounter, it, 2); guide.onFrame() }
        assertEquals("the act is asked for", 1, ram.u16(p.restart))
        assertEquals(listOf(3, 0), listOf(ram.u16(0xFF0A), ram.u8(0xEE5E)))
        guide.start(p.act("Doomsday"), runner = Runner.KNUCKLES)
        assertEquals(Runner.SONIC, guide.runner)
    }

    @Test fun theGamesInAFile() {
        fun has(rom: Rom) = rom.games().map { it.version.take(11) to it.bytes.size }
        val sk = "GM MK-1563 " to 0x200000
        val base = fakeRom(); val patch = ByteArray(0x40000)
        assertEquals(listOf(sk), has(Rom(base)))
        assertEquals(listOf("GM MK-1079 " to 0x200000), has(Rom(Sonic3Test.fakeRom())))
        assertEquals(listOf("GM MK-1563 " to 0x400000), has(Rom(base + Sonic3Test.fakeRom())))
        assertEquals(listOf("GM 00001051" to 0x100000, sk, "GM MK-1563 " to 0x340000), has(Rom(base + sonic2() + patch)))
        assertEquals("without the last part it is only the two", listOf("GM 00001051" to 0x100000, sk), has(Rom(base + sonic2())))
        assertEquals(listOf("GM 00001009" to Sonic1Test.fakeRom().size, sk), has(Rom(base + Sonic1Test.fakeRom())))
        assertEquals("the one from the Virtual Console", listOf("GM MK-1563 " to 0x400000, "GM 00001051" to 0x100000, "GM MK-1563 " to 0x340000), has(Rom(base + Sonic3Test.fakeRom() + sonic2() + patch)))
        assertTrue(Rom(base).takes(Rom(Sonic3Test.fakeRom())))
        assertFalse(Rom(base + Sonic3Test.fakeRom()).takes(Rom(Sonic3Test.fakeRom())))
    }
}
