package android.content.res;

import java.io.*;

public class AssetManager {
    private static final File ROOT = new File(desktop.Desktop.data(), "assets");
    public InputStream open(String name) throws IOException { return new FileInputStream(new File(ROOT, name)); }
    public String[] list(String path) { File[] f = new File(ROOT, path).listFiles(); if (f == null) return new String[0]; String[] s = new String[f.length]; for (int i = 0; i < s.length; i++) s[i] = f[i].getName(); java.util.Arrays.sort(s); return s; }
}
