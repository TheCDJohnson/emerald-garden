package app.emeraldgarden

/** A piece of a game's code, in hex, where ?? fits any byte. It finds the same place in different versions of a game. */
class BytePattern(text: String) {
    private val bytes = text.filter { it != ' ' }.chunked(2).map { if (it == "??") -1 else it.toInt(16) }.toIntArray()
    val size get() = bytes.size

    /** The first place in [data] at or after [from], or null. */
    fun find(data: ByteArray, from: Int = 0, to: Int = data.size): Int? = (from..to - size).firstOrNull { at -> bytes.indices.all { bytes[it] < 0 || bytes[it] == data[at + it].toInt() and 0xFF } }
}
