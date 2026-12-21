package dev.sk2andy.materialbrowser.ui

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import dev.sk2andy.materialbrowser.shared.ui.TabDismissPhysics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class TabOverviewSwipeDismissState {
    var rawDistance by mutableFloatStateOf(0f)
    var threshold = 0f
    private var resistanceCleared = false
    private var vibrating = false
    private var confirmed = false
    private var drawerSnapSignaled = false
    private var breakFreeProgress = Animatable(0f)
    private var breakFreeJob: Job? = null

    fun visualDistance(): Float =
        TabDismissPhysics.visualDistance(rawDistance, breakFreeProgress.value)

    fun shouldDismiss(entryTravel: Float, resistancePercent: Int): Boolean =
        TabOverviewSwipeMotion.shouldDismissAfterSnap(
            overdragPx = rawDistance,
            entryTravelPx = entryTravel,
            dismissThresholdPx = threshold,
            resistancePercent = resistancePercent,
        )

    fun update(
        upwardDistance: Float,
        entryTravel: Float,
        resistancePercent: Int,
        view: View,
        scope: CoroutineScope,
    ) {
        if (!drawerSnapSignaled && TabOverviewSwipeMotion.progress(upwardDistance, entryTravel) == 1f) {
            drawerSnapSignaled = true
            view.performTabFocusHaptic()
        }
        rawDistance = if (threshold > 0f) {
            TabOverviewSwipeMotion.overdrag(upwardDistance, entryTravel)
        } else {
            0f
        }
        val cleared = shouldDismiss(entryTravel, resistancePercent)
        val shouldVibrate = rawDistance > 0f && !cleared
        if (shouldVibrate != vibrating) {
            if (shouldVibrate) view.startRubberbandHaptic() else view.stopRubberbandHaptic()
            vibrating = shouldVibrate
        }
        if (cleared != resistanceCleared) {
            resistanceCleared = cleared
            breakFreeJob?.cancel()
            breakFreeJob = scope.launch {
                breakFreeProgress.animateTo(
                    targetValue = if (cleared) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 800f),
                )
            }
        }
        if (cleared && !confirmed) {
            view.performConfirmHaptic()
            confirmed = true
        }
    }

    fun stop(view: View) {
        if (vibrating) view.stopRubberbandHaptic()
        vibrating = false
        breakFreeJob?.cancel()
        breakFreeJob = null
    }

    fun reset(view: View) {
        stop(view)
        rawDistance = 0f
        resistanceCleared = false
        confirmed = false
        drawerSnapSignaled = false
        breakFreeProgress = Animatable(0f)
    }
}
