package android.content;

public class ClipboardManager { public void setPrimaryClip(ClipData d) { desktop.Desktop.clipboard(d.getItemAt(0).getText().toString()); }
    public ClipData getPrimaryClip() { String s = desktop.Desktop.clipboard(); return s == null ? null : ClipData.newPlainText("", s); }
 }
