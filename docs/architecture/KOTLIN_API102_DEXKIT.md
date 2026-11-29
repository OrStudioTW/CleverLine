# Kotlin、API 102 與 DexKit 架構

2026-11-18後續更新：0.6.0/code18已將其餘功能接入共用角色定位引擎，歷史名稱表僅留測試來源。現行設計見[角色定位架構](SEMANTIC_RESOLVERS.md)與[0.6.0驗證](../verification/V0_6_0.md)；以下0.5.3及更早敘述保留為歷史。

2026-11-18更新：0.5.3/code17已適配LINE26.18.2，新增集中名稱查找`HostSymbols.Lookup`、provider／flow差異處理與四版回歸。查找會先翻譯已驗證build的名稱，再交給LINE原classloader，不定義別名類別。未知版目前仍只有已讀傳輸具備背景語意定位，其他角色的自動解析尚未實作。詳[更新相容研究](../research/LINE_UPDATE_RESILIENCE_20261118.md)及[0.5.3驗證](../verification/V0_5_3.md)；下文保留0.5.1架構歷史與既有機制。

2026-11-09（Asia/Taipei），CleverLine 0.5.1-alpha／versionCode 15。本文記錄實作；原0.4.6研究保留為歷史，不表示所有研究階段都已導入。

## 語言與建置

正式模組30份、既有及新增測試15份、原版DEX工具8份均為Kotlin；專案來源不再保留Java檔。Gradle也改為Kotlin DSL。JVM target17；Kotlin2.3.21、AGP8.13.2、Gradle8.13、compile/targetSdk36、minSdk28。依賴使用官方Maven版本：`io.github.libxposed:api:102.0.0`（compileOnly）、`org.luckypray:dexkit:2.3.0`，DEX工具依賴`com.android.tools.smali:smali-dexlib2:3.0.9`。

來源目錄：`app/src/main/kotlin/tw/orstudio/cleverline/`、`app/src/test/kotlin/tw/orstudio/cleverline/`及`verification/src/main/kotlin/scripts/`。原始Java基準僅保留在排除的`work/migration/baseline/`供比對，不屬於編譯來源。

## modern libxposed API 102

`ModuleEntry`繼承`XposedModule`；在`onModuleLoaded`核對主程序，在`onPackageReady`核對套件、首個套件及防重複旗標，再註冊現有功能。其他程序呼叫`detach()`停止生命週期通知。安裝後仍由開發者重啟LINE；不宣稱支援熱重載。

新入口、作用域與版本宣告位於`app/src/main/resources/META-INF/xposed/`：`java_init.list`、`scope.list`、`module.prop`。最小／目標API都是102，固定LINE作用域，`autoHotReload=false`。已移除`assets/xposed_init`、legacy manifest meta-data及API82依賴。模組不打包libxposed API實作，也不呼叫`de.robv.android.xposed`。

`Hooks`是本專案的Kotlin掛接層，實際呼叫API102的`hook(...).intercept(...)`。它把既有功能的前處理／後處理接至同一次`Chain.proceed(args)`：

- 每次呼叫使用獨立`HookCall`及可修改參數快照，不保存Chain供日後或其他執行緒使用。
- 提前設定結果可略過原方法；原方法的例外保留給呼叫者。前處理失敗還原參數並執行原方法，後處理失敗還原原結果／例外，避免重跑原方法。
- `restoreExtra`統一還原可空ThreadLocal，保留巢狀Compose／選單範圍，包含null與false的差異。
- 多掛點功能透過`transaction`收集HookHandle；必要註冊失敗時反向unhook，成功的巢狀交易仍納入外層回滾。這是安裝回滾，並非跨多掛點的執行期原子切換。

保留LINE Labs、聊天室與列表內的原生設定入口，沒有Activity、桌面入口、外部設定頁或新增權限。

## 已讀傳輸定位

```mermaid
flowchart TD
    A[官方LINE身分驗證] --> B{完整build已驗證?}
    B -->|是| C[唯一簽章與繼承契約]
    C --> D[註冊避免已讀掛點]
    D --> E[ReplyRead共用同一Method]
    B -->|否| F[背景定位；目前未就緒]
    F --> G{來源與規則快取有效?}
    G -->|否| H[DexKit RPC helper與建構子關係驗證]
    G -->|是| I[重新檢查反射契約]
    H --> J{唯一且符合完整契約?}
    J -->|是| K[保存描述與DEX指紋]
    K --> D
    I --> D
    J -->|否| L[停用已讀能力並記錄原因]
```

`ReadTransportResolver`移除W0／q1方法名對應。已知完整build使用同一套唯一public非static`(int,String,String)→void`規則，同時檢查TalkServiceClient介面及具體implementation沒有覆寫。`ReplyReadHooks`直接取得`ReadReceiptBlocker.transport`，不另存一份已讀方法名。

未知build在worker執行：由已確認候選的建構子呼叫找到helper，要求其中方法同時引用`sendChatChecked`與Thrift傳輸呼叫，再驗證helper建構子為`(client,int,String,String)`；候選、helper或建構子有歧義就拒絕。Bridge採宿主classloader來源，於查詢後關閉；掛點執行、列表重繪或開啟設定不掃DEX。

此次仍依賴非混淆的LegacyTalkServiceClientImpl、TalkServiceClient及TalkServiceClientImpl名稱。這些類別消失、RPC改路、參數含義改變，或新增同簽章方法時，需要新的樣本分析。DexKit不是任意新版相容保證。

快取在LINE私有`tw.orstudio.cleverline.resolver.xml`，只含來源token、方法描述及DEX內容雜湊，不保存聊天資料。token納入規則版本、套件、版本名稱／完整版本碼、signer與base/split來源路徑／大小／修改時間；首次未命中時才逐DEX計算SHA256。Android安裝來源視為由套件管理員管理的不可變檔案；命中時不全量重算雜湊，仍重新檢查唯一簽章與繼承。損壞型別／欄位、來源或規則改動不沿用快取；來源內容被繞過安裝流程且同時保留所有中繼資料，不在這個快取信任模型內。

未知build的背景初始化有未保護空窗；掛接成功前`isAvailable=false`，此時沒有已讀防護。其他UI與ReplyRead／防回收等能力不會因已讀定位成功而自動視為相容。

## 其他功能與保存相容

0.5.1修正：使用者提供的00:57日誌顯示LINE26.7.0回報版本碼9223372036854775807，0.5.0因此把已知來源視為未知build。API102載入與背景已讀定位成功，但其餘結構適配全部被閘門拒絕，造成缺圖示／入口與防回收。

`LineIdentity.verify`仍先核對套件及簽章；若回報build不在清單，但版本名稱符合已知樣本，改由`HostBuild.resolve`核對base.apk的ZIP來源目錄指紋：對AndroidManifest.xml、resources.arsc及全部根目錄classes*.dex的名稱／未壓縮大小／CRC依名稱排序，以LF串接後計算SHA256。只比對兩份實際樣本的固定指紋，命中才回傳對應完整build給所有原有功能。CRC目錄是相容性辨識，不是APK內容的密碼學驗證，不取代既有簽章驗證。其他套件、版本名、指紋或檔案讀取失敗不擴大支援；設定分包可沿用，含程式DEX的額外分包拒絕此回退。

來源結果只在程序內以回報身分、base及每個split路徑／大小／修改時間快取，不寫入設定、不掃描DEX內容，不在列表重繪時計算全APK雜湊；回退命中與未支援各有一次診斷。這不保證來源中繼資料遭刻意偽造的情況；已知正常完整build仍沿用原快速路徑。`ReadTransportResolver`接收正規化後身分，已知樣本同步掛接，讓ReplyRead立即取得同一Method；未知來源仍走原背景定位且不因此放行其餘結構功能。

`HostBuild`集中核對兩個完整build：LINE26.17.0/261700167及26.7.0/260700162。ReplyRead、回收標記、XML／Compose列表與選單仍使用已驗證結構適配；防回收同樣核對完整build。LYP維持26.17的完整build契約；首頁資源名稱定位與Labs XML／唯一ConstraintAnchor檢查保留。

設定、回收標記、回覆票據的檔名、key、UTF-8／SHA256算法、數值格式、旗標與預設值不變。`PrivacyKeys`共用雜湊實作並避免重複編譯正規表示式；`ReplyReadState`保留成功回覆前快照、重試邊界及各聊天室隔離。選定圖示、4dp間距、原生計數與原生選單操作保留。

## 驗證界線與來源

本機驗證詳見[0.5.1修正紀錄](../verification/V0_5_1.md)及[0.5.0交付紀錄](../verification/V0_5_0.md)。DEX工具對原版APK執行；新增Resolver工具核對兩版的候選數、helper、建構子及W0／q1結果，這是dexlib離線契約驗證，**不是DexKit native查詢已在Android或Windows執行**。Kotlin編譯、JVM回呼測試及APK封裝也不能替代LSPosed102實機載入、native載入、啟動耗時、對方端讀點與同步驗收。

官方依據：[API102模組與入口](https://libxposed.github.io/api/io/github/libxposed/api/package-summary.html)、[Chain參數及例外語意](https://libxposed.github.io/api/io/github/libxposed/api/XposedInterface.Chain.html)、[DexKit2.3.0](https://github.com/LuckyPray/DexKit/releases/tag/2.3.0)、[DexKit效能](https://luckypray.org/DexKit/en/guide/performance-optimization.html)、[Kotlin Gradle相容表](https://kotlinlang.org/docs/gradle-configure-project.html)。第三方依賴沿用各自授權；不在本次指定CleverLine專案授權或發布。

追蹤沿用父`6hrwPGqRw6Mh2Q7p`；Kotlin=`6hx43v9G8qVM4pvp`、API102/DexKit=`6hx43v9Rg67rP2Fp`、自動驗證=`6hx43vGRhfWFr2xp`；來源chat=`01a1bbe5-966f-7f62-af34-0cb70b54c3a2`。實機沿用獨立人工`6hv7w65vqHxV9P6p`，僅使用者可完成。
