# 血壓藥提提你（BpMed Reminder）

一個大字、離線嘅食藥提醒 app：Android 版用系統鬧鐘，網頁版係可以安裝嘅 PWA。

- **Android 版**：Kotlin + Android Views（Material 3）；Android 8.0（API 26）或以上；[下載 APK](https://github.com/D-HKD/bp-med-reminder/releases/latest)
- **網頁版（PWA）**：HTML / CSS / JavaScript，免安裝，[立即使用](https://d-hkd.github.io/bp-med-reminder/)
- **版本**：Android v1.1.0；網頁版 v1.1.0
- **私隱**：Android 版冇 INTERNET 權限，資料只留手機；網頁版冇後端，資料只存喺瀏覽器

> ⚠️ 呢個 app 只係提醒工具，唔會提供醫療建議。藥名、份量、食藥時間同漏食處理方法，請跟從醫生或藥劑師指示。

## 網頁版（PWA）

網址：<https://d-hkd.github.io/bp-med-reminder/>

- **今日主頁**：大字顯示下次食藥、今日食藥清單、每劑狀態（未夠鐘／未食／已食／已錯過）。
- **大字到鐘提醒**：頁面開住時到鐘會彈出大字畫面，可以撳「已食藥」或「遲 10 分鐘再提我」；亦可以撳「試一次通知」。
- **通知、響聲、震動**：允許通知之後，頁面開住時會出系統通知；頁面亦會響鈴提示（要先撳一下頁面解鎖音訊）；震動視乎手機支援。
- **藥物設定**：每種藥可以設定多個每日時間、份量同備註，可以暫停、編輯或刪除。
- **重提機制**：未確認已食之前每 5 分鐘再提，最多維持 2 小時；「遲 10 分鐘」會於 10 分鐘後再提。
- **食藥記錄**：保留最近 180 日、最多 2000 條記錄，睇到應食同實際食藥時間。
- **撤銷已食記錄**：撳「已食藥」之後有 8 秒「撤銷」掣，撳錯都可以即刻改返。
- **常用時間快捷掣**：新增藥物時可以一下加「早上 8:00／中午 12:30／晚上 8:00／睡前 10:00」。
- **特大字模式**：設定 › 顯示 › 特大字模式，主頁、清單、按鈕同輸入格都會再大啲，適合視力冇咁好嘅時候。
- **分享食藥設定**：設定 › 分享食藥設定畀屋企人，可以產生一條連結；喺另一部手機打開就可以匯入藥物同每日時間，唔使重新輸入。
- **日曆提醒（最可靠）**：下載 `.ics` 日曆檔，再匯入 Google 日曆、Apple 日曆或手機日曆；每個食藥時間每日重複，手機日曆 app 會負責響鬧，關咗網頁都收到。
- **備份與還原**：可以匯出／匯入 JSON 備份；Android 版匯出嘅備份亦可以喺呢度匯入。資料只存喺瀏覽器 `localStorage`，唔會上傳。
- **離線用**：第一次成功載入之後，Service Worker 會快取靜態檔案。
- **安裝成 PWA**：Android Chrome 右上角 ⋮ →「安裝應用程式」；iPhone Safari 分享掣 →「加入主畫面」。

### 網頁版限制（重要）

- 網頁通知、頁面響聲同大字提醒只會喺**頁面／PWA 開住**嗰陣運作；完全關閉頁面之後，瀏覽器唔會定時叫醒你。
- 想「關咗頁面都收到提醒」，請用日曆提醒（下載 `.ics` 匯入日曆），或者用 Android 版。
- 網頁通知需要 HTTPS（GitHub Pages 已提供）同使用者允許；iPhone 亦要先將 PWA 加入主畫面。
- 頁面響聲受瀏覽器自動播放政策同手機靜音模式影響；第一次使用要喺頁面撳一下先解鎖音訊。
- 網頁版同 Android 版嘅藥物、記錄係兩套獨立資料，**唔會自動同步**。
- 分享設定連結只包含藥物名稱、份量、備註同時間，**冇食藥記錄**；連結資料放喺網址 `#` 後面，唔會送去伺服器，但收到連結嘅人睇得到藥物資料，請只傳畀你信任嘅人。
- 改咗食藥時間之後，請刪除舊日曆事件，再重新下載同匯入。

### 預覽

<p>
  <img src="screenshots/web/web-today.png" alt="網頁版今日食藥清單" width="260">
  <img src="screenshots/web/web-alarm.png" alt="網頁版到鐘大字提醒" width="260">
</p>

更多截圖：[藥物設定](screenshots/web/web-meds.png) · [新增／編輯藥物](screenshots/web/web-med-dialog.png) · [提醒設定](screenshots/web/web-settings.png)

## Android 版功能

- **每日定時提醒**：一種藥可以設定多個時間（例如早上 8:00、晚上 8:00），每種藥可以獨立開關。
- **可靠鬧鐘**：用 `AlarmManager.setAlarmClock()` 排程，重開機、改時間或改時區之後會自動重新排程。
- **大字鎖屏畫面**：鬧鐘响嗰陣會顯示大字藥名、份量同兩個大掣：「已食藥」／「遲 10 分鐘再提我」（需要允許「鎖屏全螢幕提醒」）。
- **通知＋提示聲＋震動**：如果唔想／唔可以彈全螢幕，高優先級通知都會有提示聲同震動，通知上面一樣有「已食藥」同「遲 10 分鐘」掣。
- **重提機制**：未確認已食之前，每 5 分鐘再提一次，最多維持 2 小時。撳「遲 10 分鐘」就會 10 分鐘後再响。
- **今日清單**：主頁顯示今日每一劑嘅狀態：未夠鐘、未食（可以撳一下確認）、已食（連時間）、已錯過（可以撳一下補記）。
- **記錄**：保留最近 180 日、最多 2000 條已食記錄，顯示應食時間同實際食藥時間（遲咗幾多分鐘都睇到）。
- **撤銷已食記錄**：主頁確認已食之後會有「撤銷」掣；記錄頁每一條記錄亦可以逐條撤銷。撤銷之後，如果該次提醒仲喺 2 小時時段內，會重新提醒。
- **常用時間快捷掣**：新增藥物時可以一下加「早上 8:00／中午 12:30／晚上 8:00／睡前 10:00」。
- **特大字模式**：設定 › 顯示 › 特大字模式，所有畫面嘅文字同按鈕都會再大啲。
- **主畫面小工具**：設定 › 主畫面小工具 ›「將小工具加到主畫面」。小工具顯示下次食藥時間同藥名；到鐘／未確認時可以一撳「已食藥」。
- **語音讀出藥名**：到鐘嗰陣用系統語音讀出藥名同份量；可以在 設定 › 語音 自行開啟或關閉（預設開啟）。如果手機冇語音引擎或粵語語音，會自動用其他語言讀出或者略過。
- **備份與還原**：設定 › 備份與還原，可以匯出／匯入 JSON。備份包括藥物、食藥記錄、特大字同語音設定；Android 同網頁版嘅備份格式相容（藥物同食藥記錄可以互相匯入，但特大字同語音設定只會喺 Android 套用）。
- **設定頁**：主頁右上角「設定」可以改特大字、語音、備份同小工具。
- **權限檢查頁**：一次過睇通知、準時鬧鐘、鎖屏彈出、電池最佳化嘅狀態，附送測試通知同各牌子手機設定小貼士。
- **完全本地**：藥物設定、食藥記錄、待確認狀態都只存喺 app 私人儲存空間；冇網絡權限、冇追蹤、冇廣告、冇雲端同步。

## 下載與安裝

1. 去 GitHub 呢個 repo 嘅 **Releases** 下載已簽署嘅 `bp-med-reminder-1.1.0.apk`。
   - 如果仲未有 Release，可以去 **Actions** 揀最新成功嘅 build，下載 `bp-med-reminder-debug-apk` artifact（測試用）。
2. 將 APK 傳去 Android 手機，用檔案管理員打開。
3. 如果系統問「允許安裝不明應用程式」，請允許你使用緊嘅檔案管理員或瀏覽器。
4. 安裝後打開「血壓藥提提你」。

> 正式日常使用請安裝已簽署嘅 release APK，唔好用 debug APK。兩者簽名唔同，之後唔可以直接覆蓋更新，需要先解除安裝。

## 首次設定（建議 2 分鐘）

1. 打開 app，撳主頁黃色提示卡嘅「去檢查設定」。
2. 逐項開啟：
   - **通知**：允許通知（Android 13+），並確認「食藥提醒」頻道冇被關閉。
   - **準時鬧鐘**：允許「鬧鐘與提醒」。
   - **鎖屏全螢幕提醒**（Android 14+）：允許全螢幕通知。
   - **電池最佳化**：選「不允許／關閉限制」，將 app 設為唔受電池限制。
3. 撳「試一次通知」，應該會聽到提示聲、見到通知。
4. 返主頁，撳右下角「新增藥物」：
   - 輸入藥名（例如「血壓藥」）、份量（例如「1 粒」）、備註（例如「飯後食」）。
   - 設定每日食藥時間：預設早上 8:00；可以直接撳常用時間快捷掣，或者撳「＋ 加一個時間」逐個加。
   - 確保「開啟提醒」開住，然後撳「儲存」。
5. 返主頁，確認「下次食藥」同「今日食藥」有顯示。
6. 去主頁右上角「設定」：
   - 可以開關「特大字模式」同「到鐘時讀出藥名」。
   - 可以撳「將小工具加到主畫面」。
7. 叫老豆試一次：將手機鎖屏，等提醒响，撳「已食藥」，然後去「記錄」睇下有冇新增。

### 各牌子手機額外設定

Android 每次改版都會加強省電限制，唔同牌子嘅出廠設定亦都唔同。除咗 app 入面嘅檢查清單，仲建議：

- **小米 / 紅米**：設定 › 應用程式 › 血壓藥提提你 › **自啟動**；省電策略選「無限制」。
- **華為 / 榮耀**：手機管家 › 應用程式啟動管理 › 手動管理 › 允許自啟動同後台活動。
- **OPPO / vivo / OnePlus**：設定 › 電池 › 背景耗電管理 › 允許背景運作；亦可以喺「最近使用嘅應用程式」畫面鎖定本 app。
- **Samsung**：設定 › 電池 › 背景使用限制 › 永不睡眠嘅應用程式 › 加入本 app。
- 關閉「省電模式」或「超級省電模式」會更穩陣；亦要確保手機冇開勿擾模式（或將 `食藥提醒` 頻道設為允許打擾）。
- 手機靜音／音量太細都會令你聽唔到；記得上鎖屏畫面目錄嘅鈴聲同震動係開住。

## 日常使用

- **響嗰陣**：撳「已食藥」記錄（如果開啟咗語音，會讀出藥名同份量）；如果仲未食，可以撳「遲 10 分鐘再提我」。
- **通知欄**：未確認嘅提醒會一直留喺通知欄，可以直接喺通知撳「已食藥」或「遲 10 分鐘」。
- **主頁**：
  - 綠色「已食 08:05」＝已記錄。
  - 黃色「未食 · 撳一下確認」＝已到時間，未確認。
  - 紅色「已錯過 · 撳一下補記」＝超過咗 2 小時提醒時段，仍然可以補記。
- **撤銷**：主頁確認已食之後，可以即刻撳 Snackbar 嘅「撤銷」；過咗之後亦可以去「記錄」逐條撤銷。撤銷之後會恢復該次提醒（如果仲喺 2 小時時段內）。
- **記錄**：主頁右上角「記錄」可以睇最近 180 日嘅已食記錄。
- **修改／刪除**：主頁「藥物設定」撳藥物卡片可以改時間、份量、備註；右邊掣可以暫停提醒；編輯頁最底可以刪除藥物。
- **設定**：主頁右上角「設定」可以改特大字、語音、備份／還原同加主畫面小工具。
- **語音**：預設開啟；唔想有語音嘅話，去「設定」›「語音」›「到鐘時讀出藥名」關閉。
- **測試**：主頁權限提示卡 ›「試一次通知」可以隨時測試通知同提示聲。

## 提醒機制（俾想了解多啲嘅你）

- 每種藥、每個時間都會用 exact alarm 排程下一劑；到鐘會出高優先級通知，並嘗試用 full-screen intent 顯示大字畫面。
- 未撳「已食藥」之前，每 5 分鐘再响一次；響完 2 小時會停止重提，主頁顯示「已錯過」。
- 撳「遲 10 分鐘」會取消目前通知，10 分鐘後再响。
- 開機、時間改變、時區改變、app 更新、準時鬧鐘權限改變之後，會自動重建所有鬧鐘。
- Android 重開機後通常要**解鎖一次手機**，系統先會把 `BOOT_COMPLETED` 送到 app 並重新排程；解鎖前唔會有提醒。
- 如果手機關機或者長時間收唔到鬧鐘，重開後只會補提仍然喺 2 小時提醒時段內嘅藥；超過時段就會顯示為「已錯過」。
- Android 12+ 嘅 full-screen intent 同 Android 14+ 嘅權限政策會因品牌、系統版本而異；app 會盡量顯示鎖屏畫面，但真正最可靠嘅係完成上面權限清單，再喺你老豆部手機上面實測一次。

**限制**：任何 Android app 都唔可能 100% 保證喺所有牌子、所有省電設定下準時響。呢個 app 用咗系統鬧鐘、開機重排、權限檢查同重提機制去盡量提高成功率，但都要配合手機設定同實際測試。

## 私隱

- Manifest **冇宣告 INTERNET 權限**，所以 app 技術上唔可以將資料傳去任何地方。
- 藥物、記錄、待確認狀態存喺 `SharedPreferences`；`android:allowBackup="false"`，所以唔會自動備份去雲端。
- 所有資料只喺呢部手機。轉機或解除安裝之前，請去 app 嘅「設定」›「備份與還原」›「匯出備份」，將備份檔儲存到你信任嘅位置。
- 如需清除所有資料：Android 設定 › 應用程式 › 血壓藥提提你 › 儲存空間 › 清除資料（會刪除所有藥物同記錄）。
- 網頁版由 GitHub Pages 提供靜態檔案；冇後端、冇分析、冇廣告，你輸入嘅藥物同記錄只會存喺你部機瀏覽器嘅 `localStorage`，唔會上傳。網頁版同 Android 版資料唔會同步。

## 開發與建置

需要：

- JDK 17
- Android SDK Platform 34、Build-Tools 34.0.0（Android Studio 或 command-line tools 都得）
- 已設定 `ANDROID_HOME` / `ANDROID_SDK_ROOT`；或者建立 `local.properties` 寫 `sdk.dir=...`

指令：

```powershell
# Windows
.\gradlew.bat testDebugUnitTest assembleDebug

# macOS / Linux
./gradlew testDebugUnitTest assembleDebug
```

Release APK：

```powershell
.\gradlew.bat assembleRelease
```

- 如果專案外面有 `../bp-signing/signing.properties`（keystore 同密碼唔會 commit 入 repo），release 會用該簽名；
- 冇 signing.properties 時，release 會 fallback 用 debug 簽名，方便 CI 同 fresh clone 產生可以安裝嘅 APK。
- `.github/workflows/android.yml` 會喺每次 push 執行單元測試、build debug APK，並上傳 artifact。
- `.github/workflows/web.yml` 會喺每次 push 執行網頁版核心邏輯同靜態網站測試。

### 網頁版開發

網頁版係靜態 PWA，放喺 `docs/`，冇 build step：

```powershell
# 本地預覽（Service Worker 需要 localhost 或 HTTPS）
python -m http.server 8788 --directory docs

# 執測試（Node 20+）
node --test tests/web/reminder-core.test.cjs tests/web/static-site.test.cjs
```

- `docs/reminder-core.js`：純邏輯（排程、狀態、歷史清理、.ics 產生），瀏覽器同 Node 測試共用。
- `docs/app.js`：介面、localStorage、通知、snooze、備份同 Service Worker 溝通。
- `docs/sw.js`：離線快取同通知 click 處理。
- 另外喺本地用 Playwright（headless Chrome）跑過完整流程；呢啲 E2E 測試唔會入 CI，避免依賴大型瀏覽器下載。

### 專案結構

```
app/src/main/java/hk/danie/bpmed/
├── core/        TimeUtils、ScheduleLogic、HistoryLogic、DoseCodec、BackupCodec、NextDoseWidgetLogic
├── data/        ReminderStore、SettingsStore（SharedPreferences 本地儲存）
├── model/       Medication、HistoryEntry、DoseStatus
├── notify/      Notifier（通知頻道、通知、已食／遲啲 action）
├── reminder/    AlarmScheduler、AlarmReceiver、BootReceiver、ReminderEngine
├── ui/          MainActivity、EditMedicationActivity、AlarmActivity、HistoryActivity、PermissionsActivity、SettingsActivity、BaseActivity
├── voice/       VoiceReminder（系統 TTS 語音讀藥名）
├── widget/      NextDoseWidgetProvider（主畫面小工具）
└── util/        PermissionUtils

docs/            網頁版 PWA（index.html、app.js、styles.css、reminder-core.js、sw.js、manifest.json、icons/）
screenshots/web/ 網頁版截圖
tests/web/       網頁版 Node 測試
```

Android 單元測試覆蓋：下次食藥時間計算、狀態（未夠鐘／未食／已食／已錯過）、今日清單排序、已食記錄去重同過期清理、JSON 編解碼容錯、備份檔 round-trip、小工具狀態同語音呼叫。另外有 Robolectric 測試，會真正建立主頁、設定頁、新增藥物頁、鬧鐘頁、主畫面小工具、通知 action、snooze、撤銷、常用時間、特大字同語音開關流程，檢查 UI 通唔通。網頁版核心測試覆蓋相同嘅排程、狀態、歷史清理同 `.ics` 產生；本地亦用 headless Chrome 跑過新增／編輯／刪除、通知、snooze、URL 及 Service Worker action、分享設定、特大字、備份匯入同離線等完整流程。

## License

[MIT](LICENSE)
