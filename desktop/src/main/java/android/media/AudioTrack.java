package android.media;

/** A stream of samples, two for each moment. */
public class AudioTrack {
    public static final int PERFORMANCE_MODE_LOW_LATENCY = 1, WRITE_BLOCKING = 0;
    private final int id;
    private AudioTrack(int rate, int bytes) { id = desktop.Sound.stream(rate, bytes / 4); }
    public static int getMinBufferSize(int rate, int mask, int encoding) { return rate / 50 * 4; }
    public void play() { desktop.Sound.playing(id, true); }
    public void pause() { desktop.Sound.playing(id, false); }
    public void flush() { }
    public int write(short[] s, int from, int count) { return desktop.Sound.write(id, s, from, count); }
    public void release() { desktop.Sound.close(id); }
    public static class Builder {
        private int rate = 48000, bytes = 8192;
        public Builder setAudioAttributes(AudioAttributes a) { return this; }
        public Builder setAudioFormat(AudioFormat f) { rate = f.rate; return this; }
        public Builder setBufferSizeInBytes(int n) { bytes = n; return this; }
        public Builder setPerformanceMode(int m) { return this; }
        public AudioTrack build() { return new AudioTrack(rate, bytes); }
    }
}
