package scripts

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import java.io.File
import java.util.HashMap

object VerifyUnsendDex {

    private var assertionCount: Int = 0

    @Throws(Exception::class)
    @JvmStatic
    fun main(args: Array<String>) {
        val line17Apk = if (args.size > 0) args[0] else "work/samples/line-26.17.0/base.apk"
        val line7Apk = if (args.size > 1) args[1] else "work/samples/line-26.7.0/base.apk"
        val refApk =
            if (args.size > 2) args[2] else "work/reference/privatelein-10.3.5/reference.apk"
        val line17 = loadClasses(line17Apk)
        val line7 = loadClasses(line7Apk)
        val ref = loadClasses(refApk)
        // =============================================================

        // 1. LINE 26.17.0 Bytecode Contract Verifications

        // =============================================================

        // Inbound recall operation handler: ls8.z0

        val z0_17 = line17!!.get("Lls8/z0;")
        require(z0_17 != null, "[26.17] ls8.z0 handler class exists")
        require("Lks8/a;" == z0_17!!.getSuperclass(), "[26.17] ls8.z0 extends ks8.a")
        require(hasField(z0_17, "c", "Lmm8/e0;"), "[26.17] ls8.z0 field c: mm8.e0 (talk processor)")
        require(hasField(z0_17, "d", "Ldc5/u;"), "[26.17] ls8.z0 field d: dc5.u")
        require(
            hasMethod(z0_17, "<init>", "[Lmm8/e0;, Llu8/de;, I]", "V"),
            "[26.17] ls8.z0 constructor <init>(mm8.e0, lu8.de, int)V",
        )
        require(
            hasMethod(
                z0_17,
                "b",
                "[Lks8/t0;, Llu8/ee;, Lkotlin/coroutines/Continuation;]",
                "Ljava/lang/Object;",
            ),
            "[26.17] ls8.z0 method b(ks8.t0, lu8.ee, Continuation) -> Object",
        )
        // Base class: ks8.a (AbstractReceiveOperation)

        val ks8a = line17!!.get("Lks8/a;")
        require(ks8a != null, "[26.17] ks8.a base class exists")
        require(hasField(ks8a, "a", "Llu8/de;"), "[26.17] ks8.a field a: lu8.de (opType enum)")
        require(
            hasMethod(ks8a, "<init>", "[Llu8/de;]", "V"),
            "[26.17] ks8.a constructor <init>(lu8.de)V",
        )
        // Success result class: ks8.a$a$c

        val succ_17 = line17!!.get("Lks8/a\$a\$c;")
        require(succ_17 != null, "[26.17] ks8.a\$a\$c success result class exists")
        require("Lks8/a\$a;" == succ_17!!.getSuperclass(), "[26.17] ks8.a\$a\$c extends ks8.a\$a")
        require(
            hasMethod(succ_17, "<init>", "[Z]", "V"),
            "[26.17] ks8.a\$a\$c constructor <init>(boolean)V",
        )
        require(hasField(succ_17, "a", "Z"), "[26.17] ks8.a\$a\$c field a: boolean")
        // Operation entity: lu8.ee

        val ee_17 = line17!!.get("Llu8/ee;")
        require(ee_17 != null, "[26.17] lu8.ee operation class exists")
        require(hasField(ee_17, "a", "J"), "[26.17] lu8.ee field a: long (global revision cursor)")
        require(hasField(ee_17, "b", "J"), "[26.17] lu8.ee field b: long (createdTime)")
        require(hasField(ee_17, "c", "Llu8/de;"), "[26.17] lu8.ee field c: lu8.de (type)")
        require(hasField(ee_17, "d", "I"), "[26.17] lu8.ee field d: int (reqSeq)")
        require(
            hasField(ee_17, "g", "Ljava/lang/String;"),
            "[26.17] lu8.ee field g: String (param1 / chatId)",
        )
        require(
            hasField(ee_17, "h", "Ljava/lang/String;"),
            "[26.17] lu8.ee field h: String (param2 / serverId)",
        )
        require(
            hasField(ee_17, "i", "Ljava/lang/String;"),
            "[26.17] lu8.ee field i: String (param3 / silent)",
        )
        require(hasField(ee_17, "j", "Llu8/pd;"), "[26.17] lu8.ee field j: lu8.pd (message)")
        // Operation type enum: lu8.de

        val de_17 = line17!!.get("Llu8/de;")
        require(de_17 != null, "[26.17] lu8.de OpType enum exists")
        require(
            hasField(de_17, "NOTIFIED_DESTROY_MESSAGE", "Llu8/de;"),
            "[26.17] lu8.de has constant NOTIFIED_DESTROY_MESSAGE",
        )
        // Talk operation processor: mm8.e0

        val e0_17 = line17!!.get("Lmm8/e0;")
        require(e0_17 != null, "[26.17] mm8.e0 talk processor exists")
        require(
            hasField(e0_17, "c", "Landroid/database/sqlite/SQLiteDatabase;"),
            "[26.17] mm8.e0 field c: SQLiteDatabase",
        )
        require(
            hasField(e0_17, "B", "Lca0/d0;"),
            "[26.17] mm8.e0 field B: ca0.d0 (current user MID provider)",
        )
        require(hasField(e0_17, "v", "Lmm8/v1;"), "[26.17] mm8.e0 field v: mm8.v1")
        // Current user MID provider interface: ca0.d0

        val ca0d0 = line17!!.get("Lca0/d0;")
        require(ca0d0 != null, "[26.17] ca0.d0 MID provider interface exists")
        require(
            hasMethod(ca0d0, "getMid", "[]", "Ljava/lang/String;"),
            "[26.17] ca0.d0 declares getMid() -> String",
        )
        // Message repository accessor: mm8.v1

        val v1_17 = line17!!.get("Lmm8/v1;")
        require(v1_17 != null, "[26.17] mm8.v1 repository exists")
        require(
            hasMethod(v1_17, "j", "[Lpm8/k;]", "Lpm8/b;"),
            "[26.17] mm8.v1 method j(pm8.k) -> pm8.b",
        )
        // Message entity: pm8.b

        val pm8b = line17!!.get("Lpm8/b;")
        require(pm8b != null, "[26.17] pm8.b message entity exists")
        require(hasField(pm8b, "b", "J"), "[26.17] pm8.b field b: long (serverMessageId)")
        require(hasField(pm8b, "c", "Ljava/lang/String;"), "[26.17] pm8.b field c: String (chatId)")
        require(
            hasField(pm8b, "e", "Ljava/lang/String;"),
            "[26.17] pm8.b field e: String (fromMid)",
        )
        // Message ID key: pm8.k$b

        val kb = line17!!.get("Lpm8/k\$b;")
        require(kb != null, "[26.17] pm8.k\$b serverId key exists")
        require(
            hasMethod(kb, "<init>", "[Ljava/lang/String;]", "V"),
            "[26.17] pm8.k\$b constructor <init>(String)V",
        )
        // Pipeline execution and batch dispatch: ks8.t1

        val t1_17 = line17!!.get("Lks8/t1;")
        require(t1_17 != null, "[26.17] ks8.t1 pipeline processor exists")
        require(
            hasMethod(t1_17, "c", "[Lks8/t0;, Llu8/ee;, Luu8/c;]", "Ljava/lang/Object;"),
            "[26.17] ks8.t1 method c(t0, ee, continuation) -> Object (advances revision Operation.a)",
        )
        require(
            hasMethod(t1_17, "b", "[Lks8/t0;, Llu8/ee;, Luu8/c;]", "Ljava/lang/Object;"),
            "[26.17] ks8.t1 method b(t0, ee, continuation) -> Object (acknowledges reqSeq Operation.d)",
        )
        // UI listener registration contract: wd8.d$a

        val wd8da = line17!!.get("Lwd8/d\$a;")
        require(wd8da != null, "[26.17] wd8.d\$a in-chat unsend UI observer exists")
        require(hasMethod(wd8da, "f", "[Llu8/ee;]", "V"), "[26.17] wd8.d\$a method f(lu8.ee)V")
        // =============================================================

        // 2. LINE 26.7.0 Bytecode Contract Verifications

        // =============================================================

        // Inbound recall operation handler: vg8.z0

        val z0_7 = line7!!.get("Lvg8/z0;")
        require(z0_7 != null, "[26.7] vg8.z0 handler class exists")
        require("Lug8/a;" == z0_7!!.getSuperclass(), "[26.7] vg8.z0 extends ug8.a")
        require(hasField(z0_7, "c", "Lxa8/k0;"), "[26.7] vg8.z0 field c: xa8.k0 (talk processor)")
        require(hasField(z0_7, "d", "Lol4/q;"), "[26.7] vg8.z0 field d: ol4.q")
        require(
            hasMethod(z0_7, "<init>", "[Lxa8/k0;, Lsi8/yd;, I]", "V"),
            "[26.7] vg8.z0 constructor <init>(xa8.k0, si8.yd, int)V",
        )
        require(
            hasMethod(
                z0_7,
                "b",
                "[Lug8/q0;, Lsi8/zd;, Lkotlin/coroutines/Continuation;]",
                "Ljava/lang/Object;",
            ),
            "[26.7] vg8.z0 method b(ug8.q0, si8.zd, Continuation) -> Object",
        )
        // Base class: ug8.a (AbstractReceiveOperation)

        val ug8a = line7!!.get("Lug8/a;")
        require(ug8a != null, "[26.7] ug8.a base class exists")
        require(hasField(ug8a, "a", "Lsi8/yd;"), "[26.7] ug8.a field a: si8.yd (opType enum)")
        require(
            hasMethod(ug8a, "<init>", "[Lsi8/yd;]", "V"),
            "[26.7] ug8.a constructor <init>(si8.yd)V",
        )
        // Success result class: ug8.a$a$c

        val succ_7 = line7!!.get("Lug8/a\$a\$c;")
        require(succ_7 != null, "[26.7] ug8.a\$a\$c success result class exists")
        require("Lug8/a\$a;" == succ_7!!.getSuperclass(), "[26.7] ug8.a\$a\$c extends ug8.a\$a")
        require(
            hasMethod(succ_7, "<init>", "[Z]", "V"),
            "[26.7] ug8.a\$a\$c constructor <init>(boolean)V",
        )
        require(hasField(succ_7, "a", "Z"), "[26.7] ug8.a\$a\$c field a: boolean")
        // Operation entity: si8.zd

        val zd_7 = line7!!.get("Lsi8/zd;")
        require(zd_7 != null, "[26.7] si8.zd operation class exists")
        require(hasField(zd_7, "a", "J"), "[26.7] si8.zd field a: long (global revision cursor)")
        require(hasField(zd_7, "b", "J"), "[26.7] si8.zd field b: long (createdTime)")
        require(hasField(zd_7, "c", "Lsi8/yd;"), "[26.7] si8.zd field c: si8.yd (type)")
        require(hasField(zd_7, "d", "I"), "[26.7] si8.zd field d: int (reqSeq)")
        require(
            hasField(zd_7, "g", "Ljava/lang/String;"),
            "[26.7] si8.zd field g: String (param1 / chatId)",
        )
        require(
            hasField(zd_7, "h", "Ljava/lang/String;"),
            "[26.7] si8.zd field h: String (param2 / serverId)",
        )
        require(
            hasField(zd_7, "i", "Ljava/lang/String;"),
            "[26.7] si8.zd field i: String (param3 / silent)",
        )
        require(hasField(zd_7, "j", "Lsi8/ld;"), "[26.7] si8.zd field j: si8.ld (message)")
        // Operation type enum: si8.yd

        val yd_7 = line7!!.get("Lsi8/yd;")
        require(yd_7 != null, "[26.7] si8.yd OpType enum exists")
        require(
            hasField(yd_7, "NOTIFIED_DESTROY_MESSAGE", "Lsi8/yd;"),
            "[26.7] si8.yd has constant NOTIFIED_DESTROY_MESSAGE",
        )
        // Talk operation processor: xa8.k0

        val k0_7 = line7!!.get("Lxa8/k0;")
        require(k0_7 != null, "[26.7] xa8.k0 talk processor exists")
        require(
            hasField(k0_7, "c", "Landroid/database/sqlite/SQLiteDatabase;"),
            "[26.7] xa8.k0 field c: SQLiteDatabase",
        )
        require(
            hasField(k0_7, "D", "Lg30/f0;"),
            "[26.7] xa8.k0 field D: g30.f0 (current user MID provider)",
        )
        // Current user MID provider interface: g30.f0

        val g30f0 = line7!!.get("Lg30/f0;")
        require(g30f0 != null, "[26.7] g30.f0 MID provider interface exists")
        require(
            hasMethod(g30f0, "getMid", "[]", "Ljava/lang/String;"),
            "[26.7] g30.f0 declares getMid() -> String",
        )
        // Pipeline execution and batch dispatch: ug8.i1

        val i1_7 = line7!!.get("Lug8/i1;")
        require(i1_7 != null, "[26.7] ug8.i1 pipeline processor exists")
        require(
            hasMethod(i1_7, "b", "[Lug8/q0;, Lsi8/zd;, Lbj8/d;]", "Ljava/lang/Object;"),
            "[26.7] ug8.i1 method b(q0, zd, continuation) -> Object (advances revision Operation.a)",
        )
        require(
            hasMethod(i1_7, "a", "[Lug8/q0;, Lsi8/zd;, Lbj8/d;]", "Ljava/lang/Object;"),
            "[26.7] ug8.i1 method a(q0, zd, continuation) -> Object (acknowledges reqSeq Operation.d)",
        )
        // UI listener registration contract: y18.d$a

        val y18da = line7!!.get("Ly18/d\$a;")
        require(y18da != null, "[26.7] y18.d\$a in-chat unsend UI observer exists")
        // =============================================================

        // 3. Reference Implementation (PrivateLEIN 10.3.5) Checks

        // =============================================================

        val refPrevent = ref!!.get("Lio/github/hiro/LEINs/hooks/PreventUnsendMessage;")
        require(refPrevent != null, "[Reference] PreventUnsendMessage exists")
        require(
            hasField(refPrevent, "a", "Ljava/util/Set;"),
            "[Reference] PreventUnsendMessage.a Set exists",
        )
        require(
            hasField(refPrevent, "b", "Ljava/util/regex/Pattern;"),
            "[Reference] PreventUnsendMessage.b Pattern exists",
        )
        val refUnsend = ref!!.get("Lio/github/hiro/LEINs/hooks/unsend;")
        require(refUnsend != null, "[Reference] unsend exists")
        val refUnsentRec = ref!!.get("Lio/github/hiro/LEINs/hooks/UnsentRec;")
        require(refUnsentRec != null, "[Reference] UnsentRec exists")
        println(
            "PASS: " +
                assertionCount +
                " anti-unsend DEX assertions verified across 26.17.0, 26.7.0, and reference"
        )
    }

    @Throws(Exception::class)
    private fun loadClasses(filePath: String?): Map<String?, ClassDef?>? {
        val container = DexFileFactory.loadDexContainer(File(filePath), Opcodes.getDefault())
        val result = HashMap<String?, ClassDef?>()
        for (entry in container!!.getDexEntryNames()!!) {
            for (cls in container!!.getEntry(entry)!!.getDexFile()!!.getClasses()!!) {
                result.put(cls!!.getType(), cls)
            }
        }
        return result
    }

    private fun hasMethod(
        cls: ClassDef?,
        name: String?,
        params: String?,
        result: String?,
    ): Boolean {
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

    private fun hasField(cls: ClassDef?, name: String?, type: String?): Boolean {
        if (cls == null) return false
        for (field in cls!!.getFields()!!) {
            if (field!!.getName() == name && field!!.getType() == type) {
                return true
            }
        }
        return false
    }

    private fun require(condition: Boolean, description: String?) {
        if (!condition) {
            throw AssertionError("DEX assertion failed: " + description!!)
        }
        assertionCount++
    }
}
