package android.util;

import java.io.PrintWriter;
import java.io.StringWriter;

/** JVM protocol fixtures run without Android's logging service, as in the ai module tests. */
public final class Log {
    public static final int VERBOSE = 2, DEBUG = 3, INFO = 4, WARN = 5, ERROR = 6, ASSERT = 7;
    private Log() {}
    public static boolean isLoggable(String tag, int level) { return false; }
    public static int println(int level, String tag, String message) { return 0; }
    public static int v(String tag, String message) { return 0; }
    public static int v(String tag, String message, Throwable error) { return 0; }
    public static int d(String tag, String message) { return 0; }
    public static int d(String tag, String message, Throwable error) { return 0; }
    public static int i(String tag, String message) { return 0; }
    public static int i(String tag, String message, Throwable error) { return 0; }
    public static int w(String tag, String message) { return 0; }
    public static int w(String tag, String message, Throwable error) { return 0; }
    public static int w(String tag, Throwable error) { return 0; }
    public static int e(String tag, String message) { return 0; }
    public static int e(String tag, String message, Throwable error) { return 0; }
    public static int wtf(String tag, String message) { return 0; }
    public static int wtf(String tag, String message, Throwable error) { return 0; }
    public static int wtf(String tag, Throwable error) { return 0; }
    public static String getStackTraceString(Throwable error) {
        if (error == null) return "";
        StringWriter text = new StringWriter();
        error.printStackTrace(new PrintWriter(text));
        return text.toString();
    }
}
