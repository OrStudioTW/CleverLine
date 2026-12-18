package tw.orstudio.cleverline.resolver

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DexGraphMemoryTest {
    @Test fun runtimeLookupRetainsAtMostOneSmallClassWindowAcrossDexSources() {
        val paths = (0..1).map { source ->
            Files.createTempFile("cleverline-graph-$source-", ".dex").toFile().also { path ->
                val classes = (0..DexGraph.MAX_RETAINED_CLASSES).map { index ->
                    ImmutableClassDef(
                        "Lfixture/S${source}C$index;", 1, "Ljava/lang/Object;",
                        emptyList(), null, emptyList(), emptyList(), emptyList()
                    )
                }
                DexPool.writeTo(path.absolutePath, ImmutableDexFile(Opcodes.getDefault(), classes))
            }
        }
        try {
            DexGraph(paths, oracle = { emptyList() }).use { graph ->
                for (source in 0..1) {
                    for (index in 0..DexGraph.MAX_RETAINED_CLASSES) {
                        assertEquals("Lfixture/S${source}C$index;", graph.clazz("Lfixture/S${source}C$index;").type)
                        assertTrue(graph.retainedClassCount <= DexGraph.MAX_RETAINED_CLASSES)
                    }
                }
                assertEquals("Lfixture/S0C0;", graph.clazz("Lfixture/S0C0;").type)
                assertTrue(graph.retainedClassCount <= DexGraph.MAX_RETAINED_CLASSES)
            }
        } finally {
            paths.forEach { it.delete() }
        }
    }
}
