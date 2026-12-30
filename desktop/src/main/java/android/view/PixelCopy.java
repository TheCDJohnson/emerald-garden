package android.view;

import android.graphics.Bitmap;
import android.os.Handler;

public class PixelCopy {
    public static final int SUCCESS = 0;
    public interface OnPixelCopyFinishedListener { void onPixelCopyFinished(int result); }
    public static void request(SurfaceView from, Bitmap to, OnPixelCopyFinishedListener l, Handler h) { desktop.Desktop.copy(to, ok -> h.post(() -> l.onPixelCopyFinished(ok ? SUCCESS : 1))); }
}
