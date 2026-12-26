package app.emeraldgarden.phase0

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One file picked as a save: a .gci with a single save, or a whole memory card. */
class SaveFile(val name: String, val bytes: ByteArray) {
    val isGci = bytes.size > GCI_HEADER && (bytes.size - GCI_HEADER) % BLOCK == 0
    val isCard = bytes.size in CARD_SIZES
    val gameId = if (isGci) String(bytes, 0, 6, Charsets.US_ASCII) else ""
    /** The name the game gave the save, for example "SONIC2B__S01". */
    val saveName = if (isGci) String(bytes, 8, 32, Charsets.US_ASCII).substringBefore('\u0000').replace(Regex("[^A-Za-z0-9_-]"), "_") else ""

    companion object {
        const val BLOCK = 8192
        const val GCI_HEADER = 64
        val CARD_SIZES = (0..5).map { 0x80000 shl it }.toSet()
        val MAX_SIZE = CARD_SIZES.max()

        /** Why these files cannot be used, or null when they can. */
        fun problem(files: List<SaveFile>, discId: String): String? = when {
            files.isEmpty() -> "No files were chosen."
            files.size == 1 && files[0].isCard -> null
            files.any { it.isCard } -> "Choose one memory card file, or only .gci files."
            files.any { !it.isGci } -> "\"${files.first { !it.isGci }.name}\" is not a .gci save or a .raw memory card."
            files.any { it.gameId != discId } -> "\"${files.first { it.gameId != discId }.name}\" is not from the USA version of SA2B."
            else -> null
        }
    }
}

/** Where the garden keeps its files. The memory card here is the app's own copy. The user's files are only ever read. */
class GardenFiles(private val context: Context) {
    private val root = File(context.filesDir, "garden")
    val userDir = File(root, "user").apply { mkdirs() }
    private val cardDir = File(root, "card")

    /** What Dolphin gets as its memory card. Dolphin wants the region in a card image's name. */
    fun card(): File {
        cardDir.mkdirs()
        return File(cardDir, CARD_IMAGE).takeIf { it.exists() } ?: cardDir
    }

    private fun saves() = cardDir.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }

    fun describe(): String? = saves().takeIf { it.isNotEmpty() }?.joinToString("\n") { it.name }

    /** When and how big each save file is, to see that the game's save reached the disk. */
    fun stamps(): Map<String, String> = saves().associate { it.name to "${it.lastModified()} ${it.length()}" }

    /** Puts copies of [files] on the card. What was there moves to a dated folder. */
    fun import(files: List<SaveFile>) {
        val fresh = File(root, "card-new").apply { deleteRecursively(); mkdirs() }
        files.forEach { f -> File(fresh, if (f.isCard) CARD_IMAGE else "8P-GSNE-${f.saveName}.gci").writeBytes(f.bytes) }
        if (saves().isNotEmpty()) cardDir.renameTo(File(root, "card-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())))
        else cardDir.deleteRecursively()
        check(fresh.renameTo(cardDir)) { "Could not store the save." }
    }

    /** Dolphin's own data, copied out of the app once per install. Slow the first time. */
    fun sysDir(): File {
        val dir = File(root, "Sys")
        val stamp = File(root, "Sys.version")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        if (dir.isDirectory && stamp.isFile && stamp.readText() == version) return dir
        dir.deleteRecursively()
        copyAssets("dolphin/Sys", dir)
        stamp.writeText(version)
        return dir
    }

    private fun copyAssets(path: String, to: File) {
        val children = context.assets.list(path).orEmpty()
        if (children.isEmpty()) return context.assets.open(path).use { input -> to.outputStream().use { input.copyTo(it) } }
        to.mkdirs()
        children.forEach { copyAssets("$path/$it", File(to, it)) }
    }

    private companion object { const val CARD_IMAGE = "MemoryCardA.USA.raw" }
}
