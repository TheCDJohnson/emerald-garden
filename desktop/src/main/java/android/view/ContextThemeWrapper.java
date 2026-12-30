package android.view;

import android.content.*;
import android.content.res.*;

public class ContextThemeWrapper extends ContextWrapper {
    private Resources own;
    public ContextThemeWrapper(Context c, int theme) { super(c); }
    public void applyOverrideConfiguration(Configuration f) { own = new Resources(f.densityDpi); }
    @Override public Resources getResources() { return own != null ? own : super.getResources(); }
}
