package android.graphics;

public class LinearGradient extends Shader {
    public LinearGradient(float x0, float y0, float x1, float y1, int[] colors, float[] at, TileMode tile) { skia = io.github.humbleui.skija.Shader.makeLinearGradient(x0, y0, x1, y1, colors, at, style(tile)); }
    public LinearGradient(float x0, float y0, float x1, float y1, int a, int b, TileMode tile) { this(x0, y0, x1, y1, new int[] {a, b}, null, tile); }
}
