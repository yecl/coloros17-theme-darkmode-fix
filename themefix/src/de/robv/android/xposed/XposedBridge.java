package de.robv.android.xposed;

/**
 * Compile-time stub only. Real implementation is provided by LSPosed at runtime.
 *
 * Signatures verified against /data/adb/modules/zygisk_lsposed/framework.dex:
 *   log(String)V
 *   log(Throwable)V
 */
public final class XposedBridge {
    public static void log(String text) { }
    public static void log(Throwable t) { }

    public static final String TAG = "Xposed";
    public static int XPOSED_BRIDGE_VERSION = 93;
}
