package android.view;

public interface WindowManager {
    class LayoutParams extends ViewGroup.LayoutParams {
        public static final int FLAG_NOT_FOCUSABLE = 8, FLAG_KEEP_SCREEN_ON = 128, LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES = 1;
        public int layoutInDisplayCutoutMode;
        public LayoutParams() { super(-1, -1); }
    }
    class InvalidDisplayException extends RuntimeException { }
    Display getDefaultDisplay();
}
