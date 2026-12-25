package dev.sk2andy.materialbrowser.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import eightbitlab.com.blurview.BlurTarget
import kotlin.math.roundToInt

internal class StatusBarStaticOverlayHost(
    context: Context,
    browserContentBlurEnabled: Boolean = false,
    pullToRefreshEnabled: Boolean = false,
) : FrameLayout(context) {
    private val chromeSwipeTouchObserver = BrowserChromeSwipeTouchObserver(context)
    val contentContainer: FrameLayout = if (browserContentBlurEnabled) {
        BrowserChromeBlurTarget(context).apply { captureEnabled = true }
    } else {
        FrameLayout(context)
    }
    val blurTarget: BlurTarget?
        get() = contentContainer as? BlurTarget
    private val pullToRefreshLayout = if (pullToRefreshEnabled) {
        BrowserPullToRefreshLayout(context, contentContainer)
    } else {
        null
    }
    private val overlayView = StatusBarStaticOverlayView(context).apply {
        tag = StatusBarStaticOverlayTestTags.Overlay
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        isClickable = false
        isFocusable = false
    }

    init {
        addView(
            pullToRefreshLayout ?: contentContainer,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        addView(
            overlayView,
            LayoutParams(LayoutParams.MATCH_PARENT, 0),
        )
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        chromeSwipeTouchObserver.onTouchEvent(event)
        return super.dispatchTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        chromeSwipeTouchObserver.reset()
        super.onDetachedFromWindow()
    }

    fun updateChromeSwipe(
        enabled: Boolean,
        tabId: String,
        engineViewRevision: Int,
        onCompactChanged: (Boolean) -> Unit,
    ) {
        chromeSwipeTouchObserver.update(enabled, tabId, engineViewRevision, onCompactChanged)
    }

    fun updatePullToRefresh(
        enabled: Boolean,
        refreshing: Boolean,
        indicatorColor: Int,
        indicatorContainerColor: Int,
        indicatorTopInsetPx: Int,
        restrictPullToTopZone: Boolean = false,
        canChildScrollUp: () -> Boolean,
        onRefresh: () -> Boolean,
    ) {
        pullToRefreshLayout?.update(
            enabled = enabled,
            refreshing = refreshing,
            indicatorColor = indicatorColor,
            indicatorContainerColor = indicatorContainerColor,
            indicatorTopInsetPx = indicatorTopInsetPx,
            restrictPullToTopZone = restrictPullToTopZone,
            canChildScrollUp = canChildScrollUp,
            onRefresh = onRefresh,
        )
    }

    fun updateOverlay(
        geometry: StatusBarStaticOverlayGeometry,
        tint: Int,
        visible: Boolean,
        solid: Boolean = false,
    ) {
        val showOverlay = visible && geometry.overlayHeightPx > 0
        overlayView.visibility = if (showOverlay) View.VISIBLE else View.GONE
        if (!showOverlay) return
        overlayView.updateFill(geometry, tint, solid)
        val layoutParams = overlayView.layoutParams
        val overlayHeight = if (solid) geometry.statusBarHeightPx else geometry.overlayHeightPx
        if (layoutParams.height != overlayHeight) {
            layoutParams.height = overlayHeight
            overlayView.layoutParams = layoutParams
        }
    }
}

private class StatusBarStaticOverlayView(context: Context) : View(context) {
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var geometry = StatusBarStaticOverlayGeometry()
    private var tint = android.graphics.Color.TRANSPARENT
    private var solid = false
    private var gradientHeight = 0

    override fun onTouchEvent(event: MotionEvent): Boolean = false

    fun updateFill(
        geometry: StatusBarStaticOverlayGeometry,
        tint: Int,
        solid: Boolean,
    ) {
        if (this.geometry == geometry && this.tint == tint && this.solid == solid) return
        this.geometry = geometry
        this.tint = tint
        this.solid = solid
        gradientHeight = 0
        invalidate()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        gradientHeight = 0
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        updateGradients()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tintPaint)
    }

    private fun updateGradients() {
        if (gradientHeight == height) return
        if (solid) {
            tintPaint.shader = null
            tintPaint.color = tint
            gradientHeight = height
            return
        }
        val safeBlurHeight = geometry.statusBarHeightPx.coerceAtLeast(1).toFloat()
        val tintStops = floatArrayOf(
            0f,
            0.55f,
            1f,
        )
        tintPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            safeBlurHeight,
            intArrayOf(
                tint.withAlpha(STATUS_BAR_TINT_ALPHA),
                tint.withAlpha(STATUS_BAR_TINT_MIDPOINT_ALPHA),
                android.graphics.Color.TRANSPARENT,
            ),
            tintStops,
            Shader.TileMode.CLAMP,
        )
        gradientHeight = height
    }
}

internal object StatusBarStaticOverlayRules {
    fun geometry(
        statusBarHeightPx: Int,
        density: Float,
        solidSafeTopPx: Int = 0,
    ): StatusBarStaticOverlayGeometry {
        if (statusBarHeightPx <= 0 || !density.isFinite() || density <= 0f) {
            return StatusBarStaticOverlayGeometry()
        }
        // The solid website palette must cover the whole safe top band, which
        // can exceed the nominal status bar height on a display-cutout device.
        val safeStatusBarHeight = maxOf(statusBarHeightPx, solidSafeTopPx)
        val fadeHeightPx = (STATUS_BAR_TRANSPARENT_BUFFER_DP * density).roundToInt()
        return StatusBarStaticOverlayGeometry(
            statusBarHeightPx = safeStatusBarHeight,
            overlayHeightPx = safeStatusBarHeight + fadeHeightPx,
        )
    }
}

internal data class StatusBarStaticOverlayGeometry(
    val statusBarHeightPx: Int = 0,
    val overlayHeightPx: Int = 0,
)

internal object StatusBarStaticOverlayTestTags {
    const val Overlay = "status_bar_static_overlay"
}

private fun Int.withAlpha(alpha: Float): Int =
    (this and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255).roundToInt() shl 24)

private const val STATUS_BAR_TRANSPARENT_BUFFER_DP = 8f
private const val STATUS_BAR_TINT_ALPHA = 0.22f
private const val STATUS_BAR_TINT_MIDPOINT_ALPHA = 0.10f
