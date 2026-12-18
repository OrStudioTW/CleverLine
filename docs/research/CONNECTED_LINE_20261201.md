# 目前連線 LINE 的適配與後續更新策略

2026-12-01（Asia/Taipei）。本次以唯讀方式檢查連線裝置 Nothing A142／Android 16，未操作 LINE 帳戶、聊天、LSPosed 或裝置設定。

> **後續實機更正：**使用者的截圖來自另一台手機，顯示 26.18.2 聊天列表缺少 CleverLine 圖示。該手機的 LSPosed 記錄證實模組已注入，卻因冷啟動逐項解析過慢，當時尚未安裝列表圖示掛接。下面的離線通過只表示結構可定位，不能證明功能當時可見；診斷與修正見 [0.6.4 驗證](../verification/V0_6_4.md)。

## 目前版本與樣本身分

裝置上唯一偵測到的 LINE 是 `26.18.2/261820153`。`pm path` 回報 base、arm64_v8a 與 xxhdpi 三個 APK。裝置計算的 SHA-256：

| 套件 | 裝置 SHA-256 | 與既有研究的關係 |
| --- | --- | --- |
| base | `5432c8ad902609b4ce4773d834206da63f5c441610346bec0249235116b2e4c5` | 與 `work/samples/line-26.18.2/base.apk` 既有樣本相同 |
| arm64_v8a | `589139c65450173ae803b5600432536c5e9621c94d12904380c84db6a63e8442` | 與既有研究記錄相同 |
| xxhdpi | `316144e4d87618e338f1c40dc3ebfe5acccf7b3f7452555af8c40eecaea6ae52` | 先前樣本為 xxxhdpi；本次取得的 xxhdpi ZIP 沒有 `classes*.dex` |

因此這次不是一份尚未研究的新 LINE DEX。畫面密度分包不同仍可能改變資源呈現，不能由 base 雜湊推論畫面驗收完成。`pm path tw.orstudio.cleverline` 沒有回報套件；目前裝置沒有可供本次驗證的 CleverLine 安裝。

## 本次直接驗證

- 針對相同 base 樣本執行 `:verification:verifySemanticResolvers`：`SEMANTIC_PASS 9 capability contracts; 1 samples; relocated=false`，Gradle `BUILD SUCCESSFUL`。九項為已讀傳輸、回覆／保留未讀、防回收、回收標記、聊天室選單、XML 列表、Compose 列表、列表長按與 LYP。這是原版 DEX 的唯一角色與結構契約檢查，沒有執行 Android native DexKit 或掛接。
- 針對相同 base 執行 `scripts/verify_home_resources.py`：21 個首頁原生 selector 均存在。這只驗證資源名稱，沒有證明目前首頁真的使用那些 view，也沒有驗證隱藏效果。
- 沒有安裝模組、重啟 LINE、改 LSPosed 或讀取聊天／帳戶資料。因此沒有本次啟動耗時、實際畫面、對方端已讀、跨設備回收或 Premium 收回的證據。

## 已有的跨版本能力

正式程式的 `SemanticRuntime` 與 `:resolver` 對上述九項使用相同的業務角色規則：用穩定字串、資源、呼叫關係及有界資料流找到候選，再核對唯一性、欄位／參數角色與反射契約。查找不接收 LINE 版本號，成功結果按簽章、模組版本、LINE 身分及 base/split 來源隔離快取；每項能力獨立拒絕與發佈。已知 build 的已讀傳輸另有同步快速路徑；未知 build 需等背景解析完成才可能啟用，等待期間沒有已讀保護。詳細設計與反例見 [語意解析架構](../architecture/SEMANTIC_RESOLVERS.md)及[更新研究](LINE_UPDATE_RESILIENCE_20261118.md)。

本次相同 DEX 無需修改正式掛接程式或新增版本對照。為了宣稱「適配新版」而放寬候選唯一性、套用相鄰版本名稱表或在未驗證的新 ABI 上直接啟用，會提高錯誤掛接及隱私功能失效的風險。

## 仍會受未來更新影響的邊界

| 範圍 | 目前行為 | 新版可能需要處理的變化 |
| --- | --- | --- |
| 聊天九項能力 | 按角色定位；不同能力分開失敗 | LINE 移除錨點、改資料流／協定、改 Compose ABI 或服務端行為時，需新增經樣本驗證的規則或策略 |
| Labs／首頁精簡 | 原生生命週期、資源名稱與版面關係 | 改成另一套 view／Compose、資源改名或語意變動時，需重查實際畫面路徑 |
| 已讀傳輸快速路徑 | 僅已知完整 build 同步使用；未知版由背景解析 | 未知版首次啟動有保護空窗；應量測並在介面明示能力尚未就緒 |
| Premium 訊息本地試驗 | `PremiumMessageHooks` 對 26.17.0／26.18.2 保留明確 profile 閘門 | 它尚非語意自動定位；未驗證的新 build 不啟用。編輯／無聲試驗已停用，服務端權益不能由本地適配保證 |

上述最後一項是有意保留的拒絕邊界，不應把受服務端限制的試驗與一般聊天功能混稱為「全功能跨版」。即使混淆名稱自動找到，仍無法保證 LINE 後端、對方端及跨設備行為不變。

## 下次 LINE 更新的最小驗證流程

1. 唯讀記錄裝置型號、Android、LINE 完整 versionName/versionCode、全部 `pm path`、base/split SHA-256，並確認簽章與是否有 code split。避免把版本號相同但內容不同的 APK 視為同一樣本。
2. 將新原版 APK 留在不提交的 `work/samples/`；從新 APK 重建語意資源 fixture，對新 base 和全部 code split 執行同一套 `:verification:verifySemanticResolvers`。逐能力記錄唯一候選、拒絕原因與解析耗時。再執行首頁資源檢查及相關現有回歸。
3. 若九項角色都通過且沒有新的程式分包，先不改模組掛接；若某項失敗，只修該項規則並加入新舊樣本和歧義／改序等負例。不要以版本前綴、相同方法簽章或第一個候選放行。
4. 由使用者安裝與操作後，分別驗證首次啟動與快取啟動、每項能力就緒、Labs／首頁畫面、聊天室／列表及 Compose 重組。已讀和回收還要檢查對方端、失敗／重試及跨設備同步；完成前保留人工驗收未完成。

結論：目前連線版本已落在既有適配的**相同 DEX**，本次離線契約與資源檢查通過；無需為此版本重做名稱映射。既有語意解析能減少純混淆改名造成的逐版維護，但不能免除每次更新的樣本驗證與必要實機驗收。
