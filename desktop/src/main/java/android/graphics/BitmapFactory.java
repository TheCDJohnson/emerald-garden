package android.graphics;

import io.github.humbleui.skija.*;

public class BitmapFactory {
    /** Null when it is no picture. */
    public static Bitmap decodeByteArray(byte[] b, int from, int count) {
        try (Image i = Image.makeDeferredFromEncodedBytes(from == 0 && count == b.length ? b : java.util.Arrays.copyOfRange(b, from, from + count))) {
            Bitmap out = Bitmap.createBitmap(i.getWidth(), i.getHeight(), Bitmap.Config.ARGB_8888);
            out.draw().drawImage(i, 0, 0);
            return out;
        } catch (RuntimeException e) { return null; }
    }
}
