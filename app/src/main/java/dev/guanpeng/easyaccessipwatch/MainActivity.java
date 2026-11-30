package dev.guanpeng.easyaccessipwatch;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 32, 24, 24);
        TextView title = new TextView(this);
        title.setText("EasyAccess IP Watch");
        title.setTextSize(24);
        root.addView(title);
        TextView help = new TextView(this);
        help.setText("1. 在 LSPosed 中启用本模块，作用域勾选 EasyAccess2（com.weintek.easyaccess）。\n" +
                "2. 强制停止并重新打开 EasyAccess2。\n" +
                "3. 连接设备，进入显示虚拟 IP 的页面；顶部会先显示捕获到的 IP，再记录后续变化。\n\n" +
                "若顶部完全没有“IP 监听已启动”，请检查 LSPosed 日志。当前版本读取 Qt 页面中的 IPv4 文本。");
        help.setTextSize(16);
        help.setPadding(0, 24, 0, 0);
        root.addView(help);
        setContentView(root);
    }
}
