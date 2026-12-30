package android.os;

import java.io.*;
import java.util.*;

/** Stands for a file. The native part asks for its path by the number. */
public class ParcelFileDescriptor implements Closeable {
    private static final List<String> paths = new ArrayList<>();
    private final int fd;
    public ParcelFileDescriptor(File f) throws FileNotFoundException {
        if (!f.canRead()) throw new FileNotFoundException(f.getPath());
        synchronized (paths) { paths.add(f.getPath()); fd = paths.size() - 1; }
    }
    public static String path(int fd) { synchronized (paths) { return paths.get(fd); } }
    public int getFd() { return fd; }
    @Override public void close() { }
}
