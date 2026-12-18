# LINE 主頁與聊天分頁的廣告盤點

2026-12-10（Asia/Taipei），檢查原版 LINE 26.7.0、26.17.0、26.17.1、26.18.2、26.19.2 的資源表、版型與 DEX 資源引用。0.8.0 的主頁去推薦及 LYP 推廣規則各自對應專用欄位，這批商業廣告容器沒有被匹配。

## 0.8.1 覆蓋

| 欄位 | 判定依據 | 樣本結果 |
| --- | --- | --- |
| 主頁頂部廣告 | `home_tab_top_banner_row` 的子容器 `ad_banner_container` | 五版 XML 均可找到。LINE 26.19.2 的 `qg8.h3.a` 同時取得版型及子容器 |
| 主頁 GCS 廣告與成效型橫幅 | `gcs_ad_section`、`home_gcs_performance_ad_banner_row`，以及 GCS 圖片、影片、輪播、次層廣告與佔位版型 | 五版有廣告區及成效型橫幅工廠。26.19.2 的工廠分別是 `xh2.b.e` 和 `ks2.b.e`。`ladsdk_gcs_home_first_ad_view` 在 26.17.0 起的四份樣本出現 |
| 主頁 LAD SDK | `ladsdk_home_bigbanner_*` 的圖片和影片版型、`ladsdk_home_carousel_view` 和 `ladsdk_home_carousel_slot_item`、`ladsdk_home_performance_ad_view`、`ladsdk_home_yj_ad_image_view` | 五版皆有版型與 DEX 引用。26.19.2 的 `s33.r.invoke` 會取得 LAD 輪播版型 |
| 聊天及好友圖片廣告 | `ladsdk_gcs_chat_friend_image_ad_view` | 26.17.0 起的四份樣本有版型與 DEX 引用。26.19.2 的根節點為 `LyadAdView`，由 `o43.a.invoke` 取得 |
| 聊天 Google 廣告 | `chat_tab_google_ad` | 五版有專用版型，內層 ID 為通用 `container`。目前掃描未找到五份樣本中的直接 DEX 常數引用，執行時是否採用該版型有待驗收 |
| Smart Channel 廣告 | `smart_ch_ad_container` 和 `ladsdk_smartch_survey_view` | 五版的專用廣告 ID 都出現在品牌、圖文／影片、中尺寸、自訂橫幅和影片版型。問卷版型另有 LAD 廣告標記 |

規則依資源名稱，而非數字 ID 或混淆類名查找。`HomeCleaner` 沿用既有的 inflate、View 綁定及繪製前檢查，在功能生效時將匹配到的欄位折疊，關閉功能時復原原有的大小與可見狀態。新開關位於 LINE Labs 的 CleverLine「設定 ›」，預設關閉。

## 共用內容與待驗收項目

主頁的 `home_tab_top_banner_row` 包含安全通報等其他內容。聊天的 `chat_tab_banners` 包含即時新聞、LINE 公告和 Smart Channel 的共用容器。Smart Channel 的一般版型也承載生日與其他通知。這些混合版型保留，由各自的專用廣告子節點決定是否折疊。`google_ad_root` 等共用 SDK ID 與聊天室、OpenChat、VOOM 版型未列入規則。

這次攔截的是已辨識的顯示容器。伺服器下發的新欄位、共用內容模型內的付費卡片、純 Compose 廣告及外層列表殘留高度，需要實際出現的畫面、區域配置與渲染路徑才能確認。僅憑五份 APK 靜態證據無法確認帳號畫面中的所有廣告均已隱藏。

離線證據位於 `work/audit-exact-line-*.txt`、`work/ad-dex-line-*.tsv`、`work/ad-anchor-dex-line-*.txt`，以及 `work/ui-ads-package-line-*.json`。實作選表見 `app/src/main/kotlin/tw/orstudio/cleverline/HomeRules.kt`。

## 0.8.2 動態廣告容器

0.8.1 的實機回報顯示主頁群組列下方仍有帶 `AD` 標記的貼圖橫幅。LINE 26.19.2 的 GCS 首頁組態 `cj2.a.a` 分別建立中段及底部的 `home_performance_ad` 欄位。`ks2.m.e` 依廣告型別建立程式化 wrapper，再掛入欄位。Lite 首頁 `i98.a` 則以 `HOME_TAB_LITE` 建立廣告控制器，並將頂部橫幅交給包含其他內容的混合列。截圖尚不足以判定該帳號顯示的橫幅經由哪條路徑。

0.8.2 在已辨識的 GCS／Lite 主頁與聊天列表／橫幅區域，補上依廣告 View 類別及其父類別判定的規則。涵蓋 `LadAdView`、`LyadAdView`、`NativeAdView`，以及兩種專用區域廣告版型和 banner 根 ID。即使廣告是程式化加入，仍可於附掛及繪製前辨識。關閉功能或 View 移出偵測區域時，復原宿主要求的大小與可見狀態。共用列及一般內容保留。

五份原版樣本均通過新增的資源檢查。檢查涵蓋 Lite 主頁的 RecyclerView、GCS 主頁的內容容器，以及兩種區域廣告版型的識別點。原始 DEX 摘錄位於 `work/shrink-home-methods.txt`、`work/shrink-home-region-dex.txt`、`work/shrink-home-lite-dex.txt` 及 `work/shrink-home-region-refs.txt`。截圖中同一橫幅是否消失、切換後是否復原、列表是否留白，仍待實機驗收。

## 0.8.3 主頁 Flex 渲染

0.8.2 交付後，使用者回報群組列下方同一張貼圖橫幅仍出現。五份 LINE APK 都包含 GCS `Flex(jsonString=…, templateId=…)` 模型及其 Compose 渲染入口。該入口和 `HomePerformanceAd` 的原生廣告欄位使用不同的模型。既有 View 規則無法直接辨識 Flex 內容，0.8.3 由首要頁面識別及 Flex 模型判定是否回傳 LINE 的空渲染模型。

規則限定在 GCS 主頁，只辨識含一張寬幅圖片與獨立 `AD` 文字節點的單張 Flex bubble。可透過原本的廣告開關控制，Compose 會觀察開關的變更。截圖無法證明實際下發的 Flex 內容有這個文字節點。若標籤畫在圖片內，這條規則無法辨識。驗證樣本、交付檔與待實機觀察的項目見 [0.8.3 驗證](../verification/V0_8_3.md)。
