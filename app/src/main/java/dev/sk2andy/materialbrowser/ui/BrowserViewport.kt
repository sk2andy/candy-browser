@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
)

package dev.sk2andy.materialbrowser.ui

import dev.sk2andy.materialbrowser.shared.ui.TabOverviewHeroRules
import dev.sk2andy.materialbrowser.shared.ui.TabSwitchPreviewLayoutRules
import dev.sk2andy.materialbrowser.shared.ui.toShape

import android.graphics.Bitmap
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.applyStatusBarIconAppearance
import dev.sk2andy.materialbrowser.browser.BLANK_URL
import dev.sk2andy.materialbrowser.browser.BrowserBackdropBlurMode
import dev.sk2andy.materialbrowser.browser.BrowserBackdropBlurRules
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.browser.BrowserProfile
import dev.sk2andy.materialbrowser.browser.BrowserPullToRefreshRules
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.FindInPageRules
import dev.sk2andy.materialbrowser.browser.ExternalLinkPreviewCommitResult
import dev.sk2andy.materialbrowser.browser.ExternalLinkPreviewState
import dev.sk2andy.materialbrowser.data.FavoriteEntry
import dev.sk2andy.materialbrowser.data.FavoriteLibrary
import dev.sk2andy.materialbrowser.ui.theme.browserChromeSurfaceTokens
import eightbitlab.com.blurview.BlurTarget
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

@Composable
internal fun ExternalLinkPreviewScreen(
    controller: BrowserController,
    state: ExternalLinkPreviewState,
    onReturnToExternalApp: () -> Unit,
    onCommitted: (String) -> Unit,
    onTabOverviewPortraitLockChanged: (Boolean) -> Unit,
) {
    var rootBottomInWindowPx by remember { mutableIntStateOf(0) }
    var blurTarget by remember { mutableStateOf<BlurTarget?>(null) }
    var pageErrorFeedback by remember(state.sessionId, state.generation) {
        mutableStateOf<PageErrorFeedbackState>(PageErrorFeedbackState.Hidden)
    }
    val feedbackSnackbarHostState = remember { SnackbarHostState() }
    ExternalAppFeedbackSnackbarEffect(controller, feedbackSnackbarHostState)
    DownloadCompletionSnackbarEffect(feedbackSnackbarHostState)
    val profiles = if (controller.profilesEnabled) {
        controller.localBrowserProfiles
    } else {
        controller.localBrowserProfiles.take(1)
    }
    val engineViewRevision = controller.engineViewRevision
    LaunchedEffect(
        state.sessionId,
        state.generation,
        state.error,
        state.failureKind,
        state.isLoading,
        controller.isOnline,
    ) {
        pageErrorFeedback = PageErrorFeedbackRules.observe(
            current = if (state.isLoading || state.error == null) {
                PageErrorFeedbackState.Retrying
            } else {
                pageErrorFeedback
            },
            error = state.error,
            httpStatusCode = null,
            isLoading = state.isLoading,
            isOnline = controller.isOnline,
            failureKind = state.failureKind,
        ).state
    }
    LaunchedEffect(state.sessionId, engineViewRevision) {
        onTabOverviewPortraitLockChanged(false)
        controller.prepareExternalLinkPreview(state.sessionId)
    }
    BackHandler {
        when {
            controller.findInPageState != null -> controller.closeFindInPage()
            state.isFullscreen || state.canGoBack -> controller.goBackInExternalLinkPreview(state.sessionId)
            controller.dismissExternalLinkPreview(state.sessionId) -> onReturnToExternalApp()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                rootBottomInWindowPx = coordinates.boundsInWindow().bottom.roundToInt()
            }
            .background(MaterialTheme.colorScheme.surface),
    ) {
        ExternalLinkPreviewViewport(
            controller = controller,
            onBlurTargetAttached = { target -> blurTarget = target },
            onBlurTargetReleased = { target ->
                if (blurTarget === target) blurTarget = null
            },
        )
        PageErrorFeedback(
            state = pageErrorFeedback,
            onRetry = {
                val transition = PageErrorFeedbackRules.requestRetry(pageErrorFeedback)
                if (transition.shouldReload) controller.retryExternalLinkPreview(state.sessionId)
            },
            onGameChange = { game ->
                val offline = pageErrorFeedback as? PageErrorFeedbackState.Offline
                if (offline != null) pageErrorFeedback = offline.copy(game = game)
            },
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        )
        controller.findInPageState?.let { findState ->
            val matchPosition = FindInPageRules.displayPosition(findState)
            FindInPageBar(
                query = findState.query,
                onQueryChange = controller::updateFindInPageQuery,
                matchText = stringResource(
                    R.string.find_in_page_match_count,
                    matchPosition.activeMatchNumber,
                    matchPosition.matchCount,
                ),
                isCounting = findState.query.isNotEmpty() && !findState.isDoneCounting,
                canNavigate = FindInPageRules.canNavigate(findState),
                focusNonce = 0,
                autoFocus = true,
                placeholder = stringResource(R.string.action_find_in_page),
                queryContentDescription = stringResource(R.string.cd_find_in_page_query),
                countingContentDescription = stringResource(R.string.cd_find_in_page_counting),
                previousMatchContentDescription = stringResource(
                    R.string.cd_find_in_page_previous,
                ),
                nextMatchContentDescription = stringResource(R.string.cd_find_in_page_next),
                closeContentDescription = stringResource(R.string.cd_find_in_page_close),
                onPreviousMatch = { controller.findNextInPage(forward = false) },
                onNextMatch = { controller.findNextInPage(forward = true) },
                onClose = controller::closeFindInPage,
                backdropSource = blurTarget.asCandyChromeBackdropSource(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .zIndex(25f),
            )
        }
        if (!state.isFullscreen) {
            ExternalLinkPreviewChrome(
                controller = controller,
                state = state,
                profiles = profiles,
                backdropSource = blurTarget.asCandyChromeBackdropSource(),
                rootBottomInWindowPx = rootBottomInWindowPx,
                onReturnToExternalApp = onReturnToExternalApp,
                onCommitted = onCommitted,
            )
        }
        SnackbarHost(
            hostState = feedbackSnackbarHostState,
            snackbar = { data -> BrowserFeedbackSnackbar(data) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 84.dp)
                .zIndex(30f),
        )
    }
}

@Composable
private fun ExternalLinkPreviewChrome(
    controller: BrowserController,
    state: ExternalLinkPreviewState,
    profiles: List<BrowserProfile>,
    backdropSource: CandyChromeBackdropSource?,
    rootBottomInWindowPx: Int,
    onReturnToExternalApp: () -> Unit,
    onCommitted: (String) -> Unit,
) {
    val context = LocalContext.current
    val resources = remember(context, LocalConfiguration.current) { context.resources }
    ExternalLinkPreviewBar(
        state = state,
        profiles = profiles,
        isDesktopView = controller.isExternalLinkPreviewDesktopView,
        backdropSource = backdropSource,
        rootBottomInWindowPx = rootBottomInWindowPx,
        onDismissPreview = {
            if (controller.dismissExternalLinkPreview(state.sessionId)) {
                onReturnToExternalApp()
            }
        },
        onOpenInCandy = {
            controller.commitExternalLinkPreview(state.sessionId) { result ->
                when (result) {
                    is ExternalLinkPreviewCommitResult.Opened -> onCommitted(result.tabId)
                    ExternalLinkPreviewCommitResult.MissingPreview,
                    ExternalLinkPreviewCommitResult.TabLimitReached,
                    -> Unit
                }
            }
        },
        onSelectProfile = { profileId ->
            controller.selectExternalLinkPreviewProfile(state.sessionId, profileId)
        },
        onShare = { controller.shareExternalLinkPreview(state.sessionId) },
        onCopyLink = {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                ClipData.newPlainText(
                    resources.getString(R.string.external_link_preview_copy_label),
                    state.currentUrl,
                ),
            )
            Toast.makeText(context, R.string.toast_link_copied, Toast.LENGTH_SHORT).show()
        },
        onFindInPage = { controller.openExternalLinkPreviewFindInPage(state.sessionId) },
        onDesktopViewChange = { enabled ->
            controller.setExternalLinkPreviewDesktopView(state.sessionId, enabled)
        },
        onBackdropBlurRegionChanged = { region ->
            controller.setExternalLinkPreviewBackdropBlurRegion(state.sessionId, region)
        },
        modifier = Modifier.zIndex(10f),
    )
}

@Composable
private fun ExternalLinkPreviewViewport(
    controller: BrowserController,
    onBlurTargetAttached: (BlurTarget) -> Unit,
    onBlurTargetReleased: (BlurTarget) -> Unit,
) {
    val isContentReady = controller.externalLinkPreviewState?.isContentReady == true
    val browserContentBlurEnabled = browserContentBackdropCaptureEnabled() &&
        BrowserBackdropBlurRules.mode(
            engineKind = controller.browserEngineKind,
            sdkInt = Build.VERSION.SDK_INT,
        ) == BrowserBackdropBlurMode.ViewHierarchyCapture
    val density = LocalDensity.current
    val geometry = StatusBarStaticOverlayRules.geometry(
        statusBarHeightPx = WindowInsets.statusBars.getTop(density),
        density = density.density,
    )
    val statusBarTint = MaterialTheme.colorScheme.surface.toArgb()
    val currentOnBlurTargetAttached by rememberUpdatedState(onBlurTargetAttached)
    val currentOnBlurTargetReleased by rememberUpdatedState(onBlurTargetReleased)
    key(browserContentBlurEnabled) {
        AndroidView(
            factory = { context ->
                StatusBarStaticOverlayHost(context, browserContentBlurEnabled)
            },
            update = { host ->
                host.blurTarget?.let(currentOnBlurTargetAttached)
                host.updateOverlay(
                    geometry = geometry,
                    tint = statusBarTint,
                    visible = true,
                )
                if (isContentReady) {
                    controller.attachExternalLinkPreview(
                        container = host.contentContainer,
                        backdropCaptureEnabled = browserContentBlurEnabled,
                    )
                } else {
                    controller.detachExternalLinkPreview(host.contentContainer)
                }
            },
            onRelease = { host ->
                controller.detachExternalLinkPreview(host.contentContainer)
                host.blurTarget?.let(currentOnBlurTargetReleased)
            },
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
        )
    }
}

@Composable
internal fun BrowserViewport(
    controller: BrowserController,
    fullscreenVideoGestureState: FullscreenVideoGestureState? = null,
    webViewVideoOnlyPresentation: Boolean,
    videoOnlyPresentation: Boolean = webViewVideoOnlyPresentation,
    selectedTab: BrowserTab,
    dragOffset: MutableFloatState,
    travelDistance: Float,
    rootHeightPx: Float,
    bottomBarTopPx: FloatState,
    handoff: TabHandoff?,
    handoffAlpha: Float,
    liveFrameTabId: String?,
    tabOverviewVisible: Boolean,
    overviewPageLift: FloatState? = null,
    keepLivePageForOverviewEntry: Boolean = false,
    onLiveFrame: (String) -> Unit,
    onHandoffExpired: (TabHandoff) -> Unit,
    onSearch: () -> Unit,
    onFavorite: (String) -> Unit,
    onOpenFavorites: () -> Unit = {},
    onReorderFavorite: (String, Int) -> Unit = { _, _ -> },
    blankTabModeProgress: Float,
    blankTabModeRevealOrigin: Offset,
    onRetry: () -> Boolean,
    onBlurTargetAttached: (BlurTarget) -> Unit,
    onBlurTargetReleased: (BlurTarget) -> Unit,
) {
    val density = LocalDensity.current
    var attachedEngineView by remember(selectedTab.id) { mutableStateOf<View?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnHandoffExpired by rememberUpdatedState(onHandoffExpired)
    val fallbackAlpha = remember(handoff?.visualIdentity) { Animatable(1f) }
    LaunchedEffect(controller, handoff?.visualIdentity, selectedTab.id, tabOverviewVisible, lifecycleOwner) {
        val restoringFrame = handoff?.takeIf {
            it.isRestoring && it.tabId == selectedTab.id && !tabOverviewVisible
        } ?: return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            controller.requestRestorationPreview(restoringFrame.tabId, restoringFrame.visualIdentity)
            try {
                awaitCancellation()
            } finally {
                controller.releaseRestorationPreview(restoringFrame.visualIdentity)
            }
        }
    }
    LaunchedEffect(
        handoff?.visualIdentity,
        selectedTab.id,
        attachedEngineView,
        tabOverviewVisible,
        lifecycleOwner,
    ) {
        val departingFrame = handoff ?: return@LaunchedEffect
        val engineView = attachedEngineView ?: return@LaunchedEffect
        if (tabOverviewVisible || departingFrame.tabId != selectedTab.id) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(TabHandoffRules.SURFACE_FALLBACK_DELAY_MILLIS)
            while (true) {
                if (
                    engineView.isAttachedToWindow && engineView.isShown &&
                    (!controller.usesGeckoEngine || engineView.hasValidRendererSurface())
                ) {
                    // A decorative snapshot must not indefinitely hide an interactive renderer.
                    // This releases only the UI cover; Gecko's paint gate remains authoritative.
                    fallbackAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = TabHandoffRules.revealDurationMillis(departingFrame),
                            easing = FastOutSlowInEasing,
                        ),
                    )
                    currentOnHandoffExpired(departingFrame)
                    engineView.postOnAnimation {
                        if (engineView.isAttachedToWindow) engineView.rootView.invalidate()
                    }
                    return@repeatOnLifecycle
                }
                delay(100L)
            }
        }
    }
    val hapticView = LocalView.current
    val displayCorners = rememberTabDisplayCorners(hapticView.rootWindowInsets)
    val pictureInPictureAspectRatio = controller.pictureInPictureAspectRatio
    val dragDirection by remember(dragOffset) {
        derivedStateOf { dragOffset.floatValue.compareTo(0f) }
    }
    val tabs = controller.activeTabs
    val adjacentTab = if (dragDirection == 0) null else {
        controller.addressBarSwipeTargets.forDragDirection(dragDirection)
    }
    val pageErrorFeedbackByTab = remember {
        mutableMapOf<String, MutableState<PageErrorFeedbackState>>()
    }
    val initialPageErrorFeedback = PageErrorFeedbackRules.observe(
        current = PageErrorFeedbackState.Hidden,
        error = selectedTab.error,
        httpStatusCode = selectedTab.httpStatusCode,
        isLoading = selectedTab.isLoading,
        isOnline = controller.isOnline,
        failureKind = selectedTab.failureKind,
        isWebPage = selectedTab.url.startsWith("http://") ||
            selectedTab.url.startsWith("https://"),
    ).state
    val webContentTopBarState = controller.selectedWebContentTopBarState
    val webContentStatusBarAppearance = webContentTopBarState?.statusBarAppearance
        ?: controller.selectedWebContentStatusBarBackdrop
    val defaultStatusBarUsesDarkIcons = !controller.appearanceSettings.usesDarkColors(
        isSystemInDarkTheme(),
    )
    val pageErrorFeedbackHolder = remember(selectedTab.id) {
        pageErrorFeedbackByTab.getOrPut(selectedTab.id) {
            mutableStateOf(initialPageErrorFeedback)
        }
    }
    var pageErrorFeedback by pageErrorFeedbackHolder
    LaunchedEffect(tabs.map(BrowserTab::id)) {
        pageErrorFeedbackByTab.keys.retainAll(tabs.map(BrowserTab::id).toSet())
    }
    LaunchedEffect(
        selectedTab.id,
        selectedTab.url,
        selectedTab.error,
        selectedTab.httpStatusCode,
        selectedTab.isLoading,
        selectedTab.failureKind,
        controller.isOnline,
    ) {
        val observation = PageErrorFeedbackRules.observe(
            current = pageErrorFeedback,
            error = selectedTab.error,
            httpStatusCode = selectedTab.httpStatusCode,
            isLoading = selectedTab.isLoading,
            isOnline = controller.isOnline,
            failureKind = selectedTab.failureKind,
            isWebPage = selectedTab.url.startsWith("http://") ||
                selectedTab.url.startsWith("https://"),
        )
        pageErrorFeedback = observation.state
        if (observation.shouldReload) onRetry()
    }
    adjacentTab?.let { tab ->
        TabSwitchPreview(
            tab = tab,
            preview = controller.previews[tab.id],
            favicon = controller.favicons[tab.id],
            favorites = controller.favorites,
            favoriteLibrary = controller.favoriteLibrary,
            favoriteFavicons = controller.favoriteFavicons,
            dragOffset = dragOffset,
            dragDirection = dragDirection,
            travelDistance = travelDistance,
            rootHeightPx = rootHeightPx,
            previewTopInsetPx = controller.previewTopInsetPx(tab.id),
            bottomBarTopPx = bottomBarTopPx,
        )
    }

    Box(
        modifier = Modifier
            .then(
                if (webViewVideoOnlyPresentation) {
                    Modifier
                        .fillMaxSize()
                        .wrapContentSize(Alignment.Center)
                        .aspectRatio(
                            pictureInPictureAspectRatio.width.toFloat() /
                                pictureInPictureAspectRatio.height,
                        )
                } else {
                    Modifier.fillMaxSize()
                },
            )
            .zIndex(if (webViewVideoOnlyPresentation) VIDEO_ONLY_WEB_VIEW_Z_INDEX else 0f)
            .graphicsLayer {
                if (webViewVideoOnlyPresentation) {
                    translationX = 0f
                    scaleX = 1f
                    scaleY = 1f
                    clip = false
                    shadowElevation = 0f
                    return@graphicsLayer
                }
                val offset = dragOffset.floatValue
                val travelProgress = (offset.absoluteValue / travelDistance).coerceIn(0f, 1f)
                val cardProgress = if (adjacentTab != null) {
                    (4f * travelProgress * (1f - travelProgress)).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val overviewLift = if (!videoOnlyPresentation && fullscreenVideoGestureState == null) {
                    overviewPageLift?.floatValue ?: 0f
                } else {
                    0f
                }
                val scale = (1f - 0.03f * cardProgress) * TabOverviewSwipeMotion.scale(overviewLift)
                translationX = offset
                translationY = TabOverviewSwipeMotion.translationDp(overviewLift).dp.toPx()
                scaleX = scale
                scaleY = scale
                val radius = maxOf(32f * cardProgress, TabOverviewSwipeMotion.cornerDp(overviewLift)).dp
                shape = if (overviewLift > 0f) {
                    displayCorners.forLayer(scale = scale, radiusPx = radius.toPx() * scale).toShape()
                } else {
                    RoundedCornerShape(radius)
                }
                clip = cardProgress > 0f || overviewLift > 0f
                shadowElevation = with(density) { (8f * cardProgress).dp.toPx() }
            }
            .fullscreenVideoGestureTransform(fullscreenVideoGestureState)
            .fullscreenVideoGestures(fullscreenVideoGestureState)
            .background(
                if (fullscreenVideoGestureState != null) {
                    Color.Black
                } else {
                    MaterialTheme.colorScheme.surface
                },
            ),
    ) {
        if (selectedTab.url != BLANK_URL) {
            val pageGesturesEnabled = !videoOnlyPresentation &&
                !tabOverviewVisible &&
                controller.selectedFirefoxExtensionOptionsTitle == null &&
                controller.findInPageState == null &&
                pageErrorFeedback is PageErrorFeedbackState.Hidden
            ActiveBrowserEngineView(
                controller = controller,
                visible = webViewVideoOnlyPresentation ||
                    !tabOverviewVisible ||
                    keepLivePageForOverviewEntry ||
                    selectedTab.isIncognito,
                isLoading = selectedTab.isLoading,
                pullToRefreshEnabled = pageGesturesEnabled,
                addressBarSwipeEnabled = pageGesturesEnabled &&
                    controller.isAddressBarSwipeModeEnabled,
                showStatusBarOverlay = !videoOnlyPresentation &&
                    !tabOverviewVisible &&
                    controller.selectedFirefoxExtensionOptionsTitle == null,
                statusBarTint = webContentStatusBarAppearance?.colorArgb
                    ?: MaterialTheme.colorScheme.surface.toArgb(),
                solidStatusBarOverlay = webContentTopBarState != null ||
                    controller.selectedWebContentStatusBarBackdrop != null,
                statusBarUsesDarkIcons = webContentStatusBarAppearance?.useDarkIcons,
                defaultStatusBarUsesDarkIcons = defaultStatusBarUsesDarkIcons,
                onRefresh = controller::reload,
                onLiveFrame = onLiveFrame,
                onEngineViewAttached = { attachedEngineView = it },
                onBlurTargetAttached = onBlurTargetAttached,
                onBlurTargetReleased = onBlurTargetReleased,
                contentObscured = pageErrorFeedback !is PageErrorFeedbackState.Hidden,
            )
        }

        if (
            controller.isScrollBarEnabled &&
            !videoOnlyPresentation &&
            !tabOverviewVisible &&
            selectedTab.url != BLANK_URL
        ) {
            key(selectedTab.id) {
                BrowserScrollBarOverlay(
                    controller = controller,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        }

        AnimatedVisibility(
            visible = selectedTab.url == BLANK_URL,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            BrowserContentBlurTarget(
                enabled = selectedTab.url == BLANK_URL && !tabOverviewVisible,
                onTargetAttached = onBlurTargetAttached,
                onTargetReleased = onBlurTargetReleased,
                modifier = Modifier.fillMaxSize(),
            ) {
                key(selectedTab.id) {
                    NewTabPage(
                        contentBottomInset = with(LocalDensity.current) {
                            val chromeTopPx = bottomBarTopPx.floatValue
                            if (chromeTopPx.isFinite() && chromeTopPx > 0f) {
                                (rootHeightPx - chromeTopPx).coerceAtLeast(0f).toDp()
                            } else {
                                0.dp
                            }
                        },
                        favorites = controller.favorites,
                        favoriteLibrary = controller.favoriteLibrary,
                        favicons = controller.favoriteFavicons,
                        folderIcons = controller.favoriteFolderIcons,
                        incognito = selectedTab.isIncognito,
                        modeProgress = blankTabModeProgress,
                        revealOriginInRoot = blankTabModeRevealOrigin,
                        onSearch = onSearch,
                        onFavorite = onFavorite,
                        onOpenFavorites = onOpenFavorites,
                        onAddFavorite = controller::addFavorite,
                        onReorderFavorite = onReorderFavorite,
                        favoriteLaunchAnimationEnabled =
                            CandyAnimationRules.favoriteLaunchAnimationEnabled(
                                animationsEnabled =
                                    controller.appearanceSettings.animationsEnabled,
                                favoriteLaunchAnimationEnabled =
                                    controller.isFavoriteLaunchAnimationEnabled,
                            ),
                        favoriteAnimationSpeed = controller.favoriteAnimationSpeed,
                    )
                }
            }
        }

        key(selectedTab.id, selectedTab.url) {
            PageErrorFeedback(
                state = pageErrorFeedback,
                onRetry = retry@{
                    val transition = PageErrorFeedbackRules.requestRetry(pageErrorFeedback)
                    if (!transition.shouldReload) return@retry
                    pageErrorFeedback = transition.state
                    if (onRetry()) {
                        if (transition.emitConfirmHaptic) hapticView.performConfirmHaptic()
                    } else {
                        pageErrorFeedback = PageErrorFeedbackRules.observe(
                            current = pageErrorFeedback,
                            error = selectedTab.error,
                            httpStatusCode = selectedTab.httpStatusCode,
                            isLoading = selectedTab.isLoading,
                            isOnline = controller.isOnline,
                            failureKind = selectedTab.failureKind,
                            isWebPage = selectedTab.url.startsWith("http://") ||
                                selectedTab.url.startsWith("https://"),
                        ).state
                    }
                },
                onGameChange = { game ->
                    val offline = pageErrorFeedback as? PageErrorFeedbackState.Offline
                    if (offline != null) pageErrorFeedback = offline.copy(game = game)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(
                        bottom = with(density) {
                            val bottomBarTop = bottomBarTopPx.floatValue
                            if (bottomBarTop > 0f && bottomBarTop < rootHeightPx) {
                                (rootHeightPx - bottomBarTop).toDp()
                            } else {
                                0.dp
                            }
                        },
                    ),
            )
        }

    }

    handoff?.let { currentHandoff ->
        val liveRevealAlpha = if (TabHandoffRules.shouldRevealLiveContent(
                handoff = currentHandoff,
                tabOverviewVisible = tabOverviewVisible,
                liveFrameTabId = liveFrameTabId,
            )
        ) {
            handoffAlpha
        } else {
            1f
        }
        TabHandoffOverlay(
            handoff = currentHandoff,
            preview = controller.restorationPreview
                ?.takeIf { currentHandoff.isRestoring && it.tabId == currentHandoff.tabId }
                ?.bitmap ?: currentHandoff.preview,
            favorites = controller.favorites,
            favoriteLibrary = controller.favoriteLibrary,
            favoriteFavicons = controller.favoriteFavicons,
            alpha = minOf(fallbackAlpha.value, liveRevealAlpha),
            rootHeightPx = rootHeightPx,
            bottomBarTopPx = bottomBarTopPx,
        )
    }
}

@Composable
private fun BrowserScrollBarOverlay(
    controller: BrowserController,
    modifier: Modifier = Modifier,
) {
    val scrollBarRefreshNonce = controller.scrollBarRefreshNonce
    BrowserScrollBar(
        metrics = controller.selectedBrowserEngineScrollMetrics(),
        revealNonce = scrollBarRefreshNonce,
        onScrollToVerticalOffset = controller::scrollSelectedBrowserEngineToVerticalOffset,
        modifier = modifier,
    )
}

@Composable
private fun ActiveBrowserEngineView(
    controller: BrowserController,
    visible: Boolean,
    isLoading: Boolean,
    pullToRefreshEnabled: Boolean,
    addressBarSwipeEnabled: Boolean,
    showStatusBarOverlay: Boolean,
    statusBarTint: Int,
    solidStatusBarOverlay: Boolean,
    statusBarUsesDarkIcons: Boolean?,
    defaultStatusBarUsesDarkIcons: Boolean,
    onRefresh: () -> Unit,
    onLiveFrame: (String) -> Unit,
    onEngineViewAttached: (View?) -> Unit,
    onBlurTargetAttached: (BlurTarget) -> Unit,
    onBlurTargetReleased: (BlurTarget) -> Unit,
    contentObscured: Boolean,
) {
    val rootView = LocalView.current
    val useWebsiteStatusBarAppearance = showStatusBarOverlay &&
        solidStatusBarOverlay &&
        visible &&
        !contentObscured
    SideEffect {
        rootView.applyStatusBarIconAppearance(
            if (useWebsiteStatusBarAppearance) {
                statusBarUsesDarkIcons ?: defaultStatusBarUsesDarkIcons
            } else {
                defaultStatusBarUsesDarkIcons
            },
        )
    }
    DisposableEffect(rootView, defaultStatusBarUsesDarkIcons) {
        onDispose {
            rootView.applyStatusBarIconAppearance(defaultStatusBarUsesDarkIcons)
        }
    }
    val browserContentBlurEnabled = browserContentBackdropCaptureEnabled() &&
        BrowserBackdropBlurRules.mode(
            engineKind = controller.browserEngineKind,
            sdkInt = Build.VERSION.SDK_INT,
        ) == BrowserBackdropBlurMode.ViewHierarchyCapture
    val density = LocalDensity.current
    val refreshIndicatorTopInsetPx = WindowInsets.safeDrawing.getTop(density)
    val statusBarGeometry = StatusBarStaticOverlayRules.geometry(
        statusBarHeightPx = WindowInsets.statusBars.getTop(density),
        density = density.density,
        solidSafeTopPx = if (solidStatusBarOverlay) refreshIndicatorTopInsetPx else 0,
    )
    val selectedTabId = controller.selectedTabId
    val engineViewRevision = controller.engineViewRevision
    var pullRefreshRequested by remember(selectedTabId) { mutableStateOf(false) }
    LaunchedEffect(selectedTabId, isLoading) {
        if (!isLoading) pullRefreshRequested = false
    }
    val indicatorColor = MaterialTheme.colorScheme.primary.toArgb()
    val indicatorContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.toArgb()
    val currentOnRefresh by rememberUpdatedState(onRefresh)
    val currentOnLiveFrame by rememberUpdatedState(onLiveFrame)
    val currentOnEngineViewAttached by rememberUpdatedState(onEngineViewAttached)
    val currentOnBlurTargetAttached by rememberUpdatedState(onBlurTargetAttached)
    val currentOnBlurTargetReleased by rememberUpdatedState(onBlurTargetReleased)
    key(browserContentBlurEnabled) {
        AndroidView(
            factory = { context ->
                StatusBarStaticOverlayHost(
                    context = context,
                    browserContentBlurEnabled = browserContentBlurEnabled,
                    pullToRefreshEnabled = true,
                ).apply {
                    tag = BrowserEngineViewHostState(contentContainer)
                }
            },
            update = { hostView ->
                hostView.blurTarget?.let(currentOnBlurTargetAttached)
                hostView.alpha = if (visible) 1f else 0f
                hostView.visibility = if (contentObscured) View.INVISIBLE else View.VISIBLE
                hostView.importantForAccessibility = if (contentObscured) {
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                } else {
                    View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                }
                hostView.updateOverlay(
                    geometry = statusBarGeometry,
                    tint = statusBarTint,
                    visible = showStatusBarOverlay,
                    solid = solidStatusBarOverlay,
                )
                hostView.updatePullToRefresh(
                    enabled = visible &&
                        !contentObscured &&
                        pullToRefreshEnabled &&
                        (!isLoading || pullRefreshRequested),
                    refreshing = pullRefreshRequested,
                    indicatorColor = indicatorColor,
                    indicatorContainerColor = indicatorContainerColor,
                    indicatorTopInsetPx = refreshIndicatorTopInsetPx,
                    restrictPullToTopZone = BrowserPullToRefreshRules.restrictPullToTopZone(
                        controller.selectedTab.url,
                    ),
                    canChildScrollUp = {
                        BrowserPullToRefreshRules.canChildScrollUp(
                            controller.selectedBrowserEngineScrollMetrics(),
                        )
                    },
                    onRefresh = refresh@{
                        if (controller.selectedTabId != selectedTabId) return@refresh false
                        val canStart = BrowserPullToRefreshRules.canStart(
                            isLoading = controller.selectedTab.isLoading,
                            scrollMetrics = controller.selectedBrowserEngineScrollMetrics(),
                        )
                        if (!canStart || pullRefreshRequested) return@refresh false
                        pullRefreshRequested = true
                        currentOnRefresh()
                        true
                    },
                )
                hostView.updateChromeSwipe(
                    enabled = visible && !contentObscured && addressBarSwipeEnabled,
                    tabId = selectedTabId,
                    engineViewRevision = engineViewRevision,
                    onCompactChanged = { compact ->
                        controller.onAddressBarSwipe(selectedTabId, engineViewRevision, compact)
                    },
                )
                if (visible) {
                    val hostState = hostView.tag as BrowserEngineViewHostState
                    val attachedView = controller.attachSelectedBrowserEngineView(
                        container = hostState.container,
                        onContentPresented = currentOnLiveFrame,
                        backdropCaptureEnabled = browserContentBlurEnabled,
                    )
                    currentOnEngineViewAttached(attachedView)
                    // Android's draw does not establish that Gecko's separate SurfaceView
                    // has page content. Gecko releases the handoff through its engine gate.
                    if (attachedView != null && !controller.usesGeckoEngine) {
                        hostState.bind(
                            tabId = selectedTabId,
                            revision = engineViewRevision,
                            view = attachedView,
                        ) {
                            currentOnLiveFrame(it)
                        }
                    }
                }
                if (!visible) currentOnEngineViewAttached(null)
            },
            onRelease = { hostView ->
                currentOnEngineViewAttached(null)
                val hostState = hostView.tag as? BrowserEngineViewHostState
                hostState?.release()
                hostView.tag = null
                hostState?.let { controller.detachBrowserEngineView(it.container) }
                hostView.blurTarget?.let(currentOnBlurTargetReleased)
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun View.hasValidRendererSurface(): Boolean = when (this) {
    is SurfaceView -> holder.surface.isValid
    is ViewGroup -> (0 until childCount).any { index ->
        getChildAt(index).hasValidRendererSurface()
    }
    else -> false
}

private class BrowserEngineViewHostState(val container: FrameLayout) {
    private var boundTabId: String? = null
    private var boundRevision = -1
    private var boundView: View? = null
    private var generation = 0
    private var drawObserver: android.view.ViewTreeObserver? = null
    private var drawListener: android.view.ViewTreeObserver.OnDrawListener? = null
    private var drawCompletion: Runnable? = null
    private var drawFallback: Runnable? = null

    fun bind(
        tabId: String,
        revision: Int,
        view: View,
        reportLiveFrame: (String) -> Unit,
    ) {
        if (
            boundTabId == tabId &&
            boundRevision == revision &&
            boundView === view
        ) return
        clearCallbacks()
        boundTabId = tabId
        boundRevision = revision
        boundView = view
        val currentGeneration = ++generation
        var frameReported = false

        fun isCurrent(): Boolean =
            generation == currentGeneration &&
                boundTabId == tabId &&
                boundRevision == revision &&
                boundView === view &&
                view.parent === container

        lateinit var report: () -> Unit
        fun awaitNextDraw() {
            if (!isCurrent() || frameReported || drawListener != null) return
            val observer = view.viewTreeObserver
            var drawObserved = false
            val listener = object : android.view.ViewTreeObserver.OnDrawListener {
                override fun onDraw() {
                    if (drawObserved) return
                    drawObserved = true
                    view.post {
                        if (observer.isAlive) observer.removeOnDrawListener(this)
                        if (drawListener === this) drawListener = null
                    }
                    drawCompletion = Runnable(report)
                    view.postOnAnimation(drawCompletion)
                }
            }
            drawObserver = observer
            drawListener = listener
            observer.addOnDrawListener(listener)
            view.invalidate()
        }

        report = report@{
            if (!isCurrent() || frameReported) return@report
            frameReported = true
            clearCallbacks()
            reportLiveFrame(tabId)
        }

        awaitNextDraw()
    }

    fun release() {
        generation++
        clearCallbacks()
        boundTabId = null
        boundRevision = -1
        boundView = null
    }

    private fun clearCallbacks() {
        drawListener?.let { listener ->
            drawObserver?.takeIf { it.isAlive }?.removeOnDrawListener(listener)
        }
        drawListener = null
        drawObserver = null
        drawCompletion?.let { boundView?.removeCallbacks(it) }
        drawCompletion = null
        drawFallback?.let(container::removeCallbacks)
        drawFallback = null
    }
}

@Composable
private fun TabHandoffOverlay(
    handoff: TabHandoff,
    preview: Bitmap?,
    favorites: List<FavoriteEntry>,
    favoriteLibrary: FavoriteLibrary? = null,
    favoriteFavicons: Map<String, Bitmap>,
    alpha: Float,
    rootHeightPx: Float,
    bottomBarTopPx: FloatState,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha }
            .background(MaterialTheme.colorScheme.surface),
    ) {
        FullscreenTabPreviewContent(
            tab = handoff.tab,
            preview = preview,
            favicon = handoff.favicon,
            favorites = favorites,
            favoriteLibrary = favoriteLibrary,
            favoriteFavicons = favoriteFavicons,
            rootHeightPx = rootHeightPx,
            previewTopInsetPx = handoff.previewTopInsetPx,
            bottomBarTopPx = bottomBarTopPx,
            previewSaturation = TabHandoffRules.previewSaturation(handoff, alpha),
        )
    }
}

@Composable
private fun TabSwitchPreview(
    tab: BrowserTab,
    preview: Bitmap?,
    favicon: Bitmap?,
    favorites: List<FavoriteEntry>,
    favoriteLibrary: FavoriteLibrary? = null,
    favoriteFavicons: Map<String, Bitmap>,
    dragOffset: MutableFloatState,
    dragDirection: Int,
    travelDistance: Float,
    rootHeightPx: Float,
    previewTopInsetPx: Int,
    bottomBarTopPx: FloatState,
) {
    val density = LocalDensity.current
    val startOffset = if (dragDirection < 0) travelDistance else -travelDistance
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val offset = dragOffset.floatValue
                val travelProgress = (offset.absoluteValue / travelDistance).coerceIn(0f, 1f)
                val cardProgress = (4f * travelProgress * (1f - travelProgress)).coerceIn(0f, 1f)
                translationX = startOffset + offset
                val scale = 1f - 0.03f * cardProgress
                scaleX = scale
                scaleY = scale
                shape = RoundedCornerShape((32f * cardProgress).dp)
                clip = cardProgress > 0f
                shadowElevation = with(density) { (8f * cardProgress).dp.toPx() }
            }
            .background(MaterialTheme.colorScheme.surface),
    ) {
        FullscreenTabPreviewContent(
            tab = tab,
            preview = preview,
            favicon = favicon,
            favorites = favorites,
            favoriteLibrary = favoriteLibrary,
            favoriteFavicons = favoriteFavicons,
            rootHeightPx = rootHeightPx,
            previewTopInsetPx = previewTopInsetPx,
            bottomBarTopPx = bottomBarTopPx,
        )
    }
}

@Composable
internal fun FullscreenTabPreviewContent(
    tab: BrowserTab,
    preview: Bitmap?,
    favicon: Bitmap?,
    rootHeightPx: Float,
    previewTopInsetPx: Int,
    bottomBarTopPx: FloatState,
    favorites: List<FavoriteEntry>,
    favoriteLibrary: FavoriteLibrary? = null,
    favoriteFavicons: Map<String, Bitmap> = emptyMap(),
    blankFavoritesAlpha: () -> Float = { 1f },
    previewSaturation: Float = 1f,
) {
    val density = LocalDensity.current
    val previewColorFilter = remember(previewSaturation) {
        if (previewSaturation < 1f) {
            ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(previewSaturation) })
        } else {
            null
        }
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val capturedHeightPx = preview
            ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            ?.let { bitmap ->
                with(density) { maxWidth.toPx() } * bitmap.height / bitmap.width
            }
        val previewLayout = TabSwitchPreviewLayoutRules.resolve(
            rootHeightPx = rootHeightPx,
            previewTopInsetPx = previewTopInsetPx,
            bottomBarTopPx = bottomBarTopPx.floatValue,
            capturedHeightPx = capturedHeightPx,
        )
        val topInset = with(density) { previewLayout.topInsetPx.toDp() }
        val visibleHeight = with(density) { previewLayout.visibleHeightPx.toDp() }
        when {
            tab.isIncognito -> IncognitoTabPlaceholder()
            tab.url == BLANK_URL -> BlankTabPreview(
                favorites = favorites,
                favoriteLibrary = favoriteLibrary,
                favoriteFavicons = favoriteFavicons,
                favoritesAlpha = blankFavoritesAlpha,
            )
            else -> {
                Box(
                    modifier = Modifier
                        .offset(y = topInset)
                        .fillMaxWidth()
                        .height(visibleHeight)
                        .clipToBounds(),
                ) {
                    if (preview != null && !preview.isRecycled) {
                        Image(
                            bitmap = preview.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            colorFilter = previewColorFilter,
                        )
                    } else {
                        TabPreviewPlaceholder(title = displayTabTitle(tab), favicon = favicon)
                    }
                }
            }
        }
    }
}

@Composable
private fun rootSafeDrawingPadding(rootView: View): PaddingValues {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val insets = ViewCompat.getRootWindowInsets(rootView)?.getInsets(
        WindowInsetsCompat.Type.systemBars() or
            WindowInsetsCompat.Type.ime() or
            WindowInsetsCompat.Type.displayCutout(),
    ) ?: return PaddingValues(0.dp)
    val startPx = if (layoutDirection == LayoutDirection.Ltr) insets.left else insets.right
    val endPx = if (layoutDirection == LayoutDirection.Ltr) insets.right else insets.left
    return PaddingValues(
        start = with(density) { startPx.toDp() },
        top = with(density) { insets.top.toDp() },
        end = with(density) { endPx.toDp() },
        bottom = with(density) { insets.bottom.toDp() },
    )
}

@Composable
internal fun BlankTabPreview(
    favorites: List<FavoriteEntry>,
    favoriteLibrary: FavoriteLibrary? = null,
    favoriteFavicons: Map<String, Bitmap> = emptyMap(),
    favoritesAlpha: () -> Float,
) {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val rootView = LocalView.current
    val rootSafeDrawingPadding = rootSafeDrawingPadding(rootView)
    val sourceWidthPx = TabOverviewHeroRules.blankPreviewSourceExtentPx(
        rootViewExtentPx = rootView.width,
        configurationExtentPx = with(density) { configuration.screenWidthDp.dp.toPx() },
    )
    val sourceHeightPx = TabOverviewHeroRules.blankPreviewSourceExtentPx(
        rootViewExtentPx = rootView.height,
        configurationExtentPx = with(density) { configuration.screenHeightDp.dp.toPx() },
    )
    val sourceWidth = with(density) { sourceWidthPx.toDp() }
    val sourceHeight = with(density) { sourceHeightPx.toDp() }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clearAndSetSemantics { },
    ) {
        val targetWidthPx = with(density) { maxWidth.toPx() }
        val targetHeightPx = with(density) { maxHeight.toPx() }
        val scale = (targetWidthPx / sourceWidthPx).coerceIn(0.01f, 1f)
        val previewLayout = TabOverviewHeroRules.cardPreviewLayout(
            rootWidthPx = sourceWidthPx,
            rootHeightPx = sourceHeightPx,
            targetWidthPx = targetWidthPx,
            targetHeightPx = targetHeightPx,
            cropTopFraction = PREVIEW_CROP_TOP_FRACTION,
        )
        Box(
            modifier = Modifier
                .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                .size(sourceWidth, sourceHeight)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationY = -previewLayout.sourceTopPx * scale
                    transformOrigin = TransformOrigin(0f, 0f)
                },
        ) {
            NewTabPage(
                favorites = favorites,
                favoriteLibrary = favoriteLibrary,
                favicons = favoriteFavicons,
                incognito = false,
                modeProgress = 0f,
                revealOriginInRoot = Offset.Zero,
                onSearch = {},
                onFavorite = {},
                interactive = false,
                favoritesAlpha = favoritesAlpha,
                explicitSafeDrawingPadding = rootSafeDrawingPadding,
            )
        }
    }
}
