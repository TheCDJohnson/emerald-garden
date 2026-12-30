package android.text;

public interface Spanned extends CharSequence {
    int SPAN_EXCLUSIVE_EXCLUSIVE = 33, SPAN_INCLUSIVE_EXCLUSIVE = 17;
    <T> T[] getSpans(int start, int end, Class<T> type);
    int getSpanStart(Object span);
    int getSpanEnd(Object span);
}
