package dev.sk2andy.materialbrowser.shared.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TabOverviewSwipeOpenRulesTest {
    @Test
    fun swipeProgressTracksDistanceAndClampsAtBothEnds() {
        assertEquals(0f, TabOverviewHeroRules.swipeOpenProgress(-10f, 1000f))
        assertEquals(0.5f, TabOverviewHeroRules.swipeOpenProgress(500f, 1000f))
        assertEquals(1f, TabOverviewHeroRules.swipeOpenProgress(1200f, 1000f))
        assertEquals(0f, TabOverviewHeroRules.swipeOpenProgress(100f, 0f))
    }

    @Test
    fun swipeCompletesAfterHalfway() {
        assertFalse(TabOverviewHeroRules.shouldFinishSwipeOpen(0.49f))
        assertTrue(TabOverviewHeroRules.shouldFinishSwipeOpen(0.5f))
    }
}
