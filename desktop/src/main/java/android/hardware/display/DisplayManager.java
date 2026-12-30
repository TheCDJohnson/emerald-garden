package android.hardware.display;

import android.os.Handler;
import android.view.Display;

/** There is one window, and so one display. */
public class DisplayManager {
    public static final String DISPLAY_CATEGORY_PRESENTATION = "presentation";
    public interface DisplayListener { void onDisplayAdded(int id); void onDisplayRemoved(int id); void onDisplayChanged(int id); }
    public Display[] getDisplays() { return new Display[] {new Display()}; }
    public Display[] getDisplays(String category) { return new Display[0]; }
    public Display getDisplay(int id) { return new Display(); }
    public void registerDisplayListener(DisplayListener l, Handler h) { }
    public void unregisterDisplayListener(DisplayListener l) { }
}
