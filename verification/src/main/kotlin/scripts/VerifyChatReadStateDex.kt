package scripts

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.*

object VerifyChatReadStateDex {

    var count: Int = 0

    var classes: MutableMap<String?, ClassDef?>? = null

    @Throws(Exception::class)
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size == 0) throw IllegalArgumentException("Pass both pinned original APKs")
        for (arg in args) verify(File(arg))
        println(
            "PASS: " + count + " read-state/list DEX assertions across " + args.size + " APK(s)"
        )
    }

    @Throws(Exception::class)
    fun verify(apk: File?) {
        val sha =
            HexFormat.of()!!.formatHex(
                MessageDigest.getInstance("SHA-256")!!.digest(Files.readAllBytes(apk!!.toPath()))
            )
        val latest = sha in setOf("f088d7dde3b7d1768b2cbfddcc404d156ca85d84eddbe3c6d11ba246672b3c9c", "3b5768588d3c67365e47412989d0c6b39edb16657adf65fb80a180f58fc8e503")
        check(
            latest || sha == "460760e7023c2caf944bd80425fc2f2654aabb6260e548fc2146e76b2c9acf13",
            "Pinned original SHA256",
        )
        classes = HashMap<String?, ClassDef?>()
        val container = DexFileFactory.loadDexContainer(apk, Opcodes.getDefault())
        for (e in container!!.getDexEntryNames()!!) for (c in
            container!!.getEntry(e)!!.getDexFile()!!.getClasses()!!) classes!!.put(c!!.getType(), c)
        val client = "jp.naver.line.android.thrift.client.impl.LegacyTalkServiceClientImpl"
        val manager = if (latest) "pi3.e" else "cu2.e"
        val message = if (latest) "lu8.pd" else "si8.ld"
        val callback = if (latest) "ls8.f4" else "vg8.r4"
        val read = method(manager, "d", "V", "J", "Ljava/lang/String;", "Z")
        val send =
            method(
                client,
                if (latest) "Q" else "L",
                "V",
                "I",
                type(message),
                "Ljava/util/Map;",
                type(callback),
            )
        method(
            client,
            if (latest) "W0" else "q1",
            "V",
            "I",
            "Ljava/lang/String;",
            "Ljava/lang/String;",
        )
        staticMethod(if (latest) "ys8.m0" else "gh8.v0", "a", "I", "Landroid/content/Context;")
        field(message, "b", "Ljava/lang/String;")
        field(message, "d", "Ljava/lang/String;")
        val ok = method(callback, "b", "V", "Ljava/lang/Object;")
        method(callback, "a", "V", "Ljava/lang/Throwable;")
        val sender = if (latest) "ls8.y3" else "vg8.k4"
        val model = if (latest) "jq8.i" else "ue8.h"
        field(callback, "a", type(sender))
        field(sender, "j", type(model))
        if (latest) {
            field(sender, "l", type("ks8.e1"))
            field("ks8.e1", "d", type("ev8.a"))
            method("ev8.a", "invoke", "Ljava/lang/Object;")
            check(
                ref(method("ks8.d1", "invoke", "Ljava/lang/Object;"), "Lk30/d;->b()"),
                "Read provider resolves native dependency",
            )
        } else field(sender, "l", type(manager))
        field(model, "a", "Ljava/lang/Long;")
        field(model, "b", "Ljava/lang/String;")
        check(ref(send, type(callback)), "Send uses exact callback type")
        check(
            ref(ok, type(sender) + "->" + (if (latest) "x" else "w") + "(" + type(message) + "Z)V"),
            "Callback commits server-success result",
        )
        check(
            ref(ok, "Ljava/util/concurrent/CountDownLatch;->countDown()V"),
            "Success callback releases sender latch",
        )
        check(
            ref(
                read,
                type(client)!!.replace(
                    "/impl/LegacyTalkServiceClientImpl;",
                    "/TalkServiceClient;",
                ) + "->" + (if (latest) "W0" else "q1"),
            ),
            "Native read manager dispatches verified RPC",
        )
        check(
            ref(
                read,
                if (latest) "Lug3/k;->f1(JLjava/lang/String;)V"
                else "Lpd8/a;->d(Landroid/database/sqlite/SQLiteDatabase;Ljava/lang/String;JZ)V",
            ),
            "Native local read boundary update",
        )
        val item = if (latest) "u32.j" else "in1.j"
        val common = if (latest) "u32.i" else "in1.i"
        val holder = if (latest) "a52.b" else "no1.b"
        val bind =
            staticMethod(
                holder + "\$a",
                "a",
                "V",
                type(item),
                "Landroidx/recyclerview/widget/RecyclerView\$e0;",
                "Z",
                type(if (latest) "s32.w" else "gn1.x"),
            )
        method(item, "f", type(common))
        field(common, "a", "Ljava/lang/String;")
        field(common, "k", "I")
        field("androidx.recyclerview.widget.RecyclerView\$e0", "a", "Landroid/view/View;")
        check(
            cls(holder)!!.getSuperclass() == "Landroidx/recyclerview/widget/RecyclerView\$e0;",
            "Concrete chat-list holder hierarchy",
        )
        check(
            ref(bind, type(holder) + "->" + (if (latest) "H0" else "F0")),
            "Universal binder executes native conditional renderers",
        )
        val counter =
            method(
                if (latest) "c52.j" else "po1.f",
                "c",
                "V",
                type(item),
                type(if (latest) "q52.a" else "dp1.a"),
            )
        check(ref(counter, type(common)!! + "->k:I"), "Native counter consumes exact unread count")
        check(
            ref(counter, "Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V"),
            "Native counter writes actual count",
        )
        check(
            ref(method(common, "toString", "Ljava/lang/String;"), "chatId="),
            "Common list model identifies chat",
        )
        val adapter = if (latest) "s32.b" else "gn1.b"
        val selection = if (latest) "u32.n" else "in1.n"
        field("com.linecorp.line.chatlist.view.fragment.ChatListPageFragment", "r", type(adapter))
        check(
            cls(adapter)!!.getSuperclass() == type("androidx.recyclerview.widget.x"),
            "Main page adapter ListAdapter hierarchy",
        )
        val full =
            method(
                adapter,
                "onBindViewHolder",
                "V",
                "Landroidx/recyclerview/widget/RecyclerView\$e0;",
                "I",
            )
        val payload =
            method(
                adapter,
                "onBindViewHolder",
                "V",
                "Landroidx/recyclerview/widget/RecyclerView\$e0;",
                "I",
                "Ljava/util/List;",
            )
        val getItem = method("androidx.recyclerview.widget.x", "m", "Ljava/lang/Object;", "I")
        check(
            ref(getItem, "Ljava/util/List;->get(I)Ljava/lang/Object;"),
            "Adapter getter reads actual positional item",
        )
        field(selection, "a", type(item))
        check(ref(full, "->m(I)Ljava/lang/Object;"), "Full bind reads positional item")
        check(ref(payload, "->m(I)Ljava/lang/Object;"), "Payload bind reads positional item")
        check(
            ref(full, type(selection) + "->a:" + type(item)),
            "Full bind unwraps selected chat model",
        )
        check(ref(full, type(holder + "\$a")!! + "->a("), "Full bind dispatches native chat row")
        check(
            ref(payload, type(holder + "\$a")!! + "->a("),
            "Payload bind dispatches native chat row",
        )
        val cp = if (latest) "p71." else "sv0."
        val composer = type(if (latest) "j3.q" else "z2.k")
        val renderer = cp + (if (latest) "j1" else "k1")
        val uiModifier = type(if (latest) "b4.m" else "androidx.compose.ui.e")
        val composeCommon = cp + "i"
        val badge = cp + "d"
        val pair = "Lkotlin/Pair;"
        field(composeCommon, "a", "Ljava/lang/String;")
        field(composeCommon, "i", "Ljava/lang/Integer;")
        check(
            ref(
                method(composeCommon, "toString", "Ljava/lang/String;"),
                "ComposeChatListChatCommonViewData(chatId=",
            ),
            "Compose common model identifies chat",
        )
        check(
            ref(method(composeCommon, "toString", "Ljava/lang/String;"), "unreadCounter="),
            "Compose common model owns unread counter",
        )
        for (f in
            arrayOf<Array<String?>?>(
                arrayOf<String?>("a", "Ljava/util/List;"),
                arrayOf<String?>("b", pair),
                arrayOf<String?>("c", "Ljava/lang/Integer;"),
                arrayOf<String?>("d", "Ljava/util/Set;"),
                arrayOf<String?>("e", "J"),
                arrayOf<String?>("f", "Ljava/util/Set;"),
                arrayOf<String?>("g", "Ljava/lang/String;"),
            )) field(badge, f!![0], f!![1])
        method(
            badge,
            "<init>",
            "V",
            "Ljava/util/List;",
            pair,
            "Ljava/lang/Integer;",
            "Ljava/util/Set;",
            "J",
            "Ljava/util/Set;",
            "Ljava/lang/String;",
            "I",
        )
        method("kotlin.Pair", "<init>", "V", "Ljava/lang/Object;", "Ljava/lang/Object;")
        check(
            ref(method(badge, "toString", "Ljava/lang/String;"), "ChatListRowEndIcon(icons="),
            "Native Compose badge model semantics",
        )
        val trailing =
            staticMethod(
                renderer,
                "b",
                "V",
                type(composeCommon),
                uiModifier,
                "Ljava/util/Set;",
                type(if (latest) "ev8.a" else "lj8.a"),
                composer,
                "I",
                "I",
            )
        val iconList =
            staticMethod(
                renderer,
                "a",
                "V",
                *(if (latest)
                    arrayOf<String?>(
                        "I",
                        uiModifier,
                        composer,
                        "Ljava/lang/String;",
                        "Ljava/util/List;",
                    )
                else
                    arrayOf<String?>(
                        "I",
                        uiModifier,
                        "Ljava/lang/String;",
                        "Ljava/util/List;",
                        composer,
                    )),
            )
        val iconRow =
            staticMethod(
                renderer,
                "d",
                "V",
                *(if (latest) arrayOf<String?>("Ljava/util/List;", uiModifier, composer, "I")
                else arrayOf<String?>("I", uiModifier, "Ljava/util/List;", composer)),
            )
        val draw = staticMethod(renderer, "c", "V", type(badge), uiModifier, composer, "I")
        check(
            ref(trailing, type(composeCommon)!! + "->i:Ljava/lang/Integer;"),
            "Compose native trailing uses true unread count",
        )
        check(ref(trailing, "unread_count"), "Compose native unread badge tag")
        check(ref(trailing, type(renderer)!! + "->a("), "Compose trailing builds native icon list")
        check(
            ref(iconList, type(renderer)!! + "->d("),
            "Compose date column calls horizontal badge row",
        )
        check(
            ref(iconRow, type(renderer)!! + "->c("),
            "Compose horizontal row renders individual badge models",
        )
        val arrangement = if (latest) "c2.i" else "a2.b"
        val rowPolicy = if (latest) "c2.v3" else "a2.t1"
        field(arrangement, "a", type(arrangement + (if (latest) "\$l" else "\$k")), true)
        val spacing =
            method(
                arrangement + "\$j",
                "<init>",
                "V",
                "F",
                "Z",
                type(if (latest) "c2.i\$k" else "lj8.p"),
            )
        field(arrangement + "\$j", "a", "F")
        field(arrangement + "\$j", "b", "Z")
        field(arrangement + "\$j", "c", type(if (latest) "c2.i\$k" else "lj8.p"))
        check(
            ref(spacing, type(arrangement + "\$j")!! + "->a:F"),
            "Native SpacedAligned constructor stores dp gap",
        )
        check(
            ref(method(arrangement + "\$j", "a", "F"), type(arrangement + "\$j")!! + "->d:F"),
            "Native arrangement exposes spacing to measurement",
        )
        check(
            cls(arrangement + "\$j")!!.getInterfaces()!!.contains(type(arrangement + "\$f")) &&
                cls(arrangement + "\$f")!!.getInterfaces()!!.contains(type(arrangement + "\$e")),
            "Native spaced arrangement implements horizontal contract",
        )
        staticMethod(
            rowPolicy,
            "a",
            type(if (latest) "c2.x3" else "a2.u1"),
            type(arrangement + "\$e"),
            type(if (latest) "b4.b\$c" else "m3.d\$c"),
            composer,
            "I",
        )
        check(ref(iconRow, type(arrangement)!! + "->a:"), "Outer icon row uses Start arrangement")
        check(
            ref(iconRow, type(rowPolicy)!! + "->a("),
            "Outer icon row passes arrangement to native measure policy",
        )
        check(
            !ref(draw, type(arrangement)!! + "->a:"),
            "Inner badge row does not use outer Start arrangement",
        )
        check(ref(draw, type(badge)!! + "->e:J"), "Compose renderer reads badge background")
        val image = if (latest) "u1.t1" else "s1.c1"
        staticMethod(
            image,
            "a",
            "V",
            type(if (latest) "m4.a" else "x3.b"),
            "Ljava/lang/String;",
            uiModifier,
            type(if (latest) "b4.b" else "m3.d"),
            type(if (latest) "z4.n" else "i4.m"),
            "F",
            type(if (latest) "i4.d0" else "t3.d0"),
            composer,
            "I",
            "I",
        )
        check(
            ref(draw, type(image)!! + "->a("),
            "Native badge renders icon with optional tint/description",
        )
        val painter = if (latest) "h5.d" else "q4.d"
        val loadPainter =
            staticMethod(
                painter,
                "a",
                type(if (latest) "m4.a" else "x3.b"),
                *(if (latest) arrayOf<String?>("I", composer, "I")
                else arrayOf<String?>("I", "I", composer)),
            )
        check(
            ref(draw, type(painter)!! + "->a("),
            "Native badge fallback loads selected drawable resource",
        )
        check(ref(loadPainter, ".xml"), "Native painter distinguishes XML vector resources")
        check(
            ref(loadPainter, "Landroidx/compose/ui/graphics/painter/BitmapPainter;-><init>("),
            "Native painter supports bitmap eye resource as well as vectors",
        )
        if (latest) method("i4.t", "<init>", "V", "I", "J")
        else method("t3.r", "<init>", "V", "J", "I", "Landroid/graphics/BlendModeColorFilter;")
        staticMethod(
            if (latest) "ly8.d3" else "pm8.h3",
            "a",
            type(if (latest) "ly8.c3" else "pm8.g3"),
            "Ljava/lang/Object;",
        )
        staticMethod(
            if (latest) "ap4.c" else "z2.o3",
            if (latest) "c" else "b",
            type(if (latest) "j3.l2" else "z2.p1"),
            type(if (latest) "ly8.b3" else "pm8.f3"),
            composer,
            "I",
        )
        field(if (latest) "ra2.r" else "au1.v", "a", type(if (latest) "j3.c5" else "z2.z3"), true)
        method(
            if (latest) "j3.b1" else "z2.l",
            if (latest) "K" else "i",
            "Ljava/lang/Object;",
            type(if (latest) "j3.j3" else "z2.h2"),
        )
        method(if (latest) "p92.a" else "ys1.a", "a", "J", "I")
        val themePainter =
            staticMethod(
                "com.linecorp.line.compose.theme.i",
                "g",
                "Lcom/linecorp/line/compose/theme/ThemePainter;",
                "Ljava/util/Set;",
                "Lcom/linecorp/line/compose/theme/d;",
                composer,
                "I",
                "I",
            )
        val first = themePainter!!.getImplementation()!!.getInstructions()!!.iterator()!!.next()
        val keysRegister = themePainter!!.getImplementation()!!.getRegisterCount() - 5
        check(
            first is ReferenceInstruction &&
                first is FiveRegisterInstruction &&
                (first as ReferenceInstruction).getReference()!!.toString() ==
                    "Ljava/lang/Object;->getClass()Ljava/lang/Class;" &&
                (first as FiveRegisterInstruction).getRegisterCount() == 1 &&
                (first as FiveRegisterInstruction).getRegisterC() == keysRegister,
            "Native theme painter immediately rejects null icon key set",
        )
        check(
            ref(
                draw,
                if (latest) "Lkotlin/Pair;->b:Ljava/lang/Object;"
                else "Lkotlin/Pair;->component2()Ljava/lang/Object;",
            ),
            "Native icon renderer consumes pair theme keys",
        )
        check(
            ref(draw, "Lcom/linecorp/line/compose/theme/i;->g("),
            "Native icon keys reach non-null theme resolver",
        )
        verifyPopup(latest, composer, uiModifier)
        println("Verified " + (if (latest) "26.17.0" else "26.7.0"))
        classes = null
    }

    fun verifyPopup(latest: Boolean, composer: String?, modifier: String?) {
        val fn0 = type(if (latest) "ev8.a" else "lj8.a")
        val fn1 = type(if (latest) "ev8.l" else "lj8.l")
        val fn2 = type(if (latest) "ev8.p" else "lj8.p")
        val model = if (latest) "ej1.b" else "qv0.c3\$a"
        val chatType = if (latest) "ej1.a" else "qv0.o2"
        field(model, "a", "Ljava/lang/String;")
        field(model, "b", type(chatType))
        check(
            cls(chatType)!!.getSuperclass() == "Ljava/lang/Enum;",
            "Popup chat type uses stable enum names",
        )
        for (name in
            arrayOf<String?>(
                "SINGLE",
                "GROUP",
                "ROOM",
                "OA",
                "OPEN_CHAT",
                "MEMO",
                "SERVICE_CHAT",
            )) field(chatType, name, type(chatType), true)
        check(
            ref(method(model, "toString", "Ljava/lang/String;"), "chatId="),
            "Popup model exposes selected chat ID",
        )
        val button = if (latest) "pa2.r" else "yt1.t"
        val nativeButton =
            staticMethod(button, "a", "V", fn0, modifier, fn2, fn2, composer, "I", "I")
        check(
            !ref(nativeButton, type(button)!! + "->a("),
            "Native button does not recursively render more action buttons",
        )
        val actions: Method?
        if (latest) {
            actions = staticMethod("n71.f", "a", "V", type(model), fn1, composer, "I")
            staticMethod("n71.f", "b", "Ljava/util/ArrayList;", type(model))
            check(
                ref(actions, "Ln71/f;->b("),
                "Popup renderer uses same native action factory as counter",
            )
            field("o71.g", "a", fn0)
            field("o71.g", "c", type("m71.t3"))
            check(
                cls("o71.g")!!.getInterfaces()!!.contains(fn1),
                "Popup selection callback exact function hierarchy",
            )
            check(
                ref(
                    method("o71.g", "invoke", "Ljava/lang/Object;", "Ljava/lang/Object;"),
                    "Lo71/g;->a:",
                ),
                "Native selection callback owns popup dismiss closure",
            )
            staticMethod(
                "d3.dh",
                "c",
                "V",
                "Ljava/lang/String;",
                modifier,
                "J",
                type("l2.x3"),
                "J",
                type("q5.i0"),
                type("q5.o"),
                "J",
                type("x5.i"),
                type("x5.h"),
                "J",
                "I",
                "Z",
                "I",
                "I",
                fn1,
                type("m5.v3"),
                composer,
                "I",
                "I",
                "I",
            )
            val label =
                method(
                    "n71.d",
                    "invoke",
                    "Ljava/lang/Object;",
                    "Ljava/lang/Object;",
                    "Ljava/lang/Object;",
                )
            check(ref(label, "Ld3/dh;->c("), "Popup label calls exact native Text renderer")
            check(
                literal(label, 262142),
                "Popup Text defaults include all optional arguments in26.17",
            )
        } else {
            actions = staticMethod("rv0.l", "b", "V", fn0, fn1, fn1, type("qv0.c3"), composer, "I")
            staticMethod(
                "u2.se",
                "b",
                "V",
                "Ljava/lang/String;",
                modifier,
                "J",
                "J",
                type("z4.j0"),
                type("z4.p"),
                "J",
                type("g5.i"),
                type("g5.h"),
                "J",
                "I",
                "Z",
                "I",
                "I",
                fn1,
                type("v4.c1"),
                composer,
                "I",
                "I",
                "I",
            )
            val label =
                method(
                    "jl3.g",
                    "invoke",
                    "Ljava/lang/Object;",
                    "Ljava/lang/Object;",
                    "Ljava/lang/Object;",
                )
            check(ref(label, "Lu2/se;->b("), "Popup label calls exact native Text renderer")
            check(
                literal(label, 131070),
                "Popup Text defaults include all optional arguments in26.7",
            )
        }
        check(ref(actions, type(button)!! + "->a("), "Scoped popup actions render native buttons")
        check(literal(actions, 6), "Native menu defaults modifier and icon with mask6")
        field(
            "androidx.compose.ui.platform.AndroidCompositionLocals_androidKt",
            "b",
            type(if (latest) "j3.c5" else "z2.z3"),
            true,
        )
        check(
            ref(
                method(
                    if (latest) "c5.h1"
                    else "androidx.compose.ui.platform.AndroidCompositionLocals_androidKt\$b",
                    "invoke",
                    "Ljava/lang/Object;",
                ),
                "LocalContext",
            ),
            "Popup composition key is LocalContext rather than another local",
        )
        method(
            if (latest) "j3.b1" else "z2.l",
            if (latest) "K" else "i",
            "Ljava/lang/Object;",
            type(if (latest) "j3.j3" else "z2.h2"),
        )
    }

    fun literal(method: Method?, value: Int): Boolean {
        for (instruction in method!!.getImplementation()!!.getInstructions()!!) if (
            instruction is NarrowLiteralInstruction &&
                (instruction as NarrowLiteralInstruction).getNarrowLiteral() == value
        )
            return true
        return false
    }

    fun staticMethod(
        owner: String?,
        name: String?,
        returns: String?,
        vararg params: String?,
    ): Method? {
        for (m in cls(owner)!!.getMethods()!!) if (
            m!!.getName() == name &&
                m!!.getReturnType() == returns &&
                m!!.getParameterTypes()!!.toString() == Arrays.asList<String?>(*params)!!.toString()
        ) {
            check((m!!.getAccessFlags() and 9) == 9, "Public static method " + owner + "." + name)
            return m
        }
        throw AssertionError("Missing static method " + owner + "." + name)
    }

    fun type(name: String?): String? {
        return "L" + name!!.replace('.', '/') + ";"
    }

    fun cls(name: String?): ClassDef? {
        val value = classes!!.get(type(name))
        if (value == null) throw AssertionError("Missing class " + name!!)
        return value
    }

    fun method(
        owner: String?,
        name: String?,
        returns: String?,
        vararg parameters: String?,
    ): Method? {
        for (method in cls(owner)!!.getMethods()!!) {
            if (
                method!!.getName() == name &&
                    method!!.getReturnType() == returns &&
                    method!!.getParameterTypes()!!.toString() ==
                        Arrays.asList<String?>(*parameters)!!.toString()
            ) {
                check(
                    (method!!.getAccessFlags() and 1) != 0 &&
                        (method!!.getAccessFlags() and 8) == 0,
                    "Public instance method " + owner + "." + name,
                )
                return method
            }
        }
        throw AssertionError("Method mismatch " + owner + "." + name)
    }

    fun inherited(
        owner: String?,
        name: String?,
        returns: String?,
        vararg parameters: String?,
    ): Boolean {
        var current = cls(owner)
        while (current != null) {
            for (method in current!!.getMethods()!!) {
                if (
                    method!!.getName() == name &&
                        method!!.getReturnType() == returns &&
                        method!!.getParameterTypes()!!.toString() ==
                            Arrays.asList<String?>(*parameters)!!.toString()
                )
                    return true
            }
            current = classes!!.get(current!!.getSuperclass())
        }
        return false
    }

    @JvmOverloads
    fun field(owner: String?, name: String?, type: String?, isStatic: Boolean = false) {
        for (field in cls(owner)!!.getFields()!!) {
            if (
                field!!.getName() == name &&
                    field!!.getType() == type &&
                    ((field!!.getAccessFlags() and 8) != 0) == isStatic
            ) {
                check(true, "Exact field " + owner + "." + name)
                return
            }
        }
        throw AssertionError("Field mismatch " + owner + "." + name)
    }

    fun ref(method: Method?, needle: String?): Boolean {
        if (method!!.getImplementation() == null) return false
        for (instruction in method!!.getImplementation()!!.getInstructions()!!) {
            if (
                instruction is ReferenceInstruction &&
                    (instruction as ReferenceInstruction)
                        .getReference()!!
                        .toString()!!
                        .contains(needle!!)
            )
                return true
        }
        return false
    }

    fun check(valid: Boolean, name: String?) {
        if (!valid) throw AssertionError(name)
        count++
        println("OK " + name!!)
    }
}
