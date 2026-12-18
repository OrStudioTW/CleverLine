# LINE 跨版本掛點與 Yuki Hook 評估

2026-12-10（Asia/Taipei）。以既有 LINE 原版樣本、CleverLine 工作樹與驗證紀錄為材料。實機曾有使用證據的功能優先，其中 LINE Labs 入口適合作為框架對照。聊天功能沿用既有離線契約作為回歸基準，實機證據按功能與版本記錄。會員權益實驗、回收內容跨重啟保存未列入第一輪。

## 五版掛點差異

以同一能力、同一角色鍵、同一成員種類配對，比較完整 DEX 描述符（包含宣告類別、成員名與型別簽章）。分母是兩版共有的角色數。同一個成員可能服務不同能力，因此表格按角色計數。描述符變動可能出自改名、簽章改變或換類別，需再看角色契約及呼叫關係。

| LINE 原版樣本比較 | 類別描述符變動 | 方法描述符變動 | 欄位描述符變動 | 契約差異 |
| --- | ---: | ---: | ---: | --- |
| 26.7.0 → 26.17.0 | 32/35 | 32/34 | 37/38 | 直接 manager 改為 provider；Compose row、著色與長按選單切換至另一組已知結構；新版有 LYP renderer |
| 26.17.0 → 26.17.1 | 0/39 | 0/40 | 0/43 | 比對角色一致，但官方來源的 manifest、14 個 DEX 與 `resources.arsc` 內容有變化 |
| 26.17.1 → 26.18.2 | 34/39 | 38/40 | 41/43 | 九項定位輸出保留相同角色集合；包含 provider 欄位與 Compose flow 觀察入口的變動 |
| 26.18.2 → 26.19.2 | 36/39 | 38/40 | 42/43 | 九項角色集合維持；Compose 外層圖示方法的實參順序改變，內層 row 仍使用既有策略 |

來源為 `work/semantic-results/line-*/` 的 `BindingCodec` 輸出。按每行 `T`、`M`、`F` 類型與角色鍵比較，忽略檔頭與策略旗標。另見 [26.17.1 來源與驗證](../verification/V0_5_2.md)、[26.18.2 適配](../verification/V0_5_3.md)、[26.19.2 首次測試](CROSS_VERSION_RELIABILITY_20261208.md)。

### 首頁資源

使用 `scripts/verify_home_resources.py` 與 SDK Build Tools 36.0.0 的 `aapt2` 重跑五份 base APK。每版都含 `HomeRules` 的 21 個原生資源名稱，共 105 項通過。26.17.0 → 26.17.1 的 21 個資源 ID 一致，表中其餘三次轉換均有 21 個 ID 改變。保留名稱與 View 關係的判定，ID 隨當版解析。逐版輸出在 `work/cross-version-home-20261210/`，實際首頁使用路徑仍需畫面證據。

### 功能掛點

| 功能／掛點 | 五版中可沿用的方式 |
| --- | --- |
| LINE Labs、首頁清理 | 沿用非混淆的生命週期入口、當版資源名稱與 View 關係。資源數值由當版查詢；另驗證實際出現的原生畫面。LYP renderer 是獨立角色，26.7.0 樣本缺少時只關閉該能力。 |
| 避免顯示已讀、回覆後已讀／保留未讀 | 已讀傳輸方法依序為 `q1`、`W0`、`W0`、`X0`、`L0`，五份樣本保留同一 RPC 角色。以業務標記、呼叫鏈及參數用途定位。回覆走向需辨識直接 manager 與 provider，再核對成功回呼及會話識別。 |
| 防回收與時間標記 | 防回收核對事件註冊、處理器及成員資料來源。時間標記從當版 timestamp 資源追到實際 bind 流程及會話／訊息識別。兩項契約分開驗證。 |
| 聊天室選單、XML 列表 | 追查原生 Fragment 到 adapter、item／holder 與資源關係。列表同時檢查完整與 payload bind，並在實機確認宿主正在走 XML 或 Compose。 |
| Compose 圖示與長按選單 | 以未讀數 trailing renderer 的直接呼叫定位圖示方法，按型別辨識 mask、Modifier、Composer、文字和 List。長按選單另驗證 action、dismiss 與標籤呼叫。外層圖示參數位置和內層 row ABI 分開推導。 |

**有效的留樣案例是 26.19.2 首次執行。** 用調整前的規則，九項有八項通過，Compose 圖示拒絕。26.18.2 的排列為 `mask, modifier, composer, text, icons`，26.19.2 為 `mask, text, icons, modifier, composer`。辨識同樣五種型別後，定位器與 Hook 消費端共用參數角色映射，兩版便可共用一條規則。26.19.2 現已參與規則開發，後續使用它驗證屬回歸。

### 離線掛點回歸

以 Android Studio JBR 和既有 Gradle 工作執行 `:verification:verifySemanticResolvers`。五份 base APK 共 44 項契約通過，26.7.0 的 LYP renderer 預期缺失。按需查找合計再核對 595 個角色成員。這是桌面 DEX 解析與查找證據，Android 上的 DexKit native 搜尋、ClassLoader 與實際掛接仍需實機確認。紀錄為 `work/cross-version-hook-20261210.log`。

### 混淆改名回歸

`:verification:verifySemanticMutation` 對 26.18.2 與 26.19.2 分別比較原版與合成改名版本。兩版各有九項能力的類別、方法和欄位角色完全一致。Gradle 回報 36 項通過，含兩版的 18 項原始基線和 18 項改名結果。合成測試涵蓋已定義的改名方式，真正的流程或 ABI 變更須用新 APK 驗證。

## 實機證據

| 證據 | 可支持的結論 |
| --- | --- |
| LINE Labs 與設定畫面 | 早期使用者截圖已顯示深色 Labs 與設定頁原生返回；26.19.2 冷啟動也看見設定列。適合作為框架對照的第一個入口。見 [0.2.1](../verification/V0_2_1.md)、[0.2.2](../verification/V0_2_2.md)、[0.6.9](../verification/V0_6_9.md)。 |
| CleverLine 0.4.3 聊天列表圖示 | 使用者截圖已顯示兩枚圖示。以此為畫面行為證據，後續應針對各版實際走的 renderer 重驗。見 [0.4.4 回顧](../verification/V0_4_4.md)。 |
| 早期避免已讀與防回收 | `work/tracking.json` 的 `phase6.userEvidence` 記錄 2026-11-01 使用者回報兩項看似正常，未指定逐版結果。可優先研究角色穩定度，並補測對方端與跨裝置行為。 |
| LINE 26.18.2／CleverLine 0.6.6 | 使用者於 2026-12-01 回報手動驗證成功，紀錄未附逐功能結果。適合當作回歸的實機基準；對方端已讀及跨設備回收仍須逐項記錄。見 [0.6.6 驗證](../verification/V0_6_6.md)。 |
| LINE 26.19.2 的實機冷啟動紀錄 | LINE Labs 設定列曾出現，三次啟動都能完成 `read` 定位，當次記錄其餘角色未就緒。這個版本已知的實機問題包含首次搜尋耗時，單看描述符無法判斷。見 [0.6.9 驗證](../verification/V0_6_9.md)。 |
| 26.7.0、26.17.0、26.17.1 的原版 APK 與各期驗證產物 | 作為結構及角色回歸樣本。舊版報告的設備觀察與人工驗收範圍各自適用，五版定位矩陣只表示離線。 |

## Yuki Hook 會減少哪一部分工作

HighCapable 在 2026-10-20 將 YukiHookAPI 改名為 Yuki Hook 並發布 1.5.0。研究採 2026-11-20 的 1.5.1 官方資料。作者描述的跨底座能力，是同一套 Hook 寫法可以搭配 Xposed 82 或 libxposed 101+，並由編譯器產生入口設定。這項能力對 CleverLine 的價值在於整理入口、攔截器、日誌及註冊管理。既有模組已使用 modern libxposed API 102，評估時採 `yukihook-runtime-libxposed` 並維持 min/target API 102。見 [官方快速入門](https://highcapable.github.io/YukiHook/en/guide/quick-start.html)、[版本紀錄](https://highcapable.github.io/YukiHook/en/about/changelog.html)、[libxposed 底座](https://highcapable.github.io/YukiHook/en/library/yukihook-runtime-libxposed.html)。

KavaRef 可對已確定的類別依型別、參數等條件篩選反射成員。它適合減少反射樣板程式，同形候選仍要驗證唯一性。舊 YukiHookAPI 曾提供模糊查找，1.5.0 已移除原有反射 API，採用時應依 1.5.x 文件評估。LINE 的業務字串、指令呼叫與資料流仍由現有 `DexKit`、`dexlib2`、`:resolver` 提供證據。Yuki Hook 可接收已定位的 `Method`。26.19.2 的參數重排、Compose mask 的角色，以及 APK 冷掃描成本，仍由定位規則、Hook 消費端與掃描路徑各自處理。見 [Yuki Hook 版本紀錄](https://highcapable.github.io/YukiHook/en/about/changelog.html)、[KavaRef 遷移文件](https://highcapable.github.io/KavaRef/en/config/migration)、[DexKit 官方原理](https://luckypray.org/DexKit/en/guide/home)、[Yuki Hook 接入 libxposed](https://highcapable.github.io/YukiHook/en/config/migration/libxposed-api.html)、[CleverLine 定位架構](../architecture/SEMANTIC_RESOLVERS.md)。

可以用單一 **LINE Labs 原生設定列** 做對照原型，固定宿主版本、設定來源與畫面行為，只切換 libxposed 原生掛接與 Yuki Hook 掛接。驗證同一個宿主 ClassLoader、主程序與初始化時機、入口只出現一次、設定重啟後保留、註冊失敗可撤銷，以及原生方法的呼叫次數、結果和例外行為。現有 `Hooks` 還維護 arguments、before/after 與註冊交易；後續若擴大替換，需透過既有測試核對這些語意，再試會話功能。Yuki Hook 1.5.1 對宿主內寫入模組 SharedPreferences 有不同限制，原型應沿用 CleverLine 的宿主私有設定路徑，另檢查編譯產生的入口與模組資源載入。見 [版本紀錄](https://highcapable.github.io/YukiHook/en/about/changelog.html)。

最接近現有實作的是 Yuki Hook 的鏈式 `intercept`。以 `proceed(args)` 傳下調整後的參數，並用 `Handle.remove()` 對應掛接失敗時的撤銷。專案現有 `dispatch` 負責隔離 before/after 例外、傳遞原方法結果或例外，宜作為對照基準。見 [Yuki Hook 掛接與撤銷](https://highcapable.github.io/YukiHook/en/library/yukihook-core/hook-usage.html)。

## 更新後如何減少人工適配

1. **先凍結規則，再加入下一份未見 LINE 樣本。** 核對官方簽署者、base 及 splits、資源與來源識別。若有 DEX split，納入完整程式碼來源後才計入通過。跑同一套驗證器，逐能力輸出角色、候選、參數映射及拒絕原因。
2. **由差異判斷應修改的位置。** 描述符變動但契約吻合，手改名稱數為零。若同一角色的參數重排，修改共用的角色解析與讀寫映射；若新流程導致契約缺失或出現歧義，只研究相應能力。使用明確的不可用狀態區分確認缺失、候選歧義與暫時的載入／資源問題。
3. **把免手改與免重打包分開衡量。** 精確來源的預載描述可從離線結果生成，能省下手填但仍需封裝。相同 CleverLine APK 要在 LINE 更新後繼續使用，須由裝置即時解析未知來源；記錄每能力的耗時、Java/native 峰值、掛接及第一次可用時間。保留已讀傳輸就緒前的狀態與時間證據。
4. **以實際畫面及可控的測試聊天確認。** 優先重驗 Labs、首頁、列表及長按選單。聊天室功能另外核對信號是否觸發、作用是否局限於目標聊天室，以及對方端與跨裝置同步結果。Yuki Hook 對照以註冊複雜度、首次可用時間及實機一致性決定採用範圍。

## 交付範圍

本輪產物為研究文件及 `work/` 內的離線驗證紀錄。Yuki Hook 屬官方文件及現有程式碼對照，原型、安裝與實機驗收留待後續。Todoist 待同步：目前本機 CleverLine project ID `db733538-ea94-4812-b593-92b4fa0762e3` 位於側邊欄通用 `Projects`，尚無可依規範路由的分類。
