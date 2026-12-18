# CleverLine 跨版本相容性：26.19.2 新樣本研究

2026-12-08（Asia/Taipei）。本次先使用原有規則檢查連線設備的新版 APK，再針對失敗原因實作通用修正。工程結果見 [0.6.8 驗證](../verification/V0_6_8.md)。沒有安裝模組、重啟 LINE、變更 LSPosed 或讀取帳戶／聊天資料。

## 結論

可以降低逐版適配壓力，而且這次取得了具體證據：**未加入任何 26.19.2 名稱表或版本分支時，原有九項語意定位有八項成功；唯一拒絕項來自 Compose 圖示方法的參數排列改變。** 因此應維護能識別角色的規則、找出真正變動的單一契約，不需要把每次升版當成整個模組重新適配。

本次修正只處理這種排列變化。它不解決未知版首次搜尋時間、Android native 搜尋記憶體峰值、真實 UI 路徑及伺服器語意驗收；這些仍須分別量測。

## 實際來源與未改規則的結果

- 連線設備型號 A142，Android 16／API 36；LINE `26.19.2/261920183`，base 與兩份設定 split 均唯讀匯出。未查到 `tw.orstudio.cleverline` 安裝版本，不能視為已測試模組注入。
- base、arm64 與 xxhdpi split 以 Android SDK `apksigner` 驗證。當前 LINE 簽署憑證 SHA-256 為 `e6e8036e01234e919fbe9cf9ea5d210435cfc0542328641aa70a018f52f63cf8`，符合專案既有允許憑證。
- 從新版資源表重新產生五個定位用 ID；沒有沿用舊版數值。首頁精簡的 21 個名稱全部存在，但資源存在並不證明實際首頁正在使用該版面。
- 原始失敗紀錄：`work/semantic-line26192-frozen.log`。當時規則沒有為新版修改；八項成功、Compose 拒絕，整體程序如預期回傳失敗。按需讀取成功角色的 101 個類別／方法／欄位亦通過；這是桌面 dexlib 讀取，不是 Android classloader 或 DexKit native 驗證。

| 能力 | 修改前 26.19.2 定位結果 |
| --- | --- |
| 已讀傳輸 | 通過 |
| 回覆後已讀／保留未讀使用的角色 | 通過 |
| 防回收 | 通過 |
| 回收時間標記 | 通過 |
| 聊天室選單 | 通過 |
| XML 聊天列表 | 通過 |
| LYP renderer | 通過 |
| Compose 聊天列表圖示 | 拒絕：`native Compose icon list candidates=0 []` |
| 聊天列表長按選單 | 通過 |

這張表只描述定位契約；不代表八項功能已在設備驗收。既有 Premium 實驗的版本表不在這九項共用語意定位範圍，也沒有在本次擴充或適配。

## 真正脆弱的地方及本次修正

追蹤 `unread_count` 的原生 trailing renderer，可見它仍直接呼叫同類別的圖示方法；變動發生在參數位置：

| 角色順序 | 原規則接受 | 新版實際方法 |
| --- | --- | --- |
| 舊排列一 | `mask, modifier, composer, text, icons` | — |
| 舊排列二 | `mask, modifier, text, icons, composer` | — |
| 26.19.2 | 未接受 | `mask, text, icons, modifier, composer` |

實際新版來源為 `Lv81/l1;->a(ILjava/lang/String;Ljava/util/List;Lm4/l;Lu3/q;)V`，由同類別 `b(...)` 在指令位置 215 直接呼叫。名稱僅作證據，不寫進規則。證據：`work/line26192-trailing.txt`。

只有放寬搜尋還不夠：原消費端也把 List 與 Composer 位置綁在 `modern` 布林值上；若只讓定位通過，Hook 仍會讀錯參數。0.6.8 以共用 `ComposeIconLayout` 按五種互異型別解析位置，定位端與消費端使用同一個規則；mask 的讀寫也隨位置解析。內層 row 的兩種既有呼叫契約獨立檢查，不再從外層圖示參數位置推測。

保留的約束包括：static／void、恰好五種且互異的參數型別、trailing 直接呼叫、唯一候選、mask 資料來源、row／badge／Image／painter／palette／flow 契約。多參數、重複或不明型別、未知 row ABI、缺失與歧義仍會拒絕。沒有增加 26.19.2 版本特例或預載描述。

## 其他模組為什麼能跨版

[DexKit 官方背景說明](https://luckypray.org/DexKit/en/guide/home)直接針對「逐版維護混淆掛點」提出執行時搜尋。方法中的業務字串、數值、參數型別與呼叫關係通常比混淆名稱穩定；穩定的 Android／非混淆入口也能減少定位工作。這是技術原理，不是所有模組跨版成功率的統計結論。

[WeKit 的架構文件](https://github.com/cwuom/WeKit/blob/master/CONTRIBUTING.md)也列出 DexKit 搜尋、快取及目標管理，作為另一個模組採用這條路線的例子；不能據此推論它不需要修復更新。本專案在 0.6.0 已有共用語意定位，眼前問題是規則仍含編譯器排列假設，加上首次搜尋成本與狀態可觀測性尚不足，無須重寫整套 Hook 框架。

[DexKit 效能指南](https://luckypray.org/DexKit/en/guide/performance-optimization.html)說明等價查詢的耗時可差很多；應縮小候選再驗證。本專案 Java 端仍要檢查實際指令，不能只看 native 回傳第一個結果。[快取指南](https://luckypray.org/DexKit/en/guide/cache-bridge)則要求來源識別穩定並在宿主更新時隔離；目前 API 仍標示 experimental，沒有理由只為換快取包裝器而重寫現有機制。

## 接下來如何降低維護工作

| 優先順序 | 工作 | 可減少的工作／完成條件 |
| --- | --- | --- |
| 已實作 | 按角色解析圖示參數，分開判斷 row ABI | 同一五種型別的排列不再逐個新增分支；120 種排列做合成參數測試，另以真實 APK 回歸。這不是測過 120 份 APK。 |
| 下一步 | 在未知版上量測冷啟動與快取啟動 | 記錄候選數、Java/native 峰值、每能力定位和 Hook 就緒時間；先排除慢掃描／OOM，避免誤判為全部功能失效。0.6.7 只有用量檢查點，尚無峰值量測。 |
| 下一步 | 把既有 APK 檢查串成固定更新報告 | 自動驗簽、來源摘要、base/split 與資源清單，再逐能力跑同規則及角色差異。只有拒絕的契約進入人工研究；仍需來源完整性與執行結果檢查，不能拿舊輸出冒充本次成功。 |
| 後續 | 逐能力顯示「定位／掛接／實際觸發／行為驗收」 | 在 LINE 內原有設定中區別狀態。`ready.publish` 只證明有契約，不能代替 Hook 安裝或實際畫面證據。 |
| 後續 | 評估確定失敗的來源隔離快取 | 只快取確定缺失或歧義，鍵包含完整來源與規則版本；IO、OOM、載入時機或 Hook 失敗不能當永久不支援。避免同一錯誤每次啟動重掃。尚未實作。 |

使用現有工具的更新檢查順序：

1. 唯讀取得 `base.apk` 與所有 split，核對套件、build、簽署者與雜湊；若有 code split，必須把它納入 DEX 檢查，不能只測 base 就宣稱涵蓋完整安裝。
2. 執行 `scripts/prepare_semantic_resources.py --aapt2 <aapt2> --sample <base.apk>`，從當次來源取得 ID。
3. 執行 `gradlew.bat :verification:verifySemanticResolvers -PsemanticSamples=<base.apk>`。多份來源目前以 `|` 分隔；這個參數表示多份獨立樣本，並不是將 code splits 合併成一份樣本。
4. 執行 `scripts/verify_home_resources.py`；記錄哪些名稱仍存在，另查實際使用的 renderer。
5. 規則通過者不補名稱表；規則拒絕者只研究單一失敗契約。修正後回歸既有樣本與改名測試，再進行獨立設備驗收。

合理目標是「純改名或已認識的編譯器重排不需要發版；遇到真正結構改變只修一項能力」。目前這份 26.19.2 已被用來研究修正，修正後結果屬回歸，未來應再用尚未參與開發的新版本盲測，不能將它重新計為未見樣本。

本次 Codex 專案清單讀取工具無法回應，因此沒有推測當前 thread/project 歸屬，也沒有新增或勾選 Todoist 項目；既有人工作業與驗收 ID 保持原狀。
