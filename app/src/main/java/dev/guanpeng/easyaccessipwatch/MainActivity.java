package dev.guanpeng.easyaccessipwatch;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 32, 24, 24);
        TextView title = new TextView(this);
        title.setText("EasyAccess IP Watch 0.5.0");
        title.setTextSize(24);
        root.addView(title);
        TextView help = new TextView(this);
        help.setText("1. 点击下方按钮，在系统设置中启用 EasyAccess IP Watch 辅助功能服务。\n" +
                "2. 打开 EasyAccess2，进入显示 IP 的设备列表。\n" +
                "3. 顶部面板会分别显示每台设备的 IP 和变化时间。首次识别需连续读取两次，约需 5 秒。\n\n" +
                "仅在 EasyAccess2 前台读取屏幕；识别结果保存在本机。Android 11 及以上可用。");
        help.setTextSize(16);
        help.setPadding(0, 24, 0, 24);
        root.addView(help);
        Button settings = new Button(this);
        settings.setText("打开辅助功能设置");
        settings.setOnClickListener(view -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        root.addView(settings);
        setContentView(root);
    }
}
