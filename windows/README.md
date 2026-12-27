# SmartTube · Bilibili 桌面版

## 安裝與啟動

適用於 x64 Windows 桌面，請使用具備 Direct3D 11 和 .NET Framework 4.8 的電腦。執行環境和播放器已隨附。使用密碼或簡訊登入時需安裝 [Microsoft Edge WebView2 Runtime](https://developer.microsoft.com/microsoft-edge/webview2/)。

- **安裝版**　執行 `SmartTube-Bilibili-x64.msi`，從開始功能表或桌面開啟。需要移除時使用 Windows 的「已安裝的應用程式」。
- **免安裝版**　完整解壓縮 `SmartTube-Bilibili-x64.zip`，進入 `SmartTube Bilibili` 資料夾，執行 `SmartTube Bilibili.exe`。請保留旁邊的 `app` 和 `runtime` 資料夾。
- **校驗**　在成品資料夾執行 `Get-FileHash -Algorithm SHA256 -LiteralPath .\SmartTube-Bilibili-x64.msi, .\SmartTube-Bilibili-x64.zip`，核對 `SHA256SUMS.txt`。本機建置預設未加上發行者數位簽章。

## 使用方式

使用左側導覽列瀏覽首頁、分區、熱門、排行榜、番劇、直播、短片與專欄。搜尋欄可輸入關鍵字、BV 號或嗶哩嗶哩網址。影片網址支援分 P、CID 及秒數，例如 `https://www.bilibili.com/video/BV1fh411y7R8?p=2&t=30`。也可以將 BV 號或網址作為啟動參數。網址中的 `t` 優先於續播紀錄，`t=0` 會從頭播放。訪客使用本機進度，登入後依片源提供的同一分段進度續播。已開啟程式時，請在原視窗使用搜尋欄。

在影片卡片按右鍵，可開啟詳情、複製網址或加入播放佇列。播放視窗有分集、留言和佇列，窄視窗可按「影片詳情」。拖曳進度列時，支援縮圖的影片會顯示時間與預覽畫面。可用畫質、字幕、直播及番劇取決於片源、所在地區和觀看權限。

| 操作 | 按鍵或滑鼠 |
| --- | --- |
| 搜尋、返回、重新整理 | Ctrl + K、Alt + ←、F5 |
| 播放或暫停、下一部 | 空白鍵或 K、N |
| 後退或前進 5 秒 | ← 或 →，搭配 Shift 為 30 秒 |
| 音量、靜音、彈幕 | ↑ ↓ 或滑鼠滾輪、M、D |
| 全螢幕、劇院模式、子母畫面 | F 或 F11、T、P |
| 結束目前模式、關閉播放視窗 | Esc |
| 播放畫面 | 單擊暫停或繼續、雙擊全螢幕、右鍵切換劇院模式 |

右上角「登入」提供官方網頁的密碼或簡訊登入，也可選擇掃碼。站方可能要求額外驗證。登入後使用「我的空間」管理關注、收藏、稍後再看、觀看紀錄、投稿、動態和訊息。帳號選單可切換帳號、使用訪客模式或登出。「更多服務」提供漫畫、票務、課程、投稿與個人資料的官方網頁入口。

在信任的區域網路上，可從「手機投放與遙控」選擇電腦網路介面，再用支援同一配對協定的手機端掃碼並在桌面核准。請保持桌面程式在前景。BiliTubeMobile 支援配對、選片與查詢播放狀態。暫停、繼續和前後跳 10 秒需手機端支援遙控指令，僅限本次投放的影片。可從同一入口中斷連線。

## 設定與資料

「設定」提供 12 種桌面主題、卡片大小、預設畫質、播放速度、硬體解碼、自動播放及隱私選項。若影片解碼異常，請關閉硬體解碼並重新播放。

安裝版與免安裝版使用同一個 `%LOCALAPPDATA%\SmartTube-Bilibili` 資料夾，同一時間只能開啟一個實例。帳號使用 Windows DPAPI 加密。訪客觀看紀錄最多保留 100 筆，可與搜尋紀錄分別清除。解除安裝會保留使用者資料。詳見[資料說明](../PRIVACY.md)。

## 從原始碼建置

請先初始化 `MediaServiceCore` 等 Git 子模組。在專案根目錄以 x64 Windows PowerShell 執行以下任一指令。首次建置需連網下載相依套件。建置工具和原生套件放在 `%LOCALAPPDATA%\SmartTubeTools`，建置腳本會核對下載檔案的 SHA-256。

```powershell
git submodule update --init --recursive
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\build.ps1 -Task Build
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\build.ps1 -Task Run
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\build.ps1 -Task Test
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\build.ps1 -Task Package
```

`Build` 編譯共用服務、桌面程式和登入元件。`Run` 啟動桌面程式。`Test` 執行工作區內的測試，播放及即時服務測試需要可用的桌面、音訊裝置與網路。`Package` 產出 MSI、ZIP 與校驗碼，請先結束上次啟動的桌面程式。

固定建置目錄為 `bilibili-core/build/` 和 `windows/build/`。發行檔案位於 `windows/build/dist/`。如需直接試用未壓縮版本，請開啟 `windows/build/image/SmartTube Bilibili/SmartTube Bilibili.exe`。

Windows 使用獨立 Gradle 設定，由 [bilibili-core](../bilibili-core/build.gradle) 引用 Android 的共用服務原始碼。介面使用 Compose Desktop，播放使用動態載入的 libmpv。第三方程式庫與授權見 [THIRD-PARTY.md](THIRD-PARTY.md) 及成品內的 `app/legal`、`runtime/legal` 目錄。
