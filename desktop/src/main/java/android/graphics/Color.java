package android.graphics;

public class Color {
    public static final int BLACK = 0xFF000000, WHITE = 0xFFFFFFFF, TRANSPARENT = 0, GRAY = 0xFF888888, DKGRAY = 0xFF444444, LTGRAY = 0xFFCCCCCC, RED = 0xFFFF0000, GREEN = 0xFF00FF00, BLUE = 0xFF0000FF, YELLOW = 0xFFFFFF00;
    public static int argb(int a, int r, int g, int b) { return a << 24 | r << 16 | g << 8 | b; }
    public static int rgb(int r, int g, int b) { return argb(255, r, g, b); }
    public static int alpha(int c) { return c >>> 24; }
    public static int red(int c) { return c >> 16 & 255; }
    public static int green(int c) { return c >> 8 & 255; }
    public static int blue(int c) { return c & 255; }
    public static int parseColor(String s) {
        if (s.charAt(0) != '#') throw new IllegalArgumentException("Unknown color");
        long c = Long.parseLong(s.substring(1), 16);
        if (s.length() == 7) c |= 0xFF000000L; else if (s.length() != 9) throw new IllegalArgumentException("Unknown color");
        return (int) c;
    }
}
