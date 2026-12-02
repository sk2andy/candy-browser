package dev.sk2andy.materialbrowser.ui

import dev.sk2andy.materialbrowser.shared.ui.TabDismissPhysics

internal object TabOverviewSwipeMotion {
    const val FULL_TRAVEL_DP = 128f
    private const val MAX_LIFT_DP = 36f
    private const val MAX_SHRINK = 0.13f
    private const val MAX_RADIUS_DP = 24f

    fun progress(upwardDragPx: Float, fullTravelPx: Float): Float =
        if (fullTravelPx > 0f && upwardDragPx.isFinite()) {
            (upwardDragPx / fullTravelPx).coerceIn(0f, 1f)
        } else {
            0f
        }

    fun overdrag(upwardDragPx: Float, fullTravelPx: Float): Float =
        if (fullTravelPx > 0f && upwardDragPx.isFinite()) {
            (upwardDragPx - fullTravelPx).coerceAtLeast(0f)
        } else {
            0f
        }

    fun dismissThreshold(cardWidthPx: Float): Float =
        cardWidthPx.coerceAtLeast(0f) * TabDismissPhysics.CARD_DISMISS_THRESHOLD_FRACTION

    fun scale(lift: Float): Float = 1f - MAX_SHRINK * lift

    fun translationDp(lift: Float): Float = -MAX_LIFT_DP * lift

    fun cornerDp(lift: Float): Float = MAX_RADIUS_DP * lift
}
