package dev.sk2andy.materialbrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebsiteBottomControlsModeRulesTest {
    @Test
    fun `mode requires its toggle scroll hiding Gecko and a visible bottom pill`() {
        assertTrue(
            WebsiteBottomControlsModeRules.isActive(
                enabled = true,
                hideAddressBarOnScrollEnabled = true,
                isGeckoEngine = true,
                addressBarVisible = true,
                hasBottomObstruction = true,
            ),
        )

        assertFalse(isActive(enabled = false))
        assertFalse(isActive(hideAddressBarOnScrollEnabled = false))
        assertFalse(isActive(isGeckoEngine = false))
        assertFalse(isActive(addressBarVisible = false))
        assertFalse(isActive(hasBottomObstruction = false))
    }

    @Test
    fun `clipping reserves the address pill and a small separation gap`() {
        assertEquals(
            86,
            WebsiteBottomControlsModeRules.clippingHeight(
                modeActive = true,
                isSelectedTab = true,
                isFullscreenContent = false,
                isInsideSafeDrawingHost = false,
                isImeVisible = false,
                barHeightPx = 72,
                bottomGapPx = 6,
                panelGapPx = 8,
            ),
        )
    }

    @Test
    fun `clipping is removed for inactive background fullscreen keyboard and safe drawing cases`() {
        fun height(
            modeActive: Boolean = true,
            isSelectedTab: Boolean = true,
            isFullscreenContent: Boolean = false,
            isInsideSafeDrawingHost: Boolean = false,
            isImeVisible: Boolean = false,
        ) = WebsiteBottomControlsModeRules.clippingHeight(
            modeActive = modeActive,
            isSelectedTab = isSelectedTab,
            isFullscreenContent = isFullscreenContent,
            isInsideSafeDrawingHost = isInsideSafeDrawingHost,
            isImeVisible = isImeVisible,
            barHeightPx = 72,
            bottomGapPx = 6,
            panelGapPx = 8,
        )

        assertEquals(0, height(modeActive = false))
        assertEquals(0, height(isSelectedTab = false))
        assertEquals(0, height(isFullscreenContent = true))
        assertEquals(0, height(isInsideSafeDrawingHost = true))
        assertEquals(0, height(isImeVisible = true))
    }

    @Test
    fun `negative geometry values are ignored`() {
        assertEquals(
            8,
            WebsiteBottomControlsModeRules.clippingHeight(
                modeActive = true,
                isSelectedTab = true,
                isFullscreenContent = false,
                isInsideSafeDrawingHost = false,
                isImeVisible = false,
                barHeightPx = -10,
                bottomGapPx = -5,
                panelGapPx = 8,
            ),
        )
    }

    private fun isActive(
        enabled: Boolean = true,
        hideAddressBarOnScrollEnabled: Boolean = true,
        isGeckoEngine: Boolean = true,
        addressBarVisible: Boolean = true,
        hasBottomObstruction: Boolean = true,
    ): Boolean = WebsiteBottomControlsModeRules.isActive(
        enabled = enabled,
        hideAddressBarOnScrollEnabled = hideAddressBarOnScrollEnabled,
        isGeckoEngine = isGeckoEngine,
        addressBarVisible = addressBarVisible,
        hasBottomObstruction = hasBottomObstruction,
    )
}
