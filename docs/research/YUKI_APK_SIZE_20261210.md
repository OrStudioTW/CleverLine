# Yuki Hook 遷移前後的 APK 容量

2026-12-10（Asia/Taipei），直接比較 `dist/` 內的 Debug APK。表格按 ZIP 項目實際存放的位元組計算。其他含資源表、Manifest、APK 簽章、對齊和 ZIP 結構。

| 版本 | APK | DEX | 原生函式庫 | `res/` | `assets/` | 其他 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 0.6.9 | 9,115,352 | 7,521,388 | 1,512,704 | 0 | 5,437 | 75,823 |
| 0.7.0 | 19,443,464 | 16,976,896 | 1,512,704 | 148,223 | 5,437 | 800,204 |
| 0.8.0 | 19,384,716 | 16,950,972 | 1,512,704 | 148,223 | 5,437 | 767,380 |
| 0.8.1 | 19,388,220 | 16,954,512 | 1,512,704 | 148,223 | 5,437 | 767,344 |
| 0.8.2 | 3,074,439 | 1,417,964 | 1,512,704 | 888 | 5,437 | 137,446 |

0.8.0 比 0.6.9 多 **10,269,364 bytes（112.7%）**。其中 DEX 增加 **9,429,584 bytes**，約占增量的 **91.8%**。體積上升發生在 0.7.0 首次加入 Yuki runtime 相依時。0.8.0 完成全模組的 runtime 掛接遷移後，較 0.7.0 小 58,748 bytes。原生函式庫與語意契約資產的 ZIP 大小在三版一致。

## DEX 與相依來源

透過 DEX class definitions 統計，模組的 `tw.orstudio.cleverline` 類別從 216 個變成 213 個，DexKit 類別兩版均為 451 個。全部類別由 5,232 個增加至 11,539 個。0.8.0 中有 3,702 個 AndroidX 類別、1,133 個 `kotlinx` 類別、338 個 Yuki Hook 類別及 372 個其他 HighCapable 類別。類別數反映相依範圍，各群組的 DEX 位元組占比需另行量測。

專案的 `debugRuntimeClasspath` 及 Maven POM 顯示，`yukihook-core:1.5.1` 引入 KavaRef、BetterAndroid、AndroidX Core、Lifecycle、AppCompat 和 Preference，傳遞相依另含 Kotlin coroutines。`yukihook-runtime-libxposed` 引入 libxposed service。Gradle 解析到的 AppCompat 版本為 1.8.0，coroutines core 為 1.9.0。Yuki 編譯器由 KSP 使用，其相依未列入 APK 的 runtime classpath。

## 0.8.2 縮減結果

0.8.2 保留 Yuki Hook 與 DexKit，在建置時啟用 R8 與資源縮減。模組規則保留 `java_init.list` 指向的 KSP 入口，DexKit 的 consumer rule 保留 JNI 契約。Debug 仍可偵錯。交付時以乾淨輸出重打包，移除增量打包在 ZIP 留下的約 1.4 MB 空洞。

相較 0.8.1，APK 減少 **16,313,781 bytes（84.1%）**，DEX 減少 **15,536,548 bytes（91.6%）**。四個 ABI 的 `libdexkit.so` 均逐位元組一致，目前共占 APK 約 49.2%。已核對入口、DexKit 的 35 個 JNI 宣告與語意契約資產。縮減後的裝置注入與各功能行為待實機驗收。

原始相依報表位於 `work/ui-ads-dependencies-20261210.log`。APK 量測採用 ZIP 項目大小，原始 DEX 類別統計採用 `scripts/verify_artifacts.py` 的 DEX class definitions 解析函式。交付及驗證紀錄見 [0.8.2 驗證](../verification/V0_8_2.md)。
