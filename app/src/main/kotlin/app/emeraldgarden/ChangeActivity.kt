package app.emeraldgarden

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Stands between two games: waits until the process of the first has ended, because the core cannot start twice in one, and starts the second. */
class ChangeActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var left = TRIES

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(LoadingCover(this).apply { show("Loading ${intent.getStringExtra(EXTRA_NAME)}", color = intent.getStringExtra(EXTRA_COLOR)) })
        SecondScreen.fullScreen(window)
    }

    override fun onResume() {
        super.onResume()
        main.post(::look)
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacksAndMessages(null)
    }

    private fun look() {
        if (App.levelRuns(this) && left-- > 0) { main.postDelayed(::look, 50); return }
        App.play(this, intent)
        finish()
    }

    companion object {
        const val EXTRA_NAME = "name"
        const val EXTRA_COLOR = "color"
        /** Five seconds. The level gives itself three to write the journal. */
        private const val TRIES = 100
    }
}
