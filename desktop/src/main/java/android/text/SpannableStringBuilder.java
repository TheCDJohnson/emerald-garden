package android.text;

import java.lang.reflect.Array;
import java.util.*;

public class SpannableStringBuilder implements Spannable, Appendable {
    private static final class Mark { Object span; int start, end; }
    private final StringBuilder text = new StringBuilder();
    private final List<Mark> marks = new ArrayList<>();
    public SpannableStringBuilder() { }
    public SpannableStringBuilder(CharSequence s) { append(s); }
    @Override public int length() { return text.length(); }
    @Override public char charAt(int i) { return text.charAt(i); }
    @Override public String toString() { return text.toString(); }
    @Override public CharSequence subSequence(int a, int b) { SpannableStringBuilder s = new SpannableStringBuilder(); s.add(this, a, b); return s; }
    private void add(CharSequence s, int a, int b) {
        int at = text.length();
        text.append(s, a, b);
        if (s instanceof SpannableStringBuilder o) for (Mark m : new ArrayList<>(o.marks)) {
            int from = Math.max(a, m.start), to = Math.min(b, m.end);
            if (from < to) setSpan(m.span, at + from - a, at + to - a, 0);
        }
    }
    @Override public SpannableStringBuilder append(CharSequence s) { add(s, 0, s.length()); return this; }
    @Override public SpannableStringBuilder append(CharSequence s, int a, int b) { add(s, a, b); return this; }
    @Override public SpannableStringBuilder append(char c) { text.append(c); return this; }
    public SpannableStringBuilder append(CharSequence s, Object span, int flags) { int at = length(); append(s); setSpan(span, at, length(), flags); return this; }
    public SpannableStringBuilder delete(int a, int b) {
        text.delete(a, b);
        for (Iterator<Mark> i = marks.iterator(); i.hasNext(); ) { Mark m = i.next(); m.start = move(m.start, a, b); m.end = move(m.end, a, b); if (m.start >= m.end) i.remove(); }
        return this;
    }
    private static int move(int at, int a, int b) { return at <= a ? at : at >= b ? at - (b - a) : a; }
    @Override public void setSpan(Object span, int a, int b, int flags) { removeSpan(span); Mark m = new Mark(); m.span = span; m.start = a; m.end = b; marks.add(m); }
    @Override public void removeSpan(Object span) { marks.removeIf(m -> m.span == span); }
    @SuppressWarnings("unchecked") @Override public <T> T[] getSpans(int a, int b, Class<T> type) {
        List<Object> l = new ArrayList<>();
        for (Mark m : marks) if (type.isInstance(m.span) && m.start <= b && m.end >= a && (a == b || m.start < b && m.end > a)) l.add(m.span);
        return l.toArray((T[]) Array.newInstance(type, 0));
    }
    @Override public int getSpanStart(Object span) { for (Mark m : marks) if (m.span == span) return m.start; return -1; }
    @Override public int getSpanEnd(Object span) { for (Mark m : marks) if (m.span == span) return m.end; return -1; }
}
