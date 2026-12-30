package android.view;

import android.content.Context;
import android.graphics.*;
import java.util.*;

public abstract class ViewGroup extends View implements ViewParent {
    public static final int FOCUS_BEFORE_DESCENDANTS = 0x20000, FOCUS_AFTER_DESCENDANTS = 0x40000, FOCUS_BLOCK_DESCENDANTS = 0x60000;
    public static class LayoutParams {
        public static final int MATCH_PARENT = -1, WRAP_CONTENT = -2;
        public int width, height;
        public LayoutParams(int w, int h) { width = w; height = h; }
        public LayoutParams(LayoutParams p) { width = p.width; height = p.height; }
    }
    public static class MarginLayoutParams extends LayoutParams {
        public int leftMargin, topMargin, rightMargin, bottomMargin;
        public MarginLayoutParams(int w, int h) { super(w, h); }
        public MarginLayoutParams(LayoutParams p) { super(p); if (p instanceof MarginLayoutParams m) setMargins(m.leftMargin, m.topMargin, m.rightMargin, m.bottomMargin); }
        public void setMargins(int l, int t, int r, int b) { leftMargin = l; topMargin = t; rightMargin = r; bottomMargin = b; }
        public int getMarginStart() { return leftMargin; }
        public void setMarginStart(int m) { leftMargin = m; }
        public int getMarginEnd() { return rightMargin; }
        public void setMarginEnd(int m) { rightMargin = m; }
    }
    private final ArrayList<View> children = new ArrayList<>();
    private boolean clipChildren = true, clipPadding = true, keep;
    private int descendants = FOCUS_BEFORE_DESCENDANTS;
    private View target;

    public ViewGroup(Context c) { super(c); }
    public int getChildCount() { return children.size(); }
    public View getChildAt(int i) { return i < 0 || i >= children.size() ? null : children.get(i); }
    public int indexOfChild(View v) { return children.indexOf(v); }
    public void addView(View v) { addView(v, -1); }
    public void addView(View v, int at) { LayoutParams p = v.getLayoutParams(); addView(v, at, p == null ? generateDefaultLayoutParams() : p); }
    public void addView(View v, int w, int h) { LayoutParams p = generateDefaultLayoutParams(); p.width = w; p.height = h; addView(v, -1, p); }
    public void addView(View v, LayoutParams p) { addView(v, -1, p); }
    public void addView(View v, int at, LayoutParams p) {
        if (v.parent != null) throw new IllegalStateException("The specified child already has a parent.");
        v.setLayoutParams(checkLayoutParams(p) ? p : generateLayoutParams(p));
        children.add(at < 0 ? children.size() : at, v);
        v.parent = this;
        requestLayout();
        invalidate();
        if (attached) { v.attach(); if (v.isShown()) v.seen(true); }
        onViewAdded(v);
    }
    public void onViewAdded(View v) { }
    public void onViewRemoved(View v) { }
    public void removeView(View v) { int i = children.indexOf(v); if (i >= 0) removeViewAt(i); }
    public void removeViewAt(int i) {
        View v = children.get(i);
        if (target == v) target = null;
        boolean shown = v.isShown();
        if (attached) { v.detach(); }
        children.remove(i);
        v.parent = null;
        if (shown) v.seen(false);
        requestLayout();
        invalidate();
        onViewRemoved(v);
    }
    public void removeAllViews() { while (!children.isEmpty()) removeViewAt(children.size() - 1); }
    public void bringChildToFront(View v) { if (children.remove(v)) { children.add(v); requestLayout(); invalidate(); } }
    protected LayoutParams generateDefaultLayoutParams() { return new LayoutParams(-2, -2); }
    protected LayoutParams generateLayoutParams(LayoutParams p) { return p; }
    protected boolean checkLayoutParams(LayoutParams p) { return p != null; }
    @Override @SuppressWarnings("unchecked") public <T extends View> T findViewById(int id) { if (this.id == id) return (T) this; for (View v : children) { T t = v.findViewById(id); if (t != null) return t; } return null; }

    public static int getChildMeasureSpec(int spec, int padding, int want) {
        int mode = MeasureSpec.getMode(spec), size = Math.max(0, MeasureSpec.getSize(spec) - padding);
        if (want >= 0) return MeasureSpec.makeMeasureSpec(want, MeasureSpec.EXACTLY);
        if (mode == MeasureSpec.EXACTLY) return MeasureSpec.makeMeasureSpec(size, want == -1 ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST);
        return MeasureSpec.makeMeasureSpec(size, mode);
    }
    protected void measureChild(View v, int w, int h) { LayoutParams p = v.getLayoutParams(); v.measure(getChildMeasureSpec(w, mPaddingLeft + mPaddingRight, p.width), getChildMeasureSpec(h, mPaddingTop + mPaddingBottom, p.height)); }
    protected void measureChildren(int w, int h) { for (View v : children) if (v.visibility != GONE) measureChild(v, w, h); }
    protected void measureChildWithMargins(View v, int w, int usedW, int h, int usedH) {
        MarginLayoutParams p = (MarginLayoutParams) v.getLayoutParams();
        v.measure(getChildMeasureSpec(w, mPaddingLeft + mPaddingRight + p.leftMargin + p.rightMargin + usedW, p.width), getChildMeasureSpec(h, mPaddingTop + mPaddingBottom + p.topMargin + p.bottomMargin + usedH, p.height));
    }
    @Override protected abstract void onLayout(boolean changed, int l, int t, int r, int b);

    public void setClipChildren(boolean on) { clipChildren = on; }
    public boolean getClipChildren() { return clipChildren; }
    public boolean shouldDelayChildPressedState() { return true; }
    public void setClipToPadding(boolean on) { clipPadding = on; }
    @Override protected void dispatchDraw(Canvas c) { for (int i = 0; i < children.size(); i++) drawChild(c, children.get(i), 0); }
    protected boolean drawChild(Canvas c, View v, long time) { v.drawIn(c, clipChildren); return false; }
    @Override void seen(boolean on) { super.seen(on); for (View v : new ArrayList<>(children)) if (v.visibility == VISIBLE) v.seen(on); }
    @Override public void attach() { attached = true; for (View v : new ArrayList<>(children)) v.attach(); super.attach(); }
    @Override public void detach() { for (View v : new ArrayList<>(children)) v.detach(); super.detach(); }

    public void setDescendantFocusability(int how) { descendants = how; }
    public int getDescendantFocusability() { return descendants; }
    boolean blocks() { return descendants == FOCUS_BLOCK_DESCENDANTS || parent != null && parent.blocks(); }
    void childFocused(View v) { requestChildFocus(v, v); }
    public void requestChildFocus(View child, View focused) { }
    @Override public boolean hasFocus() { return findFocus() != null; }
    @Override public View findFocus() { if (isFocused()) return this; for (View v : children) { View f = v.findFocus(); if (f != null) return f; } return null; }
    @Override public boolean requestFocus(int way, Rect from) {
        if (descendants == FOCUS_BLOCK_DESCENDANTS) return super.requestFocus(way, from);
        if (descendants == FOCUS_BEFORE_DESCENDANTS && super.requestFocus(way, from)) return true;
        for (View v : children) if (v.visibility == VISIBLE && v.requestFocus(way, from)) return true;
        return descendants == FOCUS_AFTER_DESCENDANTS && super.requestFocus(way, from);
    }
    @Override public void addFocusables(ArrayList<View> to, int way, int mode) {
        if (visibility != VISIBLE) return;
        if (descendants == FOCUS_BLOCK_DESCENDANTS) { super.addFocusables(to, way, mode); return; }
        int n = to.size();
        if (descendants == FOCUS_BEFORE_DESCENDANTS) super.addFocusables(to, way, mode);
        for (View v : children) if (v.visibility == VISIBLE) v.addFocusables(to, way, mode);
        if (descendants == FOCUS_AFTER_DESCENDANTS && n == to.size()) super.addFocusables(to, way, mode);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (isFocused()) return super.dispatchKeyEvent(e);
        for (View v : new ArrayList<>(children)) if (v.hasFocus()) return v.dispatchKeyEvent(e) || onKeyAfterChild(e);
        return false;
    }
    protected boolean onKeyAfterChild(KeyEvent e) { return false; }
    @Override public void requestDisallowInterceptTouchEvent(boolean on) { keep = on; if (parent != null) parent.requestDisallowInterceptTouchEvent(on); }
    public boolean onInterceptTouchEvent(MotionEvent e) { return false; }
    private boolean under(View v, MotionEvent e) { return v.visibility == VISIBLE && e.getX() >= 0 && e.getY() >= 0 && e.getX() < v.getWidth() && e.getY() < v.getHeight(); }
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { target = null; keep = false; }
        boolean mine = a == MotionEvent.ACTION_DOWN || target != null ? !keep && onInterceptTouchEvent(e) : true;
        if (mine && target != null) { target.dispatchTouchEvent(target.toHere(e.as(MotionEvent.ACTION_CANCEL), this)); target = null; if (a != MotionEvent.ACTION_DOWN) return true; }
        if (a == MotionEvent.ACTION_DOWN && !mine) for (int i = children.size() - 1; i >= 0; i--) {
            View v = children.get(i);
            MotionEvent n = v.toHere(e, this);
            if (under(v, n) && v.dispatchTouchEvent(n)) { target = v; return true; }
        }
        View t = target;
        if (t != null) { if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) target = null; return t.dispatchTouchEvent(t.toHere(e, this)); }
        return super.dispatchTouchEvent(e);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (e.isFromSource(InputDevice.SOURCE_JOYSTICK)) { for (View v : children) if (v.hasFocus()) return v.dispatchGenericMotionEvent(e) || super.dispatchGenericMotionEvent(e); return super.dispatchGenericMotionEvent(e); }
        for (int i = children.size() - 1; i >= 0; i--) { View v = children.get(i); MotionEvent n = v.toHere(e, this); if (under(v, n) && v.dispatchGenericMotionEvent(n)) return true; }
        return super.dispatchGenericMotionEvent(e);
    }
}
