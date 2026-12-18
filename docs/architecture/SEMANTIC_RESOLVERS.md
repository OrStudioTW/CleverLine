# 依業務角色定位 LINE 掛點

本文記錄從 CleverLine 0.6.0-alpha/code18 起的定位架構。前段保留初版設計，現行入口與宿主依賴見末節。[0.6.0 驗證](../verification/V0_6_0.md) · [0.8.14 驗證](../verification/V0_8_14.md)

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
    C -->|否| J{已驗證來源的預載契約有效}
    J -->|是| D
    J -->|否| E[背景共用 DexKit 搜尋候選]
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

快取缺失時，LINE 26.18.2 與 26.19.2 的已驗證來源可以從模組 APK 預載契約。先核對 LINE 簽章及 base 的 ZIP 內容指紋，確認沒有 DEX split，再逐項檢查描述摘要及實際成員。只有缺失或未通過的角色進入 DexKit 搜尋。0.6.9 的樣本指紋、冷啟動紀錄與驗收範圍見 [驗證報告](../verification/V0_6_9.md)。

`ResolutionBus` 支援功能先訂閱或解析先完成，依能力／消費者去重。單一回呼失敗不阻止其餘消費者。回覆能力另外等待已讀傳輸掛接完成；聊天室 Fragment 若先開啟，待定位完成後會在主執行緒核對仍存活的 Fragment 再插入。

多掛點功能保留完整反射檢查與掛接 transaction；半途失敗撤銷該批已註冊 hooks。冷啟動無有效快取時，定位完成前尚未提供該能力，不能把此時段當已受保護。裝置端啟動耗時、重組、重用、跨設備回收及對方端已讀必須另行驗收。

## 驗證與後續維護

`verifySemanticResolvers` 預設在五份原版 APK 上執行相同規則，規則以當版 APK、資源 ID 與候選查詢為輸入。`verifySemanticMutation` 預設將 26.18.2 和 26.19.2 的混淆型別、方法及非 framework 欄位引用改名，逐一核對九種能力，並保留公開語言／Android 契約和業務字串。變換僅存在驗證器記憶體。

單元測試覆蓋快取 schema/隔離、反射錯誤、早晚訂閱／競態／失敗隔離、分支與 switch、合併 lambda、formatter、改名／欄位順序及歧義拒絕。歷史已驗證的四版專用契約仍保留為獨立比較基準。建置與執行方式見 README；最終數字與失敗紀錄以交付驗證報告為準。

後續更新先讀每個能力的 `Semantic ... unavailable` 原因，再擷取新 APK 加入同規則矩陣。若只是混淆變動且已通過完整定位，不需新增版本表；若新 ABI 或業務語意不符，新增明確結構策略與回歸樣本，再做裝置驗收。不得用「相近版本」或放寬唯一性直接啟用。

參考：[DexKit MethodData 2.3.0 原始碼](https://github.com/LuckyPray/DexKit/blob/2.3.0/dexkit/src/main/java/org/luckypray/dexkit/result/MethodData.kt)、[Google smali/dexlib2 專案](https://github.com/google/smali)。LINE 角色證據來自使用者提供及唯讀取得的本機 APK，沒有對外上傳。

## 0.6.8：圖示參數位置與 row 契約分離

2026-12-08：Compose 圖示列表改以 `ComposeIconLayout` 從互異型別解析五個參數的位置；定位端與消費端共用同一個解析器。`modern` 在此能力表示內層 row 的已驗證呼叫慣例，不再推測外層 List／Composer 位置。未知型別、歧義、額外參數與未知 row ABI 仍拒絕，直接呼叫、mask 與繪圖契約仍逐一驗證。沒有增加 26.19.2 專用對照；LINE 26.19.2 新樣本及四份舊樣本回歸見 [0.6.8 驗證](../verification/V0_6_8.md)，首次掃描效能與設備行為仍待獨立驗收。

## 0.8.14 宿主入口與啟動順序

應用啟動時先驗證 LINE 簽章、建立當前 APK／split 的來源 token，並驗證快取。五份簽章及來源指紋相符的原版可同步預載已讀、Labs、聊天室選單和廣告 View 契約。26.18.2 與 26.19.2 另保有其餘角色預載。角色描述符及其 digest 均來自共用規則輸出，使用前由實際 classloader 解析整份契約。未知來源的 DexKit 與 DEX 資料流檢查都在背景執行。啟動時已開啟的 Labs 或聊天室選單，會在解析完成後的下一次原生 `onViewCreated` 插入。

DEX 索引另外保存父類別描述符，供讀取 RPC 定位驗證實際具體 client 繼承目標方法。舊版可能將子類別的建構指令直接連到更上層的祖先，父類別資訊由 DEX class definition 提供。主頁的資源觀察及 Smart Channel XML 根節點解析沿用 Android framework hooks。這些路徑只在驗證後的 LINE 程序使用。

各功能的證據、仍使用的資源和語意標記、改名回歸以及裝置驗收範圍，見 [0.8.14 全功能定位盤點](../verification/V0_8_14.md)。

## 0.8.15 防收回啟動時序

五份已驗證來源都在啟動階段載入 `recall` 契約。來源不符、快取無效或預載失敗時，背景解析器在 `read` 之後優先解析 `recall`。`homeFlexAd` 仍依同一組動態角色取得渲染器與頁面，輪替判定使用渲染器收到的欄位識別。詳見 [0.8.15 驗證](../verification/V0_8_15.md)。
## 0.8.16 聊天室回收紀錄

沿用 `recall` 的對方歸屬判定與 `marker` 的時間標記。簽章驗證後，從既有 Yuki Hook 的 Application 掛接註冊 Activity 生命週期回呼。依目前 Intent 中的 `chatHistoryRequest`、`chat_ui_main_header`、`chathistory_message_list` 和本地化搜尋按鈕辨識聊天室。原生搜尋的 `header_button_layout` 位於水平且可延伸的容器內才插入。宿主隱藏或重建搜尋按鈕時移除或重新綁定。

定位使用目前請求的實際類別。由 `getChatId()`、`isGroup()` 和建構子參數結構辨識角色，動態取得含 `(List, Long?, List)` 建構子的定位參數型別，核對 `getHighlightAndMove()` 與聊天室後才交回目前的 Activity 類別。未指定任何版本的混淆類名或資源數字，未加啟動 DEX 掃描。額外欄位、公開存取方法、資料表和版面結構仍是相容性條件。詳見 [0.8.16 驗證](../verification/V0_8_16.md)。

## 0.8.18 本機靜音與同步診斷

本機靜音使用 Android 的兩個 `NotificationManager.notify` 公開簽章，僅在已驗證的 LINE 主程序掛接。依通知頻道、訊息分類、群組、捷徑及附加欄位確認歸屬。若摘要缺少近期同聊天室的單則通知或存在其他聊天室通知，保留摘要。沒有改動 LINE 伺服器設定、連線或同步邏輯。

`recallTrace` 為獨立能力。`RecallTraceRules` 從 `recall.talk` 查找 `FullSync-Message`，核對靜態接收者或實例簽章、兩個收回 metadata 鍵及三個歷史列舉常數。依訊息格式化標記定位欄位，沿模型建構、轉換及 `ContentValues.put` 引用找到模型輸出。以輸出方法呼叫的內容類型取值方法取得數字。只有候選唯一且反射契約通過才成對安裝，失敗時不撤銷既有防回收。

五份已驗證來源在啟動階段載入新增的語意契約。來源不符時循既有背景解析流程。`:verification:verifyRecallTrace` 以既有防回收契約為起點，比對五版原始 DEX、執行期查找模式、改名樣本及內建資產。詳見 [驗證紀錄](../verification/V0_8_18.md)。

## 0.8.19 聊天室提醒與標題圖示

`NativeMuteRules` 分別擴充 `menu`、`popup`、`compose` 和 `xml`。從各自已解析的 `chatId` 模型追蹤 `isNotificationEnabled=` 或 `isNotificationOn=` 對應的布林欄位。列表另確認 `isValidChat=`。任何一組擴充無法唯一解析時，該組退回原契約，仍可使用其他設定。模組不呼叫原生提醒切換方法。

Compose 從讀取提醒狀態的標題方法追到標題內容與圖示清單，透過 `mute` 建構參數找出原生圖示物件，再核對 `chatlist_text_badge_mute`。`ComposeMuteTitle` 在同一列複製標題圖示清單，依宿主的 `primaryFill` 產生獨立靜音圖示，保留封鎖、排程與草稿順序。原生靜音時直接交由 LINE 繪製。XML 列表以 `notification_off` 對應的 `ImageView` 顯示與還原顏色。兩者均沿用現有設定變更監聽。詳見 [0.8.19 驗證](../verification/V0_8_19.md)。

## 0.8.20 長按雙模式與首頁廣告

`popup` 先辨識一般操作群組及其按鈕。新版從呼叫該群組的方法找出實際建立的選取回呼，再驗證其操作型別與關閉函式。預覽沿同一操作清單工廠找到 `ChatPreviewMenuItems`，核對清單欄位、迭代群組、選用列與一般列共用的按鈕、Compose 內容工廠及文字函式。由帶有預覽路由字串的 Activity 找出回傳同一聊天室模型的 getter。只呼叫 getter，保留原生預覽狀態。預覽解析不完整時沿用一般彈窗，兩組各有獨立掛接交易與重繪計數。

六版來源吻合時啟動即載入 `popup`，背景載入 `homeFlexAd`。未知來源在背景解析，長按選單排在聊天室選單後。首頁 Flex 支援原有字串欄位及遮罩版 `Object` 欄位。後者要求建構參數與渲染器傳遞的資料、範本欄位順序一致，執行時仍僅解析字串。頁面由 getter 或唯一符合共用頁面型別的執行個體常數欄位取得。原有首頁白名單、版位與內容判定維持不變。

標題內容的 10 與 11 參數版本以末端 Composer 及兩個清單定位，並由暫存器資料流核對第二個清單傳入原生圖示函式。離線驗證會檢查靜音擴充和預覽角色是否齊全，避免只有主契約通過時漏報。詳見 [0.8.20 驗證](../verification/V0_8_20.md)。
