# SmartTube · Bilibili

[English](README.md) · [繁體中文](README.zh-TW.md) · **简体中文**

用 Android 手机触屏操作，或用遥控器在 Android TV 和电视盒子上看哔哩哔哩。这个非官方版本基于 [SmartTube](https://github.com/yuliskov/SmartTube)，使用哔哩哔哩的内容、播放服务和账号登录。项目独立维护，不代表哔哩哔哩或 SmartTube 原团队。

**[下载电视版 APK · 33.03 正式版](https://github.com/bahayang2/SmartTube/releases/download/v33.03-bilibili-qa.1/SmartTube-Bilibili-33.03-sidebar-QA.apk)** · [版本说明与 SHA-256 校验值](https://github.com/bahayang2/SmartTube/releases/tag/v33.03-bilibili-qa.1)

![Max1-A 实机上的 SmartTube · Bilibili 首页，显示侧边栏、为你推荐和热门视频](images/bilibili-tv-home.png)

## 在 Windows 上使用

Windows x64 桌面版与手机、电视共用哔哩哔哩服务代码，内含 Java 运行环境。请参阅 [Windows 安装与操作指南](windows/README.md)，选择 MSI 安装版或 ZIP 便携版。

## 在手机上使用

请按照下方构建说明，将当前源码生成的通用 APK 安装到 Android 8.0 及以上的手机。上方的 33.03 下载链接是之前的电视版。新版同一个 APK 会自动选择手机或电视界面。

手机竖屏时从底部切换页面，宽屏横屏时导航移到上方。左右滑动分类栏，点按视频播放，长按打开菜单。轻触画面显示播放控件，双击左半边或右半边可快退或快进 10 秒。

向下滚动时，列表会自动加载下一页。若加载失败，已显示的内容会保留，点按底部的“点按重试加载下一页”即可继续。视频在前台暂停时会显示播放控件，轻触画面可隐藏或再次显示。

## 在电视上安装

1. 确认设备运行 **Android 8.0（API 26）或更高版本**。通用 APK 支持 ARMv7、ARM64 和 x86。遥控器需要有方向键、确认键和返回键。
2. 通过 U 盘等方式将 APK 传到电视，在文件管理器中打开，按 Android 提示完成安装。从应用列表打开 **SmartTube · Bilibili**。
3. 游客可以直接浏览公开视频。如需登录，请在手机或电视上打开 **设置 → 帐号 → 添加哔哩哔哩账号**。
   - **网页登录**可以在本机完成。请在官方页面使用短信验证码，或选择“账号密码登录”。如果完成验证后没有自动返回，请选“我已登录”。电视上用方向键移动光标，按确定键点选，移到顶部可返回工具栏。
   - **扫码登录**请用另一台设备上的哔哩哔哩 App 扫描二维码并确认登录。

网页登录需要支持独立用户配置文件的 Android System WebView。若设备提示不支持，请先更新 WebView。可用的登录方式和额外验证由哔哩哔哩决定。

> **更新提醒：** 此版本使用 Android 调试密钥签名，包名为 `app.smarttube.bilibili`。签名相同才能覆盖安装。如果签名不同，请先备份设置再考虑卸载；卸载会清除本地应用数据。

## 遥控器操作指南

| 想做什么 | 从哪里开始 |
| --- | --- |
| 找视频 | 使用搜索，或浏览推荐、热门、分区和排行榜。 |
| 追剧或看直播 | 在「番剧与影视」选集，或从「直播」进入直播间。 |
| 调整弹幕 | **设置 → 视频播放器 → 弹幕与聊天室**。 |
| 显示隐藏的侧栏项目 | 前往 **设置 → 通用 → 设置分区**。「哔哩哔哩服务」和「我的视频」默认隐藏，可以分别勾选。 |

可观看的内容和画质取决于哔哩哔哩的地区限制、账号权限和设备解码能力。登录后仍需具备相应内容的观看权限。

## 从源码构建

准备 Android SDK（Platform 34、Build Tools 30.0.3），将 `ANDROID_HOME` 设为安装路径。构建 Debug 和运行 Robolectric 单元测试时，将 `JAVA_HOME` 指向 JDK 11。构建 Release 和运行 Lint 时改用 JDK 17，以加载 WorkManager 的检查器。以下命令会一并下载 `SharedModules` 和 `MediaServiceCore` 子模块。

```sh
git clone --branch main --recurse-submodules https://github.com/bahayang2/SmartTube.git
cd SmartTube
./gradlew :smarttubetv:assembleStfdroidDebug
```

Windows 请将 `./gradlew` 换成 `gradlew.bat`。通用版 `SmartTube_fdroid_33.03_universal.apk` 位于 `smarttubetv/build/outputs/apk/stfdroid/debug/`。如需构建 Release 版，请将任务换成 `:smarttubetv:assembleStfdroidRelease`。未配置 `keystore.properties` 时，需要自行签名才能安装 Release APK。

[哔哩哔哩服务模块](bilibili/src/main/java/com/liskovsoft/bilibili/) 负责对接平台，[common](common/) 包含通用逻辑，[smarttubetv](smarttubetv/) 则包含手机与电视界面和[构建配置](smarttubetv/build.gradle)。

## 致谢与许可

本项目源自 [yuliskov/SmartTube](https://github.com/yuliskov/SmartTube)，采用 [MIT 许可证](LICENSE)。第三方组件沿用各自的许可证。
