package desktop;

import static org.lwjgl.util.nfd.NativeFileDialog.*;

import java.io.File;
import java.util.*;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.*;

/** The system's own file dialog. */
final class Files3 {
    static List<File> ask(long window, boolean save, String name, boolean many) {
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
