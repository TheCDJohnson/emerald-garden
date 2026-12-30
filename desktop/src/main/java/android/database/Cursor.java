package android.database;

public interface Cursor extends java.io.Closeable { boolean moveToFirst(); String getString(int i); long getLong(int i); @Override void close(); }
