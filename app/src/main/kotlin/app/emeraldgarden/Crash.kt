package app.emeraldgarden

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

/** How the last level's process ended, for the report. The process cannot say so itself once it is gone. */
object Crash {
    private fun file(c: Context) = File(c.filesDir, "last-crash.txt")
    private fun said(c: Context) = File(coreFolder(c), "said.txt")
    private fun mark(c: Context) = File(c.filesDir, "level-runs")
    private fun earlier(c: Context) = File(c.filesDir, "last-crashed-results.txt")
    /** Notes whether a level is on the screen, to see later that it stopped while it was. */
    fun running(c: Context, on: Boolean) { runCatching { if (on) mark(c).writeText("") else mark(c).delete() } }
    /** The report of the last level that stopped by itself, unless it is the one in [latest]. */
    fun earlier(c: Context, latest: String): String = earlier(c).takeIf { it.exists() }?.readText()?.takeIf { it.isNotEmpty() && !it.startsWith(latest) }
        ?.let { "\n\n==== The last level that stopped by itself ====\n$it" } ?: ""
    /** Where the emulator may write. */
    fun coreFolder(c: Context) = File(c.cacheDir, "core").apply { mkdirs() }

    /** Call at the start of a level's process. Forgets the last one, and notes an error in the app's own code. */
    fun watch(c: Context) {
        // The level before did not end by itself. Keep its report, which the new level is about to replace.
        if (mark(c).exists()) runCatching { earlier(c).writeText((Report.last(c, Report.SONIC) ?: "") + describe(c)) }
        file(c).delete()
        said(c).delete()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { file(c).writeText("In ${thread.name}: " + e.stackTraceToString().lineSequence().take(25).joinToString("\n")) }
            before?.uncaughtException(thread, e)
        }
    }

    fun describe(c: Context): String = buildString {
        if (said(c).exists()) append("\nEmulator messages:\n${said(c).readText().trim()}\n")
        if (file(c).exists()) append("\nError in the app:\n${file(c).readText().trim()}\n")
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val end = c.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(c.packageName, 0, 20).firstOrNull { it.processName.endsWith(":game") } ?: return@runCatching
            // The app ends the process itself after a level, which Android calls signal 9.
            append("\nLast end of a level's process: ${reason(end.reason)}, status ${end.status}${end.description?.let { ", $it" } ?: ""}\n")
            if (Build.VERSION.SDK_INT >= 31 && end.reason == ApplicationExitInfo.REASON_CRASH_NATIVE)
                end.traceInputStream?.use { append(places(it.readBytes())).append('\n') }
        }
    }

    /** The names of libraries, functions and signals in a crash record. */
    fun places(record: ByteArray): String = Regex("[ -~]{4,}").findAll(String(record, Charsets.ISO_8859_1)).map { it.value.trim() }
        .filter { it.startsWith("SIG") || it.startsWith("SEGV") || "Abort" in it || it.endsWith(".so") || Regex("^\\W?[a-z]+(_[a-z0-9]+)+$").matches(it) }.distinct().take(30).joinToString("\n")

    private fun reason(n: Int) = when (n) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "it ended itself"
        ApplicationExitInfo.REASON_SIGNALED -> "a signal"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
        ApplicationExitInfo.REASON_CRASH -> "an error in the app"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "a crash in native code"
        ApplicationExitInfo.REASON_ANR -> "it did not answer"
        else -> "reason $n"
    }
}
