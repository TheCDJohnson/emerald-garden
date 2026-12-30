package android.content;

import android.net.Uri;
import android.os.Bundle;
import org.json.*;

public class Intent {
    public static final String ACTION_VIEW = "android.intent.action.VIEW", ACTION_MAIN = "android.intent.action.MAIN", ACTION_SEND = "android.intent.action.SEND", ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT", ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT",
        CATEGORY_OPENABLE = "o", EXTRA_TITLE = "title", EXTRA_TEXT = "text", EXTRA_SUBJECT = "subject", EXTRA_ALLOW_MULTIPLE = "multiple", EXTRA_INTENT = "intent", EXTRA_STREAM = "stream";
    public static final int FLAG_ACTIVITY_NEW_TASK = 0x10000000, FLAG_ACTIVITY_CLEAR_TOP = 0x4000000, FLAG_ACTIVITY_SINGLE_TOP = 0x20000000, FLAG_GRANT_READ_URI_PERMISSION = 1, FLAG_GRANT_WRITE_URI_PERMISSION = 2;
    private String action, target;
    private Uri data;
    private ClipData clip;
    private final Bundle extras = new Bundle();
    public Intent() { }
    public Intent(String action) { this.action = action; }
    public Intent(String action, Uri data) { this.action = action; this.data = data; }
    public Intent(Context c, Class<?> to) { target = to.getName(); }
    public String getAction() { return action; }
    public String getTarget() { return target; }
    public Uri getData() { return data; }
    public Intent setData(Uri u) { data = u; return this; }
    public Intent setType(String t) { return this; }
    public Intent addCategory(String c) { return this; }
    public Intent addFlags(int f) { return this; }
    public Intent setFlags(int f) { return this; }
    public Intent setPackage(String p) { return this; }
    public ClipData getClipData() { return clip; }
    public void setClipData(ClipData c) { clip = c; }
    public static Intent createChooser(Intent i, CharSequence title) { return i; }
    private Intent put(String k, Object v) { if (v == null) extras.map.remove(k); else extras.map.put(k, v); return this; }
    public Intent putExtra(String k, String v) { return put(k, v); }
    public Intent putExtra(String k, boolean v) { return put(k, v); }
    public Intent putExtra(String k, int v) { return put(k, v); }
    public Intent putExtra(String k, long v) { return put(k, v); }
    public Intent putExtra(String k, String[] v) { return put(k, v); }
    public Intent putExtras(Intent i) { extras.map.putAll(i.extras.map); return this; }
    public Bundle getExtras() { return extras; }
    public boolean hasExtra(String k) { return extras.map.containsKey(k); }
    public void removeExtra(String k) { extras.map.remove(k); }
    public String getStringExtra(String k) { return extras.map.get(k) instanceof String s ? s : null; }
    public boolean getBooleanExtra(String k, boolean o) { return extras.getBoolean(k, o); }
    public int getIntExtra(String k, int o) { return extras.getInt(k, o); }
    public String[] getStringArrayExtra(String k) { return extras.map.get(k) instanceof String[] s ? s : null; }
    /** For another process. */
    public String save() {
        JSONObject o = new JSONObject(), x = new JSONObject();
        extras.map.forEach((k, v) -> x.put(k, v instanceof String[] a ? new JSONArray(a) : v));
        return o.put("target", target).put("action", action).put("data", data == null ? null : data.toString()).put("extras", x).toString();
    }
    public static Intent load(String s) {
        JSONObject o = new JSONObject(s), x = o.getJSONObject("extras");
        Intent i = new Intent(o.optString("action", null));
        i.target = o.optString("target", null);
        if (o.has("data")) i.data = Uri.parse(o.getString("data"));
        for (String k : x.keySet()) { Object v = x.get(k); if (v instanceof JSONArray a) { String[] l = new String[a.length()]; for (int n = 0; n < l.length; n++) l[n] = a.getString(n); v = l; } i.extras.map.put(k, v); }
        return i;
    }
}
