package android.animation;

import android.os.SystemClock;
import android.view.Choreographer;
import android.view.animation.*;
import java.util.*;

public class ValueAnimator extends Animator {
    public static final int INFINITE = -1, RESTART = 1, REVERSE = 2;
    public interface AnimatorUpdateListener { void onAnimationUpdate(ValueAnimator a); }
    private final float[] values;
    private final boolean whole;
    private final List<AnimatorUpdateListener> updates = new ArrayList<>();
    private Interpolator how = new AccelerateDecelerateInterpolator();
    private long duration = 300, delay, from;
    private int repeat, mode = RESTART;
    private boolean running;
    private float at;
    private final Choreographer.FrameCallback frame = t -> step();
    private ValueAnimator(boolean whole, float... v) { this.whole = whole; values = v; }
    public static ValueAnimator ofFloat(float... v) { return new ValueAnimator(false, v); }
    public static ValueAnimator ofInt(int... v) { float[] f = new float[v.length]; for (int i = 0; i < f.length; i++) f[i] = v[i]; return new ValueAnimator(true, f); }
    public static boolean areAnimatorsEnabled() { return desktop.Desktop.moves; }
    public ValueAnimator setDuration(long ms) { duration = ms; return this; }
    public long getDuration() { return duration; }
    public void setStartDelay(long ms) { delay = ms; }
    public void setInterpolator(Interpolator i) { how = i == null ? new LinearInterpolator() : i; }
    public Interpolator getInterpolator() { return how; }
    public void setRepeatCount(int n) { repeat = n; }
    public int getRepeatCount() { return repeat; }
    public void setRepeatMode(int m) { mode = m; }
    public int getRepeatMode() { return mode; }
    public void addUpdateListener(AnimatorUpdateListener l) { updates.add(l); }
    public Object getAnimatedValue() {
        float p = at * (values.length - 1);
        int i = Math.max(0, Math.min(values.length - 2, (int) p));
        float v = values.length == 1 ? values[0] : values[i] + (values[i + 1] - values[i]) * (p - i);
        if (whole) return (int) v; else return v;
    }
    public float getAnimatedFraction() { return at; }
    @Override public boolean isRunning() { return running; }
    public boolean isStarted() { return running; }
    @Override public void start() {
        running = true;
        from = SystemClock.uptimeMillis() + delay;
        for (AnimatorListener l : new ArrayList<>(listeners)) l.onAnimationStart(this);
        if (delay == 0) set(0);
        Choreographer.getInstance().postFrameCallback(frame);
    }
    private void set(float t) { at = how.getInterpolation(t); for (AnimatorUpdateListener l : new ArrayList<>(updates)) l.onAnimationUpdate(this); }
    private void step() {
        if (!running) return;
        long now = SystemClock.uptimeMillis() - from;
        if (now >= 0) {
            float t = duration <= 0 ? repeat + 1 : (float) now / duration;
            if (repeat >= 0 && t >= repeat + 1) { set(mode == REVERSE && repeat % 2 == 1 ? 0 : 1); stop(); return; }
            int turn = (int) t;
            float part = t - turn;
            set(mode == REVERSE && turn % 2 == 1 ? 1 - part : part);
        }
        if (running) Choreographer.getInstance().postFrameCallback(frame);
    }
    private void stop() { running = false; Choreographer.getInstance().removeFrameCallback(frame); for (AnimatorListener l : new ArrayList<>(listeners)) l.onAnimationEnd(this); }
    @Override public void cancel() { if (!running) return; for (AnimatorListener l : new ArrayList<>(listeners)) l.onAnimationCancel(this); stop(); }
    @Override public void end() { if (running) { set(1); stop(); } }
}
