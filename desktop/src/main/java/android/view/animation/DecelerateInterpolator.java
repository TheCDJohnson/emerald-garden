package android.view.animation;

public class DecelerateInterpolator implements Interpolator { private final float f; public DecelerateInterpolator() { this(1); } public DecelerateInterpolator(float f) { this.f = f; } @Override public float getInterpolation(float t) { return (float) (1 - Math.pow(1 - t, 2 * f)); } }
