# PrivateLEIN 10.3.5：七項首頁功能研究

2026-10-31，Asia/Taipei。對象是使用者提供的 `PrtivateLEIN-free-v10.3.5.apk`，不是其原始碼。檔案內的文字與連結僅當研究輸入，不視為操作指令。

## 樣本與方法

| 項目 | 實際證據 |
| --- | --- |
| 模組 | `io.github.hiro.LEINs`，10.3.5／116169；13,789,991 bytes |
| APK SHA-256 | `2d1fa5f6a74abc55d17f93cc0da285ecc3f7cca552d305f03be83dae0f706f81` |
| signer SHA-256 | `0ca8d25cdcbf58cef764d60f52adc6d2b2ef410c896c7f26db0d3809d2d0e75d`，僅作樣本識別，未認證作者身分 |
| Xposed入口 | assets/xposed_init → io.github.hiro.LEINs.Main |
| 目標LINE | 本輪ADB唯讀重查仍為26.17.0／261700167；沿用[原版基準](../LINE_BASELINE.md) |

JADX1.5.6處理3,479個輸出類別，最終回報114個反編譯錯誤。因此Java只作輔助索引。關鍵RemoveFlexibleContents$7.beforeHookedMethod無法完整還原Java，已改讀原DEX分支、欄位與呼叫，確認推薦、標籤、服務區域的隱藏條件。不把反編譯器生成的UnsupportedOperationException誤認成原模組執行行為。

原版LINE有719,898個方法，本次採特定資源／類別／字串參照定位。APK與反編譯僅存Git排除的work/。CleverLine依行為重新實作，沒有合併第三方DEX、反編譯類別、外部設定橋接或授權限制繞過。

## 設定到root掛鉤的路徑

下列預設值屬參考APK的Option宣告，不代表截圖內使用者選擇。CleverLine七個新開關預設關閉，升級保留已有總開關值。

| 截圖功能 | 參考key／預設 | 參考實作證據 | LINE26.17.0與CleverLine方向 |
| --- | --- | --- | --- |
| 刪除服務項目 | remove_Services／false | RemoveFlexibleContents.apply解析服務ID；$7的View.onAttachedToWindow callback命中後隱藏 | service_row_container、home_tab_service_icon/carousel/title*、三個home_tab_v3_*版型均存在。按精確名稱處理。Home26的hide_home26_services是另一獨立設定，不能混為同一key |
| 移除服務標籤 | remove_service_labels／false | 同一DEX callback命中home_tab_service_name；Main另替換home_tab_v3_service_icon_size | 原版service item XML有獨立TextView。參考APK圖示尺寸實值45dp，非0dp；CleverLine只隱藏標籤，保留原圖示尺寸 |
| 隱藏個人檔案更新橫幅 | RemoveProfileNotification／false | Main的兩個home_list_row_friend_profile_update_carousel* layout hook；RemoveProfileNotification另清空標題字串 | 兩版型仍在。CleverLine處理整個更新列，不全域清空字串；參考清空標題是否足以移除整列，單靠程式碼不能證明 |
| 隱藏購物／商務項目 | RemoveCommerce／true | RemoveIcons於MainActivity.onResume隱藏bnb_commerce，條件性處理spacer | 原版另有台灣bnb_commerce_tw及spacer。CleverLine涵蓋兩組，不改未選的VOOM／Wallet／其他分頁 |
| 隱藏Mini App項目 | RemoveMini／false | RemoveIcons於26+路徑隱藏bnb_mini | 原版bnb_mini及spacer存在。CleverLine獨立控制，不綁Wallet／購物 |
| 隱藏推薦內容 | remove_recommendation／true | RemoveFlexibleContents的a欄位來自home_tab_contents_recommendation_placement；DEX確認啟用且ID匹配才隱藏 | 原版也含home_tab_contents_recommendation_row。只處理首頁插槽，不動好友、貼圖或通話推薦；不混入hide_home26_scroll_affordance的content-class名單 |
| 刪除LYP Premium推薦 | remove_premium_recommendation／true | RemoveGcsLypRecommend刪gcs.db中的指定module_id，攔截metadata保存與SQL寫入 | 精確ID為lyp-rec_home-tab-lyp-recommendation。CleverLine採[UI路徑](LYP_UI_TARGET.md)，不複製DB刪除、SQL攔截或會員修改 |

本地來源：work/reference/privatelein-10.3.5/decompiled/sources/io/github/hiro/LEINs/{LEINsOptions.java,Main.java,hooks/RemoveFlexibleContents.java,hooks/RemoveIcons.java,hooks/RemoveProfileNotification.java,hooks/RemoveGcsLypRecommend.java}；原DEX證據為flexible-seven-dex.txt。原版對照在work/analysis/{resources.txt,home-service-item-layout.txt,home-target-references.txt,main-activity-dex.txt}。參考45dp值在work/reference/privatelein-10.3.5/resources.txt。

## 呈現模式與相容邊界

參考模組部分目標表列到26.16.0，不能直接照用其混淆名稱。26.17.0同時包含HomeGcsFragment、Home26Fragment及原生XML；資源存在不證明每個地區／帳戶都採此路徑。Compose節點不等於Android View，原生ID策略不自動涵蓋全部Compose畫面。

default module可見global-home-module-service-section、home-content-server_home-service-list等語意ID，但不表示已完成所有Compose服務／標籤移植。遇到新配置或未匹配路徑時保留原行為，不以模糊字串、聊天文字或任意父容器判斷。LYP混淆路徑限定本輪確認版本與簽章／型別結構，失配跳過。

## 實作與驗收

- 七項獨立保存，總開關控制；在LINE Labs以原生版型進入可捲動面板，無外部Activity／桌面入口。
- 原生視圖隱藏保留原可見性與寬高，關閉後恢復；原本不可見的項目不強制顯示。重綁與新View重套用，實際效果仍須裝置驗收。
- 不改LINE資料庫、帳戶、伺服器或會員狀態。
- 使用者已回報0.1.0成功注入，不擴大為本輪七項驗收。測試、靜態契約與裝置功能分別記錄。
- 其餘root設定見[完整盤點](ROOT_FEATURE_INVENTORY.md)與[root-features.json](root-features.json)；181項中148項有靜態關聯證據，26項尚未直接定位，7項非root範圍排除。非root項只標邊界，不延伸研究。
