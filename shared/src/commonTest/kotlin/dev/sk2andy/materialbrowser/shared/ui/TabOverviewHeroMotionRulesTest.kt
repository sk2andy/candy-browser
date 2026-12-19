package dev.sk2andy.materialbrowser.shared.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TabOverviewHeroMotionRulesTest {
    @Test
    fun `each corner keeps its display radius as the tab scales in either direction`() {
        val display = TabCornerRadii(topLeft = 32f, topRight = 24f, bottomRight = 16f, bottomLeft = 0f)

        assertEquals(display, display.forLayer(scale = 1f))
        assertEquals(
            TabCornerRadii(64f, 48f, 40f, 40f),
            display.forLayer(scale = 0.5f, radiusPx = 20f),
        )
        assertEquals(
            TabCornerRadii(40f, 30f, 20f, 0f),
            display.forLayer(scale = 0.8f),
        )
    }

    @Test
    fun `larger tab corners and displays without rounded corners keep the animated radius`() {
        val display = TabCornerRadii(12f, 12f, 16f, 16f)
        val card = TabCornerRadii(56f, 56f, 56f, 56f)

        assertEquals(card, display.forLayer(scale = 0.5f, radiusPx = 28f))
        assertEquals(card, TabCornerRadii.Zero.forLayer(scale = 0.5f, radiusPx = 28f))
        assertEquals(TabCornerRadii.Zero, TabCornerRadii.Zero.forLayer(scale = 1f))
    }

    @Test
    fun `entry starts as browser viewport and finishes as overview card`() {
        assertTrue(TabOverviewHeroRules.isHeroVisible(hasTargetBounds = true, progress = 0f))
        assertFalse(
            TabOverviewHeroRules.isCardVisible(
                isInitialCard = true,
                progress = 0f,
            ),
        )

        assertFalse(TabOverviewHeroRules.isHeroVisible(hasTargetBounds = true, progress = 1f))
        assertTrue(
            TabOverviewHeroRules.isCardVisible(
                isInitialCard = true,
                progress = 1f,
            ),
        )
        assertEquals(1f, TabOverviewHeroRules.backgroundAlpha(1f, isExiting = false))
    }

    @Test
    fun `exit reverses card fraction back to browser viewport`() {
        assertEquals(
            1f,
            TabOverviewHeroRules.targetFraction(
                entryProgress = 1f,
                exitProgress = 0f,
                isExiting = true,
            ),
        )
        assertEquals(
            0f,
            TabOverviewHeroRules.targetFraction(
                entryProgress = 1f,
                exitProgress = 1f,
                isExiting = true,
            ),
        )
        assertEquals(
            0f,
            TabOverviewHeroRules.contentAlpha(exitProgress = 1f, isExiting = true),
        )
    }

    @Test
    fun `entry and exit durations stay nonzero and intentionally asymmetric`() {
        assertTrue(TabOverviewHeroRules.ENTRY_DURATION_MILLIS > 0)
        assertTrue(TabOverviewHeroRules.EXIT_DURATION_MILLIS > 0)
        assertTrue(
            TabOverviewHeroRules.EXIT_DURATION_MILLIS >
                TabOverviewHeroRules.ENTRY_DURATION_MILLIS,
        )
    }
}
