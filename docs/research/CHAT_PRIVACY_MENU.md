# 聊天室選單入口：0.3.1

2026-11-01，取代0.3.0的ChatHistoryHeader文字入口。兩版本均使用`com.linecorp.chathistory.menu.ChatHistoryMenuFragment.onViewCreated(View,Bundle)`，原生完成建置後，在原生adapter的「設定」項目後新增一筆原生項目。沒有修改聊天Activity的標頭、外部Activity或桌面入口。

| 契約 | 26.17.0 | 26.7.0 |
| --- | --- | --- |
| Fragment目前adapter／聊天資料 | `c:w50.s`／`e:w50.c3` | `c:xy.q`／`e:xy.v2` |
| 聊天資料chatId | `w50.c3.a:String` | `xy.v2.a:String` |
| 原生adapter基底／項目陣列 | `ak8.f.c:ArrayList` | `i88.f.c:ArrayList` |
| 通用原生項目 | `a60.z(int,int,int,boolean,boolean,ev8.l)` | `bz.z(int,int,int,boolean,boolean,lj8.l)` |
| 原生項目title資源欄位 | `a60.a.c:int` | `bz.a.c:int` |
| 通用列綁定 | `g60.o0.I0(ak8.f$c):void` | `hz.n0.G0(i88.f$c):void` |
| 標題View | 通用列holder的`u:TextView` | 同左 |
| 回呼Unit | `nu8.i0.a` | `kotlin.Unit.INSTANCE` |

原生`ChatMenuData.toString`確認`a`是chatId；實作直接讀欄位，不使用顯示名稱或extra猜測。每次按入口時重新讀目前Fragment的chatId、Activity與View；不保存首次開頁的聊天名稱／id作為未來點擊目標。只接受已支援普通MID，社群／未知類型不插入。

使用`chathistory_menu_text_with_icon_item`原生layout、`chatmenu_ic_lock`原生圖示與原生箭頭。列高、背景、圖示／文字主題及點擊由LINE的原生holder處理。標題先提供有效宿主資源供原綁定執行；綁定後僅對模組擁有的那筆項目改顯示為「CleverLine」。其他列讓原生綁定正常覆寫，不全域替換「設定」文字。

定位依據是原項目的title資源id對應`string/chatmenu_mainlist_button_othersettings`，不是翻譯後字串。找不到或不唯一則不插入；已擁有項目存在則不重複新增。插入後呼叫原生`notifyItemInserted`，不重建adapter、不覆寫原設定callback。通用項目的click使用原版Function1介面代理，回傳對應原生Unit；弱參考Fragment避免回呼持有已銷毀Activity。

原生Fragment的`onDestroyView`可能由基底宣告，因此沿繼承鏈定位，回呼只處理精確ChatHistoryMenuFragment類別並關閉它所屬的設定Dialog。設定面板沿用既有LINE Labs原生列、標頭返回、日夜配色與視窗insets。

## 驗證

原版DEX驗證與[回收標記](RECALL_MARKER.md)合計80項：兩版Fragment欄位、原生項目繼承、具體建構子、callback、Unit、title欄位、adapter通知、原生icon／title／click綁定及目前聊天模型。實際APK/XML另確認原生ConstraintLayout列、title/icon類型與層級、資源及原生metadata尺寸；最終各131項，詳[0.3.1驗證](../verification/V0_3_1.md)。

不等於已執行Android RecyclerView；兩版實機仍需確認設定下方位置、圖示／箭頭、捲動重用、返回、字級／主題與目前聊天室開關隔離。使用者提供的是舊入口截圖，不能作為新入口驗收。
