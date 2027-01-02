# SmartTube · Bilibili

[English](README.md) · **繁體中文** · [简体中文](README.zh-CN.md)

用 Android 手機觸控操作，或用遙控器在 Android TV 和電視盒上看嗶哩嗶哩。這個非官方版本以 [SmartTube](https://github.com/yuliskov/SmartTube) 為基礎，使用嗶哩嗶哩的內容、播放服務和帳號登入。專案獨立維護，不代表嗶哩嗶哩或 SmartTube 原團隊。

**[下載電視版 APK · 33.03 正式版](https://github.com/bahayang2/SmartTube/releases/download/v33.03-bilibili-qa.1/SmartTube-Bilibili-33.03-sidebar-QA.apk)** · [版本說明與 SHA-256 校驗碼](https://github.com/bahayang2/SmartTube/releases/tag/v33.03-bilibili-qa.1)

![Max1-A 實機上的 SmartTube · Bilibili 首頁，顯示側邊欄、為你推薦與熱門影片](images/bilibili-tv-home.png)

## 在 Windows 上使用

Windows x64 桌面版與手機、電視共用嗶哩嗶哩服務程式碼，內含 Java 執行環境。請參閱 [Windows 安裝與操作指南](windows/README.md)，選擇 MSI 安裝版或 ZIP 免安裝版。

## 在手機上使用

請依照下方建置說明，將目前原始碼產生的通用 APK 安裝到 Android 8.0 以上的手機。上方的 33.03 下載連結是先前的電視版。新版同一個 APK 會自動選擇手機或電視介面。

手機直向時從底部切換頁面，橫向寬螢幕時導覽移到上方。在瀏覽頁的內容區左滑到下一頁、右滑到上一頁。畫面會跟著手指移動，滑回原處再放手可取消；滑到首尾時會回彈。左右拖曳分類列只會捲動分類。在清單頂端下拉可重新整理。點選影片播放，長按可開啟選單。輕點播放畫面顯示控制列，雙點左半部或右半部可倒退或快轉 10 秒。

只有手機橫向全螢幕時，才能在影片空白處用單指滑動控制播放。請避開螢幕邊緣、按鈕與進度列。

| 手勢 | 操作 |
| --- | --- |
| 左側上下滑 | 調整播放視窗亮度，退出全螢幕時還原 |
| 右側上下滑 | 調整媒體音量 |
| 向左或向右滑 | 預覽倒退或快轉的位置，放手跳轉 |
| 中央向上或向下滑 | 上滑下一部，下滑上一部。滑過畫面高度的五分之一後放手，滑回原處可取消 |

向下捲動時，清單會自動載入下一頁。若載入失敗，已顯示的項目會保留，點選底部的「點此重試載入下一頁」即可繼續。影片在前景暫停時會顯示控制列，輕點畫面可隱藏或再次顯示。

## 手機與電視的顯示和搜尋

在「設定 → 一般」開啟「隱藏『主題與服務』」，即可隱藏電視側欄的整個群組及手機首頁對應的分頁。訪客和各帳號會分開記住此設定。關閉後會依原本的勾選項目和順序顯示。

手機在「設定」分頁、電視在「系統」區塊開啟「管理自訂搜尋」。新增關鍵字後，導覽列會出現獨立的「自訂搜尋」分類。

在「設定 → 使用者介面 → 顯示與佈局」調整文字（75%～200%）、欄數、標題行數、焦點放大與已看淡化。手機輕點選項左半部減少、右半部增加，電視用遙控器左右鍵；按「套用」才會保存。手機直向固定每排顯示 1 部影片，橫向才套用欄數設定，並依可用寬度調整。啟用焦點資訊時，手機在卡片下方列出可用摘要，電視在焦點面板顯示。

在搜尋頁開啟篩選，可選內容類別、影片排序、發布日期和時長。短片條件不含 4 分鐘，中段包含 4 和 20 分鐘，長片須超過 20 分鐘。「清除影片篩選」會保留查詢字詞。持續套用的片長與標題黑名單則在「設定 → 使用者介面 → 影片篩選」管理。

## 在電視上安裝

1. 確認裝置使用 **Android 8.0（API 26）以上版本**。通用 APK 支援 ARMv7、ARM64 和 x86。遙控器需有方向鍵、確認鍵和返回鍵。
2. 用 USB 隨身碟等方式將 APK 傳到電視，在檔案管理員開啟，依 Android 提示完成安裝。從應用程式清單開啟 **SmartTube · Bilibili**。
3. 訪客可直接瀏覽公開影片。若要登入，請在手機或電視開啟 **設定 → 帳戶 → 新增 Bilibili 帳號**。
   - **網頁登入**可在本機完成。請在官方頁面使用簡訊驗證碼，或選「账号密码登录」。按一次「登入」後，請讓登入頁保持開啟。SmartTube 會自動偵測登入狀態，確認帳號後返回。若已完成驗證但畫面仍停在原頁，請選「我已登入」，避免重複送出同一組驗證碼。電視可用方向鍵移動游標、確定鍵點選，往上移到頂端可回到工具列。
   - **使用嗶哩嗶哩官方 App 登入**（手機）：等待 QR Code 載入後點選，嘗試在同一支手機的官方 App 開啟本次確認頁。核對帳號並確認，再切回 SmartTube。若只開啟首頁或沒有確認頁，改用網頁登入。開啟 App 本身不代表登入成功。
   - **掃碼登入**請用另一台裝置上的嗶哩嗶哩 App 掃描 QR Code 並確認登入。

網頁登入需要支援獨立使用者設定檔的 Android System WebView。若裝置提示不支援，請先更新 WebView。可用的登入方式與額外驗證由嗶哩嗶哩決定。

> **更新提醒：** 此版本使用 Android 偵錯金鑰簽署，套件名稱為 `app.smarttube.bilibili`。簽章相同才能覆蓋安裝。如果簽章不同，請先備份設定再考慮解除安裝；解除安裝會清除本機資料。

## 遙控器操作指南

| 想做什麼 | 從哪裡開始 |
| --- | --- |
| 找影片 | 使用搜尋，或瀏覽推薦、熱門、分區與排行榜。 |
| 追劇或看直播 | 在「番劇與影視」選集，或從「直播」進入直播間。 |
| 調整彈幕 | **設定 → 播放器設定 → 彈幕與聊天室**。 |
| 顯示隱藏的側欄項目 | 前往 **設定 → 一般 → 設定側邊欄區塊**。「嗶哩嗶哩服務」與「我的影片」預設隱藏，可分別勾選。 |

可觀看的內容與畫質取決於嗶哩嗶哩的地區限制、帳號權限及裝置解碼能力。登入後仍須具備該內容所需的觀看權限。

## 從原始碼建置

準備 Android SDK（Platform 34、Build Tools 30.0.3），將 `ANDROID_HOME` 設為安裝路徑。建置 Debug 和執行 Robolectric 單元測試時，將 `JAVA_HOME` 指向 JDK 11。建置 Release 和執行 Lint 時改用 JDK 17，以載入 WorkManager 的檢查器。以下指令會一併下載 `SharedModules` 與 `MediaServiceCore` 子模組。

```sh
git clone --branch main --recurse-submodules https://github.com/bahayang2/SmartTube.git
cd SmartTube
./gradlew :smarttubetv:assembleStfdroidDebug
```

Windows 請將 `./gradlew` 換成 `gradlew.bat`。通用版 `SmartTube_fdroid_33.03_universal.apk` 位於 `smarttubetv/build/outputs/apk/stfdroid/debug/`。若要建置 Release 版，請將任務換成 `:smarttubetv:assembleStfdroidRelease`。未設定 `keystore.properties` 時，須自行簽署 Release APK 才能安裝。

[嗶哩嗶哩服務模組](bilibili/src/main/java/com/liskovsoft/bilibili/) 負責串接平台，[common](common/) 包含共用邏輯，[smarttubetv](smarttubetv/) 則包含手機與電視介面和[建置設定](smarttubetv/build.gradle)。

## 致謝與授權

本專案源自 [yuliskov/SmartTube](https://github.com/yuliskov/SmartTube)，採用 [MIT 授權條款](LICENSE)。第三方元件沿用各自的授權條款。
