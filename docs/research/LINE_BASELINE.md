# LINE 研究基準

2026-10-30（Asia/Taipei），從使用者指定的已連線裝置唯讀取得安裝套件；未存取帳戶、聊天資料，未安裝、重啟應用或改變裝置設定。

| 項目 | 實際證據 |
| --- | --- |
| 套件 | `jp.naver.line.android` |
| 版本 | `26.17.0` / `261700167`，Google Play |
| 裝置 | A142，Android 16 / API 36，arm64-v8a |
| base.apk SHA-256 | `f088d7dde3b7d1768b2cbfddcc404d156ca85d84eddbe3c6d11ba246672b3c9c` |
| arm64 split SHA-256 | `7d3fa495c6133831d34cde806fe25205b41305940f06e512c876c9cb7848dfc9` |
| xxhdpi split SHA-256 | `aa1ee42a503cea44f35d939db1f0d8ecff6e18fa3a123a063d4f7b065b2468e7` |
| API 33+ 簽章 SHA-256 | `e6e8036e01234e919fbe9cf9ea5d210435cfc0542328641aa70a018f52f63cf8` |
| 舊簽章 SHA-256 | `e682fe0bcd60907dfed515e0b8a4de03aa1c281d111a07833986602b6098afd2` |

## 第二樣本：LINE 26.7.0

2026-10-31使用者確認兩版皆會測試，並連線另一設備授權取得安裝套件。透過ADB唯讀複製安裝目錄的base.apk；沒有讀取聊天／帳戶資料、安裝、重啟或變更設備設定。本機與先前連線A142只有26.17；公開下載嘗試遭HTTP403後，改用此授權設備來源。

| 項目 | 實際證據 |
| --- | --- |
| 版本 | `26.7.0` / `260700162`；dumpsys與實際APK manifest一致 |
| 設備回報型號 | Pixel 7 Pro；僅記錄ADB回報，非硬體身分驗證 |
| base.apk | `work/samples/line-26.7.0/base.apk`，166,127,320 bytes |
| SHA256 | `460760e7023c2caf944bd80425fc2f2654aabb6260e548fc2146e76b2c9acf13` |
| API33+ signer | `e6e8036e01234e919fbe9cf9ea5d210435cfc0542328641aa70a018f52f63cf8`，與26.17一致；v3/v3.1驗證通過 |
| Labs原版DEX | 11項契約通過；`work/analysis/labs-dex-line26.7-v0.3.0.txt` |
| 首頁原生資源 | 21個精確selector存在；`work/analysis/home-resources-line26.7-v0.3.0.json` |

此樣本不等於先前日誌的runtime版本資訊已被驗證：該日誌顯示極大versionCode，這次簽章APK與Package Manager實際版本碼為260700162。聊天功能需依兩版各自的原DEX契約核對，不能沿用26.17混淆名稱當作26.7相容證據；實機效果仍由使用者驗收。

## Labs 入口與原生介面

`classes10.dex` 中的 `com.linecorp.line.settings.lab.LineUserLabSettingsFragment` 繼承 `com.linecorp.line.settings.base.LineUserSettingItemListFragment`，宣告 `onViewCreated(android.view.View, android.os.Bundle)`，方法先執行父類初始化。因此首版僅在這個具名頁面的初始化完成後插入自己的設定列，不修改原本 adapter、實驗功能資料、ViewModel 或點擊處理。

原生 `line_user_settings_fragment` 是 ConstraintLayout，`setting_list` RecyclerView 的 topToBottom 連接到 `header_barrier`，bottomToBottom 連接父容器。首版把一列原生 Labs 版型放在標頭下、清單上，再將清單頂部約束接到該列；其餘項目與導覽維持原流程。這一列固定在清單上方，不會跟著清單滾動；橫向與大字體需實機確認可用空間。

| 資源名稱 | 樣本 ID | 用途 |
| --- | --- | --- |
| layout/line_user_settings_lab_feature_item | `0x7f0e052c` | 直接由 LINE 的 inflater/context 載入 |
| id/setting_title_accessibility_wrapper | `0x7f0b2277` | 原生可點擊標題區 |
| id/setting_title | `0x7f0b2276` | 原生 17sp 粗體文字 |
| id/setting_description | `0x7f0b2226` | 原生 13sp 說明文字 |
| id/setting_switch | `0x7f0b2270` | 原生 CheckedTextView/checkMark |
| id/header_barrier | `0x7f0b1104` | 標頭下界 |
| id/setting_list | `0x7f0b2240` | 原本的實驗功能清單 |

執行時依名稱查資源，不硬編上述數值 ID。`primaryText`、`septenaryNeutralFill` 及勾選圖示由 LINE 版型提供，含夜間資源；實際主題效果仍須實機驗收。

樣本驗證曾發現 AndroidX 的 LayoutParams 類別／欄位已混淆（此版為 `ConstraintLayout$b`，不是 `$LayoutParams`），直接反射 `topToBottom` 會失敗。因此執行時先讀真正的宿主 XML，核對 `setting_list` 的 topToBottom 為 `header_barrier`、bottomToBottom 為父容器；再由實際參數中唯一等於該 header ID 的公開可寫 int 欄位定位錨點。缺少或多個候選都停止插入。新增列沿用原 XML 的 match_parent／wrap_content 參數，不依賴混淆欄位名稱。單元測試涵蓋歧義、缺失、靜態／不可寫欄位、繼承及還原。

## 相容策略與證據界線

- 第一份樣本是 26.17.0；僅有此版本的靜態證據，尚無注入成功或跨版成功證據。
- 沿用具名 Fragment 與標準生命週期方法，資源以名稱解析，檢查實際元件類型與約束，允許結構相同的後續版本嘗試載入。這是相容策略，不是保證未來每版都支援。
- 先核對 LINE 套件及正式簽章，缺少類別、資源、元件或預期約束時只記錄診斷並跳過；不猜測混淆類別、不全域攔截所有頁面。
- 插入失敗時移除新增列並還原清單頂部約束。反覆回到同一個 view 時不重複插入。
- 每次 LINE 更新需重新取得樣本，驗證 Labs 路徑、資源結構、日夜主題、設定保存及原功能回歸。未來若 Labs 被移除，需另行決定 LINE 內的新入口。
- 參考模組尚未收到；尚未研究其功能、授權或實作，也尚未加入清理／額外功能。

本機原始證據保存在 Git 排除的 `work/samples/line-26.17.0/` 與 `work/analysis/`，不將原版 APK 或反編譯內容納入來源交付。

## 方法參考

- [Xposed 官方開發流程](https://github.com/rovo89/XposedBridge/wiki/Development-tutorial)：首版使用 legacy API 82，保留 `assets/xposed_init` 與 manifest module metadata；未混用 modern API 入口。
- [XposedHelpers 官方 API](https://api.xposed.info/reference/de/robv/android/xposed/XposedHelpers.html)：只 hook 已驗證的方法簽名。
- [JADX 官方說明](https://github.com/skylot/jadx)：本機 1.5.6，配合 dexlib2 方法參照與 Android SDK aapt2/apksigner 核對，反編譯 Java 不視為完整原始碼。
- [Android Context / SharedPreferences](https://developer.android.com/reference/android/content/Context)：使用 LINE 私有設定檔，不另建跨程序橋接或外部設定頁。
