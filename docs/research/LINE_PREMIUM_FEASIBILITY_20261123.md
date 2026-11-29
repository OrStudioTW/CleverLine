# LINE Premium 功能與 CleverLine 模組可行性

查核日：2026-11-23（Asia/Taipei）。主要範圍：台灣帳號的 LINE Premium；另列日本 LYP Premium、泰國 LINE Premium 差異。這是公開資料及既有專案材料的靜態研究；未登入帳號、呼叫付費功能、監看網路流量或操作裝置。因此「可能由伺服器核權」是架構推論，不代表已實測到特定 API 的拒絕碼。

## 結論

**僅靠 Android／LSPosed 模組，無證據可完整啟用 LINE Premium 會員資格或所有權益。**模組能控制本機介面與某些本機流程；跨裝置/對方可見的訊息變更、LINE 儲存空間、LINE MUSIC 音樂權益、商務優惠等需要 LINE 或合作服務的資料與權益。顯示按鈕、改本機旗標、去除促銷畫面，都不能證明後端接受操作或對方裝置呈現結果。

CleverLine 現有 `LypCleaner` 僅把首頁 `lyp-rec_home-tab-lyp-recommendation` 推薦 renderer 換成原生空項目；[既有報告](privatelein-10.3.5/LYP_UI_TARGET.md)明確限定不修改會員資格、購買判定、訂閱管理或伺服器資料。參考 PrivateLEIN 10.3.5 的 `LypPremiumUnlock` 名稱容易誤導：本地反編譯類別是空的抽象類別，盤點 JSON 的 `hook_targets` 也是空陣列，只有「僅解鎖 LYP 應用程式圖示」的描述，不能當成有效解鎖全部 Premium 的證據。盤點表將其標為「已實作」與實際可見程式碼不一致，應以原始證據保守判讀。`ForceShowLineLabs` 也只說明顯示實驗項目，未授予 Premium 權益。

## 台灣：公開列出的現行會員權益

官方[基本說明](https://help.line.me/line/smartphone?contentId=20027124&lang=zh-Hant)列出下表權益，月費 NT$165，透過 App Store／Google Play 訂閱；權益依帳號地區而異。下列「模組判斷」是按使用結果分層，不是破解測試結果。

| 權益 | 官方功能及限制 | 介入面／模組判斷 |
| --- | --- | --- |
| 相簿影片、原畫質照片 | [相簿說明](https://help.line.me/line/smartphone?contentId=20000248&lang=zh-Hant)：會員可上傳影片及原畫質照片；影片最長 5 分鐘，照片不超過 20 MB／100 MP，另有每月及相簿數量限制；退訂後 30 天，影片刪除、原畫質降級。 | 本機可顯示選項或另做本機影像管理，不能因此取得 LINE 相簿的上傳、儲存、分享及保留權益。伺服器是否逐請求核權尚未實測。 |
| 會員字型 | [字型說明](https://help.line.me/line/smartphone?contentId=20023876&lang=zh-Hant)：LINE 介面與聊天內容的本機顯示字型；不影響對方字型。 | 可獨立做本機字型替換，這是效果近似的可行方向；不等於取得官方會員字型包或使用授權。官方字型資產與下載權益未驗證。 |
| 會員應用程式圖示 | [圖示說明](https://help.line.me/line/smartphone?contentId=200000383&lang=zh-Hant)：可選聯名／設計圖示，期間限定圖示會到期；Android 部分款式連啟動畫面也改變。 | Android 啟動器圖示/本機主題可另做類似效果；是否能選官方付費款式、資產是否存在及其授權不能由 UI 開關推定。參考模組僅有名稱及描述，無有效 hook 證據。 |
| 自選個人檔案 | [官方說明](https://help.line.me/line/smartphone?contentId=200000371&lang=zh-Hant)：主檔案外最多 2 筆，可按好友指定顯示名稱及圖片；退訂 30 天後刪除。 | 對方與多裝置要看到一致的資料，單端本機修改只能改自己畫面；完整功能需要平台儲存和分發。 |
| 進階備份 | [官方說明](https://help.line.me/line/smartphone?contentId=200000425&lang=zh-Hant)：照片、影片、檔案等即時備份到 LINE 的 100 GB 空間；可跨 iOS/Android 移轉；主要裝置啟用，退訂 30 天後資料刪除。 | 不能以本機模組取得 LINE 提供的雲端空間或保留政策。獨立本機匯出/備份屬另一產品，無法等同跨裝置還原。 |
| 延長／無痕收回 | [收回說明](https://help.line.me/line/smartphone?contentId=20007159&lang=zh-Hant)：一般 1 小時，會員可在 7 天內收回；對方未讀時可無痕收回，舊版／已讀／社群等有限制；對方仍可能曾見推播。 | 可在本機顯示收回入口或保留本機已撤回內容，但無法據此讓對方端無痕或延長伺服器有效期限；協定與後端核權需獨立驗證。 |
| 編輯已傳訊息 | [官方說明](https://help.line.me/line/smartphone?contentId=20007005&lang=zh-Hant)：自己的文字，1:1／群組／Keep 筆記；行動版需 26.14.0 以上，電腦 26.5.0 以上；[功能細節](https://help.line.me/line/smartphone?contentId=200002264&contentid=20008755&lang=zh-Hant)列聊天室 15 分鐘、Keep 筆記 6 天。2026-10-20 [結束 Labs](https://help.line.me/line/smartphone?contentId=200002181&lang=zh-Hant)並轉會員。 | 本機改字只會改本機畫面；跨對方裝置的真正編輯涉及平台訊息狀態。顯示舊 Labs 入口不代表會員可用。 |
| 無聲訊息 | [官方說明](https://help.line.me/line/smartphone?contentId=20023607&lang=zh-Hant)：接收方無聲音、彈窗、推播，仍有未讀數；2026-11-16 [結束 Labs](https://help.line.me/line/smartphone?contentId=200002987&lang=zh-Hant)並轉會員。 | UI 入口可改；通知結果跨發送和接收端，對目前會員路徑的實際請求/核權未知，不能以舊 `NOTIFICATION_DISABLED` 旗標推定仍可用。 |
| LINE MUSIC 每月 3 首 | [基本說明](https://help.line.me/line/smartphone?contentId=20027124&lang=zh-Hant)：自選音樂作為鈴聲、來電答鈴、個人檔案背景音樂。[LINE MUSIC 條款](https://terms2.line.me/music_terms_of_service?lang=zh-Hant)明載會向 LY Corporation 查詢會員狀態、期間、地區。 | 合作服務直接查會員資料；本機模組不能建立音樂授權或修改合作方認定的資格。 |
| LINE 禮物優惠券 | [基本說明](https://help.line.me/line/smartphone?contentId=20027124&lang=zh-Hant)列每月合計 NT$250 多張券；[禮物支援](https://help2.line.me/LINE_Giftshop_Global/web/?contentId=200001705&lang=zh-Hant)列領取時段、品牌/使用條件。後者更新為自 2026-10-01 含免費試用期，與基本說明的「首月免費試用期後」措辭不同，應以實際當期活動條件為準。 | 優惠券由商務服務核發及核銷，本機顯示或複製 UI 不能產生有效券。 |
| LINE 購物、旅遊點數紅包 | [購物](https://help2.line.me/tw_line_shopping/web/)及[旅遊](https://help2.line.me/linetraveltw/web/)支援說明每月領取、效期與新客資格；自 2026-10-01 含試用期的說明亦與基本頁面措辭有差。 | 需商務系統資格、核發與交易；本機模組無法產生可兌付的權益。 |

### 可行性層級

- **本機效果可另做**：字型/桌面圖示替代、首頁推薦隱藏；只是本機自訂，不能宣稱官方 Premium 已解鎖。
- **可改入口但不等於可用**：相簿高畫質選項、無聲訊息、編輯、收回。跨端或雲端結果與會員核權未經授權測試，不可把「按鈕出現」當成成功。
- **本機模組不能提供官方資源/權益**：100 GB 進階備份、自選個人檔案對好友呈現、LINE MUSIC 授權、禮物券、購物/旅遊紅包。

## 預告與 LINE Labs 的時間狀態

LINE 台灣 [2026-11-13 報導](https://www.lycorp.co.jp/en/story/20261113/converge_2026.html)稱 2026 Q4 至 2027 H1 推出六項：編輯訊息、無聲訊息、語音/視訊通話錄製、預約訊息、隱身預覽、稍後再讀。查核時，前兩項已由上方官方支援頁確認為會員權益；[通話錄製](https://help.line.me/line/smartphone?contentId=200003130&lang=zh-Hant)仍是 Labs（1:1、同地區，錄音最長 1 小時、錄影依畫質 20/50 分鐘，雙方有語音及畫面提示）；[預約訊息](https://help.line.me/line/smartphone?contentId=200003148&contentid=20230120&lang=zh-Hant)有 Labs 說明（文字、5 分鐘至 1 年、每帳號最多 500 筆）。不能將這兩項或尚無具體支援頁的隱身預覽/稍後再讀標成已正式納入 Premium；推出時程及版本仍可能改變。預約訊息的說明可由搜尋索引取得，本次直接開啟簡化網址失敗，故此條證據較弱。

## 地區差異

- **日本 LYP Premium**：[官方方案表](https://help.line.me/line/smartphone?contentId=20027124&lang=ja)分 Standard、Lite Enjoy Pack、with Netflix。Standard/Netflix 包含分身個人檔案、進階備份、符合條件的貼圖/表情貼/主題、相簿影片與原畫質、字型、LINE MUSIC 來電音、圖示、Agent i 額度、無痕收回與無聲訊息；Lite 只提供其中部分（貼圖、相簿、音樂、圖示）；Netflix 僅 bundled 方案。日本貼圖/Netflix/Agent i 不可套用為台灣 LINE Premium 權益。
- **泰國 LINE Premium**：[官方說明](https://help.line.me/line/smartphone?contentId=20027124&lang=th)列相簿、字型、圖示、分身個人檔案、進階備份、無痕收回與 LINE MAN/LINE SHOPPING 折扣，月費 169 泰銖；商務福利與台灣不同。官方[泰國介紹](https://linepremiumth.line.me/)另列當期促銷，隨月可能變動。

## 對 CleverLine 的證據與缺口

1. 現有程式碼 `app/src/main/kotlin/tw/orstudio/cleverline/LypCleaner.kt` 只處理一個首頁推薦 renderer；[UI 邊界報告](privatelein-10.3.5/LYP_UI_TARGET.md)的原始樣本是 LINE 26.17.0/261700167。較新版本的相容性仍需樣本及實機逐項確認。
2. `docs/research/privatelein-10.3.5/root-features.json` 的 `LypPremiumUnlock` 標籤與 `work/reference/privatelein-10.3.5/decompiled/sources/io/github/hiro/LEINs/hooks/LypPremiumUnlock.java` 的空類別矛盾；不能用它支持「已可解鎖」。`forceShowPremiumUnsendAfterRead` 的描述也明示伺服器可能拒絕。
3. 尚未對台灣會員/非會員帳號在相同 LINE 版本、相同地區做合法的對照實測；未取得任何後端核權或跨端成功證據。不能斷言每項都以同一種伺服器檢查，也不能據此實作繞過。
4. CleverLine 專案約定排除會員/購買權限繞過；研究結果可用於辨別產品邊界與評估獨立本機自訂功能，不構成加入此類繞過功能的決策。
