package android.os;

public class SystemClock {
    private static final long START = System.nanoTime() - 1_000_000_000L * 3600;
    public static long uptimeMillis() { return (System.nanoTime() - START) / 1_000_000; }
    public static long elapsedRealtime() { return uptimeMillis(); }
    public static long elapsedRealtimeNanos() { return System.nanoTime() - START; }
    public static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
}
