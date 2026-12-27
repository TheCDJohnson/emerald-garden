package app.emeraldgarden

import android.animation.ValueAnimator
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer

/** The tune of the menus (tools/music/menu.py). It goes on where it stopped, and fades when the player leaves for a game. */
class MenuMusic(private val context: Context) {
    private var player: MediaPlayer? = null
    private var fading: ValueAnimator? = null

    fun play() {
        fading?.cancel()
        fading = null
        val p = player ?: MediaPlayer.create(context, R.raw.menu, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(), AudioManager.AUDIO_SESSION_ID_GENERATE)?.also { it.isLooping = true; player = it } ?: return
        p.setVolume(LOUD, LOUD)
        p.start()
    }

    fun fade() {
        val p = player ?: return
        fading = ValueAnimator.ofFloat(LOUD, 0f).apply { duration = 450; addUpdateListener { (it.animatedValue as Float).let { v -> p.setVolume(v, v) } }; start() }
    }

    fun pause() {
        fading?.cancel()
        fading = null
        player?.run { if (isPlaying) pause() }
    }

    fun release() { fading?.cancel(); player?.release(); player = null }

    private companion object { const val LOUD = 0.7f }
}
