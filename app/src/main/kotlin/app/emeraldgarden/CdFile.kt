package app.emeraldgarden

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/** Looks into a CD in a .chd file, only as far as the list of its tracks. The format is that of MAME's chdman, version 5. */
object CdFile {
    private const val MAGIC = "MComprHD"
    private const val HEADER = 124
    private const val MOST = 200
    private val TRACK = Regex("TRACK:(\\d+) TYPE:(\\S+) .*?FRAMES:(\\d+)")

    fun isOne(start: ByteArray) = start.size >= MAGIC.length && String(start, 0, MAGIC.length, Charsets.US_ASCII) == MAGIC

    /**
     * The disc in [file]. Its version is "CD", the number of tracks and the length of the first one, for example
     * "CD 35-59261". Throws [IllegalArgumentException] with a reason.
     */
    fun read(file: File): Rom = RandomAccessFile(file, "r").use { f ->
        val broken = "That .chd file is damaged or not complete."
        require(f.length() >= HEADER) { broken }
        val head = ByteArray(HEADER).also(f::readFully)
        val b = ByteBuffer.wrap(head)
        require(isOne(head)) { broken }
        require(b.getInt(12) == 5) { "That .chd file is in an old format. Make it again with a newer chdman." }
        val tracks = ArrayList<String>()
        var at = b.getLong(48)
        var entries = 0
        while (at != 0L && entries++ < MOST) {
            require(at in HEADER..f.length() - 16) { broken }
            f.seek(at)
            val entry = ByteBuffer.wrap(ByteArray(16).also(f::readFully))
            val size = entry.getInt(4) and 0xFFFFFF
            val next = entry.getLong(8)
            if (entry.getInt(0) ushr 8 == 0x434854 && size < 1000) {  // CHT2, or CHTR in older ones
                require(at + 16 + size <= f.length()) { broken }
                tracks += String(ByteArray(size).also(f::readFully), Charsets.US_ASCII).trim('\u0000')
            }
            at = next
        }
        val first = tracks.firstNotNullOfOrNull { t -> TRACK.find(t)?.takeIf { it.groupValues[1] == "1" } }
        requireNotNull(first) { "That .chd file is not a CD." }
        val version = "CD ${tracks.size}-${first.groupValues[3]}"
        Rom(head, version, "This CD")
    }
}
