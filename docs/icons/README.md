# LINE Native Icon Catalog (LINE 原生圖標目錄)

本目錄為 CleverLine 專案之 LINE 原生 Drawable 資源庫，整合 LINE 26.17.0 與 LINE 26.7.0 之全部可繪資源，供開發者直接查閱、預覽並選取徽章 (Badges)、原生選單 (Native Menus)、已讀標記、收回標記與點對點加密 (E2EE) 鎖定等圖標。

## 交付檔案清單

- **離線瀏覽目錄 (單檔自包含)**：[index.html](index.html) (~16.52 MiB)
  - 包含全部 8,377 項資源索引，5,662 個可預覽圖標（2,403 個向量圖標與 3,259 個點陣圖標）皆以獨立 Document Context 的 Data URI 渲染，杜絕向量 clipPath / gradient ID 跨圖標污染。
  - 向量內部定義之 clipPath 與 gradient ID 皆以資源名稱唯一前綴（如 `chat_ui_context_unsend_clip_1`），確保立即可用且無碰撞。
  - 無須架設本機 Web Server，以瀏覽器直接點擊 `file:///` 開啟即可離線使用，無跨域 (CORS) 阻擋。
  - 預設首頁檢視已設為「精選常用徽章與選單 (雙版本皆有且可預覽)」，自動過濾內部 `$` 拆分資產與空白動畫向量，並提供一鍵「全部資源」清除篩選。
  - 候選清單提供一鍵「複製候選名稱」，直接複製純資源名稱文字（每行一個），便利開發者選取；詳細視窗提供 `context.resources.getIdentifier(...)` 宿主參照代碼。
- **完整詮釋資料庫**：[catalog.json](catalog.json) (~16.49 MiB)
- **統計快照摘要**：[summary.json](summary.json)
- **生成腳本**：[scripts/build_icon_catalog.py](../../scripts/build_icon_catalog.py:1)
- **網頁範本**：[scripts/icon_catalog_template.html](../../scripts/icon_catalog_template.html:1)
- **離線交付壓縮檔**：[dist/LINE-icon-catalog-20261106.zip](../../dist/LINE-icon-catalog-20261106.zip:1) (~15.15 MiB)

## 候選資源概覽與可用性說明 (Candidate Overview & Usability Boundary)

目錄中收錄雙版本全部 8,377 項 Drawable 條目，但**並非所有資源皆適合作為外掛獨立圖標**。資源分為三大層級：

### 1. 核心精選候選圖標 (Curated Candidates · ~140 項)
專為 CleverLine 首頁精簡、聊天隱私選單、收回防護與已讀控制設計之高價值圖標：
- **點對點加密 (E2EE) 與安全鎖定**：`chat_ui_ic_e2ee_receive_lock`, `chat_ui_ic_e2ee_send_lock`, `header_img_e2ee_x`, `setting_ic_security`, `home_tab_ic_safety_check`, `passcode_img_code_on`, `passcode_img_code_off`, `premium_backup_ui_setting_backup_history_protect`, `adx_ic_passkey`
- **已讀 / 未讀標記與眼睛圖標**：`chat_tab_ui_header_plusmenu_mark_read`, `chat_ui_bubble_system_unread`, `camera_beauty_eye_normal`, `camera_beauty_eye_selected`, `camera_slider_beauty_eye`
- **訊息收回 / 復原 / 刪除**：`chat_ui_context_unsend`, `pay_ui_scanner_icon_trash_vector`, `picker_gallery_edit_trash_2`, `album_ic_delete_normal`, `gallery_header_ic_undo_normal`
- **原生選單與操作項**：`abc_ic_menu_overflow_material`, `abc_ic_menu_copy_mtrl_am_alpha`, `abc_ic_menu_cut_mtrl_alpha`, `abc_ic_menu_paste_mtrl_am_alpha`, `abc_ic_menu_selectall_mtrl_alpha`, `abc_ic_menu_share_mtrl_alpha`, `chatmenu_ic_list_line_ai`, `chat_tab_ui_header_plusmenu_addchat`
- **聊天室徽章與標籤**：`chat_tab_ui_chatlist_badge_thread`, `chat_tab_ui_friends_sub_tab_list_badge_openchat`, `chatlist_badge_openchat_green`, `square_ui_chatlist_badge_square`, `chat_tab_ui_chatlist_badge_pin`
- **導覽方向與箭頭**：`abc_ic_ab_back_material`, `abc_ic_arrow_drop_right_black_24dp`, `chat_tab_ui_header_chevron_down`

### 2. 宿主資源載入方式 (Host Resource Lookup in CleverLine)
在 Xposed / LSPosed 模組環境中，模組本身無法在編譯期直接使用 `R.drawable.<name>` 參照 LINE 宿主套件內部私有資源，應透過 LINE 宿主 `Context` 動態查表或使用本目錄驗證之雙版本固定 Hex ID：
```kotlin
// 動態名稱解析方式 (推薦，跨微版本更穩定)
val resId = hostContext.resources.getIdentifier("chat_ui_context_unsend", "drawable", "jp.naver.line.android")
val drawable = hostContext.getDrawable(resId)

// 或依據本目錄比對之固定資源 ID (26.17.0: 0x7f080659 / 26.7.0: 0x7f080647)
val pinnedId = if (isLine26_17) 0x7f080659 else 0x7f080647
```

### 3. 非獨立資源之技術邊界 (Why Non-Standalone Drawables Cannot Be Standalone)
目錄中 2,715 項被標註為 `non_standalone` 的資源包含：
- 狀態選取器 (`selector` · 972 項)：需搭配按壓 (`pressed`)、核取 (`checked`) 或聚焦狀態動態切換，非單一靜態圖標。
- 幾何圖形與背景 (`shape` · 1,134 項)：多為圓角矩形、邊框、純色填充等版面裝飾，無獨立圖標語意。
- 拆分漸層 (`gradient` · 161 項)：AAPT2 自向量中抽離之子漸層，僅能由上層路徑引用。
- 空白動畫向量 (`animated_zero_path` · 15 項)：靜態 `pathData` 為空，依賴 ObjectAnimator 於執行階段注入路徑（如密碼隱藏眼睛動畫），無法靜態預覽。

## 重建指令 (Rerun Commands)

```powershell
# 預設執行 (自動讀取 work/samples APK 與 resources.txt，以 checked-in 範本輸出至 docs/icons 與 dist)
python scripts/build_icon_catalog.py

# 自訂路徑參數執行
python scripts/build_icon_catalog.py `
  --apk17 work/samples/line-26.17.0/base.apk `
  --apk7 work/samples/line-26.7.0/base.apk `
  --res17 work/analysis/resources.txt `
  --res7 work/samples/line-26.7.0/resources.txt `
  --template scripts/icon_catalog_template.html `
  --docs-dir docs/icons `
  --dist-dir dist `
  --work-dir work/icon-catalog
```

## 樣本來源與校驗雜湊 (SHA-256)

| 檔案路徑 | 說明 | SHA-256 校驗碼 |
| --- | --- | --- |
| `work/samples/line-26.17.0/base.apk` | LINE 26.17.0 原版 APK 樣本 | `f088d7dde3b7d1768b2cbfddcc404d156ca85d84eddbe3c6d11ba246672b3c9c` |
| `work/samples/line-26.7.0/base.apk` | LINE 26.7.0 原版 APK 樣本 | `460760e7023c2caf944bd80425fc2f2654aabb6260e548fc2146e76b2c9acf13` |
| `work/analysis/resources.txt` | LINE 26.17.0 AAPT2 資源轉儲 | `231ab432a31aa166f0bc2070dd1825a64c5fd9b505df64355cad022cf35e0819` |
| `work/samples/line-26.7.0/resources.txt` | LINE 26.7.0 AAPT2 資源轉儲 | `f083532dd5f1d0bb144d39c08668e98d1c38bba0c0d2f5b1a0c0a8867a3903cd` |

## 盤點統計數據 (Verified Resource Counts)

- **雙樣本不重複 Drawable 資源總數**：**8,377**
  - 雙版本皆存在 (Both Versions)：**6,091**
  - 僅存在於 LINE 26.17.0 (Exclusive to 26.17.0)：**402**
  - 僅存在於 LINE 26.7.0 (Exclusive to 26.7.0)：**1,884**
  - *注：對應 AAPT2 dump 項目計數完全一致（26.17.0 條目數 6,493，26.7.0 條目數 7,975）。*

- **獨立可預覽圖標 (Standalone Previewable)**：**5,662** (佔全體 67.6%)
  - **向量圖標 (Standalone VectorDrawables)**：**2,403**。以二進位 AXML 解析並直接轉為乾淨 SVG，包含 Viewport、路徑、群組 Transform、剪裁遮罩 (ClipPath) 與向量子層漸層。所有 ClipPath 與 Gradient ID 皆前綴專屬資源前綴，並以 isolated Data URI 渲染。
  - **點陣圖標 (Standalone Raster)**：**3,259** (WebP / PNG / 9-patch)。自動自最高解析度目錄 (`xxxhdpi` > `xxhdpi` > `xhdpi` > `hdpi`) 提取並以 Base64 內嵌。

- **非獨立 / 複合結構資源 (Non-standalone Drawables)**：**2,715** (佔全體 32.4%)
  - **複合 XML 可繪資源**：**2,625**
    - `shape` (1,134)：XML 漸層/幾何圖形 (GradientDrawable/Shape，背景裝飾用，無固定單一圖標語意)
    - `selector` (972)：狀態選取器 (StateListDrawable，需搭配點擊/核取等狀態動態呈現)
    - `layer-list` (194)：多圖層疊加組合資源 (LayerDrawable)
    - `gradient` (161)：AAPT2 拆分向量漸層資源 (Vector Split Gradient，由上層向量路徑參照)
    - `objectAnimator` (36)：物件動畫屬性 XML
    - `animated-vector` (24)：需搭配 Animator 之向量動畫容器 (AnimatedVectorDrawable)
    - `inset` (17)：邊距嵌入可繪容器 (InsetDrawable)
    - `rotate` (17)：旋轉可繪容器 (RotateDrawable)
    - `animated_zero_path` (15)：空白/零長度路徑動畫向量 (依賴執行階段 ObjectAnimator 注入 pathData，靜態無圖案)
    - `ripple` (12)：觸碰水波紋容器 (RippleDrawable)
    - `animated-selector` (9)：狀態動畫選取器 (AnimatedStateListDrawable)
    - `nine-patch` (9)：九宮格 XML 容器
    - `animation-list` (8)：連續幀動畫清單
    - `transition` (6)：轉場過渡資源
    - `bitmap` (5)：點陣圖 XML 參照容器
    - `set` (4)：動畫集合
    - `color` (1)：純色 XML
    - `clip` (1)：裁切容器
  - **直接純色 / 資源參照**：**90** (無 APK 檔案實體，為直接色彩值 `#00000000` 或跨資源 `@color/...` 參照)

## 預覽限制與技術邊界說明 (Technical Notes)

1. **資產優先順序**：當資源同時存在於兩版本時，預覽以最新版本 (LINE 26.17.0) 為準；點陣圖標優先提取最高密度規格 (`xxxhdpi` > `xxhdpi` > `xhdpi` > `hdpi`)。
2. **版本間差異**：部分資源在 LINE 26.7.0 與 26.17.0 間外觀、幾何或資源 ID 可能有所調整，且有 1,884 個資源在 26.17.0 中已被廢除或重構，使用時應留意跨版本相容性。
3. **靜態預覽近似性**：本目錄展示之 SVG 與點陣圖案為離線靜態近似。動態主題調色盤（如 `?attr/colorAccent`、日夜間自動切換配色、ColorStateList）以及互動狀態切換（如 `android:state_pressed`、`android:state_checked`）必須在 LINE Android 執行階段由系統原生載入與著色。
4. **複合與動畫資源無假造預覽政策**：所有 StateList (`selector`)、複合圖層 (`layer-list`)、動畫、圖形背景與 0-path 動態向量皆明確標註非獨立原因，不憑空捏造單一預覽畫面，以維護合約嚴謹性。


## 轉換回歸檢查

`scripts/test_icon_catalog.py` 的4項測試涵蓋長UTF-8路徑、多位元組名稱、UTF-16擴充長度、clip-path對後續同層節點的作用範圍，以及零縮放／透明度。另以Android SDK aapt2對照目前兩枚狀態圖示與最長向量樣本，路徑內容及SVG輸出完整一致（最長樣本85,260字元／136路徑）。全部2,403個SVG均通過XML解析；複合資源保留原因及索引。
