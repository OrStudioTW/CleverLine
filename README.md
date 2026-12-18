# CleverLine

全新 Xposed／LSPosed 模組，目標是精簡 LINE 並加入選用功能。設定完全內嵌於 LINE，沒有桌面入口或外部設定介面。

目前開發版本為 **0.8.21-alpha/code50**。Yuki Hook 1.5.1 管理模組入口與掛接。LINE Labs、首頁與聊天功能依宿主 DEX 語意或當前 APK 的資源與版面定位。簽章與來源指紋相符的原版可使用預載契約，其餘來源在背景重新解析。詳見 [0.8.21 驗證](docs/verification/V0_8_21.md) 與 [定位架構](docs/architecture/SEMANTIC_RESOLVERS.md)。

## 近期更新

- **0.8.21** 首頁廣告隱藏支援導向台灣「逛逛」的單圖橫幅及其短網址轉址。沿用原開關。[首頁橫幅驗證](docs/verification/V0_8_21.md)
- **0.8.20** 長按一般聊天室時，CleverLine 會依 LINE 當次顯示的介面加入預覽下方或一般彈窗的選單。適配 26.20.0 首頁廣告與靜音標題。[雙模式驗收](docs/verification/V0_8_20.md)
- **0.8.19** 聊天室選單與聊天列表長按入口都會確認 LINE 原生提醒。原生靜音時無法開啟本機靜音，聊天列表標題旁的原生靜音沿用原色，本機靜音使用主題強調色。[設定與測試](docs/verification/V0_8_19.md)
- **0.8.18** 新增每聊天室獨立的「本機靜音」。保留 LINE 原生提醒開啟，讓 LINE 照常收件，在本機隱藏可確認歸屬的新訊息通知。防回收診斷可比對同步、模型轉換與回收時的正文存在狀態。[設定與測試](docs/verification/V0_8_18.md)
- **0.8.17** 防回收與紀錄入口開關在背景確認寫入。聊天列表長按入口會在點擊時重新讀取聊天室。設定及回收日誌提供相同的短雜湊供核對。[0.8.17 診斷與測試](docs/verification/V0_8_17.md)
- **0.8.16** 在各聊天室選擇是否顯示「回收訊息紀錄」。點搜尋左側的對話泡泡 × 可查詢對方已回收的訊息，點紀錄定位，長按查看或刪除保存副本。[0.8.16 驗證](docs/verification/V0_8_16.md)
- **0.8.15** 辨識首頁購物活動及同欄位輪替的廣告，提前掛接防收回，分開記錄攔截與封存結果。[0.8.15 調查與驗證](docs/verification/V0_8_15.md)
- **0.8.14** 擴大 Labs、已讀傳輸、聊天室選單、XML 聊天列表、LYP 與廣告 View 的語意定位。主頁與 Smart Channel 由當前宿主資源辨識。[0.8.14 調查與驗證](docs/verification/V0_8_14.md)
- **0.8.13** 提前收起聊天頁 Smart Channel 的空白與載入占位，避免進入頁面時分類列上下跳動。[0.8.13 調查與驗證](docs/verification/V0_8_13.md)
- **0.8.12** 在背景解析首頁 GCS Flex 單圖卡片的 `lin.ee` 轉址，確認為貼圖活動後折疊，並在候選日誌記錄短碼。[0.8.12 調查與驗證](docs/verification/V0_8_12.md)
- **0.8.11** 補上貼圖小舖 LIFF 活動入口辨識，並在 LINE 26.19.2 已驗證來源加入首頁 Flex 渲染與點擊對照。[0.8.11 調查與驗證](docs/verification/V0_8_11.md)
- **0.8.10** 支援 LINE 首頁 Flex 解析器接受的 JSON 結尾逗號，並在保留與攔截日誌記錄是否移除結尾逗號。[0.8.10 調查與驗證](docs/verification/V0_8_10.md)
- **0.8.9** 補上首頁 Flex 活動圖片容器的辨識，並在 LSPosed 日誌中記錄保留原因與渲染結果。[0.8.9 調查與驗證](docs/verification/V0_8_9.md)
- **0.8.8** 依五份 LINE APK 的首頁 GCS 解析器，補上 `contents → single → content` 結構及原生 `editorsPick` 活動路由。[0.8.8 調查與驗證](docs/verification/V0_8_8.md)
- **0.8.7** 依錄影辨識貼圖活動專頁，補上首頁單圖 Flex 橫幅的 LINE STORE 與貼圖小舖活動連結判定。[0.8.7 驗證](docs/verification/V0_8_7.md)
- **0.8.6** 首頁 Flex 增加廣告標記及單圖貼圖商品推廣的辨識。使用者已確認 0.8.5 聊天列表留白修正。[0.8.6 驗證](docs/verification/V0_8_6.md)
- **0.8.5** 補上首頁 GCS 已知廣告投放欄位的判定，並在聊天 Smart Channel 只剩廣告時移除容器的最小高度。[0.8.5 驗證](docs/verification/V0_8_5.md)
- **0.8.4** 在 GCS 首頁渲染結果排除原生 `AdModel` 與 `HomePerformanceAd`，並記錄首次命中的渲染路徑。[0.8.4 驗證](docs/verification/V0_8_4.md)
- **0.8.3** 新增 GCS 主頁 Flex 橫幅規則，僅處理符合橫幅版型且有獨立 `AD` 文字節點的內容。使用原有「隱藏主頁與聊天廣告」開關。[廣告盤點](docs/research/HOME_CHAT_AD_COVERAGE_20261210.md)
- **0.8.2** 補上主頁及聊天列表的動態廣告容器及區域廣告規則。啟用 R8 程式碼與資源縮減，移除已由共用語意引擎取代的舊解析路徑。[APK 容量分析](docs/research/YUKI_APK_SIZE_20261210.md)
- **0.8.1**：調整聊天列表眼睛圖示的縮放。LINE Labs 改用開關下方的「設定 ›」。新增「隱藏主頁與聊天廣告」，涵蓋五個原版樣本中辨識到的廣告容器。[廣告盤點](docs/research/HOME_CHAT_AD_COVERAGE_20261210.md) · [APK 容量分析](docs/research/YUKI_APK_SIZE_20261210.md)
- **0.7.0–0.8.0** 從 [Yuki Hook 原型](docs/verification/V0_7_0.md) 改為由 Yuki runtime 註冊所有交付功能，移除自建 libxposed 後端、舊版 Premium 訊息試驗及其設定列。[重構驗證](docs/verification/V0_8_0.md)
- **0.6.4–0.6.9** 修正冷啟動時聊天列表圖示與預載契約的讀取，依角色解析 Compose 圖示參數，支援 LINE 26.19.2。[預載來源](docs/verification/V0_6_6.md) · [Compose 圖示](docs/verification/V0_6_8.md) · [冷啟動驗證](docs/verification/V0_6_9.md)
- **0.5.2–0.5.3**：以完整 build、來源指紋及原版 DEX 契約核對 LINE 26.17.1 與 26.18.2；保留真實宿主身分，未核對的版本不因版本號相近而啟用結構適配。[0.5.2](docs/verification/V0_5_2.md) · [0.5.3](docs/verification/V0_5_3.md)
- **0.6.0**：加入共用語意定位引擎，對四份已取得的 LINE 樣本檢查角色、呼叫與資料流，並驗證改名及歧義拒絕；冷啟動仍須等待背景定位，不能將靜態通過視為實機成功。[驗證](docs/verification/V0_6_0.md)
- **0.6.1–0.6.2**：曾加入收回、編輯、無聲訊息及本機權益查詢試驗。這些本機攔截不會改變帳號的服務端權益；使用者回報編輯遭拒、無聲訊息進入協議頁後出錯。[0.6.1](docs/verification/V0_6_1.md) · [0.6.2](docs/verification/V0_6_2.md)
- **0.6.3**：撤下編輯與無聲訊息攔截，既有開關不再生效且設定列不可切換；本地會員試驗只限收回功能。未取得收回的服務端或對方端成功證據。[驗證與未解問題](docs/verification/V0_6_3.md)

共用規則以 LINE 26.7.0、26.17.0、26.17.1、26.18.2、26.19.2、26.20.0 原版樣本回歸。更新後若角色與版面證據仍成立，模組可自行重新定位。協定、模型或原生介面結構改變仍可能需要新規則。未知來源冷啟動時，需等各能力安裝完成才生效。

## 階段

1. 取得目前 LINE 原版 APK、版本及簽章，定位 Line Labs。已完成此樣本的靜態研究，詳見 [研究基準](docs/research/LINE_BASELINE.md)。
2. 建立沒有外部設定 UI 的模組與 LINE 私有設定保存。首版只 hook Labs 頁面，不需跨應用設定橋接。
3. 以原生 Labs layout／勾選圖示插入設定列。[0.1.0驗證紀錄](docs/verification/V0_1_0.md)保留歷史；2026-10-31使用者確認注入成功，其餘人工項目不代勾。
4. 已收到PrivateLEIN10.3.5參考APK，分析並實作[七項首頁功能](docs/research/privatelein-10.3.5/SEVEN_HOME_FEATURES.md)，同時盤點root功能；排除LSPatch／非root專用功能。
5. 0.5.0 導入共用已讀定位：已知完整 build 按唯一簽章快速定位，未知 build 由背景 DexKit 檢查 RPC helper／建構子／呼叫關係，通過才啟用。0.6.0 將更多聊天與首頁能力遷至共用語意定位；規則不成立時拒絕掛接，未來版本仍需樣本與實機證據。

早期版本詳見 [0.5.1版本辨識修正](docs/verification/V0_5_1.md)、[0.5.0 Kotlin／API 102／DexKit](docs/verification/V0_5_0.md)及[原架構](docs/architecture/KOTLIN_API102_DEXKIT.md)。歷史 [0.4.6防回收圖示](docs/verification/V0_4_6.md)，前版 [0.4.5選定圖示](docs/verification/V0_4_5.md)，前版 [0.4.4間距與長按入口](docs/verification/V0_4_4.md)，前版 [0.4.3崩潰修正](docs/verification/V0_4_3.md)，前版 [0.4.2補齊Compose列表](docs/verification/V0_4_2.md)保留，前次 [0.4.1列表圖示修正](docs/verification/V0_4_1.md)保留，前版 [0.4.0列表與已讀狀態驗證](docs/verification/V0_4_0.md)保留，前版[0.3.1回收標記／選單入口驗證](docs/verification/V0_3_1.md)、[0.3.0聊天隱私／首頁驗證](docs/verification/V0_3_0.md)保留，舊版[相依鎖定](docs/verification/V0_2_2.md)、[主題／日誌](docs/verification/V0_2_1.md)及[七功能](docs/verification/V0_2_0.md)紀錄保留。參考模組的 [root完整設定盤點](docs/research/privatelein-10.3.5/ROOT_FEATURE_INVENTORY.md) 涵蓋181個設定定義；其中148項有靜態關聯證據、26項尚未直接定位、7項非root範圍排除。這不代表全功能已移植或實機相容。

## 使用

模組宣告最低 **modern libxposed API 101**，target API 102。0.8.21 仍待實機驗收。啟用模組後作用域僅選 `jp.naver.line.android`，重新啟動 LINE，再進入設定 → LINE Labs。從 CleverLine 開關下方點「設定 ›」開啟選項。廣告隱藏預設關閉，需開啟總開關與「隱藏主頁與聊天廣告」。

聊天隱私：進入普通聊天室 → 開啟聊天室選單 →「設定」下方的「CleverLine」→ 分別開啟「避免顯示已讀」或「避免回收訊息」。兩項預設關閉，需Labs總開關啟用；A聊天不影響B聊天。回收防護只保留尚在本機的對方訊息，不復原先前已回收的內容，也不保證附件仍可下載；自己的回收保持原流程。關閉已讀保護後再次閱讀，先前訊息也可能顯示已讀。社群／OpenChat不支援；未知選單結構不強行插入。

新版實際攔截到回收後，時間旁顯示「已回收」，不改訊息正文；舊版已保留但沒有事件記錄的訊息不能可靠補標。標記只保存聊天室／訊息組合的雜湊與布林值，在LINE私有 `tw.orstudio.cleverline.recalls.xml`；總開關停用會隱藏標記並保留記錄。

開啟「避免回收訊息」後，可另開「回收訊息紀錄」（預設關閉）。這個開關只控制聊天室入口，關閉時仍依防回收設定保存對方訊息。文字和可讀圖片副本存於 LINE 私有目錄的 `cleverline_recall_archive.db` 與 `cleverline-recalled-images`。搜尋只查目前聊天室的保存文字，原訊息已不存在時仍可長按查看或刪除副本。

想在未讀時保留收件機會又減少打擾，請手動開啟 LINE 該聊天室的原生提醒，再到同一聊天室的 CleverLine 開啟「本機靜音」。此選項預設關閉，獨立於防回收，受總開關控制。混合或歸屬不明的摘要仍可能出現。模組不會變更伺服器提醒設定，也無法保證原文在回收前送達。

若已開啟本機靜音後又在 LINE 關閉提醒，列表優先顯示原生圖示。已保存的本機偏好可手動關閉。若保留偏好，重新開啟 LINE 提醒後就會再次顯示彩色圖示。讀不到原生提醒狀態時，無法新開啟本機靜音。

聊天室面板另有「回覆後送出已讀」「閱讀後保留未讀」，皆需避免已讀已開啟，可分別選用。傳送失敗不釋放讀點，成功回覆僅處理傳送前已觀察的閱讀範圍；後來新訊息不納入。同一訊息重試沿用第一次讀點。新票據保存在LINE私有 `tw.orstudio.cleverline.reply-tickets.xml`：雜湊 outgoing 鍵、數字讀點／選項旗標或完成記號，不含正文；記錄隨使用增加，清除LINE資料會清除。沒有觀察到閱讀時不推測讀點。詳[行為與保存限制](docs/research/CHAT_READ_STATE.md)。

聊天列表圖示依序為避免已讀／防回收；功能有效時綠色、關閉或不可用時灰色，總開關關閉時兩者皆灰。避免已讀使用 `camera_slider_beauty_eye`，防回收使用 `camera_ic_ocr_instant_on`。圖示僅顯示狀態，沒有未讀數也會顯示；未讀數與圖示之間保留4dp間距。可長按普通聊天 →「CleverLine」直接設定，或使用原聊天室選單入口。詳[原生列表契約](docs/research/CHAT_LIST_BADGES.md)與[長按選單契約](docs/research/CHAT_LIST_PRIVACY_MENU.md)。

設定保存在 LINE 私有 `tw.orstudio.cleverline.settings.xml`，無網路上傳。LINE 清除資料／解除安裝會一併清除設定；單獨移除 CleverLine 不會自動刪除 LINE 內的設定檔。目前沒有跨程序功能，也不宣稱支援多程序讀取同步。

「刪除服務列表」開啟時，「移除服務標籤」會暫時鎖定並保留原本勾選值；關閉服務列表刪除後恢復操作與原本標籤設定。設定面板採緊湊列，整列可點擊，選項高度隨內容調整。

發現不符預期的頁面結構／簽章時，模組跳過插入並輸出 `[CleverLine]` 日誌。`hook registered` 只代表方法註冊成功；`Labs row attached` 也不能替代人工確認畫面與保存。首頁精簡以精確原生資源／已核對UI路徑為界，不全域掃描或刪除訊息文字；不刪LINE資料庫、不修改帳戶或會員權限。LINE同時包含多種首頁呈現模式，XML資源存在不等於所有Compose／地區配置都生效。

## 建置

- JDK 17+、Android SDK 37、Gradle 9.4.1（wrapper SHA 已固定）、AGP 9.2.1、Kotlin 2.4.21、KSP 2.3.15、Yuki Hook 1.5.1、DexKit 2.3.0、dexlib2 3.0.9、libxposed API 102.0.0。
- 在 `local.properties` 設定自己的 `sdk.dir`，或設定 `ANDROID_HOME`。
- 執行 `gradlew.bat --no-daemon :app:assembleDebug :app:testDebugUnitTest :resolver:test :app:lintDebug`。首次建置需要下載官方依賴。
- 原始 APK、反編譯輸出、工具與快取放在 Git 排除的 `work/`；交付 APK 放在 `dist/`。不把第三方 APK／反編譯內容當本專案來源。
- `scripts/verify_artifacts.py --yukihook` 驗證實際 APK manifest、scope、生成入口、原生資源結構與樣本內容。其餘參數見腳本 `--help`。
- 原版 DEX 契約工具已移至 `verification/src/main/kotlin/scripts/`；使用本機既有樣本執行 `gradlew.bat :verification:verifyAllHosts -PpythonExecutable=<Python路徑>`。模組與測試位於 `app/src/main/kotlin/`、`app/src/test/kotlin/`，建置設定使用 Kotlin DSL。
- 共用角色引擎在 `resolver/`。`:verification:verifySemanticResolvers` 預設驗證六版，`:verification:verifySemanticMutation` 預設比較 26.7.0、26.18.2、26.19.2 與 26.20.0 改名後的角色。兩者都需要原版 APK 與當版資源清單，亦可用 `-PsemanticSamples` 或 `-PsemanticMutationSamples` 指定 APK 路徑，多份路徑以 `|` 分隔。資源清單產生方式見驗證報告。

本儲存庫只保存原始碼、建置設定與文字文件；本機樣本和建置產物位於 Git 排除目錄。專案尚未指定授權。
