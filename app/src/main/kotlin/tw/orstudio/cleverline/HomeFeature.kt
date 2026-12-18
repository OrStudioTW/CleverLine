package tw.orstudio.cleverline

enum class HomeFeature(val key: String, val title: String, val description: String) {
    REMOVE_SERVICE_ITEMS("remove_service_items", "刪除服務列表", "移除主畫面服務列中的所有捷徑圖示。"),
    HIDE_SERVICE_LABELS("hide_service_labels", "移除服務標籤", "隱藏主頁分頁服務圖示下方的標籤。"),
    HIDE_PROFILE_UPDATES("hide_profile_updates", "隱藏個人檔案更新橫幅", "隱藏主畫面頂部顯示的「已更新個人檔案」橫幅。"),
    HIDE_SHOPPING_BUSINESS("hide_shopping_business", "隱藏購物／商務項目", "從 LINE 中移除商業/購物相關項目。"),
    HIDE_MINI_APP("hide_mini_app", "隱藏 Mini App 項目", "從 LINE 的底部/首頁導覽移除 Mini App 項目。"),
    HIDE_RECOMMENDATIONS("hide_recommendations", "刪除推薦內容", "移除主頁分頁中顯示的服務推薦卡片。"),
    HIDE_LYP_PREMIUM("hide_lyp_premium", "刪除 LYP Premium 推薦", "隱藏 LYP Premium 的推廣橫幅和提示。"),
    HIDE_ADVERTISEMENTS("hide_advertisements", "隱藏主頁與聊天廣告", "隱藏主頁與聊天列表中已辨識的廣告欄位。"),
}
