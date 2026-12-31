package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import app.emeraldgarden.Ui.below

/** Links an account of the player's own with IGDB or ScreenScraper, and fetches the official box art of the games with it. */
@SuppressLint("ViewConstructor")
class ArtPage(context: Context, title: View, private val covers: Covers, visit: (String) -> Unit, private val run: (() -> Unit) -> Unit, private val changed: () -> Unit) : LinearLayout(context) {
    private val state = Ui.text(context, "", 14f, Ui.dim)
    private val remove = Ui.button(context, "Remove art and unlink") { covers.unlink(); forms.forEach(Form::fill); changed(); show() }.apply { Ui.paint(this, Ui.card) }
    private var busy = false
    private var said: Pair<String, Boolean>? = null
    private val forms = listOf(
        Form(ArtSource.IGDB, "Free, and it works right away. You sign in with a Twitch account that has two-factor on:\n" +
            "1. Open the Twitch console and register an application. Any name works. OAuth Redirect URL: http://localhost. Category: Game Integration. Client Type: Confidential.\n" +
            "2. Copy its Client ID, make a new Client Secret, and paste both here.", "Open the Twitch console", { visit("https://dev.twitch.tv/console/apps") }, "Client ID", "Client Secret"),
        Form(ArtSource.SCREENSCRAPER, "Your name and password from screenscraper.fr.", "Open ScreenScraper", { visit("https://www.screenscraper.fr") }, "User name", "Password"))

    private inner class Form(val source: ArtSource, says: String, open: String, visit: () -> Unit, first: String, second: String) {
        val fields = listOf(field(first, false), field(second, true))
        val link = Ui.button(context, "Link and get the art", true) { link(this) }
        val ready = covers.open(source)
        val note = Ui.text(context, says, 14f, Ui.dim)
        val slab = Ui.slab(context, Ui.accent) {
            below(Ui.text(context, source.label, 17f, Ui.accent, true), 0)
            if (!ready) {
                below(Ui.text(context, "Not available yet. ScreenScraper has to approve each app before players can link their accounts, and Emerald Garden does not have that approval so far. Use IGDB for now.", 14f, Ui.dim), 2)
                return@slab
            }
            below(note, 2)
            below(Ui.button(context, open) { visit() }.apply { Ui.paint(this, Ui.card) }, 6)
            for (f in fields) below(LinearLayout(context).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                addView(f, LayoutParams(0, Ui.dp(context, 48), 1f))
                addView(Ui.button(context, "Paste") { paste(f) }.apply { Ui.paint(this, Ui.card); textSize = 13f; contentDescription = "Paste: ${f.contentDescription}" }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(context, 6) })
            }, 6)
            below(link, 6)
        }
        fun fill() = covers.account(source).toList().forEachIndexed { i, text -> fields[i].setText(text) }
    }

    init {
        orientation = VERTICAL
        // Otherwise the first field would take the selection when the page opens under a finger.
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
        below(title, 0)
        below(Ui.slab(context, Ui.accent) {
            below(Ui.text(context, "Official box art", 17f, Ui.accent, true), 0)
            below(state, 2)
            below(remove, 6)
        }, 8)
        for (f in forms) { below(f.slab, 8); f.fill() }
        show()
    }

    private fun field(name: String, secret: Boolean) = EditText(context).apply {
        hint = name
        contentDescription = name
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else 0
        defaultFocusHighlightEnabled = false
        setSingleLine(true)
        textSize = 14f
        setTextColor(Ui.ink)
        setHintTextColor(Ui.dim)
        setPadding(Ui.dp(context, 10), 0, Ui.dp(context, 10), 0)
        background = Slab(context, Ui.card, shadow = false)
        setOnFocusChangeListener { _, on -> background = Slab(context, Ui.card, if (on) Ui.accent else 0, shadow = false) }
    }

    private fun paste(into: EditText) {
        val text = context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) said = "There is nothing to paste. Copy the text first." to false else { said = null; into.setText(text.take(200)) }
        show()
        if (said != null) upward()
    }

    private fun link(form: Form) {
        if (busy) return
        val (first, second) = form.fields.map { it.text.toString() }
        busy = true
        said = "Asking ${form.source.label}" to true
        show()
        upward()
        run {
            val end = try {
                val n = covers.link(form.source, first, second) { i, all -> post { said = "Getting the art: ${i + 1} of $all" to true; show() } }
                "Done. $n of ${GameInfo.entries.size} games have their box art now." to true
            } catch (e: Exception) { (e.message?.takeIf { it.endsWith(".") } ?: "That did not work. Try again later.") to false }
            post { busy = false; said = end; changed(); show() }
        }
    }

    /** What was said stands at the top. */
    private fun upward() = generateSequence(parent) { it.parent }.filterIsInstance<Scroller>().firstOrNull()?.smoothScrollTo(0, 0)

    fun show() {
        val n = covers.count()
        val linked = covers.linked
        state.text = said?.first ?: if (linked != null) "Linked with ${linked.label}. $n of ${GameInfo.entries.size} games have their box art. It comes from ${if (linked == ArtSource.IGDB) "IGDB.com" else "ScreenScraper.fr"}." else
            "The game cards come with drawings of our own. Link an account of yours, and the app gets the official box art from there. The account and the art stay on this device."
        state.setTextColor(if (said?.second == false) Ui.warn else if (n > 0) Ui.safe else Ui.dim)
        remove.visibility = if (linked != null || n > 0) View.VISIBLE else View.GONE
        remove.isEnabled = !busy
        for (f in forms) f.link.apply { isEnabled = !busy; alpha = if (busy) 0.45f else 1f }
    }

    /** What was said last is old news when the page opens again. */
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); if (isVisible && !busy) { said = null; show() } }
}
