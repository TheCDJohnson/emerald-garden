package app.emeraldgarden

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.File

class RomTest {
    private val places = JSONObject(File("../profiles/sonic2-genesis-rev01.json").readText()).getJSONObject("emulatorCodes").getJSONArray("places")
        .let { a -> (0 until a.length()).map { a.getString(it).removePrefix("0x").toInt(16) } }
    private fun game(vararg at: Pair<Int, Int>) = ByteArray(0x100000).also { b -> at.forEach { (i, v) -> b[i] = v.toByte() } }

    @Test fun codesForAnotherEmulatorBecomeBranches() {
        assertEquals(23, places.toSet().size)
        val (codes, branches) = listOf(0xA6 to 0x66, 0xF7 to 0x67, 0xF4 to 0x64).let { k ->
            game(*places.mapIndexed { n, at -> at to k[n % 3].first }.toTypedArray()) to game(*places.mapIndexed { n, at -> at to k[n % 3].second }.toTypedArray())
        }
        val before = codes.copyOf()
        assertArrayEquals(branches, Rom(codes).withoutCodes(places).bytes)
        assertArrayEquals("the user's own bytes stay", before, codes)
    }

    @Test fun otherGamesStayAsTheyAre() {
        val normal = Rom(game(*places.map { it to 0x66 }.toTypedArray()))
        assertSame(normal, normal.withoutCodes(places))
        val one = Rom(game(places[0] to 0xF4))
        assertSame("only some of them", one, one.withoutCodes(places))
        assertSame(one, one.withoutCodes(emptyList()))
        val short = Rom(ByteArray(0x400))
        assertSame(short, short.withoutCodes(places))
    }
}
