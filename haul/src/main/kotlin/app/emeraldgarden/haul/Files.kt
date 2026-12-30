package app.emeraldgarden.haul

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * Puts this file or folder in the place of [to], at once and whole. A file there goes away, which renameTo does on Android but
 * not on Windows. Windows also refuses for a moment while a virus scanner looks at one of the two.
 */
fun File.moveTo(to: File): Boolean {
    repeat(20) { if (it > 0) Thread.sleep(25); try { Files.move(toPath(), to.toPath(), REPLACE_EXISTING, ATOMIC_MOVE); return true } catch (_: IOException) { if (!exists()) return false } }
    return false
}
