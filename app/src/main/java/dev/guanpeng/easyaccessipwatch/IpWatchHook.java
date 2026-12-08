package dev.guanpeng.easyaccessipwatch;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.app.Instrumentation;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Watches IPv4 values rendered in scoped app TextViews. */
public class IpWatchHook implements IXposedHookLoadPackage {
    private static final Pattern IPV4 = Pattern.compile("(?<![\\d.])(?:\\d{1,3}\\.){3}\\d{1,3}(?![\\d.])");
    private static final String PREFS = "easyaccess_ip_watch";
    private static final String HISTORY = "history";
    private static final int MAX_HISTORY = 20;
    private static final Object OVERLAY_TAG = new Object();
    private static final Map<String, Observation> observed = new HashMap<>();
    private static WeakReference<Activity> activeActivity = new WeakReference<>(null);
    private static WeakReference<LinearLayout> activePanel = new WeakReference<>(null);
    private static WeakReference<WindowManager> activeManager = new WeakReference<>(null);
    private static boolean rendering;
    private static Class<?> qtAccessibility;
    private static ClassLoader packageClassLoader;
    private static boolean qtAccessibilityActive;
    private static int pollGeneration;
    private static String qtStatus = "尚未扫描 Qt 页面";

    private static void postOnMain(Runnable action) {
        Looper mainLooper = Looper.getMainLooper();
        if (mainLooper != null) new Handler(mainLooper).post(action);
    }

    private static void postDelayedOnMain(Runnable action, long delayMs) {
        Looper mainLooper = Looper.getMainLooper();
        if (mainLooper != null) new Handler(mainLooper).postDelayed(action, delayMs);
    }

    private static final class Observation {
        final String ip;
        final long when;

        Observation(String ip, long when) {
            this.ip = ip;
            this.when = when;
        }
    }

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam load) {
        if (load.packageName.equals("dev.guanpeng.easyaccessipwatch")) return;
        XposedBridge.log("EasyAccess IP Watch: injected into " + load.packageName);
        packageClassLoader = load.classLoader;
        XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                Application application = (Application) param.thisObject;
                XposedBridge.log("EasyAccess IP Watch: application attached " + application.getClass().getName());
                application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                    @Override public void onActivityCreated(Activity activity, Bundle state) { }
                    @Override public void onActivityStarted(Activity activity) { }
                    @Override public void onActivityResumed(Activity activity) { scheduleResume(activity); }
                    @Override public void onActivityPaused(Activity activity) { pauseActivity(activity); }
                    @Override public void onActivityStopped(Activity activity) { }
                    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
                    @Override public void onActivityDestroyed(Activity activity) { pauseActivity(activity); }
                });
            }
        });
        XposedBridge.hookAllMethods(TextView.class, "setText", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (rendering) return;
                try {
                    TextView view = (TextView) param.thisObject;
                    if (view.isAttachedToWindow() && !isInOverlay(view)) observe(view);
                } catch (Throwable error) {
                    XposedBridge.log("EasyAccess IP Watch: text hook: " + error);
                }
            }
        });
        XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                scheduleResume((Activity) param.thisObject);
            }
        });
        XposedHelpers.findAndHookMethod(Instrumentation.class, "callActivityOnResume", Activity.class,
                new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        scheduleResume((Activity) param.args[0]);
                    }
                });
        XposedHelpers.findAndHookMethod(Activity.class, "onPause", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                pauseActivity((Activity) param.thisObject);
            }
        });
    }

    private static void pauseActivity(Activity activity) {
        postOnMain(() -> {
            if (activeActivity.get() == activity) {
                pollGeneration++;
                removePanel();
            }
        });
    }

    private static void scheduleResume(Activity activity) {
        postOnMain(() -> {
            try {
                if (activity.isFinishing()) return;
                XposedBridge.log("EasyAccess IP Watch: activity resumed " + activity.getClass().getName());
                boolean alreadyActive = activeActivity.get() == activity && activePanel.get() != null;
                showPanel(activity);
                scan(activity.findViewById(android.R.id.content));
                renderHistory(activity);
                if (!alreadyActive) {
                    int generation = ++pollGeneration;
                    pollQt(activity, generation);
                }
            } catch (Throwable error) {
                XposedBridge.log("EasyAccess IP Watch: resume: " + error);
            }
        });
    }

    private static void pollQt(Activity activity, int generation) {
        if (generation != pollGeneration || activeActivity.get() != activity) return;
        try {
            scanQt(activity);
        } catch (Throwable error) {
            qtStatus = "Qt 页面读取失败：" + error.getClass().getSimpleName();
            XposedBridge.log("EasyAccess IP Watch: Qt scan: " + error);
        }
        renderHistory(activity);
        postDelayedOnMain(() -> pollQt(activity, generation), 2000);
    }

    private static void scanQt(Activity activity) {
        if (qtAccessibility == null) qtAccessibility = resolveQtAccessibility(activity);
        if (qtAccessibility == null) {
            qtStatus = "未找到 Qt 接口（" + activity.getClass().getSimpleName() + "）";
            return;
        }
        if (!qtAccessibilityActive) {
            XposedHelpers.callStaticMethod(qtAccessibility, "setActive", true);
            qtAccessibilityActive = true;
        }
        int[] roots = (int[]) XposedHelpers.callStaticMethod(
                qtAccessibility, "childIdListForAccessibleObject", -1);
        if (roots == null) {
            qtStatus = "Qt 页面暂未就绪";
            return;
        }
        HashSet<Integer> visited = new HashSet<>();
        for (int id : roots) scanQtNode(activity, id, visited, 0);
        qtStatus = "已扫描 Qt 页面节点 " + visited.size() + " 个";
    }

    private static Class<?> resolveQtAccessibility(Activity activity) {
        String[] names = {
                "org.qtproject.qt5.android.accessibility.QtNativeAccessibility",
                "org.qtproject.qt.android.accessibility.QtNativeAccessibility"
        };
        ClassLoader[] loaders = {
                activity.getClass().getClassLoader(),
                activity.getClassLoader(),
                Thread.currentThread().getContextClassLoader(),
                packageClassLoader
        };
        for (ClassLoader loader : loaders) {
            if (loader == null) continue;
            for (String name : names) {
                Class<?> found = XposedHelpers.findClassIfExists(name, loader);
                if (found != null) {
                    XposedBridge.log("EasyAccess IP Watch: found " + name + " via " + loader);
                    return found;
                }
            }
        }
        return null;
    }

    private static void scanQtNode(Activity activity, int id, HashSet<Integer> visited, int depth) {
        if (depth > 20 || visited.size() >= 500 || !visited.add(id)) return;
        try {
            String description = (String) XposedHelpers.callStaticMethod(
                    qtAccessibility, "descriptionForAccessibleObject", id);
            String ip = firstIp(description);
            AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain();
            try {
                Object populated = XposedHelpers.callStaticMethod(qtAccessibility, "populateNode", id, node);
                if (Boolean.TRUE.equals(populated)) {
                    if (ip == null) ip = firstIp(node.getText());
                    if (ip == null) ip = firstIp(node.getContentDescription());
                }
            } finally {
                node.recycle();
            }
            observeValue(activity, "qt:" + id, ip);
        } catch (Throwable error) {
            XposedBridge.log("EasyAccess IP Watch: Qt node " + id + ": " + error);
        }
        int[] children = (int[]) XposedHelpers.callStaticMethod(
                qtAccessibility, "childIdListForAccessibleObject", id);
        if (children != null) for (int child : children) scanQtNode(activity, child, visited, depth + 1);
    }

    private static void scan(View view) {
        if (view == null || isInOverlay(view)) return;
        if (view instanceof TextView) observe((TextView) view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) scan(group.getChildAt(i));
        }
    }

    private static void observe(TextView view) {
        String ip = firstIp(view.getText());
        if (ip == null) return;
        Activity activity = findActivity(view.getContext());
        if (activity == null) return;
        String slot = slotOf(view, activity);
        if (slot == null) return;
        observeValue(activity, slot, ip);
    }

    private static void observeValue(Activity activity, String slot, String ip) {
        if (ip == null) return;
        Observation previous = observed.get(slot);
        if (previous != null && previous.ip.equals(ip)) return;
        long when = System.currentTimeMillis();
        observed.put(slot, new Observation(ip, when));
        XposedBridge.log("EasyAccess IP Watch: " + slot + " = " + ip);
        if (previous != null) appendHistory(activity, when, previous.ip, ip);
        postOnMain(() -> {
            Activity current = activeActivity.get();
            if (current != null && !current.isFinishing()) renderHistory(current);
        });
    }

    private static String firstIp(CharSequence text) {
        if (text == null || text.length() > 2000) return null;
        Matcher matcher = IPV4.matcher(text);
        while (matcher.find()) {
            String candidate = matcher.group();
            String[] octets = candidate.split("\\.");
            boolean valid = true;
            for (String octet : octets) {
                if (Integer.parseInt(octet) > 255) { valid = false; break; }
            }
            if (valid) return candidate;
        }
        return null;
    }

    private static String slotOf(View view, Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        StringBuilder key = new StringBuilder(activity.getClass().getName());
        View current = view;
        int depth = 0;
        while (current != content && depth++ < 30) {
            if (!(current.getParent() instanceof ViewGroup)) return null;
            ViewGroup parent = (ViewGroup) current.getParent();
            key.insert(activity.getClass().getName().length(), "/" + parent.indexOfChild(current));
            current = parent;
        }
        if (current != content) return null;
        return key.toString();
    }

    private static Activity findActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            Context next = ((ContextWrapper) context).getBaseContext();
            if (next == context) break;
            context = next;
        }
        return null;
    }

    private static boolean isInOverlay(View view) {
        View current = view;
        while (current != null) {
            if (current.getTag() == OVERLAY_TAG) return true;
            if (!(current.getParent() instanceof View)) break;
            current = (View) current.getParent();
        }
        return false;
    }

    private static void showPanel(Activity activity) {
        if (activeActivity.get() == activity && activePanel.get() != null) return;
        removePanel();
        View decor = activity.getWindow().getDecorView();
        if (decor.getWindowToken() == null) {
            postDelayedOnMain(() -> scheduleResume(activity), 100);
            return;
        }
        LinearLayout panel = new LinearLayout(activity);
        panel.setTag(OVERLAY_TAG);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(activity, 12), dp(activity, 7), dp(activity, 12), dp(activity, 7));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xEEFFFFFF);
        background.setCornerRadius(dp(activity, 8));
        panel.setBackground(background);
        panel.setElevation(dp(activity, 6));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        params.token = decor.getWindowToken();
        params.gravity = Gravity.TOP;
        params.y = dp(activity, 4);
        WindowManager manager = (WindowManager) activity.getSystemService(Context.WINDOW_SERVICE);
        try {
            manager.addView(panel, params);
        } catch (Throwable error) {
            XposedBridge.log("EasyAccess IP Watch: panel window fallback: " + error);
            FrameLayout content = activity.findViewById(android.R.id.content);
            if (content == null) return;
            FrameLayout.LayoutParams fallback = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
            fallback.setMargins(dp(activity, 8), dp(activity, 4), dp(activity, 8), 0);
            content.addView(panel, fallback);
            manager = null;
        }
        activeActivity = new WeakReference<>(activity);
        activePanel = new WeakReference<>(panel);
        activeManager = new WeakReference<>(manager);
        XposedBridge.log("EasyAccess IP Watch: panel added");
        renderHistory(activity);
    }

    private static void removePanel() {
        LinearLayout panel = activePanel.get();
        WindowManager manager = activeManager.get();
        if (panel != null && manager != null) {
            try { manager.removeViewImmediate(panel); }
            catch (Throwable error) { XposedBridge.log("EasyAccess IP Watch: remove panel: " + error); }
        } else if (panel != null && panel.getParent() instanceof ViewGroup) {
            ((ViewGroup) panel.getParent()).removeView(panel);
        }
        activeActivity = new WeakReference<>(null);
        activePanel = new WeakReference<>(null);
        activeManager = new WeakReference<>(null);
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static void appendHistory(Context context, long when, String oldIp, String newIp) {
        try {
            JSONArray history = readHistory(context);
            JSONArray updated = new JSONArray();
            JSONObject entry = new JSONObject();
            entry.put("time", when);
            entry.put("old", oldIp);
            entry.put("new", newIp);
            updated.put(entry);
            for (int i = 0; i < history.length() && i < MAX_HISTORY - 1; i++)
                updated.put(history.getJSONObject(i));
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(HISTORY, updated.toString()).apply();
        } catch (Exception error) {
            XposedBridge.log("EasyAccess IP Watch: save: " + error);
        }
    }

    private static JSONArray readHistory(Context context) {
        String json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(HISTORY, "[]");
        try { return new JSONArray(json); }
        catch (Exception ignored) { return new JSONArray(); }
    }

    private static void renderHistory(Activity activity) {
        LinearLayout panel = activePanel.get();
        if (panel == null || activeActivity.get() != activity) return;
        rendering = true;
        try {
            panel.removeAllViews();
            TextView heading = new TextView(activity);
            heading.setText("IP 监听已启动");
            heading.setTextColor(Color.BLACK);
            heading.setTextSize(14);
            heading.setTypeface(null, Typeface.BOLD);
            panel.addView(heading);
            SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault());
            ArrayList<Observation> latest = new ArrayList<>(observed.values());
            latest.sort((a, b) -> Long.compare(b.when, a.when));
            HashSet<String> shown = new HashSet<>();
            int shownCount = 0;
            for (Observation item : latest) {
                if (!shown.add(item.ip)) continue;
                addLine(panel, activity, "捕获 " + format.format(new Date(item.when)) + "  " + item.ip);
                if (++shownCount == 3) break;
            }
            if (shownCount == 0) addLine(panel, activity, "尚未发现 IPv4；" + qtStatus);
            JSONArray history = readHistory(activity);
            if (history.length() == 0) {
                addLine(panel, activity, "暂无 IP 变化记录");
            } else {
                for (int i = 0; i < Math.min(4, history.length()); i++) {
                    JSONObject item = history.optJSONObject(i);
                    if (item == null) continue;
                    String line = format.format(new Date(item.optLong("time"))) + "  " +
                            item.optString("old") + " → " + item.optString("new");
                    addLine(panel, activity, line);
                }
            }
        } finally {
            rendering = false;
        }
    }

    private static void addLine(LinearLayout panel, Activity activity, String text) {
        TextView line = new TextView(activity);
        line.setText(text);
        line.setTextColor(0xFF333333);
        line.setTextSize(12);
        line.setSingleLine(true);
        line.setEllipsize(android.text.TextUtils.TruncateAt.END);
        panel.addView(line);
    }
}
