package android.graphics;

public class RadialGradient extends Shader {
    public RadialGradient(float x, float y, float r, int[] colors, float[] at, TileMode tile) { skia = io.github.humbleui.skija.Shader.makeRadialGradient(x, y, r, colors, at, style(tile)); }
    public RadialGradient(float x, float y, float r, int a, int b, TileMode tile) { this(x, y, r, new int[] {a, b}, null, tile); }
}
