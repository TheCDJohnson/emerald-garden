package app.emeraldgarden

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** The user's own game file. Of a CD it has only the start, with [disc] and [name] in place of what a cartridge says itself. */
class Rom(val bytes: ByteArray, disc: String? = null, name: String? = null) {
    val title: String = name ?: text(0x150, 48).ifEmpty { text(0x120, 48) }
    /** Serial and revision, for example "GM 00001051-01". */
    val version: String = disc ?: text(0x180, 14)
    val sha1: String by lazy { MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) } }

    /**
     * This game with branches in place of codes for another emulator at [places], or itself when it has none there. Sega sold
     * copies that only its own emulator could run: each of these branches starts with A or F there in place of 6.
     */
    fun withoutCodes(places: List<Int>): Rom {
        if (places.isEmpty() || !places.all { it < bytes.size && bytes[it].toInt() and 0xFF in CODES }) return this
        return Rom(bytes.copyOf().also { out -> for (at in places) out[at] = (0x60 or (out[at].toInt() and 0x0F)).toByte() })
    }

    /** The game plugged into this one, as in a file of Sonic & Knuckles with another cartridge on top. The console sees it from two megabytes on. */
    fun lockedOn(): Rom? = if (bytes.size > LOCK_ON) bytes.copyOfRange(LOCK_ON, bytes.size).takeIf(::isGenesis)?.let(::Rom) else null

    /**
     * The games in this file. A copy of Sonic & Knuckles with another cartridge on top holds more than one, and the one from
     * the Virtual Console holds them all. Sonic 3 & Knuckles has everything the two cartridges have.
     */
    fun games(): List<Rom> {
        val top = lockedOn()
        if (!version.startsWith(LOCK_ON_CARTRIDGE) || top == null) return listOf(this)
        val base = part(0, LOCK_ON)
        if (!top.version.startsWith(SONIC_3) || bytes.size < 2 * LOCK_ON) {
            // Knuckles in Sonic 2 needs one more part, which the console takes from the first cartridge.
            val whole = top.version.startsWith(SONIC_2) && bytes.size >= LOCK_ON + SONIC_2_SIZE + KNUCKLES_SIZE
            return listOfNotNull(Rom(top.bytes.copyOf(minOf(top.bytes.size, if (top.version.startsWith(SONIC_2)) SONIC_2_SIZE else top.bytes.size))), base,
                if (whole) part(0, LOCK_ON + SONIC_2_SIZE + KNUCKLES_SIZE) else null)
        }
        val three = part(0, 2 * LOCK_ON)
        val rest = bytes.copyOfRange(2 * LOCK_ON, bytes.size)
        if (!isGenesis(rest) || !Rom(rest).version.startsWith(SONIC_2) || rest.size < SONIC_2_SIZE) return listOf(three)
        return listOf(three, Rom(rest.copyOf(SONIC_2_SIZE))) + if (rest.size >= SONIC_2_SIZE + KNUCKLES_SIZE) listOf(Rom(base.bytes + rest.copyOf(SONIC_2_SIZE + KNUCKLES_SIZE))) else emptyList()
    }

    /** This game with [other] on top, as when the cartridge is plugged in. */
    fun with(other: Rom) = Rom(bytes + other.bytes)
    /** Whether [other] on top of this makes Sonic 3 & Knuckles. */
    fun takes(other: Rom) = version.startsWith(LOCK_ON_CARTRIDGE) && bytes.size == LOCK_ON && other.version.startsWith(SONIC_3) && other.bytes.size == LOCK_ON
    private fun part(from: Int, to: Int) = Rom(bytes.copyOfRange(from, to))

    private fun text(at: Int, n: Int) = String(bytes, at, n, Charsets.US_ASCII).replace(Regex("[^!-~]+"), " ").trim()

    companion object {
        private const val MAX = 8 * 1024 * 1024
        private val CODES = listOf(0xA4, 0xA6, 0xA7, 0xF4, 0xF6, 0xF7)
        private const val LOCK_ON = 2 * 1024 * 1024
        private const val SONIC_2_SIZE = 1024 * 1024
        private const val KNUCKLES_SIZE = 256 * 1024
        private const val LOCK_ON_CARTRIDGE = "GM MK-1563"
        private const val SONIC_3 = "GM MK-1079"
        private const val SONIC_2 = "GM 00001051"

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
                require(out.size() <= MAX) { "That file is too big to be a Genesis game. A Sega CD game has to be a .chd file." }
            }
        }
    }
}
