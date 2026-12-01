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
    fun `reversing restores the original pose and entry starts at the release pose`() {
        val release = TabOverviewSwipeMotion.progress(64f, 128f)

        assertEquals(0f, TabOverviewSwipeMotion.progress(-16f, 128f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.progress(64f, 0f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.progress(Float.NaN, 128f), 0f)
        assertEquals(release, TabOverviewSwipeMotion.remainingLift(release, 0f), 0f)
        assertEquals(0.25f, TabOverviewSwipeMotion.remainingLift(release, 0.5f), 0f)
        assertEquals(0f, TabOverviewSwipeMotion.remainingLift(release, 1f), 0f)
        assertEquals(1f, TabOverviewSwipeMotion.scale(0f), 0f)
    }
}
