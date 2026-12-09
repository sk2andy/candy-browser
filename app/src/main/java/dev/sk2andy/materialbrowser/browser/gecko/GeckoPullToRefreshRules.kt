package dev.sk2andy.materialbrowser.browser.gecko

import org.mozilla.geckoview.PanZoomController

/** The touched Gecko scroll chain, rather than only the document, admits a parent pull. */
internal object GeckoPullToRefreshRules {
    fun canCheckPullOnMove(
        handledResult: Int,
        scrollableDirections: Int,
        overscrollDirections: Int,
    ): Boolean = when (handledResult) {
        PanZoomController.INPUT_RESULT_UNHANDLED,
        PanZoomController.INPUT_RESULT_HANDLED,
        PanZoomController.INPUT_RESULT_HANDLED_CONTENT,
        -> allowsTopOverscroll(scrollableDirections, overscrollDirections)
        else -> false
    }

    fun canAllowParentIntercept(
        handledResult: Int,
        scrollableDirections: Int,
        overscrollDirections: Int,
    ): Boolean = when (handledResult) {
        PanZoomController.INPUT_RESULT_UNHANDLED,
        PanZoomController.INPUT_RESULT_HANDLED,
        -> allowsTopOverscroll(scrollableDirections, overscrollDirections)
        else -> false
    }

    private fun allowsTopOverscroll(scrollableDirections: Int, overscrollDirections: Int): Boolean =
        scrollableDirections and PanZoomController.SCROLLABLE_FLAG_TOP == 0 &&
            overscrollDirections and PanZoomController.OVERSCROLL_FLAG_VERTICAL != 0
}

/** Invalidates asynchronous hit-test answers on terminal, interrupted or replacement streams. */
internal class GeckoPullToRefreshTouchState {
    private enum class MoveProbe {
        WaitingForDown,
        Ready,
        Initial,
        RetryReady,
        Retry,
        Complete,
    }

    private var generation = 0L
    private var active = false
    private var moveProbe = MoveProbe.WaitingForDown

    fun start(): Long {
        generation++
        active = true
        moveProbe = MoveProbe.WaitingForDown
        return generation
    }

    fun finish() {
        active = false
    }

    fun canApply(requestGeneration: Long): Boolean = active && requestGeneration == generation

    fun requestMove(): Long? {
        if (!active) return null
        moveProbe = when (moveProbe) {
            MoveProbe.Ready -> MoveProbe.Initial
            MoveProbe.RetryReady -> MoveProbe.Retry
            else -> return null
        }
        return generation
    }

    fun recordDown(requestGeneration: Long, allowed: Boolean) {
        if (!canApply(requestGeneration) || moveProbe != MoveProbe.WaitingForDown) return
        // Gecko keeps only one pending detail callback per touch block. Let DOWN
        // finish before asking for MOVE details; early events still reach Gecko normally.
        moveProbe = if (allowed) MoveProbe.Ready else MoveProbe.Complete
    }

    fun recordMove(requestGeneration: Long, allowed: Boolean, ignored: Boolean = false): Boolean {
        if (!canApply(requestGeneration)) return false
        val initial = moveProbe == MoveProbe.Initial
        if (!initial && moveProbe != MoveProbe.Retry) return false
        // Gecko may drop a MOVE still within its own touch slop. Only a
        // subsequent real MOVE can permit the pull, and only one retry is allowed.
        moveProbe = if (ignored && initial) MoveProbe.RetryReady else MoveProbe.Complete
        return allowed && !ignored
    }
}
