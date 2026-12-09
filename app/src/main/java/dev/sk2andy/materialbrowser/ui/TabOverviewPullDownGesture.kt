package dev.sk2andy.materialbrowser.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.absoluteValue

private val CloseOverviewDragDistance = 72.dp

internal fun Modifier.tabOverviewPullDownGesture(
    enabled: Boolean,
    onClose: () -> Unit,
): Modifier {
    if (!enabled) return this
    return pointerInput(Unit) {
        val closeDistancePx = CloseOverviewDragDistance.toPx()
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var ownsDrag = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.singleOrNull()?.takeIf { it.id == down.id } ?: break
                if (change.isConsumed) break

                val drag = change.position - down.position
                if (!change.pressed) {
                    if (ownsDrag) {
                        change.consume()
                        if (drag.y >= closeDistancePx) onClose()
                    }
                    break
                }

                if (!ownsDrag && maxOf(drag.x.absoluteValue, drag.y.absoluteValue) >= touchSlop) {
                    if (drag.y <= drag.x.absoluteValue) break
                    ownsDrag = true
                }
                // Only downward drags preempt the pager and the card's upward delete.
                if (ownsDrag) change.consume()
            }
        }
    }
}
