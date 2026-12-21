package dev.sk2andy.materialbrowser.ui

import dev.sk2andy.materialbrowser.shared.ui.TabDismissPhysics

internal object TabOverviewSwipeMotion {
    const val FULL_TRAVEL_DP = 128f
    private const val MAX_ENTRY_CLEARANCE_DP = 32f
    private const val ENTRY_CLEARANCE_FRACTION = 0.20f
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

    fun shouldDismissAfterSnap(
        overdragPx: Float,
        entryTravelPx: Float,
        dismissThresholdPx: Float,
        resistancePercent: Int,
    ): Boolean {
        if (!overdragPx.isFinite() || !entryTravelPx.isFinite() || entryTravelPx <= 0f ||
            !dismissThresholdPx.isFinite() || dismissThresholdPx <= 0f
        ) return false
        // Allow a little overshoot past the snap. Narrow cards need less extra travel;
        // the physical cap prevents wide cards from adding a large second swipe.
        val clearancePx = minOf(
            dismissThresholdPx * ENTRY_CLEARANCE_FRACTION,
            entryTravelPx * (MAX_ENTRY_CLEARANCE_DP / FULL_TRAVEL_DP),
        )
        return TabDismissPhysics.hasClearedResistance(
            rawDistance = overdragPx - clearancePx,
            dismissThreshold = dismissThresholdPx,
            resistanceFraction = TabDismissPhysics.resistanceFraction(resistancePercent),
        )
    }

    fun scale(lift: Float): Float = 1f - MAX_SHRINK * lift

    fun translationDp(lift: Float): Float = -MAX_LIFT_DP * lift

    fun cornerDp(lift: Float): Float = MAX_RADIUS_DP * lift
}
