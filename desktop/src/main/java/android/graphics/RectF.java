package android.graphics;

public class RectF {
    public float left, top, right, bottom;
    public RectF() { }
    public RectF(float l, float t, float r, float b) { set(l, t, r, b); }
    public RectF(RectF r) { set(r); }
    public RectF(Rect r) { set(r.left, r.top, r.right, r.bottom); }
    public void set(float l, float t, float r, float b) { left = l; top = t; right = r; bottom = b; }
    public void set(RectF r) { set(r.left, r.top, r.right, r.bottom); }
    public void set(Rect r) { set(r.left, r.top, r.right, r.bottom); }
    public float width() { return right - left; }
    public float height() { return bottom - top; }
    public float centerX() { return (left + right) * 0.5f; }
    public float centerY() { return (top + bottom) * 0.5f; }
    public boolean isEmpty() { return left >= right || top >= bottom; }
    public boolean contains(float x, float y) { return x >= left && x < right && y >= top && y < bottom; }
    public void union(RectF r) { if (r.isEmpty()) return; if (isEmpty()) set(r); else set(Math.min(left, r.left), Math.min(top, r.top), Math.max(right, r.right), Math.max(bottom, r.bottom)); }
    public void offset(float x, float y) { left += x; right += x; top += y; bottom += y; }
    public void inset(float x, float y) { left += x; right -= x; top += y; bottom -= y; }
    io.github.humbleui.types.Rect skia() { return new io.github.humbleui.types.Rect(Math.min(left, right), Math.min(top, bottom), Math.max(left, right), Math.max(top, bottom)); }
}
