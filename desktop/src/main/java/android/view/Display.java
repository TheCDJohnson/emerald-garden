package android.view;

import android.graphics.Point;

public class Display {
    public static final int DEFAULT_DISPLAY = 0, FLAG_PRIVATE = 4;
    public static class Mode { final float rate; final int w, h; Mode(int w, int h, float rate) { this.w = w; this.h = h; this.rate = rate; } public int getPhysicalWidth() { return w; } public int getPhysicalHeight() { return h; } public float getRefreshRate() { return rate; } }
    public int getDisplayId() { return 0; }
    public String getName() { return "window"; }
    public boolean isValid() { return true; }
    public int getFlags() { return 0; }
    public Mode getMode() { return new Mode(desktop.Desktop.width(), desktop.Desktop.height(), desktop.Desktop.refresh()); }
    public float getRefreshRate() { return desktop.Desktop.refresh(); }
    public void getRealSize(Point p) { p.set(desktop.Desktop.width(), desktop.Desktop.height()); }
}
