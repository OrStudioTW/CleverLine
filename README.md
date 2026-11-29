# CleverLine

全新 Xposed／LSPosed 模組，目標是精簡 LINE 並加入選用功能。設定完全內嵌於 LINE，沒有桌面入口或外部設定介面。

目前開發版本為 **0.6.3-alpha/code21**（Kotlin／libxposed API 102／DexKit）。回覆讀點、防回收、標記、聊天室／列表入口、XML／Compose 圖示及 LYP 由業務角色、呼叫關係與資料流定位；0.6.3 停用已證實會進入失敗流程的編輯與無聲訊息試驗，保留獨立的收回試驗。詳見[0.6.3驗證](docs/verification/V0_6_3.md)、[0.6.0角色定位驗證](docs/verification/V0_6_0.md)、[架構與限制](docs/architecture/SEMANTIC_RESOLVERS.md)及[原研究](docs/research/LINE_UPDATE_RESILIENCE_20261118.md)。收回的服務端與對方端結果仍待驗收。

## 近期更新

- **0.5.2–0.5.3**：以完整 build、來源指紋及原版 DEX 契約核對 LINE 26.17.1 與 26.18.2；保留真實宿主身分，未核對的版本不因版本號相近而啟用結構適配。[0.5.2](docs/verification/V0_5_2.md) · [0.5.3](docs/verification/V0_5_3.md)
- **0.6.0**：加入共用語意定位引擎，對四份已取得的 LINE 樣本檢查角色、呼叫與資料流，並驗證改名及歧義拒絕；冷啟動仍須等待背景定位，不能將靜態通過視為實機成功。[驗證](docs/verification/V0_6_0.md)
- **0.6.1–0.6.2**：曾加入收回、編輯、無聲訊息及本機權益查詢試驗。這些本機攔截不會改變帳號的服務端權益；使用者回報編輯遭拒、無聲訊息進入協議頁後出錯。[0.6.1](docs/verification/V0_6_1.md) · [0.6.2](docs/verification/V0_6_2.md)
- **0.6.3**：撤下編輯與無聲訊息攔截，既有開關不再生效且設定列不可切換；本地會員試驗只限收回功能。未取得收回的服務端或對方端成功證據。[驗證與未解問題](docs/verification/V0_6_3.md)

共用規則以26.18.2、26.17.1、26.17.0及26.7.0原版樣本回歸，另做整體改名與歧義拒絕測試；26.7的LYP renderer不存在，維持不可用。更新後若規則成立可自行重新定位；協定、模型或原生介面結構改變仍可能需要新規則。未知來源冷啟動須等待背景定位完成，不能視為已受保護。既有設定、圖示與4dp間距保留；歷史名稱表僅作測試基準，不包入APK。

## 階段

1. 取得目前 LINE 原版 APK、版本及簽章，定位 Line Labs。已完成此樣本的靜態研究，詳見 [研究基準](docs/research/LINE_BASELINE.md)。
2. 建立沒有外部設定 UI 的模組與 LINE 私有設定保存。首版只 hook Labs 頁面，不需跨應用設定橋接。
3. 以原生 Labs layout／勾選圖示插入設定列。[0.1.0驗證紀錄](docs/verification/V0_1_0.md)保留歷史；2026-10-31使用者確認注入成功，其餘人工項目不代勾。
4. 已收到PrivateLEIN10.3.5參考APK，分析並實作[七項首頁功能](docs/research/privatelein-10.3.5/SEVEN_HOME_FEATURES.md)，同時盤點root功能；排除LSPatch／非root專用功能。
5. 0.5.0 導入共用已讀定位：已知完整 build 按唯一簽章快速定位，未知 build 由背景 DexKit 檢查 RPC helper／建構子／呼叫關係，通過才啟用。0.6.0 將更多聊天與首頁能力遷至共用語意定位；規則不成立時拒絕掛接，未來版本仍需樣本與實機證據。

早期版本詳見 [0.5.1版本辨識修正](docs/verification/V0_5_1.md)、[0.5.0 Kotlin／API 102／DexKit](docs/verification/V0_5_0.md)及[原架構](docs/architecture/KOTLIN_API102_DEXKIT.md)。歷史 [0.4.6防回收圖示](docs/verification/V0_4_6.md)，前版 [0.4.5選定圖示](docs/verification/V0_4_5.md)，前版 [0.4.4間距與長按入口](docs/verification/V0_4_4.md)，前版 [0.4.3崩潰修正](docs/verification/V0_4_3.md)，前版 [0.4.2補齊Compose列表](docs/verification/V0_4_2.md)保留，前次 [0.4.1列表圖示修正](docs/verification/V0_4_1.md)保留，前版 [0.4.0列表與已讀狀態驗證](docs/verification/V0_4_0.md)保留，前版[0.3.1回收標記／選單入口驗證](docs/verification/V0_3_1.md)、[0.3.0聊天隱私／首頁驗證](docs/verification/V0_3_0.md)保留，舊版[相依鎖定](docs/verification/V0_2_2.md)、[主題／日誌](docs/verification/V0_2_1.md)及[七功能](docs/verification/V0_2_0.md)紀錄保留。26.7已新增原版樣本與聊天profile，LYP Compose處理已核對26.17與26.18.2，26.7仍未擴大。參考模組的 [root完整設定盤點](docs/research/privatelein-10.3.5/ROOT_FEATURE_INVENTORY.md) 涵蓋181個設定定義；其中148項有靜態關聯證據、26項尚未直接定位、7項非root範圍排除。這不代表全功能已移植或實機相容。

## 使用

在支援 **modern libxposed API 102** 的 LSPosed 環境安裝 APK（舊 API 82 環境不適用）、啟用模組，作用域僅選 `jp.naver.line.android`，再由開發者重新啟動 LINE，進入設定 → LINE Labs。CleverLine列保留總開關，並從列內的設定入口開啟可捲動面板；選擇需要的首頁精簡功能後開啟總開關。沒有外部Activity或桌面設定入口，不改動LINE既有實驗選項。

聊天隱私：進入普通聊天室 → 開啟聊天室選單 →「設定」下方的「CleverLine」→ 分別開啟「避免顯示已讀」或「避免回收訊息」。兩項預設關閉，需Labs總開關啟用；A聊天不影響B聊天。回收防護只保留尚在本機的對方訊息，不復原先前已回收的內容，也不保證附件仍可下載；自己的回收保持原流程。關閉已讀保護後再次閱讀，先前訊息也可能顯示已讀。社群／OpenChat不支援；未知選單結構不強行插入。

新版實際攔截到回收後，時間旁顯示「已回收」，不改訊息正文；舊版已保留但沒有事件記錄的訊息不能可靠補標。標記只保存聊天室／訊息組合的雜湊與布林值，在LINE私有 `tw.orstudio.cleverline.recalls.xml`；總開關停用會隱藏標記並保留記錄。

聊天室面板另有「回覆後送出已讀」「閱讀後保留未讀」，皆需避免已讀已開啟，可分別選用。傳送失敗不釋放讀點，成功回覆僅處理傳送前已觀察的閱讀範圍；後來新訊息不納入。同一訊息重試沿用第一次讀點。新票據保存在LINE私有 `tw.orstudio.cleverline.reply-tickets.xml`：雜湊 outgoing 鍵、數字讀點／選項旗標或完成記號，不含正文；記錄隨使用增加，清除LINE資料會清除。沒有觀察到閱讀時不推測讀點。詳[行為與保存限制](docs/research/CHAT_READ_STATE.md)。

聊天列表圖示依序為避免已讀／防回收；功能有效時綠色、關閉或不可用時灰色，總開關關閉時兩者皆灰。避免已讀使用 `camera_slider_beauty_eye`，防回收使用 `camera_ic_ocr_instant_on`。圖示僅顯示狀態，沒有未讀數也會顯示；未讀數與圖示之間保留4dp間距。可長按普通聊天 →「CleverLine」直接設定，或使用原聊天室選單入口。詳[原生列表契約](docs/research/CHAT_LIST_BADGES.md)與[長按選單契約](docs/research/CHAT_LIST_PRIVACY_MENU.md)。

設定保存在 LINE 私有 `tw.orstudio.cleverline.settings.xml`，無網路上傳。LINE 清除資料／解除安裝會一併清除設定；單獨移除 CleverLine 不會自動刪除 LINE 內的設定檔。目前沒有跨程序功能，也不宣稱支援多程序讀取同步。

「刪除服務列表」開啟時，「移除服務標籤」會暫時鎖定並保留原本勾選值；關閉服務列表刪除後恢復操作與原本標籤設定。設定面板採緊湊列，整列可點擊，選項高度隨內容調整。

發現不符預期的頁面結構／簽章時，模組跳過插入並輸出 `[CleverLine]` 日誌。`hook registered` 只代表方法註冊成功；`Labs row attached` 也不能替代人工確認畫面與保存。首頁精簡以精確原生資源／已核對UI路徑為界，不全域掃描或刪除訊息文字；不刪LINE資料庫、不修改帳戶或會員權限。LINE同時包含多種首頁呈現模式，XML資源存在不等於所有Compose／地區配置都生效。

## 建置

- JDK 17+、Android SDK 36、Gradle 8.13（wrapper SHA 已固定）、AGP 8.13.2、Kotlin 2.3.21、DexKit 2.3.0、dexlib2 3.0.9、libxposed API 102.0.0。
- 在 `local.properties` 設定自己的 `sdk.dir`，或設定 `ANDROID_HOME`。
- 執行 `gradlew.bat --no-daemon :app:assembleDebug :app:testDebugUnitTest :resolver:test :app:lintDebug`。首次建置需要下載官方依賴；此次本機以既有快取離線建置，未驗證空快取下載。
- 原始 APK、反編譯輸出、工具與快取放在 Git 排除的 `work/`；交付 APK 放在 `dist/`。不把第三方 APK／反編譯內容當本專案來源。
- `scripts/verify_artifacts.py` 驗證實際 APK manifest、scope、hook 入口、原生資源結構與樣本內容；使用方式見腳本 `--help`。
- 原版 DEX 契約工具已移至 `verification/src/main/kotlin/scripts/`；使用本機既有樣本執行 `gradlew.bat :verification:verifyAllHosts -PpythonExecutable=<Python路徑>`。模組與測試位於 `app/src/main/kotlin/`、`app/src/test/kotlin/`，建置設定使用 Kotlin DSL。
- 共用角色引擎在 `resolver/`；四版同規則及改名測試使用 `:verification:verifySemanticResolvers :verification:verifySemanticMutation`，需原版樣本與當版資源清單。資源清單產生方式見驗證報告。

本儲存庫只保存原始碼、建置設定與文字文件；本機樣本和建置產物位於 Git 排除目錄。專案尚未指定授權。
