# 回收事件標記：0.3.1

2026-11-01，LINE26.17.0與26.7.0原版樣本。`UnsendBlocker`原先的發送者歸屬與同步成功結果保留；只有已通過這些條件、實際阻擋對方回收後，才呼叫`RecallStore.mark`及`RecallMarker.onRecalled`。標記例外另外捕捉，不得讓已阻擋的回收重新執行。訊息正文、LINE訊息表與原生回收狀態欄位不改寫。

## 精確原版路徑

| 契約 | 26.17.0 | 26.7.0 |
| --- | --- | --- |
| 訊息列綁定 | `jr1.j.K0(ne1.e,gh1.b,ve1.h,int,xi6.n,w52.b,boolean):void` | `de1.j.J0(l21.c,d51.b,t21.h,int,lp5.m,jp1.b,boolean):void` |
| 共通資料 | `ve1.h.b():ve1.c` | `t21.h.b():t21.c` |
| 聊天／伺服器訊息識別 | 共通資料`a:String`／`c:long` | 同左 |
| 原生footer | `jr1.j.M0():cs1.f` | `de1.j.M0():ve1.b` |
| 時間控制器 | `cs1.f.z:cs1.g` | `ve1.b.s:ve1.c` |
| 原生時間文字 | 控制器`a:TextView`，資源`chat_ui_row_timestamp` | 同左 |

兩版原始DEX均證明綁定方法讀取共通資料、使用`DateUtils.formatDateTime`並更新原生`TextView`。共通資料的原生`toString`描述確認`a`是chatId、`b`是localMessageId、`c`是serverMessageId；執行時直接讀已核對欄位，不解析`toString`。`d`是validServerMessageId，沒有拿本機id或任意long欄位猜測。

所有方法參數、回傳型別、公開／非static條件，以及欄位型別先驗證才安裝hook。另核對實際TextView的原生資源id。未知版本或結構不符時不加註記，原防回收仍可獨立運作。

## 顯示與保存

綁定前清除這個View先前由模組建立的註記，綁定後從這次的訊息資料取得識別。時間原本可見時顯示「原時間 · 已回收」；原時間隱藏時僅顯示「已回收」，不暴露原生placeholder時間。沿用原生字級、文字顏色與wrap-content尺寸，不新增遮住氣泡的浮動圖層，也不改正文或已讀數。

模組用自己的span token辨認註記；恢復時只還原仍持有此token的文字、可見性與contentDescription，避免覆蓋之後的宿主更新。每次綁定先復原再取得新的時間快照，避免重複註記與View重用錯標。追蹤表以TextView弱鍵保存，值沒有Activity／View參考；回收事件及總開關變動經主執行緒更新目前綁定的相關時間文字，不做每畫格掃描、不hook全域TextView。

`RecallStore`使用獨立LINE私有偏好`tw.orstudio.cleverline.recalls`，鍵為chatMID＋換行＋serverID的SHA256，值僅boolean。只接受普通ucr MID及十進位serverID；重複事件不反覆寫入。總開關關閉會隱藏標記，但不刪歷史；後續關閉個別聊天的防回收也不抹除先前確實觀察到的事實。使用非同步apply，突發程序／電源終止可能丟失尚未落盤的最後寫入。

沒有舊版回收事件紀錄的保留訊息不回推、不補標。清除LINE資料會清除偏好；無訊息正文或附件備份。

## 驗證邊界

`scripts/VerifyChatRefinementDex.java`在兩份固定SHA256原APK上驗證回收標記與選單共80項契約；`scripts/verify_artifacts.py`另核對原生metadata的TextView與wrap-content XML。5個新增RecallStore測試覆蓋重建／隔離、重複事件、無效識別、未知歷史與無原始識別保存。最終完整單元39項通過，詳[0.3.1驗證](../verification/V0_3_1.md)。

這些檢查沒有執行Android View、LSPosed或對方端；文字／圖片／貼圖、長訊息與大字時的視覺空間、捲動及重新進入、原生時間若被其他外掛改寫時的互動仍需實機確認。未在設備安裝或執行新版。
