package android.graphics.drawable;

import android.graphics.*;

public abstract class Drawable {
    public interface Callback { void invalidateDrawable(Drawable d); }
    private final Rect bounds = new Rect();
    private Callback callback;
    private int[] state = new int[0];
    public abstract void draw(Canvas c);
    public abstract void setAlpha(int alpha);
    public abstract void setColorFilter(ColorFilter f);
    public abstract int getOpacity();
    public void setBounds(int l, int t, int r, int b) { if (bounds.left != l || bounds.top != t || bounds.right != r || bounds.bottom != b) { bounds.set(l, t, r, b); onBoundsChange(bounds); } }
    public void setBounds(Rect r) { setBounds(r.left, r.top, r.right, r.bottom); }
    protected void onBoundsChange(Rect b) { }
    public final Rect getBounds() { return bounds; }
    public int getIntrinsicWidth() { return -1; }
    public int getIntrinsicHeight() { return -1; }
    public int getMinimumWidth() { return Math.max(0, getIntrinsicWidth()); }
    public int getMinimumHeight() { return Math.max(0, getIntrinsicHeight()); }
    public final void setCallback(Callback c) { callback = c; }
    public void invalidateSelf() { if (callback != null) callback.invalidateDrawable(this); }
    public boolean isStateful() { return false; }
    public boolean setState(int[] s) { if (java.util.Arrays.equals(s, state)) return false; state = s; return onStateChange(s); }
    public int[] getState() { return state; }
    protected boolean onStateChange(int[] s) { return false; }
    public Drawable mutate() { return this; }
    public void setTint(int color) { }
}
