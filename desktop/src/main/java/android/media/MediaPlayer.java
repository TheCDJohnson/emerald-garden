package android.media;

import android.content.Context;

public class MediaPlayer {
    private final int id; private boolean playing;
    private MediaPlayer(int id) { this.id = id; }
    public static MediaPlayer create(Context c, int sound, AudioAttributes a, int session) { int id = desktop.Sound.load(c.getResources().openRawResource(sound)); return id < 0 ? null : new MediaPlayer(id); }
    public void setLooping(boolean on) { desktop.Sound.loop(id, on); }
    public boolean isLooping() { return true; }
    public boolean isPlaying() { return playing; }
    public void setVolume(float l, float r) { desktop.Sound.volume(id, l); }
    public void start() { playing = true; desktop.Sound.playing(id, true); }
    public void pause() { playing = false; desktop.Sound.playing(id, false); }
    public void release() { playing = false; desktop.Sound.close(id); }
}
