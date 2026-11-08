package tw.orstudio.cleverline

import org.junit.Assert.*
import org.junit.Test

class HomeCleanerStateTest {

    @Test
    fun repeatedCollapsedLayoutsDoNotOverwriteRestoreSize() {
        val state = HomeCleaner.HiddenState(0)
        state.recordObservedSize(-1, -2)
        for (frame in 0..99) state.recordObservedSize(0, 0)
        assertEquals(-1, state.width.toLong())
        assertEquals(-2, state.height.toLong())
    }

    @Test
    fun nativeRebindingUpdatesRestoreSizeBeforeCollapse() {
        val state = HomeCleaner.HiddenState(4)
        state.recordRequestedSize(-1, 120)
        state.recordObservedSize(0, 0)
        state.recordRequestedSize(-1, 240)
        state.recordObservedSize(0, 0)
        assertEquals(240, state.height.toLong())
        assertEquals(-1, state.width.toLong())
        assertEquals(4, state.visibility.toLong())
    }

    @Test
    fun explicitNativeZeroIsPreservedUnlikeObservedCollapsedZero() {
        val state = HomeCleaner.HiddenState(8)
        state.recordRequestedSize(-1, 120)
        state.recordRequestedSize(-1, 0)
        state.recordObservedSize(0, 0)
        assertEquals(0, state.height.toLong())
        assertEquals(-1, state.width.toLong())
    }

    @Test
    fun directNativeDimensionMutationIsRememberedWithoutLosingTheOtherAxis() {
        val state = HomeCleaner.HiddenState(0)
        state.recordRequestedSize(-1, 120)
        state.recordObservedSize(0, 360)
        assertEquals(-1, state.width.toLong())
        assertEquals(360, state.height.toLong())
    }
}
