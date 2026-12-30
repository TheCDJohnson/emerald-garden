package android.os;

public class Handler {
    private final Looper looper;
    public Handler() { this(Looper.getMainLooper()); }
    public Handler(Looper l) { looper = l; }
    public final boolean post(Runnable r) { return postDelayed(r, 0); }
    public final boolean postDelayed(Runnable r, long ms) { looper.add(r, SystemClock.uptimeMillis() + Math.max(0, ms), this); return true; }
    public final boolean postAtTime(Runnable r, long at) { looper.add(r, at, this); return true; }
    public final void removeCallbacks(Runnable r) { looper.remove(r, this); }
    public final void removeCallbacksAndMessages(Object token) { looper.remove(null, this); }
}
