package android.view;

import android.graphics.Rect;
import java.util.*;

/** Which one comes next in a direction: the nearest in it, and first of all one that lies in the same line. */
public class FocusFinder {
    private static Rect place(View v) { int[] at = new int[2]; v.getLocationInWindow(at); return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight()); }
    static View next(View root, View from, int way) {
        List<View> all = root.getFocusables(way);
        all.removeIf(v -> v == from || v instanceof android.widget.ScrollView || !v.isShown());
        if (way == View.FOCUS_FORWARD || way == View.FOCUS_BACKWARD) {
            List<View> l = root.getFocusables(way); l.removeIf(v -> v instanceof android.widget.ScrollView || !v.isShown());
            if (l.isEmpty()) return null;
            int i = l.indexOf(from);
            return l.get((i + (way == View.FOCUS_FORWARD ? 1 : l.size() - 1) + l.size()) % l.size());
        }
        Rect s = place(from);
        View best = null; Rect b = null;
        for (View v : all) { Rect r = place(v); if (ahead(s, r, way) && (b == null || better(way, s, r, b))) { best = v; b = r; } }
        return best;
    }
    private static boolean ahead(Rect s, Rect d, int way) {
        return switch (way) {
            case View.FOCUS_LEFT -> (s.right > d.right || s.left >= d.right) && s.left > d.left;
            case View.FOCUS_RIGHT -> (s.left < d.left || s.right <= d.left) && s.right < d.right;
            case View.FOCUS_UP -> (s.bottom > d.bottom || s.top >= d.bottom) && s.top > d.top;
            default -> (s.top < d.top || s.bottom <= d.top) && s.bottom < d.bottom;
        };
    }
    private static boolean better(int way, Rect s, Rect a, Rect b) {
        if (beats(way, s, a, b)) return true;
        if (beats(way, s, b, a)) return false;
        return weight(way, s, a) < weight(way, s, b);
    }
    private static long weight(int way, Rect s, Rect d) { long m = major(way, s, d), n = minor(way, s, d); return 13 * m * m + n * n; }
    private static boolean flat(int way) { return way == View.FOCUS_LEFT || way == View.FOCUS_RIGHT; }
    private static boolean beam(int way, Rect a, Rect b) { return flat(way) ? b.bottom > a.top && b.top < a.bottom : b.right > a.left && b.left < a.right; }
    private static boolean beats(int way, Rect s, Rect a, Rect b) {
        if (beam(way, s, b) || !beam(way, s, a)) return false;
        boolean to = switch (way) { case View.FOCUS_LEFT -> s.left >= b.right; case View.FOCUS_RIGHT -> s.right <= b.left; case View.FOCUS_UP -> s.top >= b.bottom; default -> s.bottom <= b.top; };
        if (!to || flat(way)) return true;
        int far = Math.max(1, way == View.FOCUS_UP ? s.top - b.top : b.bottom - s.bottom);
        return major(way, s, a) < far;
    }
    private static int major(int way, Rect s, Rect d) { return Math.max(0, switch (way) { case View.FOCUS_LEFT -> s.left - d.right; case View.FOCUS_RIGHT -> d.left - s.right; case View.FOCUS_UP -> s.top - d.bottom; default -> d.top - s.bottom; }); }
    private static int minor(int way, Rect s, Rect d) { return flat(way) ? Math.abs(s.centerY() - d.centerY()) : Math.abs(s.centerX() - d.centerX()); }
}
