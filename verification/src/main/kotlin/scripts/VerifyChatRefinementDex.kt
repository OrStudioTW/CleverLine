package scripts

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.*
import com.android.tools.smali.dexlib2.iface.instruction.*
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.*

object VerifyChatRefinementDex {

    var count: Int = 0

    var classes: MutableMap<String?, ClassDef?>? = null

    @Throws(Exception::class)
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size == 0) throw IllegalArgumentException("Pass pinned original LINE APKs")
        for (arg in args) verify(File(arg))
        println("PASS: " + count + " DEX assertions across " + args.size + " APK(s)")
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
        for (entry in container!!.getDexEntryNames()!!) {
            for (cls in container!!.getEntry(entry)!!.getDexFile()!!.getClasses()!!) classes!!.put(
                cls!!.getType(),
                cls,
            )
        }
        val holder = if (latest) "jr1.j" else "de1.j"
        val data = if (latest) "ve1.h" else "t21.h"
        val common = if (latest) "ve1.c" else "t21.c"
        val footer = if (latest) "cs1.f" else "ve1.b"
        val clock = if (latest) "cs1.g" else "ve1.c"
        val bind =
            method(
                holder,
                if (latest) "K0" else "J0",
                "V",
                type(if (latest) "ne1.e" else "l21.c"),
                type(if (latest) "gh1.b" else "d51.b"),
                type(data),
                "I",
                type(if (latest) "xi6.n" else "lp5.m"),
                type(if (latest) "w52.b" else "jp1.b"),
                "Z",
            )
        method(holder, "M0", type(footer))
        method(data, "b", type(common))
        field(footer, if (latest) "z" else "s", type(clock))
        field(clock, "a", "Landroid/widget/TextView;")
        field(common, "a", "Ljava/lang/String;")
        field(common, "c", "J")
        check(ref(bind, type(data) + "->b()" + type(common)), "Binder reads exact common data")
        check(
            ref(bind, "Landroid/text/format/DateUtils;->formatDateTime"),
            "Native timestamp formatting",
        )
        check(
            ref(bind, "Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V"),
            "Binder writes native clock",
        )
        check(
            ref(bind, type(footer) + "->" + (if (latest) "z" else "s") + ":" + type(clock)),
            "Binder uses exact clock controller",
        )
        val description = method(common, "toString", "Ljava/lang/String;")
        check(
            ref(description, "ChatMessageCommonViewData(chatId="),
            "Common model chat identity semantics",
        )
        check(ref(description, ", serverMessageId="), "Common model server identity semantics")
        check(
            ref(description, type(common)!! + "->c:J"),
            "Server field participates in model identity description",
        )
        val fragment = "com.linecorp.chathistory.menu.ChatHistoryMenuFragment"
        val adapter = if (latest) "w50.s" else "xy.q"
        val adapterBase = if (latest) "ak8.f" else "i88.f"
        val menuData = if (latest) "w50.c3" else "xy.v2"
        val item = if (latest) "a60.z" else "bz.z"
        val itemBase = if (latest) "a60.a" else "bz.a"
        val callback = if (latest) "ev8.l" else "lj8.l"
        val rowHolder = if (latest) "g60.o0" else "hz.n0"
        val iface = type(adapterBase + "\$c")
        val created =
            method(fragment, "onViewCreated", "V", "Landroid/view/View;", "Landroid/os/Bundle;")
        check(inherited(fragment, "onDestroyView", "V"), "Fragment destruction callback exists")
        field(fragment, "c", type(adapter))
        field(fragment, "e", type(menuData))
        field(menuData, "a", "Ljava/lang/String;")
        field(adapterBase, "c", "Ljava/util/ArrayList;")
        field(itemBase, "c", "I")
        check(cls(adapter)!!.getSuperclass() == type(adapterBase), "Native adapter base")
        check(cls(item)!!.getSuperclass() == type(itemBase), "Native generic menu item base")
        check(cls(itemBase)!!.getInterfaces()!!.contains(iface), "Native item adapter interface")
        check((cls(item)!!.getAccessFlags() and 0x400) == 0, "Generic native item is concrete")
        method(item, "<init>", "V", "I", "I", "I", "Z", "Z", type(callback))
        method(callback, "invoke", "Ljava/lang/Object;", "Ljava/lang/Object;")
        field(
            if (latest) "nu8.i0" else "kotlin.Unit",
            if (latest) "a" else "INSTANCE",
            type(if (latest) "nu8.i0" else "kotlin.Unit"),
            true,
        )
        check(
            inherited(adapter, "notifyItemInserted", "V", "I"),
            "Native adapter insertion notification",
        )
        val rowBind = method(rowHolder, if (latest) "I0" else "G0", "V", iface)
        field(rowHolder, "u", "Landroid/widget/TextView;")
        check(ref(rowBind, type(itemBase)!! + "->c:I"), "Native row reads title resource")
        check(ref(rowBind, "Landroid/widget/TextView;->setText(I)V"), "Native row writes title")
        check(
            ref(rowBind, "Landroid/widget/ImageView;->setImageResource(I)V"),
            "Native row writes icon",
        )
        check(ref(rowBind, "setOnClickListener"), "Native row click binding")
        val menuDescription = method(menuData, "toString", "Ljava/lang/String;")
        check(ref(menuDescription, "ChatMenuData(chatId="), "Menu current-chat data semantics")
        check(
            ref(created, type(adapter)),
            "Fragment constructs and installs supported native adapter",
        )
        println("Verified " + (if (latest) "26.17.0" else "26.7.0") + " marker and menu contracts")
        classes = null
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
