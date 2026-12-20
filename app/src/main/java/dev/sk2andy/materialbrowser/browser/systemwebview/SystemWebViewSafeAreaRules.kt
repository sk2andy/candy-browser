package dev.sk2andy.materialbrowser.browser.systemwebview

import dev.sk2andy.materialbrowser.browser.WebContentTopInsetTransitionState
import dev.sk2andy.materialbrowser.browser.gecko.GeckoViewInsetLayout
import dev.sk2andy.materialbrowser.browser.gecko.GeckoViewInsets

internal object SystemWebViewSafeAreaRules {
    private const val KEYBOARD_RESIZE_MILESTONE = 139
    private const val FULL_WEBVIEW_SAFE_AREA_MILESTONE = 144

    fun supportsCssSafeAreaInsets(versionName: String?): Boolean =
        milestone(versionName) >= FULL_WEBVIEW_SAFE_AREA_MILESTONE

    fun resizesViewportForKeyboard(versionName: String?): Boolean =
        milestone(versionName) >= KEYBOARD_RESIZE_MILESTONE

    fun withDocumentKeyboardMargin(
        layout: GeckoViewInsetLayout,
        keyboardBottom: Int,
    ): GeckoViewInsetLayout? {
        val renderer = layout.rendererSafeAreaOverride ?: return null
        if (keyboardBottom <= 0 ||
            layout.topInsetTransitionState == WebContentTopInsetTransitionState.Other
        ) return null
        return layout.copy(
            margins = layout.margins.copy(bottom = maxOf(layout.margins.bottom, keyboardBottom)),
            rendererSafeAreaOverride = renderer.copy(bottom = 0),
        )
    }

    private fun milestone(versionName: String?): Int =
        versionName?.substringBefore('.')?.toIntOrNull() ?: 0

    fun withNativeCutoutMargins(
        layout: GeckoViewInsetLayout,
        cutout: GeckoViewInsets,
    ): GeckoViewInsetLayout {
        val rendererInsets = layout.rendererSafeAreaOverride ?: return layout
        val margins = layout.margins
        return layout.copy(
            margins = margins.copy(
                left = maxOf(margins.left, minOf(cutout.left, rendererInsets.left)),
                right = maxOf(margins.right, minOf(cutout.right, rendererInsets.right)),
                bottom = maxOf(margins.bottom, minOf(cutout.bottom, rendererInsets.bottom)),
            ),
        )
    }
}
