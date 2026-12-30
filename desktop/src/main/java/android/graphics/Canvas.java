package android.graphics;

import io.github.humbleui.skija.*;

public class Canvas {
    private final io.github.humbleui.skija.Canvas c;
    private final int width, height;
    private final Bitmap on;
    public Canvas(io.github.humbleui.skija.Canvas c, int w, int h) { this.c = c; width = w; height = h; on = null; }
    public Canvas(Bitmap b) { c = b.draw(); width = b.getWidth(); height = b.getHeight(); on = b; }
    public io.github.humbleui.skija.Canvas skia() { return c; }
    private io.github.humbleui.skija.Canvas c() { if (on != null) on.changed = true; return c; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public int save() { return c.save(); }
    public void restore() { c.restore(); }
    public void restoreToCount(int n) { c.restoreToCount(n); }
    public int getSaveCount() { return c.getSaveCount(); }
    public int saveLayerAlpha(float l, float t, float r, float b, int alpha) { return c.saveLayerAlpha(io.github.humbleui.types.Rect.makeLTRB(l, t, r, b), alpha); }
    public int saveLayerAlpha(RectF r, int alpha) { return c.saveLayerAlpha(r == null ? null : r.skia(), alpha); }
    public int saveLayer(RectF r, Paint p) { return c.saveLayer(r == null ? null : r.skia(), p == null ? null : p.skia()); }
    public void translate(float x, float y) { c.translate(x, y); }
    public void scale(float x, float y) { c.scale(x, y); }
    public void scale(float x, float y, float px, float py) { c.translate(px, py); c.scale(x, y); c.translate(-px, -py); }
    public void rotate(float a) { c.rotate(a); }
    public void rotate(float a, float x, float y) { c.translate(x, y); c.rotate(a); c.translate(-x, -y); }
    public void concat(Matrix m) { c.concat(m.skia()); }
    public boolean clipRect(float l, float t, float r, float b) { c.clipRect(io.github.humbleui.types.Rect.makeLTRB(l, t, Math.max(l, r), Math.max(t, b))); return true; }
    public boolean clipRect(int l, int t, int r, int b) { return clipRect((float) l, t, r, b); }
    public boolean clipRect(RectF r) { return clipRect(r.left, r.top, r.right, r.bottom); }
    public boolean clipRect(Rect r) { return clipRect((float) r.left, r.top, r.right, r.bottom); }
    public boolean clipPath(Path p) { c.clipPath(p.skia(), true); return true; }
    public void drawColor(int color) { c().drawPaint(new io.github.humbleui.skija.Paint().setColor(color)); }
    public void drawPaint(Paint p) { c().drawPaint(p.skia()); }
    public void drawPath(Path p, Paint q) { c().drawPath(p.skia(), q.skia()); }
    public void drawRect(float l, float t, float r, float b, Paint p) { c().drawRect(new RectF(l, t, r, b).skia(), p.skia()); }
    public void drawRect(RectF r, Paint p) { c().drawRect(r.skia(), p.skia()); }
    public void drawRect(Rect r, Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
    public void drawRoundRect(RectF r, float x, float y, Paint p) { c().drawRRect(io.github.humbleui.types.RRect.makeLTRB(r.left, r.top, Math.max(r.left, r.right), Math.max(r.top, r.bottom), x, y), p.skia()); }
    public void drawRoundRect(float l, float t, float r, float b, float x, float y, Paint p) { drawRoundRect(new RectF(l, t, r, b), x, y, p); }
    public void drawOval(RectF r, Paint p) { c().drawOval(r.skia(), p.skia()); }
    public void drawOval(float l, float t, float r, float b, Paint p) { drawOval(new RectF(l, t, r, b), p); }
    public void drawCircle(float x, float y, float r, Paint p) { if (r > 0) c().drawCircle(x, y, r, p.skia()); }
    public void drawArc(RectF r, float from, float sweep, boolean center, Paint p) { c().drawArc(r.left, r.top, r.right, r.bottom, from, sweep, center, p.skia()); }
    public void drawArc(float l, float t, float r, float b, float from, float sweep, boolean center, Paint p) { c().drawArc(l, t, r, b, from, sweep, center, p.skia()); }
    public void drawLine(float a, float b, float x, float y, Paint p) { c().drawLine(a, b, x, y, asLine(p)); }
    public void drawPoint(float x, float y, Paint p) { c().drawPoint(x, y, p.skia()); }
    private static io.github.humbleui.skija.Paint asLine(Paint p) { return p.skia().setMode(PaintMode.STROKE); }
    public void drawText(String s, float x, float y, Paint p) { p.drawText(c(), s, x, y); }
    public void drawText(CharSequence s, int start, int end, float x, float y, Paint p) { p.drawText(c(), s.subSequence(start, end).toString(), x, y); }
    public void drawText(String s, int start, int end, float x, float y, Paint p) { p.drawText(c(), s.substring(start, end), x, y); }
    public void drawBitmap(Bitmap b, float x, float y, Paint p) { drawBitmap(b, null, new RectF(x, y, x + b.getWidth(), y + b.getHeight()), p); }
    public void drawBitmap(Bitmap b, Rect from, Rect to, Paint p) { drawBitmap(b, from, new RectF(to), p); }
    public void drawBitmap(Bitmap b, Rect from, RectF to, Paint p) {
        io.github.humbleui.types.Rect src = from == null ? io.github.humbleui.types.Rect.makeWH(b.getWidth(), b.getHeight()) : io.github.humbleui.types.Rect.makeLTRB(from.left, from.top, from.right, from.bottom);
        c().drawImageRect(b.skia(), src, to.skia(), p != null && p.isFilterBitmap() ? SamplingMode.LINEAR : SamplingMode.DEFAULT, p == null ? null : p.skia(), true);
    }
}
