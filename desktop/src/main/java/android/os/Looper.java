package android.os;

import java.util.*;

/** The only one is that of the window's thread. */
public class Looper {
    private static final Looper MAIN = new Looper();
    static final class Task { long at, order; Runnable run; Object owner; }
    private final PriorityQueue<Task> queue = new PriorityQueue<>((a, b) -> a.at != b.at ? Long.compare(a.at, b.at) : Long.compare(a.order, b.order));
    private long order;
    private Thread thread = Thread.currentThread();
    public static Looper getMainLooper() { return MAIN; }
    public static Looper myLooper() { return Thread.currentThread() == MAIN.thread ? MAIN : null; }
    public Thread getThread() { return thread; }
    public void own() { thread = Thread.currentThread(); }
    void add(Runnable r, long at, Object owner) { synchronized (queue) { Task t = new Task(); t.at = at; t.order = order++; t.run = r; t.owner = owner; queue.add(t); } desktop.Desktop.wake(); }
    void remove(Runnable r, Object owner) { synchronized (queue) { queue.removeIf(t -> t.owner == owner && (r == null || t.run.equals(r))); } }
    /** Runs what is due, and gives how many milliseconds there are until the next. */
    public long run() {
        long end = SystemClock.uptimeMillis();
        while (true) {
            Task t;
            synchronized (queue) {
                t = queue.peek();
                if (t == null) return 1000;
                if (t.at > end) return Math.max(0, t.at - SystemClock.uptimeMillis());
                queue.poll();
            }
            t.run.run();
        }
    }
}
