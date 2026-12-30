package android.net;

import java.io.File;

public class Uri {
    private final String s;
    private Uri(String s) { this.s = s; }
    public static Uri parse(String s) { return new Uri(s); }
    public static Uri fromFile(File f) { return new Uri(f.toURI().toString()); }
    public static String encode(String s) { return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"); }
    public File file() { return new File(java.net.URI.create(s)); }
    public String getScheme() { int i = s.indexOf(':'); return i < 0 ? null : s.substring(0, i); }
    public String getLastPathSegment() { return s.startsWith("file:") ? file().getName() : s.substring(s.lastIndexOf('/') + 1); }
    @Override public String toString() { return s; }
    @Override public boolean equals(Object o) { return o instanceof Uri u && u.s.equals(s); }
    @Override public int hashCode() { return s.hashCode(); }
}
