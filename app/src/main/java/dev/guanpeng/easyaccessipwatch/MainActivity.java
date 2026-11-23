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
        help.setText("1. 在 LSPosed 中启用本模块，作用域勾选 EasyAccessV2。\n" +
                "2. 强制停止并重新打开 EasyAccessV2。\n" +
                "3. 登录后，页面顶部会显示 IP 变化时间和变化前后的地址。\n\n" +
                "当前版本监听页面中的 IPv4 文本；如果地址只存在于内部数据而没有显示在页面上，将无法捕获。");
        help.setTextSize(16);
        help.setPadding(0, 24, 0, 0);
        root.addView(help);
        setContentView(root);
    }
}
