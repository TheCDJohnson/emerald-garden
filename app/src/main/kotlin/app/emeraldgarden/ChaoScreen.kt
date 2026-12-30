package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView

/** What the second screen shows while the player is in the menus: the garden's sprout on green. */
@SuppressLint("ViewConstructor")
class ChaoScreen(context: Context) : FrameLayout(context) {
    private val sprout = ImageView(context).apply { setImageResource(R.drawable.sprout) }

    init {
        addView(Backdrop(context, Ui.green))
        addView(sprout, LayoutParams(Ui.dp(context, 210), Ui.dp(context, 210), Gravity.CENTER))
    }

    /** The sprout pops in. */
    fun enter() = Fly.slam(sprout, 180)
}
