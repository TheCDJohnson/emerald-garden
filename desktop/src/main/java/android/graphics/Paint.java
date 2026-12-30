package android.graphics;

import io.github.humbleui.skija.*;
import io.github.humbleui.skija.Font;
import java.util.*;

public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1, FILTER_BITMAP_FLAG = 2, DITHER_FLAG = 4, SUBPIXEL_TEXT_FLAG = 128;
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    public enum Cap { BUTT, ROUND, SQUARE }
    public enum Join { MITER, ROUND, BEVEL }
    public enum Align { LEFT, CENTER, RIGHT }
    public static class FontMetrics { public float top, ascent, descent, bottom, leading; }
    public static class FontMetricsInt { public int top, ascent, descent, bottom, leading; }

    private int color = 0xFF000000;
    private Style style = Style.FILL;
    private Cap cap = Cap.BUTT;
    private Join join = Join.MITER;
    private Align align = Align.LEFT;
    private float width, textSize = 12, miter = 4, shadowR, shadowX, shadowY;
    private int shadowColor;
    private boolean aa, filter = true;
    private Shader shader;
    private PathEffect effect;
    private ColorFilter colorFilter;
    private Typeface face = Typeface.DEFAULT;
    private io.github.humbleui.skija.Paint made;
    private final Map<io.github.humbleui.skija.Typeface, Font> fonts = new IdentityHashMap<>(4);

    public Paint() { }
    public Paint(int flags) { aa = (flags & 1) != 0; }
    public Paint(Paint p) { set(p); }
    public void set(Paint p) {
        color = p.color; style = p.style; cap = p.cap; join = p.join; align = p.align; width = p.width; textSize = p.textSize; miter = p.miter; aa = p.aa; filter = p.filter;
        shader = p.shader; effect = p.effect; colorFilter = p.colorFilter; face = p.face; shadowR = p.shadowR; shadowX = p.shadowX; shadowY = p.shadowY; shadowColor = p.shadowColor;
        made = null; fonts.clear();
    }
    public void reset() { set(new Paint()); }

    io.github.humbleui.skija.Paint skia() {
        if (made == null) made = new io.github.humbleui.skija.Paint();
        made.setAntiAlias(aa).setColor(color).setStrokeWidth(width).setStrokeMiter(miter)
            .setMode(style == Style.FILL ? PaintMode.FILL : style == Style.STROKE ? PaintMode.STROKE : PaintMode.STROKE_AND_FILL)
            .setStrokeCap(cap == Cap.BUTT ? PaintStrokeCap.BUTT : cap == Cap.ROUND ? PaintStrokeCap.ROUND : PaintStrokeCap.SQUARE)
            .setStrokeJoin(join == Join.MITER ? PaintStrokeJoin.MITER : join == Join.ROUND ? PaintStrokeJoin.ROUND : PaintStrokeJoin.BEVEL)
            .setShader(shader == null ? null : shader.skia).setPathEffect(effect == null ? null : effect.skia).setColorFilter(colorFilter == null ? null : colorFilter.skia);
        return made;
    }

    private Font font(io.github.humbleui.skija.Typeface t) {
        return fonts.computeIfAbsent(t, k -> new Font(k, textSize).setSubpixel(true).setEdging(FontEdging.ANTI_ALIAS).setHinting(FontHinting.NONE).setBaselineSnapped(false).setMetricsLinear(true));
    }

    private static final class Key {
        final io.github.humbleui.skija.Typeface t; final float size; final String s;
        Key(io.github.humbleui.skija.Typeface t, float size, String s) { this.t = t; this.size = size; this.s = s; }
        @Override public int hashCode() { return s.hashCode() * 31 + Float.hashCode(size) + System.identityHashCode(t); }
        @Override public boolean equals(Object o) { return o instanceof Key k && k.t == t && k.size == size && k.s.equals(s); }
    }
    private static final Map<Key, TextLine> lines = new LinkedHashMap<>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, TextLine> e) { return size() > 2000; }
    };
    private TextLine line(io.github.humbleui.skija.Typeface t, String s) {
        synchronized (lines) { return lines.computeIfAbsent(new Key(t, textSize, s), k -> TextLine.make(s, font(t))); }
    }
    private interface Run { void on(TextLine line, float x); }
    /** Splits the text where another font has to draw. Gives how wide it is. */
    private float runs(String s, Run run) {
        float x = 0;
        for (int i = 0; i < s.length(); ) {
            io.github.humbleui.skija.Typeface t = face.forChar(s.codePointAt(i));
            int j = i;
            while (j < s.length()) { int c = s.codePointAt(j); if (face.forChar(c) != t) break; j += Character.charCount(c); }
            TextLine line = line(t, s.substring(i, j));
            if (run != null) run.on(line, x);
            x += line.getWidth();
            i = j;
        }
        return x;
    }
    void drawText(io.github.humbleui.skija.Canvas c, String s, float x, float y) {
        if (s.isEmpty()) return;
        float left = align == Align.LEFT ? x : x - runs(s, null) * (align == Align.CENTER ? 0.5f : 1);
        if ((shadowColor >>> 24) != 0) {
            try (io.github.humbleui.skija.Paint p = new io.github.humbleui.skija.Paint()) {
                p.setAntiAlias(true).setColor(shadowColor);
                if (shadowR > 0) p.setMaskFilter(MaskFilter.makeBlur(FilterBlurMode.NORMAL, shadowR * 0.57735f + 0.5f));
                runs(s, (line, at) -> c.drawTextLine(line, left + at + shadowX, y + shadowY, p));
            }
        }
        io.github.humbleui.skija.Paint p = skia();
        runs(s, (line, at) -> c.drawTextLine(line, left + at, y, p));
    }

    public float measureText(String s) { return runs(s, null); }
    public float measureText(CharSequence s, int start, int end) { return measureText(s.subSequence(start, end).toString()); }
    public float measureText(String s, int start, int end) { return measureText(s.substring(start, end)); }
    public void getTextBounds(String s, int start, int end, Rect out) {
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        runs(s.substring(start, end), (line, x) -> {
            try (TextBlob blob = line.getTextBlob()) {
                if (blob == null) return;
                io.github.humbleui.types.Rect r = blob.getTightBounds();
                b[0] = Math.min(b[0], r.getLeft() + x); b[1] = Math.min(b[1], r.getTop()); b[2] = Math.max(b[2], r.getRight() + x); b[3] = Math.max(b[3], r.getBottom());
            }
        });
        if (b[0] > b[2]) out.set(0, 0, 0, 0); else out.set((int) Math.floor(b[0]), (int) Math.floor(b[1]), (int) Math.ceil(b[2]), (int) Math.ceil(b[3]));
    }
    public FontMetrics getFontMetrics() { FontMetrics m = new FontMetrics(); getFontMetrics(m); return m; }
    public float getFontMetrics(FontMetrics m) {
        // The numbers that Android gives for Roboto, whatever the file of the font says.
        m.top = -1.05615234375f * textSize; m.ascent = -0.927734375f * textSize; m.descent = 0.244140625f * textSize; m.bottom = 0.27099609375f * textSize; m.leading = 0;
        return m.descent - m.ascent;
    }
    public FontMetricsInt getFontMetricsInt() { FontMetricsInt m = new FontMetricsInt(); getFontMetricsInt(m); return m; }
    public int getFontMetricsInt(FontMetricsInt m) {
        FontMetrics f = getFontMetrics();
        m.top = (int) Math.floor(f.top); m.ascent = Math.round(f.ascent); m.descent = Math.round(f.descent); m.bottom = (int) Math.ceil(f.bottom); m.leading = 0;
        return m.descent - m.ascent;
    }
    public float ascent() { return getFontMetrics().ascent; }
    public float descent() { return getFontMetrics().descent; }

    public int getColor() { return color; }
    public void setColor(int c) { color = c; }
    public int getAlpha() { return color >>> 24; }
    public void setAlpha(int a) { color = color & 0xFFFFFF | a << 24; }
    public Style getStyle() { return style; }
    public void setStyle(Style s) { style = s; }
    public float getStrokeWidth() { return width; }
    public void setStrokeWidth(float w) { width = w; }
    public Cap getStrokeCap() { return cap; }
    public void setStrokeCap(Cap c) { cap = c; }
    public Join getStrokeJoin() { return join; }
    public void setStrokeJoin(Join j) { join = j; }
    public void setStrokeMiter(float m) { miter = m; }
    public Align getTextAlign() { return align; }
    public void setTextAlign(Align a) { align = a; }
    public float getTextSize() { return textSize; }
    public void setTextSize(float s) { if (s != textSize) { textSize = s; fonts.clear(); } }
    public Typeface getTypeface() { return face; }
    public Typeface setTypeface(Typeface t) { face = t == null ? Typeface.DEFAULT : t; return face; }
    public Shader getShader() { return shader; }
    public Shader setShader(Shader s) { shader = s; return s; }
    public PathEffect getPathEffect() { return effect; }
    public PathEffect setPathEffect(PathEffect e) { effect = e; return e; }
    public ColorFilter getColorFilter() { return colorFilter; }
    public ColorFilter setColorFilter(ColorFilter f) { colorFilter = f; return f; }
    public boolean isAntiAlias() { return aa; }
    public void setAntiAlias(boolean on) { aa = on; }
    public boolean isFilterBitmap() { return filter; }
    public void setFilterBitmap(boolean on) { filter = on; }
    public void setShadowLayer(float r, float x, float y, int color) { shadowR = r; shadowX = x; shadowY = y; shadowColor = color; }
}
