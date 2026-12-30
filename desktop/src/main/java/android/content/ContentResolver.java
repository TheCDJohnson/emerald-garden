package android.content;

import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;

public class ContentResolver {
    public InputStream openInputStream(Uri u) throws FileNotFoundException { return new BufferedInputStream(new FileInputStream(u.file()), 1 << 16); }
    public OutputStream openOutputStream(Uri u, String mode) throws FileNotFoundException { return new FileOutputStream(u.file()); }
    public OutputStream openOutputStream(Uri u) throws FileNotFoundException { return openOutputStream(u, "w"); }
    public ParcelFileDescriptor openFileDescriptor(Uri u, String mode) throws FileNotFoundException { return new ParcelFileDescriptor(u.file()); }
    public void takePersistableUriPermission(Uri u, int flags) { }
    public Cursor query(Uri u, String[] what, String a, String[] b, String c) {
        File f = u.file();
        return new Cursor() {
            @Override public boolean moveToFirst() { return true; }
            @Override public String getString(int i) { return what[i].equals("_size") ? "" + f.length() : f.getName(); }
            @Override public long getLong(int i) { return f.length(); }
            @Override public void close() { }
        };
    }
}
