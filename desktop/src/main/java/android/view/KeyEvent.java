package android.view;

public class KeyEvent extends InputEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1;
    public static final int KEYCODE_UNKNOWN = 0, KEYCODE_HOME = 3, KEYCODE_BACK = 4, KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20, KEYCODE_DPAD_LEFT = 21, KEYCODE_DPAD_RIGHT = 22, KEYCODE_DPAD_CENTER = 23,
        KEYCODE_VOLUME_UP = 24, KEYCODE_VOLUME_DOWN = 25, KEYCODE_A = 29, KEYCODE_C = 31, KEYCODE_S = 47, KEYCODE_X = 52, KEYCODE_Z = 54, KEYCODE_TAB = 61, KEYCODE_SPACE = 62, KEYCODE_ENTER = 66, KEYCODE_DEL = 67,
        KEYCODE_MENU = 82, KEYCODE_BUTTON_A = 96, KEYCODE_BUTTON_B = 97, KEYCODE_BUTTON_C = 98, KEYCODE_BUTTON_X = 99, KEYCODE_BUTTON_Y = 100, KEYCODE_BUTTON_Z = 101, KEYCODE_BUTTON_L1 = 102, KEYCODE_BUTTON_R1 = 103,
        KEYCODE_BUTTON_L2 = 104, KEYCODE_BUTTON_R2 = 105, KEYCODE_BUTTON_THUMBL = 106, KEYCODE_BUTTON_THUMBR = 107, KEYCODE_BUTTON_START = 108, KEYCODE_BUTTON_SELECT = 109, KEYCODE_BUTTON_MODE = 110, KEYCODE_ESCAPE = 111, KEYCODE_NUMPAD_ENTER = 160;
    private final int action, code, repeat;
    private final long time = android.os.SystemClock.uptimeMillis();
    public KeyEvent(int action, int code) { this(action, code, 0); }
    public KeyEvent(int action, int code, int repeat) { this.action = action; this.code = code; this.repeat = repeat; source = code >= 96 && code <= 110 ? InputDevice.SOURCE_GAMEPAD : InputDevice.SOURCE_KEYBOARD; }
    public KeyEvent(long down, long at, int action, int code, int repeat) { this(action, code, repeat); }
    public int getAction() { return action; }
    public int getKeyCode() { return code; }
    public int getRepeatCount() { return repeat; }
    public boolean isCanceled() { return false; }
    public boolean isLongPress() { return false; }
    public long getEventTime() { return time; }
    public static boolean isGamepadButton(int code) { return code >= 96 && code <= 110; }
}
