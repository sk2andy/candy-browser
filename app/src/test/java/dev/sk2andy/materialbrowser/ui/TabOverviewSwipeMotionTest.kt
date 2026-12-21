package dev.sk2andy.materialbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `dismissal needs deliberate continuation after the snap at every resistance`() {
        // The extra travel is 30 pixels for this card at this density.
        val thresholds = mapOf(10 to 45f, 40 to 90f, 90 to 165f)
        for ((resistance, required) in thresholds) {
            assertFalse(TabOverviewSwipeMotion.shouldDismissAfterSnap(0f, 128f, 150f, resistance))
            assertFalse(TabOverviewSwipeMotion.shouldDismissAfterSnap(required - 1f, 128f, 150f, resistance))
            assertTrue(TabOverviewSwipeMotion.shouldDismissAfterSnap(required, 128f, 150f, resistance))
        }
    }

    @Test
    fun `extra travel scales down for a narrow card and stays bounded on a wide card`() {
        assertFalse(TabOverviewSwipeMotion.shouldDismissAfterSnap(53f, 128f, 50f, 90))
        assertTrue(TabOverviewSwipeMotion.shouldDismissAfterSnap(55f, 128f, 50f, 90))
        assertFalse(TabOverviewSwipeMotion.shouldDismissAfterSnap(151f, 128f, 300f, 40))
        assertTrue(TabOverviewSwipeMotion.shouldDismissAfterSnap(152f, 128f, 300f, 40))
        assertTrue(TabOverviewSwipeMotion.shouldDismissAfterSnap(304f, 256f, 600f, 40))
    }

    @Test
    fun `unavailable geometry or no continuation cannot dismiss`() {
        assertFalse(TabOverviewSwipeMotion.shouldDismissAfterSnap(300f, 0f, 150f, 10))
        assertFalse(TabOverviewSwipeMotion.shouldDismissAfterSnap(300f, 128f, 0f, 10))
        assertFalse(TabOverviewSwipeMotion.shouldDismissAfterSnap(Float.NaN, 128f, 150f, 10))
        assertFalse(TabOverviewSwipeMotion.shouldDismissAfterSnap(Float.POSITIVE_INFINITY, 128f, 150f, 10))
    }

    @Test
    fun `reversing restores the original pose`() {
        assertEquals(0f, TabOverviewSwipeMotion.progress(-16f, 128f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.progress(64f, 0f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.progress(Float.NaN, 128f), 0f)
        assertEquals(1f, TabOverviewSwipeMotion.scale(0f), 0f)
    }
}
