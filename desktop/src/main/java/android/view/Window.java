package android.view;

import android.content.Context;

public class Window {
    private final WindowManager.LayoutParams params = new WindowManager.LayoutParams();
    private final android.widget.FrameLayout decor;
    public Window(Context c) { decor = new android.widget.FrameLayout(c); }
    public View getDecorView() { return decor; }
    public android.widget.FrameLayout root() { return decor; }
    public void addFlags(int f) { }
    public void setFlags(int f, int mask) { }
    public WindowManager.LayoutParams getAttributes() { return params; }
    public void setAttributes(WindowManager.LayoutParams p) { }
    public void setDecorFitsSystemWindows(boolean on) { }
    public void setBackgroundDrawable(android.graphics.drawable.Drawable d) { decor.setBackground(d); }
}
