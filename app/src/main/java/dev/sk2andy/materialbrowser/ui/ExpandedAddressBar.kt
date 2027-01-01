@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
)

package dev.sk2andy.materialbrowser.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.AddressResolver
import dev.sk2andy.materialbrowser.browser.BLANK_URL
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.PageTranslationProvider
import dev.sk2andy.materialbrowser.browser.PageTranslationRules
import dev.sk2andy.materialbrowser.browser.SiteConnectionRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionActionKey
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionActionState
import dev.sk2andy.materialbrowser.browser.permissions.PermissionOrigin
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptMenuCommand
import dev.sk2andy.materialbrowser.data.AddressBarAction
import dev.sk2andy.materialbrowser.data.AddressBarActionLayout
import dev.sk2andy.materialbrowser.data.AddressBarActionLayoutRules
import dev.sk2andy.materialbrowser.data.BrowserAddressBarStyle
import dev.sk2andy.materialbrowser.data.TabDeletionRules
import dev.sk2andy.materialbrowser.reader.ReaderStudioSessionRules
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuLayout
import dev.sk2andy.materialbrowser.shared.ui.AddressBarFieldContent
import dev.sk2andy.materialbrowser.shared.ui.BrowserCustomActionButton
import dev.sk2andy.materialbrowser.ui.theme.BrowserChromeSurfaceRole
import dev.sk2andy.materialbrowser.ui.theme.LocalCandyMotionScheme
import dev.sk2andy.materialbrowser.ui.theme.browserChromeSurfaceTokens

internal object SegmentedAddressBarGeometry {
    val ACTION_SIZE = 48.dp
    val INSET = 8.dp
    val SEGMENT_GAP = INSET
    val EXPANDED_HEIGHT = ACTION_SIZE + INSET * 2
    private val MAX_INNER_CORNER_RADIUS = 24.dp
    private val MAX_OUTER_CORNER_RADIUS = 32.dp

    fun innerCornerRadius(configuredCornerRadius: Dp): Dp =
        minOf(configuredCornerRadius, MAX_INNER_CORNER_RADIUS)

    fun outerCornerRadius(configuredCornerRadius: Dp): Dp = minOf(
        innerCornerRadius(configuredCornerRadius) + INSET,
        MAX_OUTER_CORNER_RADIUS,
    )
}

@Composable
internal fun ExpandedBottomBarContent(
    tab: BrowserTab,
    pageTranslationProvider: PageTranslationProvider,
    backdropSource: CandyChromeBackdropSource?,
    actionLayout: AddressBarActionLayout,
    showCastButton: Boolean,
    showQrScanner: Boolean,
    tabCount: Int,
    wideTabs: List<WideAddressTabItem>,
    wideTabStripEnabled: Boolean,
    tabSwipeEnabled: Boolean,
    onWideTabSelected: (String) -> Unit,
    onWideTabClosed: (String) -> Unit,
    userScriptMenuCommands: List<UserScriptMenuCommand>,
    onUserScriptMenuCommand: (UserScriptMenuCommand) -> Unit,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onMenuSheetVisibleChange: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onForward: () -> Unit,
    onAddress: () -> Unit,
    addressBarLongPressEnabled: Boolean,
    addressBarLongPressLabel: String,
    onAddressBarLongPress: () -> Unit,
    editing: Boolean,
    addressBarStyle: BrowserAddressBarStyle,
    editValue: TextFieldValue,
    addressEditorState: AddressEditorState,
    onEditValueChange: (TextFieldValue) -> Unit,
    ghostCompletion: String?,
    searchShortcutKeyword: String? = null,
    onAcceptGhostCompletion: () -> Unit,
    focusRequester: androidx.compose.ui.focus.FocusRequester,
    addressFocusNonce: Int,
    requestAddressFocus: Boolean,
    onMoveAddressSuggestion: (Int) -> Unit,
    onActivateAddressSuggestion: () -> Unit,
    onDismissEditor: () -> Unit,
    onSubmitAddress: (String) -> Unit,
    showAiModeToggle: Boolean,
    searchEnginePicker: (@Composable () -> Unit)? = null,
    aiModeSelected: Boolean,
    onAiModeSelectedChange: (Boolean) -> Unit,
    onScanQrCode: () -> Unit,
    onTabDrag: (Float) -> Unit,
    onTabDragStopped: suspend (Float) -> Unit,
    onTabs: () -> Unit,
    onShowPinnedTabs: () -> Unit,
    onReload: () -> Unit,
    onStop: () -> Unit,
    onNewTab: () -> Unit,
    onHome: () -> Unit,
    onDuplicateTab: () -> Unit,
    onFindInPage: () -> Unit,
    onCloseTab: () -> Unit,
    newTabPulseScale: Float,
    onNewTabButtonBounds: (Rect?) -> Unit,
    onToggleIncognito: () -> Unit,
    blankTabModeProgress: Float,
    onIncognitoControlCenterChanged: (Offset) -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    isPinned: Boolean,
    onTogglePinned: () -> Unit,
    canToggleDomainMute: Boolean,
    isDomainMuted: Boolean,
    onDomainMutedChange: (Boolean) -> Unit,
    canToggleStatusBarScroll: Boolean = false,
    isStatusBarScrollEnabled: Boolean = false,
    onStatusBarScrollEnabledChange: (Boolean) -> Unit = {},
    canToggleAlwaysBlockPopups: Boolean,
    isAlwaysBlockPopupsEnabled: Boolean,
    onAlwaysBlockPopupsChange: (Boolean) -> Unit,
    canToggleDesktopView: Boolean,
    isDesktopView: Boolean,
    onDesktopViewChange: (Boolean) -> Unit,
    canToggleCookieBannerRemoval: Boolean,
    isCookieBannerRemovalEnabled: Boolean,
    canToggleForceVerticalScrolling: Boolean,
    isForceVerticalScrollingEnabled: Boolean,
    canToggleForcePageZooming: Boolean,
    isForcePageZoomingEnabled: Boolean,
    canToggleForceSafeArea: Boolean,
    isForceSafeAreaEnabled: Boolean,
    onCookieBannerRemovalEnabledChange: (Boolean) -> Unit,
    onForceVerticalScrollingChange: (Boolean) -> Unit,
    onForcePageZoomingChange: (Boolean) -> Unit,
    onForceSafeAreaChange: (Boolean) -> Unit,
    snoozedTabCount: Int,
    onSnoozedTabs: () -> Unit,
    onOpenFeeds: (() -> Unit)? = null,
    onOpenLibrary: (() -> Unit)? = null,
    onDiscoverFeeds: (() -> Unit)? = null,
    unreadFeedCount: Int = 0,
    canDiscoverFeeds: Boolean = false,
    onFavorites: () -> Unit,
    onDownloads: () -> Unit,
    onHistory: () -> Unit,
    firefoxExtensionActions: List<GeckoExtensionActionState>,
    menuLayout: BrowserMenuLayout,
    onFirefoxExtensionAction: (GeckoExtensionActionKey) -> Unit,
    onSettings: () -> Unit,
    onOpenMenuSettings: () -> Unit = onSettings,
    onPrivacyXRay: () -> Unit,
    permissionActivityVisible: Boolean,
    onOpenExternal: () -> Unit,
    onSummarizeWithAssistant: () -> Unit,
    onShare: () -> Unit,
    onPrint: () -> Unit,
    onTranslate: () -> Unit,
    onReaderStudio: () -> Unit,
    onOpenCandyTrail: () -> Unit,
    canOpenWebAnnotations: Boolean = false,
    onWebAnnotations: (() -> Unit)? = null,
    canOpenConstellations: Boolean = false,
    onOpenConstellations: (() -> Unit)? = null,
    onOpenRssFeeds: (() -> Unit)? = null,
    workflowActions: CustomWorkflowSurfaceActions = CustomWorkflowSurfaceActions.Empty,
    onWorkflow: (String) -> Unit = {},
    onManageWorkflows: (() -> Unit)? = null,
    onSnooze: () -> Unit,
    onAddSiteCapsule: () -> Unit,
    canCreateSiteWidget: Boolean = false,
    onCreateSiteWidget: () -> Unit = {},
    supportsPageContentActions: Boolean,
    canDock: Boolean,
    onDock: () -> Unit,
    onParkRight: () -> Unit,
    overviewGestureEnabled: Boolean,
    overviewGestureProgress: FloatState,
    onOverviewGestureProgress: (AddressBarOverviewGestureUpdate) -> Unit,
    onOverviewGestureStarted: () -> Unit,
    onOverviewGestureCancelled: () -> Unit,
) {
    val motionScheme = LocalCandyMotionScheme.current
    val addressChromeTokens = browserChromeSurfaceTokens(BrowserChromeSurfaceRole.AddressBar)
    val wideTabStripVisible = wideTabStripEnabled && !editing
    val segmentedAddressBar = addressBarStyle == BrowserAddressBarStyle.Segmented
    val fieldCornerRadius = if (segmentedAddressBar) {
        SegmentedAddressBarGeometry.innerCornerRadius(addressChromeTokens.cornerRadius)
    } else {
        addressChromeTokens.cornerRadius
    }
    val fieldContainerColor = addressChromeTokens.fieldContainerColor
    val fieldSurfaceColor by animateColorAsState(
        targetValue = if (segmentedAddressBar || wideTabStripVisible) {
            Color.Transparent
        } else {
            fieldContainerColor
        },
        animationSpec = tween(motionScheme.addressBarActionExpandMillis),
        label = "Address field surface color",
    )
    val segmentedPrimaryAlpha by animateFloatAsState(
        targetValue = if (wideTabStripVisible) 0f else 1f,
        animationSpec = tween(motionScheme.addressBarActionExpandMillis),
        label = "Segmented address field background",
    )
    val wideTabScrollState = rememberLazyListState(
        initialFirstVisibleItemIndex = wideTabs.indexOfFirst { it.id == tab.id }.coerceAtLeast(0),
    )
    val tabDragState = rememberDraggableState(onTabDrag)
    val keyboard = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current
    var addressFieldFocused by remember(tab.id) { mutableStateOf(false) }
    val editorUsesFullWidth = AddressBarControlRules.editorUsesFullWidth(
        editing = editing,
        addressFieldFocused = addressFieldFocused,
        imeVisible = WindowInsets.isImeVisible,
    )
    val segmentedEditorActive = segmentedAddressBar && editing
    val dynamicSlotCount = maxOf(
        if (showCastButton) 1 else 0,
        if (editing && tab.url == BLANK_URL) 1 else 0,
    )
    val visibleActionLayout = AddressBarActionLayoutRules.reserveDynamicSlots(
        layout = actionLayout,
        dynamicSlotCount = dynamicSlotCount,
    )
    val workflowAddressSlots = CustomWorkflowAddressSlotRules.slots(
        layout = visibleActionLayout,
        boundSlots = workflowActions.addressSlots.keys,
        reservedSlots = dynamicSlotCount,
    )
    val overflowAddressBarActions = if (showCastButton) {
        AddressBarActionLayoutRules.temporarilyHiddenActions(
            layout = actionLayout,
            visibleLayout = visibleActionLayout,
        ).filter { action ->
            action == AddressBarAction.Tabs ||
                action == AddressBarAction.NewTab ||
                action == AddressBarAction.PinnedTabs ||
                action == AddressBarAction.CloseTab ||
                action == AddressBarAction.ParkRight
        }
    } else {
        emptyList()
    }
    val actionState = AddressBarActionState(
        tabCount = tabCount,
        isPrivate = tab.isIncognito,
        isLoading = tab.isLoading,
        canGoBack = tab.canGoBack,
        canGoForward = tab.canGoForward,
        canToggleFavorite = tab.url != BLANK_URL && !tab.isIncognito,
        isFavorite = isFavorite,
        isPinned = isPinned,
        canToggleDesktopView = canToggleDesktopView,
        isDesktopView = isDesktopView,
        canToggleForceVerticalScrolling = canToggleForceVerticalScrolling,
        isForceVerticalScrollingEnabled = isForceVerticalScrollingEnabled,
        canUsePageActions = tab.url != BLANK_URL,
        canOpenReader = ReaderStudioSessionRules.isSupportedSource(tab.url),
        canCloseTab = TabDeletionRules.canDelete(tab),
        canParkRight = canDock,
        newTabPulseScale = newTabPulseScale,
    )
    val actionCallbacks = AddressBarActionCallbacks(
        onTabs = onTabs,
        onShowPinnedTabs = onShowPinnedTabs,
        onToggleFavorite = onToggleFavorite,
        onTogglePinned = onTogglePinned,
        onDesktopViewChange = onDesktopViewChange,
        onForceVerticalScrollingChange = onForceVerticalScrollingChange,
        onReaderStudio = onReaderStudio,
        onFindInPage = onFindInPage,
        onShare = onShare,
        onPrint = onPrint,
        onNewTab = onNewTab,
        onHome = onHome,
        onReloadOrStop = { if (tab.isLoading) onStop() else onReload() },
        onCloseTab = onCloseTab,
        onBack = onBack,
        onForward = onForward,
        onParkRight = onParkRight,
        onNewTabButtonBounds = onNewTabButtonBounds,
    )
    val requestedSheetAddress = BrowserMenuSheetAddressSnapshot(
        displayText = if (tab.url == BLANK_URL) {
            stringResource(R.string.address_empty_hint)
        } else {
            AddressResolver.displayText(tab.url)
        },
        actionLayout = visibleActionLayout,
        actionState = actionState,
        siteAvailable = PermissionOrigin.normalize(tab.url) != null,
        activityVisible = permissionActivityVisible,
        connectionKind = SiteConnectionRules.kind(
            pageUrl = tab.url,
            isLoading = tab.isLoading,
            hasError = tab.error != null || tab.failureKind != null,
        ),
        blockedCount = tab.blockedCount,
        tabId = tab.id,
    )
    var presentedSheetAddress by remember { mutableStateOf(requestedSheetAddress) }
    if (menuExpanded && presentedSheetAddress != requestedSheetAddress) {
        presentedSheetAddress = requestedSheetAddress
    }
    LaunchedEffect(editorUsesFullWidth) {
        if (editorUsesFullWidth) onMenuExpandedChange(false)
    }
    LaunchedEffect(
        requestAddressFocus,
        tab.id,
        addressFocusNonce,
        windowInfo.isWindowFocused,
    ) {
        if (requestAddressFocus && windowInfo.isWindowFocused) {
            withFrameNanos { }
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    var addressBarBounds by remember { mutableStateOf<Rect?>(null) }
    Column {
        Row(
            modifier = Modifier
                .draggable(
                    state = tabDragState,
                    orientation = Orientation.Horizontal,
                    enabled = !editing && tabSwipeEnabled,
                    onDragStopped = { velocity -> onTabDragStopped(velocity) },
                )
                .addressBarVerticalGesture(
                    enabled = !editing && overviewGestureEnabled,
                    initialProgress = overviewGestureProgress,
                    onProgress = onOverviewGestureProgress,
                    onStarted = onOverviewGestureStarted,
                    onCancelled = onOverviewGestureCancelled,
                    onSwipeUp = onTabs,
                    pass = PointerEventPass.Main,
                )
                .onGloballyPositioned { addressBarBounds = it.boundsInWindow() }
                .then(
                    if (segmentedAddressBar) {
                        Modifier.testTag(AddressBarTestTags.SegmentedContainer)
                    } else {
                        Modifier
                    },
                )
                .padding(if (segmentedAddressBar) SegmentedAddressBarGeometry.INSET else 4.dp)
                .segmentedAddressBarBackground(
                    enabled = segmentedAddressBar,
                    primaryAlpha = segmentedPrimaryAlpha,
                    color = fieldContainerColor,
                    cornerRadius = fieldCornerRadius,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = workflowAddressSlots.beforeAddress.isNotEmpty() &&
                    !editorUsesFullWidth &&
                    !segmentedEditorActive,
                enter = fadeIn(tween(motionScheme.addressBarActionFadeInMillis)) +
                    expandHorizontally(tween(motionScheme.addressBarActionExpandMillis)),
                exit = fadeOut(tween(motionScheme.addressBarActionFadeOutMillis)) +
                    shrinkHorizontally(tween(motionScheme.addressBarActionExpandMillis)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    workflowAddressSlots.beforeAddress.forEach { slot ->
                        if (slot.overridden) {
                            BrowserCustomActionButton(workflowActions.addressSlots[slot.index], onWorkflow)
                        } else if (slot.builtinAction != null) {
                            AddressBarActionButton(slot.builtinAction, actionState, actionCallbacks)
                        } else {
                            Box(Modifier.size(48.dp))
                        }
                    }
                }
            }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (segmentedAddressBar) {
                            Modifier.testTag(AddressBarTestTags.SegmentedPrimary)
                        } else {
                            Modifier.testTag(AddressBarTestTags.PrimaryField)
                        },
                    ),
                shape = RoundedCornerShape(fieldCornerRadius),
                color = fieldSurfaceColor,
                contentColor = addressChromeTokens.fieldContentColor,
            ) {
                AnimatedContent(
                    targetState = wideTabStripVisible,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SegmentedAddressBarGeometry.ACTION_SIZE),
                    transitionSpec = {
                        val direction = if (targetState) -1 else 1
                        val enter = fadeIn(
                            tween(
                                durationMillis = motionScheme.addressBarFadeThroughEnterMillis,
                                delayMillis = motionScheme.addressBarFadeThroughExitMillis / 2,
                                easing = motionScheme.addressBarFadeInEasing,
                            ),
                        ) + slideInHorizontally(
                            initialOffsetX = { width -> direction * width / 16 },
                            animationSpec = tween(motionScheme.addressBarActionExpandMillis),
                        )
                        val exit = fadeOut(
                            tween(
                                durationMillis = motionScheme.addressBarFadeThroughExitMillis,
                                easing = motionScheme.addressBarFadeOutEasing,
                            ),
                        ) + slideOutHorizontally(
                            targetOffsetX = { width -> -direction * width / 16 },
                            animationSpec = tween(motionScheme.addressBarActionExpandMillis),
                        )
                        (enter togetherWith exit).using(SizeTransform(clip = true))
                    },
                    label = "Wide tabs and address editor",
                ) { showTabStrip ->
                    if (showTabStrip) {
                        WideAddressTabStrip(
                            tabs = wideTabs,
                            selectedTabId = tab.id,
                            onTabClick = onWideTabSelected,
                            onCurrentTabClick = onAddress,
                            onCurrentTabLongPress = onAddressBarLongPress,
                            currentTabLongPressEnabled = addressBarLongPressEnabled,
                            currentTabLongPressLabel = addressBarLongPressLabel,
                            onCloseTab = onWideTabClosed,
                            interactionEnabled = wideTabStripVisible,
                            scrollState = wideTabScrollState,
                        )
                    } else {
                        AddressBarFieldContent(
                            editing = if (wideTabStripEnabled) true else editing,
                            editValue = editValue,
                            editorState = addressEditorState.field,
                            editorInputTransformation = addressEditorState.inputTransformation,
                            onEditValueChange = onEditValueChange,
                            ghostCompletion = ghostCompletion,
                            hiddenPrefixLength = searchShortcutKeyword?.let { it.length + 2 } ?: 0,
                            placeholder = stringResource(R.string.search_or_enter_url),
                            displayText = if (tab.url == BLANK_URL) {
                                stringResource(R.string.address_empty_hint)
                            } else {
                                AddressResolver.displayText(tab.url)
                            },
                            onSubmitAddress = onSubmitAddress,
                            modifier = Modifier.blockExitingAddressEditor(
                                blocked = wideTabStripEnabled && !editing,
                            ),
                            contentColor = addressChromeTokens.fieldContentColor,
                            secondaryContentColor = addressChromeTokens.fieldSecondaryContentColor,
                            cursorColor = addressChromeTokens.accentColor,
                            editorModifier = Modifier
                                .testTag(AddressBarTestTags.Editor)
                                .onPreviewKeyEvent { event ->
                                            when (event.key) {
                                                Key.DirectionDown -> {
                                                    if (event.type == KeyEventType.KeyDown) {
                                                        onMoveAddressSuggestion(1)
                                                    }
                                                    true
                                                }
                                                Key.DirectionUp -> {
                                                    if (event.type == KeyEventType.KeyDown) {
                                                        onMoveAddressSuggestion(-1)
                                                    }
                                                    true
                                                }
                                                Key.Enter,
                                                Key.NumPadEnter,
                                                Key.DirectionCenter,
                                                -> {
                                                    if (event.type == KeyEventType.KeyUp) {
                                                        onActivateAddressSuggestion()
                                                    }
                                                    true
                                                }
                                                Key.DirectionRight,
                                                Key.Tab,
                                                -> if (
                                                    event.type == KeyEventType.KeyDown &&
                                                    ghostCompletion != null &&
                                                    editValue.selection.start == editValue.text.length &&
                                                    editValue.selection.end == editValue.text.length
                                                ) {
                                                    onAcceptGhostCompletion()
                                                    true
                                                } else {
                                                    false
                                                }
                                                else -> false
                                            }
                                        }
                                .focusRequester(focusRequester)
                                .onFocusChanged { addressFieldFocused = it.isFocused },
                            displayTextModifier = Modifier.addressBarPressActions(
                                longPressEnabled = addressBarLongPressEnabled,
                                onClick = onAddress,
                                onLongPress = onAddressBarLongPress,
                                longPressLabel = addressBarLongPressLabel,
                            ),
                            editorLeadingContent = {
                                AddressSearchShortcutChip(
                                    keyword = searchShortcutKeyword,
                                    onRemove = {
                                        val prefixLength = searchShortcutKeyword
                                            ?.let { it.length + 2 } ?: 0
                                        onEditValueChange(
                                            TextFieldValue(
                                                text = editValue.text.drop(prefixLength),
                                                selection = TextRange(
                                                    (editValue.selection.start - prefixLength)
                                                        .coerceAtLeast(0),
                                                    (editValue.selection.end - prefixLength)
                                                        .coerceAtLeast(0),
                                                ),
                                            ),
                                        )
                                    },
                                )
                                if (searchShortcutKeyword == null) {
                                    searchEnginePicker?.invoke()
                                }
                                if (segmentedAddressBar && searchShortcutKeyword == null && searchEnginePicker == null) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .padding(start = 8.dp)
                                            .size(24.dp),
                                        tint = addressChromeTokens.accentColor,
                                    )
                                }
                            },
                            editorTrailingContent = {
                                if (tab.url == BLANK_URL) {
                                    BlankTabIncognitoModeButton(
                                        enabled = tab.isIncognito,
                                        progress = blankTabModeProgress,
                                        onCenterChanged = onIncognitoControlCenterChanged,
                                        onClick = onToggleIncognito,
                                    )
                                }
                                if (showAiModeToggle) {
                                    AddressAiModeToggle(
                                        selected = aiModeSelected,
                                        onSelectedChange = onAiModeSelectedChange,
                                    )
                                }
                                if (!segmentedAddressBar) {
                                    IconButton(onClick = onDismissEditor) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(
                                                R.string.cd_close_address_input,
                                            ),
                                        )
                                    }
                                }
                            },
                            displayTrailingContent = {
                                    PermissionRadarBadge(
                                        siteAvailable = PermissionOrigin.normalize(tab.url) != null,
                                        activityVisible = permissionActivityVisible,
                                        connectionKind = SiteConnectionRules.kind(
                                            pageUrl = tab.url,
                                            isLoading = tab.isLoading,
                                            hasError = tab.error != null || tab.failureKind != null,
                                        ),
                                        blockedCount = tab.blockedCount,
                                        onClick = onPrivacyXRay,
                                        tabId = tab.id,
                                    )
                            },
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = !editorUsesFullWidth && !segmentedEditorActive,
                enter = fadeIn(tween(motionScheme.addressBarActionFadeInMillis)) +
                    expandHorizontally(tween(motionScheme.addressBarActionExpandMillis)),
                exit = fadeOut(tween(motionScheme.addressBarActionFadeOutMillis)) +
                    shrinkHorizontally(tween(motionScheme.addressBarActionExpandMillis)),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!editing || tab.url != BLANK_URL) {
                        workflowAddressSlots.afterAddress.forEach { slot ->
                            if (slot.overridden) {
                                BrowserCustomActionButton(workflowActions.addressSlots[slot.index], onWorkflow)
                            } else if (slot.builtinAction != null) {
                                AddressBarActionButton(slot.builtinAction, actionState, actionCallbacks)
                            } else {
                                Box(Modifier.size(48.dp))
                            }
                        }
                        if (showCastButton) CastRouteButton()
                    }
                    if (segmentedAddressBar) {
                        Box(modifier = Modifier.size(SegmentedAddressBarGeometry.SEGMENT_GAP))
                    }
                    if (editing && tab.url == BLANK_URL && showQrScanner) {
                        IconButton(
                            onClick = onScanQrCode,
                            modifier = Modifier
                                .testTag(AddressBarTestTags.QrScanner)
                                .then(
                                    if (segmentedAddressBar) {
                                        Modifier.testTag(AddressBarTestTags.SegmentedSecondary)
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_qr_code_scanner),
                                contentDescription = stringResource(R.string.cd_scan_qr_code),
                            )
                        }
                    } else {
                        Box(
                            modifier = if (segmentedAddressBar) {
                                Modifier
                                    .size(SegmentedAddressBarGeometry.ACTION_SIZE)
                                    .testTag(AddressBarTestTags.SegmentedSecondary)
                            } else {
                                Modifier
                            },
                        ) {
                            IconButton(onClick = { onMenuExpandedChange(true) }) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.cd_more_options),
                                )
                            }
                            BrowserMainMenu(
                                expanded = menuExpanded,
                                backdropSource = backdropSource,
                                onDismissRequest = { onMenuExpandedChange(false) },
                                pageSubtitle = if (tab.url == BLANK_URL) {
                                    stringResource(R.string.new_tab_title)
                                } else {
                                    AddressResolver.displayText(tab.url)
                                },
                                canGoBack = tab.canGoBack,
                                canGoForward = tab.canGoForward,
                                isLoading = tab.isLoading,
                                canToggleFavorite = tab.url != BLANK_URL && !tab.isIncognito,
                                isFavorite = isFavorite,
                                isPinned = isPinned,
                                canUsePageActions = tab.url != BLANK_URL,
                                canUseDocumentActions = tab.url != BLANK_URL,
                                canOpenReader = ReaderStudioSessionRules.isSupportedSource(tab.url),
                                canTranslatePage = PageTranslationRules.canTranslate(
                                    provider = pageTranslationProvider,
                                    sourceUrl = tab.url,
                                ),
                                canToggleDomainMute = canToggleDomainMute,
                                isDomainMuted = isDomainMuted,
                                canToggleAlwaysBlockPopups = canToggleAlwaysBlockPopups,
                                isAlwaysBlockPopupsEnabled = isAlwaysBlockPopupsEnabled,
                                canToggleDesktopView = canToggleDesktopView,
                                isDesktopView = isDesktopView,
                                canToggleCookieBannerRemoval =
                                    canToggleCookieBannerRemoval,
                                isCookieBannerRemovalEnabled =
                                    isCookieBannerRemovalEnabled,
                                canToggleForceVerticalScrolling =
                                    canToggleForceVerticalScrolling,
                                isForceVerticalScrollingEnabled =
                                    isForceVerticalScrollingEnabled,
                                canToggleForcePageZooming = canToggleForcePageZooming,
                                isForcePageZoomingEnabled = isForcePageZoomingEnabled,
                                canToggleForceSafeArea = canToggleForceSafeArea,
                                isForceSafeAreaEnabled = isForceSafeAreaEnabled,
                                canAddSiteCapsule = tab.url != BLANK_URL &&
                                    !tab.isIncognito &&
                                    (
                                        tab.url.startsWith("https://") ||
                                            tab.url.startsWith("http://")
                                        ),
                                canSnooze = !tab.isIncognito,
                                canCreateSiteWidget = canCreateSiteWidget,
                                snoozedTabCount = snoozedTabCount,
                                overflowAddressBarActions = overflowAddressBarActions,
                                canCloseTab = actionState.canCloseTab,
                                userScriptMenuCommands = userScriptMenuCommands,
                                onUserScriptMenuCommand = onUserScriptMenuCommand,
                                onTabs = onTabs,
                                onShowPinnedTabs = onShowPinnedTabs,
                                onNewTab = onNewTab,
                                onDuplicateTab = onDuplicateTab,
                                onCloseTab = onCloseTab,
                                onBack = onBack,
                                onForward = onForward,
                                onReloadOrStop = { if (tab.isLoading) onStop() else onReload() },
                                onToggleFavorite = onToggleFavorite,
                                onTogglePinned = onTogglePinned,
                                onShare = onShare,
                                onOpenExternal = onOpenExternal,
                                onPrint = onPrint,
                                onOpenReader = onReaderStudio,
                                onTranslate = onTranslate,
                                onFindInPage = onFindInPage,
                                onDomainMutedChange = onDomainMutedChange,
                                canToggleStatusBarScroll = canToggleStatusBarScroll,
                                isStatusBarScrollEnabled = isStatusBarScrollEnabled,
                                onStatusBarScrollEnabledChange = onStatusBarScrollEnabledChange,
                                onAlwaysBlockPopupsChange = onAlwaysBlockPopupsChange,
                                onDesktopViewChange = onDesktopViewChange,
                                onCookieBannerRemovalEnabledChange =
                                    onCookieBannerRemovalEnabledChange,
                                onForceVerticalScrollingChange =
                                    onForceVerticalScrollingChange,
                                onForcePageZoomingChange = onForcePageZoomingChange,
                                onForceSafeAreaChange = onForceSafeAreaChange,
                                onOpenCandyTrail = onOpenCandyTrail,
                                canOpenWebAnnotations = canOpenWebAnnotations,
                                onWebAnnotations = onWebAnnotations,
                                canOpenConstellations = canOpenConstellations,
                                onOpenConstellations = onOpenConstellations,
                                onOpenRssFeeds = onOpenRssFeeds,
                                workflowActions = workflowActions,
                                onWorkflow = onWorkflow,
                                onManageWorkflows = onManageWorkflows,
                                onAddSiteCapsule = onAddSiteCapsule,
                                onCreateSiteWidget = onCreateSiteWidget,
                                onSummarize = onSummarizeWithAssistant,
                                onSnooze = onSnooze,
                                onSnoozedTabs = onSnoozedTabs,
                                canDockAddressBar = canDock,
                                onDockAddressBar = onDock,
                                onParkAddressBarRight = onParkRight,
                                onOpenFeeds = onOpenFeeds,
                                onOpenLibrary = onOpenLibrary,
                                onDiscoverFeeds = onDiscoverFeeds,
                                unreadFeedCount = unreadFeedCount,
                                canDiscoverFeeds = canDiscoverFeeds,
                                onFavorites = onFavorites,
                                onDownloads = onDownloads,
                                onHistory = onHistory,
                                firefoxExtensionActions = firefoxExtensionActions,
                                menuLayout = menuLayout,
                                onFirefoxExtensionAction = onFirefoxExtensionAction,
                                onSettings = onSettings,
                                onOpenMenuSettings = onOpenMenuSettings,
                                bottomSheetAnchorBounds = addressBarBounds,
                                onBottomSheetVisibleChange = onMenuSheetVisibleChange,
                                bottomSheetAddressBar = { commit ->
                                    val snapshot = presentedSheetAddress
                                    BrowserMenuSheetAddressBar(
                                        displayText = snapshot.displayText,
                                        actionLayout = snapshot.actionLayout,
                                        actionState = snapshot.actionState,
                                        actionCallbacks = actionCallbacks,
                                        customSlots = workflowActions.addressSlots,
                                        reservedSlots = dynamicSlotCount,
                                        onCustomAction = onWorkflow,
                                        commit = commit,
                                        onAddress = onAddress,
                                        onDismissRequest = { onMenuExpandedChange(false) },
                                        connectionContent = {
                                            PermissionRadarBadge(
                                                siteAvailable = snapshot.siteAvailable,
                                                activityVisible = snapshot.activityVisible,
                                                connectionKind = snapshot.connectionKind,
                                                blockedCount = snapshot.blockedCount,
                                                onClick = { commit(onPrivacyXRay) },
                                                tabId = snapshot.tabId,
                                            )
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = segmentedEditorActive,
                enter = fadeIn(tween(motionScheme.addressBarActionFadeInMillis)) +
                    expandHorizontally(tween(motionScheme.addressBarActionExpandMillis)),
                exit = fadeOut(tween(motionScheme.addressBarActionFadeOutMillis)) +
                    shrinkHorizontally(tween(motionScheme.addressBarActionExpandMillis)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(SegmentedAddressBarGeometry.SEGMENT_GAP))
                    Box(
                        modifier = Modifier
                            .size(SegmentedAddressBarGeometry.ACTION_SIZE)
                            .testTag(AddressBarTestTags.SegmentedSecondary),
                        contentAlignment = Alignment.Center,
                    ) {
                        IconButton(onClick = onDismissEditor) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(
                                    R.string.cd_close_address_input,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AddressAiModeToggle(
    selected: Boolean,
    onSelectedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motionScheme = LocalCandyMotionScheme.current
    val accentColor = LocalCandyChromeAccentColor.current.let { color ->
        if (color == Color.Unspecified) MaterialTheme.colorScheme.primary else color
    }
    val onAccentColor = LocalCandyChromeOnAccentColor.current.let { color ->
        if (color == Color.Unspecified) MaterialTheme.colorScheme.onPrimary else color
    }
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            accentColor
        } else {
            Color.Transparent
        },
        animationSpec = tween(motionScheme.addressBarToggleColorMillis),
        label = "Address AI mode container color",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            onAccentColor
        } else {
            LocalContentColor.current.copy(alpha = 0.78f)
        },
        animationSpec = tween(motionScheme.addressBarToggleColorMillis),
        label = "Address AI mode content color",
    )
    IconToggleButton(
        checked = selected,
        onCheckedChange = onSelectedChange,
        modifier = modifier
            .size(48.dp)
            .shadow(
                elevation = if (selected) 6.dp else 0.dp,
                shape = CircleShape,
            )
            .background(containerColor, CircleShape)
            .testTag(AddressBarTestTags.AiModeToggle),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_symbol_auto_awesome),
            contentDescription = stringResource(
                if (selected) {
                    R.string.cd_disable_google_ai_mode
                } else {
                    R.string.cd_enable_google_ai_mode
                },
            ),
            tint = contentColor,
        )
    }
}

@Composable
internal fun AddressBarTabCounterButton(
    tabCount: Int,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    isPrivate: Boolean = false,
) {
    val privateLabel = if (isPrivate) stringResource(R.string.incognito) else null
    val description = pluralStringResource(
        R.plurals.cd_open_tab_overview_count,
        tabCount,
        tabCount,
    )
    AddressBarTabShortcutButton(
        onClick = onClick,
        onLongPress = onLongPress,
        description = description,
        modifier = Modifier.testTag(AddressBarTestTags.TabButton).semantics {
            if (privateLabel != null) stateDescription = privateLabel
        },
    ) {
        AddressBarTabCounterGlyph(
            tabCount = tabCount,
            modifier = if (isPrivate) Modifier.offset(y = (-5).dp) else Modifier,
        )
        if (isPrivate) {
            Icon(
                painterResource(R.drawable.ic_incognito_filled),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .offset(x = 5.dp, y = 12.dp)
                    .size(15.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .testTag(AddressBarTestTags.PrivateTabBadge)
                    .padding(1.dp),
            )
        }
    }
}

internal object AddressBarTestTags {
    const val PrivateTabBadge = "address_bar_private_tab_badge"
    const val AiModeToggle = "address_bar_ai_mode_toggle"
    const val Editor = "address_bar_editor"
    const val PrimaryField = "address_bar_primary_field"
    const val IncognitoToggle = "address_bar_incognito_toggle"
    const val QrScanner = "address_bar_qr_scanner"
    const val SegmentedContainer = "address_bar_segmented_container"
    const val TabButton = "address_bar_tab_button"
    const val SegmentedPrimary = "address_bar_segmented_primary"
    const val SegmentedSecondary = "address_bar_segmented_secondary"
}

private fun Modifier.segmentedAddressBarBackground(
    enabled: Boolean,
    primaryAlpha: Float = 1f,
    color: Color,
    cornerRadius: Dp,
): Modifier = if (!enabled) {
    this
} else {
    drawBehind {
        val gap = SegmentedAddressBarGeometry.SEGMENT_GAP.toPx()
        val actionSize = size.height
        val mainWidth = (size.width - actionSize - gap).coerceAtLeast(0f)
        val radius = cornerRadius.toPx()
        val roundedCorner = CornerRadius(radius, radius)
        if (primaryAlpha > 0f) {
            drawRoundRect(
                color = color.copy(alpha = color.alpha * primaryAlpha.coerceIn(0f, 1f)),
                size = Size(mainWidth, size.height),
                cornerRadius = roundedCorner,
            )
        }
        drawRoundRect(
            color = color,
            topLeft = Offset(mainWidth + gap, 0f),
            size = Size(actionSize, actionSize),
            cornerRadius = roundedCorner,
        )
    }
}

private fun Modifier.blockExitingAddressEditor(blocked: Boolean): Modifier = if (!blocked) {
    this
} else {
    this
        .clearAndSetSemantics { }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
                down.consume()
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                    if (event.changes.none { it.pressed }) break
                }
            }
        }
}

@Composable
internal fun AddressEditorBackdrop(
    showStartContent: Boolean,
    modeProgress: Float,
    revealOriginInRoot: Offset,
    wallpaper: ProfileWallpaperRuntime?,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val blankTabColors = BlankTabColorRules.resolve(colors)
    val boundedProgress = BlankTabModeMorphRules.bounded(modeProgress)
    val regularIconAlpha = BlankTabModeMorphRules.regularIconAlpha(boundedProgress)
    val incognitoIconAlpha = BlankTabModeMorphRules.incognitoIconAlpha(boundedProgress)
    val backgroundModifier = if (showStartContent) {
        Modifier.blankTabModeBackground(
            progress = boundedProgress,
            revealOriginInRoot = revealOriginInRoot,
            regularCenterColor = blankTabColors.regularBackground,
            incognitoCenterColor = blankTabColors.incognitoBackground,
            edgeColor = colors.surface,
            wallpaper = wallpaper,
        )
    } else {
        Modifier.background(
            Brush.linearGradient(
                listOf(
                    colors.scrim.copy(alpha = 0.08f),
                    colors.scrim.copy(alpha = 0.08f),
                ),
            ),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(backgroundModifier)
            .clickable(onClick = onDismiss)
            .safeDrawingPadding(),
    ) {
        if (showStartContent) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag(AddressEditorTestTags.Hero)
                    .size(96.dp),
                shape = RoundedCornerShape(
                    BlankTabModeMorphRules.heroCornerRadiusDp(boundedProgress).dp,
                ),
                color = lerp(blankTabColors.regularHero, blankTabColors.incognitoHero, boundedProgress),
                shadowElevation = 14.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_launcher_foreground_art),
                        contentDescription = null,
                        modifier = Modifier
                            .size(68.dp)
                            .graphicsLayer {
                                alpha = regularIconAlpha
                                scaleX = BlankTabModeMorphRules.iconScale(regularIconAlpha)
                                scaleY = scaleX
                            },
                        tint = Color.Unspecified,
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_incognito_filled),
                        contentDescription = null,
                        modifier = Modifier
                            .size(48.dp)
                            .graphicsLayer {
                                alpha = incognitoIconAlpha
                                scaleX = BlankTabModeMorphRules.iconScale(incognitoIconAlpha)
                                scaleY = scaleX
                            },
                        tint = blankTabColors.incognitoContent,
                    )
                }
            }
        }
    }
}

internal object AddressEditorTestTags {
    const val Hero = "address_editor_hero"
}
