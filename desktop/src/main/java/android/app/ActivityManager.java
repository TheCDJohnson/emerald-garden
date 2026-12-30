package android.app;

import java.util.*;

public class ActivityManager {
    public static class RunningAppProcessInfo { public String processName; }
    public List<RunningAppProcessInfo> getRunningAppProcesses() { List<RunningAppProcessInfo> l = new ArrayList<>(); for (String n : desktop.Desktop.children()) { RunningAppProcessInfo i = new RunningAppProcessInfo(); i.processName = "app.emeraldgarden" + n; l.add(i); } return l; }
    public List<ApplicationExitInfo> getHistoricalProcessExitReasons(String p, int pid, int most) { return new ArrayList<>(); }
}
