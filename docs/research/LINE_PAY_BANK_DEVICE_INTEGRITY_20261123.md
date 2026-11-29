# LINE Pay 與 LINE Bank 裝置完整性研究

研究日期：2026-11-23（台灣）。範圍是台灣版 LINE 內的 LINE Pay 與 LINE Bank 入口，對照 CleverLine 現有注入方式及本機保留的 LINE 原版樣本。使用者目前實際觀察到的是**點選 LINE Pay 時被阻擋**；LINE Bank 尚無相同錯誤的畫面或紀錄。因此不能以 Pay 的結果認定 Bank 也會失敗。

## 已確認的事實

1. [LINE Pay 台灣支援中心](https://help2.line.me/linepay_tw/android/categoryId/50003426/pc?country=TW&lang=zh-Hant)要求 LINE 與 LINE Pay App 由 Play 商店安裝，Android 11 以上，WebView 與 Chrome 更新；並將 Root／非原廠韌體、Magisk 等規避偵測工具、開發者模式、模擬器、非商店 LINE、複製 App 等列為遇到問題時不提供支援的環境。這是支援政策，**不是這次阻擋的技術歸因**。同頁也要求關閉 VPN，使用 Chrome 作預設瀏覽器。
2. LINE 26.17.0 的 [原版資源轉儲](../../work/analysis/resources.txt)含 `pay_security_error_threat_detected_title`（繁中「使用的裝置不安全」）、`...desc`（列出 Root、惡意軟體、來源不明 App）和 `...desc_linebk`（LINE Bank 變體，英文另列遠端控制 App）。同組還有無障礙服務、畫面重疊警示文字。LINE 26.7.0 的 [資源轉儲](../../work/samples/line-26.7.0/resources.txt)也含這些 key。靜態資源證明介面存在，不能證明使用者看到哪個警示、檢查由哪個函式執行或伺服器如何裁決。
3. CleverLine 的 [模組入口](../../app/src/main/kotlin/tw/orstudio/cleverline/ModuleEntry.kt)只在 `jp.naver.line.android` 主程序安裝首頁、聊天與 Labs 掛接；其他程序會 `detach()`。模組總開關在 [設定](../../app/src/main/kotlin/tw/orstudio/cleverline/CleverLineSettings.kt)控制功能行為，但入口在檢查總開關前已進入 LINE 主程序。故關閉功能開關不能等同於未注入。現有來源未找到對 Pay／Bank 完整性檢查的專門修改。
4. LINE 26.18.2 原版 `base.apk` 中可見 `META-INF/LINE_Android.lib_finance-security.kotlin_module` 與 `assets/vkeylicensepack`；舊版反編譯日誌也列出 `com.vkey.android.vguard` 等類別。這些只說明安全相關元件被封裝，不能據此指認當前阻擋由某元件造成，更不能判定它專供 Bank 使用。
5. [LINE Bank 官方說明](https://corp.linebank.com.tw/blog/814ddfc0-e31a-4736-bff2-29f9e6816c14)指出 LINE 通訊軟體內的錢包入口與獨立 LINE Bank App 是兩條使用路徑；LINE 入口無法使用時，銀行 App 可作為獨立途徑。該說明處理的是 LINE 帳號問題，**不保證已 Root 的裝置能通過銀行 App 的安全要求**。

## 可能的阻擋位置與可判斷範圍

| 層次 | 目前證據 | 對 CleverLine 的含意 |
| --- | --- | --- |
| LINE Pay 本機介面與裝置風險判斷 | 原版資源有威脅、無障礙與畫面重疊等不同警示；使用者只報告「點選時被擋」 | 必須先看到完整錯誤文字，才能區分風險警示、權限提示、帳戶限制或一般載入失敗。 |
| LINE 主程序中的模組注入 | CleverLine 的 API 102 入口確實以 LINE 主程序為作用域 | 若檢查針對程序內掛接，即使 CleverLine 功能總開關關閉，仍可能看到注入環境。停用 LINE 的模組作用域並由使用者重新啟動 LINE 才能作區分測試；Root 等裝置狀態可能依然存在。 |
| 裝置完整性與商店來源 | Pay 官方列出不支援的裝置／安裝情況；Google 說明 Play Integrity 可反映 API hooking、Root 與受認證裝置狀態 | 這是**通用的可能機制**，不是已證實 LINE Pay／Bank 採用 Play Integrity。若裁決在服務端，僅改 LINE 內某個本機判斷無法可靠改變服務端結果。參見 [Google 的完整性結果](https://developer.android.com/google/play/integrity/verdicts)與[服務端驗證流程](https://developer.android.com/google/play/integrity/standard)。 |
| LINE Bank 服務本身 | 有 `desc_linebk` 資源與獨立 App 的官方說明；無使用者 Bank 實測、銀行 App 樣本或服務端資訊 | 不能斷言它與 Pay 共用同一個閘門。即使在 LINE 內能開啟銀行入口，也不等於登入與交易會通過。 |

## 反制可行性判斷

單一本機檢查在技術上可能因版本而被更改，但目前沒有足夠證據證明那就是這次的阻擋點。更重要的是，Pay／Bank 可能同時使用程序內檢查、系統狀態、商店來源與服務端風險判斷；CleverLine 只能作用於 LINE 主程序，不能保證清除裝置的 Root 狀態、替獨立銀行 App 改變環境，或使服務端接受不符合要求的裝置。以現在的資料，**無法承諾「藏住 hook 後可正常使用 LINE Bank」**。

可行的正常使用方向，是由使用者在原廠且未 Root、Play 認證的手機上使用官方商店版 LINE／LINE Pay，並依官方要求檢查系統版本、Chrome、WebView、VPN 與開發者模式。需要銀行服務時可試官方獨立 LINE Bank App；其能否在目前裝置使用仍須實測或詢問銀行。單純關閉 CleverLine 設定內的功能開關，不是排除注入的有效對照。

## 建議的唯讀診斷順序

1. 記下 Pay 的**完整錯誤標題、內文與錯誤碼**，截圖前遮去帳號、餘額、交易與識別資料。若畫面是「已被暫停使用」或「已被限制使用」，依 [LINE Pay 官方支援](https://help2.line.me/linepay_tw/android/categoryId/50003543/3/pc?country=TW&lang=zh-Hant)聯絡客服，不把帳戶限制當成 Root 偵測。
2. 分別記錄 LINE 內 Pay 與 Bank 入口是否可開啟、阻擋出現在入口／登入／交易哪一階段。銀行登入或交易只由使用者本人操作；不收集銀行日誌或憑證。
3. 核對目前手機的 LINE 版本與 Play 安裝來源，以及 Android、WebView、Chrome、VPN、開發者模式狀態。這些都是已知的 Pay 官方支援條件；不更改裝置即可先記錄。
4. 若使用者願意自行做對照，可暫時停用 LSPosed 對 LINE 的 CleverLine 作用域、重新啟動 LINE，再看同一入口是否仍阻擋。若仍阻擋，代表「CleverLine 注入」不是充分原因，但不排除其他模組、Root 或帳戶／服務問題；若不再阻擋，才有理由進一步研究程序內衝突。此專案未授權代理操作裝置或變更 LSPosed 設定。

## 結論邊界

已證實 LINE 原版含 Pay 裝置風險警示與 Bank 文案變體；已證實 CleverLine 注入 LINE 主程序。尚未取得使用者的實際錯誤文字、Bank 實測、銀行 App 樣本、呼叫鏈或服務端判斷結果。這些缺口使「反 hook 偵測的精確位置」及「可否在同一台已修改裝置正常使用 Bank」目前無法定論。
