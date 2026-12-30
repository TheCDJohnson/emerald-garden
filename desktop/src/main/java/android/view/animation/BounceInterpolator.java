package android.view.animation;

public class BounceInterpolator implements Interpolator {
    private static float b(float t) { return t * t * 8; }
    @Override public float getInterpolation(float t) { t *= 1.1226f; return t < 0.3535f ? b(t) : t < 0.7408f ? b(t - 0.54719f) + 0.7f : t < 0.9644f ? b(t - 0.8526f) + 0.9f : b(t - 1.0435f) + 0.95f; }
}
