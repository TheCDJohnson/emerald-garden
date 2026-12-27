package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView

/** What the second screen shows while the player is in the menus: a chao on the garden's green. */
@SuppressLint("ViewConstructor")
class ChaoScreen(context: Context) : FrameLayout(context) {
    private val chao = ImageView(context).apply { setImageResource(R.drawable.chao) }

    init {
        addView(Backdrop(context, Ui.green))
        addView(chao, LayoutParams(Ui.dp(context, 210), Ui.dp(context, 210), Gravity.CENTER))
    }

    /** The chao pops in. */
    fun enter() = Fly.slam(chao, 180)
}
