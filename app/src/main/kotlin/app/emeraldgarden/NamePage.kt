package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.emeraldgarden.Ui.below

/** Letters to name a chao with. Android's own keyboard cannot open on the second screen without taking the buttons from the game. */
@SuppressLint("ViewConstructor")
class NamePage(context: Context, private val done: (id: String, name: String) -> Unit, private val close: () -> Unit) : LinearLayout(context) {
    private var id = ""
    private var name = ""
    private var small = false
    private val shown = Ui.text(context, "", 30f, Ui.accent, true).apply { isAllCaps = false; maxLines = 1 }
    private val letters = ArrayList<TextView>()
    private val case = key("abc", 1.4f, "Small letters") { small = !small; draw() }
    private val save = Ui.button(context, "Save name", true) { done(id, name.trim()); close() }

    init {
        orientation = VERTICAL
        below(Ui.slab(context, Ui.red) { below(Ui.spread(context, shown, Ui.text(context, "Name your chao", 14f, Ui.dim)), 0) }, 0)
        addView(View(context), LayoutParams(0, 0, 1f))
        for (line in KEYS.chunked(COLUMNS)) addView(LinearLayout(context).apply {
            line.forEach { c -> addView(key("$c", 1f, "$c") { type(if (small) c.lowercaseChar() else c) }.also { if (c.isLetter()) letters += it }) }
        })
        addView(LinearLayout(context).apply {
            for (c in "!?-.'") addView(key("$c", 1f, "$c") { type(c) })
            addView(case)
            addView(key("Space", 1.5f, "Space") { type(' ') })
            addView(key("Del", 1.1f, "Delete") { name = name.dropLast(1); draw() })
        })
        addView(View(context), LayoutParams(0, 0, 1f))
        below(Ui.row(context, Ui.button(context, "Cancel", onClick = close), save), 6)
    }

    private fun key(label: String, weight: Float, says: String, onClick: () -> Unit) = Ui.button(context, label, onClick = onClick).apply {
        isAllCaps = false
        textSize = if (label.length > 1) 14f else 19f
        setPadding(0, 0, Ui.dp(context, 3), Ui.dp(context, 3))
        contentDescription = says
        layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, weight)
    }

    /** Starts with the name [chao] has, unless it uses letters that are not on the keys. */
    fun open(chao: Chao) {
        id = chao.id
        name = if (ChaoReader.codes(chao.name) != null) chao.name else ""
        small = name.isNotEmpty()
        draw()
    }

    private fun type(c: Char) {
        if (name.length == ChaoReader.NAME_LENGTH) return Fly.no(shown)
        name += c
        // As names are written: one capital, then small letters. The key changes it back.
        if (name.length == 1 && c.isLetter()) small = true
        draw()
    }

    private fun draw() {
        shown.text = name + "_".repeat(ChaoReader.NAME_LENGTH - name.length)
        shown.contentDescription = name.ifEmpty { "No name yet" }
        for (v in letters) v.text = v.text.toString().let { if (small) it.lowercase() else it.uppercase() }
        case.text = if (small) "ABC" else "abc"
        case.contentDescription = if (small) "Capital letters" else "Small letters"
        val ready = ChaoReader.codes(name) != null
        save.isEnabled = ready
        save.alpha = if (ready) 1f else 0.4f
    }

    private companion object {
        const val COLUMNS = 9
        const val KEYS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890"
    }
}
