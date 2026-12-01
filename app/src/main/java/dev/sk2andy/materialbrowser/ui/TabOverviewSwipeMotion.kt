package dev.sk2andy.materialbrowser.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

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

    fun remainingLift(start: Float, entryProgress: Float): Float =
        start * (1f - entryProgress.coerceIn(0f, 1f))

    fun scale(lift: Float): Float = 1f - MAX_SHRINK * lift

    fun translationDp(lift: Float): Float = -MAX_LIFT_DP * lift

    fun cornerDp(lift: Float): Float = MAX_RADIUS_DP * lift
}

internal fun Modifier.tabOverviewSwipeLayer(lift: () -> Float): Modifier = graphicsLayer {
    val progress = lift()
    scaleX = TabOverviewSwipeMotion.scale(progress)
    scaleY = scaleX
    translationY = TabOverviewSwipeMotion.translationDp(progress).dp.toPx()
    clip = progress > 0f
    shape = if (clip) {
        RoundedCornerShape(TabOverviewSwipeMotion.cornerDp(progress).dp)
    } else {
        RectangleShape
    }
}
