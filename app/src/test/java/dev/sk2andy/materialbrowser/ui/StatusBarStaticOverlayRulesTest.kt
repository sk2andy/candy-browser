package dev.sk2andy.materialbrowser.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class StatusBarStaticOverlayRulesTest {
    @Test
    fun `overlay covers status bar and density scaled transparent buffer`() {
        assertEquals(
            StatusBarStaticOverlayGeometry(
                statusBarHeightPx = 72,
                overlayHeightPx = 88,
            ),
            StatusBarStaticOverlayRules.geometry(statusBarHeightPx = 72, density = 2f),
        )
    }

    @Test
    fun `hidden status bar creates no fade tail`() {
        assertEquals(
            StatusBarStaticOverlayGeometry(),
            StatusBarStaticOverlayRules.geometry(statusBarHeightPx = 0, density = 3f),
        )
    }

    @Test
    fun `solid palette can cover a taller cutout band without changing ordinary overlay`() {
        assertEquals(
            StatusBarStaticOverlayGeometry(statusBarHeightPx = 135, overlayHeightPx = 151),
            StatusBarStaticOverlayRules.geometry(statusBarHeightPx = 75, density = 2f, solidSafeTopPx = 135),
        )
        assertEquals(
            StatusBarStaticOverlayGeometry(statusBarHeightPx = 75, overlayHeightPx = 91),
            StatusBarStaticOverlayRules.geometry(statusBarHeightPx = 75, density = 2f),
        )
        assertEquals(
            StatusBarStaticOverlayGeometry(),
            StatusBarStaticOverlayRules.geometry(statusBarHeightPx = 0, density = 2f, solidSafeTopPx = 135),
        )
    }

    @Test
    fun `invalid density creates no overlay`() {
        assertEquals(
            StatusBarStaticOverlayGeometry(),
            StatusBarStaticOverlayRules.geometry(statusBarHeightPx = 72, density = Float.NaN),
        )
    }
}
