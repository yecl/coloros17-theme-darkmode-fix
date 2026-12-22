package de.robv.android.xposed;

/**
 * Compile-time stub only. Real implementation is provided by LSPosed at runtime.
 *
 * Signatures verified against /data/adb/modules/zygisk_lsposed/framework.dex
 * (dexdump). Return types MUST match exactly: the invoke-static instruction
 * encodes the full descriptor, so a mismatch surfaces at runtime as
 * NoSuchMethodError instead of a compile error.
 */
public abstract class XC_MethodHook {

    public static class Unhook {
        public XC_MethodHook getCallback() { return null; }
        public void unhook() { }
    }

    public static class MethodHookParam {
        public Object thisObject;
        public Object[] args;

        public Object getResult() { return null; }
        public void setResult(Object result) { }
        public Throwable getThrowable() { return null; }
        public void setThrowable(Throwable t) { }
    }

    protected void beforeHookedMethod(MethodHookParam param) throws Throwable { }
    protected void afterHookedMethod(MethodHookParam param) throws Throwable { }
}
