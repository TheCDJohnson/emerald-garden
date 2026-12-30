package app.emeraldgarden

import org.json.JSONArray
import org.json.JSONObject

/**
 * What a Genesis game needs for a 16:9 picture. The core draws the level at both sides (genesis/wide.c), and a few small
 * changes make the game put its enemies and rings there too. They go into a copy of the game, never into the user's file. A CD game has its changes in [DiscChanges].
 */
class WidePicture(json: JSONObject) {
    /** The numbers of wide_config in genesis/wide.h, in its order. */
    val numbers: IntArray = json.getJSONObject("memory").let { m ->
        fun zones(name: String) = json.optJSONArray(name)?.texts().orEmpty().fold(0) { bits, zone -> bits or (1 shl zone.removePrefix("0x").toInt(16)) }
        IntArray(ORDER.size) { m.getString(ORDER[it]).hexNumber() } + zones("backgroundFollowsIn") + m.optString("rowMask").ifEmpty { "0" }.hexNumber() + m.optInt("bigChunks", if (m.optBoolean("bigChunks")) 1 else 0) + zones("backgroundMirroredIn") + m.optString("rings").ifEmpty { "0" }.hexNumber() +
            listOf("act", "rightOf", "above").map { json.optJSONObject("hidden")?.getString(it)?.hexNumber() ?: 0 }
    }
    private val size = json.optString("gameSize").ifEmpty { "0" }.hexNumber()
    /** Unused space in the game for new code, as its start and end. Without it, new code goes after the end of the game. */
    private val space = json.optJSONObject("space")?.let { it.getString("start").hexNumber() until it.getString("end").hexNumber() }
    /** The part of the game to look in. Some hold another game with the same code. */
    private val search = json.optJSONObject("search").let { (it?.getString("start")?.hexNumber() ?: START) to (it?.getString("end")?.hexNumber() ?: size) }
    private val patches = json.optJSONArray("patches")?.let { a -> (0 until a.length()).map { Patch(a.getJSONObject(it)) } }.orEmpty()

    /** Looks for [find] and puts [put] there, or a call to [code] that fills [length] bytes. [then] goes a few bytes further on. */
    private class Patch(o: JSONObject) {
        val name: String = o.getString("name")
        /** Not about the picture, so the game needs it in 4:3 too. */
        val always = o.optBoolean("always")
        val find = BytePattern(o.getString("find"))
        val offset = o.optInt("offset")
        val times = o.optInt("times", 1)
        val put = o.optString("put").hex()
        val code = o.optString("code").hex()
        val length = o.optInt("length")
        val then = o.optString("then").hex()
        val thenOffset = o.optInt("thenOffset")
    }

    /** True when the game needs a changed copy in 4:3 too. */
    val alwaysChanges = patches.any { it.always }

    /** A changed copy of [rom], for 16:9 or with only what it always needs. Throws [IllegalArgumentException] with a reason when this is not quite the game the profile knows. */
    fun apply(rom: ByteArray, wide: Boolean = true): ByteArray {
        require(rom.size == size) { "the game file has ${rom.size} bytes, not $size" }
        // New code goes after the end of the game. The console sees sizes in powers of two.
        val out = rom.copyOf(if (space == null) size * 2 else size)
        if (space != null) require(space.all { rom[it] == (-1).toByte() }) { "the space for new code is in use" }
        var free = space?.first ?: size
        var from = search.first
        for (p in patches) if (wide || p.always) repeat(p.times) {
            val found = p.find.find(rom, from, search.second)
            requireNotNull(found) { "no place for \"${p.name}\"" }
            from = found + p.find.size
            p.then.copyInto(out, found + p.thenOffset)
            if (p.code.isEmpty()) p.put.copyInto(out, found + p.offset)
            else {
                p.code.copyInto(out, free)
                val call = "4EB9%08X".format(free).hex() + "4E71".repeat((p.length - 6) / 2).hex()
                call.copyInto(out, found + p.offset)
                free += p.code.size
                if (space != null) check(free <= space.last + 1) { "the new code is too long" }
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

    companion object {
        /** How many [numbers] there are. */
        const val NUMBERS = 18
        private const val START = 0x200
        private val ORDER = listOf("gameMode", "levelMode", "zone", "cameraX", "cameraY", "backgroundX", "backgroundY", "background2X", "layout", "blocks")
        private fun String.hexNumber() = removePrefix("0x").toInt(16)
        private fun JSONArray.texts() = (0 until length()).map(::getString)
        private fun String.hex() = filter { it != ' ' }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}
