package desktop;

import static org.lwjgl.util.nfd.NativeFileDialog.*;

import java.io.File;
import java.util.*;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.*;

/** The system's own file dialog. */
final class Files3 {
    private static boolean asking;
    /** Asks, and hands over the files on the window's thread. None when the player thought better of it. */
    static void ask(long window, boolean save, String name, boolean many, java.util.function.Consumer<List<File>> then) {
        String exe = System.getProperty("eg.exe");
        if (exe == null || System.getProperty("eg.pick") != null) { then.accept(ask(window, save, name, many)); return; }
        if (asking) return;
        asking = true;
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

    private static List<File> ask(long window, boolean save, String name, boolean many) {
        List<File> l = new ArrayList<>();
        String test = System.getProperty("eg.pick");
        if (test != null) { for (String s : test.split(File.pathSeparator)) l.add(new File(s)); return l; }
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
