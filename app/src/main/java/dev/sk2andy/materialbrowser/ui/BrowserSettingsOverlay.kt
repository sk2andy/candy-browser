@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
)

package dev.sk2andy.materialbrowser.ui

import android.widget.Toast
import android.content.Intent
import dev.sk2andy.materialbrowser.StatusBarScrollAccessibilityContract
import dev.sk2andy.materialbrowser.DeviceSearchSettingsActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.gecko.GeckoLogging
import dev.sk2andy.materialbrowser.browser.UserScriptSaveOutcome
import dev.sk2andy.materialbrowser.browser.userscript.ToppingCatalogRules
import dev.sk2andy.materialbrowser.browser.userscript.ToppingVerifier
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptParser
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptRunAt
import dev.sk2andy.materialbrowser.capsule.CapsulePinResult
import dev.sk2andy.materialbrowser.capsule.SiteCapsule
import dev.sk2andy.materialbrowser.data.ToppingCatalogRefreshResult
import dev.sk2andy.materialbrowser.data.AppLanguagePreferences
import dev.sk2andy.materialbrowser.data.DownloadStorage
import dev.sk2andy.materialbrowser.data.RemovableDownloadVolume
import kotlin.math.roundToInt

@Composable
internal fun BrowserSettingsOverlay(
    controller: BrowserController,
    visible: Boolean,
    backEnabled: Boolean = true,
    destination: SettingsDestination,
    predictiveBackCommitted: Boolean,
    predictiveBackProgress: Float,
    predictiveBackEdgeSign: Int,
    selectedTab: BrowserTab,
    visibleProfileIds: Set<String>,
    onEditNewTabWallpaper: (() -> Unit)?,
    onDestinationChanged: (SettingsDestination) -> Unit,
    onOpenPrivacyXRay: () -> Unit,
    onDiscoverFeeds: () -> Unit,
    onOpenPermissionRadar: () -> Unit,
    onEditCapsule: (SiteCapsule) -> Unit,
    onDeleteCapsule: (SiteCapsule) -> Unit,
    onImportUserScript: () -> Unit,
    onImportFavoriteBookmarks: () -> Unit,
    onOpenFilterStudio: () -> Unit,
    onExportAppData: () -> Unit,
    onExportAppLogs: () -> Unit,
    onClearAppLogs: () -> Unit,
    onExportGeckoLogs: () -> Unit,
    onClearGeckoLogs: () -> Unit,
    onImportAppData: () -> Unit,
    onShowGestureOnboarding: () -> Unit,
    onShowReleaseNotes: () -> Unit,
    onClearData: () -> Unit,
    onOpenLegalUrl: (String) -> Unit,
    onDismiss: () -> Unit,
    onOpenFirefoxExtensions: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var removableDownloadVolumes by remember { mutableStateOf(emptyList<RemovableDownloadVolume>()) }
    DisposableEffect(context, visible, destination) {
        val stopObserving = if (visible && destination == SettingsDestination.Downloads) {
            DownloadStorage(context).observeRemovableVolumes { removableDownloadVolumes = it }
        } else {
            null
        }
        onDispose { stopObserving?.invoke() }
    }
    val resources = remember(context, LocalConfiguration.current) { context.resources }
    val configuration = LocalConfiguration.current
    val appLanguagePreferences = remember(context) { AppLanguagePreferences(context) }
    var appLanguageTag by remember(appLanguagePreferences, configuration) {
        mutableStateOf(appLanguagePreferences.languageTag)
    }
    val toppingCatalogResult = controller.toppingCatalogResult
    val toppingCatalogScripts = controller.userScripts.toList()
    val busyToppingIds = controller.busyToppingIds.toSet()
    val toppingCatalogState = remember(
        toppingCatalogResult,
        controller.isToppingCatalogLoading,
        toppingCatalogScripts,
        busyToppingIds,
    ) {
        fun itemsFor(result: ToppingCatalogRefreshResult): List<ToppingCatalogItem> {
            val catalog = when (result) {
                is ToppingCatalogRefreshResult.Fresh -> result.catalog
                is ToppingCatalogRefreshResult.Cached -> result.catalog
                is ToppingCatalogRefreshResult.Error -> return emptyList()
            }
            return catalog.toppings.map { entry ->
                val installed = toppingCatalogScripts.firstOrNull { script ->
                    script.id == ToppingCatalogRules.stableScriptId(entry.id)
                }
                ToppingCatalogItem(
                    id = entry.id,
                    name = entry.name,
                    description = entry.description,
                    author = entry.author,
                    license = entry.license,
                    version = entry.version,
                    scopes = entry.matches,
                    installed = installed != null,
                    enabled = installed?.enabled == true,
                    updateAvailable = installed != null &&
                        ToppingVerifier.sha256(installed.source.toByteArray()) != entry.sha256,
                    busy = entry.id in busyToppingIds,
                )
            }
        }

        when {
            controller.isToppingCatalogLoading || toppingCatalogResult == null -> {
                ToppingCatalogUiState.Loading
            }
            toppingCatalogResult is ToppingCatalogRefreshResult.Fresh -> {
                ToppingCatalogUiState.Content(itemsFor(toppingCatalogResult))
            }
            toppingCatalogResult is ToppingCatalogRefreshResult.Cached -> {
                ToppingCatalogUiState.Cached(itemsFor(toppingCatalogResult))
            }
            else -> ToppingCatalogUiState.Error()
        }
    }

    AnimatedVisibility(
            visible = visible,
        modifier = Modifier.zIndex(20f)
            .then(if (backEnabled) Modifier else Modifier.clearAndSetSemantics {}),
        enter = slideInHorizontally(
            initialOffsetX = { width ->
                PredictiveBackMotion.entryTranslation(
                    progress = 0f,
                    width = width.toFloat(),
                ).roundToInt()
            },
            animationSpec = tween(
                durationMillis = PredictiveBackMotion.ENTRY_DURATION_MILLIS,
                easing = FastOutSlowInEasing,
            ),
        ),
            exit = if (predictiveBackCommitted) {
            ExitTransition.None
        } else {
            slideOutHorizontally(
                targetOffsetX = { width -> width },
                animationSpec = tween(
                    durationMillis = PredictiveBackMotion.EXIT_DURATION_MILLIS,
                    easing = FastOutSlowInEasing,
                ),
            )
        },
    ) {
        SettingsScreen(
            backEnabled = backEnabled,
            onDiscoverFeeds = onDiscoverFeeds,
            onOpenDeviceSearch = {
                context.startActivity(Intent(context, DeviceSearchSettingsActivity::class.java))
            },
            appLanguageTag = appLanguageTag,
            supportedAppLocales = appLanguagePreferences.supportedLocales,
            onAppLanguageChanged = { languageTag ->
                appLanguagePreferences.setLanguage(languageTag)
                appLanguageTag = appLanguagePreferences.languageTag
            },
            browserEngineKind = controller.browserEngineKind,
            isDnsOverHttpsSupported = controller.isDnsOverHttpsSupported,
            isHttpsOnlySupported = controller.isHttpsOnlySupported,
            destination = destination,
            appearanceSettings = controller.appearanceSettings,
            downloadSettings = controller.downloadSettings,
            externalDownloadManagers = controller.externalDownloadManagers,
            removableDownloadVolumes = removableDownloadVolumes,
            blockerSettings = controller.blockerSettings,
            webRtcProtectionMode = controller.webRtcProtectionMode,
            privacySignalSettings = controller.privacySignalSettings,
            isAutoDeAmpEnabled = controller.isAutoDeAmpEnabled,
            dnsOverHttpsSettings = controller.dnsOverHttpsSettings,
            httpsOnlyMode = controller.httpsOnlyMode,
            inactiveTabLifetime = controller.inactiveTabLifetime,
            lastActiveTabTimeoutMinutes = controller.lastActiveTabTimeoutMinutes,
            residentTabLimit = controller.residentTabLimit,
            searchEngine = controller.searchEngine,
            searchShortcuts = controller.searchShortcuts,
            pageTranslationProvider = controller.pageTranslationProvider,
            addressBarLongPressAction = controller.addressBarLongPressAction,
            linkLongPressAction = controller.linkLongPressAction,
            linkPeekSwipeAction = controller.linkPeekSwipeAction,
            linkPeekTabsNextToCurrentEnabled = controller.linkPeekTabsNextToCurrentEnabled,
            linkPeekActionLayout = controller.linkPeekActionLayout,
            searxngSettings = controller.searxngSettings,
            isAiModeToggleVisible = controller.isAiModeToggleVisible,
            isSearchEnginePickerVisible = controller.isSearchEnginePickerVisible,
            searchSuggestionProvider = controller.searchSuggestionProvider,
            isHistorySuggestionsEnabled = controller.isHistorySuggestionsEnabled,
            isFormDraftSavingEnabled = controller.isFormDraftSavingEnabled,
            isRecallEnabled = controller.isRecallEnabled,
            historyRecordingMode = controller.historyRecordingMode,
            historyRetentionDays = controller.historyRetentionDays,
            tabOverviewMode = controller.tabOverviewMode,
            tabOverviewGridColumns = controller.tabOverviewGridColumns,
            tabStackFolderMode = controller.tabStackFolderMode,
            tabListStartsAtBottom = controller.tabListStartsAtBottom,
            automaticTabSortingEnabled = controller.automaticTabSortingEnabled,
            newTabsInCurrentStackEnabled = controller.newTabsInCurrentStackEnabled,
            onNewTabsInCurrentStackEnabledChanged = controller::updateNewTabsInCurrentStackEnabled,
            newTabAddressFocusEnabled = controller.isNewTabAddressFocusEnabled,
            onNewTabAddressFocusEnabledChanged = controller::updateNewTabAddressFocusEnabled,
            autoCreateLinkStacksEnabled = controller.autoCreateLinkStacksEnabled,
            onAutoCreateLinkStacksEnabledChanged = controller::updateAutoCreateLinkStacksEnabled,
            isClosedTabUndoEnabled = controller.isClosedTabUndoEnabled,
            dismissResistancePercent = controller.dismissResistancePercent,
            profilesEnabled = controller.profilesEnabled,
            profiles = controller.profiles,
            activeProfileId = controller.activeProfileId,
            tabCount = controller.activeTabs.size,
            addressBarActionLayout = controller.addressBarActionLayout,
            browserMenuLayout = controller.browserMenuLayout,
            isStatusBarScrollEnabled = controller.isStatusBarScrollEnabled,
            statusBarScrollTargetWidthPercent = controller.statusBarScrollTargetWidthPercent,
            onStatusBarScrollEnabledChanged = controller::updateStatusBarScrollEnabled,
            onStatusBarScrollTargetWidthPercentChanged = controller::updateStatusBarScrollTargetWidthPercent,
            onStatusBarScrollTargetWidthPreview = { widthPercent, finished ->
                context.sendBroadcast(
                    Intent(StatusBarScrollAccessibilityContract.ACTION_PREVIEW_TARGET)
                        .setPackage(context.packageName)
                        .putExtra(StatusBarScrollAccessibilityContract.EXTRA_TARGET_WIDTH_PERCENT, widthPercent)
                        .putExtra(StatusBarScrollAccessibilityContract.EXTRA_PREVIEW_FINISHED, finished),
                )
            },
            onOpenStatusBarScrollAccessibilitySettings = {
                context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            isAddressBarDockingEnabled = controller.isAddressBarDockingEnabled,
            isAddressBarSwipeModeEnabled = controller.isAddressBarSwipeModeEnabled,
            isHideAddressBarOnScrollEnabled = controller.isHideAddressBarOnScrollEnabled,
            isCompactAddressBarAfterLoadEnabled = controller.isCompactAddressBarAfterLoadEnabled,
            isExternalLinkPreviewEnabled = controller.isExternalLinkPreviewEnabled,
            externalLinkPreviewProfileId = controller.externalLinkPreviewProfileId,
            externalLinkPreviewProfiles = controller.externalLinkPreviewProfiles,
            externalAppLinkHandling = controller.externalAppLinkHandling,
            externalAppSiteExceptions = controller.externalAppSiteExceptions,
            onResetExternalAppSiteException = controller::resetExternalAppSiteException,
            onResetAllExternalAppSiteExceptions = controller::resetAllExternalAppSiteExceptions,
            linkRoutingRules = controller.incomingLinkRouter.rules,
            onLinkRoutingRulesChanged = controller.incomingLinkRouter::updateRules,
            isFullImmersiveModeEnabled = controller.isFullImmersiveModeEnabled,
            isStartupAnimationEnabled = controller.isStartupAnimationEnabled,
            startupAddressFocusMode = controller.startupAddressFocusMode,
            isHttpPasswordAutofillEnabled = controller.isHttpPasswordAutofillEnabled,
            isHttpPasswordAutofillSupported = controller.isHttpPasswordAutofillSupported,
            isFavoriteLaunchAnimationEnabled =
                controller.isFavoriteLaunchAnimationEnabled,
            favoriteAnimationSpeed = controller.favoriteAnimationSpeed,
            isOpenHomeOnStartupEnabled = controller.isOpenHomeOnStartupEnabled,
            homePageSettings = controller.homePageSettings,
            onHomePageSettingsChanged = controller::updateHomePageSettings,
            onEditNewTabWallpaper = onEditNewTabWallpaper,
            isScrollBarEnabled = controller.isScrollBarEnabled,
            isVideoAutoplayBlocked = controller.isVideoAutoplayBlocked,
            isVideoAutoplayBlockingSupported = controller.isVideoAutoplayBlockingSupported,
            inlineMediaPlayerMode = controller.inlineMediaPlayerMode,
            inlineMediaPlayerSeekSettings = controller.inlineMediaPlayerSeekSettings,
            isInlineMediaPlayerSupported = controller.isInlineMediaPlayerSupported,
            developerSettings = controller.developerSettings,
            isDeveloperOptionsUnlocked = controller.isDeveloperOptionsUnlocked,
            isInputDiagnosticsEnabled = controller.isInputDiagnosticsEnabled,
            isGeckoLoggingSupported = controller.usesGeckoEngine,
            geckoLoggingStatus = GeckoLogging.status,
            blockedCount = selectedTab.blockedCount,
            isDefaultBrowser = controller.isDefaultBrowser,
            isUserScriptSupported = controller.isUserScriptSupported,
            siteCapsules = controller.siteCapsules.filter {
                it.profileId in visibleProfileIds &&
                    it.profileId !in controller.lockedProfileIds
            },
            userScripts = controller.userScripts.map { script ->
                UserscriptUiItem(
                    id = script.id,
                    name = script.name,
                    source = script.source,
                    enabled = script.enabled,
                    runAtLabel = resources.getString(
                        when (script.runAt) {
                            UserScriptRunAt.DocumentStart ->
                                R.string.userscript_run_at_document_start
                            UserScriptRunAt.DocumentEnd ->
                                R.string.userscript_run_at_document_end
                        },
                    ),
                    urlPatterns = script.matchPatterns + script.includePatterns,
                    declaredFrameScope = script.declaredFrameScope,
                    allowedFrameScope = script.allowedFrameScope,
                )
            },
            toppingCatalogState = toppingCatalogState,
            syncState = controller.syncState,
            syncIconCatalog = controller.syncIconCatalog,
            mozillaSyncState = controller.mozillaSyncState,
            onConnectMozillaSync = { profileId, deviceName ->
                if (controller.connectMozillaSync(profileId, deviceName)) onDismiss()
            },
            onRefreshMozillaSync = controller::refreshMozillaSync,
            onDisconnectMozillaSync = controller::disconnectMozillaSync,
            onDestinationChanged = onDestinationChanged,
            onBrowserEngineKindChanged = controller::updateBrowserEngineKind,
            onAppearanceSettingsChanged = controller::updateAppearanceSettings,
            onDownloadSettingsChanged = controller::updateDownloadSettings,
            onBlockerSettingsChanged = controller::updateBlockerSettings,
            onWebRtcProtectionModeChanged = controller::updateWebRtcProtectionMode,
            onPrivacySignalSettingsChanged = controller::updatePrivacySignalSettings,
            onAutoDeAmpEnabledChanged = controller::updateAutoDeAmpEnabled,
            onDnsOverHttpsSettingsChanged = controller::updateDnsOverHttpsSettings,
            onHttpsOnlyModeChanged = controller::updateHttpsOnlyMode,
            onInactiveTabLifetimeChanged = controller::updateInactiveTabLifetime,
            onLastActiveTabTimeoutChanged = controller::updateLastActiveTabTimeoutMinutes,
            onResidentTabLimitChanged = controller::updateResidentTabLimit,
            onSearchEngineChanged = controller::updateSearchEngine,
            onSearchShortcutsChanged = controller::updateSearchShortcuts,
            onPageTranslationProviderChanged = controller::updatePageTranslationProvider,
            onAddressBarLongPressActionChanged =
                controller::updateAddressBarLongPressAction,
            onLinkLongPressActionChanged = controller::updateLinkLongPressAction,
            onLinkPeekSwipeActionChanged = controller::updateLinkPeekSwipeAction,
            onLinkPeekTabsNextToCurrentEnabledChanged = controller::updateLinkPeekTabsNextToCurrentEnabled,
            onLinkPeekActionLayoutChanged = controller::updateLinkPeekActionLayout,
            onSearxngSettingsChanged = controller::updateSearxngSettings,
            onAiModeToggleVisibleChanged = controller::updateAiModeToggleVisible,
            onSearchEnginePickerVisibleChanged = controller::updateSearchEnginePickerVisible,
            onSearchSuggestionProviderChanged = controller::updateSearchSuggestionProvider,
            onHistorySuggestionsEnabledChanged =
                controller::updateHistorySuggestionsEnabled,
            onFormDraftSavingEnabledChanged = controller::updateFormDraftSavingEnabled,
            onRecallEnabledChanged = controller::updateRecallEnabled,
            onHistoryRecordingModeChanged = controller::updateHistoryRecordingMode,
            onHistoryRetentionDaysChanged = controller::updateHistoryRetentionDays,
            onTabOverviewModeChanged = controller::updateTabOverviewMode,
            onTabOverviewGridColumnsChanged = controller::updateTabOverviewGridColumns,
            onTabStackFolderModeChanged = controller::updateTabStackFolderMode,
            onTabListStartsAtBottomChanged = controller::updateTabListStartsAtBottom,
            onAutomaticTabSortingEnabledChanged =
                controller::updateAutomaticTabSortingEnabled,
            onClosedTabUndoEnabledChanged = controller::updateClosedTabUndoEnabled,
            onDismissResistancePercentChanged = controller::updateDismissResistancePercent,
            onProfilesEnabledChanged = controller::updateProfilesEnabled,
            onAddressBarActionLayoutChanged = controller::updateAddressBarActionLayout,
            onBrowserMenuLocationChanged = controller::updateBrowserMenuLocation,
            onBrowserMenuPresentationChanged = controller::updateBrowserMenuPresentation,
            onBrowserMenuBottomSheetContentLayoutChanged = controller::updateBrowserMenuBottomSheetContentLayout,
            onBrowserMenuBottomSheetToolbarEntriesChanged = controller::updateBrowserMenuBottomSheetToolbarEntries,
            onAddressBarDockingEnabledChanged =
                controller::updateAddressBarDockingEnabled,
            onAddressBarSwipeModeEnabledChanged =
                controller::updateAddressBarSwipeModeEnabled,
            onHideAddressBarOnScrollEnabledChanged = controller::updateHideAddressBarOnScrollEnabled,
            onCompactAddressBarAfterLoadEnabledChanged = controller::updateCompactAddressBarAfterLoadEnabled,
            onExternalLinkPreviewEnabledChanged =
                controller::updateExternalLinkPreviewEnabled,
            onExternalLinkPreviewProfileChanged = controller::updateExternalLinkPreviewProfile,
            onExternalAppLinkHandlingChanged = controller::updateExternalAppLinkHandling,
            onFullImmersiveModeEnabledChanged =
                controller::updateFullImmersiveModeEnabled,
            onStartupAnimationEnabledChanged =
                controller::updateStartupAnimationEnabled,
            onStartupAddressFocusModeChanged =
                controller::updateStartupAddressFocusMode,
            onHttpPasswordAutofillEnabledChanged =
                controller::updateHttpPasswordAutofillEnabled,
            onFavoriteLaunchAnimationEnabledChanged =
                controller::updateFavoriteLaunchAnimationEnabled,
            onFavoriteAnimationSpeedChanged = controller::updateFavoriteAnimationSpeed,
            onImportFavoriteBookmarks = onImportFavoriteBookmarks,
            onOpenHomeOnStartupEnabledChanged =
                controller::updateOpenHomeOnStartupEnabled,
            onScrollBarEnabledChanged = controller::updateScrollBarEnabled,
            onVideoAutoplayBlockedChanged = controller::updateVideoAutoplayBlocked,
            onInlineMediaPlayerModeChanged = controller::updateInlineMediaPlayerMode,
            onInlineMediaPlayerSeekSettingsChanged = controller::updateInlineMediaPlayerSeekSettings,
            onDeveloperSettingsChanged = controller::updateDeveloperSettings,
            onInputDiagnosticsEnabledChanged = controller::updateInputDiagnosticsEnabled,
            onCopyDeveloperDiagnostics = controller::copyDeveloperDiagnostics,
            onExportAppLogs = onExportAppLogs,
            onClearAppLogs = onClearAppLogs,
            onExportGeckoLogs = onExportGeckoLogs,
            onClearGeckoLogs = onClearGeckoLogs,
            onShowGestureOnboarding = onShowGestureOnboarding,
            onShowReleaseNotes = onShowReleaseNotes,
            onUnlockDeveloperOptions = {
                if (controller.unlockDeveloperOptions()) {
                    Toast.makeText(
                        context,
                        resources.getString(R.string.developer_options_unlocked),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onOpenDefaultBrowserSettings = controller::openDefaultBrowserSettings,
            onPrivacyXRay = onOpenPrivacyXRay,
            onPermissionRadar = onOpenPermissionRadar,
            onRepinCapsule = { capsule ->
                val message = when (controller.requestSiteCapsulePin(capsule.id)) {
                    CapsulePinResult.Requested -> null // The launcher owns confirmation and placement.
                    CapsulePinResult.Unsupported -> R.string.capsule_pinning_unsupported
                    CapsulePinResult.Failed -> R.string.capsule_pin_failed
                    CapsulePinResult.Unavailable -> R.string.capsule_repin_unavailable
                }
                message?.let { Toast.makeText(context, resources.getString(it), Toast.LENGTH_SHORT).show() }
            },
            onEditCapsule = onEditCapsule,
            onDeleteCapsule = onDeleteCapsule,
            onToggleUserScript = { id, enabled, onResult ->
                controller.setUserScriptEnabled(id, enabled) { saved ->
                    onResult(
                        if (saved) null
                        else resources.getString(R.string.userscript_error_generic),
                    )
                }
            },
            onSetUserScriptFrameScope = { id, scope, onResult ->
                controller.setUserScriptFrameScope(id, scope) { saved ->
                    onResult(
                        if (saved) null
                        else resources.getString(R.string.userscript_error_generic),
                    )
                }
            },
            onSaveUserScript = { id, source, onResult ->
                controller.saveUserScript(id, source) { outcome ->
                    onResult(
                        when (outcome) {
                            UserScriptSaveOutcome.Saved -> null
                            UserScriptSaveOutcome.LimitReached -> resources.getString(
                                R.string.userscript_error_limit,
                                UserScriptParser.MAX_SCRIPTS,
                            )
                            UserScriptSaveOutcome.Missing,
                            UserScriptSaveOutcome.PersistenceFailed,
                            is UserScriptSaveOutcome.Rejected,
                            is UserScriptSaveOutcome.DependencyFailed,
                            -> resources.getString(R.string.userscript_error_generic)
                        },
                    )
                }
            },
            onDeleteUserScript = { id, onResult ->
                controller.deleteUserScript(id) { deleted ->
                    onResult(
                        if (deleted) null
                        else resources.getString(R.string.userscript_error_generic),
                    )
                }
            },
            onImportUserScript = onImportUserScript,
            onToggleTopping = { id, enabled ->
                controller.setToppingEnabled(id, enabled) { saved ->
                    if (!saved) {
                        Toast.makeText(
                            context,
                            resources.getString(R.string.topping_catalog_action_error),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            },
            onUpdateTopping = { id ->
                controller.updateTopping(id) { saved ->
                    if (!saved) {
                        Toast.makeText(
                            context,
                            resources.getString(R.string.topping_catalog_action_error),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            },
            onRefreshToppingCatalog = controller::refreshToppingCatalog,
            onConfigureSync = controller::configureSync,
            onEnrollSync = controller::enrollSync,
            onRefreshSync = controller::refreshSync,
            onFilterStudio = onOpenFilterStudio,
            onExportAppData = onExportAppData,
            onImportAppData = onImportAppData,
            onClearData = onClearData,
            onOpenLegalUrl = onOpenLegalUrl,
            onShareSyncExtensionLink = controller::shareLink,
            onDismiss = onDismiss,
            onOpenFirefoxExtensions = onOpenFirefoxExtensions,
            customWorkflowConfiguration = controller.customWorkflowConfiguration,
            onCustomWorkflowConfigurationChanged = controller::updateCustomWorkflowConfiguration,
            modifier = Modifier.predictiveBackSurface(
                    predictiveBackProgress,
                    predictiveBackEdgeSign,
            ),
        )
    }

}
