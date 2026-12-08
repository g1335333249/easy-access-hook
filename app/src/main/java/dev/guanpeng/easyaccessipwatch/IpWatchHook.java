package dev.guanpeng.easyaccessipwatch;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Kept as an LSPosed entry point, but does not invoke unstable Qt native APIs. */
public class IpWatchHook implements IXposedHookLoadPackage {
    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam load) {
        if ("com.weintek.easyaccess".equals(load.packageName)) {
            XposedBridge.log("EasyAccess IP Watch: using accessibility screenshot recognition");
        }
    }
}
