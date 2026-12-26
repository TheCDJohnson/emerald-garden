package app.emeraldgarden.phase0

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.emeraldgarden.phase0.Ui.below
import java.io.File
import kotlin.concurrent.thread

/** Pick the game and the emulator, then play. */
class SetupActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("setup", MODE_PRIVATE) }
    private lateinit var gameText: TextView
    private lateinit var play: TextView
    private lateinit var share: TextView
    private lateinit var cores: List<Pair<String, TextView>>
    private var rom: Rom? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = Ui.dp(this, 20)
        gameText = Ui.text(this, "", 16f, Ui.dim)
        play = Ui.button(this, "Play", true, ::play)
        share = Ui.button(this, "Share last results") { Report.last(this)?.let { Report.share(this, it) } }
        cores = listOf("blastem" to "BlastEm", "clownmdemu" to "ClownMDEmu").map { (id, name) ->
            id to Ui.button(this, name) { prefs.edit().putString("core", id).apply(); refresh() }
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            below(Ui.text(context, "Emerald Garden test", 26f, Ui.ink, true), 0)
            below(Ui.text(context, "Checks how fast your handheld runs Sonic 2, and whether the app notices every enemy you defeat.", 16f, Ui.dim), 4)
            below(Ui.text(context, "Your game", 18f, Ui.ink, true), 20)
            below(gameText, 2)
            below(Ui.button(context, "Choose game file", onClick = ::choose), 8)
            below(Ui.text(context, "Emulator", 18f, Ui.ink, true), 20)
            below(Ui.text(context, "Test BlastEm first, then ClownMDEmu.", 16f, Ui.dim), 2)
            below(Ui.row(context, *cores.map { it.second }.toTypedArray()), 8)
            below(play, 20)
            below(share, 8)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.background)
            isFillViewport = true
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(column, LinearLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, Ui.dp(context, 560)), LinearLayout.LayoutParams.WRAP_CONTENT))
            })
            setOnApplyWindowInsetsListener { v, insets ->
                if (android.os.Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).let { v.setPadding(it.left, it.top, it.right, it.bottom) }
                insets
            }
        })
        refresh()
        romFile().takeIf { it.exists() }?.let { file -> load("Could not read the saved game.") { Rom.read(file.inputStream()) } }
    }

    override fun onResume() { super.onResume(); refresh() }

    /** A private copy, because the cores open the game by path. Android removes it with the app. */
    private fun romFile() = File(noBackupFilesDir, "game.md")

    private fun choose() = startActivityForResult(
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK,
    )

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri: Uri = data?.data?.takeIf { requestCode == PICK && resultCode == RESULT_OK } ?: return
        load("Could not read that file.") {
            contentResolver.openInputStream(uri)!!.use(Rom::read).also { romFile().writeBytes(it.bytes) }
        }
    }

    private fun load(failed: String, read: () -> Rom) {
        gameText.text = "Reading the game"
        thread {
            val result = runCatching(read)
            runOnUiThread {
                val error = result.exceptionOrNull()
                if (error == null) rom = result.getOrNull()
                refresh()
                if (error != null) gameText.text = (error as? IllegalArgumentException)?.message ?: failed
            }
        }
    }

    private fun refresh() {
        gameText.text = rom?.let { "${it.title}\n${it.version}" } ?: "None yet. Use your own copy of Sonic 2, as .md, .gen, .bin or a ZIP."
        play.isEnabled = rom != null
        play.alpha = if (rom != null) 1f else 0.4f
        share.visibility = if (Report.last(this) != null) TextView.VISIBLE else TextView.GONE
        val chosen = prefs.getString("core", "blastem")
        cores.forEach { (id, view) ->
            Ui.paint(view, if (id == chosen) Ui.accent else Ui.card)
            view.setTextColor(if (id == chosen) Ui.background else Ui.ink)
        }
    }

    private fun play() {
        val r = rom ?: return
        startActivity(
            Intent(this, GameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(GameActivity.EXTRA_CORE, prefs.getString("core", "blastem"))
                .putExtra(GameActivity.EXTRA_ROM, romFile().path).putExtra(GameActivity.EXTRA_TITLE, r.title)
                .putExtra(GameActivity.EXTRA_VERSION, r.version).putExtra(GameActivity.EXTRA_SHA1, r.sha1),
            ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
        )
    }

    private companion object { const val PICK = 1 }
}
