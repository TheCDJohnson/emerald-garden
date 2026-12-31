package android.view;

public class InputDevice { public static final int SOURCE_KEYBOARD = 0x101, SOURCE_DPAD = 0x201, SOURCE_GAMEPAD = 0x401, SOURCE_TOUCHSCREEN = 0x1002, SOURCE_MOUSE = 0x2002, SOURCE_JOYSTICK = 0x1000010, SOURCE_CLASS_POINTER = 2, SOURCE_CLASS_JOYSTICK = 0x10;
    /** A keyboard is always there, and its Tab key does the same as Select. */
    public static int[] getDeviceIds() { return new int[] {1}; }
    public static InputDevice getDevice(int id) { return new InputDevice(); }
    public String getName() { return desktop.Desktop.padName(); }
    public boolean isVirtual() { return false; }
    public boolean supportsSource(int s) { return true; }
}
