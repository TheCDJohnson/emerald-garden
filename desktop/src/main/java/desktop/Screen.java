package desktop;

import android.graphics.Bitmap;

/** What the native parts draw into the window. Coordinates are OpenGL's, from the bottom left. */
public class Screen {
    /** [getProc] is GLFW's address of glfwGetProcAddress. Once, with the window's context current. */
    static native void gameOpen(long getProc);
    /** Draws the picture of the game that is due now. False when there is none yet. */
    static native boolean game(int x, int y, int w, int h, long nanos);
    /** [windows] are GLFW's hidden ones, whose contexts share everything with that of the window. The first is for Dolphin's picture. */
    static native void gardenOpen(long getProc, long makeCurrent, long[] windows);
    /** The picture of the garden: tells its texture, and in [size] how large it is. */
    static native int garden(int[] size);
    static native void gardenSize(int w, int h);
}
