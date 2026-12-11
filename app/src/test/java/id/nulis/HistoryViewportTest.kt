package id.nulis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryViewportTest {
    @Test
    fun deletedPagesLeaveNoEmptyOrPartialSteps() {
        val h = History<String>()
        h.record(1, "a", "b"); h.commit()
        h.record(2, "x", "y"); h.commit() // seluruh langkah milik halaman yang dihapus
        h.record(1, "b", "c"); h.record(2, "y", "z"); h.commit()
        h.record(2, "z", "w") // masih terbuka
        h.forget(setOf(2L))
        assertEquals(mapOf(1L to "b"), h.undo())
        assertEquals(mapOf(1L to "a"), h.undo())
        assertNull(h.undo())
        h.forget(setOf(1L))
        assertFalse(h.canRedo)
    }

    @Test
    fun oneGestureAcrossPagesIsOneStep() {
        val h = History<String>()
        h.record(1, "a", "b")
        h.record(2, "x", "y")
        h.record(1, "b", "c") // gosokan berikutnya di gerakan yang sama
        h.commit()
        assertEquals(mapOf(1L to "a", 2L to "x"), h.undo())
        assertNull(h.undo())
        assertEquals(mapOf(1L to "c", 2L to "y"), h.redo())
        assertNull(h.redo())
    }

    @Test
    fun newChangeDropsRedoAndOldStepsAreTrimmed() {
        val h = History<Int>(limit = 2)
        for (i in 0..2) {
            h.record(1, i, i + 1)
            h.commit()
        }
        assertEquals(mapOf(1L to 2), h.undo())
        assertTrue(h.canRedo)
        h.record(1, 2, 9)
        assertFalse(h.canRedo)
        assertTrue(h.canUndo)
        assertEquals(mapOf(1L to 2), h.undo()) // gerakan yang belum di-commit ikut bisa dibatalkan
        assertEquals(mapOf(1L to 1), h.undo())
        assertNull(h.undo())
    }

    @Test
    fun releasingAPullDoesNotJumpOnceThePageIsAdded() {
        val layout = PageLayout.A4
        val (w, h) = 2032f to 2800f
        val held = Viewport(y = 1e6f).clamped(layout, w, h, pages = 2, pulling = true)
        assertTrue(held.pull(layout, w, h, 2) >= ADD_PAGE_PULL)
        assertEquals(held, held.clamped(layout, w, h, pages = 3, pulling = false))
    }

    @Test
    fun animationStartsAndEndsExactly() {
        val a = Viewport(1f, 0f, 100f)
        val b = Viewport(2f, 50f, 900f)
        assertEquals(a, a.towards(b, 0f))
        assertEquals(b, a.towards(b, 1f))
        assertEquals(Viewport(1.5f, 25f, 500f), a.towards(b, 0.5f))
    }

    @Test
    fun layoutFollowsPaperSizeAndOrientation() {
        assertEquals(PageLayout.A4, PageLayout.of(PageSize.A4, landscape = false))
        val a5 = PageLayout.of(PageSize.A5, landscape = true)
        assertEquals(2100f, a5.width)
        assertEquals(1480f, a5.height)
        for (size in PageSize.entries) for (land in listOf(false, true)) {
            val l = PageLayout.of(size, land)
            assertEquals(0f, l.pitch % GRAIN_TILE) // butir pensil tidak bergeser saat goresan pindah halaman
            assertTrue(l.gap > 0f)
        }
    }

    @Test
    fun discardedSessionLeavesNoUndoStep() {
        val h = History<Int>()
        h.record(1L, 0, 1)
        h.record(1L, 1, 0)
        h.discard()
        assertEquals(false, h.canUndo)
    }
}
