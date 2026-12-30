package android.view;

public class MotionEvent extends InputEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3, ACTION_POINTER_DOWN = 5, ACTION_POINTER_UP = 6, ACTION_HOVER_MOVE = 7, ACTION_SCROLL = 8, ACTION_MASK = 255, ACTION_POINTER_INDEX_SHIFT = 8;
    public static final int AXIS_X = 0, AXIS_Y = 1, AXIS_VSCROLL = 9, AXIS_Z = 11, AXIS_RX = 12, AXIS_RY = 13, AXIS_RZ = 14, AXIS_HAT_X = 15, AXIS_HAT_Y = 16, AXIS_LTRIGGER = 17, AXIS_RTRIGGER = 18, AXIS_GAS = 22, AXIS_BRAKE = 23;
    private final int action;
    private float x, y;
    private final long time;
    private final float[] axes = new float[32];
    private MotionEvent(int action, float x, float y, int source, long time) { this.action = action; this.x = x; this.y = y; this.source = source; this.time = time; }
    public static MotionEvent touch(int action, float x, float y) { return new MotionEvent(action, x, y, InputDevice.SOURCE_TOUCHSCREEN, android.os.SystemClock.uptimeMillis()); }
    public static MotionEvent stick() { return new MotionEvent(ACTION_MOVE, 0, 0, InputDevice.SOURCE_JOYSTICK, android.os.SystemClock.uptimeMillis()); }
    public static MotionEvent wheel(float x, float y, float by) { MotionEvent e = new MotionEvent(ACTION_SCROLL, x, y, InputDevice.SOURCE_MOUSE, android.os.SystemClock.uptimeMillis()); e.axes[AXIS_VSCROLL] = by; return e; }
    public static MotionEvent obtain(MotionEvent e) { MotionEvent n = new MotionEvent(e.action, e.x, e.y, e.source, e.time); System.arraycopy(e.axes, 0, n.axes, 0, 32); return n; }
    public static MotionEvent obtain(long down, long at, int action, float x, float y, int meta) { return new MotionEvent(action, x, y, InputDevice.SOURCE_TOUCHSCREEN, at); }
    MotionEvent as(int action) { MotionEvent n = new MotionEvent(action, x, y, source, time); return n; }
    public MotionEvent with(int axis, float v) { axes[axis] = v; return this; }
    public void recycle() { }
    public int getAction() { return action; }
    public int getActionMasked() { return action & ACTION_MASK; }
    public int getActionIndex() { return 0; }
    public int getPointerCount() { return 1; }
    public int getPointerId(int i) { return 0; }
    public int findPointerIndex(int id) { return id == 0 ? 0 : -1; }
    public float getX() { return x; }
    public float getY() { return y; }
    public float getX(int i) { return x; }
    public float getY(int i) { return y; }
    public float getRawX() { return x; }
    public float getRawY() { return y; }
    public long getEventTime() { return time; }
    public long getDownTime() { return time; }
    public float getAxisValue(int a) { return source == InputDevice.SOURCE_JOYSTICK || a > 1 ? axes[a] : a == 0 ? x : y; }
    public void offsetLocation(float dx, float dy) { x += dx; y += dy; }
    void scaleLocation(float sx, float sy) { x /= sx; y /= sy; }
}
