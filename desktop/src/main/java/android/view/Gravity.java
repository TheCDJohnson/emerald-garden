package android.view;

public class Gravity {
    public static final int NO_GRAVITY = 0, CENTER_HORIZONTAL = 1, LEFT = 3, RIGHT = 5, FILL_HORIZONTAL = 7, CENTER_VERTICAL = 16, TOP = 48, BOTTOM = 80, FILL_VERTICAL = 112, CENTER = 17, FILL = 119, START = 0x800003, END = 0x800005;
    /** Where something [size] long lies in [room]. */
    static int x(int g, int room, int size) { return switch (g & 7) { case CENTER_HORIZONTAL -> (room - size) / 2; case RIGHT -> room - size; default -> 0; }; }
    static int y(int g, int room, int size) { return switch (g & 112) { case CENTER_VERTICAL -> (room - size) / 2; case BOTTOM -> room - size; default -> 0; }; }
    public static int across(int g, int room, int size) { return x(g, room, size); }
    public static int down(int g, int room, int size) { return y(g, room, size); }
}
