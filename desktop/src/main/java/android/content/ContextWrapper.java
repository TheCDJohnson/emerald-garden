package android.content;

import android.content.res.Resources;

public class ContextWrapper extends Context {
    private final Context base;
    public ContextWrapper(Context c) { base = c; }
    public Context getBaseContext() { return base; }
    @Override public Resources getResources() { return base == null ? super.getResources() : base.getResources(); }
}
