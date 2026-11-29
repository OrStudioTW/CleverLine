# DexKit 跨版本定位可行性研究

> 歷史研究基準為0.4.6；2026-11-09已依使用者授權開始實作。0.5.0的實際架構、導入範圍及驗證界線見[目前架構](../architecture/KOTLIN_API102_DEXKIT.md)，不以本研究中的建議視為全部已完成。

研究日期：2026-11-08（Asia/Taipei）。專案基準：CleverLine `0.4.6-alpha`／versionCode 13。本次只有程式碼研究、既有 APK 契約檢查及文件；尚未導入 DexKit、修改功能、建置新模組或操作裝置。

## 結論

**可以使用，而且適合降低混淆類名／方法名變動造成的失效；建議分階段導入共用定位層。無法保證 LINE 任意新版都能運作。**

目前多處依 `26.17.0`／`26.7.0` 分支選擇混淆名稱。改善方向是按功能的字串、型別、呼叫及欄位關係辨識目標，再驗證完整契約。DexKit負責尋找候選，反射負責取得宿主的 Method／Field，既有Xposed負責Hook；三者職責不同。

優先順序建議：共用宿主識別及定位結果 → 避免顯示已讀 → 回覆後讀點／保留未讀 → 防回收 → 標記／原生選單 → Compose。首頁資源清理及Labs錨點已使用其他合適的定位方式，不需要全部改用DexKit。

## 現有證據與風險

| 功能 | 現行依賴 | DexKit 可改善的部分 | 仍需保留的驗證 |
| --- | --- | --- | --- |
| 避免顯示已讀 | `ReadReceiptBlocker` 的 `W0`／`q1` 對應表 | 由 `sendChatChecked` RPC 與呼叫關係找出傳輸邊界 | 唯一public非static `(int,String,String)→void`；chat與message參數角色、實際傳輸路徑 |
| 回覆後已讀／保留未讀 | `ReplyReadHooks` 的manager、sender、callback、provider與多個欄位 | 從讀點傳輸端反查manager，從傳送端推導callback及其擁有關係 | 成功送出／失敗／重試、首次回覆讀點、26.17額外provider間接層；不能只換類名 |
| 避免回收訊息 | `UnsendBlocker` 的handler、Operation、Success、talk processor與MID provider | enum常數、handler繼承、欄位讀寫及呼叫關係縮小候選 | Success(false)語意、revision與reqSeq、自己的跨設備回收照常、歸屬不明走原流程 |
| 回收標記 | `RecallMarker` 的holder／footer／clock／model | 由原生時間綁定流程找holder與model關係 | 聊天與訊息ID欄位角色、View重用與標記還原 |
| XML列表及聊天室選單 | `ChatListPrivacyBadges`、`ChatPrivacyMenu` 的adapter／holder／item | 用資源引用、型別及bind呼叫鏈定位 | 實際畫面是否使用該renderer、點擊目的聊天室、原生操作及重用 |
| Compose列表／長按選單 | `ComposePrivacyBadges`、`ChatListPrivacyMenu` 的大量雙版名稱及簽章 | 找到renderer、model、theme及flow關係 | 參數位置、Compose changed/default mask、nonnull主題集合、重組、文字與圖示繪製ABI |
| LYP精簡 | `LypCleaner` 只允許 `26.17.0/261700167` | 以模組ID、renderer及空model關係做候選定位 | `lyp-rec_home-tab-lyp-recommendation`目前是執行時篩選值；需先證明其DEX引用位置，不能直接當成renderer內字串。26.7及未來版本未證明 |
| 其他首頁精簡 | `HomeRules` 按layout／id資源名稱、`HomeCleaner` 按View生命週期清理 | 若未來轉成其他renderer，可協助研究新路徑 | 資源／View樹改版及閃爍；DexKit不能代替版面策略 |
| Labs入口／錨點 | 非混淆Fragment生命週期、XML契約、`ConstraintAnchor`唯一欄位 | 入口移動時可作候選搜尋工具 | 保留XML含義驗證及唯一錨點，不應改回寫死混淆欄位 |

### 已讀功能是最適合的第一個試點

兩份樣本的同一個 `LegacyTalkServiceClientImpl` 中，`(int,String,String)→void` 目前都只有一個符合方法：

| 原版樣本 | 版本碼 | 方法 | 本次驗證 |
| --- | --- | --- | --- |
| LINE 26.17.0 | 261700167 | `W0` | 簽章唯一、繼承未覆寫、建立RPC helper及傳輸關係通過 |
| LINE 26.7.0 | 260700162 | `q1` | 同上 |

因此，在這兩版上**可以先用反射按簽章定位，減少對方法名的依賴**。新版本不能只憑相同簽章認定含義未變；DexKit可補查RPC helper及 `sendChatChecked` 呼叫關係。該字串在helper內，不在要攔截的外層方法內，不能對外層直接做單一 `usingStrings("sendChatChecked")` 就期待找到目標。

現有 `scripts/VerifyReadReceiptDex.java` 已驗證這條關係。本次重新對兩版樣本執行，共 **42項DEX斷言通過**，記錄為 `work/research/dexkit/read-receipt-contracts-20261108.txt`。這是既有dexlib驗證器的結果，**不是DexKit查詢已成功執行**，也不是實機已讀驗收。本次未帶PrivateLEIN參考樣本，故與歷史45項結果的輸入範圍不同。

### 現有版本識別需要一併改善

`LineIdentity.verify()` 已檢查宿主package與允許的signer，回傳 `versionName/versionCode`。但 `ReadReceiptBlocker.resolveProfile()`、`UnsendBlocker.resolveProfile()` 只取斜線前的名稱；profile儲存的versionCode未用於選取。其餘多個UI／ReplyRead分支也只比較versionName。相同名稱的不同build仍可能選中相同profile，反射檢查也不能發現所有語意變更。

建議將「官方宿主身份」「已知APK/build定位資料」「靜態契約符合」「執行路徑已觀察」「人工功能驗收」分開保存。簽章正確不等於Hook相容；搜尋唯一也不等於功能通過。

### 已經發生的問題能說明工具的邊界

`docs/research/CHAT_LIST_BADGES.md` 記錄：XML hook成功註冊仍沒有圖示，實際畫面使用Compose；其後新增icon Pair的null主題集合引發崩潰，改為非null空Set才修正。前者是執行路徑覆蓋不足，後者是model語意錯誤。即使DexKit成功找到那些方法，仍需另外處理這兩類問題。

## 接入條件

目前 `app/build.gradle` 使用Java 17、minSdk 28、compile/targetSdk 36；根建置使用AGP 8.13.2，並有Maven Central。現行正式依賴只有Xposed compileOnly及JUnit testImplementation，**尚未宣告DexKit**。

本次查閱官方發布頁，`latest` 指向 [DexKit 2.3.0](https://github.com/LuckyPray/DexKit/releases/tag/2.3.0)，commit前綴 `c9cd12a`。官方有[Java範例](https://github.com/LuckyPray/DexKit/blob/2.3.0/README.md)，可沿用本專案Java；不必為此把專案改成Kotlin。若後續實作，可從 `implementation 'org.luckypray:dexkit:2.3.0'` 建立經驗證的基準，再以測試決定升級。

本地已快取2.3.0 AAR。本次只讀取其內容並將API jar複製到 `work/research/dexkit/` 檢視：

- AAR manifest要求minSdk 21，本專案28符合；含arm64-v8a、armeabi-v7a、x86、x86_64四種 `libdexkit.so`。
- `DexKitBridge` 實作Closeable，提供Java可呼叫的 `create(String)`、`create(byte[][])`、`create(ClassLoader,boolean)`，以及findClass／findMethod／findField。
- POM另有FlatBuffers、Kotlin stdlib、Rikka cxx執行期依賴。需要檢查最終APK原生庫、各目標ABI及LSPosed下的載入，不能把AAR存在視為整合完成。
- 加入native庫及執行期依賴會增加體積，首次掃描會增加CPU／記憶體成本；本次未建置整合版，沒有可宣稱的APK增量或啟動耗時。

官方[快速開始](https://luckypray.org/DexKit/en/guide/quick-start)及[查詢參考](https://luckypray.org/DexKit/en/guide/structural-zoom-table.html)支持此接入方向。維持現有LINE內原生設定入口，無須增加Activity、桌面入口或額外權限。

## 建議的定位架構（尚未實作／採用）

### 一次識別宿主，各功能取得同一份結果

以共用resolver產生不可變的角色契約，而不是讓每個功能各掃一次DEX、各維護一組版本三元運算式。建議角色包括 `ReadTransport`、`ReplyRead`、`InboundRecall`、`RecallFooter`、`XmlList`、`ComposeList`、`ChatMenu`、`ListMenu`、`Lyp`。結果需包含具體Method／Field描述、參數角色與適配策略，而不只是類名。

流程建議：

1. 驗證LINE宿主及簽章；只在現有主程序範圍執行。
2. 建立宿主build／DEX輸入身份，先查已知定位資料或快取。
3. 快速路徑仍驗證型別、修飾符及契約版本。來源身份不同或契約不符時，不沿用舊結果。
4. 未知來源由DexKit搜尋候選：先找穩定業務錨點，再追蹤呼叫、欄位及繼承關係。
5. 每個角色必須唯一且整組依賴一致；零筆、多筆或缺任一必要語意證據，回報原因並停用該能力，禁止選第一筆。
6. 用LINE classloader轉成反射物件；整組驗證後才註冊。多掛點功能若中途註冊失敗，需回收已裝掛點或確保所有callback受未啟用狀態閘門保護。
7. 關閉native bridge，執行時只使用已解析的方法及欄位；列表重繪、收到事件、開啟設定時不再掃描。

「已知版快速定位」仍有價值：降低冷啟動成本並保留可回歸的基準。避免把固定版本表簡單刪掉後，以寬鬆搜尋代替保護。

### 搜尋策略

| 角色 | 候選搜尋與交叉檢查 | 不足以單獨使用的條件 |
| --- | --- | --- |
| ReadTransport | RPC helper含 `sendChatChecked` → 建立／呼叫該helper的外層方法 → interface、簽章及具體implementation交叉確認 | 只搜RPC字串、只比三個參數、只Hook interface |
| ReplyRead | 從已確認讀點方法反查本地manager；傳送方法與成功／失敗callback分開定位 | 只比 `long,String,boolean`，或把成功回覆直接當RPC成功 |
| InboundRecall | `NOTIFIED_DESTROY_MESSAGE` enum → 使用該常數的handler建構／註冊 → Operation、processor及結果傳播關係 | enum字串只有一個、同型String欄位的宣告順序、看到boolean建構子就認成Success |
| UI | 宿主資源名稱所對應的當版ID → 引用者／model使用關係 → 原生renderer與綁定流程 | 寫死舊資源數值、模糊比對畫面文字、找到但未被目前畫面呼叫的renderer |

字串搜尋或呼叫圖不能完整證明參數角色與控制流程；對同型欄位含義、revision傳播、Compose mask等，仍需反編譯／指令資料流研究與保守適配。混淆套件前綴本身會改動，不應把 `pi3`／`cu2` 等當跨版穩定搜索邊界。

### 快取及DEX來源

快取建議包含package、signer、versionName、longVersionCode、實際DEX來源指紋、resolver規則版本。只以versionName或模組versionCode作key都不足。

掃描來源必須涵蓋實際載入的DEX：目前證據是兩份base.apk，不代表未來動態功能／split一定都在base。可評估DexKit的ClassLoader或byte[][]入口；若手動組合base／split，須處理來源順序、重複class與結果對應到宿主classloader的一致性。不可假定單次 `create(basePath)` 會自動納入所有split。

內容指紋可在APK來源集合或安裝中繼資料變更後重新計算並保存；命中時做必要的快速契約確認，避免每次啟動都全量雜湊大型APK。來源變更、降版、同版本內容更換或查詢規則變更均要隔離快取；只快取描述符與驗證資料，不快取跨程序Class／Method物件或聊天資料。

官方 [DexKitCacheBridge](https://luckypray.org/DexKit/en/guide/cache-bridge) 提供查詢快取與bridge管理，但目前仍標為Experimental。初期可採 `DexKitBridge` 加小型自有契約快取，避免因接入引入不必要的儲存框架；若採CacheBridge，需包在內部介面下，管理appTag及規則失效。查詢失敗不要永久沿用，至少在輸入／規則更新時重試。

### 啟動、效能與失敗行為

現有多個聊天功能在 `Application.attach` 後依序註冊。不可直接在這個主執行緒callback加入全APK深層掃描；官方[效能說明](https://luckypray.org/DexKit/en/guide/performance-optimization.html)也顯示查詢寫法會大幅影響成本，應先縮小class集合再找method、共用bridge並及時close。

但把掃描丟到背景後立即讓LINE繼續，也會有「首次啟動尚未安裝已讀／回收Hook」的空窗。後續必須量測並選擇可接受的初始化策略；未知版掃描未完成時顯示未就緒，不能顯示綠色或宣稱已保護。已知版／有效快取可走快速安裝；UI能力則可延至實際入口需要前準備。

Hook就緒、實際路徑曾執行、功能驗收三種狀態應分開。錯誤只記錄功能、候選數、build、耗時與失敗類型，不記錄MID、messageId、帳戶或訊息內容。

防回收仍必須保持「安裝契約不符就不啟用」及「單筆事件歸屬不明就交回LINE原流程」；這也表示解析失敗時功能可能失效，只是避免誤攔截、刪除或干擾同步，不是仍具有隱私保護。

## 後續實作與驗證順序

1. **第一階段：共用識別／ReadTransport試點。** 保持既有行為，減少W0／q1硬編碼，實作規則版本、快取、候選唯一性及失敗原因；同時讓ReplyRead消費同一個已讀傳輸結果，避免其中仍另寫死W0／q1。
2. **第二階段：ReplyRead與防回收契約。** 分離同語意異名稱和真正結構差異，完整保留回覆邊界、provider、sender歸屬及同步結果；無充分證據的結構不自動啟用。
3. **第三階段：UI能力逐項遷移。** XML／Compose分開適配，保留LINE原生入口。Compose策略記錄參數位置、mask、model非空集合及繪圖簽章，不只記錄renderer名稱。

必要驗證：

- 用完全相同搜尋規則對26.17與26.7執行，列出每階段候選數、最終角色及證據；避免只是把版本表搬入DexKit查詢。
- 加入未見過的新版本樣本，檢查規則是否仍唯一且語意一致。只有目前兩版不能建立未來版保證。
- 零筆／多筆、同型不同語意方法、缺失helper、欄位重排、同versionName不同build、損壞快取、升／降版、split及初始化失敗需證明正確拒絕或重建。
- 量測實機冷啟動／快取命中／升級首次啟動的耗時、記憶體、native載入及Hook空窗；桌面數據不能替代。
- 開發者在兩版及新增樣本的實機確認對方端讀點、回覆重試與後到訊息、自己的跨設備回收、後續同步，以及列表兩路徑、原生選單、主題／重組／返回。

以上是建議的後續工作，尚未新增實作或驗收任務，也未視為使用者已採用設計。本次研究不需要重跑完整build／lint／57項JVM套件；沒有變更功能程式碼。

## 證據索引與追蹤

本地程式碼：`app/build.gradle`、`build.gradle`、`settings.gradle`；`app/src/main/java/tw/orstudio/cleverline/` 中的 `ModuleEntry`、`LineIdentity`、`ChatPrivacyModule`、`ReadReceiptBlocker`、`ReplyReadHooks`、`UnsendBlocker`、`RecallMarker`、`ComposePrivacyBadges`、`ChatListPrivacyBadges`、`ChatPrivacyMenu`、`ChatListPrivacyMenu`、`LypCleaner`、`HomeCleaner`、`HomeRules`、`LabsSettings`及 `ConstraintAnchor`。

既有研究：`CHAT_READ_RECEIPTS.md`、`CHAT_READ_STATE.md`、`CHAT_UNSEND.md`、`CHAT_LIST_BADGES.md`、`CHAT_LIST_PRIVACY_MENU.md`，均在本目錄；交付基準為 `../verification/V0_4_6.md`。本次重跑證據為 `work/research/dexkit/read-receipt-contracts-20261108.txt`，AAR API檢視為 `work/research/dexkit/api-2.3.0.txt`；work內檔案不提交。

目前官方文件含滾動更新內容；具體接入API已與本地2.3.0 AAR交叉檢查，尚未執行native DexKit查詢、建置整合APK或測量效能。後續需以選定tag與實際依賴重新驗證；發布時處理其Apache-2.0／Core LGPL-3.0授權與第三方聲明，不在本次選擇專案授權或發布。

追蹤：stable work ID `cleverline/dexkit-compatibility-research`；source thread `01a1bbda-d073-7493-a247-f21c838a1127`；沿用原父 [6hrwPGqRw6Mh2Q7p](https://app.todoist.com/app/task/6hrwPGqRw6Mh2Q7p) 的研究子項 [6hx3xM4R8J4C82cG](https://app.todoist.com/app/task/6hx3xM4R8J4C82cG)。原獨立人工 [6hv7w65vqHxV9P6p](https://app.todoist.com/app/task/6hv7w65vqHxV9P6p) 與父任務保持原狀。本研究完成不代表既有實機驗收完成。
