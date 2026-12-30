package android.graphics;

import io.github.humbleui.skija.*;

public class Path {
    public enum Direction { CW, CCW }
    public enum Op { DIFFERENCE, INTERSECT, UNION, XOR, REVERSE_DIFFERENCE }
    public enum FillType { WINDING, EVEN_ODD }
    private PathBuilder b = new PathBuilder();
    private io.github.humbleui.skija.Path made;
    private boolean even;
    public Path() { }
    public Path(Path p) { set(p); }
    public Path(io.github.humbleui.skija.Path p) { b = new PathBuilder(p); }
    public void set(Path p) { b = new PathBuilder(p.skia()); even = p.even; made = null; }
    public io.github.humbleui.skija.Path skia() { if (made == null) made = b.snapshot(); return made; }
    private PathBuilder to() { made = null; return b; }
    private static PathDirection way(Direction d) { return d == Direction.CW ? PathDirection.CLOCKWISE : PathDirection.COUNTER_CLOCKWISE; }
    public void rewind() { to().reset(); if (even) b.setFillMode(PathFillMode.EVEN_ODD); }
    public void reset() { rewind(); }
    public boolean isEmpty() { return b.countPoints() == 0; }
    public FillType getFillType() { return even ? FillType.EVEN_ODD : FillType.WINDING; }
    public void setFillType(FillType t) { even = t == FillType.EVEN_ODD; to().setFillMode(even ? PathFillMode.EVEN_ODD : PathFillMode.WINDING); }
    public void moveTo(float x, float y) { to().moveTo(x, y); }
    public void lineTo(float x, float y) { to().lineTo(x, y); }
    public void quadTo(float a, float b, float x, float y) { to().quadTo(a, b, x, y); }
    public void cubicTo(float a, float b, float c, float d, float x, float y) { to().cubicTo(a, b, c, d, x, y); }
    public void rMoveTo(float x, float y) { to().rMoveTo(x, y); }
    public void rLineTo(float x, float y) { to().rLineTo(x, y); }
    public void rQuadTo(float a, float b, float x, float y) { to().rQuadTo(a, b, x, y); }
    public void rCubicTo(float a, float b, float c, float d, float x, float y) { to().rCubicTo(a, b, c, d, x, y); }
    public void close() { to().closePath(); }
    public void arcTo(RectF r, float from, float sweep) { to().arcTo(r.skia(), from, sweep, false); }
    public void arcTo(RectF r, float from, float sweep, boolean move) { to().arcTo(r.skia(), from, sweep, move); }
    public void arcTo(float l, float t, float r, float b, float from, float sweep, boolean move) { arcTo(new RectF(l, t, r, b), from, sweep, move); }
    public void addArc(RectF r, float from, float sweep) { to().addArc(r.skia(), from, sweep); }
    public void addCircle(float x, float y, float r, Direction d) { to().addCircle(x, y, r, way(d)); }
    public void addOval(RectF r, Direction d) { to().addOval(r.skia(), way(d)); }
    public void addOval(float l, float t, float r, float b, Direction d) { addOval(new RectF(l, t, r, b), d); }
    public void addRect(RectF r, Direction d) { to().addRect(r.skia(), way(d)); }
    public void addRect(float l, float t, float r, float b, Direction d) { addRect(new RectF(l, t, r, b), d); }
    public void addRoundRect(RectF r, float x, float y, Direction d) { to().addRRect(io.github.humbleui.types.RRect.makeLTRB(r.left, r.top, r.right, r.bottom, x, y), way(d)); }
    public void addRoundRect(float l, float t, float r, float b, float x, float y, Direction d) { addRoundRect(new RectF(l, t, r, b), x, y, d); }
    public void addPath(Path p) { to().addPath(p.skia()); }
    public void addPath(Path p, float x, float y) { to().addPath(p.skia(), x, y); }
    public void offset(float x, float y) { to().offset(x, y); }
    public void transform(Matrix m) { to().transform(m.skia()); }
    public boolean op(Path p, Op op) { return op(this, p, op); }
    public boolean op(Path p, Path q, Op op) {
        io.github.humbleui.skija.Path r = io.github.humbleui.skija.Path.makeCombining(p.skia(), q.skia(), PathOp.valueOf(op.name()));
        if (r == null) return false;
        b = new PathBuilder(r); made = r;
        return true;
    }
    public void computeBounds(RectF out, boolean exact) { io.github.humbleui.types.Rect r = skia().computeTightBounds(); out.set(r.getLeft(), r.getTop(), r.getRight(), r.getBottom()); }
}
