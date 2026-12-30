package android.content;

public class ClipboardManager { public void setPrimaryClip(ClipData d) { desktop.Desktop.clipboard(d.getItemAt(0).getText().toString()); } }
