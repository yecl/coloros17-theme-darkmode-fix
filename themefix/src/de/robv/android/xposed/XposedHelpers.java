package de.robv.android.xposed;

/**
 * Compile-time stub only. Real implementation is provided by LSPosed at runtime.
 *
 * Signatures verified against /data/adb/modules/zygisk_lsposed/framework.dex
 * (dexdump). Return types MUST match exactly: the invoke-static instruction
 * encodes the full descriptor, so a mismatch surfaces at runtime as
 * NoSuchMethodError instead of a compile error.
 */
public final class XposedHelpers {

    public static Class<?> findClass(String className) {
        throw new IllegalArgumentException("stub");
    }

    public static Class<?> findClass(String className, ClassLoader classLoader) {
        throw new IllegalArgumentException("stub");
    }

    public static XC_MethodHook.Unhook findAndHookMethod(Class<?> clazz, String methodName,
            Object... parameterTypesAndCallback) {
        throw new IllegalArgumentException("stub");
    }

    public static XC_MethodHook.Unhook findAndHookMethod(String className, ClassLoader classLoader,
            String methodName, Object... parameterTypesAndCallback) {
        throw new IllegalArgumentException("stub");
    }

    public static Object getStaticObjectField(Class<?> clazz, String fieldName) {
        throw new IllegalArgumentException("stub");
    }

    public static Object getObjectField(Object obj, String fieldName) {
        throw new IllegalArgumentException("stub");
    }

    public static boolean getBooleanField(Object obj, String fieldName) {
        throw new IllegalArgumentException("stub");
    }

    public static void setBooleanField(Object obj, String fieldName, boolean value) {
        throw new IllegalArgumentException("stub");
    }

    public static Object callStaticMethod(Class<?> clazz, String methodName, Object... args) {
        throw new IllegalArgumentException("stub");
    }

    public static Object callStaticMethod(Class<?> clazz, String methodName,
            Class<?>[] argTypes, Object... args) {
        throw new IllegalArgumentException("stub");
    }
}
