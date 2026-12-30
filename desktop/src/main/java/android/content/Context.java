package android.content;

import android.content.pm.*;
import android.content.res.*;
import android.graphics.drawable.*;
import java.io.File;
import java.util.*;

public abstract class Context {
    public static final int MODE_PRIVATE = 0, MODE_MULTI_PROCESS = 4;
    private static final Map<Class<?>, Object> services = new HashMap<>();
    private static final AssetManager ASSETS = new AssetManager();
    private static final Resources RESOURCES = new Resources(desktop.Desktop.DPI);
    public Resources getResources() { return RESOURCES; }
    public AssetManager getAssets() { return ASSETS; }
    public Context getApplicationContext() { return desktop.Desktop.app(); }
    private static File folder(String name) { File f = new File(desktop.Desktop.home(), name); f.mkdirs(); return f; }
    public File getFilesDir() { return folder("files"); }
    public File getNoBackupFilesDir() { return folder("games"); }
    public File getCacheDir() { return folder("cache"); }
    public SharedPreferences getSharedPreferences(String name, int mode) { return FilePreferences.of(new File(folder("settings"), name + ".json")); }
    @SuppressWarnings("unchecked") public <T> T getSystemService(Class<T> c) {
        synchronized (services) { return (T) services.computeIfAbsent(c, k -> { try { return k.getDeclaredConstructor().newInstance(); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } }); }
    }
    public PackageManager getPackageManager() { return new PackageManager(); }
    public String getPackageName() { return "app.emeraldgarden"; }
    public ApplicationInfo getApplicationInfo() { ApplicationInfo i = new ApplicationInfo(); i.nativeLibraryDir = desktop.Desktop.libraries().getPath(); return i; }
    public ContentResolver getContentResolver() { return new ContentResolver(); }
    public Drawable getDrawable(int id) { return new VectorDrawable(desktop.Desktop.resource("res/drawable/" + desktop.Desktop.name(app.emeraldgarden.R.drawable.class, id) + ".xml"), getResources().getDisplayMetrics().density); }
    public String getString(int id) { return "Emerald Garden"; }
    public int getColor(int id) { return 0xFF11111C; }
    public void startActivity(Intent i) { desktop.Desktop.start(i); }
    public void startActivity(Intent i, android.os.Bundle b) { startActivity(i); }
}
