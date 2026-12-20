package dev.sk2andy.materialbrowser.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollMetrics
import dev.sk2andy.materialbrowser.browser.BrowserScrollBarRules
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun BrowserScrollBar(
    metrics: BrowserEngineScrollMetrics?,
    revealNonce: Int,
    onScrollToVerticalOffset: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var draggedThumbOffsetPx by remember { mutableStateOf<Float?>(null) }
    val isDragging = draggedThumbOffsetPx != null
    var isThumbPressed by remember { mutableStateOf(false) }
    val keepVisible = isDragging || isThumbPressed
    val alpha = remember { Animatable(0f) }
    val thumbVisible by remember {
        derivedStateOf(structuralEqualityPolicy()) { alpha.value > 0f }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(SCROLL_BAR_TOUCH_WIDTH)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val geometry = metrics?.let { snapshot ->
            BrowserScrollBarRules.geometry(
                metrics = snapshot,
                trackLengthPx = with(density) { maxHeight.toPx() },
                minimumThumbLengthPx = with(density) { MINIMUM_THUMB_LENGTH.toPx() },
            )
        }
        val currentGeometry by rememberUpdatedState(geometry)
        val currentOnScrollToVerticalOffset by rememberUpdatedState(onScrollToVerticalOffset)

        LaunchedEffect(revealNonce, keepVisible, geometry != null) {
            if (geometry == null || revealNonce == 0 && !keepVisible) {
                alpha.snapTo(0f)
                return@LaunchedEffect
            }
            alpha.snapTo(1f)
            if (!keepVisible) {
                delay(HIDE_DELAY_MILLIS)
                alpha.animateTo(0f, tween(FADE_DURATION_MILLIS))
            }
        }

        if (geometry != null) {
            val thumbOffsetPx = draggedThumbOffsetPx?.coerceIn(0f, geometry.thumbTravelPx)
                ?: geometry.thumbOffsetPx
            val scrollOffsetPx = if (isDragging) {
                BrowserScrollBarRules.scrollOffsetForThumb(thumbOffsetPx, geometry)
            } else {
                requireNotNull(metrics).offsetPx
            }
            val scrollFraction = (scrollOffsetPx.toFloat() / geometry.scrollRangePx).coerceIn(0f, 1f)
            val description = stringResource(R.string.scroll_bar_content_description)
            val dragState = rememberDraggableState { delta ->
                val activeGeometry = currentGeometry ?: return@rememberDraggableState
                val offset = draggedThumbOffsetPx ?: return@rememberDraggableState
                val next = (offset + delta).coerceIn(0f, activeGeometry.thumbTravelPx)
                draggedThumbOffsetPx = next
                currentOnScrollToVerticalOffset(
                    BrowserScrollBarRules.scrollOffsetForThumb(next, activeGeometry),
                )
            }
            // Even a disabled draggable can claim this slot's hit test. A faded thumb must
            // not intercept the page underneath, but a visible grip stays alive from down.
            val touchModifier = if (thumbVisible || keepVisible) {
                Modifier
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                            isThumbPressed = true
                            try {
                                do {
                                    val next = awaitPointerEvent(pass = PointerEventPass.Final)
                                } while (next.changes.any { it.id == down.id && it.pressed })
                            } finally {
                                isThumbPressed = false
                            }
                        }
                    }
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStarted = { draggedThumbOffsetPx = currentGeometry?.thumbOffsetPx },
                        onDragStopped = { draggedThumbOffsetPx = null },
                    )
            } else {
                Modifier
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(x = 0, y = thumbOffsetPx.roundToInt()) }
                    .width(SCROLL_BAR_TOUCH_WIDTH)
                    .height(with(density) { geometry.thumbLengthPx.toDp() })
                    .semantics {
                        contentDescription = description
                        progressBarRangeInfo = ProgressBarRangeInfo(scrollFraction, 0f..1f)
                        setProgress { targetFraction ->
                            currentOnScrollToVerticalOffset(
                                (targetFraction.coerceIn(0f, 1f) * geometry.scrollRangePx)
                                    .roundToInt(),
                            )
                            true
                        }
                    }
                    .then(touchModifier)
                    .graphicsLayer { this.alpha = alpha.value },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .width(THUMB_WIDTH)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(androidx.compose.material3.MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

private val SCROLL_BAR_TOUCH_WIDTH = 28.dp
private val THUMB_WIDTH = 5.dp
private val MINIMUM_THUMB_LENGTH = 48.dp
private const val HIDE_DELAY_MILLIS = 700L
private const val FADE_DURATION_MILLIS = 220
