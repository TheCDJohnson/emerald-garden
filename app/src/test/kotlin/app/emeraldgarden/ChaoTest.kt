package app.emeraldgarden

import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType
import app.emeraldgarden.haul.Slot
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val BSS = 0x81350000.toInt()

internal class Bytes : GameMemory {
    val ram = HashMap<Int, Int>()
    override fun u8(address: Int) = ram[address] ?: 0
    override fun u16(address: Int) = (u8(address) shl 8) or u8(address + 1)
    override fun i32(address: Int) = (u16(address) shl 16) or u16(address + 2)
    override fun write(address: Int, value: Int, size: Int): Boolean {
        for (i in 0 until size) ram[address + i] = (value ushr (8 * (size - 1 - i))) and 0xFF
        return true
    }
    override fun find(from: Int, to: Int, first: Int, second: Int) = 0
}

class ChaoTest {
    private val p = GardenProfile(File("../profiles/sa2b-gamecube-usa.json").readText())
    private val ram = Bytes().apply { write(p.moduleBss, BSS, 4) }
    private val reader = ChaoReader(p, ram)

    /** By the offsets in the decompilation's headers: garden info 0x3E80, chao 0xA64, one every 0x800. */
    private fun record(i: Int, card: Int = 0) = BSS + 0x3E80 + card * 0xCA6C + 0xA64 + i * 0x800

    private fun chao(i: Int, name: String, type: Int = 2, points: Int = 100, card: Int = 0) {
        val at = record(i, card)
        name.forEachIndexed { n, c -> ram.write(at + 0x12 + n, c.code - 0x20, 1) }
        ram.write(at + 0x80, type, 1)
        ram.write(at + 0x81, 1, 1)
        ram.write(at + 0x9C, 1000 + i, 4)
        for (s in 0..4) {
            ram.write(at + 0x20 + s, 10 * s, 1)
            ram.write(at + 0x28 + s, s, 1)
            ram.write(at + 0x30 + s, s + 1, 1)
            ram.write(at + 0x38 + 2 * s, points + s, 2)
        }
    }

    /** Sonic's object holds a task, its work points to a record. */
    private fun hold(record: Int) {
        ram.write(0x801E7728.toInt(), 0x80500000.toInt(), 4)
        ram.write(0x80500094.toInt(), if (record == 0) 0 else 0x80600000.toInt(), 4)
        ram.write(0x80600034.toInt(), 0x80700000.toInt(), 4)
        ram.write(0x8070005C.toInt(), record, 4)
    }

    @Test fun readsTheAnimalsItGot() {
        chao(0, "Momo"); chao(1, "Egg", type = 1); chao(2, "All", type = 20); chao(3, "Odd")
        ram.write(record(0) + 0x118, 1 or (1 shl 4) or (1 shl 20), 4)
        ram.write(record(2) + 0x118, 0x1FFFFF, 4)
        ram.write(record(3) + 0x118, 1 shl 21, 4)
        val (momo, egg, all, odd) = reader.read().all.map { it.animals }
        assertEquals(21, momo!!.size)
        assertEquals(listOf("penguin", "cheetah", "phoenix"), momo.filterValues { it }.keys.map { it.name })
        assertTrue(all!!.values.all { it })
        assertNull("an egg has none", egg)
        assertNull("no such animal", odd)
    }

    @Test fun readsNamesAndStats() {
        chao(0, "Momo")
        chao(5, "Bo", type = 11, points = 1200)
        val news = reader.read()
        assertTrue(news.known)
        assertEquals(listOf("Momo", "Bo"), news.all.map { it.name })
        val bo = news.all[1]
        assertEquals(StatValue(1, 0, 1200, 0), bo.stats[ChaoStat.SWIM])
        assertEquals(StatValue(2, 10, 1201, 1), bo.stats[ChaoStat.FLY])
        assertEquals(StatValue(3, 20, 1202, 2), bo.stats[ChaoStat.RUN])
        assertEquals(StatValue(4, 30, 1203, 3), bo.stats[ChaoStat.POWER])
        assertEquals(StatValue(5, 40, 1204, 4), bo.stats[ChaoStat.STAMINA])
        assertEquals("EDCBA", bo.stats.values.joinToString("") { it.letter })
        assertNull(news.held)
    }

    @Test fun animalPartsComeOffAndNothingElseChanges() {
        fun parts(i: Int) = (0 until 8).map { ram.u8(record(i) + 0x11C + it) }
        fun wear(i: Int, vararg animals: Int) = animals.forEachIndexed { n, a -> ram.write(record(i) + 0x11C + n, a, 1) }
        val none = List(8) { 0xFF }
        chao(0, "Momo"); wear(0, 3, 255, 20, 0, 255, 255, 7, 255)
        chao(1, "Bo"); wear(1, 255, 255, 255, 255, 255, 255, 255, 255)
        chao(2, "Lu"); wear(2, 9, 9, 9, 9, 9, 9, 9, 9)
        ram.write(record(0) + 0x118, 0x1234, 4)
        val before = HashMap(ram.ram)
        assertEquals(1, reader.removeParts(reader.read().all[0].id))
        assertEquals(none, parts(0)); assertEquals(List(8) { 9 }, parts(2))
        assertEquals(1, reader.removeParts(""))
        assertEquals(0, reader.removeParts(""))
        for (i in 0..2) assertEquals(none, parts(i))
        val spots = (0..2).flatMap { i -> (0 until 8).map { record(i) + 0x11C + it } }.toSet()
        assertEquals("only the parts", before.filterKeys { it !in spots }, ram.ram.filterKeys { it !in spots })
        // Something else stands there: hands off.
        wear(2, 21)
        assertNull(reader.removeParts(""))
        assertEquals(21, parts(2)[0])
    }

    @Test fun readsTheCardInSlotB() {
        ram.write(p.saveCardChannel, 1, 4)
        chao(0, "A")
        chao(0, "B", card = 1)
        assertEquals(listOf("B"), reader.read().all.map { it.name })
    }

    @Test fun refusesWhatCannotBeAChao() {
        chao(0, "Momo")
        ram.write(record(0) + 0x30, 200, 1)
        assertFalse(reader.read().known)
        chao(0, "Momo", type = 60)
        assertFalse(reader.read().known)
        chao(0, "Momo")
        assertTrue(reader.read().known)
    }

    @Test fun makesAllHungryOrRested() {
        chao(0, "Momo"); chao(3, "", type = 1); chao(5, "Bo")
        for (i in listOf(0, 3, 5)) for ((n, at) in listOf(0x134, 0x136, 0x138, 0x13A, 0x140).withIndex()) ram.write(record(i) + at, 700 + n, 2)
        fun needs(i: Int) = listOf(0x134, 0x136, 0x138, 0x13A, 0x140).map { ram.u16(record(i) + it) }
        assertEquals("the egg does not count", 2, reader.makeHungry())
        assertEquals(listOf(700, 701, 10000, 703, 704), needs(0))
        assertEquals(2, reader.wake())
        assertEquals(listOf(0, 0, 10000, 703, 0), needs(5))
        assertEquals(listOf(700, 701, 702, 703, 704), needs(3))
    }

    @Test fun changesNoNeedsItDoesNotUnderstand() {
        chao(0, "Momo"); chao(1, "Bo")
        ram.write(record(1) + 0x136, 30000, 2)
        val before = HashMap(ram.ram)
        assertNull(reader.makeHungry())
        assertNull(reader.wake())
        assertEquals(before, ram.ram)
    }

    private val module = 0x80C00000.toInt()
    private fun float(at: Int, v: Float) = ram.write(at, v.toRawBits(), 4)

    /** Made-up rules: a child evolves at 1, grows 0.01 with each age, and gets older after 100 ticks. */
    private fun rules() {
        val at = module - 0x972D0 + 0x2A50
        ram.write(p.activeModule, module, 4)
        float(at + 0x48, 1f); float(at + 0x4C, 0.2f); float(at + 0x50, 0.4f); float(at + 0x58, 0.01f)
        ram.write(at + 0xA4, 50, 2); ram.write(at + 0xA6, 3000, 2); ram.write(at + 0x19C, 99, 2)
    }

    @Test fun tellsHowFarAChildIs() {
        chao(0, "Momo")
        assertNull("no rules, no guess", reader.read().all[0].life)
        rules()
        float(record(0) + 0xC0, 0.625f); float(record(0) + 0xA8, -0.5f); float(record(0) + 0xAC, 0.1f); float(record(0) + 0xB0, 0.6f)
        ram.write(record(0) + 0x86, 130, 2); ram.write(record(0) + 0xA4, 7, 4); ram.write(record(0) + 0x138, 2500, 2); ram.write(record(0) + 0x146, 10000, 2)
        ram.write(record(0) + 0x82, 51, 2)
        val life = reader.read().all[0].life!!
        assertEquals(Stages.CHILD, life.stage)
        assertEquals(0.625f, life.progress)
        assertEquals(38, life.left)
        assertEquals(2, life.years)
        assertEquals(13007L, life.ticks)
        assertEquals("Hero Run", life.formName)
        assertEquals(listOf(0.75f, 1f, 1f), listOf(life.belly, life.energy, life.health))
        assertTrue(life.comesBack)
        float(record(0) + 0xC0, Float.NaN)
        assertNull(reader.read().all[0].life)
    }

    @Test fun growsChildrenFasterAndGivesTheRuleBack() {
        // A step that has no rounding.
        fun exact() { rules(); float(module - 0x972D0 + 0x2A50 + 0x58, 1 / 128f) }
        val growth = ChaoGrowth(p, ram, reader)
        growth.times = 20
        assertFalse("not before the rules are there", growth.update())
        exact()
        chao(0, "Momo")
        val before = HashMap(ram.ram)
        assertEquals(128, reader.read().all[0].life!!.left)
        assertTrue(growth.update())
        assertFalse("not twice", growth.update())
        assertEquals(7, reader.read().all[0].life!!.left)
        growth.times = 5
        assertTrue(growth.update())
        assertEquals(26, reader.read().all[0].life!!.left)
        // The game loads its rules anew.
        exact()
        assertTrue(growth.update())
        assertEquals(26, reader.read().all[0].life!!.left)
        growth.times = 1
        assertTrue(growth.update())
        assertEquals(before, ram.ram)
        assertFalse(growth.update())
    }

    @Test fun tellsHowFarAnAdultIs() {
        rules()
        chao(0, "Bo", type = 13); chao(1, "Chaos", type = 20); chao(2, "Egg", type = 1)
        ram.write(record(0) + 0x88, 100, 2); ram.write(record(0) + 0x8A, 30, 2); ram.write(record(0) + 0x8C, 40, 2)
        ram.write(record(0) + 0x82, 0xFFEC, 2)
        val (bo, chaos, egg) = reader.read().all.map { it.life }
        // It loses 13 each time: 27, 14, 1, 0.
        assertEquals(4, bo!!.left)
        assertEquals(100 / 104f, bo.progress)
        assertEquals("Dark Fly" to -20, bo.formName to bo.happiness)
        assertFalse(bo.comesBack)
        assertEquals(Stages.FOREVER to null, chaos!!.stage to chaos.left)
        assertNull(egg)
    }

    @Test fun choosesTheFormAsTheGameDoes() {
        val r = Rules(1f, 0.2f, 0.4f, 0.01f, 50, 3000, 99)
        assertEquals(listOf(0, 3, 6, 9, 12), listOf(r.form(0f, 0.1f, 0f), r.form(0f, -1f, 0f), r.form(0f, 1f, 0f), r.form(-1f, 0f, 0f), r.form(1f, 0f, 0.3f)))
        assertEquals(listOf(1, 2), listOf(r.form(0f, 0f, 0.5f), r.form(0f, 0f, -0.5f)))
    }

    @Test fun measuresTheTimeInTheGardenOnly() {
        rules()
        chao(0, "Here"); chao(1, "Away"); ram.write(record(1) + 0x81, 2, 1)
        val clock = ChaoClock()
        for (i in 0..200) {
            ram.write(record(0) + 0xA4, 0, 4); ram.write(record(0) + 0x86, 0, 2)
            ram.write(record(0) + 0xA4, i, 4)
            clock.update(reader.read(area = 1), i * 30L, walking = i !in 50..60)
        }
        assertEquals(clock.fields / 30, clock.ticks)
        assertEquals(30 * 100 / 3600f, clock.minutes(reader.rules), 0.001f)
        assertEquals(ChaoClock.USUAL, ChaoClock().minutes(reader.rules))
        assertEquals(listOf("a few minutes", "55 min", "1 h", "2 h 50 min", "12 h"), listOf(2f, 58f, 61f, 175f, 720f).map(Life::time))
    }

    @Test fun listsWhatIsLeftForTheChao() {
        fun free(at: Int, n: Int) = repeat(n) { ram.write(at + it * 0x14, -1, 2) }
        val garden = BSS + 0x3E80
        free(garden + 0x6B8, 10); free(garden + 0x0C8, 40); free(garden + 0x3E8, 12); free(garden + 0x4D8, 24)
        assertEquals(emptyList<Item>(), reader.leftovers())
        ram.write(garden + 0x6B8 + 0x14, 3, 2)
        ram.write(garden + 0x0C8, 10, 2); ram.write(garden + 0x0C8 + 0x14, 0, 2) // a heart fruit, and one from the garden's own tree
        ram.write(garden + 0x3E8, 1, 2); ram.write(garden + 0x4D8, 12, 2)
        ram.write(p.stockCount, 1, 4); ram.write(p.stockFirst, 21, 4)
        assertEquals(setOf("crystal:yellow", "animal:rabbit", "fruit:heart fruit", "seed:tasty seed"), reader.leftovers()!!.map { it.toString() }.toSet())
        ram.write(garden + 0x6B8, 99, 2)
        assertNull(reader.leftovers())
    }

    @Test fun findsTheChaoInSonicsHands() {
        chao(0, "Momo")
        chao(1, "Bo")
        hold(record(1))
        assertEquals("Bo", reader.read().let { n -> n.all.first { it.id == n.held }.name })
        assertEquals("the one he feeds", "Momo", reader.read(shown = record(0)).let { n -> n.all.first { it.id == n.held }.name })
        assertTrue(reader.isRecord(record(1)))
        for (no in listOf(0, record(1) + 4, record(0) - 0x800)) assertFalse(reader.isRecord(no))
        // A fruit, or nothing at all.
        hold(0x80123456.toInt())
        assertNull(reader.read().held)
        hold(0)
        assertNull(reader.read().held)
        ram.write(0x801E7728.toInt(), 7, 4)
        assertNull(reader.read().held)
    }

    @Test fun turnsToTheChaoSonicPicksUpAndBackByHand() {
        chao(0, "Egg", type = 1)
        chao(1, "Momo")
        chao(2, "Bo")
        val focus = ChaoFocus()
        focus.update(reader.read())
        assertEquals(2 to "Momo", focus.count to focus.current!!.name)
        hold(record(2))
        focus.update(reader.read())
        assertEquals("Bo", focus.current!!.name)
        assertTrue(focus.holding)
        // Turning away stays, though Sonic still holds the other one.
        focus.turn(1)
        focus.update(reader.read())
        assertEquals("Momo", focus.current!!.name)
        hold(0)
        focus.update(reader.read())
        assertEquals("Momo", focus.current!!.name)
        focus.turn(-1)
        assertEquals("Bo", focus.current!!.name)
    }

    @Test fun countsWhatAVisitAdded() {
        chao(0, "Momo", points = 100)
        val focus = ChaoFocus()
        focus.update(reader.read())
        assertEquals(0, focus.gained(ChaoStat.SWIM))
        ram.write(record(0) + 0x38, 117, 2)
        focus.update(reader.read())
        assertEquals(17, focus.gained(ChaoStat.SWIM))
        assertEquals(0, focus.gained(ChaoStat.RUN))
        // It says goodbye, and nothing is left to show.
        ram.write(record(0) + 0x80, 0, 1)
        focus.update(reader.read())
        assertNull(focus.current)
        focus.turn(1)
    }

    @Test fun givesAChaoANewName() {
        chao(0, "Momo")
        chao(1, "Abcdefg")
        val (momo, other) = reader.read().all
        val untouched = ram.ram.toMap()
        assertTrue(reader.rename(other.id, "Bo 2"))
        assertEquals(listOf("Momo", "Bo 2"), reader.read().all.map { it.name })
        // Nothing but the seven letters changed.
        assertEquals((0..6).map { record(1) + 0x12 + it }.toSet(), ram.ram.filter { (at, v) -> (untouched[at] ?: 0) != v }.keys)
        assertTrue(reader.rename(momo.id, "Sapphir"))
        assertEquals("Sapphir", reader.read().all[0].name)
    }

    @Test fun refusesABadNameOrAChaoThatLeft() {
        chao(0, "Momo")
        val momo = reader.read().all[0]
        for (bad in listOf("", "   ", "Eightlet", "\u00C9t\u00E9")) assertFalse(bad, reader.rename(momo.id, bad))
        // Another chao has its place now.
        ram.write(record(0) + 0x9C, 77, 4)
        assertFalse(reader.rename(momo.id, "Bo"))
        ram.write(record(0) + 0x80, 0, 1)
        assertFalse(reader.rename(momo.id, "Bo"))
        assertEquals('M'.code - 0x20, ram.u8(record(0) + 0x12))
    }

    @Test fun knowsTheGamesLetters() {
        assertEquals("Chao 1!", ChaoReader.name("Chao 1!".map { if (it == ' ') 0x5F else it.code - 0x20 }))
        assertEquals("\u00C9t\u00E9", ChaoReader.name(listOf(0xC9 - 0x60, 't'.code - 0x20, 0xE9 - 0x60)))
        assertEquals("\u30C1\u30E3\u30AA", ChaoReader.name("\u30C1\u30E3\u30AA".map { c ->
            val b = c.toString().toByteArray(java.nio.charset.Charset.forName("Shift_JIS"))
            val jis = (b[0].toInt() and 0xFF shl 8) or (b[1].toInt() and 0xFF)
            if (jis < 0x837F) jis - 0x82A0 else jis - 0x82A1
        }))
        assertEquals("", ChaoReader.name(listOf(0, 0x21, 0x22)))
        assertEquals("A?", ChaoReader.name(listOf(0x21, 0xFF, 0)))
    }
}

class SlotChangeTest {
    private fun slot(serial: Int, banked: Boolean = false) = Slot(Item(ItemType.ANIMAL, "rabbit"), banked, false, serial)

    @Test fun tellsADropFromADeathAndACheckpoint() {
        val two = listOf(slot(1), slot(2))
        SlotChange(two, two + slot(3)).let { assertEquals(setOf(2), it.landed); assertEquals(emptySet<Int>(), it.bumped); assertEquals(emptyList<Int>(), it.lost) }
        // The same kind of item in the same place is still a new drop.
        SlotChange(two, listOf(slot(1), slot(3))).let { assertEquals(setOf(1), it.landed); assertEquals(setOf(1), it.bumped); assertEquals(emptyList<Int>(), it.lost) }
        SlotChange(two, listOf(slot(1, true), slot(2, true))).let { assertEquals(setOf(0, 1), it.secured); assertEquals(emptySet<Int>(), it.landed) }
        // Death: the first was safe, the second was not, and the third had replaced a safe one that comes back.
        SlotChange(listOf(slot(1, true), slot(5), slot(6)), listOf(slot(1, true), slot(7, true))).let {
            assertEquals(listOf(1, 2), it.lost); assertEquals(emptySet<Int>(), it.landed); assertEquals(emptySet<Int>(), it.secured)
        }
    }
}
