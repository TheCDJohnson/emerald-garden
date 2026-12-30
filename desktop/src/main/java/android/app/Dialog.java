package android.app;

import android.content.Context;
import android.view.*;

public class Dialog {
    private final Context context; private final Window window;
    public Dialog(Context c) { context = c; window = new Window(c); }
    public Context getContext() { return context; }
    public Window getWindow() { return window; }
    public void setCancelable(boolean on) { }
    public void setContentView(View v) { window.root().addView(v); }
    protected void onCreate(android.os.Bundle b) { }
    protected void onStart() { }
    protected void onStop() { }
    public void show() { }
    public void dismiss() { }
    public boolean isShowing() { return false; }
    public boolean dispatchKeyEvent(KeyEvent e) { return false; }
    public boolean dispatchGenericMotionEvent(MotionEvent e) { return false; }
}
