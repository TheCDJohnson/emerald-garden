package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.emeraldgarden.Ui.below
import app.emeraldgarden.haul.moveTo
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONObject

/** A finished version of the app on GitHub. [sha256] is what GitHub says about the file, or null. */
data class Release(val version: String, val page: String, val file: String, val size: Long, val sha256: String?) {
    fun newerThan(installed: String): Boolean {
        val (a, b) = listOf(version, installed).map(::numbers)
        for (i in 0 until maxOf(a.size, b.size)) (a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }).let { if (it != 0) return it > 0 }
        return false
    }

    /** The file in [folder], from the network unless it is there already. [progress] gets 0 to 100. */
    fun download(folder: File, open: (String) -> InputStream = Updates::open, progress: (Int) -> Unit = {}): File {
        val ready = File(folder, "update.apk")
        if (ready.length() == size && sha256 != null && ready.inputStream().use { copy(it, null) {} } == sha256) return ready
        ready.delete()
        val part = File(folder, "update.part")
        try {
            val sum = open(file).use { from -> part.outputStream().use { to -> copy(from, to, progress) } }
            if (part.length() != size || sha256 != null && sum != sha256) throw IOException("The download is not complete or not the right file.")
            if (!part.moveTo(ready)) throw IOException("Could not keep the download.")
        } finally { part.delete() }
        return ready
    }

    private fun copy(from: InputStream, to: java.io.OutputStream?, progress: (Int) -> Unit): String {
        val sum = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1 shl 16)
        var done = 0L
        var shown = -1
        while (true) {
            val n = from.read(buffer)
            if (n < 0) break
            done += n
            if (done > size) throw IOException("The download is longer than it should be.")
            sum.update(buffer, 0, n)
            to?.write(buffer, 0, n)
            (done * 100 / size).toInt().let { if (it != shown) { shown = it; progress(it) } }
        }
        return sum.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        /** From GitHub's answer about the latest release. Null when that release has no file for this system. */
        fun of(json: String, ending: String = Platform.FILE): Release? {
            val o = JSONObject(json)
            val files = o.getJSONArray("assets")
            val apk = (0 until files.length()).map(files::getJSONObject).firstOrNull { it.getString("name").endsWith(ending) } ?: return null
            val address = apk.getString("browser_download_url")
            val page = o.getString("html_url")
            // Nothing from anywhere else. GitHub answers with its own capitals in the name, whatever the question had.
            if (listOf(address, page).any { !it.startsWith("$SOURCE/releases/", ignoreCase = true) } || numbers(o.getString("tag_name")).isEmpty()) return null
            return Release(name(o.getString("tag_name")), page, address, apk.getLong("size").also { if (it !in 1..MOST) return null },
                apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase())
        }

        private const val MOST = 500_000_000L
        /**
         * Versions were called 0.90 and 0.91, and then 0.9.2. To an app from before that, 0.9.2 is older than 0.91, so until 1.0 the tags on GitHub
         * go on in the old way: v0.92 is 0.9.2, and v0.910 is 0.9.10.
         */
        private fun name(tag: String) = tag.removePrefix("v").replace(Regex("^0\\.(\\d)(\\d+)(?=-|$)"), "0.$1.$2")
        /** "v0.45" is 0, 4 and 5. */
        private fun numbers(version: String) = Regex("\\d+").findAll(name(version).substringBefore('-')).map { it.value.take(8).toInt() }.toList()
    }
}

/** Looks on GitHub for a newer version, for Platform to install. */
object Updates {
    /** The latest release. The tests put their own in its place. */
    var latest: () -> Release? = { open("https://api.github.com/repos/${SOURCE.removePrefix("https://github.com/")}/releases/latest").use { Release.of(it.readBytes().decodeToString()) } }
    /** Whether this start of the app has looked already. */
    var looked = false

    fun open(address: String): InputStream {
        val c = URL(address).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "EmeraldGarden")
        if (c.responseCode != 200) { c.disconnect(); throw IOException("GitHub answered ${c.responseCode}.") }
        return c.inputStream
    }

    fun installed(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0"
}

/** The question whether to take a new version. */
@SuppressLint("ViewConstructor")
class UpdatePage(context: Context, title: View, take: () -> Unit, news: () -> Unit, later: () -> Unit, skip: () -> Unit) : LinearLayout(context) {
    private val name = Ui.text(context, "", 21f, Ui.accent, true)
    private val text = Ui.text(context, "", 15f, Ui.dim)
    private val state: TextView = Ui.text(context, "", 16f, Ui.ink, true)
    private val get = Ui.button(context, Platform.GET, primary = true) { take() }

    init {
        orientation = VERTICAL
        below(title, 0)
        below(Ui.slab(context, Ui.accent) {
            below(name, 0)
            below(text, 4)
            below(state, 8)
            below(get, 8)
            below(Ui.row(context, *listOf(Ui.button(context, "What's new") { news() }, Ui.button(context, "Later") { later() }, Ui.button(context, "Skip") { skip() }).onEach { Ui.paint(it, Ui.card) }.toTypedArray()), 6)
        }, 8)
    }

    fun show(release: Release, installed: String) {
        name.text = "Emerald Garden ${release.version} is out"
        text.text = "You have $installed. The new one is a download of ${(release.size + 999_999) / 1_000_000} MB. Your games, chao, progress and settings stay as they are.\n\n" +
            Platform.ASKS
        say("", busy = false)
    }

    fun say(what: String, busy: Boolean) {
        state.text = what
        state.visibility = if (what.isEmpty()) View.GONE else View.VISIBLE
        get.isEnabled = !busy
        get.alpha = if (busy) 0.45f else 1f
    }
}
