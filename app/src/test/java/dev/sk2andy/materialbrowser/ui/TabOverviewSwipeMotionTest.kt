package dev.sk2andy.materialbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabOverviewSwipeMotionTest {
    @Test
    fun `the page continues moving beyond either chrome commit threshold`() {
        val early = TabOverviewSwipeMotion.progress(24f, 128f)
        val later = TabOverviewSwipeMotion.progress(56f, 128f)
        val far = TabOverviewSwipeMotion.progress(112f, 128f)

        assertTrue(early > 0f)
        assertTrue(TabOverviewSwipeMotion.translationDp(far) < TabOverviewSwipeMotion.translationDp(later))
        assertTrue(TabOverviewSwipeMotion.scale(later) < TabOverviewSwipeMotion.scale(early))
        assertEquals(1f, TabOverviewSwipeMotion.progress(1000f, 128f), 0f)
    }

    @Test
    fun `only movement past the drawer position counts for dismissal`() {
        assertEquals(0f, TabOverviewSwipeMotion.overdrag(127f, 128f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.overdrag(128f, 128f), 0f)
        assertEquals(12f, TabOverviewSwipeMotion.overdrag(140f, 128f), 0f)
        assertEquals(1f, TabOverviewSwipeMotion.progress(140f, 128f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.overdrag(Float.NaN, 128f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.overdrag(140f, 0f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.dismissThreshold(-20f), 0f)
        assertEquals(159f, TabOverviewSwipeMotion.dismissThreshold(300f), 0.001f)
    }

    @Test
    fun `reversing restores the original pose`() {
        assertEquals(0f, TabOverviewSwipeMotion.progress(-16f, 128f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.progress(64f, 0f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.progress(Float.NaN, 128f), 0f)
        assertEquals(1f, TabOverviewSwipeMotion.scale(0f), 0f)
    }
}
