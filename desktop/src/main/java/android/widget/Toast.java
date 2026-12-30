package android.widget;

import android.content.Context;

public class Toast {
    public static final int LENGTH_SHORT = 0, LENGTH_LONG = 1;
    private final String text; private final int length;
    private Toast(String text, int length) { this.text = text; this.length = length; }
    public static Toast makeText(Context c, CharSequence s, int length) { return new Toast(s.toString(), length); }
    public void show() { desktop.Desktop.toast(text, length == LENGTH_LONG ? 3500 : 2000); }
    public void cancel() { }
}
