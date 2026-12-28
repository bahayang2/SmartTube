# SmartTube · Bilibili

**English** · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md)

Watch Bilibili on an Android phone using touch or on Android TV and TV boxes using a remote. This unofficial fork of [SmartTube](https://github.com/yuliskov/SmartTube) uses Bilibili for browsing, playback and sign-in. It is independent of both Bilibili and the upstream SmartTube team.

**[Download the TV APK · 33.03](https://github.com/bahayang2/SmartTube/releases/download/v33.03-bilibili-qa.1/SmartTube-Bilibili-33.03-sidebar-QA.apk)** · [Release notes and SHA-256](https://github.com/bahayang2/SmartTube/releases/tag/v33.03-bilibili-qa.1)

![SmartTube · Bilibili home screen on Max1-A showing the sidebar, recommendations and popular videos](images/bilibili-tv-home.png)

## Windows desktop

The [Windows x64 guide](windows/README.md) covers the per-user MSI, portable ZIP, keyboard and mouse controls, and building from source. The Windows player shares the Bilibili service code with Android and bundles its own Java runtime.

## Use on a phone

Build the universal APK from the current source using the steps below and install it on a phone running Android 8.0 or later. The 33.03 download above is the earlier TV build. The new APK selects the phone or TV interface automatically.

Use the bottom navigation in portrait or the top navigation on wide landscape screens. Swipe across the categories, tap a video to play it or long-press for more options. Tap the video to show the controls. Double-tap the left or right half to go back or forward 10 seconds.

Lists load more items automatically as you scroll. If a page fails to load, the current results stay visible. Tap the retry message at the bottom to continue. Pausing in the foreground brings up the playback controls. Tap the picture to hide or show them.

## Install on a TV

1. Check that your device runs **Android 8.0 (API 26) or later**. The universal APK includes ARMv7, ARM64 and x86. Use a remote with a directional pad, OK and Back.
2. Copy the APK to the TV, for example on a USB drive. Open it with a file manager and follow the Android installation prompts. Choose **SmartTube · Bilibili** in the launcher.
3. Browse public videos as a guest. To sign in on either device, open **Settings → Accounts → Add a Bilibili account**.
   - **Sign in on the web** on the same device. Use an SMS code or select “账号密码登录” for password sign-in on Bilibili’s official page. If the page stays open after verification, select **Done**. On TV, move the cursor with the arrow keys and press OK to select. Move up to the top to reach the toolbar.
   - **Scan the QR code** with the Bilibili app on another device and confirm sign-in there.

Web sign-in requires Android System WebView with isolated profile support. Update WebView if your device reports that this feature is unavailable. Bilibili controls the available sign-in methods and any additional verification.

> **Updates:** This release is signed with an Android debug key. Its package is `app.smarttube.bilibili`. An in-place update requires a matching signature. If signatures differ, back up your settings before uninstalling; uninstalling clears local app data.

## Find your way around

| To… | Use… |
| --- | --- |
| Find something to watch | Search, recommendations, popular videos, categories and rankings. |
| Watch a series or live stream | Open **Series & movies** to pick an episode, or **LIVE** for live rooms. |
| Adjust scrolling comments | **Settings → Player → Danmaku & live chat**. |
| Restore hidden sections | **Settings → General → Set-up sections**. **Bilibili services** and **My videos** are hidden by default. You can enable either one independently. |

Available titles and quality levels depend on Bilibili's regional and account restrictions and your device's decoding capabilities. Signing in does not unlock content outside your account's entitlements.

## Build from source

Set `ANDROID_HOME` to your Android SDK installation (Platform 34, Build Tools 30.0.3). Point `JAVA_HOME` at JDK 11 for Debug builds and Robolectric tests. Use JDK 17 for Release builds and Lint so the WorkManager checks can load. Clone with submodules to include `SharedModules` and `MediaServiceCore`.

```sh
git clone --branch main --recurse-submodules https://github.com/bahayang2/SmartTube.git
cd SmartTube
./gradlew :smarttubetv:assembleStfdroidDebug
```

On Windows, use `gradlew.bat` instead of `./gradlew`. Look for `SmartTube_fdroid_33.03_universal.apk` in `smarttubetv/build/outputs/apk/stfdroid/debug/`. To build the Release variant, run `:smarttubetv:assembleStfdroidRelease` instead. Without `keystore.properties`, you must sign the Release APK before installing it.

The [Bilibili integration](bilibili/src/main/java/com/liskovsoft/bilibili/) implements the service layer. [common](common/) contains shared app logic and [smarttubetv](smarttubetv/) contains the phone and TV interfaces and [build variants](smarttubetv/build.gradle).

## Credits and license

Based on [yuliskov/SmartTube](https://github.com/yuliskov/SmartTube). See the [MIT License](LICENSE). Third-party components retain their own licenses.
