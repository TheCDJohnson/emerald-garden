package android.widget;

import android.content.Context;
import android.graphics.*;
import android.view.*;

public class ScrollView extends FrameLayout {
    private boolean fill, dragging;
    private float lastY, downY, speed;
    private long lastAt;
    private int goal = -1;
    public ScrollView(Context c) { super(c); setFocusable(true); setDescendantFocusability(FOCUS_AFTER_DESCENDANTS); }
    public void setFillViewport(boolean on) { fill = on; requestLayout(); }
    public boolean isFillViewport() { return fill; }
    public void setVerticalScrollBarEnabled(boolean on) { }
    public void setOverScrollMode(int m) { }
    @Override protected void measureChildWithMargins(View v, int w, int usedW, int h, int usedH) {
        MarginLayoutParams p = (MarginLayoutParams) v.getLayoutParams();
        v.measure(getChildMeasureSpec(w, mPaddingLeft + mPaddingRight + p.leftMargin + p.rightMargin, p.width), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }
    @Override protected void onMeasure(int ws, int hs) {
        super.onMeasure(ws, hs);
        if (!fill || MeasureSpec.getMode(hs) == MeasureSpec.UNSPECIFIED || getChildCount() == 0) return;
        View v = getChildAt(0);
        LayoutParams p = (LayoutParams) v.getLayoutParams();
        int room = getMeasuredHeight() - mPaddingTop - mPaddingBottom - p.topMargin - p.bottomMargin;
        if (v.getMeasuredHeight() < room) v.measure(getChildMeasureSpec(ws, mPaddingLeft + mPaddingRight + p.leftMargin + p.rightMargin, p.width), MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY));
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { super.onLayout(changed, l, t, r, b); scrollTo(0, getScrollY()); }
    @Override public boolean canScrollVertically(int way) { return way < 0 ? getScrollY() > 0 : getScrollY() < range(); }
    private int range() { return getChildCount() == 0 ? 0 : Math.max(0, getChildAt(0).getHeight() - (getHeight() - mPaddingTop - mPaddingBottom)); }
    @Override public void scrollTo(int x, int y) { super.scrollTo(x, Math.max(0, Math.min(range(), y))); }
    public void smoothScrollTo(int x, int y) { goal = Math.max(0, Math.min(range(), y)); postOnAnimation(this::glide); }
    public void smoothScrollBy(int x, int y) { smoothScrollTo(x, (goal >= 0 ? goal : getScrollY()) + y); }
    public boolean fullScroll(int way) { smoothScrollTo(0, way == FOCUS_UP ? 0 : range()); return true; }
    private void glide() {
        if (goal < 0) return;
        int left = goal - getScrollY();
        if (Math.abs(left) < 2) { scrollTo(0, goal); goal = -1; return; }
        scrollTo(0, getScrollY() + (int) (Math.signum(left) * Math.max(1, Math.abs(left) * 0.28f)));
        postOnAnimation(this::glide);
    }
    /** What a controller selects comes into sight. */
    @Override public void requestChildFocus(View child, View f) {
        if (getHeight() == 0) return;
        int[] a = new int[2], b = new int[2];
        getLocationInWindow(a); f.getLocationInWindow(b);
        int top = b[1] - a[1] + getScrollY(), bottom = top + f.getHeight(), edge = Math.min(getHeight() / 8, 90);
        int from = goal >= 0 ? goal : getScrollY();
        if (top - edge < from) smoothScrollTo(0, top - edge); else if (bottom + edge > from + getHeight()) smoothScrollTo(0, bottom + edge - getHeight());
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) { return super.dispatchKeyEvent(e) || onKeyAfterChild(e); }
    @Override protected boolean onKeyAfterChild(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN || range() == 0) return false;
        int way = e.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP ? FOCUS_UP : e.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN ? FOCUS_DOWN : 0;
        if (way == 0) return false;
        View f = findFocus(), next = f == null || f == this ? null : f.focusSearch(way);
        if (next != null) return false;
        int to = Math.max(0, Math.min(range(), (goal >= 0 ? goal : getScrollY()) + (way == FOCUS_UP ? -1 : 1) * getHeight() / 3));
        if (to == getScrollY()) return false;
        smoothScrollTo(0, to);
        return true;
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> { downY = lastY = e.getY(); dragging = false; speed = 0; goal = -1; lastAt = e.getEventTime(); }
            case MotionEvent.ACTION_MOVE -> { if (range() > 0 && Math.abs(e.getY() - downY) > 20) { dragging = true; lastY = e.getY(); } }
            default -> { }
        }
        return dragging;
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (range() == 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE -> { float by = lastY - e.getY(); long dt = Math.max(1, e.getEventTime() - lastAt); speed = speed * 0.5f + by / dt * 0.5f; lastAt = e.getEventTime(); lastY = e.getY(); scrollBy(0, Math.round(by)); }
            case MotionEvent.ACTION_UP -> { if (Math.abs(speed) > 0.3f) smoothScrollBy(0, (int) (speed * 260)); dragging = false; }
            case MotionEvent.ACTION_CANCEL -> dragging = false;
            default -> { }
        }
        return true;
    }
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_SCROLL || range() == 0) return super.onGenericMotionEvent(e);
        smoothScrollBy(0, Math.round(-e.getAxisValue(MotionEvent.AXIS_VSCROLL) * getHeight() / 6f));
        return true;
    }
    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        int range = range(), h = getHeight();
        if (range == 0) return;
        Paint p = new Paint(1); p.setColor(0x66FFFFFF);
        float long_ = (float) h * h / (h + range), y = getScrollY() + (h - long_) * getScrollY() / range;
        c.drawRect(getWidth() - 9, y, getWidth() - 3, y + long_, p);
    }
}
