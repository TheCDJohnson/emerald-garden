package desktop;

import java.io.*;
import java.nio.channels.*;

/** The few things that the system itself has to do. */
final class Alone {
    private static FileLock lock;
    /** False when the program is open already. Two of them would write the same files. */
    @SuppressWarnings("resource") static boolean first(File home) {
        try { lock = new RandomAccessFile(new File(home, "open"), "rw").getChannel().tryLock(); return lock != null; } catch (IOException e) { return true; }
    }
    private static native void allow(int pid);
    /** Windows only lets a window come to the front when the one that is there agrees. */
    static void letParentIn() { try { if (Desktop.windows()) ProcessHandle.current().parent().ifPresent(p -> { Sound.volume(-1, 0); allow((int) p.pid()); }); } catch (UnsatisfiedLinkError e) { } }
    private static native void tell0(String text);
    static void tell(String text) { System.err.println(text); try { Sound.volume(-1, 0); tell0(text); } catch (UnsatisfiedLinkError e) { } if (!Desktop.windows()) box(text); }
    /** With what a desktop has for it. */
    private static void box(String text) {
        for (String[] with : new String[][] {{"kdialog", "--title", "Emerald Garden", "--error", text}, {"zenity", "--error", "--title=Emerald Garden", "--text=" + text}})
            try { new ProcessBuilder(with).start().waitFor(); return; } catch (IOException | InterruptedException e) { }
    }
}
