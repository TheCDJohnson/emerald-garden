package app.emeraldgarden

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.emeraldgarden.Ui.below
import kotlin.concurrent.thread

/** One choice of the main menu: a picture on its own color, what it is, and what happens. */
@SuppressLint("ViewConstructor")
private class Tile(context: Context, icon: Int, label: String, color: Int, onClick: (View) -> Unit) : LinearLayout(context) {
    private val name = Ui.text(context, label, 21f, Ui.ink, true)
    private val text = Ui.text(context, "", 14f, Ui.dim)

    init {
        gravity = Gravity.CENTER_VERTICAL
        Ui.paint(this, Ui.background, color)
        setPadding(Ui.dp(context, 20), Ui.dp(context, 6), Ui.dp(context, 16), Ui.dp(context, 9))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick(this) }
        addView(ImageView(context).apply {
            setImageResource(icon)
            background = Slab(context, color, shadow = false)
            val pad = Ui.dp(context, 9)
            setPadding(pad + Ui.dp(context, 4), pad, pad + Ui.dp(context, 4), pad)
        }, LayoutParams(Ui.dp(context, 62), Ui.dp(context, 50)))
        addView(LinearLayout(context).apply { orientation = VERTICAL; below(name, 0); below(text, 0) },
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(context, 14) })
        // What a gamepad selects takes a step forward and shows its color.
        setOnFocusChangeListener { _, on ->
            Ui.paint(this, if (on) color else Ui.background, if (on) Ui.accent else color)
            text.setTextColor(if (on) Ui.ink else Ui.dim)
            animate().translationX(if (on) Ui.dp(context, 14).toFloat() else 0f).setStartDelay(0).setDuration(if (Ui.moving) 120 else 0).start()
        }
    }

    fun show(label: String, says: String, ready: Boolean) {
        name.text = label
        text.text = says
        contentDescription = "$label. $says"
        name.alpha = if (ready) 1f else 0.55f
    }
}

/** The main menu, the level select, and the game files and settings. */
class HomeActivity : Activity() {
    private val prefs by lazy { App.prefs(this) }
    private val garden by lazy { GardenFiles(this) }
    private val journal by lazy { App.journal(this) }
    private lateinit var play: Tile
    private lateinit var pick: Tile
    private lateinit var visit: Tile
    private lateinit var settings: Tile
    private lateinit var heading: View
    private lateinit var backdrop: Backdrop
    private lateinit var wipe: Wipe
    private val music by lazy { MenuMusic(this) }
    private var here = false
    private lateinit var levels: LinearLayout
    private lateinit var pages: Map<Page, View>
    private var page = Page.HOME
    private lateinit var sonicText: TextView
    private lateinit var discText: TextView
    private lateinit var saveText: TextView
    private lateinit var tally: Tally
    private lateinit var graphics: List<Pair<String, TextView>>
    private lateinit var pictures: List<Pair<Boolean, TextView>>
    private lateinit var shareGarden: TextView
    private lateinit var shareSonic: TextView
    private var rom: Rom? = null
    private var profile: Profile? = null
    private var listed: Pair<Profile?, Set<String>>? = null
    private lateinit var tunes: List<Pair<Boolean, TextView>>

    private enum class Page(val color: Int) { HOME(Ui.sun), LEVELS(Ui.blue), FILES(Ui.purple) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        play = Tile(this, R.drawable.shuffle, "Random level", Ui.red) { if (profile != null) leave(it) { App.play(this) } else go(Page.FILES, it) }
        pick = Tile(this, R.drawable.levels, "Level select", Ui.blue) { go(if (profile != null) Page.LEVELS else Page.FILES, it) }
        visit = Tile(this, R.drawable.chao, "Chao Garden", Ui.green) { if (App.disc(this) != null) leave(it) { App.garden(this, thenPlay = false) } else go(Page.FILES, it) }
        settings = Tile(this, R.drawable.settings, "Files and settings", Ui.purple) { go(Page.FILES, it) }
        settings.show("Files and settings", "Your games, the picture and the sound.", true)
        tally = Tally(this)
        levels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sonicText = Ui.text(this, "", 16f, Ui.dim)
        discText = Ui.text(this, "", 16f, Ui.dim)
        saveText = Ui.text(this, "", 16f, Ui.dim)
        graphics = listOf("Vulkan" to "Vulkan", "OGL" to "OpenGL").map { (id, name) ->
            id to Ui.button(this, name) { prefs.edit().putString("graphics", id).apply(); refresh() }
        }
        pictures = listOf(true to "16:9", false to "4:3").map { (wide, name) ->
            wide to Ui.button(this, name) { prefs.edit().putBoolean("wide", wide).apply(); refresh() }
        }
        tunes = listOf(true to "On", false to "Off").map { (on, name) ->
            on to Ui.button(this, name) { prefs.edit().putBoolean("music", on).apply(); if (on) music.play() else music.pause(); refresh() }
        }
        shareSonic = Ui.button(this, "Share level results") { share(Report.SONIC) }
        shareGarden = Ui.button(this, "Share garden results") { share(Report.GARDEN) }

        heading = Ui.slab(this, Ui.red) {
            // Capitals made by the view would lose the second color.
            val name = Ui.text(context, "", 25f, Ui.ink, true).apply { isAllCaps = false; text = SpannableString("EMERALD GARDEN").apply { setSpan(ForegroundColorSpan(Ui.accent), 8, length, 0) } }
            below(Ui.spread(context, name, tally), 0)
        }
        val home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            below(heading, 0)
            val across = Ui.wide(context)
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
                // Each choice stands a little further in than the one above it, along the slant.
                listOf(play, pick, visit, settings).forEachIndexed { i, tile ->
                    below(tile, if (i == 0) 0 else if (across) 12 else 6)
                    (tile.layoutParams as LinearLayout.LayoutParams).apply { marginStart = Ui.dp(context, (3 - i) * if (across) 22 else 8); marginEnd = Ui.dp(context, i * if (across) 22 else 8) }
                }
            }
            clipChildren = false
            addView(LinearLayout(context).apply {
                clipChildren = false
                gravity = Gravity.CENTER_VERTICAL
                addView(column, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3f))
                if (across) addView(ImageView(context).apply { setImageResource(R.drawable.leaf) }, LinearLayout.LayoutParams(0, Ui.dp(context, 230), 1.6f).apply { marginStart = Ui.dp(context, 24) })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 8) })
        }
        val files = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            below(title("Files and settings"), 0)
            below(Ui.slab(context, Ui.accent) {
                below(Ui.text(context, "Sonic 2", 17f, Ui.accent, true), 0)
                below(sonicText, 2)
                below(Ui.button(context, "Choose game file") { pick(PICK_ROM, false) }.apply { Ui.paint(this, Ui.card) }, 6)
                below(Ui.text(context, "SA2B disc", 17f, Ui.accent, true), 16)
                below(discText, 2)
                below(Ui.button(context, "Choose disc file") { pick(PICK_DISC, false) }.apply { Ui.paint(this, Ui.card) }, 6)
                below(Ui.text(context, "SA2B save", 17f, Ui.accent, true), 16)
                below(saveText, 2)
                below(Ui.button(context, "Choose save files") { pick(PICK_SAVES, true) }.apply { Ui.paint(this, Ui.card) }, 6)
            }, 10)
            below(Ui.slab(context, Ui.red) {
                below(Ui.text(context, "Menu music", 17f, Ui.accent, true), 0)
                below(Ui.row(context, *tunes.map { it.second }.toTypedArray()), 6)
                below(Ui.text(context, "Picture", 17f, Ui.accent, true), 16)
                below(Ui.text(context, "16:9 shows more of the level and the garden at both sides.", 15f, Ui.dim), 2)
                below(Ui.row(context, *pictures.map { it.second }.toTypedArray()), 6)
                below(Ui.text(context, "Garden graphics", 17f, Ui.accent, true), 16)
                below(Ui.row(context, *graphics.map { it.second }.toTypedArray()), 6)
            }, 10)
            below(Ui.row(context, shareSonic, shareGarden), 10)
        }
        backdrop = Backdrop(this, Page.HOME.color)
        wipe = Wipe(this)
        pages = mapOf(Page.HOME to sheet(home, 1100), Page.LEVELS to sheet(levels, 1100), Page.FILES to sheet(files, 560))
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Ui.background)
            addView(backdrop)
            pages.values.forEach { addView(it) }
            addView(wipe)
            setOnApplyWindowInsetsListener { _, insets ->
                if (android.os.Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).let { pages.values.forEach { p -> p.setPadding(it.left, it.top, it.right, it.bottom) } }
                insets
            }
        })
        show(Page.entries.firstOrNull { it.name == savedInstanceState?.getString("page") } ?: Page.HOME)
        refresh()
        if (App.romFile(this).exists()) work(sonicText, "Could not read the saved game.") { use(App.rom(this)!!) }
    }

    override fun onResume() {
        super.onResume()
        here = true
        refresh()
        SecondScreen.fullScreen(window)
        wipe.open()
        if (prefs.getBoolean("music", true)) music.play()
        if (page == Page.HOME) enter()
    }

    override fun onPause() {
        super.onPause()
        here = false
        music.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        music.release()
    }

    /** The main menu comes flying in. */
    private fun enter() {
        Fly.into(listOf(heading), fromRight = true)
        Fly.into(listOf(play, pick, visit, settings), after = 90)
    }

    /** The chosen tile blinks, the bands close over the screen, and [start] opens a game. The screen opens again when the player is back. */
    private fun leave(chosen: View, start: () -> Unit) {
        if (wipe.busy) return
        Fly.blink(chosen) {
            if (!here) return@blink
            music.fade()
            wipe.over(stay = true) { if (here) start() }
        }
    }

    private fun go(to: Page, chosen: View? = null) {
        if (wipe.busy) return
        val change = { wipe.over { show(to); if (to == Page.HOME) enter() else Fly.into((if (to == Page.LEVELS) levels else (pages.getValue(to) as ViewGroup).getChildAt(0).let { ((it as ViewGroup).getChildAt(0) as LinearLayout) }).children().take(6), fromRight = true, after = 120) } }
        if (chosen != null) Fly.blink(chosen, change) else change()
    }

    private fun LinearLayout.children() = (0 until childCount).map(::getChildAt)

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("page", page.name)
    }

    /** [content] in the middle, at most [most] dp wide, scrolling when it is too tall. */
    private fun sheet(content: View, most: Int) = ScrollView(this).apply {
        isFillViewport = true
        clipChildren = false
        val pad = Ui.dp(context, 14)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            setPadding(pad, pad, pad, pad)
            addView(content, LinearLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels - 2 * pad, Ui.dp(context, most)), LinearLayout.LayoutParams.MATCH_PARENT))
        })
    }

    private fun title(text: String, vararg last: View) = Ui.slab(this, Ui.red) {
        setPadding(Ui.dp(context, 18), Ui.dp(context, 4), Ui.dp(context, 16), Ui.dp(context, 4))
        below(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.button(context, "Back") { go(Page.HOME) }.apply { Ui.paint(this, Ui.card) })
            addView(Ui.spread(context, Ui.text(context, text, 23f, Ui.ink, true), *last), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(context, 14) })
        }, 0)
    }

    private fun show(to: Page) {
        page = to
        backdrop.turnTo(to.color)
        pages.forEach { (p, view) -> view.visibility = if (p == to) View.VISIBLE else View.GONE }
        // For players who use the pad here. A touch screen shows no selection.
        if (to == Page.HOME) play.requestFocus() else pages.getValue(to).requestFocus()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (page == Page.HOME) @Suppress("DEPRECATION") super.onBackPressed() else go(Page.HOME) }

    /** Every level of every added game, by game and zone. The ones in [cleared] can be played again, and the others wait. */
    private fun listLevels(p: Profile?, cleared: Set<String>) {
        levels.removeAllViews()
        if (p == null) { levels.below(title("Level select"), 0); return }
        levels.below(title("Level select", Ui.text(this, "${p.acts.count { it.key in cleared }} / ${p.acts.size}", 19f, Ui.accent, true)
            .apply { contentDescription = "${p.acts.count { it.key in cleared }} of ${p.acts.size} levels cleared" }), 0)
        levels.below(Ui.slab(this, Ui.accent) {
            below(Ui.text(context, p.title, 18f, Ui.accent, true), 0)
            below(Ui.text(context, "Clear a level once to play it here whenever you like. Random level brings you the new ones.", 14f, Ui.dim), 0)
        }, 8)
        val zones = p.acts.groupBy { it.zoneName }.map { (zone, acts) ->
            val color = Color.parseColor(acts.first().color)
            val open = acts.any { p.open(it, cleared) }
            Ui.slab(this, if (open) color else Ui.card) {
                setPadding(Ui.dp(context, 18), Ui.dp(context, 6), Ui.dp(context, 10), Ui.dp(context, 8))
                below(Ui.text(context, zone, 16f, if (open) Ui.ink else LOCKED, true).apply { maxLines = 1 }, 0)
                below(Ui.row(context, *acts.map { act -> levelButton(p, act, if (acts.size == 1) "Play" else act.actName, p.open(act, cleared), color) }.toTypedArray()), 4)
            }
        }
        val across = if (Ui.wide(this)) 3 else 2
        zones.chunked(across).forEach { some ->
            levels.below(Ui.row(this, *(some + List(across - some.size) { View(this) }).toTypedArray()), 6)
        }
    }

    private fun levelButton(p: Profile, act: Act, label: String, open: Boolean, color: Int) = Ui.button(this, label) {}.apply {
        textSize = 14f
        setPadding(Ui.dp(context, 4), paddingTop, Ui.dp(context, 6), paddingBottom)
        Ui.paint(this, if (open) color else Ui.card)
        contentDescription = act.name + if (open) "" else ", locked"
        if (open) return@apply setOnClickListener { leave(this) { App.play(this@HomeActivity, act.key) } }
        setTextColor(LOCKED)
        text = SpannableString("${label.uppercase()}  ").apply {
            val lock = getDrawable(R.drawable.lock)!!.apply { setBounds(0, 0, Ui.dp(this@HomeActivity, 13), Ui.dp(this@HomeActivity, 13)) }
            setSpan(ImageSpan(lock, ImageSpan.ALIGN_BASELINE), length - 1, length, 0)
        }
        isAllCaps = false
        setOnClickListener {
            Fly.no(this)
            Toast.makeText(context, if (act.random) "Clear ${act.name} once to open it here." else "Clear ${p.before(act)!!.name} to open it.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun use(r: Rom) {
        profile = requireNotNull(App.profile(assets, r)) { "${r.title} (${r.version}) is not supported yet. The app plays Sonic 2 so far." }
        rom = r
    }

    private fun pick(request: Int, several: Boolean) = startActivityForResult(
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, several), request,
    )

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != RESULT_OK || data == null) return
        val uris = data.clipData?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } } ?: listOfNotNull(data.data)
        val uri = uris.firstOrNull() ?: return
        when (requestCode) {
            PICK_ROM -> work(sonicText, "Could not read that file.") {
                val r = contentResolver.openInputStream(uri)!!.use(Rom::read)
                use(r)
                App.romFile(this).writeBytes(r.bytes)
            }
            // A disc is too big to copy, so keep the right to read it where it is.
            PICK_DISC -> work(discText, "Could not open that file.") {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                prefs.edit().putString("disc", uri.toString()).putString("discName", name(uri)).apply()
            }
            PICK_SAVES -> work(saveText, "Could not read those files.") {
                val files = uris.map { SaveFile(name(it), readSave(it)) }
                val discId = GardenProfile(App.asset(assets, GardenActivity.PROFILE)).discId
                SaveFile.problem(files, discId)?.let { throw IllegalArgumentException(it) }
                garden.import(files)
            }
        }
    }

    private fun readSave(uri: Uri): ByteArray = contentResolver.openInputStream(uri)!!.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(65536)
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            out.write(chunk, 0, n)
            require(out.size() <= SaveFile.MAX_SIZE) { "\"${name(uri)}\" is too big to be a save." }
        }
        out.toByteArray()
    }

    private fun name(uri: Uri): String = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "chosen file"

    /** Runs [task] off the main thread, then shows the result, or why it failed, in [view]. */
    private fun work(view: TextView, failed: String, task: () -> Unit) {
        view.text = "Reading"
        thread {
            val error = runCatching(task).exceptionOrNull()
            runOnUiThread {
                refresh()
                if (error != null) view.text = (error as? IllegalArgumentException)?.message ?: failed
            }
        }
    }

    private fun refresh() {
        // If the last visit ended in a crash, find out now whether its items arrived.
        if (journal.visiting && !App.gardenRuns(this)) journal.visitEnded(garden.mark())
        val disc = App.disc(this)
        val p = profile
        val waiting = journal.pending.size
        val special = journal.special.size
        tally.show(journal.emblems, journal.ringTotal)
        val rings = journal.rings
        val firstDone = journal.lastCleared != null
        play.show(if (firstDone || p == null) "Random level" else "Play", when {
            p == null -> "Add your Sonic 2 to play."
            !firstDone -> "Your first level is ${p.firstAct.name}."
            else -> "A random act from your games."
        }, p != null)
        val cleared = journal.cleared
        pick.show("Level select", if (p == null) "Add your Sonic 2 to play." else "${p.acts.count { it.key in cleared }} of ${p.acts.size} levels cleared.", p != null)
        visit.show("Chao Garden", when {
            disc == null -> "Add your SA2B disc to visit."
            waiting == 0 && rings == 0 && special == 0 -> "Nothing to bring. Just hang out."
            else -> "Sonic has ${App.haul(waiting, rings, special)} to bring."
        }, disc != null)
        if (listed != (p to cleared)) { listed = p to cleared; listLevels(p, cleared) }
        sonicText.text = rom?.let { "${it.title}\n${it.version}" } ?: "None yet. Use your own copy, as .md, .gen, .bin or a ZIP."
        discText.text = if (disc != null) prefs.getString("discName", "") else "None yet. Use your own USA GameCube copy, as .iso, .gcm, .rvz, .gcz or .ciso."
        saveText.text = garden.describe()
            ?: "None yet. In the file picker, open Dolphin Emulator, then GC, USA, Card A, and hold to select every SONIC2B file. The app works on copies."
        val chosen = prefs.getString("graphics", "Vulkan")
        pictures.forEach { (wide, view) -> Ui.choose(view, wide == App.wide(this)) }
        tunes.forEach { (on, view) -> Ui.choose(view, on == prefs.getBoolean("music", true)) }
        graphics.forEach { (id, view) -> Ui.choose(view, id == chosen) }
        shareGarden.visibility = if (Report.last(this, Report.GARDEN) != null) View.VISIBLE else View.GONE
        shareSonic.visibility = if (Report.last(this, Report.SONIC) != null) View.VISIBLE else View.GONE
    }

    private fun share(report: String) { Report.last(this, report)?.let { Report.share(this, it) } }

    private companion object {
        val LOCKED = Color.rgb(169, 172, 196)
        const val PICK_ROM = 1
        const val PICK_DISC = 2
        const val PICK_SAVES = 3
    }
}
