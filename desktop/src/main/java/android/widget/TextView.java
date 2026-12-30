package android.widget;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.text.style.*;
import android.util.TypedValue;
import android.view.*;
import java.util.*;

public class TextView extends View {
    public enum BufferType { NORMAL, SPANNABLE, EDITABLE }
    private static final class Line { int from, to; float width; int top, base, bottom; boolean cut; }
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private CharSequence text = "", shown = "";
    private int gravity = Gravity.TOP | Gravity.START, maxLines = Integer.MAX_VALUE, minLines, color = Color.WHITE, minHeight, minWidth, maxWidth = Integer.MAX_VALUE;
    private boolean caps, fontPadding = true;
    private float extra, times = 1;
    private TextUtils.TruncateAt cut;
    private List<Line> lines = new ArrayList<>();
    private int laidFor = -2, textHeight;
    public TextView(Context c) { super(c); paint.setTextSize(14 * getResources().getDisplayMetrics().scaledDensity); }

    public CharSequence getText() { return text; }
    public void setText(CharSequence s) {
        if (s == null) s = "";
        if (s == text && !(s instanceof Spanned) || s.getClass() == String.class && s.equals(text)) return;
        text = s instanceof Spanned ? new SpannableStringBuilder(s) : s.toString();
        again();
    }
    public void setText(CharSequence s, BufferType t) { setText(s); }
    public void setText(int id) { setText(getContext().getString(id)); }
    public void append(CharSequence s) { setText(TextUtils.concat(text, s)); }
    public int length() { return text.length(); }
    private void again() { shown = caps ? up(text) : text; laidFor = -2; requestLayout(); invalidate(); }
    private static CharSequence up(CharSequence s) {
        String u = s.toString().toUpperCase(Locale.ROOT);
        if (!(s instanceof SpannableStringBuilder b) || u.length() != s.length()) return u;
        SpannableStringBuilder n = new SpannableStringBuilder(u);
        for (Object o : b.getSpans(0, b.length(), Object.class)) n.setSpan(o, b.getSpanStart(o), b.getSpanEnd(o), 0);
        return n;
    }
    public boolean isAllCaps() { return caps; }
    public void setAllCaps(boolean on) { if (caps != on) { caps = on; again(); } }
    public Paint getPaint() { return paint; }
    public void setTextSize(float sp) { setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); }
    public void setTextSize(int unit, float v) { float px = TypedValue.applyDimension(unit, v, getResources().getDisplayMetrics()); if (px != paint.getTextSize()) { paint.setTextSize(px); again(); } }
    public float getTextSize() { return paint.getTextSize(); }
    public void setTextColor(int c) { color = c; invalidate(); }
    public int getCurrentTextColor() { return color; }
    public void setTypeface(Typeface t) { paint.setTypeface(t); again(); }
    public void setTypeface(Typeface t, int style) { setTypeface(Typeface.create(t, style)); }
    public Typeface getTypeface() { return paint.getTypeface(); }
    public int getGravity() { return gravity; }
    public void setGravity(int g) { if ((g & 7) == 0) g |= Gravity.LEFT; if ((g & 112) == 0) g |= Gravity.TOP; gravity = g; invalidate(); }
    public void setMaxLines(int n) { maxLines = n; again(); }
    public int getMaxLines() { return maxLines; }
    public int getMinLines() { return minLines; }
    public void setMinLines(int n) { minLines = n; again(); }
    public void setLines(int n) { maxLines = minLines = n; again(); }
    public void setSingleLine() { setMaxLines(1); }
    public void setSingleLine(boolean on) { setMaxLines(on ? 1 : Integer.MAX_VALUE); }
    public void setEllipsize(TextUtils.TruncateAt t) { cut = t; again(); }
    public TextUtils.TruncateAt getEllipsize() { return cut; }
    public void setMinHeight(int h) { minHeight = h; requestLayout(); }
    public int getMinHeight() { return minHeight; }
    public void setMinWidth(int w) { minWidth = w; requestLayout(); }
    public int getMinWidth() { return minWidth; }
    public void setMaxWidth(int w) { maxWidth = w; requestLayout(); }
    public int getMaxWidth() { return maxWidth; }
    public void setIncludeFontPadding(boolean on) { fontPadding = on; again(); }
    public boolean getIncludeFontPadding() { return fontPadding; }
    public void setLineSpacing(float add, float mult) { extra = add; times = mult; again(); }
    public void setShadowLayer(float r, float x, float y, int c) { paint.setShadowLayer(r, x, y, c); invalidate(); }
    public void setTextIsSelectable(boolean on) { }
    public void setBreakStrategy(int s) { }
    public void setHyphenationFrequency(int s) { }
    public int getLineCount() { return lines.size(); }
    public int getBaseline() { return lines.isEmpty() ? 0 : mPaddingTop + offset() + lines.get(0).base; }
    private int offset() { int room = getHeight() > 0 ? getHeight() : getMeasuredHeight(); return Gravity.down(gravity, room - mPaddingTop - mPaddingBottom, textHeight); }

    private interface Piece { void at(int from, int to, float x, float w, ReplacementSpan span, int color); }
    /** Goes through the pieces of a line that look alike. */
    private float pieces(int from, int to, Piece p) {
        if (!(shown instanceof Spanned s)) { float w = paint.measureText(shown, from, to); if (p != null) p.at(from, to, 0, w, null, color); return w; }
        TreeSet<Integer> stops = new TreeSet<>(List.of(from, to));
        for (Object o : s.getSpans(from, to, Object.class)) { int a = s.getSpanStart(o), b = s.getSpanEnd(o); if (a > from && a < to) stops.add(a); if (b > from && b < to) stops.add(b); }
        float x = 0; Integer a = null;
        for (int b : stops) {
            if (a != null && a < b) {
                ReplacementSpan[] r = s.getSpans(a, b, ReplacementSpan.class);
                ForegroundColorSpan[] f = s.getSpans(a, b, ForegroundColorSpan.class);
                float w = r.length > 0 ? r[0].getSize(paint, shown, a, b, null) : paint.measureText(shown, a, b);
                if (p != null) p.at(a, b, x, w, r.length > 0 ? r[0] : null, f.length > 0 ? f[f.length - 1].getForegroundColor() : color);
                x += w;
            }
            a = b;
        }
        return x;
    }
    private float width(int from, int to) { while (to > from && blank(to - 1)) to--; return pieces(from, to, null); }
    /** A picture stands on a space too. */
    private boolean blank(int i) { return shown.charAt(i) == ' ' && (!(shown instanceof Spanned s) || s.getSpans(i, i + 1, ReplacementSpan.class).length == 0); }

    private void lay(int room) {
        if (laidFor == room) return;
        laidFor = room;
        lines = new ArrayList<>();
        int n = shown.length(), i = 0;
        boolean ended = false;
        while (!ended) {
            int end = i;
            while (end < n && shown.charAt(end) != '\n') end++;
            ended = end >= n;
            int from = i;
            do {
                int to = end;
                if (room >= 0 && width(from, end) > room + 0.01f) {
                    int fits = from;
                    for (int k = from + 1; k <= end; k++) {
                        boolean stop = k == end || shown.charAt(k) != ' ' && (shown.charAt(k - 1) == ' ' || shown.charAt(k - 1) == '-' && Character.isLetter(shown.charAt(k)));
                        if (!stop) continue;
                        if (width(from, k) <= room + 0.01f) fits = k; else break;
                    }
                    if (fits == from) { fits = from + 1; while (fits < end && width(from, fits + 1) <= room) fits++; }
                    to = fits;
                }
                Line l = new Line(); l.from = from; l.to = to;
                if (lines.size() == maxLines - 1 && to < n && cut != null) { l.to = Math.min(end, n); l.cut = true; ended = true; }
                l.width = l.cut ? Math.min(room, width(l.from, l.to)) : width(from, to);
                lines.add(l);
                from = to;
                if (lines.size() >= maxLines) { ended = true; break; }
            } while (from < end);
            i = end + 1;
        }
        int y = 0;
        for (int k = 0; k < lines.size(); k++) {
            Line l = lines.get(k);
            Paint.FontMetricsInt m = paint.getFontMetricsInt();
            if (shown instanceof Spanned s) for (ReplacementSpan r : s.getSpans(l.from, l.to, ReplacementSpan.class)) r.getSize(paint, shown, s.getSpanStart(r), s.getSpanEnd(r), m);
            boolean last = k == lines.size() - 1;
            int up = k == 0 && fontPadding ? m.top : m.ascent, down = last && fontPadding ? m.bottom : m.descent;
            l.top = y; l.base = y - up;
            int add = last ? 0 : Math.round((down - up) * (times - 1) + extra);
            y += down - up + add;
            l.bottom = y;
        }
        textHeight = y;
    }
    @Override protected int getSuggestedMinimumWidth() { return Math.max(minWidth, super.getSuggestedMinimumWidth()); }
    @Override protected int getSuggestedMinimumHeight() { return Math.max(minHeight, super.getSuggestedMinimumHeight()); }
    @Override protected void onMeasure(int ws, int hs) {
        int mode = MeasureSpec.getMode(ws), pad = mPaddingLeft + mPaddingRight, w;
        if (mode == MeasureSpec.EXACTLY) w = MeasureSpec.getSize(ws);
        else {
            lay(-1);
            float most = 0;
            for (Line l : lines) most = Math.max(most, l.width);
            w = Math.max(Math.min((int) Math.ceil(most) + pad, maxWidth), getSuggestedMinimumWidth());
            if (mode == MeasureSpec.AT_MOST) w = Math.min(w, MeasureSpec.getSize(ws));
        }
        lay(Math.max(0, w - pad));
        int h = textHeight;
        if (lines.size() < minLines) h += (minLines - lines.size()) * paint.getFontMetricsInt(new Paint.FontMetricsInt());
        setMeasuredDimension(w, resolveSize(Math.max(h + mPaddingTop + mPaddingBottom, getSuggestedMinimumHeight()), hs));
    }
    @Override protected void onDraw(Canvas c) {
        int room = getWidth() - mPaddingLeft - mPaddingRight;
        lay(room);
        int up = mPaddingTop + offset();
        paint.setTextAlign(Paint.Align.LEFT);
        for (Line l : lines) {
            float x = mPaddingLeft + switch (gravity & 7) { case Gravity.CENTER_HORIZONTAL -> (room - l.width) / 2; case Gravity.RIGHT -> room - l.width; default -> 0f; };
            int to = l.to;
            while (to > l.from && blank(to - 1)) to--;
            String dots = "";
            if (l.cut && pieces(l.from, to, null) > room) { dots = "\u2026"; float d = paint.measureText(dots); while (to > l.from && pieces(l.from, to, null) + d > room) to--; }
            float[] end = {x};
            pieces(l.from, to, (a, b, at, w, span, color) -> {
                paint.setColor(color);
                if (span != null) span.draw(c, shown, a, b, x + at, up + l.top, up + l.base, up + l.bottom, paint); else c.drawText(shown, a, b, x + at, up + l.base, paint);
                end[0] = x + at + w;
            });
            if (!dots.isEmpty()) c.drawText(dots, end[0], up + l.base, paint);
        }
        paint.setColor(color);
    }
}
