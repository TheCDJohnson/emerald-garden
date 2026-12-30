package android.view;

import android.content.Context;
import android.graphics.*;
import java.util.*;

/** Leaves a hole in the picture of the views, and the game's picture lies in it. */
public class SurfaceView extends View implements SurfaceHolder {
    private final List<Callback> callbacks = new ArrayList<>();
    private Surface surface = new Surface();
    private boolean there;
    private int w, h;
    public SurfaceView(Context c) { super(c); surface.valid = false; }
    public SurfaceHolder getHolder() { return this; }
    @Override public void addCallback(Callback c) { callbacks.add(c); }
    @Override public void removeCallback(Callback c) { callbacks.remove(c); }
    @Override public Surface getSurface() { return surface; }
    /** After each layout: tells the callbacks what became of the place. */
    public void check(boolean shown) {
        boolean now = shown && getVisibility() == VISIBLE && isAttachedToWindow() && getWidth() > 0 && getHeight() > 0;
        if (now && !there) { surface = new Surface(); there = true; w = h = 0; for (Callback c : new ArrayList<>(callbacks)) c.surfaceCreated(this); }
        if (now && (w != getWidth() || h != getHeight())) { w = getWidth(); h = getHeight(); for (Callback c : new ArrayList<>(callbacks)) c.surfaceChanged(this, 1, w, h); }
        if (!now && there) { there = false; surface.valid = false; for (Callback c : new ArrayList<>(callbacks)) c.surfaceDestroyed(this); }
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); desktop.Desktop.surfaces.add(this); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); check(false); desktop.Desktop.surfaces.remove(this); }
    @Override protected void onDraw(Canvas c) {
        try (io.github.humbleui.skija.Paint p = new io.github.humbleui.skija.Paint()) {
            p.setBlendMode(io.github.humbleui.skija.BlendMode.CLEAR);
            c.skia().drawRect(io.github.humbleui.types.Rect.makeWH(getWidth(), getHeight()), p);
        }
    }
}
