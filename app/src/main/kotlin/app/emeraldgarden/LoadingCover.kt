package app.emeraldgarden

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/** Covers the game picture while the app walks through the menus, and after a level. */
class LoadingCover(context: Context) : LinearLayout(context) {
    private val title: TextView = Ui.text(context, "Opening your garden", 24f, Ui.ink, true)

    private val busy = ProgressBar(context)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Ui.background)
        val leaf = Ui.dp(context, 72)
        addView(ImageView(context).apply { setImageResource(R.drawable.leaf) }, LayoutParams(leaf, leaf))
        addView(title, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(context, 16) })
        val spinner = Ui.dp(context, 36)
        addView(busy.apply { indeterminateTintList = ColorStateList.valueOf(Ui.accent) },
            LayoutParams(spinner, spinner).apply { topMargin = Ui.dp(context, 20) })
    }

    /** Shows [text], or uncovers the game when it is null. */
    fun show(text: String?, working: Boolean = true) {
        busy.visibility = if (working) VISIBLE else GONE
        if (text != null) title.text = text
        visibility = if (text != null) VISIBLE else GONE
    }
}
