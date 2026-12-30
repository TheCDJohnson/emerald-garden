package android.content.res;

import android.util.DisplayMetrics;

public class Resources {
    private final int dpi;
    public Resources(int dpi) { this.dpi = dpi; }
    public DisplayMetrics getDisplayMetrics() {
        DisplayMetrics m = new DisplayMetrics();
        m.densityDpi = dpi; m.density = m.scaledDensity = dpi / 160f; m.xdpi = m.ydpi = dpi;
        m.widthPixels = desktop.Desktop.width(); m.heightPixels = desktop.Desktop.height();
        return m;
    }
    public Configuration getConfiguration() { Configuration c = new Configuration(); c.densityDpi = dpi; DisplayMetrics m = getDisplayMetrics(); c.screenWidthDp = (int) (m.widthPixels / m.density); c.screenHeightDp = (int) (m.heightPixels / m.density); return c; }
    public java.io.InputStream openRawResource(int id) { return desktop.Desktop.resource("res/raw/" + desktop.Desktop.name(app.emeraldgarden.R.raw.class, id) + ".ogg"); }
}
