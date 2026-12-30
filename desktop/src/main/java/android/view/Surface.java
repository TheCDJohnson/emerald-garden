package android.view;

/** Where a game or the garden shows its picture: a place in the window. What draws there is [desktop.Screen.painter]. */
public class Surface {
    public static final int FRAME_RATE_COMPATIBILITY_FIXED_SOURCE = 1;
    boolean valid = true;
    public boolean isValid() { return valid; }
    public void setFrameRate(float rate, int how) { }
    public void release() { valid = false; }
}
