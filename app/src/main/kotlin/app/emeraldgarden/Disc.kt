package app.emeraldgarden

import java.io.InputStream
import java.util.zip.Inflater

/** Looks into a GameCube disc file, only as far as the game's id at its start. The formats are those Dolphin reads. */
object Disc {
    /** Why this file is not the disc with [wanted] as its id, in words for the player, or null when it is. */
    fun problem(input: InputStream, name: String, wanted: String): String? {
        val head = input.read(0x8006)
        val id = when {
            head.starts("PK\u0003\u0004") || head.starts("7z\u00BC\u00AF") || head.starts("Rar!") -> return "\"$name\" is packed. Unpack it first, and choose the disc file inside."
            head.starts("RVZ\u0001") || head.starts("WIA\u0001") -> head.id(0x58)
            head.starts("CISO") -> head.id(0x8000)
            head.starts("\u0001\u00C0\u000B\u00B1") -> gcz(head, input)
            head.starts("\u00C2\u0033\u009F\u003D", 0x1C) -> head.id(0)
            else -> null
        }
        return when {
            id == null -> "\"$name\" is not a GameCube disc. Look for a file that ends in .iso, .gcm, .rvz, .gcz or .ciso."
            id == wanted -> null
            id.take(3) == wanted.take(3) -> "This is SA2B, but from another region ($id). The app needs the USA version ($wanted)."
            else -> "This is another game ($id). The app needs Sonic Adventure 2: Battle, the USA version for the GameCube ($wanted)."
        }
    }

    /** Dolphin's older format: a header, where each block is, a sum of each, and the blocks, the first of them with the id. */
    private fun gcz(head: ByteArray, input: InputStream): String? {
        fun number(at: Int, size: Int) = (0 until size).fold(0L) { n, i -> n or ((head[at + i].toLong() and 0xFF) shl (8 * i)) }
        if (head.size < 40) return null
        val at = number(32, 8)
        // The first block comes first, right after the lists. They take a few MB at most.
        val start = 32 + number(28, 4) * 12 + (at and Long.MAX_VALUE)
        if (start > 64 shl 20) return null
        val block = if (start + BLOCK <= head.size) head.copyOfRange(start.toInt(), start.toInt() + BLOCK) else {
            val rest = start - head.size
            if (rest >= 0) { input.jump(rest); input.read(BLOCK) } else head.copyOfRange(start.toInt(), head.size) + input.read(BLOCK)
        }
        if (at < 0) return block.id(0)
        val out = ByteArray(6)
        val inflater = Inflater()
        return try { inflater.setInput(block); if (inflater.inflate(out) == 6) out.id(0) else null } catch (_: java.util.zip.DataFormatException) { null } finally { inflater.end() }
    }

    private const val BLOCK = 16384
    private fun ByteArray.starts(text: String, at: Int = 0) = size >= at + text.length && text.indices.all { this[at + it] == text[it].code.toByte() }
    private fun ByteArray.id(at: Int) = if (size < at + 6) null else String(this, at, 6, Charsets.US_ASCII).takeIf { t -> t.all { it in 'A'..'Z' || it in '0'..'9' } }

    /** Up to [most] bytes. */
    private fun InputStream.read(most: Int): ByteArray {
        val out = ByteArray(most)
        var n = 0
        while (n < most) { val more = read(out, n, most - n); if (more < 0) break; n += more }
        return out.copyOf(n)
    }

    private fun InputStream.jump(count: Long) {
        var left = count
        while (left > 0) { val n = skip(left); if (n > 0) left -= n else if (read() < 0) return else left-- }
    }
}
