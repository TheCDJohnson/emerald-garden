package app.emeraldgarden

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Stands between two games, or two garden visits: waits until the process of the first has ended, because a core cannot start twice in one, and starts the second. */
class ChangeActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var left = TRIES

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(LoadingCover(this).apply {
            val hero = intent.getStringExtra(EXTRA_HERO)
            if (hero != null) with(Hero.of(hero))
            show(if (hero != null) "Back to the garden" else "Loading ${intent.getStringExtra(EXTRA_NAME)}", color = intent.getStringExtra(EXTRA_COLOR))
        })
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
        val garden = intent.getBooleanExtra(EXTRA_GARDEN, false)
        if ((if (garden) App.gardenRuns(this) else App.levelRuns(this)) && left-- > 0) { main.postDelayed(::look, 50); return }
        if (garden) App.garden(this, intent.getBooleanExtra(GardenActivity.EXTRA_THEN_PLAY, false)) else App.play(this, intent)
        finish()
    }

    companion object {
        const val EXTRA_NAME = "name"
        const val EXTRA_COLOR = "color"
        /** From the garden back into the garden, as the character in [EXTRA_HERO]. */
        const val EXTRA_GARDEN = "garden"
        const val EXTRA_HERO = "hero"
        /** Five seconds. The level gives itself three to write the journal. */
        private const val TRIES = 100
    }
}
