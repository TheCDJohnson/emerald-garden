package android.os;

public class Process {
    public static int myPid() { return (int) ProcessHandle.current().pid(); }
    public static void killProcess(int pid) { if (pid == myPid()) desktop.Desktop.leave(); }
    public static final int THREAD_PRIORITY_URGENT_AUDIO = -19, THREAD_PRIORITY_URGENT_DISPLAY = -8, THREAD_PRIORITY_DISPLAY = -4;
    public static void setThreadPriority(int p) { Thread.currentThread().setPriority(Thread.MAX_PRIORITY); }
}
