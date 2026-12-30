package android.widget;

import android.content.Context;
import android.view.*;

public class FrameLayout extends ViewGroup {
    public static class LayoutParams extends ViewGroup.MarginLayoutParams {
        public int gravity = -1;
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(int w, int h, int g) { super(w, h); gravity = g; }
        public LayoutParams(ViewGroup.LayoutParams p) { super(p); }
    }
    public FrameLayout(Context c) { super(c); }
    @Override protected ViewGroup.LayoutParams generateDefaultLayoutParams() { return new LayoutParams(-1, -1); }
    @Override protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LayoutParams(p); }
    @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LayoutParams; }
    @Override protected void onMeasure(int ws, int hs) {
        boolean open = MeasureSpec.getMode(ws) != MeasureSpec.EXACTLY || MeasureSpec.getMode(hs) != MeasureSpec.EXACTLY;
        int w = 0, h = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            measureChildWithMargins(v, ws, 0, hs, 0);
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            w = Math.max(w, v.getMeasuredWidth() + p.leftMargin + p.rightMargin);
            h = Math.max(h, v.getMeasuredHeight() + p.topMargin + p.bottomMargin);
        }
        w = Math.max(w + mPaddingLeft + mPaddingRight, getSuggestedMinimumWidth());
        h = Math.max(h + mPaddingTop + mPaddingBottom, getSuggestedMinimumHeight());
        setMeasuredDimension(resolveSize(w, ws), resolveSize(h, hs));
        if (open) for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            if (v.getVisibility() == GONE || p.width != -1 && p.height != -1) continue;
            v.measure(p.width == -1 ? MeasureSpec.makeMeasureSpec(Math.max(0, getMeasuredWidth() - mPaddingLeft - mPaddingRight - p.leftMargin - p.rightMargin), MeasureSpec.EXACTLY) : getChildMeasureSpec(ws, mPaddingLeft + mPaddingRight + p.leftMargin + p.rightMargin, p.width),
                p.height == -1 ? MeasureSpec.makeMeasureSpec(Math.max(0, getMeasuredHeight() - mPaddingTop - mPaddingBottom - p.topMargin - p.bottomMargin), MeasureSpec.EXACTLY) : getChildMeasureSpec(hs, mPaddingTop + mPaddingBottom + p.topMargin + p.bottomMargin, p.height));
        }
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int roomW = r - l - mPaddingLeft - mPaddingRight, roomH = b - t - mPaddingTop - mPaddingBottom;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            int g = p.gravity == -1 ? 0 : p.gravity, w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
            int x = mPaddingLeft + p.leftMargin + Gravity.across(g, roomW - p.leftMargin - p.rightMargin, w), y = mPaddingTop + p.topMargin + Gravity.down(g, roomH - p.topMargin - p.bottomMargin, h);
            v.layout(x, y, x + w, y + h);
        }
    }
}
