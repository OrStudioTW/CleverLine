# PrivateLEIN 10.3.5 Root / Xposed 功能全盤點報告

## 1. 概述與樣本資訊

本報告針對使用者提供的參考模組 APK（PrtivateLEIN-free-v10.3.5.apk）進行靜態反編譯與程式碼審計，聚焦於所有 **Root / Xposed 環境可用功能**的完整盤點。本分析為獨立並行的非關鍵路徑研究，以提供後續 CleverLine 模組架構設計與功能規劃之參考基準。

- **參考樣本**：`PrtivateLEIN-free-v10.3.5.apk`（置於 `work/reference/privatelein-10.3.5/reference.apk`）
- **套件名稱**：`io.github.hiro.LEINs`
- **版本資訊**：`versionName: 10.3.5` / `versionCode: 116169`
- **SHA-256**：`2d1fa5f6a74abc55d17f93cc0da285ecc3f7cca552d305f03be83dae0f706f81`
- **Xposed 進入點**：`assets/xposed_init` 指定為 `io.github.hiro.LEINs.Main`
- **反編譯工具**：JADX 1.5.6（配置於獨立 `work/reference/jadx-config` 與快取目錄，避免污染 Roaming）、JDK 21（Android Studio JBR）
- **目標應用與版本**：`jp.naver.line.android`（程式碼中存在涵蓋 LINE 26.0.0 至 26.16.0 範圍之多版本特徵碼與映射，不證明實機相容性已達成，必須以實機證據為準）
- **分類架構**：共宣告 181 項設定選項，涵蓋 **11 個大分類**與 **26 個不重複子分類**（先前引用計數 98 僅為子分類 ID 非零之選項數，非獨立分類數）。

## 2. 反編譯邊界與限制紀錄

JADX 反編譯過程全程處理 3,479 個類別，但在結束時報告 **114 處錯誤**。為確保分析嚴謹性，本報告不假定原始碼已完全還原，特別標註以下關鍵已知限制：

1. **R8 合成類別與 Switch 語意干擾**：
   - `Main.java` 中包含大量的合成 lambda 類別（如 `sl1`, `ul1`, `wl1` 等 `Supplier` 實作），R8 將多個 hook 實例化合併為單一 switch 區塊。在反編譯產物中，相同 hook 類別名稱反覆出現在各 switch case 之中。
   - **不可直接以 `rg` 搜尋命中次數作為功能註冊證據**。實際功能註冊是以常數索引（例如 `final int i3 = 5;`）搭配 `f(e.option.checked, ...)` 判斷，或由主程式無條件向 `arrayList` 註冊後於各 Hook 類別的 `apply()` 內部判斷 `lEINsOptions`。
2. **7 個關鍵類別的方法轉儲跳過（Method Dump Skipped）**：
   - `io.github.hiro.LEINs.Constants.initializeContextMenuShowClassHook`：指令單元 268，因迴圈區域控制流異常無法還原，採動態反射掃描選單類別。
   - `io.github.hiro.LEINs.hooks.Notification_Customize.a`：指令單元 1,225，因 RegionMakerVisitor 異常跳過，涉及複雜 SQLite 資料庫查詢與通知欄位注入。
   - `io.github.hiro.LEINs.hooks.ReadChecker.D`：指令單元 937，因異常處理器分離失敗跳過，涉及快取已讀記錄之批次比對。
   - `io.github.hiro.LEINs.hooks.RemoveFlexibleContents.AnonymousClass7.beforeHookedMethod`：指令單元 217，涉及首頁彈性卡片之動態結構攔截。
   - `io.github.hiro.LEINs.hooks.EmbedOptions_backup`（`v0.run`）：指令單元 1,125，型別推斷更新次數超限（11,251 次）。
   - `io.github.hiro.LEINs.hooks.f2.run`：指令單元 342，次要主題建構子代碼生成異常。
   - `io.github.hiro.LEINs.Main`（`vl1.run`）：指令單元 408，主執行緒延遲初始化邏輯。
3. **原生動態函式庫依賴**：
   - APK 包含 `libshadowhook.so`（字節跳動 ShadowHook 原生行內 hook 框架）、`libleins_call_capture.so`（通話音訊底層擷取）、`libsqlcipher.so`（加密 SQLite 庫）以及 `libdatastore_shared_counter.so`。通話錄音與實時轉錄依賴原生 C++ 函式庫，無法單純由 Java 層完全還原。
4. **靜態分析聲明**：
   - 本報告所有盤點皆基於靜態字串資源、DEX 結構、`LEINsOptions` 選項定義與 hook 類別關聯推導。標註為「有靜態證據」僅代表參考代碼中存在對應類別與掛鉤邏輯，不代表已在實機操作或已完成驗收。

## 3. 範疇界定：Root 範圍、授權控制與排除範圍

### 3.1 Root 技術範圍 vs Free APK 授權控制
在分析此模組時，必須明確區分以下兩件事：
- **Root 技術範圍**：指的是在 Xposed / LSPosed 注入環境下，模組代碼在技術上能夠掛鉤 LINE 行程、替換資源或攔截資料庫的功能全貌。本報告對此進行全面技術盤點。
- **Free APK 實際可用／授權控制**：參考樣本為 Free 釋出版，其 Option 建構子包含 `free_allowed` 與 `unlock_only` 旗標，並於 `getOptionsForPlan()` 與 `buildFreeOptions()` 中施加過濾。部分功能在未解鎖或未獲授權時會被重設為關閉或僅供預覽。**本分析嚴格遵循安全與合規準則，僅做架構與技術審計，不做任何授權繞過或付費限制破解**。

### 3.2 排除範圍（LSPatch / 非 Root 限定功能）
依使用者指示，專屬非 root / 免 root（LSPatch / NPatch）環境之相容性補丁僅列出排除邊界，不作深入分析。此處排除清單僅依據 UI 字串及顯式宣告列出邊界，不可在無深入審計下斷言其底層機制：
- `Biometric_information`（啟用生物辨識解鎖）：非 root 修補應用之生物辨識相容性開關。
- `Keep_UnreadLSpatch`（顯示 LsPatch 的保留未讀開關）：專為非 root 用戶設計的獨立未讀切換 UI。
- `callTone`（使用裝置來電鈴聲）：非 root 環境鈴聲播放相容開關。
- `StopCallTone`（新增停止鈴聲按鈕）：非 root 來電鈴聲之手動停止控制。
- `SettingClick`（從首頁按鈕區域開啟 LEINs 設定）：非 root 專用跳轉設定開關。
- `SonyLauncherCount`（Sony 啟動器徽章修正）：非 root 環境下 Sony 桌面未讀計數相容補丁。
- `SettingsStore.KEY_SHARED_PREFERENCES_SETTINGS_MODE`（SharedPreferences 設定模式）：在無法使用 XSharedPreferences 跨行程共享時切換為 SAF 文件的儲存降級機制。

## 4. 截圖七項首頁功能索引

使用者所附截圖中「主畫面（7 已開啟）」所列項目，主代理已透過原參考 DEX 完成 18 項斷言與 21 項真實資源驗證，其對應索引如下（深入實作由主代理報告承擔）：

| 序號 | 截圖 UI 名稱 | Option Key | LEINsOptions 欄位 | 預設值 | 模組實作機制摘要 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | **刪除服務項目** | `remove_Services` | `removeAllServices` | 關 (false) | 經典原生版型隱藏服務捷徑列；26.17.0仍含此版型。Home26的hide_home26_services屬另一個獨立選項，不能混為同一key |
| 2 | **移除服務標籤** | `remove_service_labels` | `removeServiceLabels` | 關 (false) | 資源層：替換資源 `home_tab_v3_service_icon_size`（經 aapt2 證實參考 APK 定義值為 45dp，非 0dp）；DEX 層：主要在視圖階層隱藏 TextView（例如 `home_tab_service_name` 等文字標籤） |
| 3 | **隱藏個人檔案更新橫幅** | `RemoveProfileNotification` | `RemoveNotification` | 關 (false) | `Main` hookLayout `home_list_row_friend_profile_update_carousel` + DEX `RemoveProfileNotification` 處理 |
| 4 | **隱藏購物／商務項目** | `RemoveCommerce` | `RemoveCommerce` | 開 (true) | `RemoveIcons` 於 `MainActivity.onResume` 查找 `bnb_commerce` 與 `bnb_commerce_spacer` 設為 `GONE` |
| 5 | **隱藏 Mini App 項目** | `RemoveMini` | `RemoveMini` | 關 (false) | `RemoveIcons` 於 `MainActivity.onResume` 檢查 LINE >= 26.0.0 並將 `bnb_mini` 設為 `GONE` |
| 6 | **隱藏推薦內容** | `remove_recommendation` | `removeRecommendation` | 開 (true) | DEX 層主要對應 `home_tab_contents_recommendation_placement` 佈局／卡片元件隱藏（與主報告對齊，不與 `hide_home26_scroll_affordance` 的 content classes 混淆） |
| 7 | **刪除 LYP Premium 推薦** | `remove_premium_recommendation` | `removePremiumRecommendation` | 開 (true) | `RemoveGcsLypRecommend` 攔截 SQLiteStatement 阻止寫入 `gcs.db`，並即時清除快取資料表 |

## 5. 完整 Root 功能盤點清單

依據 `LEINsOptions.java` 定義與實際程式碼關聯，PrivateLEIN 共宣告 **181 項設定開關**：
- **148 項具備靜態 Hook / 資源關聯證據之 Root 功能**（代碼 Hook 138 項、雙重代碼+資源 10 項、純資源 Hook 0 項；含原DEX補核的標籤分支）。注意：此處指代碼中存在對應類別與掛鉤邏輯，不代表已在實機驗收。
- **26 項本次靜態分析中尚未直接定位 Hook 讀取點之項目**（可能透過動態反射、未還原之異常區塊或集中排程迭代讀取）。
- **7 項專屬非 Root（LSPatch / 免 Root）排除項目**。

### 5.1 HOME（主頁／底部導覽／Home26 模組）（共 22 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `remove_voom` | `removeVoom` | 隱藏 VOOM 分頁 | 開 | 代碼+資源 | RemoveIcons | LINE映射 26.0.0 | 雙重 Hook 證據 |
| 2 | `remove_wallet` | `removeWallet` | 隱藏 Mini App 分頁 | 開 | 代碼+資源 | RemoveIcons | LINE映射 26.0.0 | 雙重 Hook 證據 |
| 3 | `remove_news_or_call` | `removeNewsOrCall` | 隱藏新聞／通話記錄分頁 | 開 | 代碼+資源 | RemoveIcons | LINE映射 26.0.0 | 雙重 Hook 證據 |
| 4 | `distribute_evenly` | `distributeEvenly` | 均勻排列底欄的圖示 | 開 | 代碼 Hook | RemoveIcons | LINE映射 26.0.0 | 有映射證據 |
| 5 | `extend_clickable_area` | `extendClickableArea` | 擴大底部列圖示點擊範圍 | 開 | 代碼 Hook | RemoveIcons | LINE映射 26.0.0 | 有映射證據 |
| 6 | `remove_icon_labels` | `removeIconLabels` | 隱藏底部列圖示標籤 | 開 | 代碼+資源 | DarkColor, RemoveIconLabels | LINE映射 26.11.0 | 雙重 Hook 證據 |
| 7 | `WalleteRemoveLayout` | `WalleteRemoveLayout` | 隱藏 Mini App 畫面項目 | 關 | 代碼 Hook | WalleteRemoveLayout | - | 有靜態證據 |
| 8 | `LiquidGlassBottomBar` | `LiquidGlassBottomBar` | 液態玻璃底部列 | 關 | 代碼 Hook | DarkColor, LiquidGlassBottomBar$hookChatListPages$1, LiquidGlassBottomBar | LINE映射 26.11.0 | 有映射證據 |
| 9 | `LiquidGlassHighQuality` | `LiquidGlassHighQuality` | 液態玻璃：高畫質擷取 | 關 | 代碼 Hook | LiquidGlassBottomBar | - | 有靜態證據 |
| 10 | `LiquidGlassBadges` | `LiquidGlassBadges` | 液態玻璃：顯示未讀徽章 | 關 | 代碼 Hook | LiquidGlassBottomBar | - | 有靜態證據 |
| 11 | `remove_Services` | `removeAllServices` | 刪除服務項目 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 12 | `remove_service_labels` | `removeServiceLabels` | 移除服務標籤 | 關 | 代碼+資源 | Main資源與RemoveFlexibleContents$7原DEX分支 | - | 有靜態證據 |
| 13 | `hide_home26_services` | `hideHome26Services` | Hide services section | 關 | 代碼 Hook | RemoveFlexibleContents | LINE映射 26.0.0, 26.11.0, 26.15.1 | 有映射證據 |
| 14 | `hide_home26_friends` | `hideHome26Friends` | Hide friends section | 關 | 代碼 Hook | RemoveFlexibleContents | LINE映射 26.0.0, 26.11.0, 26.15.1 | 有映射證據 |
| 15 | `hide_home26_recent_history` | `hideHome26RecentHistory` | Hide recent history | 關 | 代碼 Hook | RemoveFlexibleContents | LINE映射 26.0.0, 26.11.0, 26.15.1 | 有映射證據 |
| 16 | `hide_home26_feed` | `hideHome26Feed` | Hide news feed | 關 | 代碼 Hook | RemoveFlexibleContents | LINE映射 26.0.0, 26.11.0, 26.15.1 | 有映射證據 |
| 17 | `hide_home26_scroll_affordance` | `hideHome26ScrollAffordance` | Hide recommendations | 關 | 代碼 Hook | RemoveFlexibleContents | LINE映射 26.0.0, 26.11.0, 26.15.1 | 有映射證據 |
| 18 | `RemoveProfileNotification` | `RemoveNotification` | 隱藏個人檔案更新橫幅 | 關 | 代碼+資源 | RemoveProfileNotification | - | 雙重 Hook 證據 |
| 19 | `RemoveCommerce` | `RemoveCommerce` | 隱藏購物／商務項目 | 開 | 代碼 Hook | RemoveIcons | LINE映射 26.0.0 | 有映射證據 |
| 20 | `RemoveMini` | `RemoveMini` | 隱藏 Mini App 項目 | 關 | 代碼 Hook | RemoveIcons | LINE映射 26.0.0 | 有映射證據 |
| 21 | `remove_recommendation` | `removeRecommendation` | 隱藏推薦內容 | 開 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 22 | `remove_premium_recommendation` | `removePremiumRecommendation` | 刪除 LYP Premium 推薦 | 開 | 代碼 Hook | RemoveGcsLypRecommend | gcs.db | 有靜態證據 |

### 5.2 CHAT_LIST（聊天列表／頂部導覽／快捷項目）（共 18 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `removeSearchBar` | `removeSearchBar` | 刪除搜尋欄 | 關 | 代碼+資源 | RemoveSearchBar | LINE映射 26.15.1 | 雙重 Hook 證據 |
| 2 | `removeNaviAlbum` | `removeNaviAlbum` | 隱藏相簿捷徑 | 關 | 代碼+資源 | RemoveFlexibleContents, RemoveHeader | LINE映射 26.0.0, 26.11.0, 26.15.1 | 雙重 Hook 證據 |
| 3 | `removeNaviOpenchat` | `removeNaviOpenchat` | 隱藏開放聊天捷徑 | 關 | 代碼+資源 | RemoveChatListCalendarButton, RemoveFlexibleContents, RemoveHeader | LINE映射 26.15.1, 26.16.0, 26.0.0, 26.11.0 | 雙重 Hook 證據 |
| 4 | `removeNaviAichat` | `removeNaviAichat` | 移除 AI 好友捷徑 | 關 | 代碼+資源 | RemoveChatListCalendarButton, RemoveFlexibleContents, RemoveHeader | LINE映射 26.15.1, 26.16.0, 26.0.0, 26.11.0 | 雙重 Hook 證據 |
| 5 | `removeCreateChatButton` | `removeCreateChatButton` | 隱藏新建聊天按鈕 | 關 | 代碼 Hook | RemoveFlexibleContents | LINE映射 26.0.0, 26.11.0, 26.15.1 | 有映射證據 |
| 6 | `removeMoreButton` | `removeMoreButton` | 移除更多按鈕 | 關 | 代碼 Hook | RemoveFlexibleContents | LINE映射 26.0.0, 26.11.0, 26.15.1 | 有映射證據 |
| 7 | `Remove_Agent_i` | `Remove_Agent_i` | 隱藏 Agent i | 關 | 代碼 Hook | RemoveChatListCalendarButton, RemoveFlexibleContents | LINE映射 26.15.1, 26.16.0, 26.0.0, 26.11.0 | 有映射證據 |
| 8 | `DisableGrandOnboarding` | `DisableGrandOnboarding` | 停用 LINE 新功能公告 | 關 | 代碼 Hook | DisableGrandOnboarding | - | 有靜態證據 |
| 9 | `Archived_message` | `Archived` | 防止隱藏聊天自動復原 | 關 | 代碼 Hook | ChatList, EmbedOptions, EmbedOptions_Option_ArchivedButton | LINE映射 26.11.0 | 有映射證據 |
| 10 | `Archived_Stting` | `Archived_Stting` | 封存設定 | 關 | 代碼 Hook | ChatList | - | 有靜態證據 |
| 11 | `PinList` | `PinList` | 聊天列表釘選設定 | 關 | 代碼 Hook | ChatList, EmbedOptions, EmbedOptions_Option_PinListButton, EmbedOptions_Option_showChatCheckListDialog, f, r0 | LINE映射 26.11.0 | 有映射證據 |
| 12 | `SendEnterChange_ChatList` | `SendEnterChange_ChatList` | 聊天列表 Enter 鍵傳送切換 | 關 | 代碼 Hook | b0, q, SendEnterChange_ChatList, x0 | - | 有靜態證據 |
| 13 | `RemoveChatListCalendarButton` | `RemoveChatListCalendarButton` | 隱藏聊天列表日曆按鈕 | 開 | 代碼 Hook | RemoveChatListCalendarButton | LINE映射 26.15.1, 26.16.0 | 有映射證據 |
| 14 | `ExtendedChatFolders` | `ExtendedChatFolders` | 自訂聊天室資料夾 | 關 | 代碼 Hook | b1, c1, ChatList, ChatListMidCopy, ExtendedChatFolders, g, h, l0, r0, z0 | - | 有靜態證據 |
| 15 | `LegacyChatList` | `LegacyChatList` | 使用舊版聊天列表 | 關 | 代碼 Hook | EmbedOptions, LegacyChatList | LINE映射 26.11.0 | 有映射證據 |
| 16 | `TalkListEditSelectAll` | `TalkListEditSelectAll` | 在聊天列表編輯畫面加入全選按鈕 | 關 | 代碼 Hook | g2, i2, TalkListEditSelectAll | - | 有靜態證據 |
| 17 | `ChatListMidCopy` | `ChatListMidCopy` | Copy MID / Chat ID from chat list | 開 | 代碼 Hook | ChatListMidCopy, s | - | 有靜態證據 |
| 18 | `ChatListQuickReply` | `ChatListQuickReply` | Quick reply from chat list | 關 | 代碼 Hook | ChatListMidCopy | - | 有靜態證據 |

### 5.3 CHAT（聊天室／訊息操作／媒體傳輸）（共 30 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `unsend` | `unsend` | Force unsend timeout to 24 hours | 關 | 代碼 Hook | ContextMenuInlineButtons, PreventUnsendMessage, unsend | - | 有靜態證據 |
| 2 | `SendEnterChange_InChat` | `SendEnterChange_InChat` | 聊天畫面 Enter 鍵傳送切換 | 關 | 代碼 Hook | c, SendEnterChange_InChat | - | 有靜態證據 |
| 3 | `RemoveVoiceRecord` | `RemoveVoiceRecord` | 隱藏麥克風按鈕 | 關 | 代碼 Hook | RemoveVoiceRecord | - | 有靜態證據 |
| 4 | `Remove_chat_ui_camera_button` | `Remove_chat_ui_camera_button` | 隱藏聊天室相機按鈕 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 5 | `Remove_chat_ui_gallery_button` | `Remove_chat_ui_gallery_button` | 隱藏聊天室相簿按鈕 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 6 | `RemoveChatHistoryCalendarButton` | `RemoveChatHistoryCalendarButton` | 隱藏聊天日曆按鈕 | 開 | 代碼 Hook | c0, RemoveChatHistoryCalendarButton | - | 有靜態證據 |
| 7 | `MessageDeleteSelectAll` | `MessageDeleteSelectAll` | 在訊息刪除畫面加入全選按鈕 | 關 | 代碼 Hook | MessageDeleteSelectAll | - | 有靜態證據 |
| 8 | `MessageForwardNoLimit` | `MessageForwardNoLimit` | 解除訊息選取限制 | 開 | 代碼 Hook | MessageForwardNoLimit | - | 有靜態證據 |
| 9 | `ConfirmMessageForward` | `ConfirmMessageForward` | 轉傳訊息前確認 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 10 | `ConfirmAnnouncementRegistration` | `ConfirmAnnouncementRegistration` | Confirm context-menu announcement registration | 開 | 代碼 Hook | ContextMenuInlineButtons | - | 有靜態證據 |
| 11 | `ConfirmPollLiffAnnouncementRegistration` | `ConfirmPollLiffAnnouncementRegistration` | Confirm poll LIFF announcement registration | 開 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 12 | `prevent_unsend_message` | `preventUnsendMessage` | 防止訊息撤回 | 關 | 代碼 Hook | ContextMenuInlineButtons, PreventUnsendMessage, UnsentRec | - | 有靜態證據 |
| 13 | `preventUnsendMessage_Context_Menu` | `preventUnsendMessage_Context_Menu` | 新增收回訊息選單 | 關 | 代碼 Hook | ContextMenuInlineButtons, UnsentRec | - | 有靜態證據 |
| 14 | `mute_message` | `sendMuteMessage` | 總是傳送靜音訊息 | 關 | 代碼 Hook | SendMuteMessage | - | 有靜態證據 |
| 15 | `MessageSend` | `MessageSend` | 預約傳送訊息 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 16 | `MessageAdd` | `MessageAdd` | 新增臨時訊息 | 關 | 代碼 Hook | ContextMenuInlineButtons, k, MessageAdd | - | 有靜態證據 |
| 17 | `GroupInviteReject` | `GroupInviteReject` | 拒絕邀請 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 18 | `AutoReplay` | `AutoReplay` | 自動回覆 | 關 | 代碼 Hook | AutoReplay, l, QuickToggleButton, x0 | - | 有靜態證據 |
| 19 | `forceShowPremiumUnsendAfterRead` | `forceShowPremiumUnsendAfterRead` | 強制顯示無通知收回（26.11.0 / 26.13.0） | 關 | 代碼 Hook | unsend | - | 有靜態證據 |
| 20 | `LocalName` | `LocalName` | 更改顯示的群組名稱。 | 開 | 代碼 Hook | LocalName, r1 | - | 有靜態證據 |
| 21 | `RenameNonFriend` | `RenameNonFriend` | 變更未加好友的群組成員名稱 | 關 | 代碼 Hook | c, RenameNonFriend, t0 | - | 有靜態證據 |
| 22 | `minimumAcceptableKeywordLength` | `minimumAcceptableKeywordLength` | 最短搜尋關鍵字長度 1 | 開 | 代碼 Hook | minimumAcceptableKeywordLength | - | 有靜態證據 |
| 23 | `SearchFilter` | `SearchFilter` | 搜尋篩選器 | 開 | 代碼 Hook | c2, h, q, SearchFilter | - | 有靜態證據 |
| 24 | `PhotoSave` | `PhotoSave` | 媒體重新命名儲存 (DevNow) | 關 | 代碼 Hook | EmbedOptions | LINE映射 26.11.0 | 有映射證據 |
| 25 | `HighQualityPhoto` | `HighQualityPhoto` | 繞過照片與影片傳送限制 | 關 | 代碼 Hook | HighQualityPhoto, ModuleResourceBridge | - | 有靜態證據 |
| 26 | `GigaFileUpload` | `GigaFileUpload` | 使用 GigaFile 傳送照片、影片與檔案 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 27 | `OpenSystemCamera` | `OpenSystemCamera` | 使用裝置相機 | 關 | 代碼 Hook | OpenSystemCamera | - | 有靜態證據 |
| 28 | `AlbumAutoDownload` | `AlbumAutoDownload` | 相簿自動下載 | 關 | 代碼 Hook | AlbumAutoDownload | - | 有靜態證據 |
| 29 | `Chat_File_Download` | `Chat_File_Download` | 檔案自動下載設定 | 關 | 代碼 Hook | Chat_File_Download | - | 有靜態證據 |
| 30 | `ProtectChatMedia` | `ProtectChatMedia` | 保護聊天媒體快取 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |

### 5.4 CALL（通話介面／語音辨識／通話錄音）（共 22 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `CallOpenApplication` | `CallOpenApplication` | 通話畫面新增開啟 LINE 按鈕 | 開 | 代碼 Hook | CallOpenApplication | - | 有靜態證據 |
| 2 | `SilentCheck` | `SilentCheck` | 靜音模式時不響鈴 | 關 | 代碼 Hook | RingTone | - | 有靜態證據 |
| 3 | `CallComing` | `CallComing` | 自動切換來電接聽設定 | 關 | 代碼 Hook | CallComing | - | 有靜態證據 |
| 4 | `CallAnrGuard` | `CallAnrGuard` | 減輕通話畫面卡頓 | 關 | 代碼 Hook | CallAnrGuard | - | 有靜態證據 |
| 5 | `KeepCalling` | `KeepCalling` | 持續撥打直到對方接聽 | 關 | 代碼 Hook | h0, KeepCalling | - | 有靜態證據 |
| 6 | `CallVolumeBoost` | `CallVolumeBoost` | 增強通話輸入與輸出音量 | 關 | 代碼 Hook | CallNoiseCancellation, CallVolumeBoost, i, k, m | - | 有靜態證據 |
| 7 | `CallNoiseCancellation` | `CallNoiseCancellation` | Call input/output sensitivity and noise suppression | 關 | 代碼 Hook | CallNoiseCancellation, i, j, k, l | - | 有靜態證據 |
| 8 | `CallRecording` | `CallRecording` | 錄製 LINE 通話 | 關 | 代碼 Hook | CallNoiseCancellation, CallRecording, CallVolumeBoost, m | - | 有靜態證據 |
| 9 | `CallRealtimeTranscription` | `CallRealtimeTranscription` | 即時轉錄對方語音 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 10 | `CallTranscriptionOnlineRecognition` | `CallTranscriptionOnlineRecognition` | 使用線上語音辨識產生字幕（精確度優先） | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 11 | `CallTranscriptionFloatingWindow` | `CallTranscriptionFloatingWindow` | 以浮動視窗顯示字幕 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 12 | `CallTranscriptionAlwaysOn` | `CallTranscriptionAlwaysOn` | 通話字幕保持開啟 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 13 | `KeepCurrentCall` | `KeepCurrentCall` | 麥克風錯誤時不結束通話 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 14 | `ReturnToVoiceCall` | `ReturnToVoiceCall` | 在視訊與語音通話間切換 | 關 | 代碼 Hook | ReturnToVoiceCall | - | 有靜態證據 |
| 15 | `ConfirmVideoCallSwitch` | `ConfirmVideoCallSwitch` | Confirm before switching to video call | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 16 | `callTone` | `callTone` | 使用裝置來電鈴聲（非 root） | 關 | 非Root排除 | MiuixEmbedOptionsViewKt, RingTone | - | 排除 (非Root) |
| 17 | `MuteTone` | `MuteTone` | 靜音 LINE 來電鈴聲 (root) | 關 | 代碼 Hook | RingTone | - | 有靜態證據 |
| 18 | `DialTone` | `DialTone` | 關閉撥號等待音 | 關 | 代碼 Hook | RingTone | - | 有靜態證據 |
| 19 | `ringtonevolume` | `ringtonevolume` | 使用裝置鈴聲音量 | 關 | 代碼 Hook | RingTone | - | 有靜態證據 |
| 20 | `StopCallTone` | `StopCallTone` | 新增停止鈴聲按鈕 | 關 | 非Root排除 | MiuixEmbedOptionsViewKt, RingTone | - | 排除 (非Root) |
| 21 | `CallDisconnectTone` | `CallDisconnectTone` | 掛斷鈴聲 | 關 | 代碼 Hook | RingTone | - | 有靜態證據 |
| 22 | `Original_Tone` | `Original_Tone` | 使用系統鈴聲取代 LINE 鈴聲 | 關 | 代碼 Hook | Original_Tone | - | 有靜態證據 |

### 5.5 NOTIFICATIONS（通知過濾／快速已讀／快捷操作）（共 23 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `CansellNotification` | `CansellNotification` | 禁用除特定用戶名和群組名以外的通知 | 關 | 代碼 Hook | EmbedOptions, Notification_Customize | LINE映射 26.11.0 | 有映射證據 |
| 2 | `Disabled_Group_notification` | `MuteGroup` | 將您訂閱的群組的通知靜音 | 關 | 代碼 Hook | Disabled_Group_notification | - | 有靜態證據 |
| 3 | `PhotoAddNotification` | `PhotoAddNotification` | 通知顯示圖片預覽 | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, Notification_Customize | - | 有靜態證據 |
| 4 | `GroupNotification` | `GroupNotification` | 群組通知 | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, Notification_Customize | - | 有靜態證據 |
| 5 | `AddCopyAction` | `AddCopyAction` | 在通知中添加複製動作 | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, Notification_Customize | - | 有靜態證據 |
| 6 | `AddNotificationCallAction` | `AddNotificationCallAction` | Add voice call button to notifications | 關 | 代碼 Hook | Notification_Customize | - | 有靜態證據 |
| 7 | `AddOpenUrlAction` | `AddOpenUrlAction` | 在通知中加入開啟網址按鈕 | 關 | 代碼 Hook | Notification_Customize | - | 有靜態證據 |
| 8 | `YouTubeThumbnailNotification` | `YouTubeThumbnailNotification` | 在通知中顯示 YouTube 縮圖 | 關 | 代碼 Hook | Notification_Customize | - | 有靜態證據 |
| 9 | `FullTextNotification` | `FullTextNotification` | 顯示完整通知訊息（15.12.2 / 26.13.0） | 關 | 代碼 Hook | Notification_Customize | - | 有靜態證據 |
| 10 | `NotificationReaction` | `NotificationReaction` | 收到反應時通知 | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, NotificationReaction | - | 有靜態證據 |
| 11 | `CreateMarkAsCheck` | `CreateMarkAsCheck` | 通知上新增已讀按鈕 | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, Notification_Customize | - | 有靜態證據 |
| 12 | `CreateMarkAsCheck_Notification_delete` | `CreateMarkAsCheck_Notification_delete` | 點擊「標為已讀」時刪除通知 | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, Notification_Customize | - | 有靜態證據 |
| 13 | `CreateMarkAsCheck_Notification_Alldelete` | `CreateMarkAsCheck_Notification_Alldelete` | 點擊已讀後，自動清除所有通知。 | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, Notification_Customize | - | 有靜態證據 |
| 14 | `remove_reply_mute` | `removeReplyMute` | 移除通知「靜音聊天」選項 | 開 | 代碼 Hook | RemoveReplyMute | - | 有靜態證據 |
| 15 | `original_ID` | `original_ID` | 使用原始通知 ID（回覆錯誤將修復，但通知會被覆蓋） | 關 | 代碼 Hook | Notification_Customize | - | 有靜態證據 |
| 16 | `DisableSilentMessage` | `DisableSilentMessage` | 強制靜音訊息發出通知音 | 關 | 代碼 Hook | DisableSilentMessage | - | 有靜態證據 |
| 17 | `ForceLegacySilentMessage` | `ForceLegacySilentMessage` | Use legacy LINE Labs silent messages (26.13.0) | 開 | 代碼 Hook | ForceLegacySilentMessage | - | 有靜態證據 |
| 18 | `DisableNotificationAlbumAdd` | `DisableNotificationAlbumAdd` | 靜音相簿新增通知 | 開 | 代碼 Hook | DisableNotificationAlbumAdd, ModuleResourceBridge | - | 有靜態證據 |
| 19 | `CreatedMute` | `CreatedMute` | 通話通知新增靜音按鈕 | 關 | 代碼 Hook | CreateMute | - | 有靜態證據 |
| 20 | `CreateCallReply` | `CreateCallReply` | 在來電通知中新增回覆按鈕 | 關 | 代碼 Hook | Call_Reply | - | 有靜態證據 |
| 21 | `SystemForegroundService` | `SystemForegroundService` | LINE 背景常駐 | 關 | 代碼 Hook | SystemForegroundService | - | 有靜態證據 |
| 22 | `TokenGet` | `TokenGet` | 存取 Token 紀錄器 | 關 | 代碼 Hook | TalkBackUP_Restore_GMS, TokenGet | LINE映射 26.0.0 | 有映射證據 |
| 23 | `HexOutput` | `HexOutput` | SHA-1 簽章 HEX 紀錄 | 關 | 代碼 Hook | ModuleResourceBridge, TokenGet | LINE映射 26.0.0 | 有映射證據 |

### 5.6 PRIVACY（已讀控制／防收回／封鎖偵測）（共 17 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `prevent_mark_as_read` | `preventMarkAsRead` | 總是防止標記為已讀 | 關 | 代碼 Hook | PreventMarkAsRead, q, QuickToggleButton, x0 | - | 有靜態證據 |
| 2 | `PreventMarkAsRead_Setting` | `PreventMarkAsRead_Setting` | 排除指定聊天的未讀鎖定 | 關 | 代碼 Hook | EmbedOptions, ExtendedChatFolders, PreventMarkAsRead, PreventMarkAsRead_Setting, QuickToggleButton, x0 | LINE映射 26.11.0 | 有映射證據 |
| 3 | `MarkAsRead` | `MarkAsRead` | 查看時清除未讀徽章 | 關 | 代碼 Hook | ContextMenuInlineButtons, EmbedOptions, ExtendedChatFolders, k, l, MarkButton, PreventMarkAsRead, PreventMarkAsRead_Setting, q, QuickToggleButton, x0, y1 | LINE映射 26.11.0 | 有映射證據 |
| 4 | `MarkAsRead_Button` | `MarkAsRead_Button` | 建立標記到此已讀按鈕 | 關 | 代碼 Hook | ContextMenuInlineButtons, MarkButton | - | 有靜態證據 |
| 5 | `QuickToggleButton` | `QuickToggleButton` | 在聊天列表右上角＋選單加入「阻斷已讀」與「自動回覆」快速切換。 | 關 | 代碼 Hook | b0, h, l, QuickToggleButton, x0 | - | 有靜態證據 |
| 6 | `remove_keep_unread` | `removeKeepUnread` | 刪除聊天分頁右上角選單的「保持未讀」開關 | 關 | 代碼 Hook | KeepUnread, Keep_unread_PopupListView | - | 有靜態證據 |
| 7 | `Keep_UnreadLSpatch` | `KeepUnreadLSpatch` | 顯示 LsPatch 的保留未讀開關 | 關 | 非Root排除 | b0, KeepUnread, KeepUnreadLSpatch, Keep_unread_PopupListView, x0 | - | 排除 (非Root) |
| 8 | `Keep_unread_PopupListView` | `Keep_unread_PopupListView` | 在聊天列表新增保持未讀切換按鈕 | 關 | 代碼 Hook | b0, j, Keep_unread_PopupListView, x0 | - | 有靜態證據 |
| 9 | `ReadChecker` | `ReadChecker` | 檢查已發送訊息的讀者人數 | 關 | 代碼 Hook | ContextMenuInlineButtons, h, k, l0, miuix/MiuixDialogViews$readCheckerGroup$1$Content$1$1$loaded$1, miuix/MiuixDialogViews$readCheckerGroup$1$Content$1$1, miuix/MiuixDialogViews$readCheckerGroup$1, miuix/MiuixDialogViews, MiuixEmbedOptionsViewKt, q, ReadChecker, Read_Checker_Single | checked_data.db, LEINs_checked_data.db | 有靜態證據 |
| 10 | `ReadCheckerNewOption` | `ReadCheckerNewOption` | 查看整個群組的已讀狀態 | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, ReadChecker | checked_data.db, LEINs_checked_data.db | 有靜態證據 |
| 11 | `ReadCheckerSqliteUpdateCapture` | `ReadCheckerSqliteUpdateCapture` | 記錄已讀確認資料庫更新 | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, ReadChecker | checked_data.db, LEINs_checked_data.db | 有靜態證據 |
| 12 | `MySendMessage` | `MySendMessage` | 已讀確認中僅顯示自己的訊息 | 關 | 代碼 Hook | l0, MiuixEmbedOptionsViewKt | - | 有靜態證據 |
| 13 | `ReadCheckerChatdataDelete` | `ReadCheckerChatdataDelete` | 重置已讀資料按鈕（緊急用） | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, ReadChecker | checked_data.db, LEINs_checked_data.db | 有靜態證據 |
| 14 | `BlockCheck` | `BlockCheck` | 可能封鎖偵測 ⚠ | 開 | 代碼 Hook | BlockCheck, EmbedOptions, EmbedOptions_Option_showChatCheckListDialog, f, g | LINE映射 26.11.0 | 有映射證據 |
| 15 | `GiftBlockCheck` | `GiftBlockCheck` | 使用主題贈禮檢查封鎖 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 16 | `ReactionCount` | `ReactionCount` | 顯示反應數量徽章 | 關 | 代碼 Hook | ReactionList | - | 有靜態證據 |
| 17 | `ReactionList_db` | `ReactionList_db` | 詳細反應列表 | 關 | 代碼 Hook | b0, ContextMenuInlineButtons, k, q, ReactionList_db, t0 | - | 有靜態證據 |

### 5.7 THEME（主題替換／深色模式／自訂樣式）（共 12 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `DarkColor` | `DarkColor` | 純黑導覽列與 AMOLED 深色模式 | 關 | 代碼 Hook | DarkColor, Enable_Theme_Validation, MiuixEmbedOptionsViewKt, q, RemoveIcons | LINE映射 26.11.0, 26.0.0 | 有映射證據 |
| 2 | `DarkenLineDialogs` | `DarkenLineDialogs` | 將 LINE 標準對話框改為深色 | 關 | 代碼 Hook | LineDialogDarkTheme | - | 有靜態證據 |
| 3 | `DarkModSync` | `DarkModSync` | 將純黑暗模式與設備的黑暗模式同步 | 開 | 代碼 Hook | DarkColor, MiuixEmbedOptionsViewKt | LINE映射 26.11.0 | 有映射證據 |
| 4 | `Dark_Theme_Change` | `Dark_Theme_Change` | 將「黑色」主題替換為純黑模式 | 關 | 代碼 Hook | DarkColor, Dark_Theme_Change, EmbedOptions, Keep_unread_PopupListView, miuix/AlertDialog, RemoveIcons, TalkBackUpRestore, x0 | LINE映射 26.11.0, 26.0.0 | 有映射證據 |
| 5 | `WhiteToDark` | `WhiteToDark` | 套用深色主題 | 關 | 代碼 Hook | WhiteToDark | - | 有靜態證據 |
| 6 | `CustomThemeApply` | `CustomThemeApply` | Apply custom theme file | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 7 | `MainTabHeightChange` | `MainTabHeightChange` | 變更主分頁高度 | 關 | 代碼 Hook | EmbedOptions | LINE映射 26.11.0 | 有映射證據 |
| 8 | `Theme_free` | `Theme_free` | 主題免費化 | 關 | 代碼 Hook | Theme_free | - | 有靜態證據 |
| 9 | `SecondaryThemeStore` | `SecondaryThemeStore` | 在副裝置顯示主題商店 | 關 | 代碼 Hook | e2, f2, SecondaryThemeStore | - | 有靜態證據 |
| 10 | `Enable_Theme_Validation` | `Enable_Theme_Validation` | 啟用主題驗證 | 關 | 代碼 Hook | Enable_Theme_Validation | - | 有靜態證據 |
| 11 | `FiASubDeviceGateFalse` | `FiASubDeviceGateFalse` | 將副裝置偽裝成主裝置 | 關 | 代碼 Hook | hookFiASubDeviceGateFalse | - | 有靜態證據 |
| 12 | `Setting_Filter` | `Setting_Filter` | LINE 設定項目篩選 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |

### 5.8 BUTTONS（按鈕與手勢／快捷懸浮按鈕）（共 9 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `photoboothButtonOption` | `photoboothButtonOption` | 刪除 LINE 通話項目。 | 開 | 代碼 Hook | Removebutton | - | 有靜態證據 |
| 2 | `voiceButtonOption` | `voiceButtonOption` | 隱藏語音通話項目。 | 關 | 代碼 Hook | Removebutton | - | 有靜態證據 |
| 3 | `videoButtonOption` | `videoButtonOption` | 刪除群組內的視頻通話項目。 | 開 | 代碼 Hook | Removebutton | - | 有靜態證據 |
| 4 | `videoSingleButtonOption` | `videoSingleButtonOption` | 刪除個人聊天內的視頻通話項目。 | 開 | 代碼 Hook | Removebutton | - | 有靜態證據 |
| 5 | `FontChange` | `FontChange` | 將整個應用程式更改為自訂字體 | 開 | 代碼 Hook | FontChange | - | 有靜態證據 |
| 6 | `FontChange_Liff_Web` | `FontChange_Liff_Web` | 變更 LIFF 應用程式及 LINE 內建瀏覽器的字型。 | 開 | 代碼 Hook | FontChange | - | 有靜態證據 |
| 7 | `chat_ui_square_ai_summary_button` | `chat_ui_square_ai_summary_button` | 隱藏 AI 摘要按鈕 | 關 | 代碼 Hook | RemoveFlexibleContents | LINE映射 26.0.0, 26.11.0, 26.15.1 | 有映射證據 |
| 8 | `Disable_chat_ui_ai_talk_suggestion` | `Disable_chat_ui_ai_talk_suggestion` | 隱藏 AI 回覆建議 | 關 | 代碼 Hook | Disable_chat_ui_ai_talk_suggestion | LINE映射 26.0 | 有映射證據 |
| 9 | `Remove_chat_room_agent_i_entry` | `Remove_chat_room_agent_i_entry` | 隱藏聊天室 Agent i 項目 | 關 | 代碼 Hook | RemoveFlexibleContents | LINE映射 26.0.0, 26.11.0, 26.15.1 | 有映射證據 |

### 5.9 BROWSER（外部瀏覽器／深色網頁）（共 4 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `redirect_webview` | `redirectWebView` | 在外部瀏覽器中開啟連結 | 開 | 代碼 Hook | MiuixEmbedOptionsViewKt, RedirectWebView | LINE映射 26.14.0 | 有映射證據 |
| 2 | `open_in_browser` | `openInBrowser` | 在瀏覽器應用程式開啟 | 關 | 代碼 Hook | MiuixEmbedOptionsViewKt, RedirectWebView | LINE映射 26.14.0 | 有映射證據 |
| 3 | `web_dark` | `web_dark` | 將 LINE 內網頁改為深色顯示 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 4 | `remove_ads` | `removeAds` | 刪除廣告 | 開 | 代碼 Hook | RemoveAds | - | 有靜態證據 |

### 5.10 BACKUP（設定匯出／匯入與遷移）（共 4 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `TalkBackUpRestore` | `TalkBackUpRestore` | 聊天記錄備份與還原 | 關 | 代碼 Hook | c1, c2, g, g2, h, h0, i2, k2, l0, l2, m, m2, n2, o2, q, r1, t, TalkBackUpRestore, TalkBackUpRestoreLEINs, TalkBackUpRestoreLEINsListDialog, w | - | 有靜態證據 |
| 2 | `LEINsTalkBackUpRestore` | `LEINsTalkBackUpRestore` | LEINs 自有備份（實驗性） | 關 | 代碼 Hook | TalkBackUpRestoreLEINs | - | 有靜態證據 |
| 3 | `TalkBackUpCloud_Disableoverride` | `TalkBackUpCloud_Disableoverride` | 防止 LEINs 備份被覆蓋 | 關 | 代碼 Hook | TalkBackUpCloud_Disableoverride | - | 有靜態證據 |
| 4 | `Revanced_LINE_Talk_BackUP_Restore` | `GMSCore_LINE_Talk_BackUP_Restore` | 使用 GMS Core 進行聊天紀錄的備份與還原 | 關 | 代碼 Hook | TalkBackUpRestore, TalkBackUpRestoreLEINsListDialog, TalkBackUP_Restore_GMS | - | 有靜態證據 |

### 5.11 OTHER（應用行為／除錯日誌／系統進階）（共 20 項）

| 編號 | 設定鍵值 (Key) | 欄位 (Field) | UI 名稱 | 預設 | 類型 | 關聯 Hook 類別 / 進入點 | 依賴 / 限制 | 靜態證據狀態 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `location_google_play_services_fix` | `locationGooglePlayServicesFix` | Location Google Play services compatibility fix | 關 | 代碼 Hook | LocationGooglePlayServicesFix | - | 有靜態證據 |
| 2 | `removeOption` | `removeOption` | 停用 LINE 內設定面板 | 關 | 代碼 Hook | EmbedOptions | LINE映射 26.11.0 | 有映射證據 |
| 3 | `Stamp_Trial` | `Stamp_Trial` | 啟用貼圖試用 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 4 | `LypPremiumUnlock` | `LypPremiumUnlock` | 解鎖 LYP Premium 功能 | 關 | 代碼 Hook | LypPremiumUnlock | - | 有靜態證據 |
| 5 | `E2EE_Disable` | `E2EE_Disable` | ⚠ 停用端對端加密 | 關 | 代碼 Hook | E2EE_Disable | - | 有靜態證據 |
| 6 | `AutoUpDateCheck` | `AutoUpDateCheck` | 自動檢查 LEINs 更新 | 關 | 代碼 Hook | AutoUpdate | - | 有靜態證據 |
| 7 | `SonyLauncherCount` | `SonyLauncherCount` | Sony 啟動器徽章修正 | 關 | 非Root排除 | SonyLauncherCount | - | 排除 (非Root) |
| 8 | `SettingClick` | `SettingClick` | 從首頁按鈕區域開啟 LEINs 設定 | 關 | 非Root排除 | SettingCrash | - | 排除 (非Root) |
| 9 | `SettingsStore.KEY_SHARED_PREFERENCES_SETTINGS_MODE` | `SharedPreferencesSettingsMode` | SharedPreferences settings mode | 關 | 非Root排除 | EmbedOptions | LINE映射 26.11.0 | 排除 (非Root) |
| 10 | `Biometric_information` | `Biometric_information` | 啟用生物辨識解鎖（非 root） | 關 | 非Root排除 | Biometric_information | - | 排除 (非Root) |
| 11 | `AgeCheckSkip` | `AgeCheckSkip` | 跳過年齡驗證 | 關 | 代碼 Hook | AgeCheckSkip | - | 有靜態證據 |
| 12 | `ForceShowLineLabs` | `ForceShowLineLabs` | 強制顯示所有 LINE Lab 功能 | 關 | 代碼 Hook | ForceShowLineLabs, MessageEditHistory | LEINs_edit_history.db | 有靜態證據 |
| 13 | `output_communication` | `outputCommunication` | 將通訊內容輸出到日誌內（供開發人員使用） | 關 | 代碼 Hook | OutputRequest, OutputResponse | - | 有靜態證據 |
| 14 | `XposedLogToSaf` | `XposedLogToSaf` | 將 Xposed 日誌儲存到 SAF | 關 | 代碼 Hook | XposedLogToSaf | - | 有靜態證據 |
| 15 | `CrashLogToXposed` | `CrashLogToXposed` | 將當機日誌輸出至 Xposed | 開 | 代碼 Hook | CrashLogToXposed | - | 有靜態證據 |
| 16 | `BlockAllFileDelete` | `BlockAllFileDelete` | 阻止所有 File.delete() 呼叫 | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 17 | `SkipLineUenInitialization26` | `SkipLineUenInitialization26` | 略過 UEN 通知工作初始化（26.13.1） | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 18 | `SkipLineFtsInitialization26` | `SkipLineFtsInitialization26` | 略過 FTS 更新工作初始化（26.13.1） | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 19 | `LimitLineFtsHistoryToRecent26` | `LimitLineFtsHistoryToRecent26` | 將 FTS 歷史處理限制為最近 10,000 則訊息（26.13.1） | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |
| 20 | `SkipLineThemeInitialization26` | `SkipLineThemeInitialization26` | 略過主題初始化（26.13.1） | 關 | 未直接定位 | 無 (未直接定位) | - | 待深入追蹤 |

## 6. 尚未深入追蹤與未直接定位項目清單

### 6.1 本次靜態分析中尚未直接定位項目（26 項）
以下項目雖完整定義於 `LEINsOptions`，但在本次靜態全文掃描中未發現直觀的欄位讀取或 Hook 註冊點。可能原因包括：透過反射或動態字串鍵值比對讀取、位於反編譯跳過的異常方法內部、屬於集中迭代處理之選項，或是預留開發中之開關：

| 序號 | 設定鍵值 (Key) | 分類 | 欄位 | UI 說明摘要 | 分析研判 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | `remove_Services` | HOME | `removeAllServices` | 移除主畫面服務列中的所有捷徑圖示。 | 舊版佈局開關，新版可能改由 Home26 模組統一比對處理 |
| 2 | `web_dark` | BROWSER | `web_dark` | 對 LINE 內建瀏覽器與 LIFF WebView 頁面套用深色樣式。 | 未偵測到直接欄位存取 |
| 3 | `CustomThemeApply` | THEME | `CustomThemeApply` | Applies a custom LINE theme file named theme from the LEINs settings folder. Also checks the dark-theme product folder for compatibility with the old implementation. | 未偵測到直接欄位存取 |
| 4 | `remove_recommendation` | HOME | `removeRecommendation` | 移除主頁分頁中顯示的服務推薦卡片。 | 舊版佈局開關，新版可能改由 Home26 模組統一比對處理 |
| 5 | `GiftBlockCheck` | PRIVACY | `GiftBlockCheck` | 在 LINE 15.12.2、26.11.0 與 26.13.0，可用任意主題或貼圖檢查贈禮資格。顯示已擁有商品的對象會加入 Embed 封鎖名單並在名稱加上警告。對方確實擁有商品時也會得到相同結果，因此無法確定。 | 未偵測到直接欄位存取 |
| 6 | `Remove_chat_ui_camera_button` | CHAT | `Remove_chat_ui_camera_button` | 隱藏聊天室中顯示的相機按鈕。 | 未偵測到直接欄位存取 |
| 7 | `Remove_chat_ui_gallery_button` | CHAT | `Remove_chat_ui_gallery_button` | 隱藏聊天室中顯示的相簿按鈕。 | 未偵測到直接欄位存取 |
| 8 | `ConfirmMessageForward` | CHAT | `ConfirmMessageForward` | 轉傳訊息前顯示所選對象名稱並要求確認。支援 LINE 15.12.2、26.11.0 與 26.13.0。 | 未偵測到直接欄位存取 |
| 9 | `ConfirmPollLiffAnnouncementRegistration` | CHAT | `ConfirmPollLiffAnnouncementRegistration` | Shows a confirmation dialog when selecting Register as announcement in the poll LIFF screen. | 未偵測到直接欄位存取 |
| 10 | `MessageSend` | CHAT | `MessageSend` | 可從聊天畫面預約傳送文字、圖片、影片和檔案。通常會在設定時間傳送；若 LINE 位於背景，則會在收到下一則 LINE 通知時傳送逾期項目。LINE 被強制停止時無法傳送。 | 未偵測到直接欄位存取 |
| 11 | `GroupInviteReject` | CHAT | `GroupInviteReject` | Adds Invite reject to group chat menus. Enable it here, then choose friends from the group menu and turn it on per group. | 未偵測到直接欄位存取 |
| 12 | `GigaFileUpload` | CHAT | `GigaFileUpload` | 在聊天室加入 GigaFile 按鈕，可將照片、影片與一般檔案以單次串流上傳，並把分享網址傳送至目前聊天室。達到每日影片上限時也會提供此功能。 | 未偵測到直接欄位存取 |
| 13 | `ProtectChatMedia` | CHAT | `ProtectChatMedia` | 適用於 LINE 26.11.0 以上及 Basic 以上方案。阻止 LINE 的聊天媒體管理器刪除快取訊息內容，包括原始照片與影片。已刪除訊息或聊天室的媒體可能仍會保留，儲存空間用量將持續增加。 | 檔案管理攔截開關 (可能位於原生層或動態代理) |
| 14 | `CallRealtimeTranscription` | CALL | `CallRealtimeTranscription` | 僅使用 Android 裝置端語音辨識轉錄對方的聲音，並在通話畫面顯示字幕。需要 Android 13 以上版本及所選語言的辨識模型。 | 未偵測到直接欄位存取 |
| 15 | `CallTranscriptionOnlineRecognition` | CALL | `CallTranscriptionOnlineRecognition` | 將字幕方式從裝置端辨識改為 Android 可連線的語音辨識服務。可能提升準確度，但需要網路連線，且音訊可能會傳送至辨識服務。預設為關閉。 | 未偵測到直接欄位存取 |
| 16 | `CallTranscriptionFloatingWindow` | CALL | `CallTranscriptionFloatingWindow` | 以系統浮動視窗顯示字幕，離開 LINE 後仍可顯示在其他應用程式上方。需要授予 LEINs「顯示在其他應用程式上層」權限，字幕可拖曳移動。預設為關閉。 | 未偵測到直接欄位存取 |
| 17 | `CallTranscriptionAlwaysOn` | CALL | `CallTranscriptionAlwaysOn` | 偵測到通話音訊時自動開始字幕，通話結束時停止，下一次通話再自動開始。若在通話中用麥克風按鈕關閉，該次通話不會自動重新開啟。預設為關閉。 | 未偵測到直接欄位存取 |
| 18 | `KeepCurrentCall` | CALL | `KeepCurrentCall` | 手機通話或其他通話應用程式暫時取得麥克風時，防止目前的 LINE 通話因音訊裝置錯誤而自動中斷。 | 未偵測到直接欄位存取 |
| 19 | `ConfirmVideoCallSwitch` | CALL | `ConfirmVideoCallSwitch` | Shows a confirmation dialog before the VIDEO button switches an active voice call to video. | 未偵測到直接欄位存取 |
| 20 | `Stamp_Trial` | OTHER | `Stamp_Trial` | 解鎖授權用的貼圖試用輔助功能。請在啟用解鎖授權後使用。 | 貼圖試用授權輔助開關 (可能僅為 UI 狀態旗標) |
| 21 | `Setting_Filter` | THEME | `Setting_Filter` | 可選擇 LINE 主設定中要顯示的項目。新偵測到的項目會自動加入。 | 未偵測到直接欄位存取 |
| 22 | `BlockAllFileDelete` | OTHER | `BlockAllFileDelete` | 適用於 LINE 26.11.0 以上及 Basic 以上方案。阻止 LINE 透過 java.io.File.delete() 刪除任何檔案。暫存與無用檔案也會保留，儲存空間用量可能增加，部分 LINE 操作可能無法正常完成。 | 檔案管理攔截開關 (可能位於原生層或動態代理) |
| 23 | `SkipLineUenInitialization26` | OTHER | `SkipLineUenInitialization26` | 略過 LINE 26.13.1 啟動時的 Universal Event Notification 工作註冊。事件相關背景通知可能停止運作。預設關閉；變更後請強制停止並重新開啟 LINE。 | LINE 26.13.1 排程略過相關 (可能於未反編譯之排程邏輯或反射執行) |
| 24 | `SkipLineFtsInitialization26` | OTHER | `SkipLineFtsInitialization26` | 略過 LINE 26.13.1 啟動時的聊天搜尋 FTS 定期維護工作排程。聊天搜尋結果可能變舊。預設關閉；變更後請強制停止並重新開啟 LINE。 | LINE 26.13.1 排程略過相關 (可能於未反編譯之排程邏輯或反射執行) |
| 25 | `LimitLineFtsHistoryToRecent26` | OTHER | `LimitLineFtsHistoryToRecent26` | 保留 LINE 資料庫管理器，只在 chat_history 很大時將 FTS 來源掃描限制為最近 10,000 筆；較小的資料庫不變。重建 FTS 後，較舊訊息可能不在搜尋範圍內。略過 FTS 更新工作初始化時此選項不生效。預設關閉。 | LINE 26.13.1 排程略過相關 (可能於未反編譯之排程邏輯或反射執行) |
| 26 | `SkipLineThemeInitialization26` | OTHER | `SkipLineThemeInitialization26` | 略過 LINE 26.13.1 啟動時的 LoadThemeTask。可能顯示先前、快取或預設主題，部分畫面顏色可能不一致。預設關閉；變更後請強制停止並重新開啟 LINE。 | LINE 26.13.1 排程略過相關 (可能於未反編譯之排程邏輯或反射執行) |

### 6.2 存在反編譯錯誤／需進一步動態驗證之模組
以下模組在靜態反編譯時存在 JADX 指令跳過（Method Dump Skipped）或型別異常，其實際行為須在實機或 Smali 層進一步驗證：

1. `Notification_Customize.java`（通知客製化）：方法 `a(...)` 包含 1,225 條指令未還原，推測透過底層 SQLite 直接攔截並重構 Android 系統通知。
2. `ReadChecker.java`（已讀檢查器）：方法 `D(...)` 包含 937 條指令未還原，推測涉及與 `checked_data.db` 本地資料庫之比對運算。
3. `RemoveFlexibleContents.java`：匿名內部類別 7 之 `beforeHookedMethod` 跳過，為Android View.onAttachedToWindow的原生視圖ID過濾；已由主代理查原DEX補核，不是Compose節點過濾。
4. `Constants.java`（`initializeContextMenuShowClassHook`）：268 條指令跳過，採反射輪詢長按選單類別。

## 7. 架構統計與異動路徑彙整

### 7.1 功能分類統計

| 分類代碼 | 說明 | 選項總數 | 代碼 Hook | 資源 Hook | 雙重 Hook | 未直接定位 | 非 Root 排除 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| HOME | HOME | 22 | 14 | 0 | 6 | 2 | 0 |
| CHAT_LIST | CHAT_LIST | 18 | 14 | 0 | 4 | 0 | 0 |
| CHAT | CHAT | 30 | 22 | 0 | 0 | 8 | 0 |
| CALL | CALL | 22 | 14 | 0 | 0 | 6 | 2 |
| NOTIFICATIONS | NOTIFICATIONS | 23 | 23 | 0 | 0 | 0 | 0 |
| PRIVACY | PRIVACY | 17 | 15 | 0 | 0 | 1 | 1 |
| THEME | THEME | 12 | 10 | 0 | 0 | 2 | 0 |
| BUTTONS | BUTTONS | 9 | 9 | 0 | 0 | 0 | 0 |
| BROWSER | BROWSER | 4 | 3 | 0 | 0 | 1 | 0 |
| BACKUP | BACKUP | 4 | 4 | 0 | 0 | 0 | 0 |
| OTHER | OTHER | 20 | 10 | 0 | 0 | 6 | 4 |
| **總計** | **全部功能** | **181** | **138** | **0** | **10** | **26** | **7** |

### 7.2 異動檔案彙整

本盤點工作嚴格遵守非關鍵路徑原則，未修改應用原始碼目錄（`app/`）、建置腳本（`scripts/`）、Todoist 或追蹤檔案（`work/tracking.json`）。僅交付下列研究文件：

- **主報告檔案**：[ROOT_FEATURE_INVENTORY.md](F:/1.Github/PrivateProject/CleverLine/docs/research/privatelein-10.3.5/ROOT_FEATURE_INVENTORY.md)
- **輔助資料**：[root-features.json](F:/1.Github/PrivateProject/CleverLine/docs/research/privatelein-10.3.5/root-features.json)（結構化完整 JSON 紀錄，便於程式化檢索）
- **中間分析產物**：保留於隔離目錄 `work/reference/privatelein-10.3.5/inventory-work/`