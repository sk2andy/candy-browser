@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
)

package dev.sk2andy.materialbrowser.ui

import dev.sk2andy.materialbrowser.shared.ui.TabOverviewHeroRules

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.feeds.FeedRepository
import dev.sk2andy.materialbrowser.ui.feeds.FeedsEntry
import dev.sk2andy.materialbrowser.ui.feeds.rememberFeedsEntryState
import dev.sk2andy.materialbrowser.ui.feeds.FeedsHost
import dev.sk2andy.materialbrowser.browser.AddressResolver
import dev.sk2andy.materialbrowser.browser.SearchEngine
import dev.sk2andy.materialbrowser.browser.SearxngRules
import dev.sk2andy.materialbrowser.browser.SearchShortcutRules
import dev.sk2andy.materialbrowser.browser.BLANK_URL
import dev.sk2andy.materialbrowser.browser.integration.linkrouting.LinkRoutingRules
import dev.sk2andy.materialbrowser.browser.integration.linkrouting.LinkRoutingReaderRequest
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.browser.BrowserProfile
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.FindInPageRules
import dev.sk2andy.materialbrowser.browser.FullscreenVideoRules
import dev.sk2andy.materialbrowser.browser.cast.CastUiState
import dev.sk2andy.materialbrowser.browser.CapsuleSaveResult
import dev.sk2andy.materialbrowser.browser.MAX_PROFILES
import dev.sk2andy.materialbrowser.browser.MAX_TABS
import dev.sk2andy.materialbrowser.browser.ProfileLockTrigger
import dev.sk2andy.materialbrowser.browser.ProfileProtection
import dev.sk2andy.materialbrowser.browser.ProfileProtectionRules
import dev.sk2andy.materialbrowser.browser.ProfileWallpaperEditorContract
import dev.sk2andy.materialbrowser.browser.ProfileWallpaperEditorRequest
import dev.sk2andy.materialbrowser.browser.ProfileWallpaperTarget
import dev.sk2andy.materialbrowser.browser.RootTabBackDecision
import dev.sk2andy.materialbrowser.browser.wallpaperFor
import dev.sk2andy.materialbrowser.browser.suggestions.SearchSuggestionClient
import dev.sk2andy.materialbrowser.browser.commands.AddressAiModeRules
import dev.sk2andy.materialbrowser.browser.commands.AddressSuggestionItem
import dev.sk2andy.materialbrowser.browser.commands.AddressSubmission
import dev.sk2andy.materialbrowser.browser.commands.AddressSubmissionRules
import dev.sk2andy.materialbrowser.browser.SiteDataTarget
import dev.sk2andy.materialbrowser.browser.commands.AndroidCommandCatalog
import dev.sk2andy.materialbrowser.browser.commands.BrowserCommand
import dev.sk2andy.materialbrowser.browser.commands.BrowserCommandRegistry
import dev.sk2andy.materialbrowser.browser.commands.BrowserCommandKind
import dev.sk2andy.materialbrowser.browser.commands.CommandActions
import dev.sk2andy.materialbrowser.browser.commands.CommandConfirmation
import dev.sk2andy.materialbrowser.browser.commands.CommandDispatchOutcome
import dev.sk2andy.materialbrowser.browser.commands.CommandDispatcher
import dev.sk2andy.materialbrowser.browser.commands.CommandMatcher
import dev.sk2andy.materialbrowser.browser.commands.CommandSuggestion
import dev.sk2andy.materialbrowser.capsule.SiteCapsule
import dev.sk2andy.materialbrowser.capsule.CapsuleIconMode
import dev.sk2andy.materialbrowser.capsule.SiteCapsuleDraft
import dev.sk2andy.materialbrowser.capsule.SiteCapsuleEditorContract
import dev.sk2andy.materialbrowser.capsule.SiteCapsuleEditorRequest
import dev.sk2andy.materialbrowser.data.AddressSuggestion
import dev.sk2andy.materialbrowser.data.FavoriteMutation
import dev.sk2andy.materialbrowser.reader.ReaderExtractionResult
import dev.sk2andy.materialbrowser.reader.ReaderExtractionFailure
import dev.sk2andy.materialbrowser.reader.ReaderLibraryRepository
import dev.sk2andy.materialbrowser.reader.ReaderStudioSession
import dev.sk2andy.materialbrowser.reader.ReaderStudioSessionRules
import dev.sk2andy.materialbrowser.reader.ReaderSnapshot
import dev.sk2andy.materialbrowser.reader.rss.RssInboxRepository
import dev.sk2andy.materialbrowser.reader.rss.RssReaderLoadAction
import dev.sk2andy.materialbrowser.reader.rss.RssReaderLoadRules
import dev.sk2andy.materialbrowser.reader.rss.RssReaderLaunchRequest
import dev.sk2andy.materialbrowser.shared.browser.AddressBarLongPressAction
import eightbitlab.com.blurview.BlurTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

private enum class BrowserBackTarget {
    ReaderStudio,
    FeedsReturn,
    FilterStudio,
    SnoozedTabs,
    SettingsSubpage,
    Settings,
    AddressEditor,
    FindInPage,
    CandyTrail,
    TabOverview,
    WebContentFullscreen,
    WebHistory,
    ExternalApp,
    RootTab,
    System,
}

private data class OverviewGesture(
    val tabId: String,
    val previewAtStart: Bitmap?,
)

private data class PendingLinkSnooze(
    val url: String,
    val title: String?,
    val sourceTabId: String,
) {
    fun displayTab(): BrowserTab = BrowserTab(
        id = "link-peek-snooze:$sourceTabId:${url.hashCode()}",
        lastAccessedAt = 0L,
        title = title.orEmpty(),
        url = url,
    )
}

private data class PendingProfileConfiguration(
    val profileId: String,
    val remainingWallpaperTargets: List<ProfileWallpaperTarget>,
    val protection: ProfileProtection?,
    val activeWallpaperTarget: ProfileWallpaperTarget? = null,
)

private val PendingProfileConfigurationSaver =
    Saver<PendingProfileConfiguration?, List<String>>(
        save = { pending ->
            pending?.let {
                listOf(
                    it.profileId,
                    it.remainingWallpaperTargets.joinToString(",") { target ->
                        target.wireValue
                    },
                    it.protection?.lockTrigger?.wireValue.orEmpty(),
                    it.protection?.cooldownMinutes?.toString().orEmpty(),
                    it.activeWallpaperTarget?.wireValue.orEmpty(),
                )
            }
        },
        restore = { saved ->
            val protection = ProfileLockTrigger.fromWireValue(saved.getOrNull(2))?.let { trigger ->
                ProfileProtectionRules.normalize(
                    ProfileProtection(
                        lockTrigger = trigger,
                        cooldownMinutes = saved.getOrNull(3)?.toIntOrNull()
                            ?: ProfileProtectionRules.DEFAULT_COOLDOWN_MINUTES,
                    ),
                )
            }
            PendingProfileConfiguration(
                profileId = saved.first(),
                remainingWallpaperTargets = saved.getOrNull(1)
                    .orEmpty()
                    .split(',')
                    .mapNotNull(ProfileWallpaperTarget::fromWireValue),
                protection = protection,
                activeWallpaperTarget = ProfileWallpaperTarget.fromWireValue(saved.getOrNull(4)),
            )
        },
    )

@Composable
internal fun BrowserScreen(
    controller: BrowserController,
    fullscreenVideoGestureState: FullscreenVideoGestureState? = null,
    castUiState: CastUiState = CastUiState(),
    onToggleCastPlayback: () -> Unit = {},
    onSeekCast: (Long) -> Unit = {},
    onCastVolumeChange: (Float) -> Unit = {},
    onDisconnectCast: () -> Unit = {},
    webViewVideoOnlyPresentation: Boolean = false,
    videoOnlyPresentation: Boolean = webViewVideoOnlyPresentation,
    incomingBrowserNavigationRequestId: Int = 0,
    rssReaderLaunchRequest: RssReaderLaunchRequest? = null,
    onRssReaderLaunchConsumed: (Int) -> Unit = {},
    externalLaunchTabId: String? = null,
    onReturnToExternalApp: () -> Unit = {},
    onExternalPreviewCommitted: (String) -> Unit = {},
    onTabOverviewPortraitLockChanged: (Boolean) -> Unit = {},
    onOpenFavorites: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenRssFeeds: (String, Boolean) -> Unit = { _, _ -> },
    onImportUserScript: () -> Unit = {},
    onImportFavoriteBookmarks: () -> Unit = {},
    onExportAppData: () -> Unit = {},
    onExportAppLogs: () -> Unit = {},
    onClearAppLogs: () -> Unit = {},
    onExportGeckoLogs: () -> Unit = {},
    onClearGeckoLogs: () -> Unit = {},
    onImportAppData: () -> Unit = {},
    onShowGestureOnboarding: () -> Unit = {},
    onShowReleaseNotes: () -> Unit = {},
    onManageFirefoxExtensions: (() -> Unit)? = null,
    openAddressEditorOnLaunch: Boolean = false,
    launcherAddressEditorRequestId: Int = 0,
    hardwareTabChangeRequestId: Int = 0,
    openFeedsRequestId: Int = 0,
    openFeedQueue: Boolean = false,
    openFeedCatalog: Boolean = false,
    openFeedArticleId: String? = null,
) {
    val activeProfileLocked = controller.isActiveProfileLocked
    LaunchedEffect(controller, activeProfileLocked) {
        if (activeProfileLocked) controller.publishStatusBarScrollPageContext(visible = false)
    }
    LaunchedEffect(controller.selectedTab, controller.isActiveProfileLocked) {
        controller.inlineTranslation.validate()
    }
    if (activeProfileLocked) return
    WebAnnotationDialogs(controller.webAnnotations, onOpenLink = controller::openWebAnnotationLink)
    InlineTranslationDialog(
        coordinator = controller.inlineTranslation,
        providerName = controller.pageTranslationProvider.displayName,
    )
    val hideBrowserChrome = FullscreenVideoRules.hidesBrowserChrome(
        isWebContentFullscreen = controller.isSelectedWebContentFullscreen,
        placement = controller.fullscreenVideoPlacement(videoOnlyPresentation),
        videoOnlyPresentation = videoOnlyPresentation,
    )
    val currentTabOverviewPortraitLockChanged by rememberUpdatedState(
        onTabOverviewPortraitLockChanged,
    )
    controller.activeSiteCapsule?.let { capsule ->
        LaunchedEffect(capsule.id) {
            currentTabOverviewPortraitLockChanged(false)
        }
        SiteCapsuleBrowserScreen(
            controller = controller,
            capsule = capsule,
            webViewVideoOnlyPresentation = webViewVideoOnlyPresentation,
            videoOnlyPresentation = hideBrowserChrome,
        )
        return
    }
    controller.externalLinkPreviewState?.let { state ->
        ExternalLinkPreviewScreen(
            controller = controller,
            state = state,
            onReturnToExternalApp = onReturnToExternalApp,
            onCommitted = onExternalPreviewCommitted,
            onTabOverviewPortraitLockChanged = currentTabOverviewPortraitLockChanged,
        )
        return
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var tabOverviewVisible by rememberSaveable { mutableStateOf(false) }
    var candyTrailTabId by rememberSaveable { mutableStateOf<String?>(null) }
    var candyTrailSourceBounds by remember { mutableStateOf<Rect?>(null) }
    var addressEditorVisible by remember { mutableStateOf(openAddressEditorOnLaunch) }
    val aiModeSelectedState = remember { mutableStateOf(false) }
    var settingsVisible by rememberSaveable { mutableStateOf(false) }
    var settingsDestination by rememberSaveable { mutableStateOf(SettingsDestination.Home) }
    var snoozedTabsVisible by rememberSaveable { mutableStateOf(false) }
    var snoozeTabId by remember { mutableStateOf<String?>(null) }
    var moveTabToProfileId by remember { mutableStateOf<String?>(null) }
    var pendingLinkSnooze by remember { mutableStateOf<PendingLinkSnooze?>(null) }
    var privacyXRayTabId by remember { mutableStateOf<String?>(null) }
    var permissionRadarTabId by remember { mutableStateOf<String?>(null) }
    var permissionRadarOrigin by remember { mutableStateOf<String?>(null) }
    var filterStudioVisible by rememberSaveable { mutableStateOf(false) }
    var filterStudioSelectedRuleId by rememberSaveable { mutableStateOf<String?>(null) }
    var readerStudioSession by remember { mutableStateOf<ReaderStudioSession?>(null) }
    var readerStudioResult by remember { mutableStateOf<ReaderExtractionResult?>(null) }
    var readerStudioRequestId by remember { mutableIntStateOf(0) }
    var readerStudioHomeVisible by rememberSaveable { mutableStateOf(false) }
    var readerStudioHomeGeneration by rememberSaveable { mutableIntStateOf(0) }
    var readerStudioHomeInitialTab by remember { mutableStateOf(ReaderStudioHomeTab.Library) }
    var readerStudioSnapshot by remember { mutableStateOf<ReaderSnapshot?>(null) }
    var pendingFeedReader by remember { mutableStateOf<LinkRoutingReaderRequest?>(null) }
    var readerStudioFeedEntry by remember { mutableStateOf<Pair<String, String>?>(null) }
    var readerStudioFeedSourceUrl by remember { mutableStateOf<String?>(null) }
    var clearDialogVisible by remember { mutableStateOf(false) }
    var pendingCapsuleDelete by remember { mutableStateOf<SiteCapsule?>(null) }
    val addressEditorState = remember(controller) {
        val initialAddress = controller.selectedTab.url
            .takeUnless { it == BLANK_URL }
            .orEmpty()
        AddressEditorState(
            initialValue = if (openAddressEditorOnLaunch) {
                TextFieldValue(
                    text = initialAddress,
                    selection = TextRange(initialAddress.length, 0),
                )
            } else {
                TextFieldValue()
            },
            shortcuts = { controller.searchShortcuts },
        )
    }
    var addressValue by addressEditorState
    var addressFocusNonce by remember { mutableIntStateOf(0) }
    var addressEditorOpenGeneration by remember { mutableIntStateOf(0) }
    var pendingCommand by remember { mutableStateOf<CommandSuggestion?>(null) }
    val overviewGestureProgress = remember { mutableFloatStateOf(0f) }
    val overviewPageLift = remember { mutableFloatStateOf(0f) }
    val overviewSwipeDismiss = remember { TabOverviewSwipeDismissState() }
    var overviewGesture by remember { mutableStateOf<OverviewGesture?>(null) }
    var overviewSwipeDismissTabId by remember { mutableStateOf<String?>(null) }
    var overviewEntryHeroStarted by remember { mutableStateOf(false) }
    val overviewMorphProgress = remember { mutableFloatStateOf(0f) }
    var overviewGestureSettleJob by remember { mutableStateOf<Job?>(null) }
    var overviewMorphJob by remember { mutableStateOf<Job?>(null) }
    var overviewEntryHeroCompleted by remember { mutableStateOf(false) }
    var overviewExitHeroVisible by remember { mutableStateOf(false) }
    val overviewGestureScope = rememberCoroutineScope()
    var favoriteFeedbackId by remember { mutableIntStateOf(0) }
    var favoriteFeedbackEvent by remember { mutableStateOf<FavoriteFeedbackEvent?>(null) }
    var feedbackSnackbarJob by remember { mutableStateOf<Job?>(null) }
    val feedbackSnackbarHostState = remember { SnackbarHostState() }
    var activeCommandExecutionId by remember { mutableStateOf<String?>(null) }
    var commandFeedback by remember { mutableStateOf<AddressCommandFeedback?>(null) }
    val browserDragOffset = remember { mutableFloatStateOf(0f) }
    var browserWidthPx by remember { mutableFloatStateOf(1f) }
    var browserHeightPx by remember { mutableFloatStateOf(1f) }
    var browserRootBottomInWindowPx by remember { mutableIntStateOf(0) }
    val bottomBarTopPx = remember { mutableFloatStateOf(Float.NaN) }
    var addressNewTabButtonBounds by remember { mutableStateOf<Rect?>(null) }
    var keepLinkPeekAddressBarExpanded by remember { mutableStateOf(false) }
    var tabOverviewOpening by remember { mutableStateOf(false) }
    var tabHandoff by remember { mutableStateOf<TabHandoff?>(null) }
    var browserContentBlurTarget by remember { mutableStateOf<BlurTarget?>(null) }
    val liveFrameTabIdState = remember { mutableStateOf<String?>(null) }
    var liveFrameTabId by liveFrameTabIdState
    val reportLiveFrame = remember { { tabId: String -> liveFrameTabIdState.value = tabId } }
    val tabHandoffAlpha = rememberTabHandoffAlpha(tabHandoff)
    val settingsBackProgress = remember { Animatable(0f) }
    val candyTrailBackProgress = remember { Animatable(0f) }
    var settingsPredictiveBackCommitted by remember { mutableStateOf(false) }
    var candyTrailPredictiveBackCommitted by remember { mutableStateOf(false) }
    val backAnimationScope = rememberCoroutineScope()
    var settingsBackEdgeSign by remember { mutableIntStateOf(1) }
    var candyTrailBackEdgeSign by remember { mutableIntStateOf(1) }
    val overviewDestinationChromeVisible by remember {
        derivedStateOf {
            overviewEntryHeroCompleted &&
                AddressBarOverviewGestureRules.isDestinationButtonVisible(
                    overviewMorphProgress.floatValue,
                )
        }
    }
    val addressBarMorphInFront = AddressBarOverviewGestureRules.isMorphInFront(
        tabOverviewVisible = tabOverviewVisible,
        destinationChromeVisible = overviewDestinationChromeVisible,
        exitHeroVisible = overviewExitHeroVisible,
    )
    val selectedTab = controller.selectedTab
    var feedsEntry by rememberFeedsEntryState(
        controller.activeProfileId,
        selectedTab.id,
        selectedTab.isIncognito,
    )
    var feedsReturnEntry by rememberFeedsEntryState(
        controller.activeProfileId,
        selectedTab.id,
        selectedTab.isIncognito,
    )
    val feedsSavedState = rememberSaveableStateHolder()
    val feedsProgressScope = rememberCoroutineScope()
    val statusBarScrollPageVisible = !settingsVisible && !tabOverviewVisible &&
        !addressEditorVisible && !hideBrowserChrome && feedsEntry == null
    LaunchedEffect(
        controller,
        selectedTab.id,
        selectedTab.url,
        controller.isStatusBarScrollEnabled,
        controller.isSelectedStatusBarScrollEnabled,
        statusBarScrollPageVisible,
    ) {
        controller.publishStatusBarScrollPageContext(statusBarScrollPageVisible)
    }
    val activeLocalProfile = controller.localBrowserProfiles
        .firstOrNull { profile -> profile.id == controller.activeProfileId }
    val profileWallpaperRuntime = activeLocalProfile
        ?.newTabWallpaper
        ?.let { wallpaper ->
            controller.activeProfileWallpaperBitmap
                ?.takeIf { bitmap -> !bitmap.isRecycled }
                ?.asImageBitmap()
                ?.let { bitmap -> ProfileWallpaperRuntime(bitmap, wallpaper) }
        }
    val tabSwitcherWallpaperRuntime = activeLocalProfile
        ?.tabSwitcherWallpaper
        ?.let { wallpaper ->
            controller.activeProfileTabSwitcherWallpaperBitmap
                ?.takeIf { bitmap -> !bitmap.isRecycled }
                ?.asImageBitmap()
                ?.let { bitmap -> ProfileWallpaperRuntime(bitmap, wallpaper) }
        }
    val visibleProfiles = if (controller.profilesEnabled) {
        controller.localBrowserProfiles
    } else {
        controller.localBrowserProfiles.take(1)
    }
    val visibleProfileIds = visibleProfiles.mapTo(hashSetOf(), BrowserProfile::id)
    val visibleSnoozedTabs = controller.snoozedTabs.filter {
        it.tab.profileId in visibleProfileIds && it.tab.profileId !in controller.lockedProfileIds
    }
    LaunchedEffect(
        controller.contentActions.isLinkPeekVisible,
        controller.contentActions.linkPeekNewTabPulseNonce,
    ) {
        if (controller.contentActions.isLinkPeekVisible) {
            keepLinkPeekAddressBarExpanded = true
        } else if (keepLinkPeekAddressBarExpanded) {
            delay(620)
            keepLinkPeekAddressBarExpanded = false
        }
    }
    val linkPeekAddressBarExpanded = controller.contentActions.isLinkPeekVisible ||
        keepLinkPeekAddressBarExpanded
    val blankTabModeProgress = rememberBlankTabModeProgress(
        tabId = selectedTab.id,
        incognito = selectedTab.isIncognito,
    )
    var blankTabModeRevealOrigin by remember(selectedTab.id) {
        mutableStateOf(Offset.Unspecified)
    }
    val context = LocalContext.current
    val resources = remember(context, LocalConfiguration.current) { context.resources }
    val readerLibraryRepository = remember(context) { ReaderLibraryRepository.get(context) }
    val rssInboxRepository = remember(context) { RssInboxRepository.get(context) }
    val feedRepository = remember(controller.activeProfileId, selectedTab.isIncognito) {
        FeedRepository.get(context, controller.activeProfileId, selectedTab.isIncognito)
    }
    val feedState by feedRepository.state.collectAsState()
    LaunchedEffect(feedRepository) { feedRepository.load() }
    val accessibilityManager = remember(context) {
        context.getSystemService(AccessibilityManager::class.java)
    }
    val density = LocalDensity.current
    val rootView = LocalView.current
    val siteCapsuleEditorLauncher = rememberLauncherForActivityResult(
        contract = SiteCapsuleEditorContract(),
    ) { submission ->
        submission ?: return@rememberLauncherForActivityResult
        val existing = submission.existingId?.let { id ->
            controller.siteCapsules.firstOrNull { it.id == id }
        }
        if (submission.existingId != null && existing == null) {
            Toast.makeText(
                context,
                resources.getString(R.string.capsule_invalid_configuration),
                Toast.LENGTH_SHORT,
            ).show()
            return@rememberLauncherForActivityResult
        }
        var profileId = submission.selectedProfileId
        var ownsDedicated = existing?.ownsDedicatedProfile == true &&
            existing.profileId == profileId
        val previousProfileId = controller.activeProfileId
        if (existing == null && submission.createDedicatedProfile) {
            profileId = controller.createProfile(
                emoji = submission.dedicatedEmoji,
                isolationEnabled = submission.isolatedStorageRequested,
            ) ?: return@rememberLauncherForActivityResult
            ownsDedicated = true
        }
        val result = controller.upsertSiteCapsule(
            draft = SiteCapsuleDraft(
                id = existing?.id,
                name = submission.name,
                startUrl = submission.startUrl,
                profileId = profileId,
                ownsDedicatedProfile = ownsDedicated,
                isolatedStorageRequested = submission.isolatedStorageRequested,
                navigationMode = submission.navigationMode,
                chromeMode = submission.chromeMode,
                opensInOwnWindow = submission.opensInOwnWindow,
                iconMode = submission.iconMode,
                iconEmoji = submission.iconEmoji,
                iconColor = submission.iconColor,
            ),
            sourceFavicon = submission.sourceFavicon,
            customIcon = submission.customIcon,
        )
        if (controller.activeProfileId != previousProfileId) {
            controller.requestProfileSelection(previousProfileId) {}
        }
        val message = when (result) {
            CapsuleSaveResult.PinRequested -> R.string.capsule_pin_requested
            CapsuleSaveResult.PinningUnsupported -> R.string.capsule_pinning_unsupported
            CapsuleSaveResult.PinRequestFailed -> R.string.capsule_pin_failed
            CapsuleSaveResult.Updated -> R.string.capsule_updated
            CapsuleSaveResult.UpdateFailed -> R.string.capsule_update_failed
            CapsuleSaveResult.IconSaveFailed -> R.string.capsule_icon_save_failed
            CapsuleSaveResult.LimitReached -> R.string.capsule_limit_reached
            CapsuleSaveResult.Invalid -> R.string.capsule_invalid_configuration
        }
        Toast.makeText(context, resources.getString(message), Toast.LENGTH_SHORT).show()
        if (result == CapsuleSaveResult.PinRequested || result == CapsuleSaveResult.Updated) {
            rootView.performConfirmHaptic()
        }
    }
    var pendingProfileConfiguration by rememberSaveable(
        stateSaver = PendingProfileConfigurationSaver,
    ) {
        mutableStateOf<PendingProfileConfiguration?>(null)
    }
    val profileWallpaperEditorLauncher = rememberLauncherForActivityResult(
        contract = ProfileWallpaperEditorContract(),
    ) { submission ->
        val pending = pendingProfileConfiguration
        val activeTarget = pending?.activeWallpaperTarget
        val submissionMatches = submission == null ||
            pending != null &&
            activeTarget != null &&
            submission.profileId == pending.profileId &&
            submission.target == activeTarget
        if (!submissionMatches) {
            pendingProfileConfiguration = null
            controller.restoreActiveProfileWallpapersAfterEditing()
            Toast.makeText(
                context,
                R.string.profile_wallpaper_save_failed,
                Toast.LENGTH_LONG,
            ).show()
            return@rememberLauncherForActivityResult
        }
        if (submission != null) {
            controller.updateProfileWallpaper(
                submission.profileId,
                submission.target,
                submission.wallpaper,
            )
        }
        pendingProfileConfiguration = pending?.copy(activeWallpaperTarget = null)
    }
    LaunchedEffect(pendingProfileConfiguration) {
        val pending = pendingProfileConfiguration ?: return@LaunchedEffect
        if (pending.activeWallpaperTarget != null) return@LaunchedEffect
        val wallpaperTarget = pending.remainingWallpaperTargets.firstOrNull()
        if (wallpaperTarget != null) {
            val profile = controller.localBrowserProfiles
                .firstOrNull { profile -> profile.id == pending.profileId }
            if (profile == null) {
                pendingProfileConfiguration = null
                controller.restoreActiveProfileWallpapersAfterEditing()
                return@LaunchedEffect
            }
            pendingProfileConfiguration = pending.copy(
                remainingWallpaperTargets = pending.remainingWallpaperTargets.drop(1),
                activeWallpaperTarget = wallpaperTarget,
            )
            profileWallpaperEditorLauncher.launch(
                ProfileWallpaperEditorRequest(
                    profileId = profile.id,
                    target = wallpaperTarget,
                    wallpaper = profile.wallpaperFor(wallpaperTarget),
                ),
            )
            return@LaunchedEffect
        }
        pendingProfileConfiguration = null
        controller.restoreActiveProfileWallpapersAfterEditing()
        pending.protection?.let { protection ->
            controller.updateProfileProtection(pending.profileId, protection) { changed ->
                if (changed) {
                    rootView.performConfirmHaptic()
                } else {
                    Toast.makeText(
                        context,
                        R.string.profile_creation_protection_failed,
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }
    fun configureProfile(
        profileId: String,
        wallpaperTargets: List<ProfileWallpaperTarget>,
        protection: ProfileProtection? = null,
    ) {
        if (controller.localBrowserProfiles.none { it.id == profileId }) return
        if (pendingProfileConfiguration != null) return
        val orderedTargets = ProfileWallpaperTarget.entries.filter(wallpaperTargets::contains)
        if (orderedTargets.isEmpty() && protection == null) return
        if (orderedTargets.isNotEmpty()) {
            controller.releaseActiveProfileWallpaperForEditing(profileId)
        }
        pendingProfileConfiguration = PendingProfileConfiguration(
            profileId = profileId,
            remainingWallpaperTargets = orderedTargets,
            protection = protection,
        )
    }
    fun openProfileWallpaperEditor(profileId: String, wallpaperTarget: ProfileWallpaperTarget) {
        configureProfile(profileId, listOf(wallpaperTarget))
    }
    fun openSiteCapsuleEditor(existing: SiteCapsule?, sourceTab: BrowserTab?) {
        if (existing == null && sourceTab == null) return
        val sourceTitle = existing?.name ?: sourceTab?.title.orEmpty().ifBlank {
            sourceTab?.url?.let(AddressResolver::displayText).orEmpty()
        }
        val sourceUrl = existing?.startUrl ?: sourceTab?.url.orEmpty()
        val storedSourceIcon = existing?.let { capsule ->
            controller.siteCapsuleSourceIcon(capsule.id)
        }
        val storedCustomIcon = existing?.let { capsule ->
            controller.siteCapsuleCustomIcon(capsule.id)
        }
        val legacyRenderedIcon = existing
            ?.takeIf { capsule ->
                capsule.iconMode == CapsuleIconMode.Favicon && storedSourceIcon == null
            }
            ?.let { capsule -> controller.siteCapsuleRenderedIcon(capsule.id) }
        siteCapsuleEditorLauncher.launch(
            SiteCapsuleEditorRequest(
                existing = existing,
                sourceTabId = sourceTab?.id,
                sourceTitle = sourceTitle,
                sourceUrl = sourceUrl,
                profiles = visibleProfiles.filterNot { profile ->
                    profile.id in controller.lockedProfileIds
                },
                activeProfileId = controller.activeProfileId.takeIf { id ->
                    visibleProfiles.any { it.id == id }
                } ?: visibleProfiles.first().id,
                profileIsolationSupported = controller.isProfileIsolationSupported,
                pinningSupported = controller.isCapsulePinningSupported,
                canCreate = controller.canCreateSiteCapsule,
                canCreateDedicatedProfile = controller.profilesEnabled &&
                    controller.localBrowserProfiles.size < MAX_PROFILES &&
                    controller.tabs.size < MAX_TABS,
                previewIcon = storedSourceIcon
                    ?: legacyRenderedIcon
                    ?: sourceTab?.let { controller.favicons[it.id] },
                previewIconIsRendered = legacyRenderedIcon != null,
                customIcon = storedCustomIcon,
            ),
        )
        rootView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val addressTabImeHandoff = rememberBrowserImeHandoff()
    val favoriteAddedMessage = stringResource(R.string.favorite_added_confirmation)
    val favoriteRemovedMessage = stringResource(R.string.favorite_removed_confirmation)
    val snoozeConfirmationMessage = stringResource(R.string.snooze_confirmation)
    val undoLabel = stringResource(R.string.action_undo)
    val showFavoriteMutation: (FavoriteMutation) -> Unit = { mutation ->
        rootView.performConfirmHaptic()
        favoriteFeedbackId++
        favoriteFeedbackEvent = FavoriteFeedbackEvent(
            id = favoriteFeedbackId,
            added = mutation.added,
        )
        feedbackSnackbarJob?.cancel()
        feedbackSnackbarJob = backAnimationScope.launch {
            val result = feedbackSnackbarHostState.showSnackbar(
                message = if (mutation.added) {
                    favoriteAddedMessage
                } else {
                    favoriteRemovedMessage
                },
                actionLabel = undoLabel,
                withDismissAction = true,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                controller.undoFavorite(mutation)
            }
        }
    }
    val toggleFavoriteWithFeedback: (String) -> Unit = { tabId ->
        controller.toggleFavorite(tabId)?.let(showFavoriteMutation)
    }
    BrowserOfferSnackbarEffects(controller, feedbackSnackbarHostState)
    ClosedTabUndoSnackbarEffect(controller, feedbackSnackbarHostState)
    ExternalAppFeedbackSnackbarEffect(controller, feedbackSnackbarHostState)
    DownloadCompletionSnackbarEffect(feedbackSnackbarHostState)
    val overviewSwipeTravelPx = with(density) { TabOverviewSwipeMotion.FULL_TRAVEL_DP.dp.toPx() }
    DisposableEffect(rootView) {
        onDispose { overviewSwipeDismiss.stop(rootView) }
    }
    val tabSwitchGapPx = with(density) { 8.dp.toPx() }
    val tabSwitchTravelPx = browserWidthPx + tabSwitchGapPx
    val settleOverviewGesture: () -> Unit = {
        overviewSwipeDismiss.stop(rootView)
        overviewSwipeDismiss.rawDistance = 0f
        overviewGestureSettleJob?.cancel()
        overviewGestureSettleJob = overviewGestureScope.launch {
            val initialChrome = overviewGestureProgress.floatValue
            val initialPage = overviewPageLift.floatValue
            val settleProgress = Animatable(1f)
            settleProgress.updateBounds(lowerBound = 0f, upperBound = 1f)
            settleProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 620f),
            ) {
                overviewGestureProgress.floatValue = initialChrome * value
                overviewPageLift.floatValue = initialPage * value
            }
            overviewGesture = null
        }
    }
    val openTabOverview = {
        if (!tabOverviewVisible && !tabOverviewOpening) {
            overviewGestureSettleJob?.cancel()
            overviewSwipeDismiss.stop(rootView)
            overviewSwipeDismissTabId = overviewGesture?.tabId?.takeIf {
                it == controller.selectedTabId &&
                    overviewSwipeDismiss.shouldDismiss(overviewSwipeTravelPx, controller.dismissResistancePercent)
            }
            overviewMorphJob?.cancel()
            overviewMorphProgress.floatValue = 0f
            overviewEntryHeroStarted = false
            overviewEntryHeroCompleted = false
            overviewExitHeroVisible = false
            tabOverviewOpening = true
            controller.loadActiveProfileTabSwitcherWallpaper wallpaperReady@{
                if (!tabOverviewOpening) return@wallpaperReady
                controller.prepareTabOverview prepared@{
                    if (!tabOverviewOpening) return@prepared
                    tabOverviewOpening = false
                    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        tabOverviewVisible = true
                    } else {
                        overviewGestureProgress.floatValue = 0f
                        overviewPageLift.floatValue = 0f
                        overviewSwipeDismiss.reset(rootView)
                        overviewGesture = null
                        overviewSwipeDismissTabId = null
                        controller.releaseActiveProfileTabSwitcherWallpaper()
                    }
                }
            }
        }
    }
    val closeTabOverview = {
        overviewSwipeDismiss.reset(rootView)
        overviewGesture = null
        overviewSwipeDismissTabId = null
        overviewGestureSettleJob?.cancel()
        overviewMorphJob?.cancel()
        overviewGestureProgress.floatValue = 0f
        overviewPageLift.floatValue = 0f
        overviewMorphProgress.floatValue = 0f
        overviewEntryHeroStarted = false
        overviewEntryHeroCompleted = false
        overviewExitHeroVisible = false
        tabOverviewOpening = false
        tabOverviewVisible = false
        controller.releaseActiveProfileTabSwitcherWallpaper()
    }
    LaunchedEffect(incomingBrowserNavigationRequestId) {
        if (incomingBrowserNavigationRequestId != 0) {
            closeTabOverview()
            settingsVisible = false
            addressEditorOpenGeneration++
            addressEditorVisible = false
            activeCommandExecutionId = null
            pendingCommand = null
            commandFeedback = null
            feedsEntry = null
            feedsReturnEntry = null
            readerStudioSession = null
            readerStudioHomeVisible = false
            pendingFeedReader = null
            readerStudioFeedEntry = null
            readerStudioFeedSourceUrl = null
            readerStudioSnapshot = null
            readerStudioRequestId++
            candyTrailTabId = null
            candyTrailSourceBounds = null
            privacyXRayTabId = null
            permissionRadarTabId = null
            permissionRadarOrigin = null
            snoozedTabsVisible = false
            filterStudioVisible = false
        }
    }
    val openAddressEditor: () -> Unit = {
        if (activeCommandExecutionId == null) {
            controller.closeFindInPage()
            val openGeneration = ++addressEditorOpenGeneration
            val requestedTabId = controller.selectedTabId
            controller.refreshSelectedTabPreview {
                if (
                    openGeneration != addressEditorOpenGeneration ||
                    requestedTabId != controller.selectedTabId
                ) {
                    return@refreshSelectedTabPreview
                }
                val initialAddress = controller.selectedTab.url
                    .takeUnless { it == BLANK_URL }
                    .orEmpty()
                addressValue = TextFieldValue(
                    text = initialAddress,
                    selection = TextRange(initialAddress.length, 0),
                )
                addressEditorVisible = true
                addressFocusNonce++
            }
        }
    }
    LaunchedEffect(launcherAddressEditorRequestId) {
        if (launcherAddressEditorRequestId > 0) {
            closeTabOverview()
            settingsVisible = false
            openAddressEditor()
        }
    }
    LaunchedEffect(hardwareTabChangeRequestId) {
        if (hardwareTabChangeRequestId > 0) {
            closeTabOverview()
            settingsVisible = false
            addressEditorOpenGeneration++
            addressEditorVisible = false
            pendingCommand = null
            commandFeedback = null
        }
    }
    fun createTabAndConfirm(isIncognito: Boolean, emitHaptic: Boolean): Boolean {
        val previousTabId = controller.selectedTabId
        val createdTabId = controller.createUserTab(isIncognito = isIncognito)
        if (createdTabId == previousTabId) return false
        if (emitHaptic) rootView.performConfirmHaptic()
        return true
    }
    fun updateAddressEditorForNewTab() {
        addressValue = TextFieldValue()
        addressEditorVisible = controller.shouldFocusAddressOnNewTab()
    }
    fun openNewTabAndEdit(isIncognito: Boolean = false) {
        val openGeneration = ++addressEditorOpenGeneration
        val requestedTabId = controller.selectedTabId
        val createAndEdit = {
            if (
                openGeneration == addressEditorOpenGeneration &&
                requestedTabId == controller.selectedTabId &&
                createTabAndConfirm(isIncognito = isIncognito, emitHaptic = true)
            ) {
                updateAddressEditorForNewTab()
                if (addressEditorVisible) addressFocusNonce++
            }
        }
        if (addressEditorVisible || tabOverviewVisible) {
            createAndEdit()
        } else {
            controller.refreshSelectedTabPreview(createAndEdit)
        }
    }
    fun dismissReaderStudioArticle() {
        readerStudioSession = null
        pendingFeedReader = null
        readerStudioSnapshot = null
        readerStudioFeedEntry = null
        readerStudioFeedSourceUrl = null
        readerStudioRequestId++
    }
    fun openFeedCollection(entry: FeedsEntry) {
        dismissReaderStudioArticle()
        readerStudioHomeVisible = false
        feedsReturnEntry = null
        feedsEntry = entry
    }
    fun openReaderHomeCollection(entry: FeedsEntry) {
        closeTabOverview()
        feedsReturnEntry = null
        feedsEntry = entry
    }
    fun openReaderStudio(fromFeed: Boolean = false) {
        if (!fromFeed) {
            pendingFeedReader = null
            readerStudioFeedEntry = null
            readerStudioFeedSourceUrl = null
        }
        readerStudioSnapshot = null
        readerStudioResult = null
        val requestId = ++readerStudioRequestId
        readerStudioSession = ReaderStudioSession(
            tabId = selectedTab.id,
            sourceProfileId = selectedTab.profileId,
            sourceUrl = selectedTab.url,
            isPrivate = selectedTab.isIncognito,
            requestId = requestId,
        )
        controller.extractSelectedPageForReader { result ->
            if (ReaderStudioSessionRules.acceptsResult(readerStudioSession, requestId)) {
                readerStudioResult = result
            }
        }
    }
    fun openFeedInReader(url: String, entry: Pair<String, String>? = null) {
        if (!controller.incomingLinkRouter.openInReader(url)) {
            Toast.makeText(context, R.string.reader_extraction_failed_title, Toast.LENGTH_SHORT).show()
            return
        }
        val request = controller.incomingLinkRouter.readerRequest ?: return
        controller.incomingLinkRouter.clearReaderRequest()
        pendingFeedReader = request
        readerStudioFeedEntry = entry
        readerStudioFeedSourceUrl = url
        readerStudioSnapshot = null
        readerStudioResult = null
        readerStudioSession = ReaderStudioSession(
            tabId = request.tabId,
            sourceUrl = request.sourceUrl,
            isPrivate = false,
            sourceProfileId = controller.selectedTab.profileId,
            requestId = ++readerStudioRequestId,
        )
    }
    LaunchedEffect(openFeedsRequestId) {
        if (openFeedsRequestId > 0 && !selectedTab.isIncognito) {
            closeTabOverview()
            openFeedCollection(
                FeedsEntry(
                    queueRequestId = openFeedsRequestId.takeIf { openFeedQueue } ?: 0,
                    openCatalog = openFeedCatalog,
                    articleId = openFeedArticleId,
                ),
            )
        }
    }
    LaunchedEffect(rssReaderLaunchRequest?.id) {
        val request = rssReaderLaunchRequest ?: return@LaunchedEffect
        onRssReaderLaunchConsumed(request.id)
        feedsEntry = null
        feedsReturnEntry = null
        if (request.articleUrl == null && controller.selectedTab.isIncognito) {
            controller.createTab(initialUrl = BLANK_URL, isIncognito = false)
            if (controller.selectedTab.isIncognito) return@LaunchedEffect
        }
        readerStudioHomeGeneration++
        readerStudioHomeInitialTab = ReaderStudioHomeTab.Feeds
        readerStudioHomeVisible = true
        request.articleUrl?.let { openFeedInReader(it) }
    }
    fun performAddressBarLongPress(action: AddressBarLongPressAction) {
        when (action) {
            AddressBarLongPressAction.OpenReader -> openReaderStudio()
            AddressBarLongPressAction.SaveReaderOffline -> {
                controller.saveSelectedPageToReader { result ->
                    Toast.makeText(
                        context,
                        result.readerActionMessageRes(),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            AddressBarLongPressAction.FindInPage -> controller.openFindInPage()
            AddressBarLongPressAction.TranslatePage -> controller.translateSelectedPage()
            AddressBarLongPressAction.ToggleDesktopView ->
                controller.setSelectedDesktopView(!controller.isSelectedDesktopView)
            AddressBarLongPressAction.CopyUrl -> controller.copyLink(selectedTab.url)
            AddressBarLongPressAction.ShareUrl -> controller.shareSelectedPage()
            AddressBarLongPressAction.Print -> controller.printSelectedPage()
            AddressBarLongPressAction.SendToAssistant ->
                controller.summarizeSelectedPageWithAssistant()
            AddressBarLongPressAction.ToggleFavorite ->
                toggleFavoriteWithFeedback(selectedTab.id)
            AddressBarLongPressAction.TogglePinned -> {
                if (controller.setTabPinned(selectedTab.id, !selectedTab.isPinned)) {
                    rootView.performConfirmHaptic()
                }
            }
            AddressBarLongPressAction.Reload -> controller.reload()
            AddressBarLongPressAction.GoBack -> controller.goBack()
            AddressBarLongPressAction.DuplicateTab -> controller.duplicateSelectedTab()
            AddressBarLongPressAction.SnoozeTab -> snoozeTabId = selectedTab.id
            AddressBarLongPressAction.MoveToProfile -> moveTabToProfileId = selectedTab.id
            AddressBarLongPressAction.NewTab -> openNewTabAndEdit()
            AddressBarLongPressAction.NewPrivateTab -> openNewTabAndEdit(isIncognito = true)
            AddressBarLongPressAction.OpenHistory -> onOpenHistory()
            AddressBarLongPressAction.ParkAddressBar -> controller.parkAddressBarOnRight()
            AddressBarLongPressAction.OpenCandyTrail -> {
                candyTrailSourceBounds = null
                candyTrailTabId = selectedTab.id
                rootView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            AddressBarLongPressAction.CreateSiteCapsule ->
                openSiteCapsuleEditor(existing = null, sourceTab = selectedTab)
        }
    }
    val activeSearchShortcut = SearchShortcutRules.match(addressValue.text, controller.searchShortcuts)
    var selectedSearchEngineOverride by remember(
        addressEditorVisible, selectedTab.id, selectedTab.profileId, selectedTab.isIncognito,
        controller.isSearchEnginePickerVisible,
    ) { mutableStateOf<SearchEngine?>(null) }
    val searchEngineOverride = selectedSearchEngineOverride.takeIf {
        controller.isSearchEnginePickerVisible && activeSearchShortcut == null
    }
    val currentSearchEngine = searchEngineOverride ?: controller.searchEngine
    val searchSuggestionClient = remember(selectedTab.profileId, selectedTab.isIncognito) {
        SearchSuggestionClient()
    }
    val suggestionItems = if (addressEditorVisible) {
        key(selectedTab.id, selectedTab.profileId, selectedTab.isIncognito, activeSearchShortcut?.shortcut) {
            rememberAddressSuggestionItems(controller, addressValue.text, activeSearchShortcut, searchSuggestionClient)
        }
    } else {
        emptyList()
    }
    var highlightedSuggestionId by remember(addressValue.text, addressEditorVisible, selectedTab.id) {
        mutableStateOf<String?>(null)
    }
    val highlightedSuggestionIndex = suggestionItems.indexOfFirst { it.stableId == highlightedSuggestionId }
    val domainCompletion = if (
        addressEditorVisible &&
        activeSearchShortcut == null &&
        addressValue.selection.start == addressValue.selection.end &&
        addressValue.selection.end == addressValue.text.length
    ) {
        rememberHistoryDomainCompletion(controller, addressValue.text)
    } else {
        null
    }
    val showAiModeToggle = addressEditorVisible && activeSearchShortcut == null && AddressAiModeRules.isToggleVisible(
        input = addressValue.text,
        searchEngine = currentSearchEngine,
        settingEnabled = controller.isAiModeToggleVisible,
        allowGeckoInternalPages = controller.usesGeckoEngine,
    )
    LaunchedEffect(addressEditorVisible, selectedTab.id, showAiModeToggle) {
        if (!addressEditorVisible || !showAiModeToggle) {
            aiModeSelectedState.value = false
        }
    }
    val commandActions = object : CommandActions {
        override fun clearCacheAndReload(onComplete: (Boolean) -> Unit): Boolean =
            controller.clearCacheAndReload(onComplete)
        override fun clearCookiesAndReload(onComplete: (Boolean) -> Unit): Boolean =
            controller.clearCookiesAndReload(onComplete)
        override fun clearSiteDataAndReload(
            target: SiteDataTarget,
            onComplete: (Boolean) -> Unit,
        ): Boolean = controller.clearSiteDataAndReload(target, onComplete)
        override fun reload(): Boolean {
            if (controller.selectedTab.url == BLANK_URL || controller.selectedTab.isLoading) return false
            controller.reload()
            return true
        }
        override fun stopLoading(): Boolean {
            if (!controller.selectedTab.isLoading) return false
            controller.stopLoading()
            return true
        }
        override fun setSelectedTabPinned(isPinned: Boolean): Boolean =
            controller.setTabPinned(controller.selectedTabId, isPinned)
        override fun closeDuplicateTabs(confirmedTabIds: List<String>): Int =
            controller.closeDuplicateTabs(confirmedTabIds)
        override fun moveSelectedTabToProfile(profileId: String): Boolean =
            controller.moveTabToProfile(controller.selectedTabId, profileId)
        override fun switchProfile(
            profileId: String,
            onComplete: (Boolean) -> Unit,
        ): Boolean = controller.requestProfileSelection(profileId, onComplete)
        override fun createTab(isIncognito: Boolean): Boolean = createTabAndConfirm(
            isIncognito = isIncognito,
            emitHaptic = false,
        )
        override fun openSettings(): Boolean = true
    }

    fun handleCommandOutcome(
        command: BrowserCommand,
        outcome: CommandDispatchOutcome,
    ): Boolean = when (outcome) {
        is CommandDispatchOutcome.Pending -> true
        is CommandDispatchOutcome.Rejected -> {
            commandFeedback = checkNotNull(AddressCommandFeedbackRules.from(outcome))
            addressEditorVisible = true
            rootView.performRejectHaptic()
            false
        }
        is CommandDispatchOutcome.Succeeded -> {
            commandFeedback = checkNotNull(AddressCommandFeedbackRules.from(outcome))
            when (command.kind) {
                BrowserCommandKind.NewRegularTab,
                BrowserCommandKind.NewIncognitoTab,
                -> {
                    updateAddressEditorForNewTab()
                }
                BrowserCommandKind.OpenSettings -> {
                    addressEditorVisible = false
                    settingsDestination = SettingsDestination.Home
                    settingsVisible = true
                }
                else -> addressEditorVisible = false
            }
            rootView.performConfirmHaptic()
            true
        }
    }

    fun runCommand(command: BrowserCommand): Boolean {
        if (activeCommandExecutionId != null) return false
        activeCommandExecutionId = command.executionId
        val outcome = CommandDispatcher.dispatch(
            command = command,
            actions = commandActions,
            onPendingOutcome = { completedOutcome ->
                if (activeCommandExecutionId == command.executionId) {
                    activeCommandExecutionId = null
                    handleCommandOutcome(command, completedOutcome)
                }
            },
        )
        if (outcome !is CommandDispatchOutcome.Pending) {
            activeCommandExecutionId = null
        } else if (activeCommandExecutionId == command.executionId) {
            addressEditorVisible = false
        }
        return handleCommandOutcome(command, outcome)
    }

    fun selectCommand(suggestion: CommandSuggestion): Unit {
        if (suggestion.command.confirmation == CommandConfirmation.None) {
            runCommand(suggestion.command)
        } else {
            pendingCommand = suggestion
            keyboard?.hide()
        }
    }

    fun searchModeFor(input: String) = AddressAiModeRules.searchMode(
        toggleVisible = AddressAiModeRules.isToggleVisible(
            input = input,
            searchEngine = currentSearchEngine,
            settingEnabled = controller.isAiModeToggleVisible,
            allowGeckoInternalPages = controller.usesGeckoEngine,
        ),
        toggleSelected = aiModeSelectedState.value,
    )

    fun selectNavigation(suggestion: AddressSuggestion): Unit {
        val target = suggestion.openTabId
            ?.let { tabId -> controller.activeTabs.firstOrNull { it.id == tabId } }
        addressTabImeHandoff.cancel()
        val selectionGeneration = ++addressEditorOpenGeneration
        addressEditorVisible = false
        if (target == null) {
            rootView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            controller.submitAddressFromAddressBar(suggestion.url)
        } else {
            val sourceTabId = controller.selectedTabId
            val sourceProfileId = controller.activeProfileId
            val sourceIsIncognito = controller.selectedTab.isIncognito
            val selectTarget = {
                val currentTarget = controller.activeTabs.firstOrNull { it.id == target.id }
                val targetHandoff = currentTarget?.let { currentTab ->
                    TabHandoff(
                        tab = currentTab,
                        preview = controller.previews[currentTab.id].takeUnless { currentTab.isIncognito },
                        favicon = controller.favicons[currentTab.id],
                        previewTopInsetPx = controller.previewTopInsetPx(currentTab.id),
                        isRestoring = TabHandoffRules.isRestoring(
                            currentTab,
                            controller.isTabSessionResident(currentTab.id),
                        ),
                    )
                }
                if (targetHandoff != null && controller.switchToOpenTab(target.id)) {
                    liveFrameTabId = null
                    tabHandoff = targetHandoff
                    backAnimationScope.launch { tabHandoffAlpha.snapTo(1f) }
                    rootView.performConfirmHaptic()
                } else {
                    controller.submitAddressFromAddressBar(suggestion.url)
                }
            }
            if (controller.usesGeckoEngine) {
                keyboard?.hide()
                addressTabImeHandoff.run(
                    isCurrent = {
                        selectionGeneration == addressEditorOpenGeneration &&
                            sourceTabId == controller.selectedTabId &&
                            sourceProfileId == controller.activeProfileId &&
                            sourceIsIncognito == controller.selectedTab.isIncognito &&
                            !addressEditorVisible && !tabOverviewVisible &&
                            !tabOverviewOpening && !settingsVisible
                    },
                    onReady = selectTarget,
                )
            } else {
                selectTarget()
            }
        }
    }

    fun selectSuggestion(item: AddressSuggestionItem): Unit {
        when (item) {
            is AddressSuggestionItem.Navigation -> selectNavigation(item.suggestion)
            is AddressSuggestionItem.Command -> selectCommand(item.suggestion)
            is AddressSuggestionItem.Search -> {
                rootView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                val input = AddressSearchShortcutRules.fill(addressValue.text, item.query, controller.searchShortcuts)
                controller.submitAddress(input, searchModeFor(input), searchEngineOverride)
                addressEditorVisible = false
            }
            is AddressSuggestionItem.Recall -> selectNavigation(
                AddressSuggestion(
                    url = item.match.url,
                    title = item.match.title,
                ),
            )
        }
    }

    fun fillAddressFromSuggestion(item: AddressSuggestionItem): Unit {
        val text = when (item) {
            is AddressSuggestionItem.Navigation -> item.suggestion.url
            is AddressSuggestionItem.Search -> AddressSearchShortcutRules.fill(
                addressValue.text,
                item.query,
                controller.searchShortcuts,
            )
            is AddressSuggestionItem.Recall -> item.match.url
            is AddressSuggestionItem.Command -> return
        }
        addressValue = TextFieldValue(text = text, selection = TextRange(text.length))
        addressFocusNonce++
        rootView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun submitAddressOrCommand(input: String): Unit {
        if (SearchShortcutRules.match(input, controller.searchShortcuts)?.query?.isBlank() == true) return
        when (
            val submission = AddressSubmissionRules.resolve(
                input = input,
                suggestions = suggestionItems,
                highlightedIndex = highlightedSuggestionIndex,
            )
        ) {
            is AddressSubmission.Select -> selectSuggestion(submission.suggestion)
            is AddressSubmission.Navigate -> {
                controller.submitAddressFromAddressBar(
                    submission.input,
                    searchModeFor(submission.input),
                    searchEngineOverride,
                )
                addressEditorVisible = false
            }
            AddressSubmission.None -> Unit
        }
    }

    fun moveSuggestionHighlight(delta: Int): Unit {
        if (suggestionItems.isEmpty()) return
        val index = when {
            highlightedSuggestionIndex < 0 && delta > 0 -> 0
            highlightedSuggestionIndex < 0 -> suggestionItems.lastIndex
            else -> (highlightedSuggestionIndex + delta).coerceIn(-1, suggestionItems.lastIndex)
        }
        highlightedSuggestionId = suggestionItems.getOrNull(index)?.stableId
    }

    LaunchedEffect(addressValue.text, suggestionItems.map(AddressSuggestionItem::stableId)) {
        if (highlightedSuggestionIndex < 0) {
            highlightedSuggestionId = suggestionItems.firstOrNull()?.stableId
                ?.takeIf { CommandMatcher.isExplicitCommandQuery(addressValue.text) }
        }
    }

    LaunchedEffect(commandFeedback) {
        val shownFeedback = commandFeedback ?: return@LaunchedEffect
        val baseDuration = AddressCommandFeedbackRules.displayDurationMillis(shownFeedback)
        val recommendedDuration = accessibilityManager?.getRecommendedTimeoutMillis(
            baseDuration.toInt(),
            AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_ICONS,
        )?.toLong() ?: baseDuration
        delay(
            AddressCommandFeedbackRules.accessibleDurationMillis(
                feedback = shownFeedback,
                recommendedTimeoutMillis = recommendedDuration,
            ),
        )
        if (commandFeedback == shownFeedback) {
            commandFeedback = null
            if (addressEditorVisible) addressFocusNonce++
        }
    }

    LaunchedEffect(
        tabHandoff?.visualIdentity,
        liveFrameTabId,
        tabOverviewVisible,
        selectedTab.id,
        selectedTab.url,
    ) {
        val handoff = tabHandoff ?: return@LaunchedEffect
        if (handoff.tabId != selectedTab.id) {
            tabHandoffAlpha.snapTo(1f)
            tabHandoff = null
            return@LaunchedEffect
        }
        if (!TabHandoffRules.shouldRevealLiveContent(
                handoff = handoff,
                tabOverviewVisible = tabOverviewVisible,
                liveFrameTabId = liveFrameTabId,
            )
        ) {
            return@LaunchedEffect
        }
        if (handoff.tab.url == BLANK_URL) {
            withFrameNanos { }
        }
        tabHandoffAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(
                durationMillis = TabHandoffRules.revealDurationMillis(handoff),
                easing = FastOutSlowInEasing,
            ),
        )
        if (tabHandoff === handoff) tabHandoff = null
    }

    LaunchedEffect(selectedTab.id, selectedTab.error) {
        if (selectedTab.error != null && tabHandoff?.tabId == selectedTab.id) {
            tabHandoff = null
        }
    }

    LaunchedEffect(controller.pendingCustomWorkflowReader, selectedTab.id) {
        val request = controller.consumeCustomWorkflowReader() ?: return@LaunchedEffect
        if (request.input.tabId == selectedTab.id && request.input.profileId == selectedTab.profileId &&
            request.input.isPrivate == selectedTab.isIncognito
        ) {
            readerStudioSnapshot = null
            readerStudioFeedEntry = null
            readerStudioFeedSourceUrl = null
            readerStudioSession = ReaderStudioSession(
                tabId = selectedTab.id,
                sourceUrl = request.document.sourceUrl,
                isPrivate = request.input.isPrivate,
                sourceProfileId = request.input.profileId,
                requestId = ++readerStudioRequestId,
            )
            readerStudioResult = ReaderExtractionResult.Success(request.document)
        }
    }

    LaunchedEffect(controller.deviceSearchReaderSnapshot, selectedTab.id) {
        val snapshot = controller.consumeDeviceSearchReaderSnapshot() ?: return@LaunchedEffect
        if (!selectedTab.isIncognito && selectedTab.profileId == snapshot.sourceProfileId) {
            readerStudioSnapshot = snapshot
            readerStudioFeedEntry = null
            readerStudioFeedSourceUrl = null
            readerStudioSession = ReaderStudioSession(
                tabId = selectedTab.id,
                sourceUrl = snapshot.document.sourceUrl,
                isPrivate = false,
                sourceProfileId = snapshot.sourceProfileId,
                requestId = ++readerStudioRequestId,
            )
            readerStudioResult = ReaderExtractionResult.Success(snapshot.document)
        }
    }

    LaunchedEffect(pendingFeedReader, selectedTab.id, selectedTab.isLoading, selectedTab.url, selectedTab.error) {
        val request = pendingFeedReader ?: return@LaunchedEffect
        when (RssReaderLoadRules.action(
            requestedTabId = request.tabId,
            selectedTabId = selectedTab.id,
            url = selectedTab.url,
            isLoading = selectedTab.isLoading,
            isPrivate = selectedTab.isIncognito,
            hasError = selectedTab.error != null,
        )) {
            RssReaderLoadAction.Wait -> Unit
            RssReaderLoadAction.Cancel -> dismissReaderStudioArticle()
            RssReaderLoadAction.Extract -> {
                pendingFeedReader = null
                openReaderStudio(fromFeed = true)
            }
            RssReaderLoadAction.Unsupported, RssReaderLoadAction.Failed -> {
                pendingFeedReader = null
                readerStudioResult = ReaderExtractionResult.Failure(
                    if (selectedTab.error != null) ReaderExtractionFailure.InvalidResponse
                    else ReaderExtractionFailure.UnsupportedPage,
                )
            }
        }
    }

    LaunchedEffect(readerStudioResult, readerStudioSession, readerStudioFeedEntry, readerStudioFeedSourceUrl) {
        val session = readerStudioSession ?: return@LaunchedEffect
        if (!session.isPrivate && readerStudioResult is ReaderExtractionResult.Success) {
            val entry = readerStudioFeedEntry
            if (entry != null) rssInboxRepository.markRead(entry.first, entry.second)
            else rssInboxRepository.markReadUrl(readerStudioFeedSourceUrl ?: session.sourceUrl)
        }
    }

    LaunchedEffect(
        controller.incomingLinkRouter.readerRequest,
        selectedTab.id,
        selectedTab.isLoading,
        selectedTab.url,
        selectedTab.error,
    ) {
        val request = controller.incomingLinkRouter.readerRequest ?: return@LaunchedEffect
        if (LinkRoutingRules.shouldCancelReaderRequest(request, selectedTab)) {
            controller.incomingLinkRouter.clearReaderRequest()
        } else if (LinkRoutingRules.canOpenReader(request, selectedTab)) {
            controller.incomingLinkRouter.clearReaderRequest()
            openReaderStudio()
        }
    }

    LaunchedEffect(selectedTab.id, readerStudioSession) {
        if (ReaderStudioSessionRules.shouldClose(readerStudioSession, selectedTab.id)) {
            dismissReaderStudioArticle()
        }
    }

    LaunchedEffect(controller.tabs.size, privacyXRayTabId) {
        val xRayTabId = privacyXRayTabId ?: return@LaunchedEffect
        if (controller.tabs.none { it.id == xRayTabId }) privacyXRayTabId = null
    }
    LaunchedEffect(controller.tabs.size, permissionRadarTabId) {
        val radarTabId = permissionRadarTabId ?: return@LaunchedEffect
        if (controller.tabs.none { it.id == radarTabId }) {
            permissionRadarTabId = null
            permissionRadarOrigin = null
        }
    }
    LaunchedEffect(settingsVisible, settingsDestination) {
        if (settingsVisible && settingsDestination == SettingsDestination.ToppingCatalog) {
            controller.refreshToppingCatalog()
        }
    }

    LaunchedEffect(
        addressEditorVisible,
        tabOverviewVisible,
        settingsVisible,
        readerStudioSession,
        readerStudioHomeVisible,
    ) {
        if (
            addressEditorVisible ||
            tabOverviewVisible ||
            settingsVisible ||
            readerStudioSession != null || readerStudioHomeVisible
        ) {
            controller.closeFindInPage()
        }
    }


    val currentBackTarget by rememberUpdatedState(
        when {
            readerStudioSession != null || readerStudioHomeVisible -> BrowserBackTarget.ReaderStudio
            filterStudioVisible -> BrowserBackTarget.FilterStudio
            snoozedTabsVisible -> BrowserBackTarget.SnoozedTabs
            settingsVisible && settingsDestination != SettingsDestination.Home ->
                BrowserBackTarget.SettingsSubpage
            settingsVisible -> BrowserBackTarget.Settings
            addressEditorVisible || addressTabImeHandoff.isPending -> BrowserBackTarget.AddressEditor
            controller.findInPageState != null -> BrowserBackTarget.FindInPage
            candyTrailTabId != null -> BrowserBackTarget.CandyTrail
            tabOverviewVisible || tabOverviewOpening -> BrowserBackTarget.TabOverview
            controller.isSelectedWebContentFullscreen -> BrowserBackTarget.WebContentFullscreen
            feedsReturnEntry != null -> BrowserBackTarget.FeedsReturn
            selectedTab.canGoBack -> BrowserBackTarget.WebHistory
            selectedTab.id == externalLaunchTabId -> BrowserBackTarget.ExternalApp
            controller.selectedRootTabBackDecision ==
                RootTabBackDecision.DelegateToSystem -> BrowserBackTarget.System
            else -> BrowserBackTarget.RootTab
        },
    )
    PredictiveBackHandler(enabled = feedsEntry == null && currentBackTarget != BrowserBackTarget.System) { events ->
        controller.cancelSelectedBrowserEngineTouch()
        val target = currentBackTarget
        var receivedProgress = false
        try {
            events.collect { event ->
                if (target == BrowserBackTarget.Settings) {
                    receivedProgress = true
                    settingsBackEdgeSign = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1 else -1
                    settingsBackProgress.snapTo(event.progress.coerceIn(0f, 1f))
                } else if (target == BrowserBackTarget.CandyTrail) {
                    receivedProgress = true
                    candyTrailBackEdgeSign =
                        if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1 else -1
                    candyTrailBackProgress.snapTo(event.progress.coerceIn(0f, 1f))
                }
            }
            when (target) {
                BrowserBackTarget.ReaderStudio -> {
                    if (readerStudioSession != null) dismissReaderStudioArticle()
                    else readerStudioHomeVisible = false
                }
                BrowserBackTarget.FeedsReturn -> {
                    feedsEntry = feedsReturnEntry
                    feedsReturnEntry = null
                }
                BrowserBackTarget.FilterStudio -> filterStudioVisible = false
                BrowserBackTarget.SnoozedTabs -> snoozedTabsVisible = false
                BrowserBackTarget.SettingsSubpage -> {
                    settingsDestination = SettingsBackRules.parentDestination(settingsDestination)
                }
                BrowserBackTarget.Settings -> {
                    settingsPredictiveBackCommitted = receivedProgress
                    if (receivedProgress) {
                        settingsBackProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = PredictiveBackMotion.remainingDurationMillis(
                                    settingsBackProgress.value,
                                ),
                                easing = FastOutSlowInEasing,
                            ),
                        )
                    }
                    settingsVisible = false
                }
                BrowserBackTarget.AddressEditor -> {
                    addressEditorOpenGeneration++
                    addressTabImeHandoff.cancel()
                    addressEditorVisible = false
                }
                BrowserBackTarget.FindInPage -> controller.closeFindInPage()
                BrowserBackTarget.CandyTrail -> {
                    candyTrailPredictiveBackCommitted = receivedProgress
                    if (receivedProgress) {
                        candyTrailBackProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = PredictiveBackMotion.remainingDurationMillis(
                                    candyTrailBackProgress.value,
                                ),
                                easing = FastOutSlowInEasing,
                            ),
                        )
                    }
                    candyTrailTabId = null
                    candyTrailSourceBounds = null
                }
                BrowserBackTarget.TabOverview -> closeTabOverview()
                BrowserBackTarget.WebContentFullscreen ->
                    controller.exitSelectedWebContentFullscreen()
                BrowserBackTarget.WebHistory -> controller.goBack()
                BrowserBackTarget.ExternalApp -> onReturnToExternalApp()
                BrowserBackTarget.RootTab -> {
                    if (
                        controller.performSelectedRootTabBack() ==
                        RootTabBackDecision.CloseAndShowTabOverview
                    ) {
                        openTabOverview()
                    }
                }
                BrowserBackTarget.System -> Unit
            }
        } catch (cancellation: CancellationException) {
            if (target == BrowserBackTarget.Settings) {
                settingsPredictiveBackCommitted = false
                backAnimationScope.launch {
                    settingsBackProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 620f),
                    )
                }
            } else if (target == BrowserBackTarget.CandyTrail) {
                candyTrailPredictiveBackCommitted = false
                backAnimationScope.launch {
                    candyTrailBackProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 620f),
                    )
                }
            }
            throw cancellation
        }
    }
    LaunchedEffect(settingsVisible) {
        if (settingsVisible) {
            settingsPredictiveBackCommitted = false
            if (settingsBackProgress.value > 0f) {
                settingsBackProgress.snapTo(0f)
            }
        } else if (!settingsVisible && settingsBackProgress.value > 0f) {
            delay(PredictiveBackMotion.EXIT_DURATION_MILLIS.toLong())
            settingsBackProgress.snapTo(0f)
            settingsPredictiveBackCommitted = false
        }
    }
    LaunchedEffect(candyTrailTabId, controller.activeTabs) {
        val trailTabId = candyTrailTabId
        if (trailTabId != null && controller.activeTabs.none { it.id == trailTabId }) {
            candyTrailTabId = null
            candyTrailSourceBounds = null
        }
    }
    LaunchedEffect(candyTrailTabId) {
        val trailTabId = candyTrailTabId
        if (trailTabId != null) {
            candyTrailPredictiveBackCommitted = false
            if (candyTrailBackProgress.value > 0f) {
                candyTrailBackProgress.snapTo(0f)
            }
        } else if (candyTrailBackProgress.value > 0f) {
            delay(PredictiveBackMotion.EXIT_DURATION_MILLIS.toLong())
            candyTrailBackProgress.snapTo(0f)
            candyTrailPredictiveBackCommitted = false
        }
    }
    LaunchedEffect(tabOverviewVisible) {
        currentTabOverviewPortraitLockChanged(tabOverviewVisible)
        if (!tabOverviewVisible) {
            overviewGestureProgress.floatValue = 0f
            overviewPageLift.floatValue = 0f
        }
    }

    BrowserImeOwnershipEffect(
        controller = controller,
        ownsIme = addressEditorVisible || controller.findInPageState != null,
    )
    val firefoxExtensionOptionsTitle = controller.selectedFirefoxExtensionOptionsTitle
    LaunchedEffect(selectedTab.id, firefoxExtensionOptionsTitle) {
        if (firefoxExtensionOptionsTitle != null) {
            settingsVisible = false
            addressEditorVisible = false
        }
    }
    val showFirefoxExtensionOptionsChrome =
        firefoxExtensionOptionsTitle != null && !hideBrowserChrome
    val showInteractiveBlankStart = addressEditorVisible &&
        selectedTab.url == BLANK_URL &&
        addressValue.text.isEmpty() &&
        !selectedTab.isIncognito &&
        controller.favorites.isNotEmpty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged {
                browserWidthPx = it.width.toFloat()
                browserHeightPx = it.height.toFloat()
            }
            .onGloballyPositioned { coordinates ->
                browserRootBottomInWindowPx = coordinates.boundsInWindow().bottom.roundToInt()
            }
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.surface,
                        ),
                    ),
                ),
        )
        CompositionLocalProvider(LocalProfileWallpaper provides profileWallpaperRuntime) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (showFirefoxExtensionOptionsChrome) {
                    FirefoxExtensionOptionsTopBar(
                        title = requireNotNull(firefoxExtensionOptionsTitle),
                        onBack = controller::goBack,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (fullscreenVideoGestureState != null) {
                                Color.Black
                            } else {
                                Color.Transparent
                            },
                        ),
                ) {
                    BrowserViewport(
                        controller = controller,
                        fullscreenVideoGestureState = fullscreenVideoGestureState,
                        webViewVideoOnlyPresentation = webViewVideoOnlyPresentation,
                        videoOnlyPresentation = hideBrowserChrome,
                        selectedTab = selectedTab,
                        dragOffset = browserDragOffset,
                        travelDistance = tabSwitchTravelPx,
                        rootHeightPx = browserHeightPx,
                        bottomBarTopPx = bottomBarTopPx,
                        handoff = tabHandoff,
                        handoffAlpha = tabHandoffAlpha.value,
                        liveFrameTabId = liveFrameTabId,
                        tabOverviewVisible = tabOverviewVisible,
                        overviewPageLift = overviewPageLift,
                        keepLivePageForOverviewEntry = tabOverviewVisible &&
                            !overviewEntryHeroStarted && overviewPageLift.floatValue > 0f,
                        onLiveFrame = reportLiveFrame,
                        onHandoffExpired = { expired ->
                            if (tabHandoff === expired) tabHandoff = null
                        },
                        onSearch = if (showInteractiveBlankStart) {
                            { addressEditorVisible = false }
                        } else {
                            openAddressEditor
                        },
                        onFavorite = { url ->
                            addressEditorVisible = false
                            controller.submitAddress(url)
                        },
                        onOpenFavorites = onOpenFavorites,
                        onReorderFavorite = controller::reorderFavorite,
                        blankTabModeProgress = blankTabModeProgress,
                        blankTabModeRevealOrigin = blankTabModeRevealOrigin,
                        onRetry = controller::retryFailedPage,
                        onBlurTargetAttached = { target -> browserContentBlurTarget = target },
                        onBlurTargetReleased = { target ->
                            if (browserContentBlurTarget === target) browserContentBlurTarget = null
                        },
                    )
                }
            }
        }

        controller.findInPageState
            ?.takeIf { firefoxExtensionOptionsTitle == null && !hideBrowserChrome }
            ?.let { findState ->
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
                backdropSource = browserContentBlurTarget.asCandyChromeBackdropSource(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .zIndex(25f),
            )
        }

        if (firefoxExtensionOptionsTitle == null && !hideBrowserChrome && feedsEntry == null) {
            BrowserAddressChrome(
            controller = controller,
            selectedTab = selectedTab,
            addressEditorVisible = addressEditorVisible,
            showInteractiveBlankStart = showInteractiveBlankStart,
            blankTabModeProgress = blankTabModeProgress,
            blankTabModeRevealOrigin = blankTabModeRevealOrigin,
            profileWallpaperRuntime = profileWallpaperRuntime,
            commandFeedback = commandFeedback,
            suggestionItems = suggestionItems,
            highlightedSuggestionIndex = highlightedSuggestionIndex,
            browserHeightPx = browserHeightPx,
            bottomBarTopPx = bottomBarTopPx,
            browserContentBlurTarget = browserContentBlurTarget,
            linkPeekAddressBarExpanded = linkPeekAddressBarExpanded,
            castUiState = castUiState,
            settingsVisible = settingsVisible,
            menuDismissRequestId = incomingBrowserNavigationRequestId,
            addressValue = addressValue,
            addressEditorState = addressEditorState,
            domainCompletion = domainCompletion,
            addressFocusNonce = addressFocusNonce,
            searchEnginePicker = if (controller.isSearchEnginePickerVisible && activeSearchShortcut == null) {
                {
                    AddressSearchEnginePicker(
                        current = currentSearchEngine,
                        searxngConfigured = SearxngRules.normalizedInstanceUrl(
                            controller.searxngSettings.instanceUrl,
                        ) != null,
                        onSelected = { selectedSearchEngineOverride = it },
                    )
                }
            } else {
                null
            },
            showAiModeToggle = showAiModeToggle,
            aiModeSelectedState = aiModeSelectedState,
            browserDragOffset = browserDragOffset,
            browserWidthPx = browserWidthPx,
            tabSwitchTravelPx = tabSwitchTravelPx,
            tabHandoffAlpha = tabHandoffAlpha,
            tabOverviewOpening = tabOverviewOpening,
            tabOverviewVisible = tabOverviewVisible,
            overviewGestureProgress = overviewGestureProgress,
            onOverviewGestureUpdated = { update ->
                val upwardDistance = -update.state.dragDistance
                overviewPageLift.floatValue = TabOverviewSwipeMotion.progress(
                    upwardDragPx = upwardDistance,
                    fullTravelPx = overviewSwipeTravelPx,
                )
                overviewSwipeDismiss.update(
                    upwardDistance = upwardDistance,
                    entryTravel = overviewSwipeTravelPx,
                    resistancePercent = controller.dismissResistancePercent,
                    view = rootView,
                    scope = overviewGestureScope,
                )
            },
            addressBarMorphInFront = addressBarMorphInFront,
            overviewGestureActive = overviewGesture != null,
            browserRootBottomInWindowPx = browserRootBottomInWindowPx,
            visibleSnoozedTabCount = visibleSnoozedTabs.size,
            onToggleCastPlayback = onToggleCastPlayback,
            onSeekCast = onSeekCast,
            onCastVolumeChange = onCastVolumeChange,
            onDisconnectCast = onDisconnectCast,
            openAddressEditor = openAddressEditor,
            onAddressEditorDismiss = { addressEditorVisible = false },
            onAddressValueChanged = {
                addressValue = AddressSearchShortcutRules.edit(addressValue, it, controller.searchShortcuts)
            },
            onHighlightedSuggestionChanged = { highlightedSuggestionId = suggestionItems.getOrNull(it)?.stableId },
            selectSuggestion = ::selectSuggestion,
            fillAddressFromSuggestion = ::fillAddressFromSuggestion,
            moveSuggestionHighlight = ::moveSuggestionHighlight,
            submitAddressOrCommand = ::submitAddressOrCommand,
            onLiveFrameCleared = { liveFrameTabId = null },
            onTabHandoffChanged = { tabHandoff = it },
            onTabs = {
                if (addressEditorVisible) {
                    addressEditorVisible = false
                    overviewGestureScope.launch {
                        withFrameNanos { }
                        withFrameNanos { }
                        openTabOverview()
                    }
                } else {
                    openTabOverview()
                }
            },
            onOverviewGestureStarted = {
                overviewGestureSettleJob?.cancel()
                overviewSwipeDismiss.reset(rootView)
                val tabId = controller.selectedTabId
                overviewGesture = OverviewGesture(tabId, controller.previews[tabId])
                controller.refreshSelectedTabPreview()
            },
            onOverviewGestureCancelled = settleOverviewGesture,
            openNewTabAndEdit = { openNewTabAndEdit() },
            toggleFavoriteWithFeedback = toggleFavoriteWithFeedback,
            onBlankTabModeRevealOriginChanged = { blankTabModeRevealOrigin = it },
            onSnoozedTabs = { snoozedTabsVisible = true },
            onOpenFavorites = onOpenFavorites,
            onOpenDownloads = onOpenDownloads,
            onOpenHistory = onOpenHistory,
            onOpenRssFeeds = if (selectedTab.isIncognito) null else {
                { onOpenRssFeeds(selectedTab.url, selectedTab.isIncognito) }
            },
            onOpenFeeds = if (selectedTab.isIncognito) null else {
                { openFeedCollection(FeedsEntry()) }
            },
            onOpenLibrary = if (selectedTab.isIncognito) null else {
                { openFeedCollection(FeedsEntry(libraryOnly = true)) }
            },
            onDiscoverFeeds = { openFeedCollection(FeedsEntry(openCatalog = true)) },
            unreadFeedCount = feedState.unreadCount,
            onSettings = {
                settingsDestination = SettingsDestination.Home
                settingsVisible = true
            },
            onManageWorkflows = {
                settingsDestination = SettingsDestination.CustomWorkflows
                settingsVisible = true
            },
            onOpenMenuSettings = {
                settingsDestination = SettingsDestination.MenuActions
                settingsVisible = true
            },
            onPrivacyXRay = {
                privacyXRayTabId = selectedTab.id
                permissionRadarOrigin = null
            },
            onNewTabButtonBoundsChanged = { addressNewTabButtonBounds = it },
            onReaderStudio = { performAddressBarLongPress(AddressBarLongPressAction.OpenReader) },
            onOpenCandyTrail = {
                performAddressBarLongPress(AddressBarLongPressAction.OpenCandyTrail)
            },
            onSnooze = { snoozeTabId = selectedTab.id },
            onAddSiteCapsule = {
                performAddressBarLongPress(AddressBarLongPressAction.CreateSiteCapsule)
            },
            canCreateSiteWidget = controller.canCreateSiteWidget,
            onCreateSiteWidget = { controller.requestSiteWidgetEditor() },
            onAddressBarLongPressAction = ::performAddressBarLongPress,
            )
        }

        SiteWidgetEditorHost(controller)

        feedsEntry?.let { entry ->
            val content: @Composable () -> Unit = {
                key(feedRepository) {
                    FeedsHost(
                        repository = feedRepository,
                        entry = entry,
                        catalogOnly = settingsVisible || (readerStudioHomeVisible && entry.openCatalog),
                        modifier = Modifier.zIndex(if (settingsVisible || readerStudioHomeVisible) 21f else 0f),
                        progressScope = feedsProgressScope,
                        onOpenOriginal = { url ->
                            settingsVisible = false
                            feedsReturnEntry = entry.copy(discoveryUrl = null, queueRequestId = 0, articleId = null)
                            feedsEntry = null
                            dismissReaderStudioArticle()
                            readerStudioHomeVisible = false
                            controller.openUrl(url)
                        },
                        onDismiss = {
                            feedsEntry = null
                            feedsReturnEntry = null
                        },
                    )
                }
            }
            if (feedRepository.isPrivate) {
                CompositionLocalProvider(LocalSaveableStateRegistry provides null, content = content)
            } else {
                feedsSavedState.SaveableStateProvider(
                    "${controller.activeProfileId}:${selectedTab.id}:${entry.libraryOnly}",
                    content,
                )
            }
        }

        fun selectOverviewTab(tabId: String, forceHandoff: Boolean) {
            val target = controller.activeTabs.firstOrNull { tab -> tab.id == tabId }
            if (target != null && (forceHandoff || target.id != controller.selectedTabId)) {
                liveFrameTabId = null
                tabHandoff = TabHandoff(
                    tab = target,
                    preview = controller.previews[target.id].takeUnless { target.isIncognito },
                    favicon = controller.favicons[target.id],
                    previewTopInsetPx = controller.previewTopInsetPx(target.id),
                    isRestoring = TabHandoffRules.isRestoring(
                        target,
                        controller.isTabSessionResident(target.id),
                    ),
                )
            }
            controller.selectTab(tabId)
        }

        CompositionLocalProvider(LocalProfileWallpaper provides profileWallpaperRuntime) {
            TabOverview(
                controller = controller,
                backgroundWallpaper = tabSwitcherWallpaperRuntime,
                visible = tabOverviewVisible,
                bottomBarTopPx = bottomBarTopPx,
                onClose = closeTabOverview,
                onSelect = { tabId ->
                    selectOverviewTab(tabId = tabId, forceHandoff = false)
                },
                onSelectDismissAnchor = { tabId ->
                    selectOverviewTab(tabId = tabId, forceHandoff = true)
                },
                onNewTab = {
                    val previousTabId = controller.selectedTabId
                    openNewTabAndEdit()
                    if (controller.selectedTabId != previousTabId) closeTabOverview()
                },
                onOpenSettings = {
                    settingsDestination = SettingsDestination.Home
                    settingsVisible = true
                },
                onOpenReaderStudio = {
                    readerStudioHomeInitialTab = ReaderStudioHomeTab.Library
                    readerStudioHomeGeneration++
                    readerStudioHomeVisible = true
                },
                onOpenSyncSettings = {
                    settingsDestination = SettingsDestination.Sync
                    settingsVisible = true
                },
                onEditProfileWallpaper = ::openProfileWallpaperEditor,
                onConfigureCreatedProfile = { profileId, options ->
                    configureProfile(
                        profileId = profileId,
                        wallpaperTargets = options.wallpaperTargets.toList(),
                        protection = options.protection,
                    )
                },
                destinationChromeVisible = overviewDestinationChromeVisible,
                entrySwipeLift = overviewPageLift,
                previewBeforeSwipe = overviewGesture?.previewAtStart,
                entrySwipeDismiss = overviewSwipeDismiss,
                entrySwipeDismissTabId = overviewSwipeDismissTabId,
                onEntryHeroStarted = { animated ->
                    overviewEntryHeroStarted = true
                    overviewMorphJob?.cancel()
                    overviewMorphProgress.floatValue = 0f
                    overviewEntryHeroCompleted = false
                    if (animated) {
                        overviewMorphJob = overviewGestureScope.launch {
                            val progress = Animatable(0f)
                            progress.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = TabOverviewHeroRules.ENTRY_DURATION_MILLIS,
                                    easing = FastOutSlowInEasing,
                                ),
                            ) { overviewMorphProgress.floatValue = value }
                        }
                    } else {
                        overviewMorphProgress.floatValue = 1f
                    }
                },
                onEntryHeroCompleted = {
                    overviewPageLift.floatValue = 0f
                    overviewSwipeDismiss.reset(rootView)
                    overviewGesture = null
                    overviewSwipeDismissTabId = null
                    overviewEntryHeroCompleted = true
                },
                onExitHeroVisibilityChanged = { overviewExitHeroVisible = it },
                candyTrailTabId = candyTrailTabId,
                candyTrailSourceBounds = candyTrailSourceBounds,
                candyTrailBackProgress = candyTrailBackProgress.value,
                candyTrailBackEdgeSign = candyTrailBackEdgeSign,
                candyTrailPredictiveBackCommitted = candyTrailPredictiveBackCommitted,
                onOpenCandyTrail = { tabId, bounds ->
                    candyTrailSourceBounds = bounds
                    candyTrailTabId = tabId
                },
                onCloseCandyTrail = {
                    candyTrailTabId = null
                    candyTrailSourceBounds = null
                },
                onToggleFavoriteTab = toggleFavoriteWithFeedback,
                onAddSiteCapsule = { tabId ->
                    openSiteCapsuleEditor(
                        existing = null,
                        sourceTab = controller.tabs.firstOrNull { it.id == tabId },
                    )
                },
                onSnoozeTab = { tabId -> snoozeTabId = tabId },
            )
        }

        if (readerStudioHomeVisible) {
            key(readerStudioHomeGeneration) {
                ReaderStudioHomeHost(
                    repository = readerLibraryRepository,
                    isActive = readerStudioSession == null && feedsEntry == null,
                    onDismiss = { readerStudioHomeVisible = false },
                    onOpenSnapshot = { snapshot ->
                        readerStudioSnapshot = snapshot
                        readerStudioFeedEntry = null
                        readerStudioSession = ReaderStudioSession(
                            tabId = selectedTab.id,
                            sourceUrl = snapshot.document.sourceUrl,
                            isPrivate = false,
                            sourceProfileId = snapshot.sourceProfileId,
                            requestId = ++readerStudioRequestId,
                        )
                        readerStudioResult = ReaderExtractionResult.Success(snapshot.document)
                    },
                    onOpenArticle = { feed, article ->
                        openFeedInReader(article.url, feed.id to article.id)
                    },
                    initialTab = readerStudioHomeInitialTab,
                    onManageFeeds = {
                        openReaderHomeCollection(FeedsEntry(openCatalog = true))
                    },
                    profileEmoji = activeLocalProfile?.emoji,
                    onOpenProfileCollection = { tab ->
                        openReaderHomeCollection(FeedsEntry(libraryOnly = tab == ReaderStudioHomeTab.Library))
                    },
                )
            }
        }

        readerStudioSession?.takeIf { feedsEntry == null }?.let { session ->
            ReaderStudioScreen(
                result = readerStudioResult,
                sourceUrl = session.sourceUrl,
                isPrivate = session.isPrivate,
                repository = readerLibraryRepository,
                sourceProfileId = session.sourceProfileId,
                initialSnapshot = readerStudioSnapshot,
                onOpenLibrary = if (session.isPrivate) null else {
                    {
                        val returnToEarlierCollection = readerStudioHomeVisible
                        dismissReaderStudioArticle()
                        if (returnToEarlierCollection) {
                            readerStudioHomeInitialTab = ReaderStudioHomeTab.Library
                            readerStudioHomeGeneration++
                        } else {
                            feedsReturnEntry = null
                            feedsEntry = FeedsEntry(libraryOnly = true)
                        }
                    }
                },
                onRetry = {
                    readerStudioResult = null
                    val requestId = ++readerStudioRequestId
                    readerStudioSession = session.copy(requestId = requestId)
                    controller.extractSelectedPageForReader { result ->
                        if (ReaderStudioSessionRules.acceptsResult(
                                readerStudioSession,
                                requestId,
                            )
                        ) {
                            readerStudioResult = result
                        }
                    }
                },
                onDismiss = ::dismissReaderStudioArticle,
                onOpenOriginal = { url ->
                    dismissReaderStudioArticle()
                    readerStudioHomeVisible = false
                    closeTabOverview()
                    if (url != selectedTab.url) controller.openUrl(url)
                },
                onOpenLink = { url ->
                    dismissReaderStudioArticle()
                    readerStudioHomeVisible = false
                    closeTabOverview()
                    controller.openUrl(url)
                },
            )
        }

        SnoozeTabDialog(
            tab = pendingLinkSnooze?.displayTab()
                ?: snoozeTabId?.let { id -> controller.tabs.firstOrNull { it.id == id } },
            onSnooze = { wakeAtMillis, purpose ->
                pendingLinkSnooze?.let { pending ->
                    val undoToken = controller.snoozeContextLink(
                        url = pending.url,
                        title = pending.title,
                        wakeAtMillis = wakeAtMillis,
                        sourceTabId = pending.sourceTabId,
                        purpose = purpose,
                    )
                    if (undoToken != null) {
                        feedbackSnackbarJob?.cancel()
                        feedbackSnackbarJob = backAnimationScope.launch {
                            showSnoozeUndoFeedback(
                                hostState = feedbackSnackbarHostState,
                                message = snoozeConfirmationMessage,
                                undoLabel = undoLabel,
                            ) {
                                controller.undoSnooze(undoToken)
                            }
                        }
                    }
                    return@SnoozeTabDialog undoToken != null
                }
                val tabId = snoozeTabId ?: return@SnoozeTabDialog false
                val undoToken = controller.snoozeTab(tabId, wakeAtMillis, purpose = purpose)
                if (undoToken != null) {
                    feedbackSnackbarJob?.cancel()
                    feedbackSnackbarJob = backAnimationScope.launch {
                        showSnoozeUndoFeedback(
                            hostState = feedbackSnackbarHostState,
                            message = snoozeConfirmationMessage,
                            undoLabel = undoLabel,
                        ) {
                            controller.undoSnooze(undoToken)
                        }
                    }
                }
                undoToken != null
            },
            onDismiss = {
                snoozeTabId = null
                pendingLinkSnooze = null
            },
        )

        MoveTabToProfileDialog(
            tab = moveTabToProfileId?.let { tabId ->
                controller.tabs.firstOrNull { tab -> tab.id == tabId }
            },
            profiles = moveTabToProfileId
                ?.let(controller::compatibleMoveTargetProfiles)
                .orEmpty(),
            onMove = { profileId ->
                val tabId = moveTabToProfileId ?: return@MoveTabToProfileDialog
                moveTabToProfileId = null
                if (controller.moveTabToProfile(tabId, profileId)) {
                    rootView.performConfirmHaptic()
                }
            },
            onDismiss = { moveTabToProfileId = null },
        )

        BrowserSettingsOverlay(
            controller = controller,
            visible = settingsVisible,
            backEnabled = feedsEntry == null && !filterStudioVisible,
            destination = settingsDestination,
            predictiveBackCommitted = settingsPredictiveBackCommitted,
            predictiveBackProgress = settingsBackProgress.value,
            predictiveBackEdgeSign = settingsBackEdgeSign,
            selectedTab = selectedTab,
            visibleProfileIds = visibleProfileIds,
            onEditNewTabWallpaper = activeLocalProfile?.id?.let { profileId ->
                {
                    if (controller.activeProfileId == profileId && !controller.isActiveProfileLocked) {
                        openProfileWallpaperEditor(profileId, ProfileWallpaperTarget.NewTab)
                    }
                }
            },
            onDestinationChanged = { settingsDestination = it },
            onDiscoverFeeds = { openFeedCollection(FeedsEntry(openCatalog = true)) },
            onOpenPrivacyXRay = {
                privacyXRayTabId = selectedTab.id
                rootView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            },
            onOpenPermissionRadar = {
                permissionRadarTabId = selectedTab.id
                permissionRadarOrigin = null
                rootView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            },
            onEditCapsule = { capsule ->
                openSiteCapsuleEditor(existing = capsule, sourceTab = null)
            },
            onDeleteCapsule = { capsule -> pendingCapsuleDelete = capsule },
            onImportUserScript = onImportUserScript,
            onImportFavoriteBookmarks = onImportFavoriteBookmarks,
            onOpenFilterStudio = {
                filterStudioSelectedRuleId = null
                filterStudioVisible = true
            },
            onExportAppData = onExportAppData,
            onExportAppLogs = onExportAppLogs,
            onClearAppLogs = onClearAppLogs,
            onExportGeckoLogs = onExportGeckoLogs,
            onClearGeckoLogs = onClearGeckoLogs,
            onImportAppData = onImportAppData,
            onShowGestureOnboarding = {
                settingsVisible = false
                onShowGestureOnboarding()
            },
            onShowReleaseNotes = {
                settingsVisible = false
                onShowReleaseNotes()
            },
            onClearData = { clearDialogVisible = true },
            onOpenLegalUrl = { url ->
                settingsVisible = false
                controller.openUrl(url, inNewTab = true)
            },
            onOpenFirefoxExtensions = onManageFirefoxExtensions,
            onDismiss = { settingsVisible = false },
        )

        BrowserModalSurfaces(
            controller = controller,
            privacyXRayTabId = privacyXRayTabId,
            permissionRadarTabId = permissionRadarTabId,
            permissionRadarOrigin = permissionRadarOrigin,
            filterStudioVisible = filterStudioVisible,
            filterStudioSelectedRuleId = filterStudioSelectedRuleId,
            browserContentBlurTarget = browserContentBlurTarget,
            visibleProfiles = visibleProfiles,
            favoriteFeedbackEvent = favoriteFeedbackEvent,
            feedbackSnackbarHostState = feedbackSnackbarHostState,
            snoozedTabsVisible = snoozedTabsVisible,
            visibleSnoozedTabs = visibleSnoozedTabs,
            onOpenFilterStudio = { ruleId ->
                filterStudioSelectedRuleId = ruleId
                privacyXRayTabId = null
                filterStudioVisible = true
            },
            onClearSiteData = { target ->
                privacyXRayTabId = null
                selectCommand(
                    AndroidCommandCatalog(rootView.context).localize(
                        commands = listOf(BrowserCommandRegistry.siteDataCommand(target)),
                        cookieScope = controller.commandCookieScope,
                    ).single(),
                )
            },
            onPrivacyXRayDismiss = { privacyXRayTabId = null },
            onPermissionOriginSelected = { permissionRadarOrigin = it },
            onPermissionRadarDismiss = {
                permissionRadarTabId = null
                permissionRadarOrigin = null
            },
            onFilterStudioDismiss = {
                filterStudioVisible = false
                filterStudioSelectedRuleId = null
            },
            onFavoriteFeedbackFinished = { completedId ->
                if (favoriteFeedbackEvent?.id == completedId) favoriteFeedbackEvent = null
            },
            onSnoozedTabsDismiss = { snoozedTabsVisible = false },
        )

        if (!settingsVisible) controller.customWorkflowRunState?.let { state ->
            CustomWorkflowFeedback(
                state = state,
                onCancel = controller::cancelCustomWorkflow,
                onDismiss = controller::dismissCustomWorkflowResult,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 88.dp)
                    .zIndex(30f),
            )
        }

    }

    BrowserTransientOverlays(
        controller = controller,
        clearDialogVisible = clearDialogVisible,
        onClearDialogDismiss = { clearDialogVisible = false },
        pendingCommand = pendingCommand,
        onPendingCommandDismiss = {
            pendingCommand = null
            addressFocusNonce++
        },
        onPendingCommandConfirmed = { command ->
            pendingCommand = null
            runCommand(command)
        },
        addressNewTabButtonBounds = addressNewTabButtonBounds,
        pendingCapsuleDelete = pendingCapsuleDelete,
        onPendingCapsuleDeleteDismiss = { pendingCapsuleDelete = null },
        onFavoriteLink = { url, title ->
            controller.toggleContextLinkFavorite(url, title)?.let(showFavoriteMutation)
        },
        onSnoozeLink = { url, title, sourceTabId ->
            pendingLinkSnooze = PendingLinkSnooze(url, title, sourceTabId)
        },
    )
    controller.mozillaSyncState.devices.firstOrNull { it.id == controller.viewedMozillaDeviceId }?.let { device ->
        MozillaDeviceSheet(
            device = device,
            canSendCurrentTab = controller.canSendSelectedTabToMozilla,
            onOpen = { tab ->
                if (controller.openMozillaTab(tab)) closeTabOverview()
            },
            onSend = { onComplete -> controller.sendSelectedTabToMozillaDevice(device.id, onComplete) },
            onRefresh = controller::refreshMozillaSync,
            onDismiss = controller::dismissMozillaDevice,
        )
    }
    FirefoxExtensionChrome(controller)
}

private fun ReaderExtractionResult.readerActionMessageRes(): Int = when (this) {
    is ReaderExtractionResult.Success -> R.string.reader_saved_offline_confirmation
    is ReaderExtractionResult.Failure -> when (reason) {
        ReaderExtractionFailure.UnsupportedPage -> R.string.reader_extraction_unsupported
        ReaderExtractionFailure.EmptyArticle -> R.string.reader_extraction_empty
        ReaderExtractionFailure.InvalidResponse -> R.string.reader_extraction_invalid
    }
}
