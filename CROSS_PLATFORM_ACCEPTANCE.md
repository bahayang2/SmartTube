# SmartTube Bilibili 跨平台驗收

範圍為本機工作樹（基底 `3874eb7`），非已發布版本。Android 手機與 TV 使用同一通用 APK，但分別驗收。下表的圖片檔名以 `smarttubetv/build/` 或 `windows/build/` 為根，均來自測試環境；重新建置可能覆蓋。單元測試不是登入帳戶、實機或服務端寫入的證據。

| 驗收項目 | Android TV／手機 | Windows x64 | 結果與缺口 |
|---|---|---|---|
| 首頁、推薦、分區、熱門、排行榜 | `BrowsePresenter` 對應 `BiliDiscovery`；`parity-tv-home.png`、`parity-phone-home.png` | `Library.kt`、`ServiceProbeTest`、`parity-windows-package.png` | 三端首頁有實際影片；分區和排行有路由與資料測試，未逐分類實播。 |
| 搜尋、篩選、還原 | TV 遙控器與手機觸控搜尋 `linux`，超過 20 分鐘後首列一致：`parity-linux-filtered.png`、`parity-phone-after-duration.png`；手機清除後 `parity-cleared.png` 可見 40 秒影片 | `pwin-linux-shortcut.png`、`DesktopSearchShortcutsTest`、`DesktopVideoFiltersTest` | 搜尋共用 `BiliSearch`；4 分鐘與 20 分鐘均歸中段。非影片只用內容類別。尚未逐一驗證所有日期、排序和類別的排列。 |
| 自訂搜尋、關鍵字、片長 | `SearchShortcutsTest`、`VideoFiltersTest`、`VideoFilterPagesTest` | `pwin-saved.png`、`pwin-home10.png`、`pwin-restore.png` | 桌面已測新增、啟動、移除捷徑；最短 10 分鐘、黑名單 `linux` 和已看調暗重啟保留，測後復原。跨帳號隔離為測試資料驗證。 |
| 文字、縮圖、標題、作者、焦點 | 75%～200%，標題 1～4 行；`parity-home200.png`、`parity-tv-focus-history.png`、`PhoneVideoCardTest`、`VideoCardRenderingTest`、`FocusInfoLayoutTest` | `pwin-focus130.png`、`DesktopTest` | 手機按可讀寬度限制欄數，觸控無懸停，改以卡片摘要呈現；TV 使用焦點面板，桌面封面在格內放大。三端縮圖調整單位不同。 |
| 發布時間與播放詳情 | 手機直向 `parity-phone-playing.png`、橫向 `parity-landscape-control.png`、電視 `parity-tv-controls.png` | `publicationUsesVideoDateAndElapsedTime`、`parity-windows-package.png` | 相同 `PublicationTime`；兩端 Android 同一部影片顯示「4 天前 發布 · 2026-12-24」。不以觀看時間代替發布時間。 |
| 畫質、倍速、字幕、彈幕 | `parity-quality-options.png`、`parity-phone-speed-search.png`、`BiliPlaybackTest`、`DanmakuTest` | `PlayerProbeTest.videoAndAudio`、`realSeekPreview`、`PlaybackFlowTest` | 播放器測試含 DASH、音訊、拖曳、字幕樣本與倍速。未取得每種字幕、會員畫質、每端每個編碼的實播證據。 |
| 續播、歷史、佇列 | `HistoryCardTest`、`parity-tv-focus-history.png` | `DesktopTest`、`PlaybackFlowTest` | 保留舊欄位，新增發布時間及作者。已驗訪客與分 P 邏輯；跨端雲端續播未實測。 |
| 登入、收藏、關注、留言 | `BiliSignInServiceTest`、`BiliActionsTest`、`BiliFollowTagsTest`、`BiliSocialTest` | `Login.kt`、`Dialogs.kt`、`Social.kt`、`DesktopTest.tabsAndAuth` | 未使用真實帳號完成驗證，未發送留言、投幣或修改收藏／關注。須用獲授權測試帳號驗收後復原。 |
| 直播、番劇、短片及其他服務 | `BiliSeriesTest`、`BiliCatalogTest`、`BiliCompanion` | `ServiceProbeTest`、`LiveRoomSelectionTest`、`PlayerProbeTest` | 原候選房 45 秒未收到留言。擴大同分區技術主題樣本後，`live:22409163` 收到真實 WebSocket 留言，HLS 實播 1280×720、44.1 kHz，播放時間達 4.19 秒。受地區或會員限制的內容未驗。 |
| 主題及偏好 | `DesktopThemes`、`DisplayLayoutTest`、`SidebarServicesTest` | `Theme.kt`、`DesktopTest.independentCardSizesSurviveRestartAndOverrideCompact` | 共用 12 組主題色；Windows 使用系統字形圖示。保留平台原有儲存格式，不表示所有偏好跨裝置同步。 |

## 重驗

1. Android 用 JDK 11 跑 `./gradlew :bilibili:testDebugUnitTest :common:testStfdroidDebugUnitTest :smarttubetv:testStfdroidDebugUnitTest`；各模組 `build/test-results/` 存有逐案例 XML。JDK 17 跑 `./gradlew :smarttubetv:assembleStfdroidRelease :smarttubetv:lintVitalStfdroidRelease :smarttubetv:lintStfdroidRelease`。檢查 `smarttubetv/build/reports/lint-results-stfdroidRelease.txt`。
2. 已驗收的 AVD 是 `BiliTube_API_36` 和 `BiliTube_TV_API_34`。使用相容簽章的 APK 執行 `adb -s <序號> install -r <APK>`，從應用程式清單啟動。測試首頁、搜尋、播放、返回、設定重啟與旋轉。請勿為安裝移除現有資料。
3. Windows 執行 `powershell.exe -NoProfile -File .\windows\build.ps1 -Task Test`，讀取 `windows/build/test-results/test/`。`technicalLiveStream` 需要有真實留言的公開直播、網路及音訊裝置；45 秒內須至少收到一則，並實際解碼影音。`-Task Package` 產生 `windows/build/dist/` 的 MSI、ZIP 與 `SHA256SUMS.txt`。完整解壓後執行 `SmartTube Bilibili\SmartTube Bilibili.exe`。

## 高解析度螢幕

- Windows：「設定 → 影片卡片 → 大螢幕」套用縮圖 150%、文字 135%。兩者可分開調整至 75%～200%。側欄另選「放大側欄文字與圖示」。若只是希望每列少幾部影片，只調大縮圖即可。
- Android TV／手機：「設定 → 使用者介面 → 顯示與佈局」，減少欄數以放大縮圖，文字可另調至 75%～200%。電視按左右鍵，手機點選項左右半部，最後按「套用」。焦點放大只影響目前選中的卡片，不會放大整列。

## 2026-12-28 本機驗收結果

- 測試 XML：`bilibili` 142、`common` 162（含舊版歷史紀錄）、`smarttubetv` 62、Windows 86，共 452 項，失敗、錯誤、略過均為 0。這是測試案例數，不是跨平台功能通過率。
- JDK 17 發行建置與完整 lint 結束碼 0，`lintStfdroidRelease` 回報 0 errors、301 warnings；`lintVitalStfdroidRelease` 顯示 SKIPPED，不另計為通過。
- `smarttubetv/build/outputs/apk/stfdroid/release/` 下的 `SmartTube_fdroid_33.03_universal.apk` 未簽章，`apksigner verify` 結束碼 1。另以本機 Android Debug 憑證簽署 `SmartTube-Bilibili-phone-tv-QA.apk`，v2／v3 驗簽成功，SHA-256 為 `3b2ebc6dae8b7385b02cf3a607540920f78c6e353424606549600426033c0488`。僅限測試。
- QA APK 在手機 API 36（1080×2340）及 TV API 34（1920×1080）皆以 `install -r` 更新成功、冷啟動成功。首頁與實播見 `parity-{phone,tv}-release-{home,playing}.png`。`parity-tv-release-controls.png` 與 `parity-phone-release-rotation.png` 顯示相同影片及發布日期。`parity-phone-release-layout.png`、`parity-phone-release-200.png` 可對照預覽；200% 時長標題省略，作者、日期、取消和套用仍可見。已取消預覽並恢復自動旋轉。
- Windows 的 `windows/build/dist/SmartTube-Bilibili-x64.msi` 與同名 ZIP 校驗值見同目錄 `SHA256SUMS.txt`。本機直接執行 `windows/build/image/SmartTube Bilibili/SmartTube Bilibili.exe`；EXE 和 MSI 均未簽章。未在實體 4K 螢幕檢查觀看距離及系統縮放組合。

## 發行限制

沒有正式簽章與真實帳號端到端證據，不可把這份工作樹視為已驗收的正式版本。仍需在實體電視盒及手機驗證硬體解碼、長時間播放、遙控器、投屏與休眠；Windows 需驗證 MSI 原位升級與移除。Android 專用的自動幀率、備份還原、語音入口，以及 Windows 的桌面視窗模式與快捷鍵未逐項驗證跨端等價性。未部署或發布。
