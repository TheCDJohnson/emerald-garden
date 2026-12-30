package android.media;

import android.content.Context;
import java.util.*;

public class SoundPool {
    private final List<byte[]> sounds = new ArrayList<>(); private final List<Integer> on = new ArrayList<>();
    public int load(Context c, int id, int priority) { try (java.io.InputStream i = c.getResources().openRawResource(id)) { sounds.add(i.readAllBytes()); return sounds.size(); } catch (java.io.IOException e) { return 0; } }
    public int play(int sound, float l, float r, int priority, int loop, float rate) {
        if (sound < 1) return 0;
        int id = desktop.Sound.load(new java.io.ByteArrayInputStream(sounds.get(sound - 1)));
        if (id < 0) return 0;
        while (on.size() >= 4) desktop.Sound.close(on.remove(0));
        on.add(id);
        desktop.Sound.volume(id, l); desktop.Sound.pitch(id, rate); desktop.Sound.playing(id, true);
        return id + 1;
    }
    public void release() { for (int id : on) desktop.Sound.close(id); on.clear(); }
    public static class Builder { public Builder setMaxStreams(int n) { return this; } public Builder setAudioAttributes(AudioAttributes a) { return this; } public SoundPool build() { return new SoundPool(); } }
}
