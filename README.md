# EasyAccess IP Watch

识别 EasyAccess2 屏幕上显示的 IPv4 地址，并在页面顶部显示当前 IP、识别状态和最近的变化时间。识别在本机完成，最多保存 20 条变化记录。

## 安装和启用

1. 在 GitHub **Actions → Build APK** 下载 `easy-access-ip-watch-debug-apk`，解压并安装 `app-debug.apk`。也可运行 `./gradlew :app:assembleDebug` 本地构建。
2. 打开 **EasyAccess IP Watch**，点击“打开辅助功能设置”，启用该应用的辅助功能服务。这是读取 EasyAccess2 画面的必要步骤。需要 Android 11 或更新版本。
3. 打开 EasyAccess2，进入显示 IP 的设备列表。顶部面板会显示截图及识别状态；首次 IP 要连续识别两次，通常约 5 秒。

LSPosed 中原有的模块开关可以保留，但 0.4.0 的屏幕识别不依赖 LSPosed。旧版通过 Qt 原生无障碍接口读取页面的方式曾导致目标应用闪退，0.4.0 不再调用该接口。

## 识别规则

- 仅在 EasyAccess2 位于前台时，每 2.5 秒读取一次当前画面，使用安装包内置的离线 Latin 文字识别模型查找 IPv4。
- 取画面最上方识别到的有效 IPv4。相同地址连续识别两次后更新当前 IP；与上次地址不同才记录变化时间。IP 从页面消失时不会记录成变化。
- 列表中如果同时显示多个 IP，目前只跟踪最上方的一个。仅在本机存储当前 IP 和最近 20 条变化记录。

## 构建

GitHub Actions 会运行 `:app:assembleDebug` 并上传 debug APK。安装包使用 Android debug 签名。
