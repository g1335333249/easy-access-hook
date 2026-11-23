# EasyAccess IP Watch

一个 LSPosed 模块，监听被选中应用页面里的 IPv4 文本。相同页面位置显示的地址变化时，在页面顶部显示最近 4 条变化时间和新旧 IP；本机最多保存 20 条记录。

## 安装

1. 在 GitHub **Actions → Build APK** 中下载 `easy-access-ip-watch-debug-apk` 产物，解压并安装其中的 `app-debug.apk`。也可用 `./gradlew :app:assembleDebug` 本地构建。
2. 在 LSPosed 启用 **EasyAccess IP Watch**，作用域只勾选 **EasyAccessV2**。
3. 强制停止并重新打开 EasyAccessV2，登录后观察页面顶部。

## 当前检测范围

初版监听 Android 原生 `TextView` 显示的 IPv4。页面中第一次出现的地址作为基线，之后同一控件位置变为另一个 IPv4 才记录变化。时间为设备检测到新文本的时间，不代表服务端实际变更的精确时间。WebView、图片绘制或只在内部数据中存在的地址无法由此方案捕获。页面中有多个 IP 时，各控件位置分别比较；列表控件复用可能产生误报。
