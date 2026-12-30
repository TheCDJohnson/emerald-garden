package android.text.style;

import android.graphics.*;
import android.graphics.drawable.Drawable;

public class ImageSpan extends ReplacementSpan {
    public static final int ALIGN_BOTTOM = 0, ALIGN_BASELINE = 1, ALIGN_CENTER = 2;
    private final Drawable d;
    private final int align;
    public ImageSpan(Drawable d, int align) { this.d = d; this.align = align; }
    public ImageSpan(Drawable d) { this(d, ALIGN_BOTTOM); }
    public Drawable getDrawable() { return d; }
    @Override public int getSize(Paint p, CharSequence t, int a, int b, Paint.FontMetricsInt fm) {
        if (fm != null) { fm.ascent = Math.min(fm.ascent, -d.getBounds().bottom); fm.top = Math.min(fm.top, fm.ascent); }
        return d.getBounds().right;
    }
    @Override public void draw(Canvas c, CharSequence t, int a, int b, float x, int top, int y, int bottom, Paint p) {
        c.save();
        int h = d.getBounds().bottom;
        c.translate(x, align == ALIGN_BASELINE ? y - h : align == ALIGN_CENTER ? top + (bottom - top - h) / 2f : bottom - h);
        d.draw(c);
        c.restore();
    }
}
