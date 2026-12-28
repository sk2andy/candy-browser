package dev.sk2andy.materialbrowser.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.absoluteValue

/**
 * A fresh horizontal gesture can page while the entry hero is settling. All other
 * gestures that begin during entry remain blocked through release, even if the
 * animation ends first. The regular pager owns the horizontal gesture and fling.
 */
@Composable
internal fun Modifier.tabOverviewEntryTouchGate(active: Boolean, canPage: Boolean): Modifier {
    val currentlyActive by rememberUpdatedState(active)
    val currentlyCanPage by rememberUpdatedState(canPage)
    var trackingEntryGesture by remember { mutableStateOf(false) }
    // Normal, settled gestures should have exactly the original pointer path.
    if (!active && !trackingEntryGesture) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!currentlyActive) return@awaitEachGesture
            trackingEntryGesture = true
            var rejected = !currentlyCanPage
            var horizontal = false
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (!horizontal && !rejected) {
                        if (change == null || event.changes.size != 1) {
                            rejected = true
                        } else {
                            val delta = change.position - down.position
                            if (maxOf(delta.x.absoluteValue, delta.y.absoluteValue) > viewConfiguration.touchSlop) {
                                horizontal = change.pressed && delta.x.absoluteValue > delta.y.absoluteValue
                                rejected = !horizontal
                            }
                        }
                    }
                    if (!horizontal && (rejected || change?.pressed != true)) {
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            } finally {
                trackingEntryGesture = false
            }
        }
    }
}
