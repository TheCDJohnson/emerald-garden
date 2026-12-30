package app.emeraldgarden

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.SequenceInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The user's own game file. Of a CD or a Game Boy Advance game it has only the start, with [disc] and [name] in place of what a
 * Genesis cartridge says itself, and [whole] is where the rest is.
 */
class Rom(val bytes: ByteArray, disc: String? = null, name: String? = null, private val whole: File? = null) {
    val title: String = name ?: text(0x150, 48).ifEmpty { text(0x120, 48) }
    /** Serial and revision, for example "GM 00001051-01". */
    val version: String = disc ?: text(0x180, 14)
    val sha1: String by lazy {
        val sum = MessageDigest.getInstance("SHA-1")
        if (whole == null) sum.update(bytes) else whole.inputStream().use { input -> val part = ByteArray(1 shl 16); while (true) { val n = input.read(part); if (n < 0) break; sum.update(part, 0, n) } }
        sum.digest().joinToString("") { "%02x".format(it) }
    }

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
            val start = input.start(4)
            if (isZip(start)) return requireNotNull(unzip(start.inputStream() + input) { _, inner -> genesis(inner) }) { "There is no Genesis game in that ZIP." }
            val data = (start.inputStream() + input).limited()
            require(!data.starts(0, 0x37, 0x7A, 0xBC, 0xAF) && !data.starts(0, 0x52, 0x61, 0x72, 0x21)) { "That file is packed as 7z or RAR. Unpack it first, or pack it as a ZIP." }
            require(isGenesis(data) || !data.starts(8, 0xAA, 0xBB)) { "That file is an .smd copy, which has its bytes in another order. The app needs .md, .gen or .bin." }
            require(isGenesis(data)) { "That file is not a game the app knows. It needs a plain copy, as .md, .gen, .bin or .gba, or a Sonic CD disc as .chd." }
            return Rom(data)
        }

        fun isZip(start: ByteArray) = start.starts(0, 'P'.code, 'K'.code)
        /** The Genesis game in [input], or null when it is something else. */
        fun genesis(input: InputStream): Rom? {
            val data = ByteArrayOutputStream()
            val part = ByteArray(65536)
            while (data.size() <= MAX) { val n = input.read(part); if (n < 0) return data.toByteArray().takeIf(::isGenesis)?.let(::Rom); data.write(part, 0, n) }
            return null
        }
        /** Gives each file in the ZIP that [input] holds to [use], with its first bytes, until one gives something back. */
        fun <T : Any> unzip(input: InputStream, use: (ByteArray, InputStream) -> T?): T? {
            val zip = ZipInputStream(input)
            // Reading two streams as one closes each at its end, and there is more in the ZIP.
            val open = object : FilterInputStream(zip) { override fun close() = Unit }
            while (true) {
                val entry = zip.nextEntry ?: return null
                if (entry.isDirectory) continue
                val start = zip.start(AdvanceGame.HEADER)
                use(start, start.inputStream() + open)?.let { return it }
            }
        }
        /** Up to [most] bytes. */
        fun InputStream.start(most: Int): ByteArray {
            val out = ByteArray(most)
            var n = 0
            while (n < most) { val more = read(out, n, most - n); if (more < 0) break; n += more }
            return out.copyOf(n)
        }
        operator fun InputStream.plus(rest: InputStream): InputStream = SequenceInputStream(this, rest)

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
