package android.view.animation;

public class AccelerateInterpolator implements Interpolator { private final float f; public AccelerateInterpolator() { this(1); } public AccelerateInterpolator(float f) { this.f = f; } @Override public float getInterpolation(float t) { return (float) Math.pow(t, 2 * f); } }
