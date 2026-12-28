package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.InputDevice
import android.widget.TextView

/** The small line at the bottom of the options that tells about the Select button. It says nothing on a device without a controller, but keeps its place. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class SelectHint(context: Context) : TextView(context) {
    init {
        textSize = 12f
        setTextColor(Ui.ink)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        gravity = Gravity.CENTER
        setShadowLayer(3f, 1f, 1f, Ui.background)
        look()
    }

    /** One may have been connected since. */
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) look()
    }

    private fun look() {
        val says = if (controller()) "Press Select to open or close this menu" else ""
        if (text.toString() != says) text = says
    }

    companion object {
        /** Whether the device has a controller, built in or connected. The tests put their own answer here. */
        var controller: () -> Boolean = {
            InputDevice.getDeviceIds().any { id -> InputDevice.getDevice(id)?.let { !it.isVirtual && it.supportsSource(InputDevice.SOURCE_GAMEPAD) } == true }
        }
    }
}
