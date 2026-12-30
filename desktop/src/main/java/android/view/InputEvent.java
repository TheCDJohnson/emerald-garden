package android.view;

public abstract class InputEvent { int source; public int getSource() { return source; } public boolean isFromSource(int s) { return (source & s) == s; } public int getDeviceId() { return 0; } }
