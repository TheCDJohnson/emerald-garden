package android.widget;

import android.content.Context;
import android.view.*;

public class LinearLayout extends ViewGroup {
    public static final int HORIZONTAL = 0, VERTICAL = 1;
    public static class LayoutParams extends ViewGroup.MarginLayoutParams {
        public float weight; public int gravity = -1;
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(int w, int h, float weight) { super(w, h); this.weight = weight; }
        public LayoutParams(ViewGroup.LayoutParams p) { super(p); if (p instanceof LayoutParams q) { weight = q.weight; gravity = q.gravity; } }
    }
    private int orientation, gravity = Gravity.START | Gravity.TOP;
    private float weightSum;
    private int total;
    private boolean baseline = true;
    public LinearLayout(Context c) { super(c); }
    public int getOrientation() { return orientation; }
    public void setOrientation(int o) { if (o != orientation) { orientation = o; requestLayout(); } }
    public int getGravity() { return gravity; }
    public void setGravity(int g) { if ((g & 7) == 0) g |= Gravity.LEFT; if ((g & 112) == 0) g |= Gravity.TOP; if (g != gravity) { gravity = g; requestLayout(); } }
    public void setWeightSum(float w) { weightSum = w; requestLayout(); }
    public float getWeightSum() { return weightSum; }
    public boolean isBaselineAligned() { return baseline; }
    public void setBaselineAligned(boolean on) { baseline = on; }
    @Override protected ViewGroup.LayoutParams generateDefaultLayoutParams() { return orientation == HORIZONTAL ? new LayoutParams(-2, -2) : new LayoutParams(-1, -2); }
    @Override protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LayoutParams(p); }
    @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LayoutParams; }

    @Override protected void onMeasure(int ws, int hs) {
        boolean tall = orientation == VERTICAL;
        int mainSpec = tall ? hs : ws, crossSpec = tall ? ws : hs, mode = MeasureSpec.getMode(mainSpec), crossMode = MeasureSpec.getMode(crossSpec);
        int padMain = tall ? mPaddingTop + mPaddingBottom : mPaddingLeft + mPaddingRight, padCross = tall ? mPaddingLeft + mPaddingRight : mPaddingTop + mPaddingBottom;
        int used = 0, cross = 0; float weights = 0; boolean fill = false;
        // First those that say themselves how long they are.
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            weights += p.weight;
            int margins = tall ? p.topMargin + p.bottomMargin : p.leftMargin + p.rightMargin;
            if (mode == MeasureSpec.EXACTLY && p.weight > 0 && (tall ? p.height : p.width) == 0) { used += margins; continue; }
            int wantMain = tall ? p.height : p.width;
            if (p.weight > 0 && wantMain == 0) wantMain = -2;
            int spec = getChildMeasureSpec(mainSpec, padMain + margins + (weights == 0 ? used : 0), wantMain);
            measureIn(v, p, tall, spec, crossSpec, padCross);
            used += margins + (tall ? v.getMeasuredHeight() : v.getMeasuredWidth());
            cross = Math.max(cross, crossOf(v, p, tall));
        }
        int size = Math.max(used + padMain, tall ? getSuggestedMinimumHeight() : getSuggestedMinimumWidth());
        size = resolveSize(size, mainSpec);
        int left = size - padMain - used;
        if (weights > 0) {
            float sum = weightSum > 0 ? weightSum : weights;
            used = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                LayoutParams p = (LayoutParams) v.getLayoutParams();
                int margins = tall ? p.topMargin + p.bottomMargin : p.leftMargin + p.rightMargin;
                if (p.weight > 0) {
                    int share = (int) (p.weight * left / sum);
                    sum -= p.weight; left -= share;
                    int want = tall ? p.height : p.width, now = want == 0 && (mode == MeasureSpec.EXACTLY) ? 0 : tall ? v.getMeasuredHeight() : v.getMeasuredWidth();
                    measureIn(v, p, tall, MeasureSpec.makeMeasureSpec(Math.max(0, now + share), MeasureSpec.EXACTLY), crossSpec, padCross);
                }
                used += margins + (tall ? v.getMeasuredHeight() : v.getMeasuredWidth());
                cross = Math.max(cross, crossOf(v, p, tall));
            }
        }
        total = used + padMain;
        int crossSize = resolveSize(Math.max(cross + padCross, tall ? getSuggestedMinimumWidth() : getSuggestedMinimumHeight()), crossSpec);
        setMeasuredDimension(tall ? crossSize : size, tall ? size : crossSize);
        // Those that fill the other way, now that it is known.
        if (crossMode != MeasureSpec.EXACTLY) for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            if (v.getVisibility() == GONE || (tall ? p.width : p.height) != -1) continue;
            int exact = MeasureSpec.makeMeasureSpec(Math.max(0, crossSize - padCross - (tall ? p.leftMargin + p.rightMargin : p.topMargin + p.bottomMargin)), MeasureSpec.EXACTLY);
            if (tall) v.measure(exact, MeasureSpec.makeMeasureSpec(v.getMeasuredHeight(), MeasureSpec.EXACTLY)); else v.measure(MeasureSpec.makeMeasureSpec(v.getMeasuredWidth(), MeasureSpec.EXACTLY), exact);
        }
    }
    private static int crossOf(View v, LayoutParams p, boolean tall) { return tall ? v.getMeasuredWidth() + p.leftMargin + p.rightMargin : v.getMeasuredHeight() + p.topMargin + p.bottomMargin; }
    private static void measureIn(View v, LayoutParams p, boolean tall, int main, int crossSpec, int pad) {
        int other = getChildMeasureSpec(crossSpec, pad + (tall ? p.leftMargin + p.rightMargin : p.topMargin + p.bottomMargin), tall ? p.width : p.height);
        if (tall) v.measure(other, main); else v.measure(main, other);
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        boolean tall = orientation == VERTICAL;
        int w = r - l, h = b - t;
        int at = tall ? mPaddingTop + Gravity.down(gravity, h - total, 0) : mPaddingLeft + Gravity.across(gravity, w - total, 0);
        // The baseline of the words, when this lies flat and nothing says how they stand.
        int base = -1;
        if (!tall && baseline && (gravity & 112) == Gravity.TOP) for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); if (v.getVisibility() != GONE && v instanceof TextView x && v.getLayoutParams().height != -1) base = Math.max(base, x.getBaseline() + ((LayoutParams) v.getLayoutParams()).topMargin); }
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight(), g = p.gravity < 0 ? gravity : p.gravity;
            if (tall) {
                at += p.topMargin;
                int x = mPaddingLeft + p.leftMargin + Gravity.across(g, w - mPaddingLeft - mPaddingRight - p.leftMargin - p.rightMargin, cw);
                v.layout(x, at, x + cw, at + ch);
                at += ch + p.bottomMargin;
            } else {
                at += p.leftMargin;
                int y = mPaddingTop + p.topMargin + Gravity.down(g, h - mPaddingTop - mPaddingBottom - p.topMargin - p.bottomMargin, ch);
                if (base >= 0 && p.gravity < 0 && p.height != -1 && v instanceof TextView x) y = mPaddingTop + base - x.getBaseline();
                v.layout(at, y, at + cw, y + ch);
                at += cw + p.rightMargin;
            }
        }
    }
}
