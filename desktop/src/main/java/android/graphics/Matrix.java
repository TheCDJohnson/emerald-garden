package android.graphics;

public class Matrix {
    float[] m = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    public void reset() { m = new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1}; }
    public void setTranslate(float x, float y) { m = new float[] {1, 0, x, 0, 1, y, 0, 0, 1}; }
    public void setScale(float x, float y) { m = new float[] {x, 0, 0, 0, y, 0, 0, 0, 1}; }
    public void setScale(float x, float y, float px, float py) { m = new float[] {x, 0, px - x * px, 0, y, py - y * py, 0, 0, 1}; }
    public void setRotate(float a, float px, float py) {
        float s = (float) Math.sin(Math.toRadians(a)), c = (float) Math.cos(Math.toRadians(a));
        m = new float[] {c, -s, px - c * px + s * py, s, c, py - s * px - c * py, 0, 0, 1};
    }
    public void setRotate(float a) { setRotate(a, 0, 0); }
    private void post(Matrix o) {
        float[] r = new float[9];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) r[i * 3 + j] = o.m[i * 3] * m[j] + o.m[i * 3 + 1] * m[3 + j] + o.m[i * 3 + 2] * m[6 + j];
        m = r;
    }
    public boolean postTranslate(float x, float y) { Matrix o = new Matrix(); o.setTranslate(x, y); post(o); return true; }
    public boolean postScale(float x, float y) { Matrix o = new Matrix(); o.setScale(x, y); post(o); return true; }
    public boolean postRotate(float a) { Matrix o = new Matrix(); o.setRotate(a); post(o); return true; }
    public boolean postRotate(float a, float x, float y) { Matrix o = new Matrix(); o.setRotate(a, x, y); post(o); return true; }
    public io.github.humbleui.skija.Matrix33 skia() { return new io.github.humbleui.skija.Matrix33(m); }
}
