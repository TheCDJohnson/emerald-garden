package android.app;

public class ApplicationExitInfo {
    public static final int REASON_EXIT_SELF = 1, REASON_SIGNALED = 2, REASON_LOW_MEMORY = 3, REASON_CRASH = 4, REASON_CRASH_NATIVE = 5, REASON_ANR = 6;
    public int getReason() { return 0; } public int getStatus() { return 0; } public String getDescription() { return null; } public String getProcessName() { return ""; } public java.io.InputStream getTraceInputStream() { return null; }
}
