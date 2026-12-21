package dev.sk2andy.materialbrowser.browser

/** Pure rules for positioning and decorating fixed website controls above Candy's address pill. */
internal object WebsiteBottomControlsModeRules {
    fun isActive(
        enabled: Boolean,
        hideAddressBarOnScrollEnabled: Boolean,
        isGeckoEngine: Boolean,
        addressBarVisible: Boolean,
        hasBottomObstruction: Boolean,
    ): Boolean = enabled &&
        hideAddressBarOnScrollEnabled &&
        isGeckoEngine &&
        addressBarVisible &&
        hasBottomObstruction

    fun clippingHeight(
        modeActive: Boolean,
        isSelectedTab: Boolean,
        isFullscreenContent: Boolean,
        isInsideSafeDrawingHost: Boolean,
        isImeVisible: Boolean,
        barHeightPx: Int,
        bottomGapPx: Int,
        panelGapPx: Int,
    ): Int {
        if (
            !modeActive ||
            !isSelectedTab ||
            isFullscreenContent ||
            isInsideSafeDrawingHost ||
            isImeVisible
        ) return 0

        return barHeightPx.coerceAtLeast(0) +
            bottomGapPx.coerceAtLeast(0) +
            panelGapPx.coerceAtLeast(0)
    }
}
