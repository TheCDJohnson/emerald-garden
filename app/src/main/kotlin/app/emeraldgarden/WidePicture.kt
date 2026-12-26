package app.emeraldgarden

import org.json.JSONArray
import org.json.JSONObject

/**
 * What a Genesis game needs for a 16:9 picture. The core draws the level at both sides (genesis/wide.c), and a few small
 * changes make the game put its enemies and rings there too. They go into a copy of the game, never into the user's file.
 */
class WidePicture(json: JSONObject) {
    /** The numbers of wide_config in genesis/wide.h, in its order. */
    val numbers: IntArray = json.getJSONObject("memory").let { m ->
        val zones = json.getJSONArray("backgroundFollowsIn").texts().fold(0) { bits, zone -> bits or (1 shl zone.removePrefix("0x").toInt(16)) }
        IntArray(ORDER.size) { m.getString(ORDER[it]).removePrefix("0x").toInt(16) } + zones
    }
    private val size = json.getString("gameSize").removePrefix("0x").toInt(16)
    private val patches = json.getJSONArray("patches").let { a -> (0 until a.length()).map { Patch(a.getJSONObject(it)) } }

    /** Finds [find], where -1 fits any byte, and puts [put] there, or a call to [code] that fills [length] bytes. */
    private class Patch(o: JSONObject) {
        val name: String = o.getString("name")
        val find = o.getString("find").filter { it != ' ' }.chunked(2).map { if (it == "??") -1 else it.toInt(16) }
        val offset = o.optInt("offset")
        val times = o.optInt("times", 1)
        val put = o.optString("put").hex()
        val code = o.optString("code").hex()
        val length = o.optInt("length")
    }

    /** A changed copy of [rom]. Throws [IllegalArgumentException] with a reason when this is not quite the game the profile knows. */
    fun apply(rom: ByteArray): ByteArray {
        require(rom.size == size) { "the game file has ${rom.size} bytes, not $size" }
        // New code goes after the end of the game. The console sees sizes in powers of two.
        val out = rom.copyOf(size * 2)
        var free = size
        var from = START
        for (p in patches) repeat(p.times) {
            val found = (from..size - p.find.size).firstOrNull { at -> p.find.indices.all { p.find[it] < 0 || p.find[it] == rom[at + it].toInt() and 0xFF } }
            requireNotNull(found) { "no place for \"${p.name}\"" }
            from = found + p.find.size
            if (p.code.isEmpty()) p.put.copyInto(out, found + p.offset)
            else {
                p.code.copyInto(out, free)
                val call = "4EB9%08X".format(free).hex() + "4E71".repeat((p.length - 6) / 2).hex()
                call.copyInto(out, found + p.offset)
                free += p.code.size
            }
        }
        // The game checks its own sum when it starts, from the end of the header to the last address in it.
        val last = (0 until 4).fold(0) { n, i -> n shl 8 or (rom[0x1A4 + i].toInt() and 0xFF) }
        require(last < size) { "the header has the wrong end" }
        var sum = 0
        for (at in START..last step 2) sum += (out[at].toInt() and 0xFF shl 8) + (out[at + 1].toInt() and 0xFF)
        out[0x18E] = (sum shr 8).toByte()
        out[0x18F] = sum.toByte()
        return out
    }

    private companion object {
        const val START = 0x200
        val ORDER = listOf("gameMode", "levelMode", "zone", "cameraX", "cameraY", "backgroundX", "backgroundY", "background2X", "layout", "blocks")
        fun JSONArray.texts() = (0 until length()).map(::getString)
        fun String.hex() = filter { it != ' ' }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}
