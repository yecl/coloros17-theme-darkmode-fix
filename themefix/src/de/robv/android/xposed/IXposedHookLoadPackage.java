package de.robv.android.xposed;

import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Compile-time stub only. Real implementation is provided by LSPosed at runtime.
 *
 * Signatures verified against /data/adb/modules/zygisk_lsposed/framework.dex.
 */
public interface IXposedHookLoadPackage {
    void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable;
}
