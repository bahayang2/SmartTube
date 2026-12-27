# SmartTube Bilibili for Windows

SmartTube and its media interfaces are distributed under the MIT license in SmartTube-LICENSE.txt.
The desktop player uses independently distributed components.

- [Eclipse Temurin 21](https://github.com/adoptium/temurin21-binaries/releases/tag/jdk-21.0.13.1%2B2) provides the bundled Java runtime. Its notices are in the runtime/legal folder.
- [Kotlin, coroutines and Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform), [AndroidX](https://android.googlesource.com/platform/frameworks/support/), [OkHttp and Okio](https://square.github.io/okhttp/), [RxJava](https://github.com/ReactiveX/RxJava), [Android JSON](https://android.googlesource.com/platform/libcore/+/master/json/), and [ZXing](https://github.com/zxing/zxing) use the Apache License 2.0. See Apache-2.0.txt and the notices inside the JARs.
- [Skiko](https://github.com/JetBrains/skiko) uses [Skia](https://skia.org/). See Skia-LICENSE.txt.
- [Java Native Access](https://github.com/java-native-access/jna/tree/5.17.0) is used under the Apache License 2.0. See jna-LICENSE.txt.
- The Microsoft Edge WebView2 SDK is distributed under WebView2-LICENSE.txt. Additional notices appear in WebView2-NOTICE.txt. Sign-in uses the WebView2 Runtime installed on Windows.
- [libmpv](https://github.com/mpv-player/mpv/tree/aa2027d87dabf4f7bdb546ba12d207312dc514eb) is loaded dynamically from the unmodified [Windows x64 LGPL build](https://github.com/zhongfly/mpv-winbuild/releases/tag/2026-12-27-aa2027d87d). The build recipe and dependency sources are available in the [build project](https://github.com/zhongfly/mpv-winbuild) and [build record](https://github.com/zhongfly/mpv-winbuild/actions/runs/52119517733). See mpv-Copyright.txt and LGPL-2.1.txt. You may replace app/libmpv-2.dll with a compatible build and debug modifications under the applicable license.
