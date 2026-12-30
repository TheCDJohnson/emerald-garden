package android.os;

public class Build {
    public static final String MANUFACTURER = System.getProperty("os.name"), MODEL = System.getProperty("os.version"), HARDWARE = System.getProperty("os.arch") + ", " + Runtime.getRuntime().availableProcessors() + " threads", SOC_MANUFACTURER = "", SOC_MODEL = "", BRAND = "", DEVICE = "";
    public static class VERSION { public static final int SDK_INT = 29; public static final String RELEASE = "layer"; }
}
