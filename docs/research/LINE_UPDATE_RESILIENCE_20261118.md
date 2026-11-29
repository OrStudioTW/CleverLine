# LINE 更新適配與降低逐版維護成本

> 後續實作：使用者已授權依本方案繼續完成其餘角色定位。0.6.0 將歷史名稱表移出正式 APK，採共用資料流引擎及按結構選擇的 Compose 策略；詳見[實作架構](../architecture/SEMANTIC_RESOLVERS.md)與[0.6.0 驗證](../verification/V0_6_0.md)。以下「本次」保留為 0.5.3 的研究與交付範圍，不代表 0.6.0 仍未實作。

研究期間：2026-11-17～18（Asia/Taipei）。交付基準：CleverLine 0.5.3-alpha／code17。來源聊天：`01a1ea31-6145-7fd0-9a67-5843723bcf1e`。

## 結論與本次採用範圍

可以大幅減少「混淆改名就要重寫掛接」的工作，但無法承諾 LINE 任意更新後永遠免適配。必須區分三種變更：單純改名、型別／參數／欄位結構變動、業務行為或伺服器協定變動。最後一類不能用自動換類名解決。

本次完成新版樣本的適配，並加入可重跑的四版回歸及離線改名候選比較工具。**本次沒有把全部功能改成未知版本自動解析。** 已讀傳輸原本的簽章＋RPC 關係規則確實能辨識這次未見過的 26.18.2；其餘功能目前仍採經樣本驗證的結構契約，新版名稱集中於 `HostSymbols`。這降低多處重複維護，不能當成未來版自動相容已完成。

建議的長期方案是「依功能解析業務角色＋完整關係驗證＋來源隔離快取＋已驗證適配器回退」。不建議刪除所有版本閘門，或以相同版本前綴、唯一同簽章、第一個搜尋結果直接啟用。

## 實際設備與輸入

唯讀確認 Pixel 7 Pro，目前 LINE `26.18.2/261820153`，minSdk32／targetSdk36；APK 編譯標記為 API37。擷取 base、arm64_v8a、xxxhdpi 三個安裝套件，沒有讀取裝置聊天或帳戶資料，也沒有安裝、重啟 LINE、修改 LSPosed／裝置設定。

| 樣本 | versionCode | base.apk SHA256 |
| --- | --- | --- |
| 26.7.0 | 260700162 | `460760e7023c2caf944bd80425fc2f2654aabb6260e548fc2146e76b2c9acf13` |
| 26.17.0 | 261700167 | `f088d7dde3b7d1768b2cbfddcc404d156ca85d84eddbe3c6d11ba246672b3c9c` |
| 26.17.1 | 261710173 | `3b5768588d3c67365e47412989d0c6b39edb16657adf65fb80a180f58fc8e503` |
| 26.18.2 | 261820153 | `5432c8ad902609b4ce4773d834206da63f5c441610346bec0249235116b2e4c5` |

26.18.2 兩個設定分包 SHA256 分別為 `589139c65450173ae803b5600432536c5e9621c94d12904380c84db6a63e8442`、`cdca819d34e3a377060fb0ec7cf5b351f3736abc480529a32f39d2de07423186`。base 的 APK 簽章驗證成功，新舊 Android 簽署者均與現有官方 LINE 允許清單一致。原版套件與分析資料保留在排除提交的 `work/`。

## 本次更新究竟改了甚麼

| 角色 | 26.17 結構 | 26.18.2 結構 | 適配／驗證要點 |
| --- | --- | --- | --- |
| 已讀 RPC | `LegacyTalkServiceClientImpl.W0` | 同類別 `.X0` | 相同唯一 public 非 static `(int,String,String)→void`；helper 引用 `sendChatChecked` 且建構子參數關係相同 |
| 本地讀點 manager | `pi3.e` | `xj3.e` | `d(long,String,boolean)` 的本地更新與遠端 RPC 順序仍需確認；本地 DAO 呼叫由 `ug3.k.f1` 改成 `ci3.k.X0` |
| 回覆成功 callback／sender | `ls8.f4`／`ls8.y3` | `is8.k4`／`is8.d4` | 成功回呼仍呼叫 sender 提交路徑及釋放 latch；失敗回呼分開 |
| 讀點 provider | `ks8.e1.d` | `hs8.h1.c` | **欄位位置真的改變**；三個欄位型別相同，不能靠型別或宣告順序挑一個 |
| 防回收 handler | `ls8.z0` | `is8.a1` | Operation、enum、talk processor、MID provider、Success(false) 及同步流程各別核對 |
| 同步 pipeline | `ks8.t1` | `hs8.a2` | DEX 仍讀取 Operation.a 的 revision 與 Operation.d 的 reqSeq；不能混用兩者 |
| 回收時間標記 | `jr1.j`／`cs1.f`／`cs1.g` | `gs1.k`／`zs1.b`／`zs1.c` | K0 bind、M0 footer、chat/server ID 與 TextView 欄位關係通過 |
| XML 列表 | `s32.b`／`u32.i` | `z42.a`／`b52.i` | 完整／payload bind 與原生 unread counter 關係分開確認 |
| Compose 列表 | `p71.j1`／`p71.i`／`p71.d` | `l81.k1`／`l81.h`／`l81.d` | 同一套參數位置、非 null 主題 Set、原生圖示／間距契約 |
| Compose composer | `j3.q` | `j3.r` | 不只改 renderer 名稱，composer、state、modifier、function 型別都要一致 |
| Flow 觀察 | `ap4.c.c` | `di3.w.b` | 相同 flow/composer/int 輸入及 state 輸出；兩個呼叫端一併更新 |
| 聊天室選單 | `w50.*`／`a60.*` | `u50.*`／`y50.*` | 目前聊天室資料、adapter、item、callback 及原生 holder 契約 |
| 列表長按選單 | `n71.f`／`ej1.b` | `j81.f`／`zj1.c` | actions/model/dismiss/button/Text/LocalContext/mask 全組檢查 |
| 首頁 LYP | `ri2.g`／`eh2.a1`／`bj2.s` | `yj2.h`／`li2.z0`／`ik2.s` | 非混淆 renderer 還在；空 model 及 flow 觀察不能省略 |
| Labs／首頁資源 | 原生生命週期與資源名稱 | 現有契約仍成立 | Labs 11 項、首頁 21 個 selector 的靜態檢查通過，不代表實際畫面已驗收 |

這說明本次不能只新增 `26.18.2` 版本號：舊掛點的類別與方法找不到；即使自動換類名成功，provider.d→c 仍會令回覆功能失效。

## 已落實的維護改善

1. `HostSymbols` 集中 26.18.2 的名稱對應，只有精確 build 被正規化及允許後才套用。查找先翻譯字串，再交給 LINE 原本的 classloader；不定義或複製宿主類別。相鄰名稱只轉換一次，避免 `x5.h→x5.i→x5.j` 意外連續轉換。舊版仍查詢其原來的名稱。
2. 保留各功能的型別、繼承、欄位、方法、資源與依賴驗證；名稱對應成功不等於功能成功。未知 build 不套用 26.18 對應表。
3. `HostBuild` 保留真實 `26.18.2/261820153` 身分，選用既有 26.17 的行為結構策略。若版本碼遭改寫，只有匹配新版 APK 來源目錄指紋及版本名稱才恢復此身分；不把全部 26.18.x 放行。
4. 新增 `prepare_line18_contracts.py`，從**實際出貨的對應表**一次轉換既有契約測試中的名稱。原有斷言保留，生成來源放 `work/`，實際分析的仍是原版 26.18.2 APK。provider 欄位與 flow 入口變動明列，不隱藏失敗斷言。
5. `:verification:verifyAllHosts` 整合 26.7、26.17.0、26.17.1、26.18.2。新版與原基準使用獨立來源集；任一 JavaExec 失敗即令 Gradle 失敗，不會因最後一組通過而回傳成功。
6. 新增離線 `CompareHostDex`：比較去除混淆名稱後的欄位／方法形狀、指令與穩定引用，再以相符呼叫的型別引用提供候選。結果只用來縮小研究範圍，不會寫入模組或在手機自動啟用。

## 為何比較工具不能直接變成自動放行器

本次研究的第一輪粗略比對，曾把舊 `ks8.e1` 對到無關的 `l52.m`：兩者恰好有相同粗略形狀。從 sender.l 的實際型別及 provider 呼叫關係才確定應為 `hs8.h1`，並進一步發現欄位由 d 改成 c。這是「唯一候選」仍可能錯誤的實例。

`CompareHostDex` 的 exact 表示**正規化指紋相同**，不是 APK 位元或業務語意完全相同。它會忽略混淆引用名稱，且不完整建模數字常數、暫存器資料流與控制流程；多個同型別欄位的含義、Compose mask、資源數值或協定行為均可能改變。references 類別是跨已匹配方法的引用票數，90%／至少兩票只是研究排序條件，不是安全啟用門檻。rough 或只比簽章的結果更需人工檢查。

## 逐功能的長期解析策略

| 能力 | 可用的穩定錨點與推導方向 | 不能省略的語意證據 | 自動化可行程度 |
| --- | --- | --- | --- |
| 避免已讀 | `sendChatChecked` helper→外層 client method→介面／具體實作 | chat/message 參數角色、實際傳輸路徑與未覆寫 | 高；現有規則已跨四樣本成立，Android native／對方端仍待驗收 |
| 保留未讀／回覆後已讀 | 已確認讀點 RPC 的 callers→本地 manager；`sendMessage` 呼叫鏈→成功／失敗 callback→sender | 本地變更在遠端傳輸前；首次回覆邊界、重試、晚到訊息、provider 角色 | 中；不可只用 `(long,String,boolean)` 或同型欄位推斷 |
| 防回收 | `NOTIFIED_DESTROY_MESSAGE`→handler 註冊／建構→Operation／Success／pipeline | 自己的跨設備回收、已收資料歸屬、false 的通知含義、revision／reqSeq 及後續同步 | 中；資料流或控制流程改動時保留專用適配器 |
| 回收標記 | 當版 timestamp 資源引用→footer／clock→holder bind→model | chat/server ID 角色、View 重用及還原 | 中高；新 UI 路徑仍需實機確認 |
| 聊天室 XML 選單 | 非混淆 Fragment→adapter/data 欄位→item／holder | 目前聊天身分、原生插入／通知及 callback | 中高；Fragment 改成 Compose 時需新策略 |
| XML 列表 | 當版 unread 資源→holder／adapter bind→model | 真正採用的頁面與 renderer、完整／payload bind、聊天室隔離 | 中；不能以 hook 註冊成功當已顯示 |
| Compose 列表／長按 | model.toString 業務欄位名、資源與 renderer 呼叫鏈→composer／theme／flow | changed/default mask、參數位置、非 null keys、重組、原生文字／圖示 ABI | 較低；建議保留經驗證的結構策略，先自動定位角色 |
| LYP | 非混淆 renderer／ViewModel→回傳 model、空實例及 state 觀察 | module ID 過濾、空 model 欄位含義、兩種開關狀態都有訂閱 | 中；不得因 renderer 還在便視為相容 |
| Labs／其他首頁 | 既有非混淆生命週期、資源名稱及唯一 constraint 錨點 | 當版 XML 意義、實際 View／新 Compose 路徑與閃爍 | 高度依賴原生版面；不宜一律改用 DexKit |

## 建議的執行架構與快取規則

```mermaid
flowchart TD
    A[驗證 LINE 套件與簽章] --> B[辨識 base／split 來源及規則版本]
    B --> C{此能力有已驗證契約或有效快取？}
    C -->|有| D[重新核對反射契約]
    C -->|沒有| E[背景共用 DexKit bridge 搜尋業務角色]
    E --> F[驗證唯一性／呼叫／欄位與參數角色]
    F -->|通過| D
    F -->|缺失或歧義| G[僅此能力不可用並記錄原因]
    D --> H[整組掛接成功後標記可用]
    H --> I[保存描述符並關閉 bridge]
```

- 每個能力回傳不可變的角色契約，而不是把多個方法名寫回全域變數。ReadTransport 成功不能替 ReplyRead、Recall 或 Compose 背書。
- 搜尋狀態至少區分 pending、resolved、installed、observed 與人工 accepted。現有 `isAvailable` 主要表示掛接就緒；不新增虛假的通過狀態。
- 未知版背景解析完成前沒有已讀保護；目前 bootstrap 也不會在已讀解析成功後自動重建其他結構能力。未來遷移需有依賴完成通知及去重，不能只解除版本判斷。
- 在 worker 共用一次 bridge；從錨點類別縮小到方法，不在重繪、收到事件或開啟設定時掃全 DEX。量測冷啟動、快取命中、升版首次啟動、native 載入、記憶體及保護空窗；本次沒有手機效能數字。
- 快取包含 package、signer、完整 build、來源集合、規則版本與契約版本；base／code split／降版／同名內容變動都要隔離。命中後仍核對反射契約，零筆／多筆／損壞值不得選第一筆或永久沿用舊結果。
- 現有來源目錄 CRC／size 指紋是相容辨識，不是 APK 密碼學完整性驗證；既有 signer 驗證仍必須保留。已知完整 build 的快速路徑也不等於所有可能 code split 已被驗證。
- 掛接整組成功才啟用；中途失敗用既有 `Hooks.transaction` 回收。個別事件歸屬不明仍交回 LINE 原流程，不能宣稱隱私保護仍有效。
- 日誌只記角色、候選數、build、耗時、拒絕原因；不記錄 MID、訊息 ID、帳戶或聊天內容。維持 LINE 內設定，不增加外部入口／權限。

## 後續可執行的遷移順序（尚未實作）

1. **已讀與 provider：**將已讀 caller／sendMessage callback／provider 解析為共用契約，對四樣本用同一查詢規則定位，不讀 versionName 選類名。特別加入 provider 同型多欄位、資料流改變及解析依賴晚完成案例。
2. **防回收與標記：**把 handler、enum、Success 及 pipeline 綁為一組角色，驗證 revision 與 reqSeq、自己的跨設備回收與後續同步，再接 timestamp holder。無法證明行為的版本仍停用此能力。
3. **原生選單／XML：**先處理非混淆 Fragment 與資源關係，保留原生 row／callback 契約。以實際 renderer 路徑證據決定 XML 是否仍需要。
4. **Compose：**先自動辨識 model／renderer／theme 角色，保留明確結構策略；只有同參數角色／mask／theme／flow 契約成立才沿用。真正 Compose ABI 變更仍需新的適配策略。

每階段完成條件：四樣本規則一致、額外未見樣本交叉驗證；零候選、多候選、同簽章異語意、欄位重排、code split、損壞快取、升降版及初始化失敗拒絕案例；最後由使用者在裝置及對方端驗收。不能為了宣稱免適配而取消拒絕條件。

## 官方依據與選型

本次重新查閱官方 [DexKit 2.3.0 發布](https://github.com/LuckyPray/DexKit/releases/tag/2.3.0)、[組合搜尋範例](https://luckypray.org/DexKit/en/guide/example.html)、[搜尋條件參考](https://luckypray.org/DexKit/en/guide/structural-zoom-table)、[效能說明](https://luckypray.org/DexKit/en/guide/performance-optimization.html)及 [CacheBridge 指引](https://luckypray.org/DexKit/en/guide/cache-bridge)。沿用已整合的 2.3.0，不為此次 LINE 更新更換框架版本。

官方範例支持結合字串、型別、繼承及呼叫條件；效能文件建議先縮小類別再查方法。官方 CacheBridge 仍標記 experimental，單次查詢可直接使用 DexKitBridge；因此此階段沿用既有一次性 bridge 與小型自有快取。這些文件支持工具能力，不能證明 LINE 特定角色或回收／已讀語意；表中的角色規則是本專案依原版樣本得出的工程判斷。

## 重現與驗證界線

- 完整建置及回歸：`gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :verification:verifyAllHosts -PpythonExecutable=<Python路徑>`。需本機既有 Android／JDK／Gradle 與原版樣本；簽章使用既有本機設定，不公開金鑰。
- 來源與資源：`scripts/verify_host_sources.py`、`scripts/verify_home_resources.py`；APK 包裝檢查 `scripts/verify_artifacts.py`。
- 比較工具：`:verification:compareHostUpdate`；可傳 `-PpreviousHostApk=... -PnewHostApk=... -PhostSymbolTargets=...`，第三項支援名稱清單或 `HostSymbols.kt`。只輸出候選，不修改程式。
- 詳細結果、APK 位置及未驗收範圍見 [0.5.3 驗證紀錄](../verification/V0_5_3.md)。新版已通過離線契約，不代表 Android 的 DexKit native 查詢、LSPosed 掛接、實際 UI、對方端讀點或後續同步已驗收。

追蹤沿用原父 `6hrwPGqRw6Mh2Q7p`，適配 `6hxhf4cXGfFMVWhG`，研究 `6j37M7rcXp3gqFcp`，驗證 `6j37M7qwfrpF8Wvp`。原獨立人工 `6hv7w65vqHxV9P6p` 保持未完成，僅使用者親自勾選。
