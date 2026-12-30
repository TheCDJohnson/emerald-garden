package android.content;

import java.util.*;

public interface SharedPreferences {
    interface OnSharedPreferenceChangeListener { void onSharedPreferenceChanged(SharedPreferences p, String key); }
    interface Editor {
        Editor putString(String k, String v); Editor putBoolean(String k, boolean v); Editor putInt(String k, int v); Editor putLong(String k, long v); Editor putFloat(String k, float v); Editor putStringSet(String k, Set<String> v);
        Editor remove(String k); Editor clear(); boolean commit(); void apply();
    }
    Map<String, ?> getAll();
    String getString(String k, String other); boolean getBoolean(String k, boolean other); int getInt(String k, int other); long getLong(String k, long other); float getFloat(String k, float other); Set<String> getStringSet(String k, Set<String> other);
    boolean contains(String k); Editor edit();
}
