# LINE26.17.0：LYP首頁推薦的UI境界

2026-10-31，Asia/Taipei。此報告針對LINE26.17.0／261700167原版APK。結論以DEX與特定類別反編譯支持；未在裝置執行本輪hook。

## 參考模組與本次選擇

PrivateLEIN的RemoveGcsLypRecommend會開啟gcs.db、刪除gcs_page_module_metadata中module_id包含lyp-rec_home-tab-lyp-recommendation的資料，再攔截metadata保存與SQLiteStatement.execute*。資料被移除後，關閉選項不等於能立刻從記憶體恢復原資料。因此CleverLine採呈現境界，不照搬刪除或SQL攔截。

此功能只隱藏首頁推薦，不修改會員資格、購買判定、訂閱管理或推薦的伺服器資料。

## 原版資料與呈現路徑

1. pg2.b解析payload，形成eh2.z0及eh2.a1$n0（HomeTabLypRecommendation）。模組資料封裝於fg2.e等物件，dj2.h的PageData包含清單。
2. bj2.s2等呈現流程選擇ri2.i的具體工廠。
3. 此payload的具名工廠為com.linecorp.line.home.ui.impl.lyprecommendation.b。
4. 其方法a(String,eh2.a1,bj2.s,j3.q)回傳ri2.g。原方法會從ViewModel收集推薦清單，執行Composer群組操作，並根據清單為null／空／非空回傳不同呈現物件。

## 原生空呈現物件

ri2.g的原始DEX欄位為：

| 原DEX名稱 | 類型／內容 | 注意 |
| --- | --- | --- |
| d | static ri2.g，三個內容欄位為null | 原生尚無資料的分支 |
| e | static ri2.g，c為原生空項目callback | 原生清單為空的分支 |
| a | ri2.o | 呈現描述 |
| b | ev8.a | 回呼 |
| c | ev8.l | 清單項目產出回呼 |

JADX為避免顯示名稱衝突，把e顯示成f316867e、d顯示成f316866d；這些別名不能直接作為執行時反射名稱。本次直接核對原DEX並使用e。na6.g(1)所代表的原生空callback不產出清單項目，bj2.s2可消費這個合法模型。回傳null會違反此回傳模型契約，未採用。

## CleverLine實作

LypCleaner只為已核對的26.17.0／261700167註冊此profile；正式LINE簽章先由LineIdentity核對。另檢查工廠方法的精確參數／回傳型別、空模型欄位形狀，以及狀態觀察API。其他版本或結構失配時記錄診斷並略過LYP路徑，原生資源功能仍可獨立運作。

hook在afterHookedMethod運作，讓原方法的Composer操作先完整執行，且只有moduleId精確等於lyp-rec_home-tab-lyp-recommendation、原回傳型別正確時，才依開關替換成原生e。並未宣稱「任何before hook一定崩潰」；本次選擇保留既有群組操作及型別契約，減少改動範圍。

僅讀SharedPreferences不會令Compose自動重組。本次另建立僅屬CleverLine的原生StateFlow，用LINE原有ap4.c.c(ly8.b3,j3.q,int)收集狀態，在開／關兩種狀態都保留觀察。HomeCleaner.refresh在設定儲存後更新此flow，要求呈現重新評估；不改ViewModel原資料或任何資料庫。實際重組、關閉後恢復與Composer穩定性仍待裝置驗收。

原版契約包括ly8.d3.a(Object):ly8.c3、ly8.c3.setValue(Object)、ap4.c.c與j3.l2繼承的getValue。驗證器包含父類／介面的查找，避免誤認「未在本類宣告」就是不存在。與本輪其他原/參考DEX證據共26斷言通過。

## 已確認與尚待確認

- 已確認：指定版本中的類別／參數／回傳模型／原DEX欄位、原生空清單分支，以及反應式狀態觀察的靜態契約。
- 已實作但未實機驗證：設定改變後的重組、即時隱藏／還原、重入與原推薦清單狀態保留、組合開關及不同主題。
- 範圍：僅此首頁GCS推薦renderer。是否出現在所有Home26／HomeGcs地區配置，需實際路徑確認，不由類別存在推定全覆蓋。
- 不包含：相簿備份促銷、聊天室彈窗、設定會員專區與其他LYP頁面。
- 相容：未聲稱未來混淆版本仍可用；需要新的樣本與profile核對。遇到失配不猜欄位或回傳未知物件。

本地證據：work/analysis/lyp-worker/中的原版類別索引與反編譯；work/analysis/lyp-runtime-contract-dex.txt保留ri2.g、ly8.c3、ly8.d3、ap4.c原DEX；scripts/VerifyHomeDex.java可重跑必要契約。完整APK與反編譯不納入來源交付。
