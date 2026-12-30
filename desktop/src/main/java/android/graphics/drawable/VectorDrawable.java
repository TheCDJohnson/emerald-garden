package android.graphics.drawable;

import android.graphics.*;
import io.github.humbleui.skija.PathFillMode;
import java.io.InputStream;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/** A drawing from res/drawable, read as the XML that it is. */
public class VectorDrawable extends Drawable {
    private interface Step { void draw(Canvas c); }
    private final List<Step> steps = new ArrayList<>();
    private float w, h, dw, dh;
    private int alpha = 255;

    public VectorDrawable(InputStream xml, float density) {
        try (xml) {
            Element root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml).getDocumentElement();
            w = num(root, "viewportWidth", 24); h = num(root, "viewportHeight", 24);
            dw = num(root, "width", 24) * density; dh = num(root, "height", 24) * density;
            read(root);
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    private static float num(Element e, String name, float other) { String s = e.getAttribute("android:" + name); return s.isEmpty() ? other : Float.parseFloat(s.replace("dp", "")); }
    private static int color(Element e, String name, String alpha) { String s = e.getAttribute("android:" + name); if (s.isEmpty()) return 0; int c = Color.parseColor(s); return c & 0xFFFFFF | Math.round((c >>> 24) * num(e, alpha, 1)) << 24; }

    private void read(Element of) {
        for (Node n = of.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element e)) continue;
            if (e.getTagName().equals("group")) {
                float px = num(e, "pivotX", 0), py = num(e, "pivotY", 0), sx = num(e, "scaleX", 1), sy = num(e, "scaleY", 1), r = num(e, "rotation", 0), x = num(e, "translateX", 0), y = num(e, "translateY", 0);
                steps.add(c -> { c.save(); c.translate(x + px, y + py); c.rotate(r); c.scale(sx, sy); c.translate(-px, -py); });
                read(e);
                steps.add(Canvas::restore);
            } else if (e.getTagName().equals("path")) {
                io.github.humbleui.skija.Path made = io.github.humbleui.skija.Path.makeFromSVGString(e.getAttribute("android:pathData"));
                if (e.getAttribute("android:fillType").equals("evenOdd")) made = made.makeWithFillMode(PathFillMode.EVEN_ODD);
                Path path = new Path(made);
                Paint fill = new Paint(1), line = new Paint(1);
                fill.setColor(color(e, "fillColor", "fillAlpha"));
                line.setColor(color(e, "strokeColor", "strokeAlpha"));
                line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(num(e, "strokeWidth", 0));
                String join = e.getAttribute("android:strokeLineJoin"), cap = e.getAttribute("android:strokeLineCap");
                if (!join.isEmpty()) line.setStrokeJoin(Paint.Join.valueOf(join.toUpperCase(Locale.ROOT)));
                if (!cap.isEmpty()) line.setStrokeCap(Paint.Cap.valueOf(cap.toUpperCase(Locale.ROOT)));
                steps.add(c -> { if (fill.getAlpha() != 0) c.drawPath(path, fill); if (line.getAlpha() != 0 && line.getStrokeWidth() > 0) c.drawPath(path, line); });
            }
        }
    }
    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        int n = alpha < 255 ? c.saveLayerAlpha(new RectF(b), alpha) : c.save();
        c.translate(b.left, b.top);
        c.scale(b.width() / w, b.height() / h);
        for (Step s : steps) s.draw(c);
        c.restoreToCount(n);
    }
    @Override public int getIntrinsicWidth() { return Math.round(dw); }
    @Override public int getIntrinsicHeight() { return Math.round(dh); }
    @Override public void setAlpha(int a) { alpha = a; }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
