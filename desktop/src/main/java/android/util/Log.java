package android.util;

public class Log {
    private static int say(String level, String tag, String text) { System.err.println(level + " " + tag + ": " + text); return 0; }
    public static int e(String t, String m) { return say("E", t, m); }
    public static int e(String t, String m, Throwable x) { x.printStackTrace(); return say("E", t, m); }
    public static int w(String t, String m) { return say("W", t, m); }
    public static int w(String t, String m, Throwable x) { x.printStackTrace(); return say("W", t, m); }
    public static int i(String t, String m) { return say("I", t, m); }
    public static int d(String t, String m) { return say("D", t, m); }
}
