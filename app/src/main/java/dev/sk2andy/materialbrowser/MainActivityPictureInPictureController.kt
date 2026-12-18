package dev.sk2andy.materialbrowser

import android.app.PictureInPictureParams
import android.app.PictureInPictureUiState
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.util.Rational
import android.view.View
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.browser.FullscreenVideoAspectRatio
import dev.sk2andy.materialbrowser.browser.FullscreenVideoBounds
import dev.sk2andy.materialbrowser.browser.FullscreenVideoRules

internal class MainActivityPictureInPictureController(
    private val activity: MainActivity,
    private val browserController: BrowserController,
    private val isVideoOnlyPresentation: () -> Boolean,
    private val setVideoOnlyPresentation: (Boolean) -> Unit,
    private val setReturnRestorationPending: (Boolean) -> Unit,
    private val applyBrowserSystemUi: () -> Unit,
) {
    private var fullscreenVideoBounds: Rect? = null
    private var sourceRectHint: Rect? = null
    private var appliedState: AppliedPictureInPictureState? = null
    private var returnLayoutListener: View.OnLayoutChangeListener? = null
    private var returnInProgress = false
    private var returnRestorationPending = false
    private var returnRestorationGeneration = 0
    private var startedFullscreen = false
    private var modeEntered = false
    private var entryRequestGeneration = 0
    private var recoveredExpandedWindow = false
    private val reconcileExpandedWindow = Runnable {
        if (
            !isInPictureInPicture ||
            !activity.hasWindowFocus() ||
            !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            !isCurrentWindowFullscreen()
        ) return@Runnable

        // A quick relaunch can expand the task before Android delivers the PiP-exit
        // callback. The Activity's cached PiP state can remain true indefinitely.
        recoveredExpandedWindow = true
        if (modeEntered) {
            beginReturn(activity.resources.configuration)
        } else {
            cancelTransition()
        }
    }

    val isInPictureInPicture: Boolean
        get() = activity.isInPictureInPictureMode && !recoveredExpandedWindow

    fun requestPictureInPicture(immediate: Boolean = false): Boolean {
        if (!canEnterPictureInPicture()) return false
        if (immediate) {
            prepareForTransition()
            appliedState = null
            val entered = runCatching {
                activity.enterPictureInPictureMode(
                    buildParams(
                        autoEnterEnabled = false,
                        sourceRectHint = eligibleSourceRect(true),
                    ),
                )
            }.getOrDefault(false)
            if (entered) recoveredExpandedWindow = false else cancelTransition()
            return entered
        }
        val requestGeneration = ++entryRequestGeneration
        prepareForTransition { preparedBounds ->
            if (
                requestGeneration != entryRequestGeneration ||
                isInPictureInPicture
            ) {
                return@prepareForTransition
            }
            if (preparedBounds == null || !canEnterPictureInPicture()) {
                cancelTransition()
                return@prepareForTransition
            }
            sourceRectHint = preparedBounds.toAndroidRect()
            updateParams()
            appliedState = null
            val entered = runCatching {
                activity.enterPictureInPictureMode(
                    buildParams(
                        autoEnterEnabled = false,
                        sourceRectHint = eligibleSourceRect(true),
                    ),
                )
            }.getOrDefault(false)
            if (entered) recoveredExpandedWindow = false else cancelTransition()
        }
        return true
    }

    fun prepareAutomaticEntry(): Boolean {
        if (!canEnterPictureInPicture() || !supportsPreparedAutoEnter()) return false
        prepareForTransition()
        return true
    }

    fun onModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        activity.window.decorView.removeCallbacks(reconcileExpandedWindow)
        if (!isInPictureInPictureMode) {
            // Foreground reconciliation may have handled this same return already.
            if (recoveredExpandedWindow) {
                recoveredExpandedWindow = false
                return
            }
            beginReturn(newConfig)
            return
        }
        recoveredExpandedWindow = false
        returnRestorationGeneration++
        returnRestorationPending = false
        setReturnRestorationPending(false)
        modeEntered = true
        setVideoOnlyPresentation(true)
        browserController.onPictureInPictureModeChanged(true)
        returnInProgress = false
        cancelReturnLayoutWait()
        sourceRectHint = null
        applyBrowserSystemUi()
        updateParams()
    }

    private fun beginReturn(configuration: Configuration) {
        setReturnRestorationPending(true)
        browserController.onPictureInPictureModeChanged(false)
        returnInProgress = true
        completeReturnAfterLayout(configuration)
        applyBrowserSystemUi()
        updateParams()
    }

    fun onUiStateChanged(pipState: PictureInPictureUiState) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
            pipState.isTransitioningToPip
        ) {
            recoveredExpandedWindow = false
            prepareForTransition()
        }
    }

    fun onConfigurationChanged() {
        if (isInPictureInPicture) {
            sourceRectHint = null
            updateParams()
            scheduleExpandedWindowReconciliation()
        }
    }

    fun canDismissEmptyWindow(): Boolean =
        isInPictureInPicture &&
            modeEntered &&
            !activity.hasWindowFocus() &&
            !isCurrentWindowFullscreen()

    fun onWindowFocusChanged(hasFocus: Boolean) {
        if (hasFocus) {
            scheduleExpandedWindowReconciliation()
        } else {
            activity.window.decorView.removeCallbacks(reconcileExpandedWindow)
        }
    }

    fun onDestroy() {
        activity.window.decorView.removeCallbacks(reconcileExpandedWindow)
        entryRequestGeneration++
        returnRestorationGeneration++
        cancelReturnLayoutWait()
    }

    fun onFullscreenVideoBoundsChanged(bounds: Rect) {
        if (fullscreenVideoBounds == bounds) return
        fullscreenVideoBounds = Rect(bounds)
        if (isInPictureInPicture && startedFullscreen) {
            sourceRectHint = null
        }
        updateParams()
    }

    fun prepareForTransition(
        onPrepared: ((FullscreenVideoBounds?) -> Unit)? = null,
    ) {
        if (!canEnterPictureInPicture()) {
            onPrepared?.invoke(null)
            return
        }
        returnRestorationGeneration++
        returnRestorationPending = false
        setReturnRestorationPending(false)
        if (!isVideoOnlyPresentation()) {
            startedFullscreen = isCurrentWindowFullscreen()
            sourceRectHint = if (onPrepared == null) currentSourceRect() else null
        }
        setVideoOnlyPresentation(true)
        browserController.prepareForPictureInPicture(onPrepared)
        updateParams()
    }

    fun cancelTransition() {
        entryRequestGeneration++
        val restorationGeneration = ++returnRestorationGeneration
        returnRestorationPending = true
        returnInProgress = false
        startedFullscreen = false
        modeEntered = false
        cancelReturnLayoutWait()
        setVideoOnlyPresentation(false)
        setReturnRestorationPending(true)
        applyBrowserSystemUi()
        ViewCompat.requestApplyInsets(activity.window.decorView)
        sourceRectHint = null
        browserController.cancelPictureInPictureTransition {
            if (
                restorationGeneration != returnRestorationGeneration ||
                isInPictureInPicture
            ) {
                return@cancelPictureInPictureTransition
            }
            returnRestorationPending = false
            setReturnRestorationPending(false)
            applyBrowserSystemUi()
            updateParams()
        }
    }

    fun reconcileStateOnResume() {
        scheduleExpandedWindowReconciliation()
        if (
            !isInPictureInPicture &&
            !modeEntered &&
            !returnInProgress &&
            isVideoOnlyPresentation()
        ) {
            cancelTransition()
        }
    }

    private fun scheduleExpandedWindowReconciliation() {
        if (!supportsPreparedAutoEnter() || !isInPictureInPicture) return
        activity.window.decorView.removeCallbacks(reconcileExpandedWindow)
        activity.window.decorView.postDelayed(
            reconcileExpandedWindow,
            FOREGROUND_RETURN_CHECK_DELAY_MILLIS,
        )
    }

    fun updateParams() {
        if (
            !supportsPictureInPicture() ||
            isInPictureInPicture ||
            returnInProgress
        ) {
            return
        }
        val pictureInPictureEligible = canEnterPictureInPicture()
        val autoEnterEnabled = FullscreenVideoRules.enablesPreparedAutoEnter(
            isEligible = pictureInPictureEligible,
            isInPictureInPicture = isInPictureInPicture,
            returnInProgress = returnInProgress,
            sdkInt = Build.VERSION.SDK_INT,
        )
        val nextSourceRectHint = eligibleSourceRect(autoEnterEnabled)
        val nextState = AppliedPictureInPictureState(
            autoEnterEnabled = autoEnterEnabled,
            sourceRectHint = nextSourceRectHint,
            aspectRatio = browserController.pictureInPictureAspectRatio,
        )
        if (appliedState == nextState) return
        appliedState = nextState
        activity.setPictureInPictureParams(
            buildParams(autoEnterEnabled, nextSourceRectHint),
        )
    }

    fun isEligible(): Boolean = canEnterPictureInPicture()

    fun appliedSourceRectHint(): Rect? = appliedState?.sourceRectHint?.let(::Rect)

    private fun completeReturnAfterLayout(configuration: Configuration) {
        cancelReturnLayoutWait()
        val decorView = activity.window.decorView
        val density = activity.resources.displayMetrics.density
        val targetWidth = (configuration.screenWidthDp * density).toInt()
        val targetHeight = (configuration.screenHeightDp * density).toInt()
        val tolerance = (RETURN_LAYOUT_TOLERANCE_DP * density).toInt()
        fun isExpandedLayout(width: Int, height: Int): Boolean =
            FullscreenVideoRules.isPictureInPictureReturnLayoutReady(
                width = width,
                height = height,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                tolerance = tolerance,
            )
        if (isExpandedLayout(decorView.width, decorView.height)) {
            finishReturn()
            return
        }
        val listener = View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            if (
                !isInPictureInPicture &&
                isExpandedLayout(right - left, bottom - top)
            ) {
                cancelReturnLayoutWait()
                finishReturn()
            }
        }
        returnLayoutListener = listener
        decorView.addOnLayoutChangeListener(listener)
        decorView.postDelayed(
            {
                if (
                    returnLayoutListener === listener &&
                    !isInPictureInPicture
                ) {
                    cancelReturnLayoutWait()
                    finishReturn()
                }
            },
            RETURN_LAYOUT_TIMEOUT_MILLIS,
        )
    }

    private fun cancelReturnLayoutWait() {
        val listener = returnLayoutListener ?: return
        activity.window.decorView.removeOnLayoutChangeListener(listener)
        returnLayoutListener = null
    }

    private fun finishReturn() {
        if (!returnInProgress || returnRestorationPending) return
        returnRestorationPending = true
        val restorationGeneration = ++returnRestorationGeneration
        sourceRectHint = null
        setVideoOnlyPresentation(false)
        setReturnRestorationPending(true)
        applyBrowserSystemUi()
        ViewCompat.requestApplyInsets(activity.window.decorView)
        browserController.completePictureInPictureReturn {
            if (
                restorationGeneration != returnRestorationGeneration ||
                isInPictureInPicture ||
                !returnRestorationPending
            ) {
                return@completePictureInPictureReturn
            }
            returnRestorationPending = false
            returnInProgress = false
            startedFullscreen = false
            modeEntered = false
            setReturnRestorationPending(false)
            applyBrowserSystemUi()
            updateParams()
        }
    }

    private fun buildParams(
        autoEnterEnabled: Boolean,
        sourceRectHint: Rect?,
    ): PictureInPictureParams = PictureInPictureParams.Builder()
        .setAspectRatio(
            browserController.pictureInPictureAspectRatio.let { aspectRatio ->
                Rational(aspectRatio.width, aspectRatio.height)
            },
        )
        .setAutoEnterEnabled(autoEnterEnabled)
        .setSeamlessResizeEnabled(true)
        .setSourceRectHint(sourceRectHint)
        .build()

    private fun eligibleSourceRect(autoEnterEnabled: Boolean): Rect? =
        currentSourceRect()
            ?.takeIf {
                autoEnterEnabled &&
                    !isInPictureInPicture &&
                    !it.isEmpty
            }
            ?.let(::Rect)

    private fun currentSourceRect(): Rect? {
        sourceRectHint?.let { return Rect(it) }
        val windowBounds = Rect()
        val visibleBounds = if (
            activity.window.decorView.getGlobalVisibleRect(windowBounds) && !windowBounds.isEmpty
        ) {
            windowBounds
        } else {
            fullscreenVideoBounds ?: return null
        }
        return pictureInPictureSourceRect(visibleBounds)
    }

    private fun pictureInPictureSourceRect(bounds: Rect): Rect? {
        val aspectRatio = browserController.pictureInPictureAspectRatio
        val sourceBounds = FullscreenVideoRules.pictureInPictureSourceBounds(
            windowBounds = FullscreenVideoBounds(
                left = bounds.left,
                top = bounds.top,
                right = bounds.right,
                bottom = bounds.bottom,
            ),
            aspectWidth = aspectRatio.width,
            aspectHeight = aspectRatio.height,
        ) ?: return null
        return Rect(
            sourceBounds.left,
            sourceBounds.top,
            sourceBounds.right,
            sourceBounds.bottom,
        )
    }

    private fun FullscreenVideoBounds.toAndroidRect(): Rect = Rect(left, top, right, bottom)

    private fun isCurrentWindowFullscreen(): Boolean {
        val visibleBounds = Rect()
        if (
            !activity.window.decorView.getGlobalVisibleRect(visibleBounds) ||
            visibleBounds.isEmpty
        ) {
            return false
        }
        val maximumBounds = activity.windowManager.maximumWindowMetrics.bounds
        val tolerance = (
            RETURN_LAYOUT_TOLERANCE_DP * activity.resources.displayMetrics.density
            ).toInt()
        return FullscreenVideoRules.isPictureInPictureReturnLayoutReady(
            width = visibleBounds.width(),
            height = visibleBounds.height(),
            targetWidth = maximumBounds.width(),
            targetHeight = maximumBounds.height(),
            tolerance = tolerance,
        )
    }

    private fun canEnterPictureInPicture(): Boolean =
        supportsPictureInPicture() && browserController.isPictureInPictureEligible

    private fun supportsPictureInPicture(): Boolean = activity.packageManager.hasSystemFeature(
        PackageManager.FEATURE_PICTURE_IN_PICTURE,
    )

    private fun supportsPreparedAutoEnter(): Boolean =
        FullscreenVideoRules.supportsPreparedAutoEnter(Build.VERSION.SDK_INT)

    private companion object {
        const val FOREGROUND_RETURN_CHECK_DELAY_MILLIS = 300L
        const val RETURN_LAYOUT_TOLERANCE_DP = 8
        const val RETURN_LAYOUT_TIMEOUT_MILLIS = 3_000L
    }
}

private data class AppliedPictureInPictureState(
    val autoEnterEnabled: Boolean,
    val sourceRectHint: Rect?,
    val aspectRatio: FullscreenVideoAspectRatio,
)
