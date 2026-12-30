package android.app;

import android.content.*;

public class AlertDialog extends Dialog implements DialogInterface {
    private AlertDialog(Context c) { super(c); }
    @Override public void cancel() { }
    public static class Builder {
        private final Context c; private String title = "", text = "", yes, no; private OnClickListener onYes, onNo;
        public Builder(Context c) { this.c = c; }
        public Builder setTitle(CharSequence s) { title = s.toString(); return this; }
        public Builder setMessage(CharSequence s) { text = s.toString(); return this; }
        public Builder setPositiveButton(CharSequence s, OnClickListener l) { yes = s.toString(); onYes = l; return this; }
        public Builder setNegativeButton(CharSequence s, OnClickListener l) { no = s.toString(); onNo = l; return this; }
        public Builder setCancelable(boolean on) { return this; }
        public AlertDialog create() { return new AlertDialog(c); }
        public AlertDialog show() {
            AlertDialog d = create();
            desktop.Desktop.dialog((android.app.Activity) c, title, text, yes, () -> { if (onYes != null) onYes.onClick(d, BUTTON_POSITIVE); }, no, () -> { if (onNo != null) onNo.onClick(d, BUTTON_NEGATIVE); });
            return d;
        }
    }
}
