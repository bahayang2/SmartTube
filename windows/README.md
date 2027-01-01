# SmartTube · Bilibili 桌面版

## 安裝與啟動

適用於 x64 Windows 桌面，請使用具備 Direct3D 11 和 .NET Framework 4.8 的電腦。執行環境和播放器已隨附。使用密碼或簡訊登入時需安裝 [Microsoft Edge WebView2 Runtime](https://developer.microsoft.com/microsoft-edge/webview2/)。

- **安裝版**　執行 `SmartTube-Bilibili-x64.msi`，從開始功能表或桌面開啟。需要移除時使用 Windows 的「已安裝的應用程式」。
- **免安裝版**　完整解壓縮 `SmartTube-Bilibili-x64.zip`，進入 `SmartTube Bilibili` 資料夾，執行 `SmartTube Bilibili.exe`。請保留旁邊的 `app` 和 `runtime` 資料夾。
- **校驗**　在成品資料夾執行 `Get-FileHash -Algorithm SHA256 -LiteralPath .\SmartTube-Bilibili-x64.msi, .\SmartTube-Bilibili-x64.zip`，核對 `SHA256SUMS.txt`。本機建置預設未加上發行者數位簽章。

## 使用方式

使用左側導覽列瀏覽首頁、分區、熱門、排行榜、番劇、直播、短片與專欄。搜尋欄可輸入關鍵字、BV 號或嗶哩嗶哩網址。影片網址支援分 P、CID 及秒數，例如 `https://www.bilibili.com/video/BV1fh411y7R8?p=2&t=30`。也可以將 BV 號或網址作為啟動參數。網址中的 `t` 優先於續播紀錄，`t=0` 會從頭播放。訪客使用本機進度，登入後依片源提供的同一分段進度續播。已開啟程式時，請在原視窗使用搜尋欄。

列表會依視窗大小與卡片密度自動補滿。接近清單末端時，向下捲動或把滑鼠移到列表底部就會預載下一批。連線失敗時，已顯示的內容會保留，按「再試一次」可繼續載入。

搜尋建議出現時，按 ↑ 或 ↓ 選取，按 Enter 送出，按 Esc 關閉建議。長清單可按「回到頂端」或 Home 回到第一列。在搜尋框內按 Home 會將游標移到行首。

在影片卡片按右鍵，可開啟詳情、複製網址或加入播放佇列。播放視窗有分集、留言和佇列，窄視窗可按「影片詳情」。拖曳進度列時，支援縮圖的影片會顯示時間與預覽畫面。可用畫質、字幕、直播及番劇取決於片源、所在地區和觀看權限。

播放時可從卡片選單選「排在下一部」，也能從佇列移除單部影片。播放資訊確認第一集的 CID 後，從 BV 連結或分集清單開啟 P1 會沿用同一筆訪客進度。按「下一部」會跳過佇列中的同一集。

向上捲動直播聊天室可停留在正在閱讀的訊息，按「回到最新」可恢復跟隨新訊息。

音量調到零後，按 M 或「取消靜音」會恢復本次播放最後一次非零的音量。若開啟影片時音量已是零，第一次取消靜音會設為 5%。沒有可用的音訊裝置時，影片仍可播放。接上喇叭或耳機後，可按「找不到音訊裝置，點此重試」。

| 操作 | 按鍵或滑鼠 |
| --- | --- |
| 搜尋 | Ctrl + K、Ctrl + F 或 Ctrl + L |
| 返回、重新整理、回到清單頂端 | Alt + ←、F5、Home |
| 播放或暫停、上一部、下一部 | 空白鍵或 K、Shift + P、N |
| 調整影片亮度 | 全螢幕時按 Shift + ↑ 或 ↓，退出全螢幕後還原 |
| 後退或前進 5 秒 | ← 或 →，搭配 Shift 為 30 秒 |
| 倒退或快轉 10 秒 | J 或 L |
| 跳至影片的 0%、10% 至 90% | 主鍵盤或數字鍵盤的 0 至 9，直播不適用 |
| 音量、靜音、彈幕 | ↑ ↓ 或滑鼠滾輪、M、D |
| 全螢幕、劇院模式、子母畫面 | F 或 F11、T、P |
| 結束目前模式、關閉播放視窗 | Esc |
| 播放畫面 | 單擊暫停或繼續、雙擊全螢幕、右鍵切換劇院模式 |

右上角「登入」提供官方網頁的密碼或簡訊登入，也可選擇掃碼。站方可能要求額外驗證。登入後使用「我的空間」管理關注、收藏、稍後再看、觀看紀錄、投稿、動態和訊息。帳號選單可切換帳號、使用訪客模式或登出。「更多服務」提供漫畫、票務、課程、投稿與個人資料的官方網頁入口。

在信任的區域網路上，可從「手機投放與遙控」選擇電腦網路介面，再用支援同一配對協定的手機端掃碼並在桌面核准。請保持桌面程式在前景。BiliTubeMobile 支援配對、選片與查詢播放狀態。暫停、繼續和前後跳 10 秒需手機端支援遙控指令，僅限本次投放的影片。可從同一入口中斷連線。

## 設定與資料

「設定 → 影片卡片」可分別調整縮圖和文字大小（75%～200%）。縮圖大小會改變每列可放的影片數量，文字大小只影響卡片標題、作者和角標。兩者預設為 100%，舊版勾選「使用較小的影片縮圖」會沿用 80%。放開滑桿即儲存。

- 用「−／＋」每次微調 5 個百分點，或按「大螢幕」套用縮圖 150%、文字 135%。按「標準 100%」只重設兩種尺寸，不會改動標題行數或側欄。
- 標題可顯示 1～4 行，預設 2 行。下方顯示最近瀏覽清單的影片作為縮放示意，沒有可用影片時改用範例。勾選「放大側欄文字與圖示」可獨立放大導覽列。
- 「焦點放大」可將滑鼠停留或鍵盤聚焦的封面放大至 100%～130%，不改變每列欄數。可另開啟下方資訊面板，或調暗已觀看 90% 以上的卡片。
- 在「設定 → 影片篩選」設定最短、最長分鐘數（含邊界，0 表示不限），或加入不分大小寫的標題關鍵字。直播及未知片長只比對標題。篩選不會刪除紀錄或佇列項目。
- 在側欄的「系統」選擇「管理自訂搜尋」，可新增、改名、排序及移除常用查詢，按帳號分開保存。儲存後，捷徑會出現在「探索」與「主題與服務」之間的「自訂搜尋」分類。點選捷徑不會新增搜尋紀錄。
- 一般影片支援 0.05×～4×，每級 0.05×。直播不提供變速。發布時間依本機日期計算，沒有可靠發布時間時不補猜日期。
- 搜尋影片時，按「清除篩選」可保留關鍵字，重設排序、日期及時長。頁首會區分載入、更新及載入更多的狀態。

「設定」也提供 12 種桌面主題、預設畫質、播放速度、硬體解碼、自動播放及隱私選項。若影片解碼異常，請關閉硬體解碼並重新播放。

安裝版與免安裝版使用同一個 `%LOCALAPPDATA%\SmartTube-Bilibili` 資料夾，同一時間只能開啟一個實例。帳號使用 Windows DPAPI 加密。訪客觀看紀錄最多保留 100 筆，可與搜尋紀錄分別清除。解除安裝會保留使用者資料。詳見[資料說明](../PRIVACY.md)。

訪客可在「觀看紀錄」的影片卡片按右鍵，或開啟「更多操作」，選「移除這筆訪客紀錄」並確認。只會刪除所選影片或分 P 的本機紀錄與進度。若影片仍在播放，後續進度可能再次寫入。

## 從原始碼建置

請先初始化 `MediaServiceCore` 等 Git 子模組。在專案根目錄以 x64 Windows PowerShell 執行以下任一指令。首次建置需連網下載相依套件。建置工具和原生套件放在 `%LOCALAPPDATA%\SmartTubeTools`，建置腳本會核對下載檔案的 SHA-256。

```powershell
git submodule update --init --recursive
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\build.ps1 -Task Build
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\build.ps1 -Task Run
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\build.ps1 -Task Test
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\windows\build.ps1 -Task Package
```

`Build` 編譯共用服務、桌面程式和登入元件。`Run` 啟動桌面程式。`Test` 執行工作區內的測試，播放及即時服務測試需要可用的桌面、音訊裝置與網路。`Package` 產出 MSI、ZIP 與校驗碼。

固定建置目錄為 `bilibili-core/build/` 和 `windows/build/`。發行檔案位於 `windows/build/dist/`。如需直接試用未壓縮版本，請開啟 `windows/build/image/SmartTube Bilibili/SmartTube Bilibili.exe`。若封裝時此版本仍在執行，腳本會保留它，改用 `windows/build/tmp/SmartTube Bilibili/` 產生新版，並顯示實際路徑。

Windows 使用獨立 Gradle 設定，由 [bilibili-core](../bilibili-core/build.gradle) 引用 Android 的共用服務原始碼。介面使用 Compose Desktop，播放使用動態載入的 libmpv。第三方程式庫與授權見 [THIRD-PARTY.md](THIRD-PARTY.md) 及成品內的 `app/legal`、`runtime/legal` 目錄。
