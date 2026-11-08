package scripts

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import java.io.File

object VerifyLineSample {

    var assertions: Int = 0

    @Throws(Exception::class)
    @JvmStatic
    fun main(args: Array<String>) {
        val dex = DexFileFactory.loadDexContainer(File(args[0]), Opcodes.getDefault())
        var fragment: ClassDef? = null
        var constraints: ClassDef? = null
        val superclasses = java.util.HashMap<String?, String?>()
        for (name in dex!!.getDexEntryNames()!!) {
            for (cls in dex!!.getEntry(name)!!.getDexFile()!!.getClasses()!!) {
                superclasses.put(cls!!.getType(), cls!!.getSuperclass())
                if (
                    cls!!.getType() ==
                        "Lcom/linecorp/line/settings/lab/LineUserLabSettingsFragment;"
                )
                    fragment = cls
                if (
                    cls!!
                        .getType()!!
                        .startsWith("Landroidx/constraintlayout/widget/ConstraintLayout$") &&
                        "Landroid/view/ViewGroup\$MarginLayoutParams;" == cls!!.getSuperclass()
                )
                    constraints = cls
            }
        }
        check(fragment != null, "Labs fragment exists")
        check(
            fragment!!.getSuperclass() ==
                "Lcom/linecorp/line/settings/base/LineUserSettingItemListFragment;",
            "Labs superclass",
        )
        var methodFound = false
        for (m in fragment!!.getMethods()!!) {
            if (
                m!!.getName() == "onViewCreated" &&
                    m!!.getReturnType() == "V" &&
                    m!!.getParameterTypes()!!.toString() ==
                        "[Landroid/view/View;, Landroid/os/Bundle;]"
            ) {
                check((m!!.getAccessFlags() and 1) != 0, "Lifecycle method public")
                check(m!!.getImplementation() != null, "Lifecycle method has code")
                methodFound = true
            }
        }
        check(methodFound, "Exact lifecycle signature")
        check(constraints != null, "Host ConstraintLayout LayoutParams")
        check(
            (constraints!!.getAccessFlags() and 1) != 0,
            "LayoutParams class public for reflection",
        )
        var writableInts = 0
        for (f in constraints!!.getFields()!!) {
            if (
                f!!.getType() == "I" &&
                    (f!!.getAccessFlags() and 1) != 0 &&
                    (f!!.getAccessFlags() and (8 or 16)) == 0
            )
                writableInts++
        }
        check(writableInts >= 8, "Writable host constraint fields")
        var xmlConstructor = false
        for (m in constraints!!.getMethods()!!) {
            if (
                m!!.getName() == "<init>" &&
                    m!!.getParameterTypes()!!.toString() ==
                        "[Landroid/content/Context;, Landroid/util/AttributeSet;]"
            )
                xmlConstructor = true
        }
        check(xmlConstructor, "Host XML LayoutParams constructor")
        check(
            isSubclass(
                superclasses,
                "Ljp/naver/line/android/common/view/header/SingleLineDoubleTextVIew;",
                "Landroid/widget/TextView;",
            ),
            "Native header title supports TextView API",
        )
        check(
            isSubclass(
                superclasses,
                "Ljp/naver/line/android/common/view/TintableDImageView;",
                "Landroid/widget/ImageView;",
            ),
            "Native header back supports ImageView API",
        )
        println("PASS: " + assertions + " original-DEX hook/constraint assertions")
    }

    fun isSubclass(superclasses: Map<String?, String?>?, type: String?, parent: String?): Boolean {
        var type = type
        val seen = java.util.HashSet<String?>()
        while (type != null && seen.add(type)) {
            if (type == parent) return true
            type = superclasses!!.get(type)
        }
        return false
    }

    fun check(passed: Boolean, name: String?) {
        assertions++
        if (!passed) throw AssertionError(name)
    }
}
