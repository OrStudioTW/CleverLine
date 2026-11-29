# 聊天列表狀態圖示：0.4.3-alpha

2026-11-05，固定原版 LINE26.17.0/261700167、26.7.0/260700162。聊天列表原生未讀數量右側新增兩枚狀態圖示，依序表示「避免顯示已讀」「避免回收訊息」。總開關、逐聊天設定與對應 hook 均生效時沿用原生綠色底；否則使用 LINE `quaternaryNeutralFill` 灰色。兩枚圖示只顯示狀態，不變成新的切換入口。沒有未讀時也可看到狀態。

| 原版契約 | 26.17.0 | 26.7.0 |
| --- | --- | --- |
| 主頁 adapter | `ChatListPageFragment.r:s32.b` | `ChatListPageFragment.r:gn1.b` |
| 實際掛接 | `s32.b.onBindViewHolder(RecyclerView$e0,int)`及三參數List版本 | `gn1.b.onBindViewHolder(RecyclerView$e0,int)`及三參數List版本 |
| 原生共用 bind（僅研究，不再掛接） | `a52.b$a.a(u32.j,RecyclerView$e0,boolean,s32.w)` | `no1.b$a.a(in1.j,RecyclerView$e0,boolean,gn1.x)` |
| 具體 holder | `a52.b` | `no1.b` |
| common model | `u32.j.f():u32.i` | `in1.j.f():in1.i` |
| 聊天室／原生未讀 | `u32.i.a:String`／`k:int` | `in1.i.a:String`／`k:int` |
| 原生 counter binder | `c52.j.c(u32.j,q52.a)` | `po1.f.c(in1.j,dp1.a)` |

兩版共同使用 holder base `RecyclerView$e0.a:View` 與 `chatlist_date_alert.xml`。只掛接原生 ChatListPageFragment 使用的確切 adapter，處理其對應 holder；不再要求列的 Context 一定可解包為 MainActivity。無效聊天室只隱藏自有圖示，不推測姓名或從訊息文字取 ID。

0.4.1 以 `androidx.recyclerview.widget.x.m(int):Object` 在原生綁定之前捕捉位置對應的 item，遇到 `u32.n`／`in1.n` 時由 `a` 取出實際聊天 model；原生完整／局部綁定完成後再插入。巢狀完整綁定重複觸發時以同一 root 的 Row 記錄維持單份圖示。這使掛接入口與主頁 adapter 的實際更新一致，並避開共用靜態輔助方法被內聯時可能繞過 hook 的情況。

原生 `unread_alert_container` 為 FrameLayout，`unread_message_count` 是其直接子 TextView；數量仍由原生 binder 寫入。保留外層 ID 與 ConstraintLayout 約束，將原本相互切換的數量／NEW／傳送失敗內容放入內層 FrameLayout，再與兩枚圖示水平排列。原生文字 Barrier 仍追蹤同一外層容器寬度。圖示使用 `chat_tab_ui_header_plusmenu_mark_read` 與 `chat_ui_context_unsend`，複製原生未讀背景，沿用計數文字色；不修改原生數量或截短數字。

在原生綁定之後更新對應聊天室；偏好變更後在主執行緒刷新已綁定列。View 以 WeakHashMap／弱參考保存，偏好監聽器隨程序保留，避免引用列所屬 Activity；捲動重用後改用當次 model 的 ID。每枚圖示提供中文已開／關 contentDescription。

`scripts/VerifyChatReadStateDex.java` 直接核對兩個完整原 APK 的 bind／model／未讀 setter；0.4.1 額外核對主頁實際 adapter 欄位、完整／局部更新、位置 getter、選取包裝與原生 bind 呼叫鏈。`scripts/verify_artifacts.py` 核對最終模組、兩版資源名稱、未讀容器／直接子關係／尺寸及 Barrier。這些檢查不會執行 Android 排版；實際對齊、大字／窄螢幕、日夜主題、長數字、捲動與聊天切換仍需人工驗收。

2026-11-06使用者回報0.4.0圖示未顯示，提供26.7.0日誌。日誌可證實hook已註冊，但舊版沒有收到bind／插入／排版的分段記錄，也沒有例外，不能唯一判定是輔助方法未經hook或Context條件排除。0.4.1處理這兩處脆弱條件，補上每程序每階段一次的固定診斷：`adapter bind observed`、`privacy badges attached`、`privacy badges laid out`，另有無效聊天識別／原生結構不符分支。不記錄聊天ID、名稱、訊息、數量或畫面內容。註冊、插入與排版日誌皆不能單獨取代畫面驗收。

## 0.4.2補齊Compose列表

第二份 `LSPosed_20261106_004533.zip` 確認新程序載入0.4.1、MainActivity進入與返回，但沒有任何 `adapter bind observed`。原版另有 `ChatTabComposeFragment`，26.7透過 `dv0.n1` 建立Compose聊天頁，使用 `sv0` 聊天列資料與尾端渲染器；26.17的對應尾端模型位於 `p71`。前兩版只處理傳統XML列表，缺少這條獨立路徑。日誌未直接記錄Compose類別執行，仍須新版裝置證據確認實際掛接。

| 用途 | 26.17 | 26.7 |
| --- | --- | --- |
| common資料 | `p71.i.a:String`聊天室、`i:Integer`未讀 | `sv0.i.a:String`聊天室、`i:Integer`未讀 |
| 尾端入口 | `p71.j1.b(p71.i,b4.m,Set,ev8.a,j3.q,int,int)` | `sv0.k1.b(sv0.i,androidx.compose.ui.e,Set,lj8.a,z2.k,int,int)` |
| 日期／圖示清單 | `p71.j1.a(int,b4.m,j3.q,String,List)` | `sv0.k1.a(int,androidx.compose.ui.e,String,List,z2.k)` |
| 個別標籤renderer | `p71.j1.c(p71.d,b4.m,j3.q,int)` | `sv0.k1.c(sv0.d,androidx.compose.ui.e,z2.k,int)` |
| 原生標籤model | `p71.d` | `sv0.d` |
| StateFlow建立／觀察 | `ly8.d3.a`／`ap4.c.c` | `pm8.h3.a`／`z2.o3.b` |
| 主題palette | `j3.b1.K(ra2.r.a)` → `p92.a.a(int)` | `z2.l.i(au1.v.a)` → `ys1.a.a(int)` |

新增 `ComposePrivacyBadges` 在原生尾端入口擷取確切聊天室，對日期／圖示清單參數建立副本，保留所有原生未讀／失敗／新聊天室model，再追加兩個原生尾端model。原生renderer負責24dp標籤、14dp圖示、間距與水平排版；不覆寫未讀數，也不使用浮動遮罩。顏色來自目前Compose主題的 `primaryFill`／`quaternaryNeutralFill`；只對自有標籤的原生Image設定白色濾鏡與中文開關狀態描述，其他圖示保持原流程。26.7在API28無BlendModeColorFilter時保留圖示原色，API29+使用白色濾鏡。

`ComposeBadgeList` 保存此次渲染的聊天室及不可變參數副本，讓子組合獨立restart仍辨識正確聊天室；追加前只移除自有四種固定tag，不變更任何原生model，不因重繪重複追加。ThreadLocal在退出與例外時恢復，避免套到其他列／其他圖片。

偏好監聽器推進StateFlow版本；在原生組合範圍觀察，並更新對應changed mask，讓原生尾端重建清單。兩版參數順序不同，已按完整原DEX核對，沒有依賴JADX別名猜測。傳統XML路徑保留，兩條路徑各自驗證與記錄。

新增固定、每程序一次的 `Compose chat privacy badge hooks installed`、`Compose chat badges: trailing renderer observed` 與 `native status models appended`。這些不包含聊天室識別或內容，並且不能取代圖示實際可見的人工確認。兩版完整原APK檢查增至160項；新增4項清單政策單元測試，Android Compose執行與畫面驗收仍待使用者。

## 0.4.3修正圖示主題鍵的非空契約

使用者提供01:10:58的崩潰堆疊與 `LSPosed_20261106_011122.zip`，確認26.7的Compose入口與model追加已執行。崩潰位於 `theme.i.g` → `sv0.k1.c`：0.4.2建構 `Pair(iconId, null)`，原生renderer將Pair第二值當成Set傳入主題查找，而 `theme.i.g` 第一個指令便呼叫這個Set的 `getClass()`。Kotlin Pair可容納null，並不代表下游允許null；先前只檢查容器與簽名不足以發現此語意限制。

`ComposeBadgeFactory` 現在統一建構 `Pair(iconId, Set.of())`。空集合表示沒有圖示主題覆寫；26.7原生 `np5.e.b(Map,Set)` 對size0回傳null，預設／自訂主題provider因此沒有Drawable覆寫，原生renderer沿用圖示資源fallback。其他原生count、arrow及有明確null guard的選用欄位不改動。沒有修改訊息或清除設定。

新增3項factory回歸：重現舊Pair可建立但下游nonnull前置條件失敗；實際factory產物的巢狀Set非null且可進fallback；兩種功能／開關／背景狀態使用相同安全契約。測試使用反射建構替身payload並重現已核對的原生前置條件，不宣稱執行Android Compose。原版DEX驗證增至168項，包含兩版renderer消費Pair第二值及主題函式第一個指令解參考Set的證據。

## 0.4.4標籤間距

使用者的新截圖確認0.4.3兩枚圖示已出現，但原生Compose外層Row預設使用Start，三枚圓形標籤彼此貼齊。0.4.4把含自有標籤的外層Row改用原生SpacedAligned(4dp,relative=true)，數量、原生標籤model、圓形背景及內層圖示尺寸均保留；XML路徑沿用既有4dp marginStart。

| 契約 | 26.17 | 26.7 |
| --- | --- | --- |
| 外層Row | `p71.j1.d(List,b4.m,j3.q,int)` | `sv0.k1.d(int,androidx.compose.ui.e,List,z2.k)` |
| 原生Start | `c2.i.a:c2.i$l` | `a2.b.a:a2.b$k` |
| SpacedAligned建構 | `c2.i$j(float,boolean,c2.i$k)` | `a2.b$j(float,boolean,lj8.p)` |
| Row測量工廠 | `c2.v3.a(c2.i$e,b4.b$c,j3.q,int)` | `a2.t1.a(a2.b$e,m3.d$c,z2.k,int)` |

ThreadLocal作用域只在清單為ComposeBadgeList時開啟；測量工廠再比對Start單例。個別標籤內層Row使用Center，沒有套用額外間距。進出作用域均還原前值；native relative排列負責RTL。新增26項原APK契約，確認建構資料、介面、間距getter與實際消費路徑；不把靜態檢查擴大成實機大字／RTL驗收。
