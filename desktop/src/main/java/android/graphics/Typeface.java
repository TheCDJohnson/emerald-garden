package android.graphics;

import io.github.humbleui.skija.*;
import java.util.*;

/** Roboto from the program's own folder, and for signs it does not have, a font of the system. */
public class Typeface {
    public static final int NORMAL = 0, BOLD = 1, ITALIC = 2, BOLD_ITALIC = 3;
    private static final Map<String, Typeface> all = new HashMap<>();
    public static final Typeface DEFAULT = of("Regular"), DEFAULT_BOLD = of("Bold"), SANS_SERIF = DEFAULT, MONOSPACE = DEFAULT;
    final io.github.humbleui.skija.Typeface skia;
    private final String name;
    private final Map<Integer, io.github.humbleui.skija.Typeface> others = new HashMap<>();
    private Typeface(String name, io.github.humbleui.skija.Typeface skia) { this.name = name; this.skia = skia; }

    private static synchronized Typeface of(String name) {
        return all.computeIfAbsent(name, n -> new Typeface(n, FontMgr.getDefault().makeFromFile(new java.io.File(desktop.Desktop.data(), "fonts/Roboto-" + n + ".ttf").getPath())));
    }
    public static Typeface create(String family, int style) {
        String weight = family == null ? "" : family.endsWith("-black") ? "Black" : family.endsWith("-medium") || (style & BOLD) != 0 ? "Bold" : "";
        return of((style & ITALIC) != 0 && weight.isEmpty() ? "Italic" : weight.isEmpty() ? "Regular" : weight);
    }
    public static Typeface create(Typeface t, int style) { return of((style & BOLD) != 0 ? "Bold" : (style & ITALIC) != 0 ? "Italic" : t == null ? "Regular" : t.name); }

    /** What draws this character. */
    synchronized io.github.humbleui.skija.Typeface forChar(int c) {
        if (c < 0x250) return skia;
        return others.computeIfAbsent(c, k -> {
            if (skia.getUTF32Glyph(k) != 0) return skia;
            Typeface signs = signs();
            if (signs.skia != null && signs.skia.getUTF32Glyph(k) != 0) return signs.skia;
            io.github.humbleui.skija.Typeface t = FontMgr.getDefault().matchFamilyStyleCharacter(null, FontStyle.NORMAL, new String[0], k);
            return t != null ? t : skia;
        });
    }
    private static Typeface signs() {
        return all.computeIfAbsent("signs", n -> { java.io.File f = new java.io.File(desktop.Desktop.data(), "fonts/Signs.ttf"); return new Typeface(n, f.exists() ? FontMgr.getDefault().makeFromFile(f.getPath()) : null); });
    }
}
