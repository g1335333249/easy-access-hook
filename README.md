# EasyAccess IP Watch

一个 LSPosed 模块，监听被选中应用页面里的 IPv4 文本。首次捕获到地址后立即在页面顶部显示。相同页面位置显示的地址变化时，显示最近 4 条变化时间和新旧 IP；本机最多保存 20 条记录。

## 安装

1. 在 GitHub **Actions → Build APK** 中下载 `easy-access-ip-watch-debug-apk` 产物，解压并安装其中的 `app-debug.apk`。也可用 `./gradlew :app:assembleDebug` 本地构建。
2. 在 LSPosed 启用 **EasyAccess IP Watch**，作用域只勾选 **EasyAccess2（com.weintek.easyaccess）**。
3. 强制停止并重新打开 EasyAccess2，连接设备后观察页面顶部。按[厂商说明](https://support.ihmi.net/zh-cn/ea20/easyaccess-2-0-on-android/)，登录后先显示设备列表，连接设备成功后才显示虚拟 IP。

## 当前检测范围

0.3.3 暂时停用了主动调用 Qt 原生无障碍接口的扫描：这一路径在部分设备上触发了 EasyAccess2 的原生崩溃。当前只监听 Android 原生 `TextView` 显示的 IPv4，因此 EasyAccess2 的 Qt 页面 IP 暂时无法读取。页面顶部出现“IP 监听已启动”表示模块已注入；若没有出现，请检查 LSPosed 的模块开关、作用域和是否重新启动了目标应用。恢复 Qt 页面捕获前，需要先定位崩溃堆栈中的具体 Qt 函数，再设计安全的读取方式。
