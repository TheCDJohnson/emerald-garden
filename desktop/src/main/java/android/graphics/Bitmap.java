package android.graphics;

import io.github.humbleui.skija.*;
import java.nio.*;

/** Pixels outside of Java's own memory, red first, so that the native parts can write them. */
public class Bitmap {
    public enum Config { ARGB_8888, ALPHA_8, RGB_565 }
    private final int width, height;
    /** The native parts look for these two by name. */
    public final ByteBuffer pixels;
    public volatile boolean changed = true;
    private Image image;
    private Surface surface;
    private Bitmap(int w, int h) { width = w; height = h; pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder()); }
    public static Bitmap createBitmap(int w, int h, Config c) { if (w <= 0 || h <= 0) throw new IllegalArgumentException("width and height must be > 0"); return new Bitmap(w, h); }
    public static Bitmap createBitmap(int[] colors, int w, int h, Config c) { Bitmap b = new Bitmap(w, h); b.setPixels(colors, 0, w, 0, 0, w, h); return b; }
    public static Bitmap createScaledBitmap(Bitmap from, int w, int h, boolean smooth) {
        Bitmap b = new Bitmap(w, h);
        Paint p = new Paint(); p.setFilterBitmap(smooth);
        new Canvas(b).drawBitmap(from, null, new RectF(0, 0, w, h), p);
        return b;
    }
    private ImageInfo info() { return new ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL); }
    private long address() { return io.github.humbleui.skija.impl.BufferUtil.getPointerFromByteBuffer(pixels); }
    synchronized Image skia() {
        if (image == null || changed) { changed = false; if (image != null) image.close(); image = Image.makeRasterFromPixmap(Pixmap.make(info(), address(), width * 4)); }
        return image;
    }
    io.github.humbleui.skija.Canvas draw() { if (surface == null) surface = Surface.makeRasterDirect(info(), address(), width * 4); return surface.getCanvas(); }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public boolean isRecycled() { return false; }
    public void recycle() { }
    public boolean isPremultiplied() { return true; }
    public void setHasAlpha(boolean on) { }
    public void setHasMipMap(boolean on) { }
    private static int swap(int c) { int a = c >>> 24, r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255; if (a != 255) { r = r * a / 255; g = g * a / 255; b = b * a / 255; } return a << 24 | b << 16 | g << 8 | r; }
    private static int back(int c) { int a = c >>> 24, b = c >> 16 & 255, g = c >> 8 & 255, r = c & 255; if (a != 255 && a != 0) { r = Math.min(255, r * 255 / a); g = Math.min(255, g * 255 / a); b = Math.min(255, b * 255 / a); } return a << 24 | r << 16 | g << 8 | b; }
    public void setPixel(int x, int y, int c) { pixels.putInt((y * width + x) * 4, swap(c)); changed = true; }
    public int getPixel(int x, int y) { return back(pixels.getInt((y * width + x) * 4)); }
    public void setPixels(int[] from, int offset, int stride, int x, int y, int w, int h) {
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) pixels.putInt(((y + j) * width + x + i) * 4, swap(from[offset + j * stride + i]));
        changed = true;
    }
    public void getPixels(int[] to, int offset, int stride, int x, int y, int w, int h) { for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) to[offset + j * stride + i] = getPixel(x + i, y + j); }
    public void eraseColor(int c) { for (int i = 0; i < width * height; i++) pixels.putInt(i * 4, swap(c)); changed = true; }
}
