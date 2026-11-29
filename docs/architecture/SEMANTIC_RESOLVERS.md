# 依業務角色定位 LINE 掛點

適用來源：CleverLine 0.6.0-alpha/code18；2026-11-18。這份文件說明實作與邊界，實際交付結果另見 [0.6.0 驗證](../verification/V0_6_0.md)。

## 設計與改變

0.5.3 的 `HostSymbols` 能集中維護新版混淆名稱，仍須人工提供對照。0.6.0 將其移到單元測試來源，正式 APK 不包含此表。回覆讀點、防回收、標記、聊天室選單、XML/Compose 列表、列表長按選單與 LYP 改由同一個角色引擎解析。原有偏好值、圖示、4dp 間距、聊天室隔離及回收歸屬政策保留。

解析器不接收 LINE 版本號；輸入只有當前 APK、當前資源 ID 與候選查詢。保留兩種已認識的 Compose 呼叫結構，從實際參數、呼叫鏈及 mask 使用方式選擇。新增版本若只有混淆名稱或欄位順序改變，符合規則即可重新定位；如果協定、模型、原生版面或 Compose ABI 不符合規則，相關能力保持不可用。

已讀傳輸保留原本已驗證版本的同步快速路徑；未知 build 使用相同的 RPC 角色規則。這個快速路徑不決定其餘功能能否啟用。Labs 與其他首頁精簡原本已依非混淆生命週期、精確原生資源名稱和版面關係定位，繼續沿用；不為這些路徑增加混淆名稱搜尋。

## 解析流程

```mermaid
flowchart TD
    A[驗證 LINE 套件與官方簽章] --> B[建立來源及規則識別]
    B --> C{個別能力快取有效}
    C -->|是| D[重新反射完整角色契約]
    C -->|否| E[背景共用 DexKit 搜尋候選]
    E --> F[讀 APK 指令驗證資料流與呼叫關係]
    F -->|唯一且符合| D
    F -->|缺失或歧義| G[該能力不可用並記錄原因]
    D --> H[通知早到或晚到的功能安裝者]
    H --> I[完整掛接成功才標示功能可用]
```

Android 端的 DexKit 2.3.0 負責以字串、簽章、資源常數、caller 及欄位引用縮小候選。其 MethodData 不提供本實作所需的暫存器運算元，因此再以 dexlib2 3.0.9 讀取實際指令。離線回歸與 Android 共用 `:resolver` 的同一份規則；離線候選由完整 DEX 提供，Android 候選由 DexKit 提供。**離線成功沒有驗證 Android native 查詢、classloader、LSPosed 掛接或裝置效能。**

一次背景工作共用 bridge 與 DEX 圖，逐能力隔離失敗，結束時關閉。執行期間不在 hook 或畫面回呼中掃描 APK。Android 模式建立類別所在 APK/DEX 的索引，以最近一個 DEX 的查詢快取減少長期保留；這不是 Android 峰值記憶體或耗時的測量保證。

## 各能力的證據

| 能力 | 推導與拒絕條件 |
| --- | --- |
| 已讀傳輸 | `sendChatChecked` Thrift helper → client method → service interface → 未覆寫的具體實作；簽章與唯一性共同驗證。 |
| 回覆後已讀／保留未讀 | 已確認 RPC 的 caller → 本地 manager；驗證同一 chat 與讀點先進行本地更新，再轉成 RPC 邊界。`sendMessage` → callback → sender → 本地訊息／資料庫 identity。直接 manager 或 provider 由實際欄位賦值與 lambda 分支推導。 |
| 防回收 | enum 建構字串 `NOTIFIED_DESTROY_MESSAGE` → handler 註冊 → Operation → talk processor/database/MID → Success。`revision`、`reqSeq` 由 Thrift 欄位描述與序列化資料流辨識，再核對 pipeline 引用；不以同型欄位排序取代含義。原有自身回收、資料歸屬、普通聊天室與同步政策保留。 |
| 回收標記 | 當版 timestamp 資源 → `findViewById` → clock 建構欄位 → footer → holder bind → chat/server identity。 |
| 聊天室選單 | 原生 Fragment → adapter/data → 原生 item 建構參數 → layout 對應的 holder 分支 → title TextView。資源 ID 由當前 LINE 查詢。 |
| XML 列表 | 原生 Fragment → adapter → 完整與 payload bind → positional getter → model/selection wrapper → common chat identity/root View。 |
| Compose 列表 | common/badge 的業務文字 → trailing/icons/row/badge render 呼叫鏈 → Image/painter → arrangement → semantic palette key → flow observation。核對已知參數結構與 changed/default mask 來源；不猜 composer 或 theme 型別。 |
| 列表長按選單 | chat model 與 chat enum → actions → native button → label lambda → Text signature/default mask；新版 selection callback 的 dismiss capture 與舊版直接 dismiss 分別推導；LocalContext 由預設 lambda 的業務標記找出。 |
| LYP | 原生功能 package 下的實際 renderer 簽章 → 三參數 model → 建構欄位 → 空狀態 singleton → 原生 flow observer。26.7 樣本沒有此 renderer，仍列不可用。 |

## 欄位與控制流程

`RegisterFlow` 處理參數（含 long/double 雙暫存器）、搬移、常數、field、new-instance、invoke 結果、分支、switch、例外邊與匯合。匯合來源不同即未知，不挑一個前驅。只對已知數字分支及 captured lambda discriminator 剪枝；未知條件保留全部路徑。迭代與 formatter 深度均設上限，超出就拒絕。

資料類別的欄位標籤會沿 StringBuilder 及 R8 抽出的 formatter helper 追蹤。允許先讀欄位再 append，也允許欄位名稱與宣告順序改變；要求值來自目前物件、標籤與值到達同一 builder，且標籤所在流程支配該值的 append。不同分支、不同物件、缺少或重複標籤不得以第一個候選代替。

LINE 會把多個 lambda 合併成一個類別。僅在其 `invoke` 看到 manager 或 LocalContext 字串不足以辨識角色：先追蹤這個實例實際建構時的 discriminator，再驗證目標分支可達。無法確定實例或 captured 常數便拒絕。

這是一組有界的資料流檢查，沒有證明未來任意程式的全部業務語意。方法內聯、字串移除、協定改動、全新 UI 及不同模型均可能需要新規則。

## 快取與初始化

`BindingCodec` 只保存角色名稱、類別／方法／欄位描述符和策略布林值，不保存宿主實例或使用者資料。LINE 私有偏好檔為 `tw.orstudio.cleverline.semantic-resolver.xml`。來源 token 包含規則版本、模組 versionCode、LINE 套件、官方簽章、build identity，以及所有 base/split 的路徑、大小與修改時間；能力內容另有 SHA256。這是來源隔離與損壞檢查，沒有對整份 APK 重新計算密碼學完整性。

讀快取後仍以實際 host classloader 解析整組成員並核對型別；描述符不符則重新搜尋。掃描前與發佈前再次核對宿主 identity。每種能力獨立快取，快取寫入失敗不發佈未完成結果；模組升級、LINE 更新、split 或 signer 改變會令 token 不同。

`ResolutionBus` 支援功能先訂閱或解析先完成，依能力／消費者去重。單一回呼失敗不阻止其餘消費者。回覆能力另外等待已讀傳輸掛接完成；聊天室 Fragment 若先開啟，待定位完成後會在主執行緒核對仍存活的 Fragment 再插入。

多掛點功能保留完整反射檢查與掛接 transaction；半途失敗撤銷該批已註冊 hooks。冷啟動無有效快取時，定位完成前尚未提供該能力，不能把此時段當已受保護。裝置端啟動耗時、重組、重用、跨設備回收及對方端已讀必須另行驗收。

## 驗證與後續維護

`verifySemanticResolvers` 在四份原版 APK 上執行相同規則，不給 runtime 版本號或名稱表。`verifySemanticMutation` 額外將最新樣本的混淆型別、方法及非 framework 欄位引用改名，核對九種能力的結果與原角色逐一一致；公開語言／Android 契約和業務字串保留，不代表測試了任意語意變更。變換僅存在驗證器記憶體，不修改原 APK。

單元測試覆蓋快取 schema/隔離、反射錯誤、早晚訂閱／競態／失敗隔離、分支與 switch、合併 lambda、formatter、改名／欄位順序及歧義拒絕。歷史已驗證的四版專用契約仍保留為獨立比較基準。建置與執行方式見 README；最終數字與失敗紀錄以交付驗證報告為準。

後續更新先讀每個能力的 `Semantic ... unavailable` 原因，再擷取新 APK 加入同規則矩陣。若只是混淆變動且已通過完整定位，不需新增版本表；若新 ABI 或業務語意不符，新增明確結構策略與回歸樣本，再做裝置驗收。不得用「相近版本」或放寬唯一性直接啟用。

參考：[DexKit MethodData 2.3.0 原始碼](https://github.com/LuckyPray/DexKit/blob/2.3.0/dexkit/src/main/java/org/luckypray/dexkit/result/MethodData.kt)、[Google smali/dexlib2 專案](https://github.com/google/smali)。LINE 角色證據來自使用者提供及唯讀取得的本機 APK，沒有對外上傳。
