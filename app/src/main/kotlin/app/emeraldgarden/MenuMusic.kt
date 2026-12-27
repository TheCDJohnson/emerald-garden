package app.emeraldgarden

import android.animation.ValueAnimator
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer

/** The tune of the menus (tools/music/menu.py). It goes on where it stopped, comes in slowly, and fades when the player leaves for a game. */
class MenuMusic(private val context: Context) {
    private var player: MediaPlayer? = null
    private var fading: ValueAnimator? = null
    private var volume = 0f

    fun play() {
        val p = player ?: MediaPlayer.create(context, R.raw.menu, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(), AudioManager.AUDIO_SESSION_ID_GENERATE)?.also { it.isLooping = true; player = it } ?: return
        if (!p.isPlaying) { volume = 0f; p.setVolume(0f, 0f); p.start() }
        turn(p, LOUD, 2500)
    }

    fun fade() {
        val p = player ?: return
        turn(p, 0f, 450)
    }

    private fun turn(p: MediaPlayer, to: Float, time: Long) {
        fading?.cancel()
        fading = ValueAnimator.ofFloat(volume, to).apply { duration = time; addUpdateListener { volume = it.animatedValue as Float; p.setVolume(volume, volume) }; start() }
    }

    fun pause() {
        fading?.cancel()
        fading = null
        player?.run { if (isPlaying) pause() }
    }

    fun release() { fading?.cancel(); player?.release(); player = null }

    private companion object { const val LOUD = 0.7f }
}
