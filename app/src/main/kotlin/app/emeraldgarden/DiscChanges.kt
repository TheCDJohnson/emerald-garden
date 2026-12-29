package app.emeraldgarden

import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** What the core changes in the files of a CD game while it reads them, and the code it adds. The disc itself stays as it is. */
class DiscChanges(json: JSONObject) {
    private class Code(val at: Int, val code: ByteArray)
    private class Patch(val always: Boolean, val find: List<Int?>, val offset: Int, val put: ByteArray)

    private val code = json.getJSONArray("code").let { a -> (0 until a.length()).map { i ->
        a.getJSONObject(i).let { Code(it.getString("at").removePrefix("0x").toInt(16), it.getString("code").hex()) }
    } }
    private val patches = json.getJSONArray("patches").let { a -> (0 until a.length()).map { i ->
        a.getJSONObject(i).let { o ->
            Patch(o.optBoolean("always"), o.getString("find").filter { it != ' ' }.chunked(2).map { if (it == "??") null else it.toInt(16) }, o.getInt("offset"), o.getString("put").hex())
        }
    } }

    /** All of it, for 16:9 or with only what the game always needs, in the form genesis/drive.h describes. */
    fun list(wide: Boolean): ByteArray = ByteArrayOutputStream().apply {
        fun number(n: Int) { write(n shr 8); write(n) }
        for (c in code) { number(0); number(c.at); number(c.code.size); write(c.code) }
        for (p in patches) if (wide || p.always) {
            number(p.find.size); number(p.offset); number(p.put.size)
            for (b in p.find) write(b ?: 0)
            for (b in p.find) write(if (b == null) 0 else 0xFF)
            write(p.put)
        }
    }.toByteArray()

    private fun String.hex() = filter { it != ' ' }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
