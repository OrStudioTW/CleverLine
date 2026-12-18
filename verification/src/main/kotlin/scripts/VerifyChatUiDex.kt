package scripts

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.*
import java.util.zip.ZipFile

object VerifyChatUiDex {

    var assertions: Int = 0

    @Throws(Exception::class)
    @JvmStatic
    fun main(args: Array<String>) {
        val targetApks = ArrayList<String?>()
        if (args.size > 0) {
            targetApks.addAll(Arrays.asList<String?>(*args))
        } else {
            val sample17 = "work/samples/line-26.17.0/base.apk"
            val sample7 = "work/samples/line-26.7.0/base.apk"
            if (File(sample17).exists()) targetApks.add(sample17)
            if (File(sample7).exists()) targetApks.add(sample7)
        }
        if (targetApks.isEmpty()) {
            System.err!!.println(
                "Usage: VerifyChatUiDex <path-to-line-base.apk> [additional APKs...]"
            )
            System.exit(1)
        }
        for (apkPath in targetApks) {
            verifyApk(File(apkPath))
        }
        println(
            "PASS: All " + assertions + " assertions verified across " + targetApks.size + " APK(s)"
        )
    }

    @Throws(Exception::class)
    fun verifyApk(apkFile: File?) {
        if (!apkFile!!.exists()) {
            throw IllegalArgumentException("APK file not found: " + apkFile!!.getPath()!!)
        }
        println("Verifying APK: " + apkFile!!.getPath()!!)
        val container = DexFileFactory.loadDexContainer(apkFile, Opcodes.getDefault())
        val classes = HashMap<String?, ClassDef?>()
        for (entry in container!!.getDexEntryNames()!!) {
            for (cls in container!!.getEntry(entry)!!.getDexFile()!!.getClasses()!!) {
                classes.put(cls!!.getType(), cls)
            }
        }
        val is26_17 =
            classes.containsKey("Lcom/linecorp/line/chat/request/ChatHistoryRequestViewModel;")
        // 1. ChatHistoryActivity contract

        val chatActivity =
            classes.get("Ljp/naver/line/android/activity/chathistory/ChatHistoryActivity;")
        check(chatActivity != null, "ChatHistoryActivity exists in DEX")
        check(
            hasMethod(chatActivity, "onCreate", "[Landroid/os/Bundle;]", "V"),
            "ChatHistoryActivity.onCreate(Bundle) exists",
        )
        // 2. ChatHistoryActivity inheritance chain defines onNewIntent callback contract

        var hasOnNewIntent = false
        var cur: String? = "Ljp/naver/line/android/activity/chathistory/ChatHistoryActivity;"
        while (cur != null) {
            val c = classes.get(cur)
            if (c != null) {
                if (hasMethod(c, "onNewIntent", "[Landroid/content/Intent;]", "V")) {
                    hasOnNewIntent = true
                    break
                }
                cur = c!!.getSuperclass()
            } else {
                // Reached Android platform Activity

                hasOnNewIntent = true
                break
            }
        }
        check(
            hasOnNewIntent,
            "ChatHistoryActivity inheritance chain defines onNewIntent(Intent) callback",
        )
        // 3. ChatHistoryRequest contract (canonical chatId holder)

        val chatRequest = classes.get("Lcom/linecorp/line/chat/request/ChatHistoryRequest;")
        check(chatRequest != null, "ChatHistoryRequest exists in DEX")
        check(
            hasMethod(chatRequest, "getChatId", "[]", "Ljava/lang/String;"),
            "ChatHistoryRequest.getChatId() returns String",
        )
        check(
            hasMethod(chatRequest, "isGroup", "[]", "Z"),
            "ChatHistoryRequest.isGroup() returns boolean",
        )
        check(
            hasField(chatRequest, "chatId", "Ljava/lang/String;"),
            "ChatHistoryRequest.chatId field exists",
        )
        check(hasField(chatRequest, "isGroup", "Z"), "ChatHistoryRequest.isGroup field exists")
        // 4. Intent parser contract (Ln41/c in 26.17, Lqt0/c in 26.7)

        val parser = if (is26_17) classes.get("Ln41/c;") else classes.get("Lqt0/c;")
        check(
            parser != null,
            "Intent parser exists for ChatHistoryRequest (" +
                (if (is26_17) "Ln41/c;" else "Lqt0/c;") +
                ")",
        )
        check(
            hasMethod(
                parser,
                "a",
                "[Landroid/content/Intent;]",
                "Lcom/linecorp/line/chat/request/ChatHistoryRequest;",
            ),
            "Intent parser method a(Intent) returns ChatHistoryRequest",
        )
        // 5. Header base class contract

        val header = classes.get("Ljp/naver/line/android/common/view/header/Header;")
        check(header != null, "Header class exists in DEX")
        check(
            "Landroid/widget/LinearLayout;" == header!!.getSuperclass(),
            "Header extends LinearLayout",
        )
        // 6. ChatHistoryHeader contract

        val chatHeader =
            classes.get("Lcom/linecorp/line/chat/ui/resources/message/header/ChatHistoryHeader;")
        check(chatHeader != null, "ChatHistoryHeader exists in DEX")
        check(
            "Ljp/naver/line/android/common/view/header/Header;" == chatHeader!!.getSuperclass(),
            "ChatHistoryHeader extends Header",
        )
        // 7. HeaderButton contract

        val headerBtn = classes.get("Ljp/naver/line/android/common/view/header/HeaderButton;")
        check(headerBtn != null, "HeaderButton class exists in DEX")
        check(
            "Landroid/widget/LinearLayout;" == headerBtn!!.getSuperclass(),
            "HeaderButton extends LinearLayout",
        )
        check(
            hasMethod(headerBtn, "setButtonLabel", "[Ljava/lang/CharSequence;]", "V"),
            "HeaderButton.setButtonLabel(CharSequence) exists",
        )
        check(
            hasMethod(headerBtn, "setButtonVisibility", "[I]", "V"),
            "HeaderButton.setButtonVisibility(int) exists",
        )
        check(
            hasMethod(
                headerBtn,
                "setButtonOnClickListener",
                "[Landroid/view/View\$OnClickListener;]",
                "V",
            ),
            "HeaderButton.setButtonOnClickListener(OnClickListener) exists",
        )
        check(
            hasMethod(headerBtn, "setButtonContentDescription", "[Ljava/lang/String;]", "V"),
            "HeaderButton.setButtonContentDescription(String) exists",
        )
        check(
            hasMethod(headerBtn, "getTextView", "[]", "Landroid/widget/TextView;"),
            "HeaderButton.getTextView() returns TextView",
        )
        check(
            hasMethod(
                headerBtn,
                "getImageView",
                "[]",
                "Ljp/naver/line/android/common/view/TintableDImageView;",
            ),
            "HeaderButton.getImageView() returns TintableDImageView",
        )
        check(
            hasMethod(headerBtn, "getLayout", "[]", "Landroid/view/View;"),
            "HeaderButton.getLayout() returns View",
        )
        // 8. ZIP Layout file existence and resource table verification

        ZipFile(apkFile)
            .use({ zip ->
                // Verify XML layout files actually exist inside the APK

                check(
                    zip.getEntry("res/layout/chat_ui_history_main.xml") != null,
                    "res/layout/chat_ui_history_main.xml exists in APK",
                )
                check(
                    zip.getEntry("res/layout/common_header.xml") != null,
                    "res/layout/common_header.xml exists in APK",
                )
                check(
                    zip.getEntry("res/layout/common_header_buttonview.xml") != null,
                    "res/layout/common_header_buttonview.xml exists in APK",
                )
                check(
                    zip.getEntry("res/layout/line_user_settings_lab_feature_item.xml") != null,
                    "res/layout/line_user_settings_lab_feature_item.xml exists in APK",
                )
                // Verify resources.arsc table

                val entry = zip.getEntry("resources.arsc")
                check(entry != null, "resources.arsc exists in APK")
                val bytes = zip.getInputStream(entry)!!.readAllBytes()
                val arsc = String(bytes, StandardCharsets.ISO_8859_1)
                val requiredResourceNames =
                    Arrays.asList<String?>(
                        "chat_ui_main_header",
                        "far_left_header_button",
                        "left_header_button",
                        "header_button_text",
                        "header_button_img",
                        "header_button_layout",
                        "chat_ui_history_main",
                        "common_header",
                        "line_user_settings_lab_feature_item",
                        "primaryBackground",
                        "defaultText",
                    )
                for (resName in requiredResourceNames!!) {
                    check(
                        arsc.contains(requireNotNull(resName)),
                        "Resource name '" + resName + "' exists in resources.arsc",
                    )
                }
            })
    }

    fun hasMethod(cls: ClassDef?, name: String?, params: String?, result: String?): Boolean {
        if (cls == null) return false
        for (method in cls!!.getMethods()!!) {
            if (
                method!!.getName() == name &&
                    method!!.getParameterTypes()!!.toString() == params &&
                    method!!.getReturnType() == result
            ) {
                return true
            }
        }
        return false
    }

    fun hasField(cls: ClassDef?, name: String?, type: String?): Boolean {
        if (cls == null) return false
        for (f in cls!!.getFields()!!) {
            if (f!!.getName() == name && f!!.getType() == type) {
                return true
            }
        }
        return false
    }

    fun check(condition: Boolean, description: String?) {
        assertions++
        if (!condition) {
            throw AssertionError("Assertion failed: " + description!!)
        }
    }
}
