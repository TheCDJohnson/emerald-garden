package android.view;

import android.animation.*;
import android.view.animation.Interpolator;
import java.util.*;

public class ViewPropertyAnimator {
    private interface Set { void set(float v); }
    private static final class Change { float from, to; Set set; }
    private final View v;
    private final Map<String, Change> next = new LinkedHashMap<>();
    private long duration = 300, delay;
    private Interpolator how = new android.view.animation.AccelerateDecelerateInterpolator();
    private Runnable end, start;
    private ValueAnimator now;
    private boolean asked;
    ViewPropertyAnimator(View v) { this.v = v; }
    private ViewPropertyAnimator to(String name, float from, float to, Set set) {
        Change c = new Change(); c.from = from; c.to = to; c.set = set; next.put(name, c);
        if (!asked) { asked = true; v.postOnAnimation(this::begin); }
        return this;
    }
    public ViewPropertyAnimator translationX(float x) { return to("tx", v.getTranslationX(), x, v::setTranslationX); }
    public ViewPropertyAnimator translationY(float y) { return to("ty", v.getTranslationY(), y, v::setTranslationY); }
    public ViewPropertyAnimator scaleX(float x) { return to("sx", v.getScaleX(), x, v::setScaleX); }
    public ViewPropertyAnimator scaleY(float y) { return to("sy", v.getScaleY(), y, v::setScaleY); }
    public ViewPropertyAnimator alpha(float a) { return to("a", v.getAlpha(), a, v::setAlpha); }
    public ViewPropertyAnimator rotation(float r) { return to("r", v.getRotation(), r, v::setRotation); }
    public ViewPropertyAnimator setDuration(long ms) { duration = ms; return this; }
    public ViewPropertyAnimator setStartDelay(long ms) { delay = ms; return this; }
    public ViewPropertyAnimator setInterpolator(Interpolator i) { how = i; return this; }
    public ViewPropertyAnimator withLayer() { return this; }
    public ViewPropertyAnimator withEndAction(Runnable r) { end = r; return this; }
    public ViewPropertyAnimator withStartAction(Runnable r) { start = r; return this; }
    public ViewPropertyAnimator setListener(Animator.AnimatorListener l) { return this; }
    public void start() { begin(); }
    private void begin() {
        if (!asked && next.isEmpty()) return;
        asked = false;
        List<Change> all = new ArrayList<>(next.values());
        next.clear();
        if (now != null) { ValueAnimator old = now; now = null; old.cancel(); }
        Runnable last = end; end = null;
        if (start != null) { start.run(); start = null; }
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        a.setDuration(duration); a.setStartDelay(delay); a.setInterpolator(how);
        a.addUpdateListener(x -> { float t = (Float) x.getAnimatedValue(); for (Change c : all) c.set.set(c.from + (c.to - c.from) * t); });
        a.addListener(new AnimatorListenerAdapter() { @Override public void onAnimationEnd(Animator x) { if (now == a) { now = null; if (last != null) last.run(); } } });
        now = a;
        a.start();
    }
    public void cancel() { next.clear(); asked = false; end = null; if (now != null) { ValueAnimator old = now; now = null; old.cancel(); } }
}
