0.3.0的標頭入口研究保留為歷史；0.3.1已改為[聊天室選單入口](CHAT_PRIVACY_MENU.md)，面板樣式與返回繼續沿用。

# CleverLine 對話視窗隱私控制項設計與實作研究 (LINE 26.17.0 / 26.7.0)

## 1. 入口與版型

聊天室標頭提供逐對話設定，採用兩版已核對的原生元件與聊天請求契約：
- **全螢幕 Dialog 視窗尺寸修正**：參照 Labs 設定機制，在 `dialog.show()` 後明確調用 `window.setLayout(MATCH_PARENT, MATCH_PARENT)`，防止 0 高度 weighted scroll 於特定情境下不可見；配置 `decorFitsSystemWindows(false)`、系統狀態列外觀（`setSystemBarsAppearance`）及 transparent 背景，並於 `onDismiss` 與例外區段清理。
- **列元件佈局與 48dp 觸控目標修正**：複用 `line_user_settings_lab_feature_item` 時，採逆向（reverse）遍歷安全移除裝飾性子項；將 48dp 最小高度與 Checkable 點擊/無障礙目標直接賦予**整列（Whole row）**，而非標題外框（避免產生過大垂直空白）。
- **原生 Context 與文字顏色繼承**：頂部 Header 標題與返回箭頭一律使用宿主文字顏色（`headerTitle.getTextColors()`）；總開關提示與功能描述繼承自原生列之 `setting_description` 文字顏色，不使用 Android 預設顏色。
- **純白話繁中限制說明與指定命名**：
  - 功能名稱採用指定名稱：『避免顯示已讀』與『避免回收訊息』。
  - 『避免顯示已讀』說明文字修正為：「不向對方送出已讀標記。關閉後再次閱讀時，先前訊息也可能顯示已讀。」（未支援版本顯示：「目前 LINE 環境無法使用此功能。」）。
  - 『避免回收訊息』說明文字為：「保留對方收回的訊息。僅保留開啟後接收的訊息，無法復原開啟前已收回之訊息。」（未支援版本顯示：「目前 LINE 環境無法使用此功能。」）。
  - 總開關提示為極簡純文字：「CleverLine 總開關目前處於關閉狀態，請至 LINE Labs 開啟後生效。」移除所有 Emoji、英文術語及自創卡片樣式。
- **純正規 Chat ID 解析**：`resolveChatId` 僅自 Intent Extra `"chatHistoryRequest"` 讀取正規 `com.linecorp.line.chat.request.ChatHistoryRequest`（驗證類別全名與 `getChatId()`），移除所有推測性 Extra、URI 及 ViewModel 欄位；驗證 `isSupportedChatId`（`^[ucr][0-9a-f]{32}$`），不支援即 Fail-Closed。
- **不可修改宿主狀態與 onNewIntent 映射**：`onNewIntent` 絕不調用 `activity.setIntent`（避免污染宿主內部狀態）；採用 `WeakHashMap<Activity, String>` 維護各 Activity 當前對話，每次刷新或點擊皆自映射讀取，並在 `onNewIntent` 時自動關閉舊對話框。
- **僅關閉所屬對話框**：`dismissOwnerDialog(activity)` 僅在 `activeDialog` 之 `ownerActivity == activity` 時執行關閉，避免誤關其他視窗。
- **直接調用無反射**：直接調用同套件之 `ReadReceiptBlocker.isAvailable()` 與 `UnsendBlocker.isAvailable()`，日誌僅記錄例外類別名稱。全檔精簡為 380 行。

---

## 2. 驗證樣本基準與簽章比對

| 項目 | LINE 26.17.0 樣本 | LINE 26.7.0 樣本 |
| :--- | :--- | :--- |
| **檔案路徑** | `work/samples/line-26.17.0/base.apk` | `work/samples/line-26.7.0/base.apk` |
| **版本名稱 / 代碼** | `26.17.0` / `261700167` | `26.7.0` / `260700162` |
| **SHA-256** | `f088d7dde3b7d1768b2cbfddcc404d156ca85d84eddbe3c6d11ba246672b3c9c` | `460760e7023c2caf944bd80425fc2f2654aabb6260e548fc2146e76b2c9acf13` |
| **簽署證書 SHA-256** | `e6e8036e01234e919fbe9cf9ea5d210435cfc0542328641aa70a018f52f63cf8` | `e6e8036e01234e919fbe9cf9ea5d210435cfc0542328641aa70a018f52f63cf8` |
| **對話 Activity** | `jp.naver.line.android.activity.chathistory.ChatHistoryActivity` | `jp.naver.line.android.activity.chathistory.ChatHistoryActivity` |

---

## 3. 生命週期 Hook 與架構整合

### 3.1 進入點與 onNewIntent 委派
- **`ChatHistoryActivity.onCreate(Bundle)`**：
  - 驗證宿主簽署證書（`LineIdentity.verify(activity)`）。
  - 解析 Chat ID 並記錄至 `currentChats` 映射。
  - 註冊 `Application.ActivityLifecycleCallbacks`（`onActivityResumed` 時刷新按鈕；`onActivityDestroyed` 時自映射移除並調用 `dismissOwnerDialog(activity)`）。
- **`onNewIntent(Intent)`**：
  - 沿 `ChatHistoryActivity` 繼承鏈向上尋訪宣告 `onNewIntent(Intent)` 之類別進行 Hook。
  - 執行時調用 `dismissOwnerDialog(activity)`。
  - **不調用 `activity.setIntent`**，僅自新傳入之 Intent 解析 Chat ID 並更新 `currentChats` 映射，隨後刷新按鈕。

### 3.2 標頭按鈕綁定與防覆寫機制
- 標頭鎖定原生 ID `chat_ui_main_header` 及類別 `com.linecorp.line.chat.ui.resources.message.header.ChatHistoryHeader`。
- 插槽優先檢查 `id/far_left_header_button`，次選 `id/left_header_button`（型別必須為 `jp.naver.line.android.common.view.header.HeaderButton`）。
- **防覆寫檢驗**：若插槽內部 `header_button_layout` 為 `VISIBLE` 且其文字不是 `"CleverLine"`，代表宿主正在使用，絕不覆寫。
- 點擊事件從 `currentChats` 取回當前對話，若通過 `isSupportedChatId` 即開啟 Dialog。

---

## 4. 全螢幕 Dialog 與列元件實作

### 4.1 Dialog 視窗架構（完全鏡像 LabsSettings）
- 使用 `Dialog(context)`，以 `common_header` 作為頂部標題列，返回鍵具備 48dp 最小觸控目標。
- 背景使用 LINE `primaryBackground` 的不透明設定頁表面，避免透明聊天標頭讓對話內容穿透。
- **視窗尺寸確保**：於 `dialog.show()` 後執行 `window.setLayout(MATCH_PARENT, MATCH_PARENT)` 與 `requestApplyInsets()`，防止 0 高度 weighted scroll 隱形。
- 註冊 `setOnDismissListener` 清除全域參考。

### 4.2 緊湊原生存取列
- 複用 `line_user_settings_lab_feature_item`，逆向移除裝飾性子項。
- 整列內邊距設為 12dp，整列設定 `setMinimumHeight(48dp)`、`setClickable(true)`、`setFocusable(true)` 與 Checkable 無障礙委派。
- 標題與描述顏色繼承自原生元件，不依賴 Android 預設值。

---

## 5. 雙版本靜態驗證報告（78 項斷言全數通過）

撰寫靜態驗證工具 `scripts/VerifyChatUiDex.java`，直接針對 26.17.0 與 26.7.0 原始 APK 進行深度斷言檢查：

```bash
& 'C:/Program Files/Android/Android Studio/jbr/bin/java.exe' -Xmx3g \
  -cp 'F:/1.Github/PrivateProject/CleverOwl/work/tools/jadx-1.5.6/lib/jadx-1.5.6-all.jar;scripts' \
  VerifyChatUiDex
```

### 執行輸出：
```
Verifying APK: work\samples\line-26.17.0\base.apk
Verifying APK: work\samples\line-26.7.0\base.apk
PASS: All 78 assertions verified across 2 APK(s)
```

### 涵蓋之 78 項斷言清單（每版本各 39 項）：
1. `ChatHistoryActivity` 類別存在於 DEX。
2. `ChatHistoryActivity.onCreate(Bundle)` 方法存在且簽章正確。
3. `ChatHistoryActivity` 繼承鏈定義 `onNewIntent(Intent)` 回調契約。
4. `ChatHistoryRequest` 類別存在於 DEX。
5. `ChatHistoryRequest.getChatId()` 方法存在且傳回 `String`。
6. `ChatHistoryRequest.isGroup()` 方法存在且傳回 `boolean`。
7. `ChatHistoryRequest.chatId` 欄位存在。
8. `ChatHistoryRequest.isGroup` 欄位存在。
9. Intent 解析器類別存在（26.17 為 `Ln41/c;`，26.7 為 `Lqt0/c;`）。
10. Intent 解析器方法 `a(Intent)` 傳回 `ChatHistoryRequest`。
11. `Header` 類別存在於 DEX。
12. `Header` 繼承自 `android.widget.LinearLayout`。
13. `ChatHistoryHeader` 類別存在於 DEX。
14. `ChatHistoryHeader` 繼承自 `Header`。
15. `HeaderButton` 類別存在於 DEX。
16. `HeaderButton` 繼承自 `android.widget.LinearLayout`。
17. `HeaderButton.setButtonLabel(CharSequence)` 存在。
18. `HeaderButton.setButtonVisibility(int)` 存在。
19. `HeaderButton.setButtonOnClickListener(OnClickListener)` 存在。
20. `HeaderButton.setButtonContentDescription(String)` 存在。
21. `HeaderButton.getTextView()` 存在且傳回 `TextView`。
22. `HeaderButton.getImageView()` 存在且傳回 `TintableDImageView`。
23. `HeaderButton.getLayout()` 存在且傳回 `View`。
24. 實體檔案 `res/layout/chat_ui_history_main.xml` 存在於 APK ZIP。
25. 實體檔案 `res/layout/common_header.xml` 存在於 APK ZIP。
26. 實體檔案 `res/layout/common_header_buttonview.xml` 存在於 APK ZIP。
27. 實體檔案 `res/layout/line_user_settings_lab_feature_item.xml` 存在於 APK ZIP。
28. `resources.arsc` 檔案存在於 APK 中。
29. 資源名稱 `chat_ui_main_header` 存在於字串表。
30. 資源名稱 `far_left_header_button` 存在於字串表。
31. 資源名稱 `left_header_button` 存在於字串表。
32. 資源名稱 `header_button_text` 存在於字串表。
33. 資源名稱 `header_button_img` 存在於字串表。
34. 資源名稱 `header_button_layout` 存在於字串表。
35. 資源名稱 `chat_ui_history_main` 存在於字串表。
36. 資源名稱 `common_header` 存在於字串表。
37. 資源名稱 `line_user_settings_lab_feature_item` 存在於字串表。
38. 資源名稱 `primaryBackground` 存在於字串表。
39. 資源名稱 `defaultText` 存在於字串表。

---

## 6. 交付檔案

- [ChatPrivacyControls.java](app/src/main/java/tw/orstudio/cleverline/ChatPrivacyControls.java)：精簡原生對話隱私控制項實作檔（原生列、當前聊天識別與視窗清理；javac 編譯通過）。
- [VerifyChatUiDex.java](scripts/VerifyChatUiDex.java)：雙版本（26.17.0 / 26.7.0）DEX 結構、onNewIntent 回調契約、ZIP 佈局檔與資源表之靜態斷言工具（78 項斷言雙版本全數通過）。
- [CHAT_PRIVACY_UI.md](docs/research/CHAT_PRIVACY_UI.md)：完整架構研究、審查修正說明與驗證證據文件。
整合補強：首次入口為未知聊天時仍註冊銷毀清理，後續正規新請求可更新；新Intent重新驗證宿主，不修改宿主Intent。只有可見文字仍屬CleverLine且原生圖示未顯示才重用既有槽，避免宿主重新綁定後覆寫原生圖示。整列有標題與說明的無障礙名稱；偏好寫入成功才改勾選，寫入例外留原值並僅記錄例外類型。跨Activity開啟會先關閉前一個設定視窗，防止遺失owner。
