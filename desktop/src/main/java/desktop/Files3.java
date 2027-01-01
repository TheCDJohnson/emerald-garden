package desktop;

import static org.lwjgl.util.nfd.NativeFileDialog.*;

import java.io.File;
import java.util.*;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.*;

/** The system's own file dialog, for when the app's own (Picker) does not reach a place. */
final class Files3 {
    private static boolean asking;
    /** Asks, and hands over the files on the window's thread. None when the player thought better of it. */
    static void system(long window, boolean save, String name, boolean many, java.util.function.Consumer<List<File>> then) {
        String exe = System.getProperty("eg.exe");
        if (asking) return;
        asking = true;
        if (!Desktop.windows()) {
            // The desktop's own dialog, asked for over its portal, which waits for the answer.
            Thread t = new Thread(() -> { List<File> l = ask(save, name, many); Desktop.later(() -> { asking = false; then.accept(l); }); }, "file dialog");
            t.setDaemon(true);
            t.start();
            return;
        }
        String over = Long.toString(org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(window));
        Thread t = new Thread(() -> {
            List<File> l = new ArrayList<>();
            String wrong = null;
            try {
                List<String> words = new ArrayList<>(List.of(exe, "--pick", over, save ? "save" : many ? "many" : "open"));
                if (save && name != null) words.add(name);
                Process p = new ProcessBuilder(words).redirectError(ProcessBuilder.Redirect.DISCARD).start();
                p.getOutputStream().close();
                for (String s : new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R")) if (!s.isEmpty()) l.add(new File(s));
                int end = p.waitFor();
                if (end != 0) {
                    System.err.println("file dialog ended with " + end);
                    if (l.isEmpty()) wrong = "The Windows file window stopped (" + Integer.toHexString(end) + "). Try again.";
                    new ProcessBuilder(exe, "--pick", over, "free").start().waitFor();
                }
            } catch (java.io.IOException | InterruptedException e) { e.printStackTrace(); wrong = "The file window did not open: " + e.getMessage(); }
            String say = wrong;
            Desktop.later(() -> { asking = false; if (say != null) Desktop.toast(say, 6000); then.accept(l); });
        }, "file dialog");
        t.setDaemon(true);
        t.start();
    }

    private static List<File> ask(boolean save, String name, boolean many) {
        List<File> l = new ArrayList<>();
        org.lwjgl.system.Configuration.NFD_LINUX_PORTAL.set(true);
        if (NFD_Init() != NFD_OKAY) { Desktop.toast("The file dialog does not open: " + NFD_GetError(), 5000); return l; }
        try (MemoryStack m = MemoryStack.stackPush()) {
            PointerBuffer p = m.mallocPointer(1);
            if (save) { if (NFD_SaveDialog(p, null, null, name) == NFD_OKAY) { l.add(new File(p.getStringUTF8(0))); NFD_FreePath(p.get(0)); } }
            else if (!many) { if (NFD_OpenDialog(p, null, (CharSequence) null) == NFD_OKAY) { l.add(new File(p.getStringUTF8(0))); NFD_FreePath(p.get(0)); } }
            else if (NFD_OpenDialogMultiple(p, null, (CharSequence) null) == NFD_OKAY) {
                long all = p.get(0);
                int[] n = new int[1];
                NFD_PathSet_GetCount(all, n);
                for (int i = 0; i < n[0]; i++) if (NFD_PathSet_GetPath(all, i, p) == NFD_OKAY) { l.add(new File(p.getStringUTF8(0))); NFD_PathSet_FreePath(p.get(0)); }
                NFD_PathSet_Free(all);
            }
        } finally { NFD_Quit(); }
        return l;
    }
}
