package app.emeraldgarden

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.emeraldgarden.Ui.below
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
            if (!part.renameTo(ready)) throw IOException("Could not keep the download.")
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
        /** From GitHub's answer about the latest release. Null when that release has no APK. */
        fun of(json: String): Release? {
            val o = JSONObject(json)
            val files = o.getJSONArray("assets")
            val apk = (0 until files.length()).map(files::getJSONObject).firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
            val address = apk.getString("browser_download_url")
            val page = o.getString("html_url")
            // Nothing from anywhere else. GitHub answers with its own capitals in the name, whatever the question had.
            if (listOf(address, page).any { !it.startsWith("$SOURCE/releases/", ignoreCase = true) } || numbers(o.getString("tag_name")).isEmpty()) return null
            return Release(o.getString("tag_name").removePrefix("v"), page, address, apk.getLong("size").also { if (it !in 1..MOST) return null },
                apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase())
        }

        private const val MOST = 500_000_000L
        /** "v0.45" is 0 and 45. */
        private fun numbers(version: String) = Regex("\\d+").findAll(version.substringBefore('-')).map { it.value.take(8).toInt() }.toList()
    }
}

/** Looks on GitHub for a newer version, and hands it to Android's own installer, which asks the player and refuses a file from anyone else. */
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

    /** Opens Android's question. [ended] gets why nothing was installed. After a success the app is no longer there to be told. */
    @SuppressLint("UnspecifiedRegisterReceiverFlag") // Older ones have no flag, and the sender's address is this app only.
    fun install(host: Activity, apk: File, ended: (String) -> Unit) {
        val info = host.packageManager.getPackageArchiveInfo(apk.path, 0)
        if (info?.packageName != host.packageName || info.longVersionCode <= host.packageManager.getPackageInfo(host.packageName, 0).longVersionCode) throw IOException("This file is not a newer Emerald Garden.")
        val app = host.applicationContext
        val installer = app.packageManager.packageInstaller
        val action = "${app.packageName}.INSTALL"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, answer: Intent) {
                val status = answer.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    @Suppress("DEPRECATION") val ask = answer.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    if (ask == null || runCatching { host.startActivity(ask) }.isFailure) ended("Android could not open its installer.")
                    return
                }
                runCatching { app.unregisterReceiver(this) }
                ended(if (status == PackageInstaller.STATUS_FAILURE_ABORTED) "Not installed." else "Android did not install it: ${answer.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "error $status"}")
            }
        }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(receiver, IntentFilter(action))
        try {
            val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(app.packageName); setSize(apk.length()) })
            installer.openSession(id).use { s ->
                s.openWrite("app", 0, apk.length()).use { to -> apk.inputStream().use { it.copyTo(to) }; s.fsync(to) }
                // Android writes its answer into it.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                s.commit(PendingIntent.getBroadcast(app, id, Intent(action).setPackage(app.packageName), flags).intentSender)
            }
        } catch (e: Exception) { runCatching { app.unregisterReceiver(receiver) }; throw e }
    }
}

/** The question whether to take a new version. */
@SuppressLint("ViewConstructor")
class UpdatePage(context: Context, title: View, take: () -> Unit, news: () -> Unit, later: () -> Unit, skip: () -> Unit) : LinearLayout(context) {
    private val name = Ui.text(context, "", 21f, Ui.accent, true)
    private val text = Ui.text(context, "", 15f, Ui.dim)
    private val state: TextView = Ui.text(context, "", 16f, Ui.ink, true)
    private val get = Ui.button(context, "Download and install", primary = true) { take() }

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
            "Android asks before it installs. The first time, it may also ask you to allow installs from Emerald Garden."
        say("", busy = false)
    }

    fun say(what: String, busy: Boolean) {
        state.text = what
        state.visibility = if (what.isEmpty()) View.GONE else View.VISIBLE
        get.isEnabled = !busy
        get.alpha = if (busy) 0.45f else 1f
    }
}
