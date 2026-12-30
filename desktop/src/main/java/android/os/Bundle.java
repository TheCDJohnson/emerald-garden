package android.os;

import java.util.*;

public class Bundle {
    public final Map<String, Object> map = new LinkedHashMap<>();
    public String getString(String k) { return (String) map.get(k); }
    public void putString(String k, String v) { map.put(k, v); }
    public boolean getBoolean(String k) { return getBoolean(k, false); }
    public boolean getBoolean(String k, boolean o) { return map.get(k) instanceof Boolean b ? b : o; }
    public void putBoolean(String k, boolean v) { map.put(k, v); }
    public int getInt(String k, int o) { return map.get(k) instanceof Number n ? n.intValue() : o; }
    public int getInt(String k) { return getInt(k, 0); }
    public void putInt(String k, int v) { map.put(k, v); }
    public boolean containsKey(String k) { return map.containsKey(k); }
}
