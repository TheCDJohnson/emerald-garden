package app.emeraldgarden

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Against a stand-in for the game's list. Its actions, numbers and words are made up. */
class ActionPromptTest {
    private val p = GardenProfile(File("../profiles/sa2b-gamecube-usa.json").readText())
    private val a = p.prompt
    private val ram = Bytes()
    private val log = ArrayList<String>()
    private val prompt = ActionPrompt(p, ram, log::add)
    private val player = 0x80A00000.toInt()
    private val bank = 0x80B00000.toInt()

    init {
        // Each part of the list has one or two actions and then its end.
        for (i in 0 until a.length) entry(i, -1, 0)
        entry(0, 19, 1); entry(1, 20, 2)
        for (start in a.own.values) entry(start, 60, 3)
        ram.write(a.words, bank, 4)
        say(1, "\u0007Pick  up"); say(2, "Put"); say(3, "Spin")
        ram.write(a.shown, 1, 1); ram.write(p.record.player, player, 4)
        ram.write(a.button, 0x200, 4)
        can(19)
    }

    private fun entry(i: Int, action: Int, word: Int) { ram.write(a.list + i * 8, action, 4); ram.write(a.list + i * 8 + 4, word, 4) }
    private fun say(n: Int, text: String) { ram.write(bank + n * 4, n * 0x100, 4); (text + '\u0000').forEachIndexed { i, c -> ram.write(bank + n * 0x100 + i, c.code, 1) } }
    private fun can(vararg actions: Int) { actions.forEachIndexed { i, it -> ram.write(player + a.actions + i, it, 1) }; ram.write(player + a.count, actions.size, 1) }
    private fun word(ours: Boolean = true): String? { prompt.onField(ours); return prompt.word }
    /** What the game itself would find for an action everyone has. */
    private fun games() = (0 until a.length).takeWhile { ram.i32(a.list + it * 8) != -1 }.size

    @Test fun theAppShowsItAndTheGameDoesNot() {
        assertEquals("Pick up", word()); assertEquals("the game finds nothing", 0, games())
        for (start in a.own.values) assertEquals(-1, ram.i32(a.list + start * 8))
        can(20, 19); assertEquals("Put", word())
        ram.write(player + a.selected, 19, 1); assertEquals("the one picked with Y", "Pick up", word())
        assertNull(word(false)); assertEquals("as it was", 2, games()); assertEquals(19, ram.i32(a.list))
        assertEquals("Pick up", word())
        assertEquals(emptyList<String>(), log)
    }

    @Test fun ownMoves() {
        can(60)
        for ((number, _) in a.own) { ram.write(player + a.character, number, 1); assertEquals("Spin", word()) }
        ram.write(player + a.character, 9, 1); repeat(9) { word() }; assertNull(word())
    }

    @Test fun showsNothingWhenTheGameWouldNot() {
        val gone = { repeat(9) { word() }; assertNull(word()) }
        assertEquals("Pick up", word())
        can(); assertEquals("one empty look means nothing", "Pick up", word()); gone()
        can(19); assertEquals("Pick up", word()); ram.write(a.pad, 0x200, 4); gone()
        ram.write(a.pad, 0x100, 4); assertEquals("Pick up", word()); ram.write(a.covered, 1, 1); gone()
        ram.write(a.covered, 0, 1); ram.write(a.shown, 0, 1); gone()
    }

    @Test fun changesNothingWhenItIsNotTheList() {
        entry(5, 0x3F800000, 1)
        repeat(3) { assertNull(word()) }
        assertEquals("the game still shows its own", 2, games())
        assertEquals(1, log.size)
    }
}
