package android.view;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import java.util.*;

public class View implements Drawable.Callback {
    public static final int VISIBLE = 0, INVISIBLE = 4, GONE = 8, FOCUS_LEFT = 17, FOCUS_UP = 33, FOCUS_RIGHT = 66, FOCUS_DOWN = 130, FOCUS_FORWARD = 2, FOCUS_BACKWARD = 1, FOCUSABLES_ALL = 0, FOCUSABLES_TOUCH_MODE = 1, NO_ID = -1;
    public static final int IMPORTANT_FOR_ACCESSIBILITY_AUTO = 0, IMPORTANT_FOR_ACCESSIBILITY_YES = 1, IMPORTANT_FOR_ACCESSIBILITY_NO = 2, IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS = 4, ACCESSIBILITY_LIVE_REGION_POLITE = 1, LAYER_TYPE_NONE = 0, LAYER_TYPE_SOFTWARE = 1, LAYER_TYPE_HARDWARE = 2;
    public static final int SYSTEM_UI_FLAG_IMMERSIVE_STICKY = 4096, SYSTEM_UI_FLAG_FULLSCREEN = 4, SYSTEM_UI_FLAG_HIDE_NAVIGATION = 2, SYSTEM_UI_FLAG_LAYOUT_STABLE = 256;
    public interface OnClickListener { void onClick(View v); }
    public interface OnLongClickListener { boolean onLongClick(View v); }
    public interface OnTouchListener { boolean onTouch(View v, MotionEvent e); }
    public interface OnKeyListener { boolean onKey(View v, int code, KeyEvent e); }
    public interface OnFocusChangeListener { void onFocusChange(View v, boolean on); }
    public interface OnLayoutChangeListener { void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob); }
    public interface OnApplyWindowInsetsListener { WindowInsets onApplyWindowInsets(View v, WindowInsets i); }
    public static class MeasureSpec {
        public static final int UNSPECIFIED = 0, EXACTLY = 1 << 30, AT_MOST = 2 << 30;
        public static int makeMeasureSpec(int size, int mode) { return size & 0x3FFFFFFF | mode & 0xC0000000; }
        public static int getMode(int spec) { return spec & 0xC0000000; }
        public static int getSize(int spec) { return spec & 0x3FFFFFFF; }
    }

    private final Context context;
    ViewGroup parent;
    boolean attached;
    int left, top, right, bottom, measuredW, measuredH;
    protected int mPaddingLeft, mPaddingTop, mPaddingRight, mPaddingBottom;
    int visibility, minW, minH, scrollX, scrollY, id = NO_ID;
    private float tx, ty, sx = 1, sy = 1, rot, alpha = 1, px = Float.NaN, py = Float.NaN;
    private Drawable background, foreground;
    private ViewGroup.LayoutParams params;
    private boolean clickable, focusable, touchFocusable, enabled = true, pressed, focused, selected, longClickable, held;
    private Object tag;
    private CharSequence description;
    private OnClickListener onClick;
    private OnLongClickListener onLong;
    private OnTouchListener onTouch;
    private OnKeyListener onKey;
    private OnFocusChangeListener onFocus;
    private final List<OnLayoutChangeListener> onLayouts = new ArrayList<>(0);
    private final List<Runnable> waiting = new ArrayList<>(0);
    private ViewPropertyAnimator animator;
    private static final Handler handler = new Handler(Looper.getMainLooper());
    // What the last measuring gave, as the same questions come again and again.
    boolean askLayout = true;
    private boolean measureLater;
    private int oldW = -1, oldH = -1;
    private boolean measured;
    private final Map<Long, Long> known = new HashMap<>();

    public View(Context c) { context = c; }
    public final Context getContext() { return context; }
    public Resources getResources() { return context.getResources(); }
    public Handler getHandler() { return handler; }

    // ---- measuring and layout ----

    public final void measure(int w, int h) {
        long key = (long) w << 32 | h & 0xFFFFFFFFL;
        if (askLayout || !measured || w != oldW || h != oldH) {
            Long was = askLayout ? null : known.get(key);
            if (was != null) { measuredW = (int) (was >> 32); measuredH = (int) (long) was; measureLater = true; }
            else { if (askLayout) known.clear(); onMeasure(w, h); measureLater = false; known.put(key, (long) measuredW << 32 | measuredH & 0xFFFFFFFFL); }
            askLayoutNow |= askLayout;
            askLayout = false;
            measured = true;
        }
        oldW = w; oldH = h;
    }
    private boolean askLayoutNow = true;
    protected void onMeasure(int w, int h) { setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), w), getDefaultSize(getSuggestedMinimumHeight(), h)); }
    public static int getDefaultSize(int size, int spec) { return MeasureSpec.getMode(spec) == MeasureSpec.UNSPECIFIED ? size : MeasureSpec.getSize(spec); }
    public static int resolveSize(int size, int spec) { int m = MeasureSpec.getMode(spec), s = MeasureSpec.getSize(spec); return m == MeasureSpec.EXACTLY ? s : m == MeasureSpec.AT_MOST ? Math.min(s, size) : size; }
    protected int getSuggestedMinimumWidth() { return minW; }
    protected int getSuggestedMinimumHeight() { return minH; }
    protected final void setMeasuredDimension(int w, int h) { measuredW = w; measuredH = h; }
    public final int getMeasuredWidth() { return measuredW; }
    public final int getMeasuredHeight() { return measuredH; }
    public void layout(int l, int t, int r, int b) {
        if (measureLater) { onMeasure(oldW, oldH); measureLater = false; }
        int ol = left, ot = top, or = right, ob = bottom;
        boolean sized = r - l != or - ol || b - t != ob - ot, changed = sized || l != ol || t != ot;
        left = l; top = t; right = r; bottom = b;
        if (sized) onSizeChanged(r - l, b - t, or - ol, ob - ot);
        if (changed || askLayoutNow) {
            askLayoutNow = false;
            onLayout(changed, l, t, r, b);
            for (OnLayoutChangeListener x : new ArrayList<>(onLayouts)) x.onLayoutChange(this, l, t, r, b, ol, ot, or, ob);
        }
        if (changed) invalidate();
    }
    protected void onLayout(boolean changed, int l, int t, int r, int b) { }
    protected void onSizeChanged(int w, int h, int ow, int oh) { }
    public void requestLayout() { askLayout = true; known.clear(); if (parent != null && !parent.askLayout) parent.requestLayout(); else if (parent == null) desktop.Desktop.layoutAgain(); else desktop.Desktop.layoutAgain(); }
    public boolean isLayoutRequested() { return askLayout; }
    public void forceLayout() { askLayout = true; known.clear(); }
    public void addOnLayoutChangeListener(OnLayoutChangeListener l) { onLayouts.add(l); }
    public void removeOnLayoutChangeListener(OnLayoutChangeListener l) { onLayouts.remove(l); }
    public ViewGroup.LayoutParams getLayoutParams() { return params; }
    public void setLayoutParams(ViewGroup.LayoutParams p) { params = p; requestLayout(); }
    public final int getLeft() { return left; }
    public final int getTop() { return top; }
    public final int getRight() { return right; }
    public final int getBottom() { return bottom; }
    public final int getWidth() { return right - left; }
    public final int getHeight() { return bottom - top; }
    public boolean isLaidOut() { return right > left; }
    public float getX() { return left + tx; }
    public float getY() { return top + ty; }
    public int getPaddingLeft() { return mPaddingLeft; }
    public int getPaddingTop() { return mPaddingTop; }
    public int getPaddingRight() { return mPaddingRight; }
    public int getPaddingBottom() { return mPaddingBottom; }
    public int getPaddingStart() { return mPaddingLeft; }
    public int getPaddingEnd() { return mPaddingRight; }
    public void setPadding(int l, int t, int r, int b) { if (l == mPaddingLeft && t == mPaddingTop && r == mPaddingRight && b == mPaddingBottom) return; mPaddingLeft = l; mPaddingTop = t; mPaddingRight = r; mPaddingBottom = b; requestLayout(); invalidate(); }
    public void setPaddingRelative(int l, int t, int r, int b) { setPadding(l, t, r, b); }
    public void setMinimumWidth(int w) { minW = w; requestLayout(); }
    public void setMinimumHeight(int h) { minH = h; requestLayout(); }
    public int getMinimumWidth() { return minW; }
    public int getMinimumHeight() { return minH; }
    public final ViewParent getParent() { return parent == null ? null : parent; }
    public View getRootView() { View v = this; while (v.parent != null) v = v.parent; return v; }
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    @SuppressWarnings("unchecked") public <T extends View> T findViewById(int id) { return this.id == id ? (T) this : null; }
    public void getLocationInWindow(int[] at) {
        float x = 0, y = 0;
        for (View v = this; v != null; v = v.parent) { x += v.left + v.tx; y += v.top + v.ty; if (v.parent != null) { x -= v.parent.scrollX; y -= v.parent.scrollY; } }
        at[0] = Math.round(x); at[1] = Math.round(y);
    }
    public void getLocationOnScreen(int[] at) { getLocationInWindow(at); }

    // ---- drawing ----

    public void invalidate() { desktop.Desktop.drawAgain(); }
    public void postInvalidate() { desktop.Desktop.drawAgain(); }
    @Override public void invalidateDrawable(Drawable d) { invalidate(); }
    public void postInvalidateOnAnimation() { Choreographer.getInstance().post(this::invalidate); }
    public void postInvalidateDelayed(long ms) { handler.postDelayed(this::invalidate, ms); }
    boolean clips() { return false; }
    public void draw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (background != null) { background.setBounds(0, 0, w, h); background.draw(c); }
        c.translate(-scrollX, -scrollY);
        onDraw(c);
        dispatchDraw(c);
        c.translate(scrollX, scrollY);
        if (foreground != null) { foreground.setBounds(0, 0, w, h); foreground.draw(c); }
    }
    /** From the parent, which has moved the canvas to its own corner. */
    void drawIn(Canvas c, boolean clip) {
        if (visibility != VISIBLE || alpha <= 0) return;
        int w = getWidth(), h = getHeight(), n = c.save();
        c.translate(left + tx, top + ty);
        if (sx != 1 || sy != 1 || rot != 0) { float x = getPivotX(), y = getPivotY(); c.translate(x, y); c.rotate(rot); c.scale(sx, sy); c.translate(-x, -y); }
        if (clip) c.clipRect(0f, 0f, w, h);
        if (alpha < 1) c.saveLayerAlpha(clip ? new RectF(0, 0, w, h) : null, Math.round(alpha * 255));
        draw(c);
        c.restoreToCount(n);
    }
    protected void onDraw(Canvas c) { }
    protected void dispatchDraw(Canvas c) { }
    public void setWillNotDraw(boolean on) { }
    public Drawable getBackground() { return background; }
    public void setBackground(Drawable d) { if (background != null) background.setCallback(null); background = d; if (d != null) { d.setCallback(this); if (d.isStateful()) d.setState(state()); } invalidate(); }
    public void setBackgroundColor(int c) { setBackground(new ColorDrawable(c)); }
    public Drawable getForeground() { return foreground; }
    public void setForeground(Drawable d) { foreground = d; if (d != null) d.setCallback(this); invalidate(); }
    public void setLayerType(int type, Paint p) { }
    public void setClipToOutline(boolean on) { }
    public boolean isClickable() { return clickable; }
    private int[] state() {
        int[] s = new int[4]; int n = 0;
        if (enabled) s[n++] = android.R.attr.state_enabled;
        if (pressed) s[n++] = android.R.attr.state_pressed;
        if (focused) s[n++] = android.R.attr.state_focused;
        if (selected) s[n++] = android.R.attr.state_selected;
        return Arrays.copyOf(s, n);
    }
    public int[] getDrawableState() { return state(); }
    public void refreshDrawableState() { if (background != null && background.isStateful()) background.setState(state()); drawableStateChanged(); }
    protected void drawableStateChanged() { }
    public float getTranslationX() { return tx; }
    public float getTranslationY() { return ty; }
    public float getScaleX() { return sx; }
    public float getScaleY() { return sy; }
    public float getRotation() { return rot; }
    public float getAlpha() { return alpha; }
    public void setTranslationX(float v) { if (tx != v) { tx = v; invalidate(); } }
    public void setTranslationY(float v) { if (ty != v) { ty = v; invalidate(); } }
    public void setScaleX(float v) { if (sx != v) { sx = v; invalidate(); } }
    public void setScaleY(float v) { if (sy != v) { sy = v; invalidate(); } }
    public void setRotation(float v) { if (rot != v) { rot = v; invalidate(); } }
    public void setAlpha(float v) { if (alpha != v) { alpha = v; invalidate(); } }
    public float getPivotX() { return Float.isNaN(px) ? getWidth() / 2f : px; }
    public float getPivotY() { return Float.isNaN(py) ? getHeight() / 2f : py; }
    public void setPivotX(float v) { px = v; invalidate(); }
    public void setPivotY(float v) { py = v; invalidate(); }
    public void setElevation(float v) { }
    public void setTranslationZ(float v) { }
    public ViewPropertyAnimator animate() { if (animator == null) animator = new ViewPropertyAnimator(this); return animator; }
    public int getScrollX() { return scrollX; }
    public int getScrollY() { return scrollY; }
    public void setScrollX(int x) { scrollTo(x, scrollY); }
    public void setScrollY(int y) { scrollTo(scrollX, y); }
    public void scrollTo(int x, int y) { if (x != scrollX || y != scrollY) { scrollX = x; scrollY = y; invalidate(); } }
    public void scrollBy(int x, int y) { scrollTo(scrollX + x, scrollY + y); }

    // ---- being there ----

    public int getVisibility() { return visibility; }
    public void setVisibility(int v) {
        if (v == visibility) return;
        boolean was = isShown(), sized = (visibility == GONE) != (v == GONE);
        visibility = v;
        if (sized) { requestLayout(); if (parent != null) parent.requestLayout(); }
        if (v != VISIBLE && hasFocus()) { View f = findFocus(); if (f != null) f.lose(true); }
        if (was != isShown()) seen(!was);
        invalidate();
    }
    void seen(boolean on) { onVisibilityAggregated(on); }
    public void onVisibilityAggregated(boolean on) { }
    public boolean isShown() { View v = this; while (v.visibility == VISIBLE) { if (v.parent == null) return v.attached; v = v.parent; } return false; }
    public boolean isAttachedToWindow() { return attached; }
    public void attach() { attached = true; onAttachedToWindow(); for (Runnable r : new ArrayList<>(waiting)) handler.post(r); waiting.clear(); if (parent == null && visibility == VISIBLE) seen(true); }
    public void detach() { if (focused) lose(false); onDetachedFromWindow(); attached = false; }
    protected void onAttachedToWindow() { }
    protected void onDetachedFromWindow() { }
    public boolean post(Runnable r) { return postDelayed(r, 0); }
    public boolean postDelayed(Runnable r, long ms) { return handler.postDelayed(r, ms); }
    public void postOnAnimation(Runnable r) { Choreographer.getInstance().post(r); }
    public boolean removeCallbacks(Runnable r) { handler.removeCallbacks(r); Choreographer.getInstance().remove(r); return true; }
    public Object getTag() { return tag; }
    public void setTag(Object t) { tag = t; }
    public CharSequence getContentDescription() { return description; }
    public void setContentDescription(CharSequence d) { description = d; }
    public void setImportantForAccessibility(int how) { }
    public int getImportantForAccessibility() { return 0; }
    public void setAccessibilityLiveRegion(int how) { }
    public void announceForAccessibility(CharSequence s) { }
    public void setKeepScreenOn(boolean on) { }
    public boolean performHapticFeedback(int how) { return true; }
    public void setHapticFeedbackEnabled(boolean on) { }
    public void setSoundEffectsEnabled(boolean on) { }
    public void playSoundEffect(int which) { }
    public void setDefaultFocusHighlightEnabled(boolean on) { }
    public boolean getDefaultFocusHighlightEnabled() { return false; }
    public void setTooltipText(CharSequence s) { }
    public void setSystemUiVisibility(int v) { }
    public int getSystemUiVisibility() { return 0; }
    public WindowInsetsController getWindowInsetsController() { return null; }
    public void setOnApplyWindowInsetsListener(OnApplyWindowInsetsListener l) { }
    public void requestApplyInsets() { }
    public void setFitsSystemWindows(boolean on) { }
    public void setLayoutDirection(int d) { }

    // ---- focus ----

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean on) { if (enabled == on) return; enabled = on; if (!on && focused) lose(true); refreshDrawableState(); invalidate(); }
    public boolean isSelected() { return selected; }
    public void setSelected(boolean on) { if (selected != on) { selected = on; refreshDrawableState(); } }
    public boolean isPressed() { return pressed; }
    public void setPressed(boolean on) { if (pressed != on) { pressed = on; refreshDrawableState(); } }
    public void setClickable(boolean on) { clickable = on; }
    public void setLongClickable(boolean on) { longClickable = on; }
    public final boolean isFocusable() { return focusable; }
    public void setFocusable(boolean on) { focusable = on; if (!on && focused) lose(true); }
    public boolean isFocusableInTouchMode() { return touchFocusable; }
    public void setFocusableInTouchMode(boolean on) { touchFocusable = on; if (on) focusable = true; }
    public boolean isInTouchMode() { return desktop.Desktop.touchMode; }
    public boolean isFocused() { return focused; }
    public boolean hasFocus() { return focused; }
    public View findFocus() { return focused ? this : null; }
    boolean mayFocus() { return focusable && enabled && isShown() && getWidth() > 0 && getHeight() > 0 && (!isInTouchMode() || touchFocusable); }
    public final boolean requestFocus() { return requestFocus(FOCUS_DOWN); }
    public final boolean requestFocus(int way) { return requestFocus(way, null); }
    public boolean requestFocus(int way, Rect from) {
        // Before the first layout nothing has a size, and Android lets it have the focus then too.
        boolean early = focusable && enabled && visibility == VISIBLE && !isLaidOut() && (!isInTouchMode() || touchFocusable);
        if (!mayFocus() && !early || parent != null && parent.blocks()) return false;
        take();
        return true;
    }
    void take() {
        if (focused) return;
        View old = getRootView().findFocus();
        focused = true;
        if (old != null && old != this) old.change(false);
        change(true);
        for (ViewGroup p = parent; p != null; p = p.parent) p.childFocused(this);
    }
    void lose(boolean search) { if (focused) change(false); }
    private void change(boolean on) {
        focused = on;
        onFocusChanged(on, FOCUS_DOWN, null);
        if (onFocus != null) onFocus.onFocusChange(this, on);
        refreshDrawableState();
        invalidate();
    }
    protected void onFocusChanged(boolean on, int way, Rect from) { }
    public void clearFocus() { View f = findFocus(); if (f != null) f.lose(false); }
    public void setOnFocusChangeListener(OnFocusChangeListener l) { onFocus = l; }
    public OnFocusChangeListener getOnFocusChangeListener() { return onFocus; }
    public void addFocusables(ArrayList<View> to, int way) { addFocusables(to, way, isInTouchMode() ? FOCUSABLES_TOUCH_MODE : FOCUSABLES_ALL); }
    public void addFocusables(ArrayList<View> to, int way, int mode) { if (focusable && enabled && visibility == VISIBLE && getWidth() > 0 && getHeight() > 0 && (mode == FOCUSABLES_ALL || touchFocusable)) to.add(this); }
    /** Whether there is more to see below, or with a negative way above. */
    public boolean canScrollVertically(int way) { return false; }
    public ArrayList<View> getFocusables(int way) { ArrayList<View> l = new ArrayList<>(); addFocusables(l, way); return l; }
    public View focusSearch(int way) { return FocusFinder.next(getRootView(), this, way); }

    // ---- keys and fingers ----

    public void setOnClickListener(OnClickListener l) { onClick = l; clickable = true; }
    public boolean hasOnClickListeners() { return onClick != null; }
    public void setOnLongClickListener(OnLongClickListener l) { onLong = l; longClickable = true; }
    public void setOnTouchListener(OnTouchListener l) { onTouch = l; }
    public void setOnKeyListener(OnKeyListener l) { onKey = l; }
    public boolean performClick() { if (onClick == null) return false; onClick.onClick(this); return true; }
    public boolean callOnClick() { return performClick(); }
    public boolean performLongClick() { return onLong != null && onLong.onLongClick(this); }
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (onKey != null && enabled && onKey.onKey(this, e.getKeyCode(), e)) return true;
        return e.getAction() == KeyEvent.ACTION_DOWN ? onKeyDown(e.getKeyCode(), e) : onKeyUp(e.getKeyCode(), e);
    }
    private static boolean confirms(int code) { return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_SPACE || code == KeyEvent.KEYCODE_NUMPAD_ENTER; }
    public boolean onKeyDown(int code, KeyEvent e) { if (!confirms(code) || !clickable || !enabled) return false; if (e.getRepeatCount() == 0) setPressed(true); return true; }
    public boolean onKeyUp(int code, KeyEvent e) { if (!confirms(code) || !clickable || !enabled) return false; if (pressed) { setPressed(false); performClick(); } return true; }
    private final Runnable longPress = () -> { if (pressed && performLongClick()) { held = true; setPressed(false); } };
    public boolean dispatchTouchEvent(MotionEvent e) { return onTouch != null && enabled && onTouch.onTouch(this, e) || onTouchEvent(e); }
    public boolean onTouchEvent(MotionEvent e) {
        if (!clickable && !longClickable) return false;
        if (!enabled) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> { held = false; setPressed(true); if (longClickable) handler.postDelayed(longPress, 500); }
            case MotionEvent.ACTION_MOVE -> { int s = 20; if (e.getX() < -s || e.getY() < -s || e.getX() > getWidth() + s || e.getY() > getHeight() + s) setPressed(false); }
            case MotionEvent.ACTION_UP -> { handler.removeCallbacks(longPress); if (pressed) { setPressed(false); if (touchFocusable && focusable) requestFocus(); if (!held) performClick(); } }
            case MotionEvent.ACTION_CANCEL -> { handler.removeCallbacks(longPress); setPressed(false); }
            default -> { }
        }
        return true;
    }
    public boolean dispatchGenericMotionEvent(MotionEvent e) { return onGenericMotionEvent(e); }
    public boolean onGenericMotionEvent(MotionEvent e) { return false; }
    /** The place [e] is at, as this view counts. */
    MotionEvent toHere(MotionEvent e, View from) {
        MotionEvent n = MotionEvent.obtain(e);
        n.offsetLocation(from.scrollX - left - tx, from.scrollY - top - ty);
        if (sx != 1 || sy != 1) { float x = getPivotX(), y = getPivotY(); n.offsetLocation(-x, -y); n.scaleLocation(sx, sy); n.offsetLocation(x, y); }
        return n;
    }
}
