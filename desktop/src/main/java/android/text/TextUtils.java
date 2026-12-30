package android.text;

public class TextUtils {
    public enum TruncateAt { START, MIDDLE, END, MARQUEE }
    public static CharSequence concat(CharSequence... all) { SpannableStringBuilder b = new SpannableStringBuilder(); for (CharSequence s : all) if (s != null) b.append(s); return b; }
    public static boolean isEmpty(CharSequence s) { return s == null || s.length() == 0; }
}
