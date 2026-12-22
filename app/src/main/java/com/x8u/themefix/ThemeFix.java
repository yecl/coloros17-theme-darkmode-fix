package com.x8u.themefix;

import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.Log;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Let theme skins apply in night mode.
 *
 * System behaviour (oplus-framework.jar, android.content.res.OplusBaseFile):
 *
 *   public static boolean rejectTheme(IResourcesImplExt res, String packageName) {
 *       if (isNightMode(res)) {
 *           if (!sNightWhites.contains(packageName)) return true;  // reject
 *       }
 *       return false;
 *   }
 *
 *   static ArrayList<String> sNightWhites = {"icons", "lockscreen",
 *           "com.android.launcher", "com.coloros.alarmclock"};
 *
 * A package outside that list has its skin dropped in night mode: the theme
 * engine sets mHasValue/mHasDrawable=false, so the /data/theme skin takes no
 * part in resource lookup.
 *
 * HOOK POINT: the sNightWhites list itself.
 * rejectTheme is an 18-code-unit PUBLIC STATIC method that ART AOT-compiles and
 * INLINES into OplusThemeResources.checkUpdate() inside boot.oat. Probe data:
 * checkUpdate() fired 16 times while rejectTheme() fired 0 times. The inlined
 * code reads the ArrayList at runtime, so adding our packages to it makes the
 * stock logic take the allow-branch on its own. OplusThemeZipFile inherits the
 * same field and skips its own validation for list members, so both gates open.
 *
 * isNightMode() has four other callers (OplusMaterialFile, OplusUxColorMasterFile,
 * OplusWallpaperServiceHelper, OplusAccessibleFile), one of which drives the
 * Material You night palette, so the hook scope is limited to sNightWhites.
 *
 * SCOPE: the whitelist is a static field of a boot-classpath class, so it exists
 * once per process. A process outside the LSPosed scope keeps its own copy.
 */
public class ThemeFix implements IXposedHookLoadPackage {

    private static final String TAG = "ThemeFix";

    /**
     * Packages whose theme skin stays active in night mode.
     *
     * com.android.systemui  - status bar / quick settings icons (tinted white
     *                         by SystemUI, so the all-black skin PNGs show up)
     * com.android.settings  - global style carrier + ~51 themed settings icons
     * com.android.mms       - global style carrier (assets/colors.xml)
     * com.android.contacts  - global style carrier (assets/colors.xml)
     * com.android.incallui  - global style carrier (assets/colors.xml)
     *
     * mms, contacts and incallui carry only the theme's colors.xml
     * (is_immersive_theme, coui_blur_enable and a couple of colour overrides);
     * they hold no drawables.
     */
    private static final List<String> TARGET_PKGS = Arrays.asList(
            "com.android.systemui",
            "com.android.settings",
            "com.android.mms",
            "com.android.contacts",
            "com.android.incallui");

    private static final String OPLUS_BASE_FILE = "android.content.res.OplusBaseFile";
    private static final String NIGHT_WHITELIST = "sNightWhites";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if (!TARGET_PKGS.contains(lpparam.packageName)) {
            return;
        }

        XposedBridge.log(TAG + ": loading into " + lpparam.packageName
                + " (process=" + lpparam.processName + ")");

        final Class<?> baseFile;
        try {
            baseFile = XposedHelpers.findClass(OPLUS_BASE_FILE, lpparam.classLoader);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": class lookup failed: " + t);
            return;
        }

        // The list is read at runtime by the AOT-inlined copy of rejectTheme, so
        // adding our packages makes the stock logic allow the theme in night mode.
        try {
            Object listObj = XposedHelpers.getStaticObjectField(baseFile, NIGHT_WHITELIST);
            if (!(listObj instanceof ArrayList)) {
                XposedBridge.log(TAG + ": sNightWhites is not an ArrayList: " + listObj);
                return;
            }
            @SuppressWarnings("unchecked")
            ArrayList<String> list = (ArrayList<String>) listObj;

            boolean changed = false;
            for (String pkg : TARGET_PKGS) {
                if (!list.contains(pkg)) {
                    list.add(pkg);
                    changed = true;
                    XposedBridge.log(TAG + ": added " + pkg + " to sNightWhites");
                }
            }
            XposedBridge.log(TAG + ": whitelist now " + list
                    + (changed ? " (modified)" : " (unchanged)"));
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": whitelist patch failed: " + t);
            return;
        }

        if (Log.isLoggable(TAG, Log.DEBUG)) {
            hookCheckUpdateProbe(lpparam.classLoader);
        }
    }

    /**
     * Logs the outcome of every checkUpdate() call, to verify the theme path per
     * package. Off by default; "setprop log.tag.ThemeFix DEBUG" turns it on for
     * processes started afterwards.
     */
    private static void hookCheckUpdateProbe(ClassLoader classLoader) {
        try {
            Class<?> themeRes = XposedHelpers.findClass(
                    "android.content.res.OplusThemeResources", classLoader);
            XposedHelpers.findAndHookMethod(themeRes, "checkUpdate", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object self = param.thisObject;
                    try {
                        XposedBridge.log(TAG + ": checkUpdate"
                                + " pkg=" + XposedHelpers.getObjectField(self, "mPackageName")
                                + " night=" + isSystemNightMode()
                                + " path=" + XposedHelpers.getObjectField(self, "mThemePath")
                                + " hasValue=" + XposedHelpers.getBooleanField(self, "mHasValue")
                                + " hasDrawable="
                                + XposedHelpers.getBooleanField(self, "mHasDrawable"));
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + ": checkUpdate probe failed: " + t);
                    }
                }
            });
            XposedBridge.log(TAG + ": hooked OplusThemeResources.checkUpdate (probe)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": probe hook failed: " + t);
        }
    }

    private static boolean isSystemNightMode() {
        int uiMode = Resources.getSystem().getConfiguration().uiMode;
        return (uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }
}
