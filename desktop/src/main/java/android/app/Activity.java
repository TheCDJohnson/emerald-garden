package android.app;

import android.content.*;
import android.os.*;
import android.view.*;

public class Activity extends ContextThemeWrapper {
    public static final int RESULT_OK = -1, RESULT_CANCELED = 0;
    private final Window window = new Window(this);
    private Intent intent = new Intent();
    private boolean finishing, destroyed;
    public Activity() { super(null, 0); }

    public Window getWindow() { return window; }
    public Intent getIntent() { return intent; }
    public void setIntent(Intent i) { intent = i; }
    public WindowManager getWindowManager() { return Display::new; }
    public Display getDisplay() { return new Display(); }
    public void setContentView(View v) { window.root().removeAllViews(); window.root().addView(v); }
    public void setContentView(View v, ViewGroup.LayoutParams p) { window.root().removeAllViews(); window.root().addView(v, p); }
    public View getCurrentFocus() { return window.root().findFocus(); }
    public <T extends View> T findViewById(int id) { return window.root().findViewById(id); }
    public void runOnUiThread(Runnable r) { if (Looper.myLooper() != null) r.run(); else new Handler().post(r); }
    public void finish() { if (!finishing) { finishing = true; desktop.Desktop.finish(this); } }
    public boolean isFinishing() { return finishing; }
    public boolean isDestroyed() { return destroyed; }
    public boolean isChangingConfigurations() { return false; }
    public void recreate() { desktop.Desktop.recreate(this); }
    public void setRequestedOrientation(int o) { }
    public int getRequestedOrientation() { return 6; }
    public void startActivityForResult(Intent i, int code) { desktop.Desktop.ask(this, i, code); }

    protected void onCreate(Bundle b) { }
    protected void onStart() { }
    protected void onResume() { }
    protected void onPause() { }
    protected void onStop() { }
    protected void onDestroy() { }
    protected void onNewIntent(Intent i) { }
    protected void onSaveInstanceState(Bundle b) { }
    protected void onActivityResult(int request, int result, Intent data) { }
    public void onWindowFocusChanged(boolean on) { }
    public void onConfigurationChanged(android.content.res.Configuration c) { }
    public void onBackPressed() { finish(); }

    public boolean dispatchKeyEvent(KeyEvent e) {
        if (window.root().dispatchKeyEvent(e)) return true;
        return e.getAction() == KeyEvent.ACTION_DOWN ? onKeyDown(e.getKeyCode(), e) : onKeyUp(e.getKeyCode(), e);
    }
    public boolean onKeyDown(int code, KeyEvent e) { return code == KeyEvent.KEYCODE_BACK; }
    public boolean onKeyUp(int code, KeyEvent e) { if (code != KeyEvent.KEYCODE_BACK) return false; onBackPressed(); return true; }
    public boolean dispatchTouchEvent(MotionEvent e) { return window.root().dispatchTouchEvent(e); }
    public boolean dispatchGenericMotionEvent(MotionEvent e) { return window.root().dispatchGenericMotionEvent(e); }

    // What the window calls. Android's own are not open to it.
    public void create(Bundle b) { onCreate(b); }
    public void toStart() { onStart(); }
    public void toResume() { onResume(); onWindowFocusChanged(true); }
    public void toPause() { onWindowFocusChanged(false); onPause(); }
    public void toStop() { onStop(); }
    public void destroy() { destroyed = true; onDestroy(); }
    public Bundle saved() { Bundle b = new Bundle(); onSaveInstanceState(b); return b; }
    public void result(int request, int result, Intent data) { onActivityResult(request, result, data); }
}
