package dev.guanpeng.easyaccessipwatch;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads only the visible EasyAccess2 screen; no Qt or target-process calls. */
public class IpCaptureService extends AccessibilityService {
    private static final String TARGET = "com.weintek.easyaccess";
    private static final String PREFS = "ip_capture";
    private static final Pattern IPV4 = Pattern.compile("(?<![\\d.])(?:\\d{1,3}\\.){3}\\d{1,3}(?![\\d.])");
    private static final long INTERVAL_MS = 2500;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextRecognizer recognizer;
    private WindowManager manager;
    private LinearLayout panel;
    private boolean active;
    private boolean busy;
    private String currentIp;
    private String pendingIp;
    private int pendingCount;
    private String status = "等待识别屏幕上的 IP";
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!active) return;
            capture();
            handler.postDelayed(this, INTERVAL_MS);
        }
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        if (Build.VERSION.SDK_INT >= 30) {
            recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        } else {
            status = "截图识别需要 Android 11 或更新版本";
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        CharSequence pkg = event.getPackageName();
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            // A system dialog can report its own package while EasyAccess is still visible.
            AccessibilityNodeInfo root = getRootInActiveWindow();
            CharSequence rootPkg = root == null ? null : root.getPackageName();
            boolean target = TARGET.contentEquals(pkg) || TARGET.contentEquals(rootPkg);
            setActive(target);
        } else if (TARGET.contentEquals(pkg)) {
            setActive(true);
        }
    }

    private void setActive(boolean value) {
        if (active == value) return;
        active = value;
        handler.removeCallbacks(poll);
        if (active) {
            currentIp = getSharedPreferences(PREFS, MODE_PRIVATE).getString("current", null);
            showPanel();
            render();
            handler.postDelayed(poll, 350);
        } else {
            hidePanel();
        }
    }

    private void capture() {
        if (busy || recognizer == null || Build.VERSION.SDK_INT < 30) return;
        busy = true;
        if (panel != null) panel.setVisibility(View.INVISIBLE);
        // Allow the overlay to leave the composed frame before taking a screenshot.
        handler.postDelayed(() -> {
            if (!active) { finishCapture(); return; }
            try {
                takeScreenshot(Display.DEFAULT_DISPLAY, command -> handler.post(command),
                        new TakeScreenshotCallback() {
                            @Override public void onSuccess(ScreenshotResult result) {
                                Bitmap bitmap = null;
                                try (HardwareBuffer buffer = result.getHardwareBuffer()) {
                                    Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                                    if (hardware != null) {
                                        int top = Math.min(hardware.getHeight() - 1,
                                                (int) (hardware.getHeight() * 0.105f));
                                        bitmap = Bitmap.createBitmap(hardware, 0, top,
                                                hardware.getWidth(), hardware.getHeight() - top)
                                                .copy(Bitmap.Config.ARGB_8888, false);
                                        hardware.recycle();
                                    }
                                } catch (Throwable error) {
                                    status = "截图处理失败: " + error.getClass().getSimpleName();
                                }
                                if (bitmap == null) { finishCapture(); return; }
                                Bitmap image = bitmap;
                                try {
                                    recognizer.process(InputImage.fromBitmap(image, 0))
                                            .addOnSuccessListener(text -> {
                                                if (active) observe(text);
                                            })
                                            .addOnFailureListener(error -> {
                                                status = "文字识别失败: " + error.getClass().getSimpleName();
                                            })
                                            .addOnCompleteListener(task -> {
                                                image.recycle();
                                                finishCapture();
                                            });
                                } catch (Throwable error) {
                                    image.recycle();
                                    status = "文字识别异常: " + error.getClass().getSimpleName();
                                    finishCapture();
                                }
                            }
                            @Override public void onFailure(int errorCode) {
                                status = "截图失败，错误码 " + errorCode;
                                finishCapture();
                            }
                        });
            } catch (Throwable error) {
                status = "截图异常: " + error.getClass().getSimpleName();
                finishCapture();
            }
        }, 120);
    }

    private void observe(Text text) {
        List<Candidate> candidates = new ArrayList<>();
        for (Text.TextBlock block : text.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                String ip = firstIp(line.getText());
                Rect box = line.getBoundingBox();
                if (ip != null && box != null) candidates.add(new Candidate(ip, box.top));
            }
        }
        candidates.sort((a, b) -> Integer.compare(a.top, b.top));
        if (candidates.isEmpty()) {
            status = "截图成功；尚未识别到 IPv4";
            pendingIp = null;
            pendingCount = 0;
            return;
        }
        String ip = candidates.get(0).ip;
        status = "截图识别正常";
        if (ip.equals(currentIp)) {
            pendingIp = null;
            pendingCount = 0;
            return;
        }
        if (ip.equals(pendingIp)) pendingCount++;
        else { pendingIp = ip; pendingCount = 1; }
        // Two consecutive readings protect the history from a single OCR mistake.
        if (pendingCount < 2) return;
        long now = System.currentTimeMillis();
        String previous = currentIp;
        currentIp = ip;
        pendingIp = null;
        pendingCount = 0;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("current", ip).apply();
        if (previous != null) appendHistory(now, previous, ip);
    }

    private static String firstIp(String value) {
        Matcher matcher = IPV4.matcher(value);
        while (matcher.find()) {
            String ip = matcher.group();
            boolean valid = true;
            for (String part : ip.split("\\.")) {
                if (Integer.parseInt(part) > 255) { valid = false; break; }
            }
            if (valid) return ip;
        }
        return null;
    }

    private static final class Candidate {
        final String ip;
        final int top;
        Candidate(String ip, int top) { this.ip = ip; this.top = top; }
    }

    private void appendHistory(long time, String before, String after) {
        try {
            JSONArray old = history();
            JSONArray updated = new JSONArray();
            updated.put(new JSONObject().put("time", time).put("before", before).put("after", after));
            for (int i = 0; i < Math.min(19, old.length()); i++) updated.put(old.getJSONObject(i));
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("history", updated.toString()).apply();
        } catch (Exception ignored) { }
    }

    private JSONArray history() {
        try {
            return new JSONArray(getSharedPreferences(PREFS, MODE_PRIVATE).getString("history", "[]"));
        } catch (Exception ignored) { return new JSONArray(); }
    }

    private void showPanel() {
        if (panel != null) return;
        manager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xEEFFFFFF);
        background.setCornerRadius(dp(8));
        panel.setBackground(background);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP;
        params.y = dp(4);
        try { manager.addView(panel, params); }
        catch (Throwable error) { panel = null; status = "顶部面板显示失败"; }
    }

    private void hidePanel() {
        if (panel != null) {
            try { manager.removeView(panel); } catch (Throwable ignored) { }
            panel = null;
        }
    }

    private void render() {
        if (panel == null) return;
        panel.removeAllViews();
        line("IP 监听：" + status, true);
        line(currentIp == null ? "当前 IP：等待首次识别" : "当前 IP：" + currentIp, false);
        JSONArray history = history();
        if (history.length() == 0) line("暂无 IP 变化记录", false);
        SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault());
        for (int i = 0; i < Math.min(3, history.length()); i++) {
            try {
                JSONObject entry = history.getJSONObject(i);
                line(format.format(new Date(entry.getLong("time"))) + "  " +
                        entry.getString("before") + " → " + entry.getString("after"), false);
            } catch (Exception ignored) { }
        }
    }

    private void line(String value, boolean heading) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(Color.BLACK);
        view.setTextSize(heading ? 14 : 12);
        if (heading) view.setTypeface(null, Typeface.BOLD);
        panel.addView(view);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }

    private void finishCapture() {
        busy = false;
        if (panel != null) {
            render();
            panel.setVisibility(View.VISIBLE);
        }
    }

    @Override public void onInterrupt() { setActive(false); }
    @Override public void onDestroy() {
        setActive(false);
        handler.removeCallbacksAndMessages(null);
        if (recognizer != null) recognizer.close();
        super.onDestroy();
    }
}
