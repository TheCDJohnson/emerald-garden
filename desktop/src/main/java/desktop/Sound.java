package desktop;

import java.io.*;

/** The program's own sounds, through desktop/native/sound.c. The numbers are those of a channel. */
public class Sound {
    private static final boolean there;
    static { boolean ok; try { System.loadLibrary("sound"); ok = open(); } catch (UnsatisfiedLinkError e) { e.printStackTrace(); ok = false; } there = ok; }
    private static native boolean open();
    private static native int load0(byte[] ogg);
    private static native int stream0(int rate, int frames);
    private static native int write0(int id, short[] s, int from, int count);
    private static native void set0(int id, int what, float v);
    public static int load(InputStream i) { if (!there || i == null) return -1; try (i) { return load0(i.readAllBytes()); } catch (IOException e) { return -1; } }
    public static int stream(int rate, int frames) { if (!there) throw new IllegalStateException("no sound"); int id = stream0(rate, frames); if (id < 0) throw new IllegalStateException("no channel"); return id; }
    public static int write(int id, short[] s, int from, int count) { return write0(id, s, from, count); }
    private static void set(int id, int what, float v) { if (there && id >= 0) set0(id, what, v); }
    public static void playing(int id, boolean on) { set(id, 0, on ? 1 : 0); }
    public static void volume(int id, float v) { set(id, 1, v); }
    public static void pitch(int id, float v) { set(id, 2, v); }
    public static void loop(int id, boolean on) { set(id, 3, on ? 1 : 0); }
    public static void close(int id) { set(id, 4, 0); }
}
