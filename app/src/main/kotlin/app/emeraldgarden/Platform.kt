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
import java.io.File
import java.io.IOException

/** What is not the same on a computer. That one has its own in desktop/src/main/kotlin. */
object Platform {
    /** How the name of a release's file for this system ends. */
    const val FILE = ".apk"
    const val GET = "Download and install"
    const val WAIT = "Waiting for Android"
    const val ASKS = "Android asks before it installs. The first time, it may also ask you to allow installs from Emerald Garden."
    const val COMPUTER = false
    val SYSTEM = "Android ${Build.VERSION.RELEASE}"
    const val SELECT = "Press Select to open or close this menu"
    /** Where the player finds the save files of Dolphin. */
    const val SAVES = "In the file picker, open Dolphin Emulator, then GC, USA, Card A, and hold to select every SONIC2B file."
    /** What the keys of a keyboard do. */
    const val KEYS = ""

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
