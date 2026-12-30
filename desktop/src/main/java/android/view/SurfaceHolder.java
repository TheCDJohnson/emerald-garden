package android.view;

public interface SurfaceHolder {
    interface Callback { void surfaceCreated(SurfaceHolder h); void surfaceChanged(SurfaceHolder h, int format, int w, int hh); void surfaceDestroyed(SurfaceHolder h); }
    void addCallback(Callback c);
    void removeCallback(Callback c);
    Surface getSurface();
}
