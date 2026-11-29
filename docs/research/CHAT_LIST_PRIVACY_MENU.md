# 聊天列表長按選單：CleverLine直接入口

0.4.4-alpha；2026-11-06。僅核對固定原版樣本26.17.0/261700167、26.7.0/260700162。入口直接開啟既有ChatPrivacyControls面板，不開聊天室或外部Activity。原聊天室選單「設定」下方入口保留。

## 原生路徑

| 用途 | 26.17 | 26.7 |
| --- | --- | --- |
| popup容器 | `o71.j.a` | `rv0.l.a` |
| 掛接action組 | `n71.f.a(ej1.b,ev8.l,j3.q,int)` | `rv0.l.b(lj8.a,lj8.l,lj8.l,qv0.c3,z2.k,int)` |
| 目標MID | `ej1.b.a:String` | `qv0.c3$a.a:String` |
| 聊天種類 | `ej1.b.b:ej1.a` | `qv0.c3$a.b:qv0.o2` |
| 原生button | `pa2.r.a(ev8.a,b4.m,ev8.p,ev8.p,j3.q,int,int)` | `yt1.t.a(lj8.a,androidx.compose.ui.e,lj8.p,lj8.p,z2.k,int,int)` |
| 原生Text | `d3.dh.c`，21參數／mask262142 | `u2.se.b`，20參數／mask131070 |
| LocalContext | `AndroidCompositionLocals_androidKt.b:j3.c5`／`j3.b1.K(j3.j3)` | 同名欄位`:z2.z3`／`z2.l.i(z2.h2)` |

26.7底部action組會呈現刪除／退出按鈕；26.17已移除相同結構，改由n71.f.b(ej1.b)依當前model旗標產生ArrayList，再逐項呈現。後者以同一純model工廠取得數量，只在最後一個原生button返回後插入。其選取callback限制為o71.g，從a:ev8.a取得原popup的關閉函式，不呼叫任何原刪除／隱藏action。

## 組合範圍與操作

插入發生於原生button返回、外層action組尚未關閉時。不能等到action組整個返回後才插入，否則該組單獨restart時會把新button插到錯誤的組合位置。每次render保存目標MID與dismiss函式、強制該action組更新；Frame計數／appended旗標防止同一次render重複或遞迴追加。ThreadLocal在正常或例外退出時還原前值。

新按鈕使用相同48dp原生button、Typography與主題；內容函式呼叫各版實際Text簽名及optional mask，沒有修改原刪除按鈕文字／callback。兩版Text參數數量不同，不能只替換類名。

點擊時先關閉原popup，再以弱參考Activity開啟捕捉MID的既有面板。LocalContext透過ContextWrapper逐層解包並檢查循環；Activity銷毀時只關閉以它為owner的CleverLine面板。沒有全域保存選中的聊天室，不靠顯示名稱或列表位置推測MID；捲動、另一聊天室的popup不共用目標。

支援MID格式仍為u/c/r加32位小寫hex，且原生種類限SINGLE/GROUP/ROOM/OA。MEMO、OpenChat、SERVICE_CHAT、MRB集合及未知callback不插入。先檢查所有反射契約才啟用ready；失配時保留原選單。

## 證據與驗收邊界

`scripts/VerifyChatReadStateDex.java`核對兩個完整原APK的精確簽名、欄位、enum、action工廠消費、button無遞迴、Text呼叫／default mask及LocalContext來源。0.4.4整體共251項；最終APK另確認新類別及無外部Activity／權限。靜態檢查與既有57項JVM測試沒有執行Android Compose。

人工需驗證：普通好友／群組長按僅一個CleverLine、點擊直接進入正確聊天室設定；返回仍是列表；其他原選單項目行為正常；重複長按不同列、主題、捲動及分類切換不重複／錯套／崩潰。沿用原獨立人工任務，不代勾。
