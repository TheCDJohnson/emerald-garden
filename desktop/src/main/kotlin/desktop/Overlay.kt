package desktop

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.emeraldgarden.Part
import app.emeraldgarden.Ui
import app.emeraldgarden.Ui.below
import java.io.File

/** What lies over every screen: a short message, and a question that has to be answered first. */
internal class Overlay(context: Context) : FrameLayout(context) {
    private var said: View? = null
    private var asked: View? = null
    private val away = Runnable { said?.let(::removeView); said = null }

    private var picker: Picker? = null

    fun busy() = asked != null || picker != null

    fun pick(part: String?, save: String?, many: Boolean, system: java.util.function.Consumer<java.util.function.Consumer<List<File>>>, then: java.util.function.Consumer<List<File>>) {
        if (picker != null) return
        picker = Picker(context, part?.let(Part::valueOf), save, many, system::accept) { files ->
            picker?.let(::removeView)
            picker = null
            then.accept(files)
        }.also { addView(it, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
        asked?.let { picker?.visibility = View.INVISIBLE }
    }

    fun toast(text: String, ms: Long) {
        removeCallbacks(away)
        away.run()
        said = Ui.slab(context) { below(Ui.text(context, text, 15f, Ui.ink), 0) }.also {
            addView(it, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { setMargins(Ui.dp(context, 60), 0, Ui.dp(context, 60), Ui.dp(context, 34)) })
        }
        postDelayed(away, ms)
    }

    fun dialog(title: String, text: String, yes: String?, onYes: Runnable, no: String?, onNo: Runnable) {
        val old = asked
        val shade = FrameLayout(context).apply { setBackgroundColor(Color.argb(170, 0, 0, 0)); isClickable = true }
        fun answer(label: String, then: Runnable, main: Boolean) = Ui.button(context, label, primary = main) {
            removeView(shade)
            if (asked === shade) { asked = null; picker?.apply { visibility = View.VISIBLE; requestFocus() } }
            then.run()
        }
        val buttons = listOfNotNull(yes?.let { answer(it, onYes, true) }, no?.let { answer(it, onNo, false).apply { Ui.paint(this, Ui.card) } })
        shade.addView(Ui.slab(context, Ui.accent) {
            below(Ui.text(context, title, 20f, Ui.accent, true), 0)
            below(Ui.text(context, text, 15f, Ui.ink), 8)
            below(Ui.row(context, *buttons.toTypedArray()), 14)
        }, LayoutParams(Ui.dp(context, 520), LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        old?.let(::removeView)
        asked = shade
        // Or a controller would walk into what lies behind.
        picker?.visibility = View.INVISIBLE
        addView(shade, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        post { buttons.firstOrNull()?.requestFocus() }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = 
        // After the mouse nothing has the focus, and keys would get lost.
        (if (asked == null) picker?.dispatchKeyEvent(event) else null) ?: super.dispatchKeyEvent(event) || event.keyCode == KeyEvent.KEYCODE_BACK
    override fun requestFocus(way: Int, from: android.graphics.Rect?): Boolean = (asked ?: picker)?.requestFocus(way, from) ?: false
}
