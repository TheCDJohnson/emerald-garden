package app.emeraldgarden

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What the core for the Sonic Advance games has to know about one of them. In contrast to the Genesis, which keeps everything
 * the app looks at in fixed places, gba/advance.c gathers it for the app, so these numbers go to the core and nowhere else.
 */
class AdvanceGame(o: JSONObject) {
    /** Bytes in the game file. */
    val size = o.getInt("size")
    /** One "name=value" in each line, in hexadecimal. A name can come more than once. */
    val lines: ByteArray = o.getJSONObject("numbers").let { all ->
        all.keys().asSequence().flatMap { name ->
            when (val v = all.get(name)) { is JSONArray -> (0 until v.length()).map { "$name=${v.getString(it)}" }; else -> listOf("$name=$v") }
        }.joinToString("\n").toByteArray()
    }

    companion object {
        /** As much of the file as tells what it is. */
        const val HEADER = 0xC0
        private const val MOST = 32L shl 20

        /** Whether a Game Boy Advance game starts like this. The last bytes of its header are a sum of the others. */
        fun isOne(start: ByteArray) = start.size >= HEADER && start[0xB2] == 0x96.toByte() &&
            start[0xBD] == (-(0x19 + (0xA0..0xBC).sumOf { start[it].toInt() })).toByte()

        /** The game in [file], for example "GBA ASOE-00" with its code and revision. Keeps only the header, because these games are large. */
        fun read(file: File): Rom {
            val head = file.inputStream().use { input -> ByteArray(HEADER).also { b -> var n = 0; while (n < HEADER) { val more = input.read(b, n, HEADER - n); if (more < 0) break; n += more } } }
            require(isOne(head) && file.length() <= MOST) { "That file is not a Game Boy Advance game." }
            return header(head, file)
        }

        /** The same, from the start of a file alone. */
        fun header(head: ByteArray, file: File? = null): Rom {
            fun text(at: Int, n: Int) = String(head, at, n, Charsets.US_ASCII).trim { it <= ' ' || it > '~' }
            return Rom(head, "GBA %s-%02X".format(text(0xAC, 4), head[0xBC].toInt() and 0xFF), text(0xA0, 12), file)
        }
    }
}
