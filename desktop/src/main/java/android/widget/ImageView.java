package android.widget;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;

public class ImageView extends View {
    public enum ScaleType { FIT_XY, FIT_START, FIT_CENTER, FIT_END, CENTER, CENTER_CROP, CENTER_INSIDE }
    private Drawable d;
    private ScaleType type = ScaleType.FIT_CENTER;
    private float alpha = 1;
    public ImageView(Context c) { super(c); }
    public void setImageDrawable(Drawable d) { this.d = d; requestLayout(); invalidate(); }
    public Drawable getDrawable() { return d; }
    public void setImageResource(int id) { setImageDrawable(getContext().getDrawable(id)); }
    public void setImageBitmap(Bitmap b) {
        setImageDrawable(b == null ? null : new Drawable() {
            private final Paint p = new Paint(3);
            @Override public void draw(Canvas c) { c.drawBitmap(b, null, getBounds(), p); }
            @Override public void setAlpha(int a) { p.setAlpha(a); }
            @Override public void setColorFilter(ColorFilter f) { }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
            @Override public int getIntrinsicWidth() { return b.getWidth(); }
            @Override public int getIntrinsicHeight() { return b.getHeight(); }
        });
    }
    public ScaleType getScaleType() { return type; }
    public void setScaleType(ScaleType t) { type = t; invalidate(); }
    public void setImageAlpha(int a) { if (d != null) d.setAlpha(a); }
    public void setAdjustViewBounds(boolean on) { }
    @Override protected void onMeasure(int ws, int hs) {
        int w = d == null ? 0 : Math.max(0, d.getIntrinsicWidth()), h = d == null ? 0 : Math.max(0, d.getIntrinsicHeight());
        setMeasuredDimension(resolveSize(Math.max(w + mPaddingLeft + mPaddingRight, getSuggestedMinimumWidth()), ws), resolveSize(Math.max(h + mPaddingTop + mPaddingBottom, getSuggestedMinimumHeight()), hs));
    }
    @Override protected void onDraw(Canvas c) {
        if (d == null) return;
        int w = getWidth() - mPaddingLeft - mPaddingRight, h = getHeight() - mPaddingTop - mPaddingBottom, iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        if (w <= 0 || h <= 0) return;
        if (iw <= 0 || ih <= 0 || type == ScaleType.FIT_XY) { iw = w; ih = h; }
        float s = type == ScaleType.CENTER ? 1 : type == ScaleType.CENTER_CROP ? Math.max((float) w / iw, (float) h / ih) : Math.min((float) w / iw, (float) h / ih);
        if (type == ScaleType.CENTER_INSIDE) s = Math.min(1, s);
        c.save();
        c.clipRect(mPaddingLeft, mPaddingTop, mPaddingLeft + w, mPaddingTop + h);
        c.translate(mPaddingLeft + (w - iw * s) / 2, mPaddingTop + (h - ih * s) / 2);
        c.scale(s, s);
        d.setBounds(0, 0, iw, ih);
        d.draw(c);
        c.restore();
    }
}
