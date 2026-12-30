package android.view;

import java.util.*;

public class Choreographer {
    public interface FrameCallback { void doFrame(long nanos); }
    private static final Choreographer ONE = new Choreographer();
    private List<Object> next = new ArrayList<>();
    public static Choreographer getInstance() { return ONE; }
    public void postFrameCallback(FrameCallback c) { synchronized (this) { next.add(c); } desktop.Desktop.wake(); }
    public void removeFrameCallback(FrameCallback c) { synchronized (this) { next.remove(c); } }
    void post(Runnable r) { synchronized (this) { next.add(r); } desktop.Desktop.wake(); }
    void remove(Runnable r) { synchronized (this) { next.removeIf(o -> o.equals(r)); } }
    public boolean waits() { synchronized (this) { return !next.isEmpty(); } }
    public void frame() {
        List<Object> now;
        synchronized (this) { now = next; next = new ArrayList<>(); }
        long t = System.nanoTime();
        for (Object o : now) if (o instanceof FrameCallback c) c.doFrame(t); else ((Runnable) o).run();
    }
}
