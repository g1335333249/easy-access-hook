# EasyAccess IP Watch

识别 EasyAccess2 屏幕上显示的 IPv4 地址，并在页面顶部显示当前 IP、识别状态和最近的变化时间。识别在本机完成，最多保存 20 条变化记录。

## 安装和启用

1. 在 GitHub **Actions → Build APK** 下载 `easy-access-ip-watch-debug-apk`，解压并安装 `app-debug.apk`。也可运行 `./gradlew :app:assembleDebug` 本地构建。
2. 打开 **EasyAccess IP Watch**，点击“打开辅助功能设置”，启用该应用的辅助功能服务。这是读取 EasyAccess2 画面的必要步骤。需要 Android 11 或更新版本。
3. 打开 EasyAccess2，进入显示 IP 的设备列表。顶部面板会分别显示设备 1、设备 2 的 IP、截图状态和各自的变化时间；首次 IP 要连续识别两次，通常约 5 秒。

LSPosed 中原有的模块开关可以保留，但 0.5.1 的屏幕识别不依赖 LSPosed。旧版通过 Qt 原生无障碍接口读取页面的方式曾导致目标应用闪退，0.5.1 不再调用该接口。

## 识别规则

- 仅在 EasyAccess2 位于前台时，每 2.5 秒读取一次当前画面，使用安装包内置的离线 Latin 文字识别模型查找 IPv4。
- 读取画面中的所有有效 IPv4，为每个设备分配独立编号。已知 IP 优先绑定原设备；出现新 IP 时按卡片位置匹配。相同地址连续识别两次后才更新该设备的 IP。
- 某台设备的 IP 暂时消失，不会记录为变化。0.4.0 中混合了两台设备的旧记录不会显示在新版历史里。
- 设备编号按首次识别顺序生成，不代表 EasyAccess2 内的设备名称。如果列表大幅滚动，设备可能获得新编号；请保持设备列表位置稳定。仅在本机存储各设备当前 IP 和最近 20 条变化记录。
- 从后台返回 EasyAccess2 时，服务会检查当前窗口并恢复顶部面板与定时识别。

## 构建

GitHub Actions 会运行 `:app:assembleDebug` 并上传 debug APK。安装包使用 Android debug 签名。
