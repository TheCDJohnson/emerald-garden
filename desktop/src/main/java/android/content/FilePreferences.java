package android.content;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Kept as JSON. It is read again when another part of the program, which is another process, has written it. */
class FilePreferences implements SharedPreferences {
    private static final Map<File, FilePreferences> all = new HashMap<>();
    private final File file;
    private Map<String, Object> map = new LinkedHashMap<>();
    private long stamp = -1, size = -1;
    private FilePreferences(File f) { file = f; }
    static synchronized FilePreferences of(File f) { return all.computeIfAbsent(f, FilePreferences::new); }

    private synchronized Map<String, Object> now() {
        if (file.lastModified() == stamp && file.length() == size) return map;
        Map<String, Object> m = new LinkedHashMap<>();
        stamp = file.lastModified(); size = file.length();
        if (file.exists()) try {
            JSONObject o = new JSONObject(Files.readString(file.toPath()));
            for (String k : o.keySet()) { Object v = o.get(k); if (v instanceof JSONArray a) { Set<String> s = new LinkedHashSet<>(); for (Object x : a) s.add(x.toString()); v = s; } m.put(k, v); }
        } catch (Exception e) { e.printStackTrace(); }
        return map = m;
    }
    private synchronized boolean write(Map<String, Object> changes, boolean clear) {
        Map<String, Object> m = clear ? new LinkedHashMap<>() : new LinkedHashMap<>(now());
        changes.forEach((k, v) -> { if (v == null) m.remove(k); else m.put(k, v); });
        try {
            file.getParentFile().mkdirs();
            Path fresh = Path.of(file.getPath() + ".new");
            Files.writeString(fresh, new JSONObject(m).toString(1), StandardCharsets.UTF_8);
            if (!app.emeraldgarden.haul.FilesKt.moveTo(fresh.toFile(), file)) throw new IOException("Could not store " + file);
        } catch (IOException e) { e.printStackTrace(); map = m; return false; }
        map = m; stamp = file.lastModified(); size = file.length();
        return true;
    }
    @Override public Map<String, ?> getAll() { return new LinkedHashMap<>(now()); }
    @Override public String getString(String k, String o) { return now().get(k) instanceof String s ? s : o; }
    @Override public boolean getBoolean(String k, boolean o) { return now().get(k) instanceof Boolean b ? b : o; }
    @Override public int getInt(String k, int o) { return now().get(k) instanceof Number n ? n.intValue() : o; }
    @Override public long getLong(String k, long o) { return now().get(k) instanceof Number n ? n.longValue() : o; }
    @Override public float getFloat(String k, float o) { return now().get(k) instanceof Number n ? n.floatValue() : o; }
    @SuppressWarnings("unchecked") @Override public Set<String> getStringSet(String k, Set<String> o) { return now().get(k) instanceof Set<?> s ? (Set<String>) s : o; }
    @Override public boolean contains(String k) { return now().containsKey(k); }
    @Override public Editor edit() {
        return new Editor() {
            private final Map<String, Object> changes = new LinkedHashMap<>(); private boolean clear;
            private Editor put(String k, Object v) { changes.put(k, v); return this; }
            @Override public Editor putString(String k, String v) { return put(k, v); }
            @Override public Editor putBoolean(String k, boolean v) { return put(k, v); }
            @Override public Editor putInt(String k, int v) { return put(k, v); }
            @Override public Editor putLong(String k, long v) { return put(k, v); }
            @Override public Editor putFloat(String k, float v) { return put(k, (double) v); }
            @Override public Editor putStringSet(String k, Set<String> v) { return put(k, new LinkedHashSet<>(v)); }
            @Override public Editor remove(String k) { return put(k, null); }
            @Override public Editor clear() { clear = true; return this; }
            @Override public boolean commit() { return write(changes, clear); }
            @Override public void apply() { commit(); }
        };
    }
}
