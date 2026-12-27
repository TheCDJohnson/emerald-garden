package app.emeraldgarden

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** The user's own game file. */
class Rom(val bytes: ByteArray) {
    val title: String = text(0x150, 48).ifEmpty { text(0x120, 48) }
    /** Serial and revision, for example "GM 00001051-01". */
    val version: String = text(0x180, 14)
    val sha1: String by lazy { MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) } }

    /** The game plugged into this one, as in a file of Sonic & Knuckles with another cartridge on top. The console sees it from two megabytes on. */
    fun lockedOn(): Rom? = if (bytes.size > LOCK_ON) bytes.copyOfRange(LOCK_ON, bytes.size).takeIf(::isGenesis)?.let(::Rom) else null

    private fun text(at: Int, n: Int) = String(bytes, at, n, Charsets.US_ASCII).replace(Regex("[^!-~]+"), " ").trim()

    companion object {
        private const val MAX = 8 * 1024 * 1024
        private const val LOCK_ON = 2 * 1024 * 1024

        /** Reads a plain Genesis ROM, or the first one inside a ZIP. Throws [IllegalArgumentException] with a reason. */
        fun read(input: InputStream): Rom {
            val data = input.limited()
            if (data.size > 4 && data[0] == 'P'.code.toByte() && data[1] == 'K'.code.toByte()) {
                ZipInputStream(data.inputStream()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) continue
                        val inner = zip.limited()
                        if (isGenesis(inner)) return Rom(inner)
                    }
                }
                throw IllegalArgumentException("There is no Genesis game in that ZIP.")
            }
            require(!data.starts(0, 0x37, 0x7A, 0xBC, 0xAF) && !data.starts(0, 0x52, 0x61, 0x72, 0x21)) { "That file is packed as 7z or RAR. Unpack it first, or pack it as a ZIP." }
            require(isGenesis(data) || !data.starts(8, 0xAA, 0xBB)) { "That file is an .smd copy, which has its bytes in another order. The app needs .md, .gen or .bin." }
            require(isGenesis(data)) { "That file is not a plain Genesis game (.md, .gen or .bin)." }
            return Rom(data)
        }

        private fun ByteArray.starts(at: Int, vararg bytes: Int) = size >= at + bytes.size && bytes.indices.all { this[at + it] == bytes[it].toByte() }
        private fun isGenesis(b: ByteArray) =
            b.size > 0x200 && String(b, 0x100, 16, Charsets.US_ASCII).contains("SEGA")

        private fun InputStream.limited(): ByteArray {
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(65536)
            while (true) {
                val n = read(chunk)
                if (n < 0) return out.toByteArray()
                out.write(chunk, 0, n)
                require(out.size() <= MAX) { "That file is too big to be a Genesis game." }
            }
        }
    }
}
