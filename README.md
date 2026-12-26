# SmartTube · Bilibili

**English** · [繁體中文](README.zh-TW.md) · [简体中文](README.zh-CN.md)

Watch Bilibili on Android TV and TV boxes with a remote. This unofficial fork of [SmartTube](https://github.com/yuliskov/SmartTube) keeps its TV interface and player, but uses Bilibili for browsing, playback and sign-in. It is independent of both Bilibili and the upstream SmartTube team.

**[Download the TV APK · 33.03](https://github.com/bahayang2/SmartTube/releases/download/v33.03-bilibili-qa.1/SmartTube-Bilibili-33.03-sidebar-QA.apk)** · [Release notes and SHA-256](https://github.com/bahayang2/SmartTube/releases/tag/v33.03-bilibili-qa.1)

![SmartTube · Bilibili home screen on Max1-A showing the sidebar, recommendations and popular videos](images/bilibili-tv-home.png)

## Install on a TV

1. Check that your device runs **Android 8.0 (API 26) or later**. The universal APK includes ARMv7, ARM64 and x86. Use a remote with a directional pad, OK and Back.
2. Copy the APK to the TV, for example on a USB drive. Open it with a file manager and follow the Android installation prompts. Choose **SmartTube · Bilibili** in the launcher.
3. Browse public videos as a guest. For your following feed, favorites, Watch Later and history, open **Settings → Accounts** and scan the TV's QR code with the Bilibili app. Confirm sign-in on your phone.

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

Use JDK 11 and the Android SDK (Platform 34, Build Tools 30.0.3). Set `JAVA_HOME` and `ANDROID_HOME` to your local installations. Clone with submodules to include `SharedModules` and `MediaServiceCore`.

```sh
git clone --branch main --recurse-submodules https://github.com/bahayang2/SmartTube.git
cd SmartTube
./gradlew :smarttubetv:assembleStfdroidDebug
```

On Windows, use `gradlew.bat` instead of `./gradlew`. Look for `SmartTube_fdroid_33.03_universal.apk` in `smarttubetv/build/outputs/apk/stfdroid/debug/`. To build the Release variant, run `:smarttubetv:assembleStfdroidRelease` instead. Without `keystore.properties`, you must sign the Release APK before installing it.

The [Bilibili integration](bilibili/src/main/java/com/liskovsoft/bilibili/) implements the service layer. [common](common/) contains shared app logic and [smarttubetv](smarttubetv/) contains the TV interface and [build variants](smarttubetv/build.gradle).

## Credits and license

Based on [yuliskov/SmartTube](https://github.com/yuliskov/SmartTube). See the [MIT License](LICENSE). Third-party components retain their own licenses.
