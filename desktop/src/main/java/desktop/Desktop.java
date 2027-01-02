package desktop;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

import android.app.Activity;
import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.*;
import android.view.*;
import io.github.humbleui.skija.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import org.lwjgl.glfw.*;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;

/**
 * The app on a computer: one window, in which the same screens as on Android run on the layer in this folder. A level, the
 * garden and the tiny garden each have a process of their own there, and so they have here: it puts its window where this one
 * was. The first process stays below them and starts the next one.
 */
public final class Desktop {
    /** The screens are laid out as on a handheld with a screen 1080 pixels high, and drawn as large as the window is. */
    public static final int DPI = 360;
    private static final int HIGH = 1080, LEAST = 1440;
    public static final String VERSION = version();
    public static final List<SurfaceView> surfaces = new ArrayList<>();
    public static boolean touchMode, moves = true;

    private static long window;
    private static int winW = 1280, winH = 720, hz = 60;
    private static float scale = 1;
    private static final List<Activity> stack = new ArrayList<>();
    private static final Handler main = new Handler();
    private static volatile boolean layout = true, draw = true, awake;
    private static boolean child, running = true, shown, hidden;
    private static Overlay overlay;
    private static Consumer<Boolean> copied;
    private static Bitmap copyTo;

    // ---- places ----

    public static File data() { return new File(System.getProperty("eg.data", "data")); }
    public static File libraries() { return new File(System.getProperty("eg.libs", "lib")); }
    private static final File HOME = findHome();
    private static File findHome() {
        String own = System.getProperty("eg.home"), local = System.getenv("LOCALAPPDATA"), xdg = System.getenv("XDG_DATA_HOME");
        if (own != null) return new File(own);
        if (local != null) return new File(local, "Emerald Garden");
        return new File(xdg != null && !xdg.isEmpty() ? xdg : System.getProperty("user.home") + "/.local/share", "emerald-garden");
    }
    public static File home() { return HOME; }
    private static String version() { try { return java.nio.file.Files.readString(new File(data(), "version.txt").toPath()).trim(); } catch (IOException e) { return "0"; } }
    /** When this copy of the program was made, so that new files of Dolphin replace the old ones. */
    public static long built() { return new File(data(), "version.txt").lastModified(); }
    public static InputStream resource(String name) { try { return new FileInputStream(new File(data(), name)); } catch (FileNotFoundException e) { throw new RuntimeException(e); } }
    public static String name(Class<?> of, int id) { try { for (var f : of.getFields()) if (f.getInt(null) == id) return f.getName(); } catch (IllegalAccessException e) { } throw new IllegalArgumentException("no resource " + id); }
    private static final Context APP = new Context() { };
    public static Context app() { return APP; }

    public static int width() { return Math.round(winW / scale); }
    public static int height() { return Math.round(winH / scale); }
    public static float refresh() { return hz; }
    public static void wake() { if (awake) glfwPostEmptyEvent(); }
    public static void layoutAgain() { layout = true; draw = true; wake(); }
    public static void drawAgain() { draw = true; wake(); }
    public static String clipboard() { return glfwGetClipboardString(window); }
    private static android.widget.EditText writing() { return top() != null && !hidden && root().findFocus() instanceof android.widget.EditText t ? t : null; }
    public static void clipboard(String s) { glfwSetClipboardString(window, s); }
    public static void toast(String text, long ms) { Runnable r = () -> { if (overlay != null) overlay.toast(text, ms); }; if (Looper.myLooper() != null) r.run(); else main.post(r); }
    public static void dialog(Activity on, String title, String text, String yes, Runnable onYes, String no, Runnable onNo) { overlay.dialog(title, text, yes, onYes, no, onNo); }
    public static void copy(Bitmap to, Consumer<Boolean> done) { copyTo = to; copied = done; drawAgain(); }

    // ---- start ----

    public static void main(String[] args) throws Exception {
        System.setProperty("org.lwjgl.util.NoChecks", "true");
        Looper.getMainLooper().own();
        Intent first = null;
        for (int i = 0; i + 1 < args.length; i++) if (args[i].equals("--intent")) first = Intent.load(new String(Base64.getUrlDecoder().decode(args[i + 1]), StandardCharsets.UTF_8));
        child = first != null;
        HOME.mkdirs();
        log();
        if (!child && !Alone.first(HOME)) { System.err.println("Emerald Garden is open already."); System.exit(0); }
        open(first == null ? "" : first.getTarget());
        overlay = new Overlay(new ContextThemeWrapper(APP, 0));
        overlay.attach();
        if (child) listen(); else first = new Intent(APP, app.emeraldgarden.HomeActivity.class);
        Remote.start();
        if (System.getProperty("eg.remote") != null) app.emeraldgarden.Updates.INSTANCE.setLatest(() -> null);
        begin(first);
        try { loop(); } catch (Throwable t) { crash(t); }
        glfwDestroyWindow(window);
        glfwTerminate();
        Runtime.getRuntime().halt(0);
    }

    /** What would go to a console goes to a file, since the program has none. */
    private static void log() throws IOException {
        if (System.getProperty("eg.console") != null) return;
        File f = new File(HOME, child ? "log-" + ("" + ProcessHandle.current().pid()).hashCode() % 3 + ".txt" : "log.txt");
        System.setErr(new PrintStream(new FileOutputStream(f), true, StandardCharsets.UTF_8));
    }
    private static void crash(Throwable t) {
        t.printStackTrace();
        Thread.UncaughtExceptionHandler h = Thread.getDefaultUncaughtExceptionHandler();
        if (h != null) h.uncaughtException(Thread.currentThread(), t);
        if (child) say("ENDING");
        Runtime.getRuntime().halt(1);
    }

    private static SharedPreferences place() { return APP.getSharedPreferences("window", 0); }

    private static void open(String what) {
        GLFWErrorCallback.createPrint(System.err).set();
        // Wayland does not let a window choose its place, and each part of the app takes over that of the last. X11 is there beside it.
        if (!windows() && System.getenv("DISPLAY") != null) glfwInitHint(GLFW_PLATFORM, GLFW_PLATFORM_X11);
        if (!glfwInit()) throw new IllegalStateException("GLFW does not start");
        long monitor = glfwGetPrimaryMonitor();
        GLFWVidMode mode = glfwGetVideoMode(monitor);
        SharedPreferences p = place();
        int w = p.getInt("w", mode.width() * 3 / 4), h = p.getInt("h", mode.width() * 3 / 4 * 9 / 16);
        if (deck()) { int[] s = whole(mode); w = s[0]; h = s[1]; }
        int[][] versions = {{4, 6}, {4, 5}, {4, 4}, {4, 3}, {4, 1}, {3, 3}};
        glfwSetErrorCallback(null);
        for (int[] v : versions) {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, v[0]);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, v[1]);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
            glfwWindowHint(GLFW_DEPTH_BITS, 0);
            glfwWindowHint(GLFW_STENCIL_BITS, 0);
            glfwWindowHint(GLFW_AUTO_ICONIFY, GLFW_FALSE);
            window = glfwCreateWindow(w, h, "Emerald Garden", 0, 0);
            if (window != 0) break;
        }
        GLFWErrorCallback.createPrint(System.err).set();
        if (window == 0) { Alone.tell("Emerald Garden needs a graphics driver with OpenGL 3.3 or newer."); System.exit(1); }
        glfwSetWindowSizeLimits(window, 640, 400, GLFW_DONT_CARE, GLFW_DONT_CARE);
        if (p.contains("x")) glfwSetWindowPos(window, p.getInt("x", 60), p.getInt("y", 60));
        // The screen it was on may be gone.
        if (!p.contains("x") || on() == 0) glfwSetWindowPos(window, Math.max(0, (mode.width() - w) / 2), Math.max(30, (mode.height() - h) / 2));
        icon();
        if (deck()) fill(); else if (p.getBoolean("full", false)) full(true);
        glfwMakeContextCurrent(window);
        GL.createCapabilities();
        glfwSwapInterval(1);
        System.err.println("OpenGL " + glGetString(GL_VERSION) + ", " + glGetString(GL_RENDERER));
        long getProc = GLFW.Functions.GetProcAddress;
        if (what.endsWith(".GameActivity")) { android.util.Log.i("desktop", "level"); game = true; }
        if (what.endsWith(".GardenActivity") || what.endsWith(".StageActivity")) {
            garden = true;
            for (int i = 0; i < shared.length; i++) shared[i] = glfwCreateWindow(16, 16, "", 0, window);
            glfwMakeContextCurrent(window);
        }
        getProcAddress = getProc;
        ui = new Ui2();
        size();
        input();
        awake = true;
    }
    private static boolean game, garden, painterOpen;
    private static long getProcAddress;
    private static final long[] shared = new long[8];

    private static void icon() {
        try {
            GLFWImage.Buffer all = GLFWImage.malloc(3);
            int[] sizes = {16, 32, 48};
            for (int i = 0; i < 3; i++) {
                int n = sizes[i];
                Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
                android.graphics.drawable.Drawable d = APP.getDrawable(app.emeraldgarden.R.drawable.sprout);
                d.setBounds(0, 0, n, n);
                d.draw(new android.graphics.Canvas(b));
                icons.add(b);
                all.get(i).set(n, n, b.pixels);
            }
            glfwSetWindowIcon(window, all);
        } catch (RuntimeException e) { e.printStackTrace(); }
    }
    private static final List<Bitmap> icons = new ArrayList<>();

    // ---- the window ----

    private static boolean full;
    private static int wx, wy, ww, wh;
    private static long monitor() { long m = on(); return m != 0 ? m : glfwGetPrimaryMonitor(); }
    /** The screen with the middle of the window, or 0. */
    private static long on() {
        int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
        glfwGetWindowPos(window, x, y); glfwGetWindowSize(window, w, h);
        var all = glfwGetMonitors();
        for (int i = 0; all != null && i < all.limit(); i++) {
            int[] mx = new int[1], my = new int[1];
            glfwGetMonitorPos(all.get(i), mx, my);
            GLFWVidMode m = glfwGetVideoMode(all.get(i));
            int cx = x[0] + w[0] / 2, cy = y[0] + h[0] / 2;
            if (cx >= mx[0] && cy >= my[0] && cx < mx[0] + m.width() && cy < my[0] + m.height()) return all.get(i);
        }
        return 0;
    }
    private static int filledW, filledH;
    /**
     * For Gaming Mode. It may leave a window that asks for full screen at the size it has, and then shows it larger, with the sides cut off. A window
     * with just one possible size gets that size.
     */
    private static void fill() {
        GLFWVidMode mode = glfwGetVideoMode(glfwGetPrimaryMonitor());
        if (mode == null) return;
        int[] s = whole(mode);
        full = true;
        if (s[0] == filledW && s[1] == filledH) return;
        filledW = s[0]; filledH = s[1];
        System.err.println("Gaming Mode: " + mode.width() + " x " + mode.height() + ", window " + s[0] + " x " + s[1]);
        glfwSetWindowSizeLimits(window, s[0], s[1], s[0], s[1]);
        glfwSetWindowPos(window, 0, 0);
        glfwSetWindowSize(window, s[0], s[1]);
    }
    /** The size of [mode], but in the shape of the built-in screen when that is the only one: Steam may offer programs 1280 x 720 on the 1280 x 800 of a Steam Deck. */
    private static int[] whole(GLFWVidMode mode) {
        int w = mode.width(), h = mode.height();
        File[] all = new File(System.getProperty("eg.drm", "/sys/class/drm")).listFiles((d, n) -> n.startsWith("card") && n.contains("-"));
        File panel = null;
        int there = 0;
        for (File f : all == null ? new File[0] : all) if (line(f, "status").equals("connected")) { there++; if (f.getName().contains("eDP")) panel = f; }
        String[] size = panel == null || there != 1 ? new String[0] : line(panel, "modes").split("x");
        try {
            // The panel of the Steam Deck stands upright: 800x1280.
            int a = Integer.parseInt(size[0]), b = Integer.parseInt(size[1].replaceAll("\\D.*", "")), high = Math.round(w * (float) Math.min(a, b) / Math.max(a, b));
            if (w > h && Math.abs(high - h) > h / 50) h = high;
        } catch (RuntimeException e) { /* not known */ }
        return new int[] {w, h};
    }
    private static String line(File folder, String name) { try (BufferedReader r = new BufferedReader(new FileReader(new File(folder, name)))) { String s = r.readLine(); return s == null ? "" : s.trim(); } catch (IOException e) { return ""; } }

    private static void full(boolean on) {
        if (on == full || deck()) return;
        if (on) {
            int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
            glfwGetWindowPos(window, x, y); glfwGetWindowSize(window, w, h);
            wx = x[0]; wy = y[0]; ww = w[0]; wh = h[0];
            long m = monitor();
            GLFWVidMode v = glfwGetVideoMode(m);
            glfwSetWindowMonitor(window, m, 0, 0, v.width(), v.height(), v.refreshRate());
        } else glfwSetWindowMonitor(window, 0, wx, wy, ww, wh, GLFW_DONT_CARE);
        full = on;
        if (awake) glfwSwapInterval(1);
        place().edit().putBoolean("full", on).apply();
    }
    private static void remember() {
        if (full || glfwGetWindowAttrib(window, GLFW_ICONIFIED) != 0) return;
        int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
        glfwGetWindowPos(window, x, y); glfwGetWindowSize(window, w, h);
        place().edit().putInt("x", x[0]).putInt("y", y[0]).putInt("w", w[0]).putInt("h", h[0]).apply();
    }
    private static void size() {
        int[] w = new int[1], h = new int[1];
        glfwGetFramebufferSize(window, w, h);
        if (w[0] <= 0 || h[0] <= 0) return;
        float before = (float) winW / winH;
        winW = w[0]; winH = h[0];
        scale = Math.min(winH / (float) HIGH, winW / (float) LEAST);
        GLFWVidMode m = glfwGetVideoMode(monitor());
        hz = m == null || m.refreshRate() < 24 ? 60 : m.refreshRate();
        ui.size(winW, winH);
        layout = draw = true;
        // The main menu chooses its columns for the shape of the window when it is made.
        if (Math.abs(before - (float) winW / winH) > 0.02f && !child) { main.removeCallbacks(shape); main.postDelayed(shape, 250); }
    }
    private static final Runnable shape = () -> { Activity a = top(); if (a != null && shown) recreate(a); };

    private static long look;
    private static void loop() {
        int frames = 0;
        while (running) {
            long wait = Looper.getMainLooper().run();
            boolean live = !hidden && (Choreographer.getInstance().waits() || draw || layout || live());
            if (live) glfwPollEvents(); else glfwWaitEventsTimeout(Math.max(1, Math.min(wait, pads ? 8 : 250)) / 1000.0);
            pad();
            if (hidden || stack.isEmpty()) continue;
            // Another screen may have been plugged in.
            if (deck() && SystemClock.uptimeMillis() > look) { look = SystemClock.uptimeMillis() + 2000; fill(); }
            if (glfwGetWindowAttrib(window, GLFW_ICONIFIED) != 0) { SystemClock.sleep(15); Choreographer.getInstance().frame(); continue; }
            Choreographer.getInstance().frame();
            if (layout) lay();
            if (!(draw || layout || live())) continue;
            frame();
            if (!shown) appear();
        }
    }
    private static boolean live() { for (SurfaceView s : surfaces) if (s.getHolder().getSurface().isValid()) return true; return false; }

    private static void lay() {
        Activity a = top();
        // What changes while it is laid out asks for another go.
        for (int i = 0; i < 4 && layout; i++) {
            layout = false;
            int w = View.MeasureSpec.makeMeasureSpec(width(), View.MeasureSpec.EXACTLY), h = View.MeasureSpec.makeMeasureSpec(height(), View.MeasureSpec.EXACTLY);
            for (View v : List.of(a.getWindow().root(), overlay)) { v.measure(w, h); v.layout(0, 0, width(), height()); }
        }
        for (SurfaceView s : new ArrayList<>(surfaces)) s.check(s.isShown());
    }

    private static void frame() {
        boolean ours = draw;
        draw = false;
        if (ours) ui.draw(c -> {
            c.scale(scale, scale);
            var canvas = new android.graphics.Canvas(c, width(), height());
            top().getWindow().root().draw(canvas);
            overlay.draw(canvas);
        });
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glDisable(GL_SCISSOR_TEST);
        glViewport(0, 0, winW, winH);
        glClearColor(17 / 255f, 17 / 255f, 28 / 255f, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        for (SurfaceView s : surfaces) if (s.getHolder().getSurface().isValid()) paint(s);
        ui.show(winW, winH);
        String shot = shots;
        if (shot != null) { shots = null; save(shot); }
        glfwSwapBuffers(window);
        if (glfwGetWindowAttrib(window, GLFW_VISIBLE) == 0) SystemClock.sleep(8);
    }
    /** For the tests: the next picture of the window goes into this file. */
    static volatile String shots;
    private static void save(String to) {
        Bitmap b = Bitmap.createBitmap(winW, winH, Bitmap.Config.ARGB_8888);
        ByteBuffer raw = MemoryUtil.memAlloc(winW * winH * 4);
        glReadPixels(0, 0, winW, winH, GL_RGBA, GL_UNSIGNED_BYTE, raw);
        for (int y = 0; y < winH; y++) for (int x = 0; x < winW; x++) b.pixels.putInt((y * winW + x) * 4, raw.getInt(((winH - 1 - y) * winW + x) * 4) | (java.nio.ByteOrder.nativeOrder() == java.nio.ByteOrder.LITTLE_ENDIAN ? 0xFF000000 : 0xFF));
        MemoryUtil.memFree(raw);
        try (Image i = Image.makeRasterFromBytes(new ImageInfo(winW, winH, ColorType.RGBA_8888, ColorAlphaType.OPAQUE), bytes(b.pixels), winW * 4L)) { java.nio.file.Files.write(java.nio.file.Path.of(to), EncoderPNG.encode(i).getBytes()); } catch (IOException e) { e.printStackTrace(); }
    }
    private static byte[] bytes(ByteBuffer b) { byte[] a = new byte[b.capacity()]; b.duplicate().get(0, a); return a; }

    private static void paint(SurfaceView s) {
        int[] at = new int[2];
        s.getLocationInWindow(at);
        int x = Math.round(at[0] * scale), top = Math.round(at[1] * scale), w = Math.round((at[0] + s.getWidth()) * scale) - x, h = Math.round((at[1] + s.getHeight()) * scale) - top;
        int y = winH - top - h;
        if (w <= 0 || h <= 0) return;
        boolean some = false;
        try {
            if (game) {
                if (!painterOpen) { Screen.gameOpen(getProcAddress); painterOpen = true; }
                some = Screen.game(x, y, w, h, System.nanoTime());
            } else if (garden) {
                if (!painterOpen) { Screen.gardenOpen(getProcAddress, GLFW.Functions.MakeContextCurrent, shared); painterOpen = true; }
                Screen.gardenSize(w, h);
                int[] size = new int[2];
                int t = Screen.garden(size);
                if (t != 0) { ui.picture(t, x, y, w, h); some = true; }
            }
        } catch (UnsatisfiedLinkError e) { return; }
        if (copied != null) {
            Consumer<Boolean> done = copied; Bitmap to = copyTo; copied = null; copyTo = null;
            boolean ok = some;
            if (ok) ui.copy(x, y, w, h, to);
            main.post(() -> done.accept(ok));
        }
    }

    // ---- activities ----

    private static Activity top() { return stack.isEmpty() ? null : stack.get(stack.size() - 1); }

    /** Puts a new one on top. */
    private static void begin(Intent i) {
        Activity a;
        try { a = (Activity) Class.forName(i.getTarget()).getDeclaredConstructor().newInstance(); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        Activity old = top();
        a.setIntent(i);
        if (old != null && !hidden) old.toPause();
        a.getWindow().root().attach();
        a.create(null);
        stack.add(a);
        layout = true;
        a.toStart();
        a.toResume();
        if (old != null && !hidden) old.toStop();
        layout = true;
    }
    public static void recreate(Activity a) {
        int at = stack.indexOf(a);
        if (at < 0 || at != stack.size() - 1) return;
        android.os.Bundle saved = a.saved();
        Activity b;
        try { b = a.getClass().getDeclaredConstructor().newInstance(); } catch (ReflectiveOperationException e) { return; }
        b.setIntent(a.getIntent());
        a.toPause(); a.toStop();
        a.getWindow().root().detach();
        b.getWindow().root().attach();
        b.create(saved);
        stack.set(at, b);
        a.destroy();
        b.toStart(); b.toResume();
        layout = draw = true;
    }
    public static void finish(Activity a) {
        main.post(() -> {
            int at = stack.indexOf(a);
            if (at < 0) return;
            boolean front = at == stack.size() - 1;
            if (front && !hidden) { a.toPause(); }
            // In a process of its own this ends it, once something else is in its place on the screen.
            if (front && !hidden || child) a.toStop();
            stack.remove(a);
            a.getWindow().root().detach();
            a.destroy();
            if (child) { leave(); return; }
            Activity next = top();
            if (next == null) { running = false; remember(); return; }
            if (front && !hidden) { next.toStart(); next.toResume(); }
            layout = draw = true;
        });
    }

    private static final Map<String, String> PROCESSES = Map.of("app.emeraldgarden.GameActivity", ":game", "app.emeraldgarden.StageActivity", ":stage", "app.emeraldgarden.GardenActivity", ":garden", "app.emeraldgarden.TinyActivity", ":tiny");
    private static final class Child { String name; java.lang.Process process; PrintStream to; boolean seen, ending; }
    private static final List<Child> children = new ArrayList<>();
    private static boolean closing;
    public static List<String> children() { List<String> l = new ArrayList<>(); synchronized (children) { for (Child c : children) if (c.process.isAlive()) l.add(c.name); } return l; }

    public static void start(Intent i) {
        if (Intent.ACTION_VIEW.equals(i.getAction())) { browse(i.getData().toString()); return; }
        if (Intent.ACTION_SEND.equals(i.getAction())) { clipboard(String.valueOf(i.getStringExtra(Intent.EXTRA_TEXT))); toast("Copied. Paste it wherever you like.", 3000); return; }
        if (i.getTarget() == null) throw new ActivityNotFoundException();
        if (child) { say("START " + Base64.getUrlEncoder().encodeToString(i.save().getBytes(StandardCharsets.UTF_8))); return; }
        String process = PROCESSES.get(i.getTarget());
        if (process == null) { begin(i); if (hidden) appearAgain(); } else spawn(i, process);
    }

    private static void spawn(Intent i, String name) {
        Activity a = top();
        if (!hidden && a != null) a.toPause();
        remember();
        Child c = new Child();
        c.name = name;
        try {
            List<String> l = new ArrayList<>();
            String exe = System.getProperty("eg.exe");
            l.add(exe != null ? exe : ProcessHandle.current().info().command().orElse("java"));
            for (String k : List.of("eg.home", "eg.console", "eg.remote", "eg.pick")) if (System.getProperty(k) != null) l.add("-D" + k + "=" + System.getProperty(k));
            if (exe == null) {
                for (String k : List.of("eg.data", "eg.libs", "java.library.path")) l.add("-D" + k + "=" + System.getProperty(k));
                l.addAll(List.of("-cp", System.getProperty("java.class.path"), "desktop.Desktop"));
            }
            l.addAll(List.of("--intent", Base64.getUrlEncoder().encodeToString(i.save().getBytes(StandardCharsets.UTF_8))));
            ProcessBuilder b = new ProcessBuilder(l);
            b.redirectError(System.getProperty("eg.console") != null ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.appendTo(new File(HOME, "log-child.txt")));
            c.process = b.start();
        } catch (IOException e) { e.printStackTrace(); toast("That did not start: " + e.getMessage(), 4000); if (!hidden && a != null) a.toResume(); return; }
        c.to = new PrintStream(c.process.getOutputStream(), true, StandardCharsets.UTF_8);
        synchronized (children) { children.add(c); }
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.process.getInputStream(), StandardCharsets.UTF_8))) {
                for (String s; (s = r.readLine()) != null; ) { int at = s.indexOf("@@EG "); if (at < 0) continue; String m = s.substring(at + 5); main.post(() -> hear(c, m)); }
            } catch (IOException e) { }
            try { c.process.waitFor(); } catch (InterruptedException e) { }
            main.post(() -> gone(c));
        }, "child");
        t.setDaemon(true);
        t.start();
    }
    private static void hear(Child c, String m) {
        if (m.startsWith("START ")) start(Intent.load(new String(Base64.getUrlDecoder().decode(m.substring(6)), StandardCharsets.UTF_8)));
        else if (m.equals("SHOWN")) {
            c.seen = true;
            if (!hidden) { hidden = true; if (top() != null) top().toStop(); glfwHideWindow(window); }
            cover(c);
        } else if (m.equals("CLOSE")) closing = true;
        else if (m.equals("ENDING")) {
            c.ending = true;
            boolean next = false;
            synchronized (children) { for (Child o : children) if (o != c && !o.ending && o.process.isAlive()) next = true; }
            if (closing) { c.to.println("COVERED"); running = false; }
            else if (!next) { if (hidden) appearAgain(); else c.to.println("COVERED"); }
        }
    }
    /** Something else is on the screen now, so those that ended can go. */
    private static void cover(Child by) { synchronized (children) { for (Child o : children) if (o != by && o.ending) o.to.println("COVERED"); } }
    private static void gone(Child c) {
        synchronized (children) { children.remove(c); }
        boolean others; synchronized (children) { others = !children.isEmpty(); }
        if (closing) running = false;
        // It ended without a word.
        else if (!c.ending && !others) { if (hidden) appearAgain(); else if (top() != null) top().toResume(); }
    }
    /** The window of this process comes back, in the place that the last one left. */
    private static void appearAgain() {
        if (!hidden) return;
        hidden = false; shown = false;
        SharedPreferences p = place();
        if (deck()) fill(); else full(p.getBoolean("full", false));
        if (!full && p.contains("x")) { glfwSetWindowPos(window, p.getInt("x", 60), p.getInt("y", 60)); glfwSetWindowSize(window, p.getInt("w", 1280), p.getInt("h", 720)); }
        Activity a = top();
        a.toStart(); a.toResume();
        layout = draw = true;
    }
    /** The first picture is there. */
    private static void appear() {
        shown = true;
        glfwShowWindow(window);
        glfwFocusWindow(window);
        draw = true;
        if (child) say("SHOWN"); else { cover(null); if (!deck() && !place().getBoolean("hint", false)) { place().edit().putBoolean("hint", true).apply(); toast("Press F11 for full screen", 4000); } }
    }

    // In a process of its own:

    private static final PrintStream out = System.out;
    private static void say(String m) { synchronized (out) { out.println("@@EG " + m); out.flush(); } }
    private static volatile boolean covered;
    private static void listen() {
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) { for (String s; (s = r.readLine()) != null; ) if (s.equals("COVERED")) covered = true; } catch (IOException e) { }
            // The first process is gone, so nothing would come after this one.
            covered = true;
            main.post(() -> { if (!leaving && top() != null) top().finish(); });
        }, "parent");
        t.setDaemon(true);
        t.start();
    }
    private static boolean leaving;
    /** The end of this process. Its last picture stays until another window is over it. */
    public static void leave() {
        if (leaving) return;
        leaving = true;
        remember();
        Alone.letParentIn();
        say("ENDING");
        for (long end = SystemClock.uptimeMillis() + 12_000; !covered && SystemClock.uptimeMillis() < end; ) glfwWaitEventsTimeout(0.01);
        glfwHideWindow(window);
        Runtime.getRuntime().halt(0);
    }

    static void browse(String address) {
        try {
            if (!address.startsWith("https://")) throw new IOException(address);
            new ProcessBuilder(windows() ? new String[] {"rundll32", "url.dll,FileProtocolHandler", address} : new String[] {"xdg-open", address}).start();
        } catch (IOException e) { throw new ActivityNotFoundException(); }
    }
    /** Steam's Gaming Mode, as on the Steam Deck: one window at a time, which fills the screen, and no other programs beside it. */
    public static boolean deck() { return !windows() && (System.getenv("GAMESCOPE_WAYLAND_DISPLAY") != null || "gamescope".equalsIgnoreCase(System.getenv("XDG_CURRENT_DESKTOP"))); }
    public static boolean windows() { return File.separatorChar == '\\'; }

    public static void ask(Activity a, Intent i, int code) {
        main.post(() -> {
        boolean save = i.ACTION_CREATE_DOCUMENT.equals(i.getAction()), many = i.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
        String name = save ? i.getStringExtra(Intent.EXTRA_TITLE) : null, test = System.getProperty("eg.pick");
        Consumer<List<File>> then = l -> {
            // Keys that the dialog took are not down any more.
            letGo();
            if (l.isEmpty()) { a.result(code, Activity.RESULT_CANCELED, null); return; }
            Intent back = new Intent().setData(Uri.fromFile(l.get(0)));
            ClipData c = new ClipData();
            for (File f : l) c.addItem(new ClipData.Item(Uri.fromFile(f)));
            back.setClipData(c);
            a.result(code, Activity.RESULT_OK, back);
        };
        if (test != null) { List<File> l = new ArrayList<>(); for (String s : test.split(File.pathSeparator)) l.add(new File(s)); then.accept(l); return; }
        overlay.pick(i.getStringExtra(app.emeraldgarden.SetupPageKt.PART), name, many, chosen -> Files3.system(window, save, name, many, chosen), then);
        });
    }
    static void later(Runnable r) { main.post(r); glfwPostEmptyEvent(); }

    static boolean inFront() { return shown && !hidden; }
    static void remote(String[] w) {
        main.post(() -> {
            switch (w[0]) {
                case "shot" -> { shots = w[1]; draw = true; }
                case "key" -> { key(KeyEvent.ACTION_DOWN, Integer.parseInt(w[1]), 0); if (w.length < 3) key(KeyEvent.ACTION_UP, Integer.parseInt(w[1]), 0); }
                case "up" -> key(KeyEvent.ACTION_UP, Integer.parseInt(w[1]), 0);
                case "stick" -> { Arrays.fill(remoteAxes, 0); for (int i = 1; i < w.length; i++) remoteAxes[i - 1] = Float.parseFloat(w[i]); }
                case "tap" -> { mouseX = Float.parseFloat(w[1]) / scale; mouseY = Float.parseFloat(w[2]) / scale; touchMode = true; touch(MotionEvent.ACTION_DOWN); touch(MotionEvent.ACTION_UP); }
                case "wheel" -> { MotionEvent e = MotionEvent.wheel(mouseX, mouseY, Float.parseFloat(w[1])); top().dispatchGenericMotionEvent(e); }
                case "tree" -> tree(root(), 0);
                case "size" -> glfwSetWindowSize(window, Integer.parseInt(w[1]), Integer.parseInt(w[2]));
                case "close" -> close();
                case "say" -> System.err.println(top() + " focus " + root().findFocus());
                default -> System.err.println("remote: " + w[0]);
            }
        });
        glfwPostEmptyEvent();
    }
    private static final float[] remoteAxes = new float[6];

    // ---- keys, mouse and controller ----

    private static final Map<Integer, Integer> KEYS = Map.ofEntries(
        Map.entry(GLFW_KEY_UP, KeyEvent.KEYCODE_DPAD_UP), Map.entry(GLFW_KEY_DOWN, KeyEvent.KEYCODE_DPAD_DOWN), Map.entry(GLFW_KEY_LEFT, KeyEvent.KEYCODE_DPAD_LEFT), Map.entry(GLFW_KEY_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT),
        Map.entry(GLFW_KEY_W, KeyEvent.KEYCODE_DPAD_UP), Map.entry(GLFW_KEY_S, KeyEvent.KEYCODE_DPAD_DOWN), Map.entry(GLFW_KEY_A, KeyEvent.KEYCODE_DPAD_LEFT), Map.entry(GLFW_KEY_D, KeyEvent.KEYCODE_DPAD_RIGHT),
        Map.entry(GLFW_KEY_Z, KeyEvent.KEYCODE_BUTTON_A), Map.entry(GLFW_KEY_SPACE, KeyEvent.KEYCODE_BUTTON_A), Map.entry(GLFW_KEY_X, KeyEvent.KEYCODE_BUTTON_B), Map.entry(GLFW_KEY_C, KeyEvent.KEYCODE_BUTTON_X), Map.entry(GLFW_KEY_V, KeyEvent.KEYCODE_BUTTON_Y),
        Map.entry(GLFW_KEY_Q, KeyEvent.KEYCODE_BUTTON_L1), Map.entry(GLFW_KEY_E, KeyEvent.KEYCODE_BUTTON_R1), Map.entry(GLFW_KEY_ENTER, KeyEvent.KEYCODE_ENTER), Map.entry(GLFW_KEY_KP_ENTER, KeyEvent.KEYCODE_ENTER),
        Map.entry(GLFW_KEY_TAB, KeyEvent.KEYCODE_BUTTON_SELECT), Map.entry(GLFW_KEY_ESCAPE, KeyEvent.KEYCODE_BACK));
    private static final Map<Integer, int[]> STICKS = Map.of(GLFW_KEY_I, new int[] {MotionEvent.AXIS_RZ, -1}, GLFW_KEY_K, new int[] {MotionEvent.AXIS_RZ, 1}, GLFW_KEY_J, new int[] {MotionEvent.AXIS_Z, -1}, GLFW_KEY_L, new int[] {MotionEvent.AXIS_Z, 1});
    private static final Set<Integer> held = new HashSet<>();
    private static final Map<Integer, Integer> repeats = new HashMap<>();
    private static float mouseX, mouseY;
    private static boolean mouse;
    private static long closeAsked;

    private static void input() {
        glfwSetFramebufferSizeCallback(window, (w, x, y) -> size());
        glfwSetWindowRefreshCallback(window, w -> draw = true);
        glfwSetWindowFocusCallback(window, (w, on) -> { if (!on) letGo(); });
        glfwSetWindowCloseCallback(window, w -> { glfwSetWindowShouldClose(window, false); close(); });
        glfwSetKeyCallback(window, (w, key, code, action, mods) -> {
            if (action == GLFW_PRESS && (key == GLFW_KEY_F11 || key == GLFW_KEY_ENTER && (mods & GLFW_MOD_ALT) != 0)) { full(!full); return; }
            // Alt belongs to the system: Alt and Tab, Alt and F4.
            if ((mods & GLFW_MOD_ALT) != 0 && action != GLFW_RELEASE) return;
            android.widget.EditText field = writing();
            if (field != null && action != GLFW_RELEASE) {
                if (key == GLFW_KEY_BACKSPACE) { field.rubOut(); return; }
                if (key == GLFW_KEY_V && (mods & GLFW_MOD_CONTROL) != 0) { field.paste(clipboard()); return; }
                // The letters come through the other callback, and only the arrows, Enter and Escape are still keys.
                if (key < GLFW_KEY_ESCAPE) return;
            }
            // A key that went down as a letter in a field does not come up as a button.
            if (action == GLFW_PRESS) held.add(key); else if (action == GLFW_RELEASE && !held.remove(key)) return;
            Integer to = KEYS.get(key);
            // In the garden the arrows are the stick. In its menus nobody takes the stick, and so it becomes arrows again.
            if (garden && (STICKS.containsKey(key) || to != null && to >= 19 && to <= 22)) { sticks(true); return; }
            if (to == null) return;
            if (action == GLFW_RELEASE) key(KeyEvent.ACTION_UP, to, 0); else key(KeyEvent.ACTION_DOWN, to, action == GLFW_REPEAT ? repeats.merge(to, 1, Integer::sum) : first(to));
        });
        glfwSetCharCallback(window, (w, letter) -> { android.widget.EditText field = writing(); if (field != null) field.type(letter); });
        glfwSetCursorPosCallback(window, (w, x, y) -> {
            int[] a = new int[1], b = new int[1];
            glfwGetWindowSize(window, a, b);
            mouseX = (float) (x * winW / Math.max(1, a[0]) / scale); mouseY = (float) (y * winH / Math.max(1, b[0]) / scale);
            cursor(true);
            if (mouse) touch(MotionEvent.ACTION_MOVE);
        });
        glfwSetMouseButtonCallback(window, (w, button, action, mods) -> {
            cursor(true);
            if (button == GLFW_MOUSE_BUTTON_RIGHT) { key(action == GLFW_PRESS ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0); return; }
            if (button != GLFW_MOUSE_BUTTON_LEFT) return;
            mouse = action == GLFW_PRESS;
            if (mouse && !touchMode) { touchMode = true; View f = root().findFocus(); if (f != null && !f.isFocusableInTouchMode()) f.clearFocus(); }
            touch(mouse ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP);
        });
        glfwSetScrollCallback(window, (w, x, y) -> { MotionEvent e = MotionEvent.wheel(mouseX, mouseY, (float) y); if (overlay.busy()) overlay.dispatchGenericMotionEvent(e); else if (top() != null) top().dispatchGenericMotionEvent(e); });
        glfwSetDropCallback(window, null);
    }
    private static int first(int key) { repeats.put(key, 0); return 0; }
    private static long mouseMoved;
    private static boolean cursorOn = true;
    private static void cursor(boolean moved) {
        if (moved) mouseMoved = SystemClock.uptimeMillis();
        boolean on = SystemClock.uptimeMillis() - mouseMoved < 2500;
        if (on != cursorOn) { cursorOn = on; glfwSetInputMode(window, GLFW_CURSOR, on ? GLFW_CURSOR_NORMAL : GLFW_CURSOR_HIDDEN); }
    }
    private static View root() { return overlay.busy() ? overlay : top().getWindow().root(); }
    private static void touch(int action) { if (top() == null) return; MotionEvent e = MotionEvent.touch(action, mouseX, mouseY); if (overlay.busy()) overlay.dispatchTouchEvent(e); else top().dispatchTouchEvent(e); }

    /** The cross of the window. The garden saves first, and the whole program ends after it. */
    private static void close() {
        Activity a = top();
        if (a == null) { running = false; return; }
        long now = SystemClock.uptimeMillis();
        boolean again = closeAsked != 0 && now - closeAsked > 4000;
        if (closeAsked == 0) closeAsked = now;
        if (!child) { remember(); a.toPause(); a.toStop(); a.destroy(); running = false; return; }
        say("CLOSE");
        if (a instanceof app.emeraldgarden.GardenActivity g && !again) g.quit(); else a.finish();
    }

    /** One key goes to the screen, and when nobody there takes it, it becomes what Android makes of it. */
    private static void key(int action, int code, int repeat) {
        if (top() == null || hidden || leaving) return;
        KeyEvent e = new KeyEvent(action, code, repeat);
        boolean nav = code >= 19 && code <= 23 || code == KeyEvent.KEYCODE_ENTER;
        if (action == KeyEvent.ACTION_DOWN && nav && touchMode) { touchMode = false; if (root().findFocus() == null && root().requestFocus()) return; }
        if (overlay.busy() ? overlay.dispatchKeyEvent(e) : top().dispatchKeyEvent(e)) return;
        int other = switch (code) {
            case KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_START -> KeyEvent.KEYCODE_DPAD_CENTER;
            case KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BACK;
            default -> 0;
        };
        if (other != 0) { key(action, other, repeat); return; }
        if (action != KeyEvent.ACTION_DOWN) return;
        int way = switch (code) { case KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP; case KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN; case KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT; case KeyEvent.KEYCODE_DPAD_RIGHT -> View.FOCUS_RIGHT; default -> 0; };
        if (way == 0) return;
        View f = root().findFocus();
        if (f == null) { root().requestFocus(way); return; }
        View next = f.focusSearch(way);
        if (next != null) next.requestFocus(way);
    }

    private static void tree(View v, int in) {
        if (v.getVisibility() != View.VISIBLE) return;
        System.err.println("  ".repeat(in) + v.getClass().getSimpleName() + " " + v.getLeft() + "," + v.getTop() + " " + v.getWidth() + "x" + v.getHeight() + (v instanceof android.widget.TextView t ? " " + t.getText() : ""));
        if (v instanceof android.view.ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) tree(g.getChildAt(i), in + 1);
    }

    private static boolean pads;
    private static String padName;
    /** What the first controller calls itself, or null when there is none. */
    public static String padName() { return padName; }
    private static final GLFWGamepadState state = GLFWGamepadState.create();
    private static final int[] BUTTONS = {KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT};
    private static final boolean[] down = new boolean[BUTTONS.length];
    private static final long[] next = new long[BUTTONS.length];
    private static final int[] times = new int[BUTTONS.length];
    private static final float[] axes = new float[6], sent = new float[6];
    private static int synth; private static long synthNext; private static int synthTimes;

    private static float calm(float v) { float a = Math.abs(v); return a < 0.14f ? 0 : Math.signum(v) * Math.min(1, (a - 0.14f) / 0.82f); }

    private static void pad() {
        cursor(false);
        boolean mine = glfwGetWindowAttrib(window, GLFW_FOCUSED) != 0 && !hidden && !leaving;
        boolean[] now = new boolean[BUTTONS.length];
        Arrays.fill(axes, 0);
        pads = false;
        padName = null;
        for (int j = GLFW_JOYSTICK_1; j <= GLFW_JOYSTICK_4; j++) {
            if (!glfwJoystickIsGamepad(j) || !glfwGetGamepadState(j, state)) continue;
            pads = true;
            if (padName == null) padName = glfwGetGamepadName(j);
            if (!mine) continue;
            for (int b = 0; b < now.length; b++) now[b] |= state.buttons(b) == GLFW_PRESS;
            for (int a = 0; a < 6; a++) { float v = a < 4 ? calm(state.axes(a)) : (state.axes(a) + 1) / 2; if (Math.abs(v) > Math.abs(axes[a])) axes[a] = v; }
        }
        for (int a = 0; a < 6; a++) if (remoteAxes[a] != 0) axes[a] = remoteAxes[a];
        long t = SystemClock.uptimeMillis();
        for (int b = 0; b < now.length; b++) {
            if (now[b] && !down[b]) { down[b] = true; times[b] = 0; next[b] = t + 420; cursorOff(); key(KeyEvent.ACTION_DOWN, BUTTONS[b], 0); }
            else if (!now[b] && down[b]) { down[b] = false; key(KeyEvent.ACTION_UP, BUTTONS[b], 0); }
            else if (now[b] && t >= next[b]) { next[b] = t + 70; key(KeyEvent.ACTION_DOWN, BUTTONS[b], ++times[b]); }
        }
        sticks(false);
        if (synth != 0 && t >= synthNext) { synthNext = t + 90; key(KeyEvent.ACTION_DOWN, synth, ++synthTimes); }
    }
    private static void cursorOff() { mouseMoved = 0; }
    /** The sticks, and in the garden the keys that stand for them. */
    private static void sticks(boolean keys) {
        float[] v = axes.clone();
        if (garden) for (int k : held) {
            int[] s = STICKS.get(k);
            Integer d = KEYS.get(k);
            if (s != null) v[s[0] == MotionEvent.AXIS_Z ? 2 : 3] = s[1];
            else if (d != null) switch (d) { case KeyEvent.KEYCODE_DPAD_UP -> v[1] = -1; case KeyEvent.KEYCODE_DPAD_DOWN -> v[1] = 1; case KeyEvent.KEYCODE_DPAD_LEFT -> v[0] = -1; case KeyEvent.KEYCODE_DPAD_RIGHT -> v[0] = 1; default -> { } }
        }
        if (v[0] != 0 && v[1] != 0 && held.size() > 1 && Math.abs(v[0]) == 1 && Math.abs(v[1]) == 1) { v[0] *= 0.7071f; v[1] *= 0.7071f; }
        if (Arrays.equals(v, sent) || top() == null || hidden || leaving) return;
        System.arraycopy(v, 0, sent, 0, 6);
        MotionEvent e = MotionEvent.stick().with(MotionEvent.AXIS_X, v[0]).with(MotionEvent.AXIS_Y, v[1]).with(MotionEvent.AXIS_Z, v[2]).with(MotionEvent.AXIS_RZ, v[3]).with(MotionEvent.AXIS_LTRIGGER, v[4]).with(MotionEvent.AXIS_RTRIGGER, v[5]);
        boolean taken = !overlay.busy() && top().dispatchGenericMotionEvent(e);
        int way = taken ? 0 : Math.abs(v[0]) < 0.5f && Math.abs(v[1]) < 0.5f ? 0 : Math.abs(v[0]) > Math.abs(v[1]) ? v[0] < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT : v[1] < 0 ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_DPAD_DOWN;
        if (way != synth) {
            if (synth != 0) key(KeyEvent.ACTION_UP, synth, 0);
            synth = way; synthTimes = 0; synthNext = SystemClock.uptimeMillis() + 420;
            if (way != 0) key(KeyEvent.ACTION_DOWN, way, 0);
        }
    }
    private static void letGo() {
        for (int k : new ArrayList<>(held)) { held.remove(k); Integer to = KEYS.get(k); if (to != null && !(garden && to >= 19 && to <= 22)) key(KeyEvent.ACTION_UP, to, 0); }
        if (awake && ui != null) sticks(true);
        if (mouse) { mouse = false; touch(MotionEvent.ACTION_CANCEL); }
    }

    private static Ui2 ui;
}
