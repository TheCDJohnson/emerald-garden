package android.graphics;

public class Shader {
    public enum TileMode { CLAMP, REPEAT, MIRROR, DECAL }
    io.github.humbleui.skija.Shader skia;
    static io.github.humbleui.skija.GradientStyle style(TileMode t) {
        return new io.github.humbleui.skija.GradientStyle(io.github.humbleui.skija.FilterTileMode.valueOf(t.name()), true, null);
    }
}
