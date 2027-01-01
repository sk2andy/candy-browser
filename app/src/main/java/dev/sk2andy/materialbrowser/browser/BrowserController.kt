package dev.sk2andy.materialbrowser.browser

import dev.sk2andy.materialbrowser.browser.workflow.BrowserCustomWorkflowRuntime
import dev.sk2andy.materialbrowser.browser.workflow.CustomWorkflowConfiguration
import dev.sk2andy.materialbrowser.browser.workflow.CustomWorkflowPlacement
import dev.sk2andy.materialbrowser.browser.workflow.CustomWorkflowRules
import dev.sk2andy.materialbrowser.data.CustomWorkflowRepository

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnAttach
import dev.sk2andy.materialbrowser.StatusBarScrollAccessibilityContract
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.CandyApplication
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.startSelectedTextSpeech
import dev.sk2andy.materialbrowser.blocking.BlockerSettings
import dev.sk2andy.materialbrowser.blocking.BundledSitePrivacyDefaults
import dev.sk2andy.materialbrowser.blocking.CandyDecisionAction
import dev.sk2andy.materialbrowser.blocking.CandyFilterPresets
import dev.sk2andy.materialbrowser.blocking.CandyHostCanonicalizer
import dev.sk2andy.materialbrowser.blocking.CandyImportScope
import dev.sk2andy.materialbrowser.blocking.CandyMatcherSnapshot
import dev.sk2andy.materialbrowser.blocking.CandyMatcherSnapshots
import dev.sk2andy.materialbrowser.blocking.CandyPublicSuffixRules
import dev.sk2andy.materialbrowser.blocking.CandyRule
import dev.sk2andy.materialbrowser.blocking.CandyRuleAction
import dev.sk2andy.materialbrowser.blocking.CandyRuleDecision
import dev.sk2andy.materialbrowser.blocking.CandyRuleFormat
import dev.sk2andy.materialbrowser.blocking.CandyRuleImport
import dev.sk2andy.materialbrowser.blocking.CandyRuleKind
import dev.sk2andy.materialbrowser.blocking.CandyRuleOrigin
import dev.sk2andy.materialbrowser.blocking.CandyRulePreview
import dev.sk2andy.materialbrowser.blocking.CandyRuleValidation
import dev.sk2andy.materialbrowser.blocking.CandyRuleValidator
import dev.sk2andy.materialbrowser.blocking.CandySubscriptionRules
import dev.sk2andy.materialbrowser.blocking.PrivacyRequestSanitizer
import dev.sk2andy.materialbrowser.blocking.PrivacyPolicyRules
import dev.sk2andy.materialbrowser.blocking.PrivacyRuleDecisionAction
import dev.sk2andy.materialbrowser.blocking.PrivacyRuleDecisionSummary
import dev.sk2andy.materialbrowser.blocking.PrivacyXRayRepository
import dev.sk2andy.materialbrowser.blocking.PrivacyXRaySnapshot
import dev.sk2andy.materialbrowser.blocking.SiteExceptionRules
import dev.sk2andy.materialbrowser.blocking.SitePrivacyOverrides
import dev.sk2andy.materialbrowser.blocking.SitePrivacyOverrideRules
import dev.sk2andy.materialbrowser.blocking.SiteProtectionState
import dev.sk2andy.materialbrowser.browser.annotation.WebAnnotationCoordinator
import dev.sk2andy.materialbrowser.browser.annotation.WebTextSelectionAction
import dev.sk2andy.materialbrowser.capsule.CapsuleDeletionRules
import dev.sk2andy.materialbrowser.capsule.CapsuleFullCandyTransition
import dev.sk2andy.materialbrowser.capsule.CapsuleFullCandyTransitionRules
import dev.sk2andy.materialbrowser.capsule.CapsuleIconRenderer
import dev.sk2andy.materialbrowser.capsule.CapsuleIconMode
import dev.sk2andy.materialbrowser.capsule.CapsuleIconUpdateRules
import dev.sk2andy.materialbrowser.browser.integration.devicesearch.DeviceSearchNavigator
import dev.sk2andy.materialbrowser.reader.ReaderSnapshot
import dev.sk2andy.materialbrowser.capsule.CapsuleWindowRules
import dev.sk2andy.materialbrowser.capsule.CapsuleWindowLauncher
import dev.sk2andy.materialbrowser.capsule.CapsuleIntentRules
import dev.sk2andy.materialbrowser.capsule.CapsuleLaunchResolution
import dev.sk2andy.materialbrowser.capsule.CapsuleNavigationDecision
import dev.sk2andy.materialbrowser.capsule.CapsuleNavigationRules
import dev.sk2andy.materialbrowser.capsule.CapsulePinResult
import dev.sk2andy.materialbrowser.capsule.CapsuleShortcutPublisher
import dev.sk2andy.materialbrowser.capsule.SiteCapsule
import dev.sk2andy.materialbrowser.capsule.SiteCapsuleDraft
import dev.sk2andy.materialbrowser.capsule.SiteCapsuleRules
import dev.sk2andy.materialbrowser.SiteWidgetProvider
import android.appwidget.AppWidgetManager
import dev.sk2andy.materialbrowser.data.SiteWidgetStore
import dev.sk2andy.materialbrowser.browser.actions.BrowserDownloadManager
import dev.sk2andy.materialbrowser.browser.actions.DownloadActionResult
import dev.sk2andy.materialbrowser.browser.actions.ExternalDownloadLaunchResult
import dev.sk2andy.materialbrowser.browser.actions.ExternalDownloadManager
import dev.sk2andy.materialbrowser.browser.actions.ExternalDownloadManagerApp
import dev.sk2andy.materialbrowser.browser.actions.PendingDownloadChoice
import dev.sk2andy.materialbrowser.browser.actions.WebContentActionState
import dev.sk2andy.materialbrowser.browser.actions.WebContentTarget
import dev.sk2andy.materialbrowser.browser.cast.CastMediaCandidate
import dev.sk2andy.materialbrowser.browser.cast.CastMediaIdentity
import dev.sk2andy.materialbrowser.browser.cast.CastMediaRules
import dev.sk2andy.materialbrowser.browser.commands.AddressSuggestionComposer
import dev.sk2andy.materialbrowser.browser.commands.AddressSuggestionItem
import dev.sk2andy.materialbrowser.browser.commands.AndroidCommandCatalog
import dev.sk2andy.materialbrowser.browser.commands.BrowserCommandRegistry
import dev.sk2andy.materialbrowser.browser.commands.CommandContext
import dev.sk2andy.materialbrowser.browser.commands.CommandCookieScope
import dev.sk2andy.materialbrowser.browser.commands.CommandMatcher
import dev.sk2andy.materialbrowser.browser.credentials.HttpAuthPrompt
import dev.sk2andy.materialbrowser.browser.credentials.HttpAuthPromptRules
import dev.sk2andy.materialbrowser.browser.engine.AndroidBrowserEngineFactory
import dev.sk2andy.materialbrowser.browser.engine.BrowserEngineContentKind
import dev.sk2andy.materialbrowser.browser.engine.BrowserWebContentAppearanceRules
import dev.sk2andy.materialbrowser.browser.gecko.CandyGeckoView
import dev.sk2andy.materialbrowser.browser.gecko.AmoExtensionInstallRules
import dev.sk2andy.materialbrowser.browser.gecko.BrowserEngineOffscreenSurface
import dev.sk2andy.materialbrowser.browser.gecko.AndroidBrowserEngineSessionPort
import dev.sk2andy.materialbrowser.browser.gecko.BrowserEnginePreviewCapture
import dev.sk2andy.materialbrowser.browser.sitewidget.SiteWidgetCapture
import dev.sk2andy.materialbrowser.browser.sitewidget.SiteWidgetCaptureRunner
import dev.sk2andy.materialbrowser.browser.sitewidget.SiteWidgetSource
import dev.sk2andy.materialbrowser.browser.gecko.BrowserEnginePreparedSession
import dev.sk2andy.materialbrowser.browser.gecko.GeckoBootstrapRecoveryRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoBrowserEngineSessionFactory
import dev.sk2andy.materialbrowser.browser.gecko.GeckoProfileStorageRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoBrowsingData
import dev.sk2andy.materialbrowser.browser.gecko.GeckoBrowsingDataReloadRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoCandyTrailHistoryEvent
import dev.sk2andy.materialbrowser.browser.gecko.GeckoContextDownloadRequest
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadFailure
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadTransferListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadTransferStart
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExternalDownloadResponse
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionActionKey
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionActionState
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionChromeHost
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionChromeRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionCreateTabRequest
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionOptionsTarget
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionPopupIdentity
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionSessionIdentity
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExtensionUpdateTabRequest
import dev.sk2andy.materialbrowser.browser.gecko.GeckoUserscriptManagerRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoMediaCommand
import dev.sk2andy.materialbrowser.browser.gecko.GeckoInlineVideoIdentity
import dev.sk2andy.materialbrowser.browser.gecko.GeckoInlineVideoGestureHaptic
import dev.sk2andy.materialbrowser.browser.gecko.GeckoInlineVideoGestureHapticPhase
import dev.sk2andy.materialbrowser.browser.gecko.GeckoInlineVideoGestureHapticListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoInlineVideoGestureHapticRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoInlineVideoOpenRequest
import dev.sk2andy.materialbrowser.browser.gecko.GeckoInlineVideoOpenRequestListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoFullscreenStateListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoFileUploadStager
import dev.sk2andy.materialbrowser.browser.gecko.GeckoMainFrameNavigationRequest
import dev.sk2andy.materialbrowser.browser.gecko.GeckoNewSessionRequest
import dev.sk2andy.materialbrowser.browser.gecko.GeckoMediaSessionState
import dev.sk2andy.materialbrowser.browser.gecko.GeckoMediaSessionStateListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoNavigationRequestDecision
import dev.sk2andy.materialbrowser.browser.gecko.GeckoPictureInPictureRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoPrivacyEvent
import dev.sk2andy.materialbrowser.browser.gecko.GeckoPrivacyEventSink
import dev.sk2andy.materialbrowser.browser.gecko.GeckoPrivacyPolicy
import dev.sk2andy.materialbrowser.browser.gecko.GeckoPrivacyPolicyRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoSessionStateRestoreDecision
import dev.sk2andy.materialbrowser.browser.gecko.GeckoSessionStateSnapshotRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoToppingHostState
import dev.sk2andy.materialbrowser.browser.gecko.GeckoToppingInteractionDelegate
import dev.sk2andy.materialbrowser.browser.gecko.GeckoViewInsetHost
import dev.sk2andy.materialbrowser.browser.gecko.GeckoViewInsetRules
import dev.sk2andy.materialbrowser.browser.gecko.GeckoViewInsets
import dev.sk2andy.materialbrowser.browser.gecko.webpush.GeckoWebPushCoordinator
import dev.sk2andy.materialbrowser.browser.systemwebview.SystemWebViewBrowserEngineFactory
import dev.sk2andy.materialbrowser.browser.integration.AssistantSummaryLauncher
import dev.sk2andy.materialbrowser.browser.integration.AssistantSummaryRequest
import dev.sk2andy.materialbrowser.browser.integration.AssistantSummaryResult
import dev.sk2andy.materialbrowser.browser.integration.BrowserUriPolicy
import dev.sk2andy.materialbrowser.browser.integration.DefaultBrowserRole
import dev.sk2andy.materialbrowser.browser.integration.ExternalAppLauncher
import dev.sk2andy.materialbrowser.browser.integration.ExternalAppHandoff
import dev.sk2andy.materialbrowser.browser.integration.ExternalAppHandoffRules
import dev.sk2andy.materialbrowser.browser.integration.ExternalLaunchResult
import dev.sk2andy.materialbrowser.browser.integration.ExternalNavigationGrant
import dev.sk2andy.materialbrowser.browser.integration.ExternalNavigationGrantRules
import dev.sk2andy.materialbrowser.browser.integration.ExternalNavigationPolicy
import dev.sk2andy.materialbrowser.browser.integration.ExternalNavigationRollbackRules
import dev.sk2andy.materialbrowser.browser.integration.ExternalPreviewDownloadGrant
import dev.sk2andy.materialbrowser.browser.integration.ExternalPreviewDownloadGrantRules
import dev.sk2andy.materialbrowser.browser.integration.PageShareLauncher
import dev.sk2andy.materialbrowser.browser.integration.PageShareRequest
import dev.sk2andy.materialbrowser.browser.integration.PageShareResult
import dev.sk2andy.materialbrowser.browser.integration.PreparedWebAppLaunch
import dev.sk2andy.materialbrowser.browser.permissions.ActivePermissionGrant
import dev.sk2andy.materialbrowser.browser.permissions.ActivePermissionLedger
import dev.sk2andy.materialbrowser.browser.permissions.PermissionOrigin
import dev.sk2andy.materialbrowser.browser.permissions.PermissionResponseDelivery
import dev.sk2andy.materialbrowser.browser.permissions.PermissionPrompt
import dev.sk2andy.materialbrowser.browser.permissions.PermissionPromptChoice
import dev.sk2andy.materialbrowser.browser.permissions.PermissionRadarEntry
import dev.sk2andy.materialbrowser.browser.permissions.PermissionRadarRepository
import dev.sk2andy.materialbrowser.browser.permissions.PermissionRadarSnapshot
import dev.sk2andy.materialbrowser.browser.permissions.PermissionRequestIdentity
import dev.sk2andy.materialbrowser.browser.permissions.PermissionRequestRules
import dev.sk2andy.materialbrowser.browser.permissions.PermissionRequestState
import dev.sk2andy.materialbrowser.browser.permissions.PermissionSiteKey
import dev.sk2andy.materialbrowser.browser.permissions.SitePermission
import dev.sk2andy.materialbrowser.browser.permissions.SitePermissionActivity
import dev.sk2andy.materialbrowser.browser.permissions.SitePermissionDecision
import dev.sk2andy.materialbrowser.browser.permissions.runtimePermissions
import dev.sk2andy.materialbrowser.browser.suggestions.SearchSuggestionProvider
import dev.sk2andy.materialbrowser.browser.userscript.ToppingCatalogEntry
import dev.sk2andy.materialbrowser.browser.userscript.ToppingCatalogRules
import dev.sk2andy.materialbrowser.browser.userscript.GreasyForkInstallError
import dev.sk2andy.materialbrowser.browser.userscript.GreasyForkInstallPrompt
import dev.sk2andy.materialbrowser.browser.userscript.GreasyForkInstallStage
import dev.sk2andy.materialbrowser.browser.userscript.UserScript
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptDependencyFailureReason
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptDependencyResolution
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptParseResult
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptGrant
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptMenuCommand
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptOpenTabRequest
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptParser
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptRejectionReason
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptRules
import dev.sk2andy.materialbrowser.shared.topping.ToppingFrameScope
import dev.sk2andy.materialbrowser.data.AddressSuggestion
import dev.sk2andy.materialbrowser.data.AddressBarActionLayout
import dev.sk2andy.materialbrowser.data.AddressBarActionLayoutRules
import dev.sk2andy.materialbrowser.data.AddressBarDockEdge
import dev.sk2andy.materialbrowser.data.BrowserChromeScrollDispatchMode
import dev.sk2andy.materialbrowser.data.BrowserDownloadRequest
import dev.sk2andy.materialbrowser.data.BrowserDownloadRequestFactory
import dev.sk2andy.materialbrowser.data.BrowserDownloadSettings
import dev.sk2andy.materialbrowser.data.DeveloperSettings
import dev.sk2andy.materialbrowser.data.AppLogEvent
import dev.sk2andy.materialbrowser.browser.gecko.GeckoLogging
import dev.sk2andy.materialbrowser.data.AppLogging
import dev.sk2andy.materialbrowser.data.AppearanceSettings
import dev.sk2andy.materialbrowser.data.AddressBarDockPlacement
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.ThirdPartyCookieNoticeStore
import dev.sk2andy.materialbrowser.data.DownloadStorage
import dev.sk2andy.materialbrowser.data.AppDataTransferLock
import dev.sk2andy.materialbrowser.browser.guest.GuestBubbleSessionStore
import dev.sk2andy.materialbrowser.data.BrowsingLibraryRules
import dev.sk2andy.materialbrowser.data.BrowsingHistoryRepository
import dev.sk2andy.materialbrowser.data.CandyTrailRepository
import dev.sk2andy.materialbrowser.data.CandyRuleRepository
import dev.sk2andy.materialbrowser.data.FavoriteBookmarkMergeResult
import dev.sk2andy.materialbrowser.data.FavoriteEntry
import dev.sk2andy.materialbrowser.data.FavoriteLibrary
import dev.sk2andy.materialbrowser.data.FavoriteAddRules
import dev.sk2andy.materialbrowser.data.BrowsingFavoritesRules
import dev.sk2andy.materialbrowser.data.CanonicalWebUrl
import dev.sk2andy.materialbrowser.data.FavoriteFaviconRepository
import dev.sk2andy.materialbrowser.data.FavoriteFolderIconStore
import dev.sk2andy.materialbrowser.data.FavoriteMutation
import dev.sk2andy.materialbrowser.data.FavoriteUndoRules
import dev.sk2andy.materialbrowser.data.FaviconRepository
import dev.sk2andy.materialbrowser.data.HistoryClearRequest
import dev.sk2andy.materialbrowser.data.HistoryEntry
import dev.sk2andy.materialbrowser.data.HistoryRecordingMode
import dev.sk2andy.materialbrowser.data.InactiveTabLifetime
import dev.sk2andy.materialbrowser.data.DownloadManagerMode
import dev.sk2andy.materialbrowser.data.DownloadRepository
import dev.sk2andy.materialbrowser.data.ExistingDownload
import dev.sk2andy.materialbrowser.data.GreasyForkDownloadResult
import dev.sk2andy.materialbrowser.data.GreasyForkInstall
import dev.sk2andy.materialbrowser.data.SafeDownloadValues
import dev.sk2andy.materialbrowser.data.PermissionRadarStore
import dev.sk2andy.materialbrowser.data.PendingCandyTrailRedaction
import dev.sk2andy.materialbrowser.data.ProfileWallpaperStore
import dev.sk2andy.materialbrowser.constellations.ConstellationPageExtraction
import dev.sk2andy.materialbrowser.data.ConstellationRepository
import dev.sk2andy.materialbrowser.data.RecallRepository
import dev.sk2andy.materialbrowser.data.SiteCapsuleIconStore
import dev.sk2andy.materialbrowser.data.SiteCapsuleStore
import dev.sk2andy.materialbrowser.data.SnoozeRestoreRules
import dev.sk2andy.materialbrowser.data.SnoozePurposeRules
import dev.sk2andy.materialbrowser.data.SnoozeRules
import dev.sk2andy.materialbrowser.data.SnoozeMutationRules
import dev.sk2andy.materialbrowser.data.SnoozeRuntimeRegistry
import dev.sk2andy.materialbrowser.data.SnoozeScheduler
import dev.sk2andy.materialbrowser.data.SnoozeUndoRules
import dev.sk2andy.materialbrowser.data.SnoozeUndoToken
import dev.sk2andy.materialbrowser.data.SnoozeWakeNotifier
import dev.sk2andy.materialbrowser.data.SnoozedTab
import dev.sk2andy.materialbrowser.data.SnoozedTabStore
import dev.sk2andy.materialbrowser.data.TabAutoSortingRules
import dev.sk2andy.materialbrowser.data.ClosedTabUndoRules
import dev.sk2andy.materialbrowser.data.ClosedTabUndoToken
import dev.sk2andy.materialbrowser.data.TabDeletionRules
import dev.sk2andy.materialbrowser.data.TabDuplicateRules
import dev.sk2andy.materialbrowser.data.TabPinningRules
import dev.sk2andy.materialbrowser.data.TabReorderingRules
import dev.sk2andy.materialbrowser.data.TabStackRules
import dev.sk2andy.materialbrowser.data.TabWebViewStateRepository
import dev.sk2andy.materialbrowser.data.TabPreviewRepository
import dev.sk2andy.materialbrowser.data.TabPreviewCaptureRules
import dev.sk2andy.materialbrowser.data.TabPreviewQuality
import dev.sk2andy.materialbrowser.data.TabRetentionRules
import dev.sk2andy.materialbrowser.data.TabOverviewMode
import dev.sk2andy.materialbrowser.data.GeckoSessionStateStore
import dev.sk2andy.materialbrowser.data.ToppingCatalogRefreshResult
import dev.sk2andy.materialbrowser.data.ToppingCatalogRepository
import dev.sk2andy.materialbrowser.data.ToppingDownloadResult
import dev.sk2andy.materialbrowser.data.UserScriptRepository
import dev.sk2andy.materialbrowser.data.sync.AndroidSyncCacheStore
import dev.sk2andy.materialbrowser.data.sync.AndroidSyncSettingsStore
import dev.sk2andy.materialbrowser.data.sync.AndroidSyncVaultStore
import dev.sk2andy.materialbrowser.data.sync.CandySyncRepository
import dev.sk2andy.materialbrowser.data.sync.MozillaSyncRepository
import dev.sk2andy.materialbrowser.reader.ReaderExtractionFailure
import dev.sk2andy.materialbrowser.reader.ReaderExtractionParser
import dev.sk2andy.materialbrowser.reader.ReaderExtractionResult
import dev.sk2andy.materialbrowser.reader.ReaderLibraryRepository
import dev.sk2andy.materialbrowser.shared.browser.BrowserTabOverviewLayoutRules
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineCommand
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineCommandType
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineCommands
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineEvent
import dev.sk2andy.materialbrowser.shared.browser.AddressBarLongPressAction
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineEventType
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineFailureKind
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuEntry
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuLayout
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuBottomSheetContentLayout
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuLayoutRules
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuBottomSheetToolbarRules
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuPresentation
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuLocation
import dev.sk2andy.materialbrowser.recall.RecallExtractionIdentity
import dev.sk2andy.materialbrowser.recall.RecallMatch
import dev.sk2andy.materialbrowser.recall.RecallRules
import dev.sk2andy.materialbrowser.sync.SyncConnectionSettings
import dev.sk2andy.materialbrowser.sync.SyncDeviceIconCatalog
import dev.sk2andy.materialbrowser.sync.SyncEnrollmentOutcome
import dev.sk2andy.materialbrowser.sync.SyncPendingMutation
import dev.sk2andy.materialbrowser.sync.SyncProfile
import dev.sk2andy.materialbrowser.sync.SyncRepositoryState
import dev.sk2andy.materialbrowser.sync.SyncTab
import dev.sk2andy.materialbrowser.sync.MozillaSyncRules
import dev.sk2andy.materialbrowser.sync.MozillaSyncState
import dev.sk2andy.materialbrowser.sync.MozillaSyncStatus
import dev.sk2andy.materialbrowser.sync.MozillaSyncTab
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private class PendingGeckoPreviewCapture(
    val tabId: String,
    val session: AndroidBrowserEngineSessionPort,
    val view: View,
    val pageUrl: String,
    val navigationGeneration: Int,
    val previewEpoch: Int,
    onComplete: () -> Unit,
    var acceptAfterDeparture: Boolean,
) {
    // Both engines capture the renderer itself. Swiping moves it within the window.
    val viewWidthPx = view.width
    val viewHeightPx = view.height
    val completionCallbacks = mutableListOf(onComplete)
    var capture: BrowserEnginePreviewCapture? = null
    var timeout: Runnable? = null
    var uiCompleted = false
    var expired = false
}

internal data class FullscreenVideoState(
    val tabId: String,
    val minimizedByUser: Boolean,
    val sourceRevision: Int,
    val source: FullscreenVideoSource,
    val host: FullscreenVideoHost,
)

internal enum class FullscreenVideoSource {
    GeckoView,
}

internal enum class FullscreenVideoHost {
    BrowserViewport,
    Overlay,
}

internal sealed interface UserScriptSaveOutcome {
    data object Saved : UserScriptSaveOutcome
    data object LimitReached : UserScriptSaveOutcome
    data object Missing : UserScriptSaveOutcome
    data object PersistenceFailed : UserScriptSaveOutcome
    data class Rejected(val reason: UserScriptRejectionReason) : UserScriptSaveOutcome
    data class DependencyFailed(
        val reason: UserScriptDependencyFailureReason,
    ) : UserScriptSaveOutcome
}

private class GeckoMediaPresentation(
    val tabId: String,
    val session: AndroidBrowserEngineSessionPort,
    val view: View,
    val inlineVideoIdentity: GeckoInlineVideoIdentity?,
    var minimizedByUser: Boolean,
)

private data class InlineVideoGestureHapticOwner(
    val tabId: String,
    val session: AndroidBrowserEngineSessionPort,
    val navigationGeneration: Int,
    val identity: GeckoInlineVideoIdentity,
)

private class PendingMediaLayoutRestoration(
    val request: MediaLayoutRestorationGate.Request,
    val view: View,
    val restore: (acceptCompletion: () -> Boolean) -> Unit,
) {
    var started = false
}

private data class FindInPageSession(
    val id: Long,
    val tabId: String,
    val geckoSession: AndroidBrowserEngineSessionPort? = null,
    val navigationGeneration: Int,
) {
    init {
        require(geckoSession != null)
    }
}

private data class GeckoViewBinding(
    val tabId: String,
    val session: AndroidBrowserEngineSessionPort,
    val view: View,
)

private data class StoppedBrowserEngineNavigation(
    val session: AndroidBrowserEngineSessionPort,
    val url: String,
    val waitsForViewport: Boolean,
)

private class PendingBrowserEngineLoadRequest(
    val session: AndroidBrowserEngineSessionPort,
    val url: String,
)

private class PendingInitialBrowserEngineNavigation(
    val session: AndroidBrowserEngineSessionPort,
    val command: BrowserEngineCommand?,
    val extensionUrl: String? = null,
    val expectedUrl: String? = command?.address,
) {
    private var observedView: View? = null
    private var layoutListener: View.OnLayoutChangeListener? = null
    private var attachListener: View.OnAttachStateChangeListener? = null
    private var preDrawListener: OneShotPreDrawListener? = null

    fun observeLayout(view: View, onLayout: (View) -> Unit) {
        stopObservingLayout()
        val listener = View.OnLayoutChangeListener { changedView, _, _, _, _, _, _, _, _ ->
            onLayout(changedView)
        }
        fun observeNextDraw(attachedView: View) {
            preDrawListener?.removeListener()
            preDrawListener = OneShotPreDrawListener.add(attachedView) {
                preDrawListener = null
                onLayout(attachedView)
            }
        }
        val attachmentListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(attachedView: View) {
                observeNextDraw(attachedView)
            }

            override fun onViewDetachedFromWindow(detachedView: View) {
                preDrawListener?.removeListener()
                preDrawListener = null
            }
        }
        observedView = view
        layoutListener = listener
        attachListener = attachmentListener
        view.addOnLayoutChangeListener(listener)
        view.addOnAttachStateChangeListener(attachmentListener)
        if (view.isAttachedToWindow) observeNextDraw(view)
        if (view.isLaidOut && !view.isLayoutRequested) onLayout(view)
    }

    fun stopObservingLayout() {
        val view = observedView
        val listener = layoutListener
        if (view != null && listener != null) view.removeOnLayoutChangeListener(listener)
        attachListener?.let { attached -> view?.removeOnAttachStateChangeListener(attached) }
        preDrawListener?.removeListener()
        preDrawListener = null
        observedView = null
        layoutListener = null
        attachListener = null
    }
}

private data class TabFaviconFetchAttempt(
    val session: AndroidBrowserEngineSessionPort,
    val pageUrl: String,
    val navigationGeneration: Int,
    val faviconEpoch: Int,
) {
    val cancelled = AtomicBoolean(false)
}

private data class PendingNativePopupNavigation(
    val session: AndroidBrowserEngineSessionPort,
    val url: String,
)

private data class PendingGeckoViewAttach(
    val token: Any,
    val onContentPresented: ((String) -> Unit)?,
    val backdropCaptureEnabled: Boolean,
)

private data class PendingMemorySessionCheck(
    val tabId: String,
    val session: AndroidBrowserEngineSessionPort,
    val generation: Long,
    val navigationGeneration: Int?,
    val documentGeneration: Long?,
    val lastAccess: Long?,
    val accessSequence: Long?,
    val isBackground: Boolean,
    val nowElapsedRealtime: Long,
    val attempt: Int = 1,
) {
    var timeout: Runnable? = null
    var retry: Runnable? = null
}

internal data class BrowserActivityResultIdentity(
    val tabId: String,
    val session: AndroidBrowserEngineSessionPort,
    val navigationGeneration: Int,
)

private data class FirefoxExtensionOptionsTabChrome(
    val title: String,
    val initialUrl: String,
) {
    fun owns(url: String): Boolean =
        GeckoExtensionChromeRules.normalizeOptionsPageUrl(initialUrl, url) != null

    companion object {
        fun create(title: String, url: String): FirefoxExtensionOptionsTabChrome? {
            val normalizedUrl = GeckoExtensionChromeRules.normalizeOptionsPageUrl(url, url)
                ?: return null
            return FirefoxExtensionOptionsTabChrome(
                title = title,
                initialUrl = normalizedUrl,
            )
        }
    }
}

private data class GeckoLinkPeekBinding(
    val sourceTabId: String,
    val contentRevision: Long,
    val session: AndroidBrowserEngineSessionPort,
    val view: View,
    var committedUrl: String,
    val offscreenSurface: BrowserEngineOffscreenSurface? = null,
    var title: String? = null,
    var progress: Int = 0,
    var isLoading: Boolean = true,
)

private data class ExternalNavigationRollback(
    val tabId: String,
    val session: AndroidBrowserEngineSessionPort,
    val navigationGeneration: Int,
    val sourceUrl: String,
    var restoringSource: Boolean = false,
)

private data class ExternalAppNavigationRecovery(
    val session: AndroidBrowserEngineSessionPort,
    val targetUrl: String,
    val sourceTab: BrowserTab,
    val navigationGeneration: Int,
    var restored: Boolean = false,
)

private data class AutoDeAmpReplacementGuard(
    val publisherUrl: String,
    val expiresAtElapsedRealtime: Long,
)

private sealed interface ExternalAppHandoffSource {
    data class Tab(
        val tabId: String,
        val profileId: String,
        val isPrivate: Boolean,
        val session: AndroidBrowserEngineSessionPort,
        val target: BrowserEngineNavigationTarget = BrowserEngineNavigationTarget.Current,
    ) : ExternalAppHandoffSource

    data class Preview(
        val sessionId: Long,
        val generation: Int,
        val profileId: String,
        val session: AndroidBrowserEngineSessionPort,
    ) : ExternalAppHandoffSource
}

private data class PendingExternalAppHandoff(
    val match: ExternalAppHandoff,
    val source: ExternalAppHandoffSource,
)

private data class PendingExternalAppFeedback(
    val feedback: ExternalAppFeedback,
    val url: String,
    val source: ExternalAppHandoffSource,
    val sourcePageUrl: String?,
)

private data class PendingExternalAppPrompt(
    val prompt: ExternalAppPrompt,
    val requestUrl: String,
    val safeHttpUrl: String?,
    val webTargetUrl: String?,
    val source: ExternalAppHandoffSource,
    val grant: ExternalNavigationGrant?,
    val isRedirect: Boolean,
    val sourceNavigationGeneration: Int,
    val sourcePageUrl: String?,
    val sourceDocumentGeneration: Long,
    val sourceRequestGeneration: Long,
)

private enum class ExternalAppNavigationHandling {
    Automatic,
    Prompted,
    OpenedInCandy,
    Unavailable,
}

enum class BrowserGestureHapticFeedback {
    RubberbandStart,
    RubberbandStop,
    Confirm,
}

class BrowserController(
    private val activity: Activity,
    private val requestRuntimePermissions: (Set<String>) -> Unit = { permissions ->
        activity.requestPermissions(permissions.toTypedArray(), WEB_PERMISSION_REQUEST_CODE)
    },
    private val launchFileChooser: (Intent) -> Unit = { intent ->
        @Suppress("DEPRECATION")
        activity.startActivityForResult(intent, FILE_CHOOSER_REQUEST_CODE)
    },
    private val requestSnoozeNotificationPermission: () -> Unit = {},
    private val requestDownloadNotificationPermission: () -> Unit = {},
    private val onFullImmersiveModeChanged: (Boolean) -> Unit = {},
    private val onWebContentFullscreenChanged: (Boolean) -> Unit = {},
    private val onMediaStateChanged: () -> Unit = {},
    private val onInlineVideoGestureHaptic: (BrowserGestureHapticFeedback) -> Unit = {},
    private val onBrowserEngineChangeRequested: (AndroidBrowserEngineKind) -> Unit = {},
    private val profileProtectionSupported: () -> Boolean = { false },
    private val authenticateProfile: (
        ProfileAuthenticationPurpose,
        (Boolean) -> Unit,
    ) -> Unit = { _, onResult -> onResult(false) },
    private val externalApps: ExternalAppLauncher = ExternalAppLauncher(activity),
    private val capsuleWindowId: String? = null,
    private val onAmoExtensionInstallRequested: (String) -> Boolean = { false },
    private val onOpenConstellations: (String) -> Unit = { profileId ->
        activity.startActivity(
            dev.sk2andy.materialbrowser.browser.integration.ConstellationActivityContract
                .launchIntent(activity, profileId),
        )
    },
) {
    private val closeAllPrivateTabsCallback: () -> Int = ::closeAllPrivateTabs
    private val appLogPrivacyOwner = Any()

    val browserEngineKind: AndroidBrowserEngineKind =
        BrowserSessionStore(activity.applicationContext).loadAndroidBrowserEngineKind()

    private val browserEngineCapabilities = AndroidBrowserEngineRules.capabilities(browserEngineKind)

    val usesGeckoEngine: Boolean
        get() = browserEngineCapabilities.firefoxExtensions

    val isDnsOverHttpsSupported: Boolean
        get() = browserEngineCapabilities.dnsOverHttps

    val isHttpsOnlySupported: Boolean
        get() = usesGeckoEngine

    val supportsPageContentActions: Boolean
        get() = true

    private val isDomainMuteSupported: Boolean
        get() = true

    val tabs = mutableStateListOf<BrowserTab>()
    val tabStacks = mutableStateListOf<TabStack>()
    val profiles = mutableStateListOf<BrowserProfile>()
    val previews = mutableStateMapOf<String, Bitmap>()
    val favicons = mutableStateMapOf<String, Bitmap>()
    internal var historyRevision by mutableIntStateOf(0)
        private set
    private val historyRetentionListener: () -> Unit = {
        if (!destroyed) {
            historyRevision++
            applyCandyTrailRedactions(store.loadPendingCandyTrailRedactions())
            candyTrailRepository.processPendingRedactions(acknowledge = false)
        }
    }
    val favorites = mutableStateListOf<FavoriteEntry>()
    var favoriteLibrary by mutableStateOf(FavoriteLibrary())
        private set
    val favoriteFavicons = mutableStateMapOf<String, Bitmap>()
    val favoriteFolderIcons = mutableStateMapOf<String, Bitmap>()
    private val retiredFavoriteFavicons = mutableSetOf<Bitmap>()
    private var favoriteRevision = 0L
    private val favoriteLibraryUndoSnapshots = mutableMapOf<Long, FavoriteLibrary>()
    private var favoriteImportInFlight = false
    private var favoriteFaviconLoadGeneration = 0
    private var favoriteFolderIconLoadGeneration = 0
    val privacySnapshots = mutableStateMapOf<String, PrivacyXRaySnapshot>()
    val filterRules = mutableStateListOf<CandyRule>()
    private val incognitoRuleHits = mutableStateMapOf<String, Int>()
    val candyTrails = mutableStateMapOf<String, CandyTrail>()
    val snoozedTabs = mutableStateListOf<SnoozedTab>()
    val siteCapsules = mutableStateListOf<SiteCapsule>()
    internal val incomingLinkRouter by lazy {
        dev.sk2andy.materialbrowser.browser.integration.linkrouting.IncomingLinkRouter(activity, this)
    }
    internal val userScripts = mutableStateListOf<UserScript>()
    internal var toppingCatalogResult by mutableStateOf<ToppingCatalogRefreshResult?>(null)
        private set
    internal var isToppingCatalogLoading by mutableStateOf(false)
        private set
    internal val busyToppingIds = mutableStateListOf<String>()
    val contentActions = WebContentActionState()
    internal val firefoxExtensionActions = mutableStateListOf<GeckoExtensionActionState>()
    internal val selectedFirefoxExtensionOptionsTitle: String?
        get() = firefoxExtensionOptionsTabs[selectedTabId]
            ?.takeIf { chrome -> chrome.owns(selectedTab.url) }
            ?.title
    internal var firefoxExtensionPopupView by mutableStateOf<View?>(null)
        private set
    private var firefoxExtensionPopupIdentity: GeckoExtensionPopupIdentity? = null
    internal var firefoxExtensionChoice by mutableStateOf<BrowserWebPrompt?>(null)
        private set
    private var firefoxExtensionChoiceResponse: BrowserEngineWebPromptResponse? = null
    val externalDownloadManagers = mutableStateListOf<ExternalDownloadManagerApp>()
    var activeProfileWallpaperBitmap by mutableStateOf<Bitmap?>(null)
        private set
    var activeProfileTabSwitcherWallpaperBitmap by mutableStateOf<Bitmap?>(null)
        private set

    private var selectedTabIdState by mutableStateOf("")
    var selectedTabId: String
        get() = selectedTabIdState
        private set(value) {
            if (selectedTabIdState == value) return
            addressBarSwipeOrder = null
            if (restorationPreviewTabId != null && restorationPreviewTabId != value) invalidateRestorationPreview()
            if (findInPageState?.tabId != value) closeFindInPage()
            compactAddressBarAfterLoadTabId = null
            selectedTabIdState = value
            geckoMediaPresentation
                ?.takeIf { presentation ->
                    presentation.tabId != value &&
                        tabs.firstOrNull { it.id == presentation.tabId }?.isIncognito == true
                }
                ?.let { clearGeckoMediaPresentation() }
        }
    var activeProfileId by mutableStateOf(DEFAULT_PROFILE_ID)
        private set
    var profilesEnabled by mutableStateOf(true)
        private set
    var isProfileProtectionSupported by mutableStateOf(profileProtectionSupported())
        private set
    var lockedProfileIds by mutableStateOf<Set<String>>(emptySet())
        private set
    val isActiveProfileLocked: Boolean
        get() = activeProfileId in lockedProfileIds
    val hasProtectedProfiles: Boolean
        get() = localBrowserProfiles.any { it.protection != null }
    val canLeaveLockedProfile: Boolean
        get() = isActiveProfileLocked && profiles.any { profile ->
            profile.id != activeProfileId && profile.id !in lockedProfileIds
        }
    private var profileAuthenticationInFlight = false
    private var profileLockGeneration = 0L
    var blockerSettings by mutableStateOf(BlockerSettings())
        private set
    var inactiveTabLifetime by mutableStateOf(InactiveTabLifetime.Never)
        private set
    var lastActiveTabTimeoutMinutes by mutableIntStateOf(0)
        private set
    private var lastActiveTabBackground: TabRetentionRules.BackgroundSelection? = null
    private var lastActiveTabProtectedOnStop = false
    var residentTabLimit by mutableIntStateOf(BrowserSessionResidencyRules.DEFAULT_LIMIT)
        private set
    var searchEngine by mutableStateOf(SearchEngine.Google)
        private set
    var searchShortcuts by mutableStateOf<List<SearchShortcut>>(emptyList())
        private set
    var pageTranslationProvider by mutableStateOf(PageTranslationProvider.Google)
        private set
    private val customWorkflowRuntime by lazy { BrowserCustomWorkflowRuntime(activity, this) }
    internal val customWorkflowConfiguration get() = customWorkflowRuntime.configuration
    internal val customWorkflowRunState get() = customWorkflowRuntime.runState
    internal val pendingCustomWorkflowReader get() = customWorkflowRuntime.readerRequest
    internal val canRunCustomWorkflow: Boolean
        get() = !destroyed && isActivityResumed && externalLinkPreviewState == null &&
            !isSyncedProfile(selectedTab.profileId) && !isSessionEphemeralTab(selectedTabId)

    internal fun updateCustomWorkflowConfiguration(
        configuration: CustomWorkflowConfiguration,
        onResult: (Boolean) -> Unit = {},
    ) = customWorkflowRuntime.update(configuration, onResult)

    internal fun runCustomWorkflow(id: String, inputUrl: String? = null, previewView: View? = null) =
        customWorkflowRuntime.run(id, inputUrl, previewView)

    internal fun cancelCustomWorkflow() = customWorkflowRuntime.cancel()
    internal fun dismissCustomWorkflowResult() = customWorkflowRuntime.dismissResult()
    internal fun consumeCustomWorkflowReader() = customWorkflowRuntime.consumeReader()

    var linkLongPressAction by mutableStateOf(LinkLongPressAction.LinkPeek)
        private set
    var linkPeekSwipeAction by mutableStateOf(LinkPeekSwipeAction.OpenBackground)
        private set
    var linkPeekTabsNextToCurrentEnabled by mutableStateOf(false)
        private set
    var addressBarLongPressAction by mutableStateOf(AddressBarLongPressAction.Default)
        private set
    var searxngSettings by mutableStateOf(SearxngSettings())
        private set
    var isSearchEnginePickerVisible by mutableStateOf(false)
        private set
    var isAiModeToggleVisible by mutableStateOf(false)
        private set
    var isStatusBarScrollEnabled by mutableStateOf(false)
        private set
    var statusBarScrollTargetWidthPercent by mutableIntStateOf(
        StatusBarScrollRules.DEFAULT_TARGET_WIDTH_PERCENT,
    )
        private set
    var isRecallEnabled by mutableStateOf(false)
        private set
    internal var historyRetentionDays by mutableIntStateOf(0)
        private set
    internal var historyRecordingMode by mutableStateOf(HistoryRecordingMode.Enabled)
        private set
    var searchSuggestionProvider by mutableStateOf(defaultSearchSuggestionProvider())
        private set
    var isHistorySuggestionsEnabled by mutableStateOf(true)
        private set
    var dismissResistancePercent by mutableIntStateOf(40)
        private set
    var tabOverviewMode by mutableStateOf(TabOverviewMode.Hero)
        private set
    var tabOverviewGridColumns by mutableIntStateOf(BrowserTabOverviewLayoutRules.AUTO_GRID_COLUMNS)
        private set
    var tabStackFolderMode by mutableStateOf(TabOverviewMode.Grid)
        private set
    var tabListStartsAtBottom by mutableStateOf(false)
        private set
    var newTabsInCurrentStackEnabled by mutableStateOf(false)
        private set
    var isNewTabAddressFocusEnabled by mutableStateOf(true)
        private set
    var autoCreateLinkStacksEnabled by mutableStateOf(false)
        private set

    var automaticTabSortingEnabled by mutableStateOf(false)
        private set
    var isClosedTabUndoEnabled by mutableStateOf(false)
        private set
    internal var closedTabUndoOffer by mutableStateOf<ClosedTabUndoToken?>(null)
        private set
    private var closedTabUndoTrail: CandyTrail? = null
    private var closedTabUndoPreview: Bitmap? = null
    private var closedTabUndoFavicon: Bitmap? = null
    private var closedTabUndoStack: TabStack? = null
    private var closedTabUndoStackAfterClose: TabStack? = null
    private val closedTabUndoExpiry = Runnable { dismissClosedTabUndo() }
    var addressBarDockPlacement by mutableStateOf<AddressBarDockPlacement?>(null)
        private set
    private var lastAddressBarDockPlacement = AddressBarDockPlacement.Default
    val lastAddressBarDockEdge: AddressBarDockEdge
        get() = lastAddressBarDockPlacement.edge
    val isAddressBarDocked: Boolean
        get() = addressBarDockPlacement != null
    var isAddressBarDockingEnabled by mutableStateOf(true)
        private set
    var isExternalLinkPreviewEnabled by mutableStateOf(false)
        private set
    var externalLinkPreviewProfileId by mutableStateOf<String?>(null)
        private set
    val externalLinkPreviewProfiles: List<BrowserProfile>
        get() = localBrowserProfiles.filter { it.id !in lockedProfileIds }
    var externalAppLinkHandling by mutableStateOf(ExternalAppLinkHandling.Default)
        private set
    var externalAppPrompt by mutableStateOf<ExternalAppPrompt?>(null)
        private set
    var externalAppSiteExceptions by mutableStateOf<List<String>>(emptyList())
        private set
    internal var externalAppFeedback by mutableStateOf<ExternalAppFeedback?>(null)
        private set
    var addressBarActionLayout by mutableStateOf(AddressBarActionLayout.Default)
        private set
    var browserMenuLayout by mutableStateOf(BrowserMenuLayout.Default)
        private set
    var linkPeekActionLayout by mutableStateOf(LinkPeekActionLayout.Default)
        private set
    internal var findInPageState by mutableStateOf<FindInPageState?>(null)
        private set
    private var findInPageSession: FindInPageSession? = null
    private var nextFindInPageSessionId = 0L
    var isFullImmersiveModeEnabled by mutableStateOf(false)
        private set
    var isAddressBarSwipeModeEnabled by mutableStateOf(false)
        private set
    var isHideAddressBarOnScrollEnabled by mutableStateOf(false)
        private set
    var isCompactAddressBarAfterLoadEnabled by mutableStateOf(false)
        private set
    var isStartupAnimationEnabled by mutableStateOf(true)
        private set
    var startupAddressFocusMode by mutableStateOf(StartupAddressFocusMode.Default)
        private set
    var isHttpPasswordAutofillEnabled by mutableStateOf(false)
        private set
    var isFavoriteLaunchAnimationEnabled by mutableStateOf(true)
        private set
    internal var favoriteAnimationSpeed by mutableStateOf(FavoriteAnimationSpeed.Default)
        private set
    var homePageSettings by mutableStateOf(HomePageSettings())
        private set

    var isOpenHomeOnStartupEnabled by mutableStateOf(false)
        private set
    var isScrollBarEnabled by mutableStateOf(false)
        private set
    internal var scrollBarRefreshNonce by mutableIntStateOf(0)
        private set
    var isVideoAutoplayBlocked by mutableStateOf(false)
        private set
    var inlineMediaPlayerMode by mutableStateOf(InlineMediaPlayerMode.Default)
        private set
    var inlineMediaPlayerSeekSettings by mutableStateOf(InlineMediaPlayerSeekSettings())
        private set
    val isInlineMediaPlayerEnabled: Boolean
        get() = InlineMediaPlayerModeRules.supportsInlinePresentation(inlineMediaPlayerMode)
    private var inlineMediaPlayerOpenPending by mutableStateOf(false)
    private var inlineMediaPlayerOpenGeneration = 0L
    private var inlineMediaPlayerOpenSession: AndroidBrowserEngineSessionPort? = null
    var webRtcProtectionMode by mutableStateOf(WebRtcProtectionMode.Default)
        private set
    var privacySignalSettings by mutableStateOf(PrivacySignalSettings.Default)
        private set
    var isAutoDeAmpEnabled by mutableStateOf(true)
        private set
    var dnsOverHttpsSettings by mutableStateOf(DnsOverHttpsRules.Default)
        private set
    var httpsOnlyMode by mutableStateOf(HttpsOnlyMode.Default)
        private set
    var externalLinkPreviewState by mutableStateOf<ExternalLinkPreviewState?>(null)
        private set
    var appearanceSettings by mutableStateOf(AppearanceSettings())
        private set
    var downloadSettings by mutableStateOf(BrowserDownloadSettings())
        private set
    var developerSettings by mutableStateOf(DeveloperSettings())
        private set
    private val browserChromeScrollDispatchModeSelection = AtomicReference(
        BrowserChromeScrollDispatchModeSelection(
            mode = BrowserChromeScrollDispatchMode.Default,
        ),
    )
    var isDeveloperOptionsUnlocked by mutableStateOf(false)
        private set
    var isInputDiagnosticsEnabled by mutableStateOf(
        BrowserInputDiagnostics.isSessionEnabled,
    )
        private set
    var pendingDownloadChoice by mutableStateOf<PendingDownloadChoice?>(null)
        private set
    internal var greasyForkInstallPrompt by mutableStateOf<GreasyForkInstallPrompt?>(null)
        private set
    var isDefaultBrowser by mutableStateOf(false)
        private set
    var isOnline by mutableStateOf(true)
        private set
    private val connectivityMonitor = BrowserConnectivityMonitor(
        context = activity.applicationContext,
        onOnlineChanged = { isOnline = it },
    )
    var activeCapsuleId by mutableStateOf<String?>(null)
        private set
    var engineViewRevision by mutableIntStateOf(0)
        private set
    var permissionPrompt by mutableStateOf<PermissionPrompt?>(null)
        private set
    var httpAuthPrompt by mutableStateOf<HttpAuthPrompt?>(null)
        private set
    var webPrompt by mutableStateOf<BrowserWebPrompt?>(null)
        private set
    internal var fullscreenVideoState by mutableStateOf<FullscreenVideoState?>(null)
        private set
    internal var castMediaCandidate by mutableStateOf<CastMediaCandidate?>(null)
        private set
    val isProfileIsolationSupported: Boolean
        get() = isProfileIsolationSupportedState
    private var isProfileIsolationSupportedState by mutableStateOf(true)

    val canOpenLinkInPrivate: Boolean
        get() = isProfileIsolationSupported && !isSyncedProfile(activeProfileId)
    val isVideoAutoplayBlockingSupported: Boolean
        get() = isVideoAutoplayBlockingSupportedState
    private var isVideoAutoplayBlockingSupportedState by mutableStateOf(true)

    val isInlineMediaPlayerSupported: Boolean
        get() = usesGeckoEngine

    val isHttpPasswordAutofillSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            browserEngineCapabilities.insecureHttpPasswordManagerSelection

    val isUserScriptSupported: Boolean
        get() = isUserScriptSupportedState
    private var isUserScriptSupportedState by mutableStateOf(false)

    val activeSiteCapsule: SiteCapsule?
        get() = activeCapsuleId?.let { id -> siteCapsules.firstOrNull { it.id == id } }
    val isCapsulePinningSupported: Boolean
        get() = capsuleShortcuts.isPinningSupported()
    val canCreateSiteCapsule: Boolean
        get() = SiteCapsuleRules.canCreate(siteCapsules.size)
    val selectedFavicon: Bitmap?
        get() = favicons[selectedTabId]
    private val bottomBarCompactStates = mutableStateMapOf<String, Boolean>()
    private var compactAddressBarAfterLoadTabId by mutableStateOf<String?>(null)
    val isBottomBarCompactFromLoad: Boolean
        get() = compactAddressBarAfterLoadTabId == selectedTabId
    private val browserChromeScrollStates = mutableMapOf<String, BrowserChromeScrollState>()

    val isBottomBarCompact: Boolean
        get() = bottomBarCompactStates[selectedTabId] == true

    internal val selectedWebContentTopBarState: WebContentTopBarState?
        get() {
            if (developerSettings.forceSafeAreaFallback) return null
            val current = webContentTopBarStates[selectedTabId]
            val state = if (current?.appearanceReported == true || selectedWebContentStatusBarBackdrop != null) {
                current
            } else {
                // A remembered native margin disables CSS discovery, including its initial color report.
                val tab = selectedTab
                webContentSafeAreaSession.appearance(tab, pageUrls[tab.id] ?: tab.url)
                    ?.let(::WebContentTopBarState) ?: current
            }
            return state?.takeUnless { usesNativeSafeArea(selectedTabId) }
        }

    internal val selectedWebContentStatusBarBackdrop: WebContentStatusBarAppearance?
        get() = webContentStatusBarBackdrops[selectedTabId]

    internal val isInlineMediaPlayerPresented: Boolean
        get() = geckoMediaStates[selectedTabId]?.isInlineVideoPresented == true

    internal val isSelectedWebContentFullscreen: Boolean
        get() = selectedTabId in browserEngineContentFullscreenTabIds

    internal val isSelectedLandscapeWebContentVideo: Boolean
        get() {
            if (usesGeckoEngine || !isSelectedWebContentFullscreen) return false
            val media = geckoMediaStates[selectedTabId] ?: return false
            return media.isActive &&
                media.isFullscreen &&
                media.videoTrackCount > 0 &&
                media.videoWidth > media.videoHeight
        }

    internal val isPictureInPictureEligible: Boolean
        get() = usesGeckoEngine && GeckoPictureInPictureRules.isEligible(
            state = geckoMediaStates[selectedTabId],
            isPrivate = selectedTab.isIncognito,
            isSelectedTab = true,
        )

    private val canStartInlineMediaPlayer: Boolean
        get() {
            val presentation = geckoMediaPresentation
            val compatibleFullscreenPresentation = presentation != null &&
                presentation.tabId == selectedTabId &&
                presentation.inlineVideoIdentity == null &&
                selectedTabId in browserEngineContentFullscreenTabIds
            return isInlineMediaPlayerSupported &&
                InlineMediaPlayerModeRules.isEnabled(inlineMediaPlayerMode) &&
                !inlineMediaPlayerOpenPending &&
                (presentation == null || compatibleFullscreenPresentation) &&
                isActivityResumed &&
                externalLinkPreviewState == null &&
                !isActiveProfileLocked &&
                !selectedTab.isIncognito &&
                geckoMediaStates[selectedTabId]?.isInlineVideoPresented != true
        }

    internal val canOpenInlineMediaPlayer: Boolean
        get() = canStartInlineMediaPlayer &&
            selectedTabId in inlineMediaPlayerReadyTabIds

    internal val pictureInPictureAspectRatio: FullscreenVideoAspectRatio
        get() {
            val mediaTabId = pictureInPictureOwnerTabId ?: selectedTabId
            val state = geckoMediaStates[mediaTabId]
            val usesFullscreenMetadata = GeckoPictureInPictureRules.isFullscreenVideo(state)
            return FullscreenVideoRules.pictureInPictureAspectRatio(
                videoWidth = if (usesFullscreenMetadata) {
                    state?.videoWidth ?: 0
                } else {
                    state?.inlineVideoWidth ?: 0
                },
                videoHeight = if (usesFullscreenMetadata) {
                    state?.videoHeight ?: 0
                } else {
                    state?.inlineVideoHeight ?: 0
                },
            )
        }

    internal val systemMediaState: BrowserMediaState?
        get() = geckoSystemMediaState()?.takeUnless { media ->
            tabs.firstOrNull { tab -> tab.id == media.tabId }
                ?.profileId
                ?.let(lockedProfileIds::contains) == true
        }

    /**
     * Current memory-only Media3 publication. A captured background owner remains selected until
     * it ends or is invalidated; a PiP owner may explicitly preempt it.
     */
    internal fun media3Publication(
        traceSource: String = "BrowserController.media3Publication",
    ): GeckoMediaPlaybackPublication? {
        if (media3InvalidationPending) {
            media3InvalidationPending = false
            BrowserMediaLifecycleTrace.record(
                source = traceSource,
                action = "publication-null:invalidation-pending",
            )
            return null
        }
        val pictureInPictureTabId = pictureInPictureOwnerTabId
            ?.takeIf { isInPictureInPicture || pictureInPictureTransitionPending }
        if (pictureInPictureTabId == null && media3PictureInPictureActive) {
            media3PictureInPictureActive = false
            media3CapturedOwner = media3BackgroundOwner?.takeIf(::isCurrentMedia3Owner)
            media3BackgroundOwner = null
            media3PictureInPictureRestorePending = true
        }
        val owner = when {
            pictureInPictureTabId != null -> {
                val pictureInPictureOwner = media3OwnerFor(pictureInPictureTabId)
                if (pictureInPictureOwner != null && pictureInPictureOwner != media3CapturedOwner) {
                    media3BackgroundOwner = media3CapturedOwner?.takeIf(::isCurrentMedia3Owner)
                }
                media3PictureInPictureActive = true
                pictureInPictureOwner
            }
            media3CapturedOwner?.let(::isCurrentMedia3Owner) == true -> media3CapturedOwner
            else -> media3OwnerFor(selectedTabId)
        } ?: run {
            media3CapturedOwner = null
            BrowserMediaLifecycleTrace.record(
                source = traceSource,
                action = "publication-null:no-current-owner",
            )
            return null
        }
        val tab = tabs.firstOrNull { candidate -> candidate.id == owner.tabId } ?: run {
            BrowserMediaLifecycleTrace.record(
                source = traceSource,
                action = "publication-null:owner-tab-missing",
                owner = owner,
            )
            return null
        }
        val state = geckoMediaStates[owner.tabId]?.takeIf(GeckoMediaSessionState::isActive)
            ?: run {
                if (media3CapturedOwner == owner) media3CapturedOwner = null
                BrowserMediaLifecycleTrace.record(
                    source = traceSource,
                    action = "publication-null:media-inactive",
                    owner = owner,
                )
                return null
            }
        val systemState = geckoMediaStateForSystem(owner.tabId, state) ?: run {
            BrowserMediaLifecycleTrace.record(
                source = traceSource,
                action = "publication-null:system-state-rejected",
                owner = owner,
            )
            return null
        }
        val snapshot = GeckoMediaPlaybackRules.snapshot(
            state = systemState,
            owner = owner,
        ) ?: run {
            BrowserMediaLifecycleTrace.record(
                source = traceSource,
                action = "publication-null:snapshot-rejected",
                owner = owner,
            )
            return null
        }
        media3CapturedOwner = owner
        return GeckoMediaPlaybackPublication(
            snapshot = snapshot,
            isPrivate = tab.isIncognito,
            isProfileLocked = tab.profileId in lockedProfileIds ||
                GuestBubbleSessionStore(activity).isLocked(),
            isAppDataTransferActive = AppDataTransferLock.isActive(activity),
            isPictureInPictureOwner = pictureInPictureTabId == owner.tabId,
        ).also { publication ->
            BrowserMediaLifecycleTrace.record(
                source = traceSource,
                action = "publication",
                publication = publication,
            )
        }
    }

    internal fun consumeMedia3PictureInPictureRestore(): Boolean =
        media3PictureInPictureRestorePending.also { media3PictureInPictureRestorePending = false }

    internal fun consumeMedia3NavigationReplace(): Boolean =
        media3NavigationReplacePending.also { media3NavigationReplacePending = false }

    internal val mayStartMedia3Service: Boolean
        get() = isActivityResumed && !destroyed

    /** Routes a Media3 transport request only to its exact, still-live Gecko owner. */
    internal fun executeMedia3Command(
        owner: GeckoMediaPlaybackOwner,
        command: GeckoMediaPlaybackCommand,
    ) {
        val pictureInPictureOwner = pictureInPictureOwnerTabId
            ?.takeIf { isInPictureInPicture || pictureInPictureTransitionPending }
            ?.let(::media3OwnerFor)
        if (
            !isCurrentMedia3Owner(owner) ||
            !BrowserMedia3CommandOwnerRules.accepts(
                owner = owner,
                capturedOwner = media3CapturedOwner,
                pictureInPictureOwner = pictureInPictureOwner,
            )
        ) {
            return
        }
        val state = geckoMediaStates[owner.tabId]?.takeIf(GeckoMediaSessionState::isActive) ?: return
        val session = browserEngineSessions[owner.tabId] ?: return
        when (command) {
            GeckoMediaPlaybackCommand.Play -> {
                if (pictureInPictureOwnerTabId == owner.tabId && isInPictureInPicture) {
                    pictureInPicturePlaybackExpected = true
                    resumePictureInPicturePlayback()
                } else {
                    session.executeMediaCommand(GeckoMediaCommand.Play)
                }
            }

            GeckoMediaPlaybackCommand.Pause -> {
                pictureInPicturePlaybackExpected = false
                pictureInPicturePlaybackRetryGeneration++
                session.setPictureInPicturePlaybackExpected(false)
                session.executeMediaCommand(GeckoMediaCommand.Pause)
            }

            GeckoMediaPlaybackCommand.Stop -> {
                pictureInPicturePlaybackExpected = false
                pictureInPicturePlaybackRetryGeneration++
                session.setPictureInPicturePlaybackExpected(false)
                session.executeMediaCommand(GeckoMediaCommand.Stop)
            }

            is GeckoMediaPlaybackCommand.Seek -> state.durationMillis?.let { duration ->
                session.seekMedia(command.positionMillis.coerceIn(0L, duration))
            }
        }
    }

    @VisibleForTesting
    internal fun reportSelectedGeckoMediaStateForTesting(state: GeckoMediaSessionState) {
        check(usesGeckoEngine)
        reportSelectedBrowserEngineMediaStateForTesting(state)
    }

    @VisibleForTesting
    internal fun reportSelectedBrowserEngineMediaStateForTesting(state: GeckoMediaSessionState) {
        val session = browserEngineSessionFor(selectedTabId)
        onGeckoMediaState(selectedTabId, session, state)
    }

    @VisibleForTesting
    internal fun reportSelectedGeckoFullscreenStateForTesting(fullscreen: Boolean) {
        check(usesGeckoEngine)
        reportSelectedBrowserEngineFullscreenStateForTesting(fullscreen)
    }

    @VisibleForTesting
    internal fun reportSelectedBrowserEngineFullscreenStateForTesting(fullscreen: Boolean) {
        val session = browserEngineSessionFor(selectedTabId)
        onGeckoFullscreenState(selectedTabId, session, fullscreen)
    }

    @VisibleForTesting
    internal fun geckoFullscreenDebugStateForTesting(tabId: String): String {
        val media = geckoMediaStates[tabId]
        return "mediaActive=${media?.isActive}, mediaPlaying=${media?.isPlaying}, " +
            "mediaFullscreen=${media?.isFullscreen}, videoTracks=${media?.videoTrackCount}, " +
            "videoSize=${media?.videoWidth}x${media?.videoHeight}, " +
            "contentFullscreen=${tabId in browserEngineContentFullscreenTabIds}, " +
            "presentation=${geckoMediaPresentation?.tabId}, selected=$selectedTabId"
    }

    @VisibleForTesting
    fun selectedGeckoViewForTesting(): View? = geckoViewBindings.values
        .firstOrNull { binding -> binding.tabId == selectedTabId }
        ?.view

    @VisibleForTesting
    internal fun selectedBrowserBackdropBlurRegionForTesting(): BrowserBackdropBlurRegion? =
        selectedBrowserBackdropBlurRegion

    /** Returns the selected renderer even before Compose has attached its host. */
    @VisibleForTesting
    internal fun selectedBrowserEngineViewForTesting(): View? =
        selectedGeckoViewForTesting()
            ?: if (usesGeckoEngine) {
                null
            } else {
                browserEngineSessionFor(selectedTabId).createView(activity)
            }

    /** Routes a semantic Gecko content-target callback through normal Link Peek handling. */
    @VisibleForTesting
    internal fun dispatchSelectedGeckoContentTargetForTesting(target: WebContentTarget) {
        check(usesGeckoEngine)
        browserEngineSessionFor(selectedTabId).dispatchContentTargetForTesting(target)
    }

    @VisibleForTesting
    fun hasPendingFileChooserForTesting(): Boolean = pendingFileChooser != null

    @VisibleForTesting
    fun detectFederatedLoginForTesting(requestUrl: String) {
        val context = protectionRequestContexts[selectedTabId] ?: return
        detectFederatedLoginRequest(selectedTabId, requestUrl, context)
    }

    @VisibleForTesting
    fun detectCaptchaForTesting(requestUrl: String) {
        val context = protectionRequestContexts[selectedTabId] ?: return
        detectCaptchaRequest(selectedTabId, requestUrl, context)
    }

    @VisibleForTesting
    fun acceptsThirdPartyCookiesForTesting(tabId: String = selectedTabId): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        return PrivacyPolicyRules.acceptsThirdPartyCookies(
            blockThirdPartyCookies = workerSettings.blockThirdPartyCookies,
            sitePaused = isSiteProtectionPaused(tabId, tab.url),
        ) || isFederatedLoginCompatibilityEnabled(tab, tab.url) ||
            isCaptchaCompatibilityEnabled(tab, tab.url)
    }

    @VisibleForTesting
    val pendingPopupCountForTesting: Int
        get() = pendingPopupNavigations.size

    @VisibleForTesting
    internal fun createPendingGeckoPopupForTesting(): String? {
        val tabId = createGeckoPopupTab(selectedTabId) ?: return null
        schedulePendingPopupTimeout(
            popupTabId = tabId,
            pending = requireNotNull(pendingPopupNavigations[tabId]),
            preopenedBlank = true,
        )
        return tabId
    }

    @VisibleForTesting
    internal fun pendingPopupTimeoutForTesting(tabId: String): Runnable? = pendingPopupTimeouts[tabId]

    @VisibleForTesting
    val transientPopupCountForTesting: Int
        get() = transientPopupTabIds.size

    @VisibleForTesting
    fun selectedTabForTesting(): BrowserTab = selectedTab

    internal fun selectedActivityResultIdentity(): BrowserActivityResultIdentity? {
        val tabId = selectedTabId
        val session = browserEngineSessions[tabId] ?: return null
        val navigationGeneration = navigationGenerations[tabId] ?: return null
        return BrowserActivityResultIdentity(tabId, session, navigationGeneration)
    }

    internal fun isActivityResultIdentityCurrent(
        identity: BrowserActivityResultIdentity,
    ): Boolean = !destroyed &&
        selectedTabId == identity.tabId &&
        browserEngineSessions[identity.tabId] === identity.session &&
        navigationGenerations[identity.tabId] == identity.navigationGeneration

    @VisibleForTesting
    fun residentTabIdsForTesting(): Set<String> = browserEngineSessions.keys.toSet()

    @VisibleForTesting
    val activeLinkPeekPreviewCountForTesting: Int
        get() = geckoLinkPeekBindings.size

    @VisibleForTesting
    fun externalLinkPreviewEngineViewForTesting(): View? =
        externalLinkPreviewRuntime?.binding?.view

    @VisibleForTesting
    fun externalLinkPreviewUsesGeckoForTesting(): Boolean =
        externalLinkPreviewRuntime?.binding is ExternalLinkPreviewEngineBinding.Gecko

    @VisibleForTesting
    val videoAutoplayScriptHandlerCountForTesting: Int
        get() = if (isVideoAutoplayBlocked) browserEngineSessions.size else 0

    @VisibleForTesting
    internal var syncMutationObserverForTesting: ((SyncPendingMutation) -> Unit)? = null

    @VisibleForTesting
    internal fun applySyncRepositoryStateForTesting(state: SyncRepositoryState) {
        applySyncRepositoryState(state)
    }

    @VisibleForTesting
    internal fun applyMozillaSyncStateForTesting(state: MozillaSyncState) {
        applyMozillaSyncState(state)
    }

    @VisibleForTesting
    internal fun openMozillaAuthTabForTesting(url: String) = openMozillaAuthTab(url)

    @VisibleForTesting
    internal fun dispatchGeckoEngineEventForTesting(event: BrowserEngineEvent) {
        onGeckoEngineEvent(event)
    }

    @VisibleForTesting
    internal fun dispatchSelectedGeckoPrivacyEventForTesting(event: GeckoPrivacyEvent) {
        check(usesGeckoEngine)
        onGeckoPrivacyEvent(selectedTabId, event)
    }

    @VisibleForTesting
    internal val selectedWebContentSafeAreaNavigationGenerationForTesting: Int
        get() = navigationGenerations.getOrDefault(selectedTabId, 0)

    @VisibleForTesting
    internal val externalLinkPreviewSafeAreaNavigationGenerationForTesting: Int
        get() = requireNotNull(externalLinkPreviewRuntime).safeAreaNavigationGeneration

    @VisibleForTesting
    internal fun dispatchExternalLinkPreviewPrivacyEventForTesting(event: GeckoPrivacyEvent) {
        val runtime = requireNotNull(externalLinkPreviewRuntime)
        onExternalLinkPreviewPrivacyEvent(
            sessionId = runtime.sessionId,
            generation = runtime.generation,
            session = runtime.geckoBinding.session,
            event = event,
        )
    }

    /** Routes a main-frame Gecko request through the production navigation callback. */
    @VisibleForTesting
    internal fun dispatchSelectedGeckoNavigationRequestForTesting(
        request: GeckoMainFrameNavigationRequest,
    ): GeckoNavigationRequestDecision {
        check(usesGeckoEngine)
        val tabId = selectedTabId
        return onGeckoNavigationRequest(
            tabId = tabId,
            session = browserEngineSessionFor(tabId),
            request = request,
        )
    }

    @VisibleForTesting
    internal fun dispatchSelectedGeckoNewSessionForTesting(request: GeckoNewSessionRequest): Boolean {
        check(usesGeckoEngine)
        val tabId = selectedTabId
        return onGeckoNewSession(tabId, browserEngineSessionFor(tabId), request)
    }

    @VisibleForTesting
    internal fun installGeckoEngineSessionForTesting(session: AndroidBrowserEngineSessionPort) {
        require(tabs.any { tab -> tab.id == session.tabId })
        stoppedBrowserEngineNavigations.remove(session.tabId)
        removePendingInitialBrowserEngineNavigation(session.tabId)
        browserEngineSessions.put(session.tabId, session)?.execute(BrowserEngineCommands.close())
        connectBrowserEngineScrollListener(session.tabId, session)
        connectDocumentPresentedListener(session.tabId, session)
    }

    @VisibleForTesting
    internal fun isInitialNavigationWaitingForRendererForTesting(
        tabId: String = selectedTabId,
    ): Boolean {
        val pending = pendingInitialBrowserEngineNavigations[tabId] ?: return false
        return browserEngineSessions[tabId] === pending.session
    }

    private val browserEngineSessions = mutableMapOf<String, AndroidBrowserEngineSessionPort>()
    private val pendingInitialBrowserEngineNavigations =
        mutableMapOf<String, PendingInitialBrowserEngineNavigation>()
    private val stoppedBrowserEngineNavigations =
        mutableMapOf<String, StoppedBrowserEngineNavigation>()
    private val browserEngineMediaSessionIds = GeckoMediaSessionIdentityRegistry()
    private var media3CapturedOwner: GeckoMediaPlaybackOwner? = null
    private var media3BackgroundOwner: GeckoMediaPlaybackOwner? = null
    private var media3PictureInPictureActive = false
    private var media3PictureInPictureRestorePending = false
    private var media3NavigationReplacePending = false
    private var media3InvalidationPending = false
    private val transientPlatformViewStates = mutableMapOf<String, Bundle>()
    private val geckoViewBindings = mutableMapOf<FrameLayout, GeckoViewBinding>()
    private val geckoViewMutationHosts = mutableSetOf<FrameLayout>()
    private val geckoViewSessionsBeingReleased = mutableSetOf<AndroidBrowserEngineSessionPort>()
    private val pendingGeckoViewAttachRetries =
        mutableMapOf<FrameLayout, PendingGeckoViewAttach>()
    private var isGeckoViewBindingMutationInProgress = false
    private val browserEngineSessionFactory: AndroidBrowserEngineFactory by lazy(
        LazyThreadSafetyMode.NONE,
    ) {
        if (BuildConfig.SYSTEM_WEBVIEW_ONLY) {
            SystemWebViewBrowserEngineFactory(activity)
        } else when (browserEngineKind) {
            AndroidBrowserEngineKind.GeckoView ->
                GeckoBrowserEngineSessionFactory(activity.applicationContext)
            AndroidBrowserEngineKind.SystemWebView ->
                SystemWebViewBrowserEngineFactory(activity)
        }
    }
    private val residentSessionAccessOrder = mutableMapOf<String, Long>()
    private val residentSessionLastAccessElapsedRealtime = mutableMapOf<String, Long>()
    private var residentSessionAccessSequence = 0L
    private var residentSessionTrimScheduled = false
    private var foregroundMemoryTrimScheduled = false
    private var retainedAutofillView: CandyGeckoView? = null
    private val autofillRetentionTimeout = Runnable {
        clearAutofillViewRetention()
        if (!destroyed && !isActivityStarted) releaseHiddenGeckoViewBindings()
    }
    private var isAppInBackground = false
    private var backgroundMemoryGeneration = 0L
    private var backgroundSessionBudgetApplied = false
    private var uiMemoryTrimmed = false
    private var isProfileTabSwitcherWallpaperRequested = false
    private val pendingMemorySessionChecks = mutableMapOf<String, PendingMemorySessionCheck>()
    private val foregroundMemoryTrim = Runnable {
        foregroundMemoryTrimScheduled = false
        if (!destroyed && !isAppInBackground) {
            trimIdleResidentSessions()
            scheduleForegroundMemoryTrim()
        }
    }
    private var fullscreenVideoSourceRevision = 0
    private var geckoMediaPresentation: GeckoMediaPresentation? = null
    private var fullscreenVideoInsideSafeDrawingHost = false
    private var pictureInPictureTransitionPending = false
    private var pictureInPictureTransitionGeneration = 0
    private var pictureInPicturePlaybackRetryGeneration = 0
    private var pictureInPictureOwnerTabId: String? = null
    private var pictureInPictureCompositorSession: AndroidBrowserEngineSessionPort? = null
    private var pictureInPicturePlaybackExpected = false
    private var isInPictureInPicture = false
    private var inlineVideoGestureHapticOwner: InlineVideoGestureHapticOwner? = null
    private val mediaLayoutRestorationGate = MediaLayoutRestorationGate()
    private var pendingMediaLayoutRestoration: PendingMediaLayoutRestoration? = null
    private var mediaLayoutRestorationTimeout: Runnable? = null
    internal var isMediaLayoutRestorationPending by mutableStateOf(false)
        private set
    private val geckoMediaStates = mutableMapOf<String, GeckoMediaSessionState>()
    private val inlineMediaPlayerReadyTabIds = mutableStateMapOf<String, Unit>()
    private val browserEngineContentFullscreenTabIds = mutableStateMapOf<String, Unit>()
    private val geckoLinkPeekBindings = mutableMapOf<View, GeckoLinkPeekBinding>()
    private var nextGeckoLinkPeekId = 0L
    private var externalLinkPreviewRuntime: ExternalLinkPreviewRuntime? = null
    private var nextExternalLinkPreviewSessionId = 0L
    private var externalLinkPreviewProfileRequestId = 0L
    private var privacySignalRevision = PRIVACY_SIGNAL_REVISIONS.incrementAndGet()
    private var animationPolicyRevision = ANIMATION_POLICY_REVISIONS.incrementAndGet()
    private val navigationGenerations = mutableMapOf<String, Int>()
    private var contentTouchCancellationGeneration = 0L
    private val browserEngineNavigationRequestGenerations = mutableMapOf<String, Long>()
    // Unlike navigationGenerations, document identity excludes same-document safe-area refreshes.
    private val browserEngineDocumentGenerations = mutableMapOf<String, Long>()
    private val autoDeAmpReplacementGuards = mutableMapOf<String, AutoDeAmpReplacementGuard>()
    private val pendingBrowserEngineLoadRequests = mutableMapOf<String, PendingBrowserEngineLoadRequest>()
    private val automaticNativeTopSafeAreaTabIds = mutableSetOf<String>()
    private val outgoingNativeTopSafeAreaTabIds = mutableSetOf<String>()
    private val webContentSafeAreaSession =
        (activity.application as CandyApplication).webContentSafeAreaSession
    private val webContentTopBarStates = mutableStateMapOf<String, WebContentTopBarState>()
    private val webContentStatusBarBackdrops =
        mutableStateMapOf<String, WebContentStatusBarAppearance>()
    private val firefoxExtensionOptionsTabs =
        mutableMapOf<String, FirefoxExtensionOptionsTabChrome>()
    private val committedRecallPages = mutableMapOf<String, RecallExtractionIdentity>()
    private val externalNavigationGrants = mutableMapOf<String, ExternalNavigationGrant>()
    private val pendingInitialExternalNavigationGrants =
        mutableMapOf<String, ExternalNavigationGrant>()
    private var pendingExternalAppHandoff: PendingExternalAppHandoff? = null
    private var pendingExternalAppPrompt: PendingExternalAppPrompt? = null
    private var externalAppPromptSequence = 0L
    private var pendingExternalAppFeedback: PendingExternalAppFeedback? = null
    private var externalAppFeedbackSequence = 0L
    private var privateExternalAppSiteExceptions = emptyList<String>()
    private val browserOnlyExternalAppSites = mutableMapOf<String, String>()
    private var pendingExternalNavigationRollback: ExternalNavigationRollback? = null
    private val navigationSourceTabs = mutableMapOf<String, BrowserTab>()
    private val externalAppNavigationRecoveries =
        mutableMapOf<String, ExternalAppNavigationRecovery>()
    private var webContentRequestGeneration = 0L
    private var userScriptMutationPending = false
    private var toppingCatalogRefreshGeneration = 0
    private val pendingConsentCssUrls = mutableMapOf<String, String?>()
    private val pendingPopupNavigations = mutableMapOf<String, PendingPopupNavigation>()
    private val pendingPopupTimeouts = mutableMapOf<String, Runnable>()
    private val pendingPopunderNavigations = mutableMapOf<String, PendingPopunderNavigation>()
    private val transientPopupTabIds = mutableSetOf<String>()
    private val nativePopupSessions = mutableMapOf<String, AndroidBrowserEngineSessionPort>()
    private val pendingNativePopupNavigations = mutableMapOf<String, PendingNativePopupNavigation>()
    private var blockedPopupSequence = 0L
    internal var blockedPopupOffer by mutableStateOf<BlockedPopupOffer?>(null)
        private set
    internal var federatedLoginOffer by mutableStateOf<FederatedLoginOffer?>(null)
        private set
    private var federatedLoginOfferSequence = 0L
    private val federatedLoginOfferKeys = ConcurrentHashMap<String, String>()
    internal var captchaCompatibilityOffer by mutableStateOf<CaptchaCompatibilityOffer?>(null)
        private set
    private var captchaCompatibilityOfferSequence = 0L
    private val captchaCompatibilityOfferKeys =
        ConcurrentHashMap<String, MutableSet<String>>()
    private val pageTranslationAttempts = mutableMapOf<String, PageTranslationAttempt>()
    internal var pageTranslationRecoveryOffer by mutableStateOf<PageTranslationRecoveryOffer?>(null)
        private set
    private var pageTranslationRecoveryOfferSequence = 0L
    private data class LinkedNativePopup(
        val opener: PendingPopupNavigation,
        val session: AndroidBrowserEngineSessionPort,
        val targetUrl: String,
        val acceptedAtElapsedRealtime: Long,
    )

    private val linkedNativePopupOpeners = mutableMapOf<String, LinkedNativePopup>()
    private val federatedLoginPopupTabIds = mutableSetOf<String>()
    private val federatedLoginCompatibilityTabIds = mutableSetOf<String>()
    private val pageUrls = ConcurrentHashMap<String, String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val recycleRetiredFavoriteFavicons = Runnable {
        val displayedBitmaps = favoriteFavicons.values.toSet()
        val recyclable = retiredFavoriteFavicons.filterNot(displayedBitmaps::contains)
        recycleFavoriteFavicons(recyclable)
        retiredFavoriteFavicons.removeAll(recyclable.toSet())
    }
    val syncIconCatalog = SyncDeviceIconCatalog.decode(
        activity.assets.open("candy_sync_device_icons_v1.json")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() },
    )
    private val syncRepository = CandySyncRepository(
        settingsStore = AndroidSyncSettingsStore(activity),
        vaultStore = AndroidSyncVaultStore(activity),
        cacheStore = AndroidSyncCacheStore(activity),
        iconCatalog = syncIconCatalog,
    )
    var syncState by mutableStateOf(syncRepository.currentState())
        private set
    private var syncObservation: AutoCloseable? = null
    private val mozillaSyncRepository = MozillaSyncRepository.getInstance(activity.applicationContext)
    private val mozillaSyncScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var mozillaSyncState by mutableStateOf(mozillaSyncRepository.currentState())
        private set
    var viewedMozillaDeviceId by mutableStateOf<String?>(null)
        private set
    private var mozillaAuthTabId: String? = null
    private var mozillaAuthWebChannel: AutoCloseable? = null
    private var mozillaSyncObservation: AutoCloseable? = null
    private var lastPublishedMozillaTabs: List<MozillaSyncTab>? = null
    private val publishMozillaTabsRunnable = Runnable { publishMozillaTabs() }
    private val locallyPendingSyncCandyIds = mutableSetOf<String>()
    private val pendingSyncReopenMutationIds = mutableMapOf<String, String>()
    private val pendingSyncNavigationRunnables = mutableMapOf<String, Runnable>()
    private val pendingLocalSyncNavigationUrls = mutableMapOf<String, String>()
    private val remoteSyncNavigationUrls = mutableMapOf<String, String>()
    private val supersededRemoteSyncNavigationUrls = mutableMapOf<String, MutableSet<String>>()
    private val syncRefreshRunnable = object : Runnable {
        override fun run() {
            if (destroyed || !isActivityStarted) return
            syncRepository.refresh()
            mainHandler.postDelayed(this, SYNC_REFRESH_INTERVAL_MILLIS)
        }
    }
    private val fileChooserValidationExecutor = Executors.newSingleThreadExecutor()
    private val downloadDuplicateLookupExecutor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "download-duplicate-lookup")
    }
    private val externalAppLookupExecutor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "external-app-lookup")
    }
    private var nextAutomaticExternalAppRequestId = 0L
    private val pendingAutomaticExternalAppRequests = mutableMapOf<String, Long>()
    private val pendingNativePopupResponses = mutableMapOf<String, BrowserEngineBooleanResponse>()
    private val geckoFileUploadStager = GeckoFileUploadStager(activity.applicationContext)
    private val profileWallpaperExecutor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "profile-wallpaper")
    }
    private val historyMutationExecutor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "browser-history-mutation")
    }
    private val favoriteMutationExecutor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "browser-favorite-mutation")
    }
    private val pendingBlockedCounts = ConcurrentHashMap<String, AtomicInteger>()
    private val pendingPrivacyTabs = ConcurrentHashMap.newKeySet<String>()
    private val reportedAllowedDecisions = ConcurrentHashMap<String, MutableSet<String>>()
    private val blockerFlushScheduled = AtomicBoolean(false)
    private val privacyXRayRepository = PrivacyXRayRepository()
    private val privacyEventLock = Any()
    private val temporarySiteExceptions = ConcurrentHashMap<String, Set<String>>()
    private val temporarySitePrivacyOverrides =
        ConcurrentHashMap<String, Map<String, SitePrivacyOverrides>>()
    private val permissionStore = PermissionRadarStore(activity)
    private val permissionRepository = PermissionRadarRepository(permissionStore)
    private val activePermissions = ActivePermissionLedger()
    private var pendingPermissionAccess: PendingPermissionAccess? = null
    private var shownPermissionPromptId: Long? = null
    private var pendingGeckoAndroidPermissionRequest: PendingGeckoAndroidPermissionRequest? = null
    private var pendingFileChooser: PendingFileChooser? = null
    private var permissionPromptSequence = 0L
    private var pendingHttpAuthChallenge: PendingHttpAuthChallenge? = null
    private var httpAuthPromptSequence = 0L
    private var pendingWebPrompt: PendingWebPrompt? = null
    private var webPromptSequence = 0L
    private var permissionRevision by mutableIntStateOf(0)
    private val protectionRequestContexts = ConcurrentHashMap<String, ProtectionRequestContext>()
    private var isActivityResumed = false
    private var isActivityStarted = false
    private var isGeckoViewBindingStopped = false
    private var recallDisablePending = false
    private var browsingDataClearPending = false
    @Volatile
    private var destroyed = false
    private var addressBarViewportRect: BrowserViewportRect? = null
    private var autoParkedAddressBar: Pair<String, BrowserViewportRect>? by mutableStateOf(null)
    val isAddressBarAutomaticallyParked: Boolean
        get() = autoParkedAddressBar?.first == selectedTabId
    var autoParkedAddressBarOffsetFraction by mutableStateOf(0f)
        private set
    private var autoParkedAddressBarRect: BrowserViewportRect? = null
    private var pendingAutoParkedAddressBarProbe: Runnable? = null
    private var autoParkRestoreProbePending = false
    private var selectedBrowserBackdropBlurRegion: BrowserBackdropBlurRegion? = null
    private var pendingAddressBarAutoDockProbe: Runnable? = null
    private var pendingAddressBarAutoDockTabId: String? = null
    private var addressBarAutoDockProbeGeneration = 0L
    private val manuallyUnparkedAddressBarTabIds = mutableSetOf<String>()
    private val pendingGeckoPreviewCaptures = mutableMapOf<String, PendingGeckoPreviewCapture>()
    @VisibleForTesting
    var previewCaptureRequestCountForTesting = 0
        private set
    private var lastWindowInsets: WindowInsetsCompat? = null
    private var browserChromeOwnsIme = false
    private var previewEpoch = 0
    var restorationPreview: TabPreview? by mutableStateOf(null)
        private set
    private var restorationPreviewOwner: Any? = null
    private var restorationPreviewTabId: String? = null
    private var restorationPreviewGeneration = 0L
    private var faviconEpoch = 0
    private val faviconGenerations = mutableMapOf<String, Int>()
    private val faviconFetchAttempts = mutableMapOf<String, TabFaviconFetchAttempt>()
    private val candyTrailHistoryBindings = mutableMapOf<String, CandyTrailHistoryBinding>()
    private val pendingCandyTrailTargets = mutableMapOf<String, String>()
    private val candyTrailGenerations = mutableMapOf<String, Int>()
    private val capsuleTabIds = mutableMapOf<String, String>()
    private val pendingRecallProfileDeletions = mutableSetOf<String>()
    private val pendingProfileIsolationChanges = mutableSetOf<String>()
    var activeCapsuleTabId: String? = null
        private set
    private val pendingCandyTrailRestoreIds = mutableSetOf<String>()
    private val pendingBootstrapRecoveryTabIds = mutableSetOf<String>()
    private val suppressedCandyTrailTabIds = mutableSetOf<String>()
    private val candyTrailRedactionsDuringRestore = mutableListOf<PendingCandyTrailRedaction>()
    private var isCandyTrailRestoreInProgress = false
    private var candyTrailEpoch = 0
    private val store = capsuleWindowId?.let { BrowserSessionStore(activity, it) }
        ?: BrowserSessionStore(activity)
    private val thirdPartyCookieNotices = ThirdPartyCookieNoticeStore(activity)
    private val historyRepository = BrowsingHistoryRepository.get(activity)
    internal val formDrafts = dev.sk2andy.materialbrowser.browser.formdraft.FormDraftCoordinator(
        activity.applicationContext, store.loadFormDraftSavingEnabled(),
    )
    val isFormDraftSavingEnabled: Boolean get() = formDrafts.enabled
    internal val inlineTranslation = dev.sk2andy.materialbrowser.browser.translation.InlineTranslationCoordinator(activity)
    internal val webAnnotations = WebAnnotationCoordinator(activity)
    val canOpenWebAnnotations: Boolean get() = webAnnotations.canOpenPageAnnotations
    fun showPageAnnotations() = webAnnotations.showPageAnnotations()

    fun openWebAnnotationLink(url: String) {
        if (!webAnnotations.canOpenPageAnnotations) return
        val target = BrowserUriPolicy.normalizeHttpUrl(url) ?: return
        createTab(initialUrl = target, isIncognito = false, openerTabId = selectedTabId)
    }

    private val recallRepository = RecallRepository.get(activity)
    private val constellationRepository = ConstellationRepository.get(activity)
    private val snoozedTabStore = SnoozedTabStore(activity)
    private val snoozeScheduler = SnoozeScheduler(activity)
    private val snoozeRestoreCallback: (Long) -> Unit = { nowMillis ->
        mainHandler.post {
            if (!destroyed) restoreDueSnoozedTabs(nowMillis)
        }
    }
    private val permanentMutedDomains = mutableStateMapOf<String, Set<String>>().apply {
        putAll(store.loadMutedDomains())
    }
    private val temporaryMutedDomains = mutableStateMapOf<String, Set<String>>()
    private val permanentStatusBarScrollDisabledDomains = mutableStateMapOf<String, Set<String>>().apply {
        putAll(store.loadStatusBarScrollDisabledDomains())
    }
    private val temporaryStatusBarScrollDisabledDomains = mutableStateMapOf<String, Set<String>>()
    private val extensionTabMuteOverrides = mutableMapOf<String, Boolean>()
    private val permanentDesktopViewDomains = mutableStateMapOf<String, Set<String>>().apply {
        putAll(store.loadDesktopViewDomains())
    }
    private val temporaryDesktopViewDomains = mutableStateMapOf<String, Set<String>>()
    private val permanentAlwaysBlockPopupDomains =
        mutableStateMapOf<String, Set<String>>().apply {
            putAll(store.loadAlwaysBlockPopupDomains())
        }
    private val temporaryAlwaysBlockPopupDomains = mutableStateMapOf<String, Set<String>>()
    private val previewRepository = TabPreviewRepository.get(activity)
    private val faviconRepository = FaviconRepository.get(activity)
    private val favoriteFaviconRepository = FavoriteFaviconRepository.get(activity)
    private val favoriteFolderIconStore = FavoriteFolderIconStore(activity.applicationContext)
    private val candyTrailRepository = CandyTrailRepository.get(activity)
    private val geckoSessionStateStore = GeckoSessionStateStore(activity.applicationContext)
    private val webViewStateRepository = TabWebViewStateRepository.get(activity)
    private val siteCapsuleStore = SiteCapsuleStore(activity)
    private val siteCapsuleIconStore = SiteCapsuleIconStore(activity)
    private val profileWallpaperStore = ProfileWallpaperStore(activity.applicationContext)
    private var profileWallpaperLoadGeneration = 0
    private var profileTabSwitcherWallpaperLoadGeneration = 0
    private val pendingTabSwitcherWallpaperCallbacks = mutableMapOf<Int, () -> Unit>()
    private val capsuleShortcuts = CapsuleShortcutPublisher(activity)
    private val candyRuleRepository = CandyRuleRepository.get(activity)
    private val userScriptRepository = UserScriptRepository.get(activity)
    private val userScriptCommandsByTab = mutableStateMapOf<String, List<UserScriptMenuCommand>>()
    private val toppingCatalogRepository = ToppingCatalogRepository.get(activity)
    private val bundledSitePrivacyDefaults = BundledSitePrivacyDefaults.load(activity)
    private val downloadManager = BrowserDownloadManager(activity)
    private val downloadRepository = DownloadRepository(activity)
    private val externalDownloadManager = ExternalDownloadManager(activity)

    @VisibleForTesting
    internal var greasyForkDownloadForTesting:
        ((String, (GreasyForkDownloadResult) -> Unit) -> Unit)? = null

    @VisibleForTesting
    internal var externalDownloadDiscoveryForTesting: ((BrowserDownloadRequest?) -> List<ExternalDownloadManagerApp>)? = null

    @VisibleForTesting
    internal var downloadDuplicateLookupForTesting: ((BrowserDownloadRequest) -> ExistingDownload?)? = null

    @VisibleForTesting
    internal fun dispatchSelectedDownloadResponseForTesting(response: GeckoExternalDownloadResponse) {
        onGeckoDownloadResponse(selectedTabId, browserEngineSessionFor(selectedTabId), response)
    }

    /** Exercises the deferred-download seam after the preview navigation grant is accepted. */
    @VisibleForTesting
    internal fun dispatchAuthorizedExternalPreviewDownloadForTesting(response: GeckoExternalDownloadResponse) {
        val runtime = requireNotNull(externalLinkPreviewRuntime)
        val request = requireNotNull(
            BrowserEngineDownloadRules.request(response.metadata, externalLinkPreviewState?.currentUrl),
        )
        routeExternalPreviewDownload(runtime, response, request)
    }

    @VisibleForTesting
    internal fun dispatchExternalPreviewDownloadResponseForTesting(response: GeckoExternalDownloadResponse) {
        onExternalPreviewDownloadResponse(requireNotNull(externalLinkPreviewRuntime), response)
    }

    @VisibleForTesting
    internal fun installExternalPreviewEngineSessionForTesting(session: AndroidBrowserEngineSessionPort) {
        check(usesGeckoEngine)
        check(externalLinkPreviewRuntime == null)
        val state = requireNotNull(externalLinkPreviewState)
        val policyTab = BrowserTab(
            id = session.tabId,
            lastAccessedAt = System.currentTimeMillis(),
            profileId = state.targetProfileId,
            url = state.currentUrl,
            isLoading = true,
        )
        externalLinkPreviewRuntime = ExternalLinkPreviewRuntime(
            sessionId = state.sessionId,
            generation = state.generation,
            policyTab = policyTab,
            binding = ExternalLinkPreviewEngineBinding.Gecko(
                session = session,
                view = session.createView(activity),
            ),
        )
        externalLinkPreviewState = state.copy(isContentReady = true)
    }

    @VisibleForTesting
    internal fun dispatchExternalPreviewNavigationRequestForTesting(
        request: GeckoMainFrameNavigationRequest,
    ): GeckoNavigationRequestDecision {
        val runtime = requireNotNull(externalLinkPreviewRuntime)
        return onExternalLinkPreviewGeckoNavigationRequest(
            sessionId = runtime.sessionId,
            generation = runtime.generation,
            session = runtime.geckoBinding.session,
            request = request,
        )
    }

    @VisibleForTesting
    internal fun dispatchExternalPreviewEventForTesting(event: BrowserEngineEvent) {
        val runtime = requireNotNull(externalLinkPreviewRuntime)
        onExternalLinkPreviewGeckoEvent(runtime.sessionId, runtime.generation, runtime.geckoBinding.session, event)
    }

    private val queuedDownloadChoices = ArrayDeque<PendingDownloadChoice>()
    private val assistantSummary = AssistantSummaryLauncher(activity)
    private val pageShare = PageShareLauncher(activity)
    private val commandCatalog = AndroidCommandCatalog(activity)
    private val matcherSnapshot = AtomicReference(CandyMatcherSnapshot.Empty)
    private val incognitoMatcherSnapshot = AtomicReference(CandyMatcherSnapshot.Empty)
    private val ephemeralRuleIds = mutableSetOf<String>()

    @Volatile
    private var permanentSiteExceptions = store.loadPermanentSiteExceptions()
    private var permanentSitePrivacyOverrides = store.loadSitePrivacyOverrides()
    private var siteExceptionRevision by mutableIntStateOf(0)

    @Volatile
    private var workerSettings = store.loadBlockerSettings()

    val selectedTab: BrowserTab
        get() = tabs.firstOrNull { it.id == selectedTabId }
            ?: activeTabs.firstOrNull()
            ?: tabs.first()

    internal var siteWidgetEditorRequestId by mutableIntStateOf(0)
        private set
    internal var siteWidgetEditingWidgetId by mutableIntStateOf(AppWidgetManager.INVALID_APPWIDGET_ID)
        private set
    private var siteWidgetAllowedProfileIds: Set<String>? = null
    private var rssWidgetProfile: Pair<String, Boolean>? = null

    internal val canCreateSiteWidget: Boolean
        get() = selectedTab.let { tab ->
            !tab.isIncognito && !tab.isSynced && !tab.isLoading &&
                !isSessionEphemeralTab(tab.id) &&
                profileForId(tab.profileId)?.let { !it.isSynced && it.protection == null } == true &&
                BrowserUriPolicy.normalizeHttpUrl(tab.url) != null
        }

    internal fun requestSiteWidgetEditor(widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID) {
        siteWidgetEditingWidgetId = widgetId
        siteWidgetEditorRequestId++
    }

    internal fun dismissSiteWidgetEditor() {
        siteWidgetEditorRequestId = 0
        siteWidgetEditingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    }

    internal val selectedUserScriptMenuCommands: List<UserScriptMenuCommand>
        get() = userScriptCommandsByTab[selectedTabId].orEmpty()

    internal fun invokeUserScriptMenuCommand(command: UserScriptMenuCommand) {
        if (command.tabId != selectedTabId) return
        browserEngineSessionFactory.invokeToppingMenuCommand(command)
    }

    val activeTabs: List<BrowserTab>
        get() = tabs.filter { tab ->
            tab.profileId == activeProfileId && tab.id !in transientPopupTabIds
        }.let { activeTabs ->
            if (automaticTabSortingEnabled) {
                TabAutoSortingRules.orderedTabs(activeTabs, selectedTabId)
            } else {
                activeTabs
            }
        }

    private var addressBarSwipeOrder by mutableStateOf<AddressBarSwipeOrder?>(null)
    private val addressBarSwipeTabs: List<BrowserTab>
        get() = addressBarSwipeOrder?.orderedTabs(activeTabs) ?: activeTabs

    internal val addressBarSwipeTargets by derivedStateOf {
        TabStackRules.swipeTargets(
            tabs = addressBarSwipeTabs,
            stacks = tabStacks,
            selectedTabId = selectedTabId,
        )
    }

    private val localProfiles: List<BrowserProfile>
        get() = profiles.filterNot(BrowserProfile::isSynced)

    val localBrowserProfiles: List<BrowserProfile>
        get() = localProfiles

    private fun profileForId(profileId: String): BrowserProfile? =
        profiles.firstOrNull { it.id == profileId }

    private fun isSyncedProfile(profileId: String): Boolean =
        profiles.any { it.id == profileId && it.isSynced }

    private fun syncTargetDeviceId(profileId: String): String? {
        profiles.firstOrNull { it.id == profileId && it.syncProvider == SyncProvider.Candy }
            ?.syncedDeviceId?.let { return it }
        if (isSyncedProfile(profileId)) return null
        val state = syncState
        val currentDeviceId = state.currentDeviceId ?: return null
        val configuredProfileId = state.settings?.localProfileId
            ?.takeIf { candidate -> localProfiles.any { it.id == candidate } }
            ?: activeProfileId.takeIf { candidate -> localProfiles.any { it.id == candidate } }
            ?: localProfiles.firstOrNull()?.id
        return currentDeviceId.takeIf { configuredProfileId == profileId }
    }

    private fun isSyncTargetProfile(profileId: String): Boolean =
        syncTargetDeviceId(profileId) != null

    private fun isBoundSyncProfile(profileId: String): Boolean =
        !isSyncedProfile(profileId) && syncTargetDeviceId(profileId) != null

    private fun isBoundMozillaProfile(profileId: String): Boolean =
        mozillaSyncState.localProfileId == profileId

    val activeTabStacks: List<TabStack>
        get() = TabStackRules.sanitized(tabStacks, activeTabs)

    val stackAwareOverviewTabs: List<BrowserTab>
        get() = TabStackRules.visibleTabs(
            tabs = activeTabs,
            stacks = activeTabStacks,
        )

    val gridOverviewTabs: List<BrowserTab>
        get() = stackAwareOverviewTabs

    fun tabStackFor(tabId: String): TabStack? =
        activeTabStacks.firstOrNull { stack -> tabId in stack.tabIds }

    fun stackAwareOverviewTabId(tabId: String): String = TabStackRules.visibleTabId(
        tabId = tabId,
        tabs = activeTabs,
        stacks = activeTabStacks,
    )

    val canToggleSelectedDomainMute: Boolean
        get() = supportsPageContentActions && canToggleDomainMute(selectedTabId)

    val isSelectedDomainMuted: Boolean
        get() = isDomainMuted(selectedTabId)

    val canToggleSelectedStatusBarScroll: Boolean
        get() = canToggleStatusBarScroll(selectedTabId)

    val isSelectedStatusBarScrollEnabled: Boolean
        get() = isStatusBarScrollDomainEnabled(selectedTabId)

    val canToggleSelectedAlwaysBlockPopups: Boolean
        get() = supportsPageContentActions && canToggleAlwaysBlockPopups(selectedTabId)

    val isSelectedAlwaysBlockPopups: Boolean
        get() = isAlwaysBlockPopupsEnabled(selectedTabId)

    val canToggleSelectedDesktopView: Boolean
        get() = canToggleDesktopView(selectedTabId)

    val isSelectedDesktopView: Boolean
        get() = isDesktopView(selectedTabId)

    val canCreatePrivateTabInActiveProfile: Boolean
        get() = !isSyncedProfile(activeProfileId)

    val canSnoozeSelectedTab: Boolean
        get() = selectedTab.let { tab ->
            tab.url != BLANK_URL &&
                !tab.isIncognito &&
                !isSyncedProfile(tab.profileId) &&
                !isSessionEphemeralTab(tab.id)
        }

    fun canToggleDomainMute(tabId: String): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val pageUrl = pageUrls[tabId] ?: tab.url
        return isDomainMuteSupported && DomainMuteRules.domainForUrl(pageUrl) != null
    }

    fun isDomainMuted(tabId: String): Boolean {
        siteExceptionRevision
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        return isDomainMuted(tab, pageUrls[tabId] ?: tab.url)
    }

    fun canToggleStatusBarScroll(tabId: String): Boolean {
        if (!isStatusBarScrollEnabled) return false
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        return SiteDomainRules.domainForUrl(pageUrls[tabId] ?: tab.url) != null
    }

    fun isStatusBarScrollDomainEnabled(tabId: String): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val disabledDomains = if (tab.isIncognito) {
            temporaryStatusBarScrollDisabledDomains[tab.profileId]
        } else {
            permanentStatusBarScrollDisabledDomains[tab.profileId]
        }
        return StatusBarScrollRules.isEnabled(
            pageUrls[tabId] ?: tab.url,
            disabledDomains.orEmpty(),
        )
    }

    fun publishStatusBarScrollPageContext(visible: Boolean) {
        val allowed = visible && isStatusBarScrollEnabled &&
            isStatusBarScrollDomainEnabled(selectedTabId)
        store.saveStatusBarScrollPageAllowed(allowed)
    }

    fun canToggleAlwaysBlockPopups(tabId: String): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val pageUrl = pageUrls[tabId] ?: tab.url
        return PopupSiteRules.domainForUrl(pageUrl) != null
    }

    fun isAlwaysBlockPopupsEnabled(tabId: String): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        return isAlwaysBlockPopupsEnabled(tab, pageUrls[tabId] ?: tab.url)
    }

    fun canToggleDesktopView(tabId: String): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val pageUrl = pageUrls[tabId] ?: tab.url
        return DesktopSiteRules.domainForUrl(pageUrl) != null
    }

    fun isDesktopView(tabId: String): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        return isDesktopView(tab, pageUrls[tabId] ?: tab.url)
    }

    fun permissionRadarSnapshot(
        tabId: String = selectedTabId,
        requestedOrigin: String? = null,
    ): PermissionRadarSnapshot {
        permissionRevision
        val tab = tabs.firstOrNull { it.id == tabId } ?: return PermissionRadarSnapshot.Empty
        val currentOrigin = PermissionOrigin.normalize(pageUrls[tabId] ?: tab.url)
        val selectedOrigin = PermissionOrigin.normalize(requestedOrigin) ?: currentOrigin
        val knownOrigins = buildSet {
            addAll(permissionRepository.origins(tab.profileId, tab.isIncognito))
            currentOrigin?.let(::add)
        }.sorted()
        val origin = selectedOrigin ?: return PermissionRadarSnapshot.Empty.copy(
            isPrivate = tab.isIncognito,
            knownOrigins = knownOrigins,
        )
        val site = PermissionSiteKey(tab.profileId, origin)
        val pending = pendingPermissionAccess
            ?.takeIf { access -> access.identity.tabId == tabId && access.identity.origin == origin }
            ?.requested
            .orEmpty()
        val active = activePermissions.permissions(tabId, site)
        return PermissionRadarSnapshot(
            site = site,
            isPrivate = tab.isIncognito,
            knownOrigins = knownOrigins,
            entries = SitePermission.entries.map { permission ->
                PermissionRadarEntry(
                    permission = permission,
                    decision = permissionRepository.decision(site, permission, tab.isIncognito),
                    allowedForSession = permissionRepository.isAllowedForSession(
                        site,
                        permission,
                        tab.isIncognito,
                    ),
                    activity = when (permission) {
                        in pending -> SitePermissionActivity.Pending
                        in active -> SitePermissionActivity.Active
                        else -> SitePermissionActivity.Idle
                    },
                )
            },
        )
    }

    fun hasPermissionActivity(tabId: String = selectedTabId): Boolean {
        permissionRevision
        return pendingPermissionAccess?.identity?.tabId == tabId || activePermissions.hasTab(tabId)
    }

    fun setSitePermissionDecision(
        tabId: String,
        origin: String,
        permission: SitePermission,
        decision: SitePermissionDecision,
    ): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val normalizedOrigin = PermissionOrigin.normalize(origin) ?: return false
        if (normalizedOrigin != origin) return false
        val site = PermissionSiteKey(tab.profileId, normalizedOrigin)
        permissionRepository.setDecision(site, permission, decision, tab.isIncognito)
        val reload = activePermissions.has(tabId, site, permission)
        if (permission == SitePermission.Notifications) {
            browserEngineSessions[tabId]?.setNotificationPermission(normalizedOrigin, decision) {
                if (reload) browserEngineSessions[tabId]?.execute(BrowserEngineCommands.reload())
            }
        }
        permissionRevision++
        if (reload) {
            cancelPendingPermissionAccess(tabId)
            removeActivePermissionsForTab(tabId)
            clearExternalNavigationAuthorization(tabId)
            if (permission != SitePermission.Notifications) {
                browserEngineSessions[tabId]?.execute(BrowserEngineCommands.reload())
            }
        } else if (
            pendingPermissionAccess?.let { access ->
                access.site == site && permission in access.requested
            } == true
        ) {
            cancelPendingPermissionAccess(tabId)
        }

        return true
    }

    fun resetSitePermissions(tabId: String, origin: String): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val normalizedOrigin = PermissionOrigin.normalize(origin) ?: return false
        if (normalizedOrigin != origin) return false
        val site = PermissionSiteKey(tab.profileId, normalizedOrigin)
        permissionRepository.resetSite(site, tab.isIncognito)
        val reload = activePermissions.hasSite(tabId, site)
        browserEngineSessions[tabId]?.setNotificationPermission(
            normalizedOrigin,
            SitePermissionDecision.Ask,
        ) {
            if (reload) browserEngineSessions[tabId]?.execute(BrowserEngineCommands.reload())
        }
        permissionRevision++
        if (pendingPermissionAccess?.site == site) cancelPendingPermissionAccess(tabId)
        if (reload) {
            removeActivePermissionsForTab(tabId)
            clearExternalNavigationAuthorization(tabId)
        }
        return true
    }

    fun respondToPermissionPrompt(promptId: Long, choice: PermissionPromptChoice) {
        val pending = pendingPermissionAccess?.takeIf { it.promptId == promptId } ?: return
        if (!isPermissionRequestCurrent(pending.identity)) {
            cancelPendingPermissionAccess(pending.identity.tabId)
            return
        }
        val prompted = pending.prompted
        val effectiveChoice = if (
            SitePermission.Notifications in prompted && choice == PermissionPromptChoice.AllowOnce
        ) PermissionPromptChoice.AllowAlways else choice
        when (effectiveChoice) {
            PermissionPromptChoice.AllowOnce -> permissionRepository.allowOnce(
                pending.site,
                prompted,
                pending.identity.isPrivate,
            )
            PermissionPromptChoice.AllowAlways -> prompted.forEach { permission ->
                permissionRepository.setDecision(
                    pending.site,
                    permission,
                    SitePermissionDecision.Allow,
                    pending.identity.isPrivate,
                )
            }
            PermissionPromptChoice.Block -> prompted.forEach { permission ->
                permissionRepository.setDecision(
                    pending.site,
                    permission,
                    SitePermissionDecision.Block,
                    pending.identity.isPrivate,
                )
            }
        }
        permissionPrompt = null
        permissionRevision++
        val allowed = if (effectiveChoice == PermissionPromptChoice.Block) {
            pending.allowed
        } else {
            pending.allowed + prompted
        }
        continuePermissionAccess(pending.copy(allowed = allowed, prompted = emptySet()))
    }

    fun onPermissionPromptShown(promptId: Long) {
        val pending = pendingPermissionAccess?.takeIf { it.promptId == promptId } ?: return
        if (shownPermissionPromptId == promptId) return
        shownPermissionPromptId = promptId
        pending.onPromptShown?.let { callback -> runCatching(callback) }
    }

    fun respondToHttpAuthPrompt(promptId: Long, username: String, password: String) {
        val pending = pendingHttpAuthChallenge?.takeIf { it.promptId == promptId } ?: return
        if (!isHttpAuthChallengeCurrent(pending)) {
            cancelPendingHttpAuthChallenge()
            return
        }
        pendingHttpAuthChallenge = null
        httpAuthPrompt = null
        runCatching { pending.confirm(username, password) }
            .onFailure { runCatching(pending.dismiss) }
        scheduleResidentSessionTrim()
    }

    fun cancelHttpAuthPrompt(promptId: Long) {
        if (pendingHttpAuthChallenge?.promptId != promptId) return
        cancelPendingHttpAuthChallenge()
    }

    fun confirmWebPrompt(promptId: Long, value: String? = null) {
        val pending = pendingWebPrompt?.takeIf { it.promptId == promptId } ?: return
        if (!isWebPromptCurrent(pending)) {
            cancelPendingWebPrompt()
            return
        }
        val prompt = webPrompt
        pendingWebPrompt = null
        webPrompt = null
        val shareLaunched = if (prompt?.kind == BrowserWebPromptKind.Share) {
            prompt.shareUri?.let { uri ->
                PageShareRequest.create(uri, prompt.title.orEmpty())
                    ?.let(PageShareLauncher(activity)::launch)
            } == PageShareResult.Launched
        } else true
        val responseValue = if (prompt?.kind == BrowserWebPromptKind.Share) {
            null
        } else value?.take(BrowserWebPromptRules.MAX_INPUT_LENGTH)
        runCatching {
            if (shareLaunched) pending.response.confirm(responseValue) else pending.response.dismiss()
        }
            .onFailure { runCatching(pending.response::dismiss) }
    }

    fun cancelWebPrompt(promptId: Long) {
        if (pendingWebPrompt?.promptId != promptId) return
        cancelPendingWebPrompt()
    }

    fun onRuntimePermissionResult(results: Map<String, Boolean>) {
        pendingGeckoAndroidPermissionRequest?.let { pending ->
            pendingGeckoAndroidPermissionRequest = null
            val isCurrent = isGeckoRendererCurrent(
                tabId = pending.tabId,
                session = pending.session,
                navigationGeneration = pending.navigationGeneration,
                requireSelected = true,
            )
            pending.request.response.complete(
                isCurrent && pending.request.permissions.all { permission ->
                    results[permission] == true || hasRuntimePermission(permission)
                },
            )
            return
        }
        val pending = pendingPermissionAccess?.takeIf(PendingPermissionAccess::awaitingRuntime)
            ?: return
        if (!isPermissionRequestCurrent(pending.identity, requireResumed = false)) {
            cancelPendingPermissionAccess(pending.identity.tabId)
            return
        }
        val granted = PermissionRequestRules.afterRuntimeResult(pending.allowed) { permission ->
            when (permission) {
                SitePermission.Location -> permission.runtimePermissions.any { runtimePermission ->
                    results[runtimePermission] == true || hasRuntimePermission(runtimePermission)
                }
                else -> permission.runtimePermissions.all { runtimePermission ->
                    results[runtimePermission] == true || hasRuntimePermission(runtimePermission)
                }
            }
        }
        finishPermissionAccess(pending, granted)
    }

    fun onFileChooserResult(resultCode: Int, data: Intent?) {
        val pending = pendingFileChooser ?: return
        if (!isFileChooserCurrent(pending.identity)) {
            pendingFileChooser = null
            finalizeFileCapture(pending.captureOutput, keep = false)
            pending.delivery.complete(null)
            scheduleResidentSessionTrim()
            return
        }
        val parsed = if (resultCode == Activity.RESULT_OK) {
            buildList {
                pending.captureOutput?.let { output -> add(output.uri.toString()) }
                data?.data?.let { add(it.toString()) }
                data?.clipData?.let { clip ->
                    repeat(clip.itemCount) { index -> add(clip.getItemAt(index).uri.toString()) }
                }
            }
        } else {
            emptyList()
        }
        val shouldStageForGecko = usesGeckoEngine
        runCatching {
            fileChooserValidationExecutor.execute {
                val safeUris = FileChooserRules.sanitizedUris(parsed, pending.allowMultiple)
                    .map(Uri::parse)
                    .filter { uri -> isSafeFileChooserResult(uri, pending.acceptTypes) }
                    .toTypedArray()
                    .takeIf(Array<Uri>::isNotEmpty)
                val stagedUpload = if (shouldStageForGecko && safeUris != null) {
                    geckoFileUploadStager.stage(safeUris)
                } else {
                    null
                }
                val deliverUris = if (shouldStageForGecko) stagedUpload?.uris else safeUris
                mainHandler.post {
                    if (
                        pendingFileChooser !== pending ||
                        !isFileChooserCurrent(pending.identity)
                    ) {
                        if (pendingFileChooser === pending) pendingFileChooser = null
                        stagedUpload?.delete()
                        finalizeFileCapture(pending.captureOutput, keep = false)
                        pending.delivery.complete(null)
                        scheduleResidentSessionTrim()
                    } else {
                        pendingFileChooser = null
                        if (stagedUpload != null) {
                            geckoFileUploadStager.retain(pending.identity.tabId, stagedUpload)
                        }
                        finalizeFileCapture(pending.captureOutput, keep = deliverUris != null)
                        pending.delivery.complete(deliverUris)
                        scheduleResidentSessionTrim()
                    }
                }
            }
        }.onFailure {
            if (pendingFileChooser === pending) pendingFileChooser = null
            finalizeFileCapture(pending.captureOutput, keep = false)
            pending.delivery.complete(null)
            scheduleResidentSessionTrim()
        }
    }

    fun privacySnapshot(tabId: String): PrivacyXRaySnapshot =
        privacySnapshots[tabId] ?: PrivacyXRaySnapshot.Empty

    fun filterRule(ruleId: String): CandyRule? = filterRules.firstOrNull { it.id == ruleId }

    fun filterRulesFor(tabId: String): List<CandyRule> =
        if (tabs.firstOrNull { it.id == tabId }?.isIncognito == true) {
            filterRules.map { rule ->
                rule.copy(
                    hitCount = (rule.hitCount.toLong() + incognitoRuleHits.getOrDefault(rule.id, 0))
                        .coerceAtMost(Int.MAX_VALUE.toLong())
                        .toInt(),
                )
            }
        } else {
            filterRules.filterNot { it.id in ephemeralRuleIds }
        }

    fun filterSubscriptionRulesFor(tabId: String): List<CandyRule> =
        if (tabs.firstOrNull { it.id == tabId }?.isIncognito == true) {
            filterRules.filter { it.id in ephemeralRuleIds }
        } else {
            filterRules.filterNot { it.id in ephemeralRuleIds }
        }

    fun filterStudioTestUrl(tabId: String): String =
        pageUrls[tabId] ?: tabs.firstOrNull { it.id == tabId }?.url.orEmpty()

    fun testFilterRule(tabId: String, requestHostOrUrl: String): CandyRuleDecision? {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return null
        val requestUrl = if (CandyHostCanonicalizer.webHost(requestHostOrUrl) != null) {
            requestHostOrUrl
        } else {
            CandyHostCanonicalizer.canonicalHost(requestHostOrUrl)?.let { "https://$it/" }
                ?: return null
        }
        return matcherFor(tab.isIncognito).decide(
            requestUrl = requestUrl,
            pageUrl = filterStudioTestUrl(tabId),
            profileId = tab.profileId,
            isForMainFrame = false,
        )
    }

    fun siteProtectionState(tabId: String): SiteProtectionState {
        siteExceptionRevision
        val tab = tabs.firstOrNull { it.id == tabId } ?: return SiteProtectionState()
        val host = PrivacyRequestSanitizer.webHost(pageUrls[tabId] ?: tab.url)
            ?: return SiteProtectionState(canPersist = SiteExceptionRules.mayPersist(tab.isIncognito))
        val temporaryPaused = SiteExceptionRules.isPaused(
            pageHost = host,
            exceptions = temporarySiteExceptions[tabId].orEmpty(),
        )
        val persistentPaused = !tab.isIncognito && SiteExceptionRules.isPaused(
            pageHost = host,
            exceptions = permanentSiteExceptions[tab.profileId].orEmpty(),
        )
        return SiteProtectionState(
            host = host,
            isPaused = temporaryPaused || persistentPaused,
            isPersistent = persistentPaused,
            canPersist = SiteExceptionRules.mayPersist(tab.isIncognito),
            cookieBannerRemovalDisabled = isCookieBannerRemovalDisabled(tab, host),
            forceVerticalScrolling = isForcedVerticalScrolling(tab, host),
            forcePageZooming = isPageZoomingForced(tab, host),
            forceSafeArea = isSafeAreaForced(tab, host),
            thirdPartyLoginAllowed = isFederatedLoginCompatibilityEnabled(tab, pageUrls[tabId]),
            captchaCompatibilityAllowed = isCaptchaCompatibilityEnabled(tab, pageUrls[tabId]),
        )
    }

    fun addFilterRuleFromXRay(
        tabId: String,
        requestHost: String,
        action: CandyRuleAction,
        siteScoped: Boolean,
    ): CandyRule? {
        if (action == CandyRuleAction.Cosmetic) return null
        val tab = tabs.firstOrNull { it.id == tabId } ?: return null
        val safeRequestHost = CandyHostCanonicalizer.canonicalHost(requestHost) ?: return null
        val firstPartyHost = if (siteScoped) {
            val pageHost = CandyHostCanonicalizer.webHost(filterStudioTestUrl(tabId)) ?: return null
            CandyPublicSuffixRules.registrableDomain(pageHost) ?: return null
        } else {
            null
        }
        val candidate = CandyRule.new(
            action = action,
            kind = if (siteScoped) CandyRuleKind.HostPair else CandyRuleKind.RequestHost,
            requestHost = safeRequestHost,
            firstPartyHost = firstPartyHost,
            group = activity.getString(
                if (tab.isIncognito) R.string.filter_group_private else R.string.filter_group_xray,
            ),
            origin = CandyRuleOrigin.PrivacyXRay,
        )
        return addFilterRule(candidate, temporary = tab.isIncognito)
    }

    fun addFilterRule(candidate: CandyRule, temporary: Boolean = selectedTab.isIncognito): CandyRule? {
        val validated = (CandyRuleValidator.validate(candidate) as? CandyRuleValidation.Valid)?.rule
            ?: return null
        val duplicate = filterRules.firstOrNull { existing ->
            existing.id == validated.id ||
                (existing.action == validated.action &&
                existing.kind == validated.kind &&
                existing.requestHost == validated.requestHost &&
                existing.firstPartyHost == validated.firstPartyHost &&
                existing.cosmeticSelector == validated.cosmeticSelector &&
                existing.profileId == validated.profileId)
        }
        if (duplicate != null) return duplicate.takeIf { sameRuleSemantics(it, validated) }
        if (filterRules.size >= CandyRuleValidator.MAX_RULES) return null
        if (validated.kind == CandyRuleKind.CosmeticCss &&
            filterRules.count { it.kind == CandyRuleKind.CosmeticCss } >=
            CandyRuleValidator.MAX_COSMETIC_RULES
        ) return null
        filterRules += validated
        if (temporary) ephemeralRuleIds += validated.id
        onFilterRulesChanged(persist = !temporary)
        return validated
    }

    fun setFilterRuleActive(ruleId: String, active: Boolean): Boolean {
        val index = filterRules.indexOfFirst { it.id == ruleId }
        if (index < 0 || filterRules[index].active == active) return false
        filterRules[index] = filterRules[index].copy(active = active)
        onFilterRulesChanged(persist = ruleId !in ephemeralRuleIds)
        return true
    }

    fun updateFilterRule(candidate: CandyRule): CandyRule? {
        val index = filterRules.indexOfFirst { it.id == candidate.id }
        if (index < 0) return null
        val validated = (CandyRuleValidator.validate(candidate) as? CandyRuleValidation.Valid)?.rule
            ?: return null
        if (filterRules.any { it.id != validated.id && sameRuleSemantics(it, validated) }) return null
        val previous = filterRules[index]
        if (previous.kind != CandyRuleKind.CosmeticCss &&
            validated.kind == CandyRuleKind.CosmeticCss &&
            filterRules.count { it.kind == CandyRuleKind.CosmeticCss } >=
            CandyRuleValidator.MAX_COSMETIC_RULES
        ) return null
        filterRules[index] = validated.copy(hitCount = previous.hitCount)
        onFilterRulesChanged(persist = validated.id !in ephemeralRuleIds)
        return filterRules[index]
    }

    fun deleteFilterRule(ruleId: String): Boolean {
        val removed = filterRules.firstOrNull { it.id == ruleId } ?: return false
        filterRules.remove(removed)
        val temporary = ephemeralRuleIds.remove(ruleId)
        onFilterRulesChanged(persist = !temporary)
        privacySnapshots.replaceAll { _, snapshot ->
            snapshot.copy(
                domains = snapshot.domains.map { domain ->
                    if (domain.ruleDecision?.ruleId == ruleId) {
                        domain.copy(
                            ruleDecision = domain.ruleDecision.copy(
                                label = activity.getString(R.string.filter_rule_deleted),
                            ),
                        )
                    } else {
                        domain
                    }
                },
            )
        }
        return true
    }

    fun importFilterRules(text: String): CandyRulePreview = CandyRuleImport.parse(text)

    fun applyFilterImport(preview: CandyRulePreview): Int {
        if (!preview.isApplicable) return 0
        val profileIds = profiles.map(BrowserProfile::id)
        if (preview.rules.any { !CandyImportScope.isAllowed(it.profileId, profileIds) }) return 0
        val temporary = selectedTab.isIncognito
        val additions = prepareRuleBatch(preview.rules) ?: return 0
        if (additions.isEmpty()) return 0
        filterRules += additions
        if (temporary) ephemeralRuleIds += additions.map(CandyRule::id)
        onFilterRulesChanged(persist = !temporary)
        return additions.size
    }

    fun applyFilterSubscription(sourceUrl: String, preview: CandyRulePreview): Int {
        if (!preview.isApplicable || !CandyRuleValidator.isSafeHttpsUrl(sourceUrl)) return 0
        val targetScopes = preview.rules.map(CandyRule::profileId).toSet()
        if (targetScopes.size != 1) return 0
        val targetProfileId = targetScopes.first()
        if (!CandyImportScope.isAllowed(targetProfileId, profiles.map(BrowserProfile::id))) return 0
        val temporary = selectedTab.isIncognito
        val sourcePrefix = if (temporary) {
            "private-${UUID.randomUUID()}"
        } else {
            "subscription-${sourceUrl.hashCode().toUInt().toString(16)}"
        }
        val imported = CandyRuleValidator.normalizeAll(
            preview.rules.mapIndexed { index, rule ->
                rule.copy(
                    id = "$sourcePrefix-$index-${semanticRuleKey(rule).hashCode().toUInt().toString(16)}",
                    origin = CandyRuleOrigin.Subscription,
                    sourceUrl = sourceUrl,
                    updatedAtMillis = System.currentTimeMillis(),
                    group = CandyFilterPresets.groupFor(sourceUrl)
                        ?: runCatching { java.net.URI(sourceUrl).host }.getOrNull()?.take(48)
                        ?: activity.getString(R.string.filter_group_subscription),
                )
            },
        )
        if (temporary) {
            val oldIds = filterRules.asSequence()
                .filter {
                    CandySubscriptionRules.isSameSourceScope(it, sourceUrl, targetProfileId) &&
                        it.id in ephemeralRuleIds
                }
                .map(CandyRule::id)
                .toSet()
            val retained = filterRules.filterNot { it.id in oldIds }
            val persistentSourceIds = retained.asSequence()
                .filter {
                    CandySubscriptionRules.isSameSourceScope(it, sourceUrl, targetProfileId) &&
                        it.id !in ephemeralRuleIds
                }
                .map(CandyRule::id)
                .toSet()
            val additions = prepareRuleBatch(
                input = imported,
                base = retained,
                ignoreSemanticsForIds = persistentSourceIds,
            ) ?: return 0
            filterRules.removeAll { it.id in oldIds }
            ephemeralRuleIds.removeAll(oldIds)
            incognitoRuleHits.keys.removeAll(oldIds)
            filterRules += additions
            ephemeralRuleIds += additions.map(CandyRule::id)
            onFilterRulesChanged(persist = false)
            return additions.size
        }
        val oldIds = filterRules.asSequence()
            .filter {
                CandySubscriptionRules.isSameSourceScope(it, sourceUrl, targetProfileId) &&
                    it.id !in ephemeralRuleIds
            }
            .map(CandyRule::id)
            .toSet()
        val retained = filterRules.filterNot { it.id in oldIds }
        val additions = prepareRuleBatch(imported, retained) ?: return 0
        filterRules.removeAll { it.id in oldIds }
        filterRules += additions
        onFilterRulesChanged(persist = true)
        return additions.size
    }

    fun exportFilterRules(): String = CandyRuleFormat.export(
        filterRules.filterNot { it.id in ephemeralRuleIds },
    )

    private fun prepareRuleBatch(
        input: List<CandyRule>,
        base: List<CandyRule> = filterRules,
        ignoreSemanticsForIds: Set<String> = emptySet(),
    ): List<CandyRule>? {
        val existingIds = base.mapTo(mutableSetOf(), CandyRule::id)
        val existingSemantics = base.asSequence()
            .filterNot { it.id in ignoreSemanticsForIds }
            .mapTo(mutableSetOf(), CandySubscriptionRules::storageKey)
        var cosmeticCount = base.count { it.kind == CandyRuleKind.CosmeticCss }
        val additions = ArrayList<CandyRule>(input.size)
        for (inputRule in input) {
            var rule = (CandyRuleValidator.validate(inputRule) as? CandyRuleValidation.Valid)?.rule
                ?: return null
            if (rule.origin == CandyRuleOrigin.Import && rule.group == "Imported") {
                rule = rule.copy(group = activity.getString(R.string.filter_group_imported))
            }
            val semantics = CandySubscriptionRules.storageKey(rule)
            if (!existingSemantics.add(semantics)) continue
            if (rule.id in existingIds) rule = rule.copy(id = UUID.randomUUID().toString())
            if (base.size + additions.size >= CandyRuleValidator.MAX_RULES) return null
            if (rule.kind == CandyRuleKind.CosmeticCss &&
                ++cosmeticCount > CandyRuleValidator.MAX_COSMETIC_RULES
            ) return null
            existingIds += rule.id
            additions += rule
        }
        return additions
    }

    private fun semanticRuleKey(rule: CandyRule): String = listOf(
        rule.action.name,
        rule.kind.name,
        rule.requestHost.orEmpty(),
        rule.firstPartyHost.orEmpty(),
        rule.cosmeticSelector.orEmpty(),
        rule.profileId.orEmpty(),
    ).joinToString("\u0000")

    private fun sameRuleSemantics(left: CandyRule, right: CandyRule): Boolean =
        semanticRuleKey(left) == semanticRuleKey(right)

    init {
        fileChooserValidationExecutor.execute(geckoFileUploadStager::clearOrphans)
        filterRules += candyRuleRepository.load()
        userScripts += userScriptRepository.load()
        browserEngineSessionFactory.setBlockThirdPartyCookies(
            workerSettings.blockThirdPartyCookies,
        )
        webRtcProtectionMode = store.loadWebRtcProtectionMode()
        browserEngineSessionFactory.setWebRtcProtectionMode(webRtcProtectionMode)
        privacySignalSettings = store.loadPrivacySignalSettings()
        isAutoDeAmpEnabled = store.loadAutoDeAmpEnabled()
        httpsOnlyMode = store.loadHttpsOnlyMode()
        browserEngineSessionFactory.setHttpsOnlyMode(httpsOnlyMode)
        dnsOverHttpsSettings = store.loadDnsOverHttpsSettings()
        browserEngineSessionFactory.setDnsOverHttpsSettings(dnsOverHttpsSettings)
        if (capsuleWindowId == null && !BuildConfig.SYSTEM_WEBVIEW_ONLY && usesGeckoEngine) {
            browserEngineSessionFactory.setExtensionChromeHost(
                object : GeckoExtensionChromeHost {
                    override fun currentSessionIdentity(): GeckoExtensionSessionIdentity? =
                        browserEngineSessionFactory.extensionSessionIdentity(selectedTabId)
                            ?.takeIf { browserEngineSessions.containsKey(it.tabId) }

                    override fun isCurrentSession(identity: GeckoExtensionSessionIdentity): Boolean =
                        browserEngineSessions.containsKey(identity.tabId) &&
                            browserEngineSessionFactory.extensionSessionIdentity(identity.tabId) == identity

                    override fun createTab(
                        request: GeckoExtensionCreateTabRequest,
                        session: BrowserEnginePreparedSession,
                    ): String? {
                        val source = request.source
                        val managerTitle = request.managerPageTitle
                        if (managerTitle != null &&
                            (source == null || source.isPrivate || !isCurrentSession(source) ||
                                source.tabId != selectedTabId || !isRegularUserscriptManagerContext())
                        ) return null
                        val existingTabIds = tabs.mapTo(hashSetOf(), BrowserTab::id)
                        val tabId = if (request.active) {
                            this@BrowserController.createTab(
                                isIncognito = source?.isPrivate == true,
                                openerTabId = source?.tabId,
                            )
                        } else {
                            this@BrowserController.createBackgroundTab(
                                initialUrl = BLANK_URL,
                                openerTabId = source?.tabId,
                                isIncognito = source?.isPrivate == true,
                            ) ?: return null
                        }
                        if (tabId in existingTabIds) return null
                        if (request.pinned) this@BrowserController.setTabPinned(tabId, true)
                        if (
                            request.index?.let { index ->
                                !this@BrowserController.positionExtensionCreatedTab(tabId, index)
                            } == true
                        ) {
                            this@BrowserController.closeTab(tabId)
                            return null
                        }
                        // Gecko already validated this against the requesting extension's exact
                        // origin. Give only its own manager pages the ephemeral options-tab chrome.
                        if (managerTitle != null && source != null) {
                            val chrome = FirefoxExtensionOptionsTabChrome.create(
                                managerTitle,
                                requireNotNull(request.url),
                            )
                            if (chrome == null || !isCurrentSession(source)) {
                                this@BrowserController.closeTab(tabId)
                                return null
                            }
                            firefoxExtensionOptionsTabs[tabId] = chrome
                        }
                        if (!browserEngineSessionFactory.prepareSession(tabId, session)) {
                            this@BrowserController.closeTab(tabId)
                            return null
                        }
                        this@BrowserController.browserEngineSessionFor(tabId)
                        return tabId
                    }

                    override fun updateTab(request: GeckoExtensionUpdateTabRequest): Boolean {
                        if (!isCurrentSession(request.target)) return false
                        // Violentmonkey falls back to tabs.create on refusal. Never convert an
                        // existing web tab (with history) into a privileged installer.
                        val url = request.url
                        if (url != null &&
                            request.managerPageTitle != null &&
                            (!isRegularUserscriptManagerContext() ||
                                firefoxExtensionOptionsTabs[request.target.tabId]?.owns(url) != true)
                        ) return false
                        request.pinned?.let { pinned ->
                            this@BrowserController.setTabPinned(request.target.tabId, pinned)
                        }
                        request.muted?.let { muted ->
                            if (!this@BrowserController.setExtensionTabMuted(
                                    tabId = request.target.tabId,
                                    muted = muted,
                                )
                            ) {
                                return false
                            }
                        }
                        if (request.active == true) {
                            this@BrowserController.selectTab(request.target.tabId)
                        }
                        return true
                    }

                    override fun closeTab(target: GeckoExtensionSessionIdentity): Boolean {
                        if (!isCurrentSession(target)) return false
                        val before = tabs.size
                        this@BrowserController.closeTab(target.tabId)
                        return tabs.size < before
                    }

                    override fun openPopup(
                        popup: GeckoExtensionPopupIdentity,
                        session: BrowserEnginePreparedSession,
                        toggle: Boolean,
                    ): Boolean {
                        if (!isCurrentSession(popup.owner)) return false
                        this@BrowserController.releaseFirefoxExtensionPopupView()
                        val view = browserEngineSessionFactory.createExtensionPopupView(
                            activity,
                            session,
                        ) { request ->
                            if (firefoxExtensionPopupIdentity == popup && isCurrentSession(popup.owner)) {
                                showFirefoxExtensionChoice(popup, request)
                            } else {
                                request.response.dismiss()
                            }
                        } ?: return false
                        firefoxExtensionPopupIdentity = popup
                        firefoxExtensionPopupView = view
                        return true
                    }

                    override fun closePopup(popup: GeckoExtensionPopupIdentity) {
                        if (firefoxExtensionPopupIdentity != popup) return
                        this@BrowserController.releaseFirefoxExtensionPopupView()
                    }

                    override fun openOptionsPage(
                        extensionId: String,
                        title: String,
                        owner: GeckoExtensionSessionIdentity,
                        url: String,
                        openInTab: Boolean,
                    ): String? = openFirefoxExtensionOptionsPage(owner, title, url)

                    override fun onActionsChanged(actions: List<GeckoExtensionActionState>) {
                        firefoxExtensionActions.clear()
                        firefoxExtensionActions.addAll(actions)
                    }

                },
            )
        }
        if (capsuleWindowId == null) {
            browserEngineSessionFactory.setToppingInteractionDelegate(
                object : GeckoToppingInteractionDelegate {
                    override fun onMenuCommandsChanged(
                        tabId: String,
                        commands: List<UserScriptMenuCommand>,
                    ) {
                        if (commands.isEmpty()) {
                            userScriptCommandsByTab.remove(tabId)
                        } else {
                            userScriptCommandsByTab[tabId] = commands
                        }
                    }

                    override fun onOpenTab(request: UserScriptOpenTabRequest) {
                        openUserScriptTab(request)
                    }
                },
            )
            browserEngineSessionFactory.setToppingHostStateListener { state ->
                isUserScriptSupportedState = state == GeckoToppingHostState.Ready
            }
        }
        browserEngineSessionFactory.reconcileToppings(userScripts)
        rebuildCandyMatcher()
        val nowMillis = System.currentTimeMillis()
        snoozedTabs += (if (capsuleWindowId == null) snoozedTabStore.load() else emptyList()).map { snoozed ->
            snoozed.copy(tab = GeckoInternalPageRules.restoreTab(snoozed.tab, browserEngineKind))
        }
        candyTrailRepository.processPendingRedactions()
        blockerSettings = workerSettings
        inactiveTabLifetime = store.loadInactiveTabLifetime()
        lastActiveTabTimeoutMinutes = store.loadLastActiveTabTimeoutMinutes()
        searxngSettings = store.loadSearxngSettings()
        residentTabLimit = store.loadResidentTabLimit()
        searchEngine = store.loadSearchEngine()
        searchShortcuts = store.loadSearchShortcuts()
        pageTranslationProvider = store.loadPageTranslationProvider()
        customWorkflowRuntime.load()
        linkLongPressAction = store.loadLinkLongPressAction()
        linkPeekSwipeAction = store.loadLinkPeekSwipeAction()
        linkPeekTabsNextToCurrentEnabled = store.loadLinkPeekTabsNextToCurrentEnabled()
        addressBarLongPressAction = store.loadAddressBarLongPressAction()
        linkPeekActionLayout = store.loadLinkPeekActionLayout()
        browserMenuLayout = store.loadBrowserMenuLayout()
        isSearchEnginePickerVisible = store.loadSearchEnginePickerVisible()
        isAiModeToggleVisible = store.loadAiModeToggleVisible()
        isStatusBarScrollEnabled = store.loadStatusBarScrollEnabled()
        statusBarScrollTargetWidthPercent = store.loadStatusBarScrollTargetWidthPercent()
        isRecallEnabled = store.loadRecallEnabled()
        historyRecordingMode = historyRepository.recordingMode()
        historyRetentionDays = historyRepository.retentionDays()
        historyRepository.addRetentionListener(historyRetentionListener)
        if (!isRecallEnabled) recallRepository.clearAsync()
        searchSuggestionProvider = store.loadSearchSuggestionProvider(
            fallback = defaultSearchSuggestionProvider(),
        )
        isHistorySuggestionsEnabled = store.loadHistorySuggestionsEnabled()
        dismissResistancePercent = store.loadDismissResistancePercent()
        tabOverviewMode = store.loadTabOverviewMode()
        tabOverviewGridColumns = store.loadTabOverviewGridColumns()
        tabStackFolderMode = store.loadTabStackFolderMode()
        tabListStartsAtBottom = store.loadTabListStartsAtBottom()
        newTabsInCurrentStackEnabled = store.loadNewTabsInCurrentStackEnabled()
        isNewTabAddressFocusEnabled = store.loadNewTabAddressFocusEnabled()
        autoCreateLinkStacksEnabled = store.loadAutoCreateLinkStacksEnabled()
        automaticTabSortingEnabled = store.loadAutomaticTabSortingEnabled()
        isClosedTabUndoEnabled = store.loadClosedTabUndoEnabled()
        isAddressBarDockingEnabled = store.loadAddressBarDockingEnabled()
        isExternalLinkPreviewEnabled = store.loadExternalLinkPreviewEnabled()
        externalLinkPreviewProfileId = store.loadExternalLinkPreviewProfileId()
        externalAppLinkHandling = store.loadExternalAppLinkHandling()
        externalAppSiteExceptions = store.loadExternalAppSiteExceptions()
        val storedAddressBarDockPlacement = store.loadAddressBarDockPlacement()
        lastAddressBarDockPlacement = store.loadLastAddressBarDockPlacement()
            ?: storedAddressBarDockPlacement
            ?: AddressBarDockPlacement.Default
        addressBarDockPlacement = storedAddressBarDockPlacement
            .takeIf { isAddressBarDockingEnabled }
        if (!isAddressBarDockingEnabled && storedAddressBarDockPlacement != null) {
            store.saveAddressBarDockPlacement(null)
        }
        addressBarActionLayout = store.loadAddressBarActionLayout()
        isFullImmersiveModeEnabled = store.loadFullImmersiveModeEnabled()
        isAddressBarSwipeModeEnabled = store.loadAddressBarSwipeModeEnabled()
        isHideAddressBarOnScrollEnabled = store.loadHideAddressBarOnScrollEnabled()
        isCompactAddressBarAfterLoadEnabled = store.loadCompactAddressBarAfterLoadEnabled()
        isStartupAnimationEnabled = store.loadStartupAnimationEnabled()
        startupAddressFocusMode = store.loadStartupAddressFocusMode()
        isHttpPasswordAutofillEnabled = store.loadHttpPasswordAutofillEnabled()
        isFavoriteLaunchAnimationEnabled = store.loadFavoriteLaunchAnimationEnabled()
        favoriteAnimationSpeed = store.loadFavoriteAnimationSpeed()
        homePageSettings = store.loadHomePageSettings()
        isOpenHomeOnStartupEnabled = store.loadOpenHomeOnStartupEnabled()
        isScrollBarEnabled = store.loadScrollBarEnabled()
        inlineMediaPlayerMode = store.loadInlineMediaPlayerMode()
        inlineMediaPlayerSeekSettings = store.loadInlineMediaPlayerSeekSettings()
        isDeveloperOptionsUnlocked = store.loadDeveloperOptionsUnlocked()
        developerSettings = store.loadDeveloperSettings()
        GeckoLogging.setPrivateBrowsingActive(
            active = tabs.any(BrowserTab::isIncognito),
            owner = appLogPrivacyOwner,
        )
        AppLogging.setPrivateBrowsingActive(
            active = tabs.any(BrowserTab::isIncognito),
            owner = appLogPrivacyOwner,
        )
        GeckoLogging.configure(developerSettings)
        AppLogging.record(AppLogEvent.BrowserStarted)
        publishBrowserChromeScrollDispatchMode(
            developerSettings.browserChromeScrollDispatchMode,
        )
        isProfileIsolationSupportedState = usesGeckoEngine ||
            SystemWebViewBrowserEngineFactory.supportsMultiProfile()
        isVideoAutoplayBlocked =
            isVideoAutoplayBlockingSupported && store.loadVideoAutoplayBlocked()
        appearanceSettings = store.loadAppearanceSettings()
        browserEngineSessionFactory.onConfigurationChanged(activity.resources.configuration)
        applyWebContentAppearance(appearanceSettings)
        browserEngineSessionFactory.setWebContentFontSizeFactor(
            appearanceSettings.webContentFontSizePercent / 100f,
        )
        downloadSettings = store.loadDownloadSettings()
        refreshExternalDownloadManagers()
        store.clearLegacyWebContentEdgeToEdgePreference()
        profilesEnabled = store.loadProfilesEnabled()
        isDefaultBrowser = DefaultBrowserRole.isHeld(activity)
        val (restoredProfiles, restoredActiveProfileId) = store.loadProfiles()
        profiles += restoredProfiles.take(MAX_PROFILES)
        lockedProfileIds = profiles.asSequence()
            .filter { profile ->
                profile.protection != null && !ProfileProtectionSession.isUnlocked(profile.id)
            }
            .mapTo(linkedSetOf(), BrowserProfile::id)
        val restoredProfileIds = profiles.mapTo(mutableSetOf(), BrowserProfile::id)
        siteCapsules += siteCapsuleStore.load()
            .filter { capsule -> capsule.profileId in restoredProfileIds }
            .let(SiteCapsuleRules::bounded)
        siteCapsuleStore.save(siteCapsules)
        siteCapsuleIconStore.cleanup(siteCapsules.mapTo(hashSetOf(), SiteCapsule::id))
        permanentSiteExceptions = permanentSiteExceptions
            .filterKeys(restoredProfileIds::contains)
            .mapValues { (_, hosts) ->
                hosts.mapNotNull(SiteExceptionRules::normalizedException)
                    .take(SiteExceptionRules.MAX_PER_PROFILE)
                    .toSet()
            }
        store.savePermanentSiteExceptions(permanentSiteExceptions)
        permanentSitePrivacyOverrides = permanentSitePrivacyOverrides
            .filterKeys(restoredProfileIds::contains)
        store.saveSitePrivacyOverrides(permanentSitePrivacyOverrides)
        permanentMutedDomains.keys.retainAll(restoredProfileIds)
        store.saveMutedDomains(permanentMutedDomains.toMap())
        permanentDesktopViewDomains.keys.retainAll(restoredProfileIds)
        store.saveDesktopViewDomains(permanentDesktopViewDomains.toMap())
        permanentAlwaysBlockPopupDomains.keys.retainAll(restoredProfileIds)
        store.saveAlwaysBlockPopupDomains(permanentAlwaysBlockPopupDomains.toMap())
        activeProfileId = if (profilesEnabled) {
            restoredActiveProfileId.takeIf { id -> profiles.any { it.id == id } }
        } else {
            null
        } ?: profiles.first().id
        val configuredWallpapers = profiles.flatMapTo(hashSetOf()) { profile ->
            buildList {
                if (profile.newTabWallpaper != null) {
                    add(profile.id to ProfileWallpaperTarget.NewTab)
                }
                if (profile.tabSwitcherWallpaper != null) {
                    add(profile.id to ProfileWallpaperTarget.TabSwitcher)
                }
            }
        }
        profileWallpaperExecutor.execute {
            profileWallpaperStore.migrateLegacy(
                configuredWallpapers.mapTo(hashSetOf()) { (profileId, _) -> profileId },
            )
            profileWallpaperStore.cleanup(configuredWallpapers)
        }
        refreshActiveProfileWallpaper()
        val (restoredTabs, restoredSelection) = store.loadTabs(nowMillis)
        pendingBootstrapRecoveryTabIds += restoredTabs.asSequence()
            .filter { tab -> GeckoBootstrapRecoveryRules.hasPoisonedAddress(tab.url) }
            .map(BrowserTab::id)
        historyRevision++
        applyFavoriteLibrary(store.loadFavoriteLibrary())
        refreshFavoriteFavicons()
        val profileIds = profiles.mapTo(mutableSetOf(), BrowserProfile::id)
        tabs += restoredTabs.take(MAX_TABS).map { tab ->
            val recoveredTab = GeckoInternalPageRules.restoreTab(
                GeckoBootstrapRecoveryRules.resetPoisonedTab(tab),
                browserEngineKind,
            )
            if (recoveredTab.profileId in profileIds) {
                recoveredTab
            } else {
                recoveredTab.copy(profileId = profiles.first().id)
            }
        }
        val tabsBeforeInitialSnoozeRestore = tabs.toList()
        val snoozedBeforeInitialRestore = snoozedTabs.toList()
        val initialSnoozeRestore = SnoozeRestoreRules.restoreDue(
            tabs = tabs,
            snoozedTabs = snoozedTabs,
            profiles = profiles,
            activeProfileId = activeProfileId,
            nowMillis = nowMillis,
            maxTabs = MAX_TABS,
        )
        if (initialSnoozeRestore.completedTabIds.isNotEmpty()) {
            tabs.clear()
            tabs += initialSnoozeRestore.tabs
            val remaining = snoozedTabs.filterNot {
                it.tab.id in initialSnoozeRestore.completedTabIds
            }
            snoozedTabs.clear()
            snoozedTabs += remaining
        }
        if (activeTabs.isEmpty()) tabs += newTabState(nowMillis = nowMillis)
        val rememberedSelection = profiles.first { it.id == activeProfileId }.selectedTabId
        selectedTabId = rememberedSelection
            ?.takeIf { id -> activeTabs.any { it.id == id } }
            ?: restoredSelection?.takeIf { id -> activeTabs.any { it.id == id } }
            ?: activeTabs.first().id
        rememberSelectedTab(activeProfileId, selectedTabId)
        pruneStaleTabs(nowMillis, persistChanges = false)
        touchTab(selectedTabId, nowMillis)
        if (initialSnoozeRestore.completedTabIds.isNotEmpty()) {
            val snapshotPersisted = store.saveTabsAndSnoozedImmediately(
                tabs = persistableTabs(tabs),
                selectedTabId = selectedTabId,
                snoozedTabs = snoozedTabs,
            )
            val startupSnapshot = SnoozeRestoreRules.settleStartupRestore(
                originalTabs = tabsBeforeInitialSnoozeRestore,
                originalSnoozedTabs = snoozedBeforeInitialRestore,
                restoredTabs = tabs.toList(),
                remainingSnoozedTabs = snoozedTabs.toList(),
                snapshotPersisted = snapshotPersisted,
            )
            if (snapshotPersisted) {
                SnoozeWakeNotifier(activity).notifyRestored(
                    tabs.filter {
                        it.id in initialSnoozeRestore.restoredTabIds &&
                            (profilesEnabled || it.profileId == profiles.first().id)
                    },
                )
            } else {
                tabs.clear()
                tabs += startupSnapshot.tabs
                snoozedTabs.clear()
                snoozedTabs += startupSnapshot.snoozedTabs
                if (activeTabs.isEmpty()) tabs += newTabState(nowMillis = nowMillis)
                selectedTabId = rememberedSelection
                    ?.takeIf { id -> activeTabs.any { it.id == id } }
                    ?: restoredSelection?.takeIf { id -> activeTabs.any { it.id == id } }
                    ?: activeTabs.first().id
                rememberSelectedTab(activeProfileId, selectedTabId)
                touchTab(selectedTabId, nowMillis)
            }
        }
        tabStacks += store.loadTabStacks(tabs)
        persist()
        geckoSessionStateStore.prune(
            (tabs.asSequence() + snoozedTabs.asSequence().map(SnoozedTab::tab))
                .filterNot(BrowserTab::isIncognito)
                .mapTo(linkedSetOf(), BrowserTab::id) + BrowserSessionStore.allPersistentTabIds(activity),
        )
        webViewStateRepository.prune(
            (tabs.asSequence() + snoozedTabs.asSequence().map(SnoozedTab::tab))
                .filterNot(BrowserTab::isIncognito)
                .mapTo(linkedSetOf(), BrowserTab::id) + BrowserSessionStore.allPersistentTabIds(activity),
        )
        restorePersistedPreviews()
        restorePersistedFavicons()
        restorePersistedCandyTrails()
        if (capsuleWindowId == null) {
            SnoozeRuntimeRegistry.register(snoozeRestoreCallback)
            snoozeScheduler.schedule(snoozedTabs, nowMillis)
        }
        if (capsuleWindowId == null) {
            PrivateTabsRuntimeRegistry.register(closeAllPrivateTabsCallback)
            syncObservation = syncRepository.observe { state ->
                mainHandler.post {
                    if (!destroyed) applySyncRepositoryState(state)
                }
            }
            mozillaSyncObservation = mozillaSyncRepository.observe { state ->
                mainHandler.post {
                    if (!destroyed) applyMozillaSyncState(state)
                }
            }
            mozillaSyncScope.launch { mozillaSyncRepository.start() }
        }
    }

    fun attachSelectedBrowserEngineView(
        container: FrameLayout,
        backdropCaptureEnabled: Boolean = false,
        onContentPresented: ((String) -> Unit)? = null,
    ): View? {
        if (browsingDataClearPending || isActiveProfileLocked) {
            container.removeAllViews()
            return null
        }
        return attachSelectedGeckoView(
            container = container,
            onContentPresented = onContentPresented,
            backdropCaptureEnabled = backdropCaptureEnabled,
        )
    }

    internal fun requestSelectedBrowserEngineFocus(): Boolean {
        if (browserChromeOwnsIme) return false
        val binding = selectedAttachedBrowserEngineBinding() ?: return false
        val selectedView = binding.view
        if (selectedView.hasFocus()) return false
        return binding.session.requestEngineFocus(selectedView)
    }

    internal fun dispatchGenericMotionEventToSelectedBrowserEngine(
        event: MotionEvent,
    ): Boolean {
        val binding = selectedAttachedBrowserEngineBinding() ?: return false
        return binding.session.dispatchEngineGenericMotionEvent(binding.view, event)
    }

    internal fun replayFirstKeyStrokeToSelectedBrowserEngine(event: KeyEvent): Boolean {
        val binding = selectedAttachedBrowserEngineBinding() ?: return false
        val selectedView = binding.view
        val downEvent = KeyEvent(event)
        val upEvent = KeyEvent.changeAction(event, KeyEvent.ACTION_UP)
        selectedView.postOnAnimation {
            binding.session.dispatchEngineKeyEvent(selectedView, downEvent)
            binding.session.dispatchEngineKeyEvent(selectedView, upEvent)
        }
        return true
    }

    internal fun cancelSelectedBrowserEngineTouch() {
        contentTouchCancellationGeneration++
        val binding = selectedAttachedBrowserEngineBinding() ?: return
        binding.session.cancelEngineTouch(binding.view)
    }

    private fun selectedAttachedBrowserEngineBinding(): GeckoViewBinding? = geckoViewBindings.values
        .firstOrNull { binding -> binding.tabId == selectedTabId }
        ?.takeIf { binding -> binding.view.isAttachedToWindow }

    private fun selectedAttachedBrowserEngineView(): View? =
        selectedAttachedBrowserEngineBinding()?.view

    private fun attachSelectedGeckoView(
        container: FrameLayout,
        onContentPresented: ((String) -> Unit)?,
        backdropCaptureEnabled: Boolean,
    ): View? {
        if (usesGeckoEngine && isGeckoViewBindingStopped) return null
        val selectedSessionIsBeingReleased =
            browserEngineSessions[selectedTabId] in geckoViewSessionsBeingReleased
        if (isGeckoViewBindingMutationInProgress || selectedSessionIsBeingReleased) {
            if (
                !isGeckoViewBindingMutationInProgress ||
                container !in geckoViewMutationHosts
            ) {
                scheduleGeckoViewAttachRetry(
                    container = container,
                    onContentPresented = onContentPresented,
                    backdropCaptureEnabled = backdropCaptureEnabled,
                )
            }
            val binding = geckoViewBindings[container]
            return binding?.view?.takeIf { view ->
                binding.tabId == selectedTabId && view.parent === container
            }
        }
        isGeckoViewBindingMutationInProgress = true
        geckoViewMutationHosts += container
        return try {
            attachSelectedGeckoViewOnce(
                container = container,
                onContentPresented = onContentPresented,
                backdropCaptureEnabled = backdropCaptureEnabled,
            )
        } finally {
            geckoViewMutationHosts.clear()
            isGeckoViewBindingMutationInProgress = false
        }
    }

    private fun scheduleGeckoViewAttachRetry(
        container: FrameLayout,
        onContentPresented: ((String) -> Unit)?,
        backdropCaptureEnabled: Boolean,
    ) {
        val pending = pendingGeckoViewAttachRetries[container]
        val retryToken = pending?.token ?: Any()
        pendingGeckoViewAttachRetries[container] = PendingGeckoViewAttach(
            token = retryToken,
            onContentPresented = onContentPresented,
            backdropCaptureEnabled = backdropCaptureEnabled,
        )
        if (pending != null) return
        container.post {
            val request = pendingGeckoViewAttachRetries[container]
                ?.takeIf { candidate -> candidate.token === retryToken }
                ?: return@post
            pendingGeckoViewAttachRetries.remove(container)
            if (!destroyed && container.isAttachedToWindow) {
                attachSelectedGeckoView(
                    container = container,
                    onContentPresented = request.onContentPresented,
                    backdropCaptureEnabled = request.backdropCaptureEnabled,
                )
            }
        }
    }

    private fun attachSelectedGeckoViewOnce(
        container: FrameLayout,
        onContentPresented: ((String) -> Unit)?,
        backdropCaptureEnabled: Boolean,
    ): View? {
        fun awaitContent(binding: GeckoViewBinding) {
            if (onContentPresented == null) return
            binding.session.awaitContentPresented {
                val generation = binding.session.contentPresentationGeneration
                container.post {
                    if (
                        geckoViewBindings[container] !== binding ||
                        binding.tabId != selectedTabId ||
                        binding.view.parent !== container
                    ) return@post
                    if (
                        generation != binding.session.contentPresentationGeneration ||
                        !binding.session.isContentPresented
                    ) {
                        awaitContent(binding)
                        return@post
                    }
                    onContentPresented(binding.tabId)
                }
            }
        }

        val current = geckoViewBindings[container]
        current
            ?.takeIf { binding -> binding.tabId == selectedTabId }
            ?.session
            ?.let { session ->
                session.setBackdropCaptureEnabled(backdropCaptureEnabled)
                session.setBackdropBlurRegion(selectedBrowserBackdropBlurRegion)
            }
        if (current?.tabId == selectedTabId && current.view.parent === container) {
            runPendingInitialNavigationWhenViewReady(current)
            awaitContent(current)
            return current.view
        }
        val presentation = geckoMediaPresentation
        val presentationHost = fullscreenVideoState?.host
        if (
            current?.view === presentation?.view &&
            presentationHost == FullscreenVideoHost.Overlay
        ) {
            return current?.view
        }
        if (
            presentation?.tabId == selectedTabId &&
            presentationHost == FullscreenVideoHost.Overlay
        ) {
            container.removeAllViews()
            return null
        }
        if (
            presentation?.tabId == selectedTabId &&
            presentationHost == FullscreenVideoHost.BrowserViewport
        ) {
            val transferablePresentation = geckoViewBindings.entries.firstOrNull { (_, binding) ->
                binding.tabId == selectedTabId &&
                    binding.session === presentation.session &&
                    binding.view === presentation.view
            }
            if (transferablePresentation != null) {
                val binding = transferablePresentation.value
                current?.takeIf { currentBinding -> currentBinding.view !== binding.view }
                    ?.let { currentBinding ->
                        geckoViewBindings.remove(container)
                        releaseGeckoView(currentBinding.session, currentBinding.view)
                    }
                (binding.view.parent as? ViewGroup)?.removeView(binding.view)
                geckoViewBindings.remove(transferablePresentation.key)
                container.removeAllViews()
                container.addView(
                    binding.view,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    ),
                )
                geckoViewBindings[container] = binding
                dispatchCurrentWindowInsets(binding.view, binding.tabId)
                runPendingInitialNavigationWhenViewReady(binding)
                awaitContent(binding)
                return binding.view
            }
        }
        if (current?.tabId == selectedTabId && current.view.parent == null) {
            container.removeAllViews()
            attachGeckoViewBinding(container, current)
            dispatchCurrentWindowInsets(current.view, current.tabId)
            runPendingInitialNavigationWhenViewReady(current)
            awaitContent(current)
            return current.view
        }
        current?.let { binding ->
            releaseGeckoView(binding.session, binding.view)
            geckoViewBindings.remove(container)
        }
        container.removeAllViews()
        val tabId = selectedTabId
        val engineSession = browserEngineSessionFor(tabId)
        engineSession.setBackdropCaptureEnabled(backdropCaptureEnabled)
        engineSession.setBackdropBlurRegion(selectedBrowserBackdropBlurRegion)
        val transferable = geckoViewBindings.entries.firstOrNull { (host, binding) ->
            host !== container &&
                binding.tabId == tabId &&
                binding.session === engineSession &&
                binding.view !== geckoMediaPresentation?.view
        }
        if (transferable != null) {
            val sourceContainer = transferable.key
            val binding = transferable.value
            geckoViewMutationHosts += sourceContainer
            (binding.view.parent as? ViewGroup)?.removeView(binding.view)
            geckoViewBindings.remove(sourceContainer)
            attachGeckoViewBinding(container, binding)
            dispatchCurrentWindowInsets(binding.view, binding.tabId)
            runPendingInitialNavigationWhenViewReady(binding)
            awaitContent(binding)
            return binding.view
        }
        val mediaPresentationOwnsRenderer = geckoMediaPresentation?.let { presentation ->
            presentation.tabId == tabId &&
                presentation.session === engineSession &&
                geckoViewBindings.values.any { binding ->
                    binding.tabId == tabId &&
                        binding.session === engineSession &&
                        binding.view === presentation.view
                }
        } == true
        if (mediaPresentationOwnsRenderer) return null
        val view = engineSession.createView(container.context)
        val binding = GeckoViewBinding(
            tabId = tabId,
            session = engineSession,
            view = view,
        )
        attachGeckoViewBinding(container, binding)
        dispatchCurrentWindowInsets(view, tabId)
        runPendingInitialNavigationWhenViewReady(binding)
        awaitContent(binding)
        return view
    }

    private fun runPendingInitialNavigationWhenViewReady(binding: GeckoViewBinding) {
        val pending = pendingInitialBrowserEngineNavigations[binding.tabId]
            ?.takeIf { candidate -> candidate.session === binding.session }
            ?: return
        if (pending.command == null && pending.extensionUrl == null) return
        pending.observeLayout(binding.view) { view ->
            if (
                pendingInitialBrowserEngineNavigations[binding.tabId] !== pending ||
                browserEngineSessions[binding.tabId] !== binding.session
            ) {
                pending.stopObservingLayout()
                return@observeLayout
            }
            if (
                !view.isAttachedToWindow ||
                view.width <= 0 ||
                view.height <= 0 ||
                geckoViewBindings.values.none { candidate -> candidate === binding }
            ) return@observeLayout
            removePendingInitialBrowserEngineNavigation(binding.tabId)
            if (pending.extensionUrl != null) {
                pending.session.loadExtensionUrl(pending.extensionUrl)
            } else {
                pending.command?.let(pending.session::execute)
            }
        }
    }

    private fun setPendingInitialBrowserEngineNavigation(
        tabId: String,
        pending: PendingInitialBrowserEngineNavigation,
    ) {
        pendingInitialBrowserEngineNavigations.put(tabId, pending)?.stopObservingLayout()
    }

    private fun removePendingInitialBrowserEngineNavigation(
        tabId: String,
    ): PendingInitialBrowserEngineNavigation? =
        pendingInitialBrowserEngineNavigations.remove(tabId)?.also { pending ->
            pending.stopObservingLayout()
        }

    /** Registers ownership before addView can synchronously re-enter Compose's AndroidView update. */
    private fun attachGeckoViewBinding(
        container: FrameLayout,
        binding: GeckoViewBinding,
    ) {
        geckoViewBindings[container] = binding
        try {
            // Seeded session geometry preserves warm pages. Reconcile a changed window or
            // policy before its replacement renderer can publish a visible surface.
            lastWindowInsets?.let { insets ->
                applyGeckoWindowInsets(binding.view, binding.tabId, insets)
            }
            container.addView(
                binding.view,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        } catch (failure: RuntimeException) {
            if (geckoViewBindings[container] === binding) {
                geckoViewBindings.remove(container)
                releaseGeckoView(binding.session, binding.view)
            }
            throw failure
        }
    }

    private fun releaseGeckoView(
        session: AndroidBrowserEngineSessionPort,
        view: View,
    ) {
        geckoViewSessionsBeingReleased += session
        try {
            session.releaseView(view)
        } finally {
            geckoViewSessionsBeingReleased -= session
        }
    }

    fun onWindowInsetsChanged(insets: WindowInsetsCompat) {
        val previousInsets = lastWindowInsets
        lastWindowInsets = insets
        val isPageImeVisible = AddressBarAutoDockRules.shouldProbeForImeState(
            isImeVisible = insets.isVisible(WindowInsetsCompat.Type.ime()),
            browserChromeOwnsIme = browserChromeOwnsIme,
        )
        val wasPageImeVisible = AddressBarAutoDockRules.shouldProbeForImeState(
            isImeVisible = previousInsets?.isVisible(WindowInsetsCompat.Type.ime()) == true,
            browserChromeOwnsIme = browserChromeOwnsIme,
        )
        if (isPageImeVisible) {
            scheduleAddressBarAutoDockProbe(
                tabId = selectedTab.id,
                url = selectedTab.url,
                requiresPageIme = true,
            )
        } else if (wasPageImeVisible) {
            scheduleSelectedAddressBarAutoDockProbe()
        }
        if (
            browserChromeOwnsIme &&
            previousInsets != null &&
            hasSameNonImeInsets(previousInsets, insets)
        ) {
            return
        }
        // Compose owns the root inset listener. AndroidView children do not receive that
        // callback, so forward every change to the active engine views.
        dispatchWindowInsetsToAttachedEngineViews(insets)
        if (
            previousInsets?.getInsets(SAFE_AREA_INSET_TYPES)?.top !=
            insets.getInsets(SAFE_AREA_INSET_TYPES).top
        ) {
            refreshGeckoContentTopInsetPolicies()
        }
        if (
            FullscreenVideoRules.isMediaLayoutRestorationInsetReady(
                isImeVisible = insets.isVisible(WindowInsetsCompat.Type.ime()),
                isStatusBarVisible = insets.isVisible(WindowInsetsCompat.Type.statusBars()),
                statusBarTopInset = insets
                    .getInsets(WindowInsetsCompat.Type.statusBars())
                    .top,
            )
        ) {
            startPendingMediaLayoutRestoration()
        }
    }

    fun refreshWindowInsets() {
        // Android may hide the IME while Candy is stopped or behind another window without
        // delivering a changed inset to the content listener. Release stale renderer margins
        // from the current root snapshot, then request a fresh traversal after focus returns.
        ViewCompat.getRootWindowInsets(activity.window.decorView)?.let(::onWindowInsetsChanged)
        ViewCompat.requestApplyInsets(activity.findViewById(android.R.id.content))
    }

    private fun scheduleMediaLayoutRestoration(
        view: View,
        onCancelled: () -> Unit = {},
        restore: (acceptCompletion: () -> Boolean) -> Unit,
    ) {
        cancelPendingMediaLayoutRestoration()
        val request = mediaLayoutRestorationGate.begin(onCancelled)
        val pending = PendingMediaLayoutRestoration(
            request = request,
            view = view,
            restore = restore,
        )
        pendingMediaLayoutRestoration = pending
        isMediaLayoutRestorationPending = true
        ViewCompat.requestApplyInsets(view)
        view.postOnAnimation {
            view.postOnAnimation {
                val pending = pendingMediaLayoutRestoration
                    ?.takeIf { candidate -> candidate.request === request }
                    ?: return@postOnAnimation
                val insets = ViewCompat.getRootWindowInsets(pending.view) ?: lastWindowInsets
                if (
                    insets != null && FullscreenVideoRules.isMediaLayoutRestorationInsetReady(
                        isImeVisible = insets.isVisible(WindowInsetsCompat.Type.ime()),
                        isStatusBarVisible = insets
                            .isVisible(WindowInsetsCompat.Type.statusBars()),
                        statusBarTopInset = insets
                            .getInsets(WindowInsetsCompat.Type.statusBars())
                            .top,
                    )
                ) {
                    startPendingMediaLayoutRestoration()
                }
            }
        }
        mediaLayoutRestorationTimeout = Runnable {
            if (pendingMediaLayoutRestoration?.request === request) {
                startPendingMediaLayoutRestoration()
            }
        }.also { timeout ->
            mainHandler.postDelayed(timeout, MEDIA_LAYOUT_RESTORATION_INSET_TIMEOUT_MILLIS)
        }
    }

    private fun startPendingMediaLayoutRestoration() {
        val pending = pendingMediaLayoutRestoration ?: return
        if (pending.started) return
        pending.started = true
        mediaLayoutRestorationTimeout?.let(mainHandler::removeCallbacks)
        mediaLayoutRestorationTimeout = null
        requestMediaLayoutBeforeContentRestore(pending.view) {
            pending.restore {
                if (pendingMediaLayoutRestoration !== pending) {
                    return@restore false
                }
                // The content ACK only confirms DOM geometry. Keep the cover until the Gecko
                // host has also received its layout/inset passes and drawn after them.
                val windowView = activity.window.decorView
                fun finishAfterHostFrames() {
                    if (
                        pendingMediaLayoutRestoration === pending &&
                        mediaLayoutRestorationGate.complete(pending.request)
                    ) {
                        pendingMediaLayoutRestoration = null
                        isMediaLayoutRestorationPending = false
                    }
                }
                fun awaitHostFrames(remaining: Int) {
                    if (remaining == 0) {
                        finishAfterHostFrames()
                    } else {
                        windowView.postOnAnimation { awaitHostFrames(remaining - 1) }
                    }
                }
                awaitHostFrames(3)
                mainHandler.postDelayed(
                    { finishAfterHostFrames() },
                    MEDIA_LAYOUT_RESTORATION_FRAME_TIMEOUT_MILLIS,
                )
                true
            }
        }
    }

    private fun requestMediaLayoutBeforeContentRestore(
        view: View,
        onReady: () -> Unit,
    ) {
        ViewCompat.requestApplyInsets(view)
        view.requestLayout()
        view.invalidate()
        (view.parent as? View)?.requestLayout()
        view.postOnAnimation {
            view.postOnAnimation(onReady)
        }
    }

    private fun cancelPendingMediaLayoutRestoration() {
        val pending = pendingMediaLayoutRestoration ?: return
        pendingMediaLayoutRestoration = null
        mediaLayoutRestorationTimeout?.let(mainHandler::removeCallbacks)
        mediaLayoutRestorationTimeout = null
        isMediaLayoutRestorationPending = false
        mediaLayoutRestorationGate.cancel()
    }

    fun setBrowserChromeOwnsIme(ownsIme: Boolean) {
        if (browserChromeOwnsIme == ownsIme) return
        browserChromeOwnsIme = ownsIme
        if (ownsIme) {
            cancelAddressBarAutoDockProbe()
        } else {
            scheduleSelectedAddressBarAutoDockProbe()
        }
        val insets = lastWindowInsets ?: return
        dispatchWindowInsetsToAttachedEngineViews(insets)
    }

    private fun dispatchWindowInsetsToAttachedEngineViews(insets: WindowInsetsCompat) {
        geckoViewBindings.values.forEach { binding ->
            if (binding.view.isAttachedToWindow) {
                applyGeckoWindowInsets(
                    view = binding.view,
                    tabId = binding.tabId,
                    insets = insets,
                    isInsideSafeDrawingHost = isFullscreenVideoInsideSafeDrawingHost(binding.view),
                )
            }
        }
        geckoLinkPeekBindings.values.forEach { binding ->
            if (binding.view.isAttachedToWindow) {
                applyGeckoWindowInsets(
                    view = binding.view,
                    tabId = null,
                    insets = insets,
                    isInsideSafeDrawingHost = true,
                )
            }
        }
        externalLinkPreviewRuntime?.binding?.view
            ?.takeIf(View::isAttachedToWindow)
            ?.let { view -> applyGeckoWindowInsets(view, tabId = null, insets) }
    }

    fun detachBrowserEngineView(container: FrameLayout) {
        pendingGeckoViewAttachRetries.remove(container)
        if (isGeckoViewBindingMutationInProgress) {
            if (container !in geckoViewMutationHosts) {
                mainHandler.post { if (!destroyed) detachBrowserEngineView(container) }
            }
            return
        }
        isGeckoViewBindingMutationInProgress = true
        geckoViewMutationHosts += container
        try {
            val binding = geckoViewBindings[container]
            if (binding?.view === geckoMediaPresentation?.view) {
                container.removeAllViews()
                return
            }
            geckoViewBindings.remove(container)?.let { detached ->
                if (detached.view === retainedAutofillView) clearAutofillViewRetention()
                releaseGeckoView(detached.session, detached.view)
            }
            container.removeAllViews()
        } finally {
            geckoViewMutationHosts.clear()
            isGeckoViewBindingMutationInProgress = false
        }
    }

    internal fun fullscreenVideoPlacement(
        videoOnlyPresentation: Boolean,
    ): FullscreenVideoPlacement? = FullscreenVideoRules.placement(
        sessionTabId = fullscreenVideoState?.tabId,
        selectedTabId = selectedTabId,
        minimizedByUser = fullscreenVideoState?.minimizedByUser == true,
        videoOnlyPresentation = videoOnlyPresentation,
    )

    internal fun attachFullscreenVideoView(
        container: FrameLayout,
        isInsideSafeDrawingHost: Boolean = false,
    ) {
        val presentation = geckoMediaPresentation ?: return
        val bindingEntry = geckoViewBindings.entries.firstOrNull { (_, binding) ->
            binding.tabId == presentation.tabId &&
                binding.session === presentation.session &&
                binding.view === presentation.view
        }
        if (
            browserEngineSessions[presentation.tabId] !== presentation.session ||
            bindingEntry == null
        ) {
            clearGeckoMediaPresentation()
            return
        }
        fullscreenVideoInsideSafeDrawingHost = isInsideSafeDrawingHost
        val videoView = presentation.view
        if (videoView.parent === container && container.childCount == 1) {
            dispatchCurrentWindowInsets(
                view = videoView,
                tabId = presentation.tabId,
                isInsideSafeDrawingHost = isInsideSafeDrawingHost,
            )
            return
        }
        (videoView.parent as? ViewGroup)?.removeView(videoView)
        geckoViewBindings.remove(bindingEntry.key)
        container.removeAllViews()
        container.addView(
            videoView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        geckoViewBindings[container] = bindingEntry.value
        engineViewRevision++
        dispatchCurrentWindowInsets(
            view = videoView,
            tabId = presentation.tabId,
            isInsideSafeDrawingHost = isInsideSafeDrawingHost,
        )
    }

    internal fun detachFullscreenVideoView(container: FrameLayout) {
        container.removeAllViews()
        if (geckoViewBindings[container]?.view === geckoMediaPresentation?.view) {
            engineViewRevision++
        }
    }

    internal fun minimizeFullscreenVideo() {
        if (presentationIsPrivate() != false) return
        geckoMediaPresentation?.let { presentation ->
            presentation.minimizedByUser = true
            fullscreenVideoInsideSafeDrawingHost = true
        }
        publishFullscreenVideoState()
    }

    internal fun expandFullscreenVideo() {
        val tabId = presentationTabId() ?: return
        val tab = tabs.firstOrNull { it.id == tabId } ?: return clearGeckoMediaPresentation()
        geckoMediaPresentation?.minimizedByUser = false
        fullscreenVideoInsideSafeDrawingHost = false
        if (tab.profileId != activeProfileId || tab.profileId in lockedProfileIds) {
            requestProfileSelection(tab.profileId) { selected ->
                if (selected) expandFullscreenVideo()
            }
            return
        }
        selectTab(tab.id)
        publishFullscreenVideoState()
    }

    internal fun exitFullscreenVideo() {
        val presentation = geckoMediaPresentation
        notifyGeckoPictureInPictureModeChanged(false)
        pictureInPicturePlaybackRetryGeneration++
        pictureInPictureOwnerTabId = null
        pictureInPicturePlaybackExpected = false
        if (
            presentation?.inlineVideoIdentity != null &&
            presentation.tabId in browserEngineContentFullscreenTabIds
        ) {
            presentation.session.exitFullscreen()
            return
        }
        if (presentation?.inlineVideoIdentity == null) {
            browserEngineSessions[presentationTabId()]?.exitFullscreen()
        }
        clearGeckoMediaPresentation()
    }

    internal fun exitSelectedWebContentFullscreen(): Boolean {
        val tabId = selectedTabId
        if (tabId !in browserEngineContentFullscreenTabIds) return false
        val session = browserEngineSessions[tabId] ?: return false
        if (!isInPictureInPicture && pictureInPictureOwnerTabId == tabId) {
            session.setPictureInPicturePlaybackExpected(false)
            pictureInPictureTransitionGeneration++
            pictureInPicturePlaybackRetryGeneration++
            pictureInPictureTransitionPending = false
            pictureInPictureOwnerTabId = null
            pictureInPicturePlaybackExpected = false
        }
        session.exitFullscreen()
        return true
    }

    internal fun openInlineMediaPlayer(requestedIdentity: GeckoInlineVideoIdentity? = null) {
        if (
            !canStartInlineMediaPlayer ||
            (requestedIdentity == null && !canOpenInlineMediaPlayer)
        ) {
            return
        }
        val tab = selectedTab
        val session = browserEngineSessions[tab.id] ?: return
        val identity = requestedIdentity ?: geckoMediaStates[tab.id]?.inlineVideoIdentity() ?: return
        val navigationGeneration = navigationGenerations[tab.id] ?: return
        inlineMediaPlayerOpenGeneration += 1
        val openGeneration = inlineMediaPlayerOpenGeneration
        inlineMediaPlayerOpenPending = true
        inlineMediaPlayerOpenSession = session
        session.setInlineVideoPresentation(
            identity = identity,
            expected = true,
        ) { accepted ->
            if (inlineMediaPlayerOpenGeneration != openGeneration) {
                return@setInlineVideoPresentation
            }
            inlineMediaPlayerOpenPending = false
            inlineMediaPlayerOpenSession = null
            val presentation = geckoMediaPresentation
            val compatibleFullscreenPresentation = presentation != null &&
                presentation.tabId == tab.id &&
                presentation.inlineVideoIdentity == null &&
                tab.id in browserEngineContentFullscreenTabIds
            val compatibleInlinePresentation = presentation != null &&
                presentation.tabId == tab.id &&
                presentation.session === session &&
                presentation.inlineVideoIdentity == identity
            val stillCurrent = accepted &&
                selectedTabId == tab.id &&
                browserEngineSessions[tab.id] === session &&
                navigationGenerations[tab.id] == navigationGeneration &&
                isInlineMediaPlayerSupported &&
                InlineMediaPlayerModeRules.isEnabled(inlineMediaPlayerMode) &&
                (
                    presentation == null ||
                        compatibleFullscreenPresentation ||
                        compatibleInlinePresentation
                    ) &&
                isActivityResumed &&
                externalLinkPreviewState == null &&
                !isActiveProfileLocked &&
                !tab.isIncognito
            if (!stillCurrent) {
                session.setInlineVideoPresentation(
                    identity = null,
                    expected = false,
                    onResult = {},
                )
                return@setInlineVideoPresentation
            }
        }
    }

    private fun cancelPendingInlineMediaPlayerOpen(
        session: AndroidBrowserEngineSessionPort? = null,
    ) {
        if (!inlineMediaPlayerOpenPending) return
        val pendingSession = inlineMediaPlayerOpenSession ?: return
        if (session != null && pendingSession !== session) return
        inlineMediaPlayerOpenGeneration += 1
        inlineMediaPlayerOpenPending = false
        inlineMediaPlayerOpenSession = null
        pendingSession.setInlineVideoPresentation(
            identity = null,
            expected = false,
            onResult = {},
        )
    }

    internal fun prepareForPictureInPicture(
        onPrepared: ((FullscreenVideoBounds?) -> Unit)? = null,
    ) = prepareGeckoPictureInPicture(onPrepared)

    private fun prepareGeckoPictureInPicture(
        onPrepared: ((FullscreenVideoBounds?) -> Unit)? = null,
    ) {
        fun rejectPreparation() {
            onPrepared?.invoke(null)
        }
        if (!usesGeckoEngine) return rejectPreparation()
        val tab = tabs.firstOrNull { candidate -> candidate.id == selectedTabId }
            ?: return rejectPreparation()
        val mediaState = geckoMediaStates[tab.id]
        if (
            !GeckoPictureInPictureRules.isEligible(
                state = mediaState,
                isPrivate = tab.isIncognito,
                isSelectedTab = true,
            )
        ) return rejectPreparation()
        val session = browserEngineSessions[tab.id] ?: return rejectPreparation()
        val binding = geckoViewBindings.values.firstOrNull { candidate ->
            candidate.tabId == tab.id && candidate.session === session
        } ?: return rejectPreparation()
        val current = geckoMediaPresentation
        if (current == null) {
            val inlineVideoIdentity = mediaState
                ?.takeIf { state ->
                    state.isInlineVideoPresented &&
                        !GeckoPictureInPictureRules.isFullscreenVideo(state)
                }
                ?.inlineVideoIdentity()
            fullscreenVideoInsideSafeDrawingHost = false
            geckoMediaPresentation = GeckoMediaPresentation(
                tabId = tab.id,
                session = session,
                view = binding.view,
                inlineVideoIdentity = inlineVideoIdentity,
                minimizedByUser = false,
            )
            publishFullscreenVideoState()
        } else if (
            current.tabId != tab.id ||
            current.session !== session ||
            current.view !== binding.view
        ) {
            return rejectPreparation()
        }
        val presentation = geckoMediaPresentation ?: return rejectPreparation()
        cancelPendingMediaLayoutRestoration()
        if (!pictureInPictureTransitionPending && !isInPictureInPicture) {
            pictureInPictureTransitionGeneration++
        }
        pictureInPicturePlaybackExpected =
            GeckoPictureInPictureRules.playbackExpectedDuringTransition(
                currentExpected = pictureInPicturePlaybackExpected,
                transitionPending = pictureInPictureTransitionPending,
                inPictureInPicture = isInPictureInPicture,
                mediaIsPlaying = if (presentation.inlineVideoIdentity != null) {
                    mediaState?.isInlineVideoPlaying == true
                } else {
                    mediaState?.isPlaying == true
                },
            )
        pictureInPictureTransitionPending = true
        pictureInPictureOwnerTabId = tab.id
        session.setPictureInPicturePlaybackExpected(pictureInPicturePlaybackExpected)
        val callback = onPrepared ?: return
        val inlineIdentity = presentation.inlineVideoIdentity
        val navigationGeneration = navigationGenerations[tab.id]
        fun preparationIsCurrent(): Boolean =
            selectedTabId == tab.id &&
                !tab.isIncognito &&
                navigationGenerations[tab.id] == navigationGeneration &&
                browserEngineSessions[tab.id] === session &&
                currentPictureInPicturePresentation() === presentation
        if (inlineIdentity == null) {
            callback(
                if (preparationIsCurrent()) {
                    pictureInPictureSourceBounds(
                        view = binding.view,
                        viewportRect = BrowserViewportRect(0f, 0f, 1f, 1f),
                    )
                } else {
                    null
                },
            )
            return
        }
        session.preparePictureInPicturePlayback(inlineIdentity) { preparation ->
            val stillCurrent = preparation?.identity == inlineIdentity &&
                preparationIsCurrent() &&
                geckoMediaStates[tab.id]?.inlineVideoIdentity() == inlineIdentity
            callback(
                preparation
                    ?.takeIf { stillCurrent }
                    ?.let { ready ->
                        pictureInPictureSourceBounds(
                            view = binding.view,
                            viewportRect = ready.videoRect,
                        )
                    },
            )
        }
    }

    private fun pictureInPictureSourceBounds(
        view: View,
        viewportRect: BrowserViewportRect,
    ): FullscreenVideoBounds? {
        val globalBounds = Rect()
        if (!view.getGlobalVisibleRect(globalBounds) || globalBounds.isEmpty) return null
        val videoBounds = FullscreenVideoRules.viewportRectBounds(
            viewportBounds = FullscreenVideoBounds(
                left = globalBounds.left,
                top = globalBounds.top,
                right = globalBounds.right,
                bottom = globalBounds.bottom,
            ),
            rect = viewportRect,
        ) ?: return null
        val aspectRatio = pictureInPictureAspectRatio
        return FullscreenVideoRules.pictureInPictureSourceBounds(
            windowBounds = videoBounds,
            aspectWidth = aspectRatio.width,
            aspectHeight = aspectRatio.height,
        )
    }

    private fun clearGeckoMediaPresentation(
        preserveInlinePresentation: Boolean = false,
    ) {
        stopInlineVideoGestureHaptic()
        val presentation = geckoMediaPresentation ?: return
        presentation.session.setPictureInPicturePlaybackExpected(false)
        if (presentation.inlineVideoIdentity != null && !preserveInlinePresentation) {
            presentation.session.setInlineVideoPresentation(
                identity = null,
                expected = false,
                onResult = {},
            )
        }
        if (pictureInPictureCompositorSession === presentation.session) {
            notifyGeckoPictureInPictureModeChanged(false)
        }
        fullscreenVideoInsideSafeDrawingHost = false
        geckoMediaPresentation = null
        if (presentation.tabId != selectedTabId) {
            presentation.session.setActive(false)
            geckoViewBindings.entries.firstOrNull { (_, binding) ->
                binding.session === presentation.session && binding.view === presentation.view
            }?.let { entry ->
                geckoViewBindings.remove(entry.key)
                releaseGeckoView(presentation.session, presentation.view)
                (presentation.view.parent as? ViewGroup)?.removeView(presentation.view)
            }
        }
        publishFullscreenVideoState()
    }

    fun cancelPictureInPictureTransition(onPresentationRestored: () -> Unit = {}) {
        if (isInPictureInPicture) {
            onPresentationRestored()
            return
        }
        val presentation = currentPictureInPicturePresentation()
        val ownerSession = activeMediaCommandSession()
        if (presentation == null) {
            ownerSession?.setPictureInPicturePlaybackExpected(false)
        }
        notifyGeckoPictureInPictureModeChanged(
            inPictureInPicture = false,
            clearPlaybackExpectation = presentation == null,
        )
        pictureInPictureTransitionGeneration++
        pictureInPicturePlaybackRetryGeneration++
        pictureInPicturePlaybackExpected = false
        fun finishCancellation() {
            if (isInPictureInPicture) {
                onPresentationRestored()
                return
            }
            pictureInPictureTransitionPending = false
            pictureInPictureOwnerTabId = null
            notifyMediaStateChanged()
            if (!isActivityResumed) ownerSession?.setActive(false)
            if (geckoMediaPresentation?.inlineVideoIdentity != null) {
                clearGeckoMediaPresentation(preserveInlinePresentation = true)
            }
            if (usesGeckoEngine && isAppInBackground && !isActivityStarted) {
                releaseHiddenGeckoViewBindings()
            }
            scheduleResidentSessionTrim()
            onPresentationRestored()
        }
        if (presentation == null) {
            finishCancellation()
            return
        }
        scheduleMediaLayoutRestoration(
            view = presentation.view,
            onCancelled = onPresentationRestored,
        ) { acceptCompletion ->
            presentation.session.restorePictureInPicturePresentation restorationResult@{ restored ->
                if (!acceptCompletion()) return@restorationResult
                if (!restored) {
                    presentation.session.setPictureInPicturePlaybackExpected(false)
                }
                if (
                    currentPictureInPicturePresentation() === presentation &&
                    !isInPictureInPicture
                ) {
                    requestMediaHostLayout(presentation)
                }
                finishCancellation()
            }
        }
    }

    fun onPictureInPictureModeChanged(inPictureInPicture: Boolean) {
        isInPictureInPicture = inPictureInPicture
        if (inPictureInPicture) {
            cancelPendingMediaLayoutRestoration()
            prepareGeckoPictureInPicture()
            pictureInPictureTransitionPending = false
            currentPictureInPicturePresentation()?.session?.setActive(true)
            notifyGeckoPictureInPictureModeChanged(true)
            resumePictureInPicturePlayback()
        } else {
            // Gecko needs the confirmed compositor mode change now. The content bridge must
            // keep its video-only layout until normal insets and the restore ACK are ready.
            notifyGeckoPictureInPictureModeChanged(
                inPictureInPicture = false,
                clearPlaybackExpectation = false,
            )
            pictureInPictureTransitionGeneration++
            pictureInPicturePlaybackRetryGeneration++
            pictureInPictureTransitionPending = true
        }
        notifyMediaStateChanged()
        scheduleResidentSessionTrim()
    }

    private fun notifyGeckoPictureInPictureModeChanged(
        inPictureInPicture: Boolean,
        clearPlaybackExpectation: Boolean = true,
    ) {
        if (!inPictureInPicture) {
            pictureInPictureCompositorSession?.let { session ->
                if (clearPlaybackExpectation) {
                    session.setPictureInPicturePlaybackExpected(false)
                }
                session.notifyPictureInPictureModeChanged(false)
            }
            pictureInPictureCompositorSession = null
            return
        }
        val presentation = currentPictureInPicturePresentation() ?: return
        if (pictureInPictureCompositorSession === presentation.session) {
            return
        }
        pictureInPictureCompositorSession
            ?.notifyPictureInPictureModeChanged(false)
        presentation.session.notifyPictureInPictureModeChanged(true)
        pictureInPictureCompositorSession = presentation.session
    }

    private fun resumePictureInPicturePlayback() {
        if (!pictureInPicturePlaybackExpected) return
        val presentation = currentPictureInPicturePresentation() ?: return
        presentation.session.setPictureInPicturePlaybackExpected(true)
        presentation.session.executeMediaCommand(GeckoMediaCommand.Play)
        val retryGeneration = ++pictureInPicturePlaybackRetryGeneration
        PICTURE_IN_PICTURE_PLAY_RETRY_DELAYS_MILLIS.forEach { delayMillis ->
            mainHandler.postDelayed(
                {
                    if (
                        retryGeneration != pictureInPicturePlaybackRetryGeneration ||
                        !isInPictureInPicture ||
                        !pictureInPicturePlaybackExpected ||
                        currentPictureInPicturePresentation() !== presentation
                    ) {
                        return@postDelayed
                    }
                    presentation.session.executeMediaCommand(GeckoMediaCommand.Play)
                },
                delayMillis,
            )
        }
    }

    private fun currentPictureInPicturePresentation(): GeckoMediaPresentation? {
        val presentation = geckoMediaPresentation ?: return null
        if (
            presentation.tabId != pictureInPictureOwnerTabId ||
            browserEngineSessions[presentation.tabId] !== presentation.session ||
            geckoViewBindings.values.none { binding ->
                binding.tabId == presentation.tabId &&
                    binding.session === presentation.session &&
                    binding.view === presentation.view
            }
        ) {
            return null
        }
        return presentation
    }

    fun completePictureInPictureReturn(onPresentationRestored: () -> Unit = {}) {
        if (isInPictureInPicture || !pictureInPictureTransitionPending) {
            onPresentationRestored()
            return
        }
        val presentation = currentPictureInPicturePresentation()
        if (pictureInPicturePlaybackExpected) {
            presentation?.session?.executeMediaCommand(GeckoMediaCommand.Play)
        }
        pictureInPicturePlaybackRetryGeneration++
        pictureInPicturePlaybackExpected = false
        var completionDelivered = false
        var returnTimeout: Runnable? = null
        fun completeReturn() {
            if (completionDelivered) return
            completionDelivered = true
            returnTimeout?.let(mainHandler::removeCallbacks)
            onPresentationRestored()
        }
        fun finishReturn() {
            if (!pictureInPictureTransitionPending || isInPictureInPicture) {
                completeReturn()
                return
            }
            pictureInPictureTransitionPending = false
            pictureInPictureOwnerTabId = null
            notifyMediaStateChanged()
            if (presentation?.inlineVideoIdentity != null) {
                clearGeckoMediaPresentation(preserveInlinePresentation = true)
            } else if (
                presentation != null &&
                (
                    presentation.tabId !in browserEngineContentFullscreenTabIds ||
                        !GeckoPictureInPictureRules.isFullscreenVideo(
                            geckoMediaStates[presentation.tabId],
                        )
                    )
            ) {
                clearGeckoMediaPresentation()
            }
            if (usesGeckoEngine && isAppInBackground && !isActivityStarted) {
                releaseHiddenGeckoViewBindings()
            }
            scheduleResidentSessionTrim()
            completeReturn()
        }
        if (presentation == null) {
            finishReturn()
            return
        }
        val navigationGeneration = navigationGenerations[presentation.tabId]
        fun isCurrentReturn(): Boolean = !destroyed &&
            !isInPictureInPicture && pictureInPictureTransitionPending &&
            currentPictureInPicturePresentation() === presentation &&
            navigationGenerations[presentation.tabId] == navigationGeneration
        var restoration: PendingMediaLayoutRestoration? = null
        scheduleMediaLayoutRestoration(
            view = presentation.view,
            onCancelled = ::completeReturn,
        ) { acceptCompletion ->
            if (restoration == null || pendingMediaLayoutRestoration !== restoration) {
                return@scheduleMediaLayoutRestoration
            }
            val timeout = Runnable {
                if (pendingMediaLayoutRestoration !== restoration) return@Runnable
                if (isCurrentReturn()) {
                    presentation.session.setPictureInPicturePlaybackExpected(false)
                    finishReturn()
                }
                if (pendingMediaLayoutRestoration === restoration) cancelPendingMediaLayoutRestoration()
            }
            returnTimeout = timeout
            mainHandler.postDelayed(timeout, MEDIA_LAYOUT_RESTORATION_POLICY_TIMEOUT_MILLIS)
            lateinit var requestRestoration: () -> Unit
            val restoreAfterPolicy: () -> Unit = restore@{
                if (pendingMediaLayoutRestoration !== restoration) return@restore
                if (!isCurrentReturn()) {
                    cancelPendingMediaLayoutRestoration()
                    return@restore
                }
                presentation.session.restorePictureInPicturePresentation restorationResult@{ restored ->
                    if (pendingMediaLayoutRestoration !== restoration) return@restorationResult
                    if (!isCurrentReturn()) {
                        cancelPendingMediaLayoutRestoration()
                        return@restorationResult
                    }
                    if (!restored) {
                        // Another inset policy cancels the in-flight restore. Retry its current
                        // revision after layout, without extending this return's deadline.
                        requestMediaLayoutBeforeContentRestore(presentation.view, requestRestoration)
                        return@restorationResult
                    }
                    mainHandler.removeCallbacks(timeout)
                    if (!acceptCompletion()) return@restorationResult
                    requestMediaHostLayout(presentation)
                    finishReturn()
                }
            }
            // PiP return can publish a new inset policy after the old revision was acknowledged.
            // Keep this return covered until the policy for its normal host layout is ready.
            requestRestoration = request@{
                if (pendingMediaLayoutRestoration !== restoration) return@request
                if (!isCurrentReturn()) {
                    restoreAfterPolicy()
                } else {
                    val policy = geckoPrivacyPolicyFor(presentation.tabId)
                    if (policy != null) {
                        presentation.session.updatePrivacyPolicy(policy, onReady = restoreAfterPolicy)
                    } else {
                        restoreAfterPolicy()
                    }
                }
            }
            requestRestoration()
        }
        restoration = pendingMediaLayoutRestoration
    }

    private fun requestMediaHostLayout(presentation: GeckoMediaPresentation) {
        val view = presentation.view
        dispatchCurrentWindowInsets(view, presentation.tabId)
        ViewCompat.requestApplyInsets(view)
        view.requestLayout()
        view.invalidate()
        (view.parent as? View)?.requestLayout()
        view.postOnAnimation {
            if (
                browserEngineSessions[presentation.tabId] === presentation.session &&
                geckoMediaPresentation === presentation
            ) {
                dispatchCurrentWindowInsets(view, presentation.tabId)
                ViewCompat.requestApplyInsets(view)
                view.requestLayout()
                view.invalidate()
                (view.parent as? View)?.invalidate()
            }
        }
    }

    /** Builds an ephemeral Gecko renderer without registering a tab or writing history. */
    internal fun createLinkPeekPreviewView(
        url: String,
        onProgressChanged: (Int) -> Unit,
        onCommittedUrlChanged: (String) -> Unit,
        onDownload: ((LinkPeekDownload) -> Unit)? = null,
    ): View {
        val safeUrl = requireNotNull(BrowserUriPolicy.normalizeHttpUrl(url))
        val sourceTab = tabs.first { it.id == selectedTabId }
        return createGeckoLinkPeekPreview(
            sourceTab = sourceTab,
            url = safeUrl,
            onProgressChanged = onProgressChanged,
            onCommittedUrlChanged = onCommittedUrlChanged,
            onDownload = onDownload,
        )
    }

    fun releaseLinkPeekPreviewView(view: View) {
        geckoLinkPeekBindings.remove(view)?.let { binding ->
            if (binding.offscreenSurface != null) binding.offscreenSurface.close()
            else releaseGeckoView(binding.session, binding.view)
            binding.session.execute(BrowserEngineCommands.close())
            return
        }
    }

    /** Extract a clicked URL without navigating or persisting its containing tab. */
    internal fun extractCustomWorkflowLink(
        url: String,
        previewView: View?,
        onResult: (ReaderExtractionResult) -> Unit,
    ): () -> Unit {
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url)
        val identity = selectedActivityResultIdentity()
        if (safeUrl == null || identity == null) {
            onResult(ReaderExtractionResult.Failure(ReaderExtractionFailure.UnsupportedPage))
            return {}
        }
        var ownedView: View? = null
        var cancelled = false
        var delivered = false
        val revision = contentActions.revision
        fun extract(view: View) {
            if (cancelled || delivered) return
            val binding = geckoLinkPeekBindings[view]
            val expectedUrl = binding?.committedUrl
            fun current(): Boolean = !cancelled && isActivityResultIdentityCurrent(identity) &&
                geckoLinkPeekBindings[view] === binding && binding != null &&
                binding.sourceTabId == identity.tabId && !binding.isLoading &&
                binding.progress == 100 && binding.committedUrl == expectedUrl &&
                (previewView == null || contentActions.revision == revision)
            if (!current() || expectedUrl == null) {
                delivered = true
                onResult(ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse))
                return
            }
            delivered = true
            fun request(attempt: Int) {
                if (cancelled) return
                if (!current()) {
                    onResult(ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse))
                    return
                }
                requireNotNull(binding).session.extractPageForReader { raw ->
                    if (cancelled) return@extractPageForReader
                    // Gecko may commit before its document-side Reader bridge is connected.
                    if (raw == null && current() && attempt < 5) {
                        mainHandler.postDelayed({ request(attempt + 1) }, 100L)
                        return@extractPageForReader
                    }
                    val result = ReaderExtractionParser.parseJson(raw)
                    val document = (result as? ReaderExtractionResult.Success)?.document
                    onResult(if (current() && (document == null ||
                        BrowserUriPolicy.normalizeHttpUrl(document.sourceUrl) == expectedUrl)
                    ) result else ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse))
                }
            }
            request(0)
        }
        if (previewView != null) extract(previewView)
        else {
            ownedView = createGeckoLinkPeekPreview(
                sourceTab = selectedTab,
                url = safeUrl,
                onProgressChanged = { progress ->
                    if (progress == 100) mainHandler.post { ownedView?.let(::extract) }
                },
                onCommittedUrlChanged = {},
                offscreen = true,
            )
        }
        return {
            cancelled = true
            ownedView?.let(::releaseLinkPeekPreviewView)
            ownedView = null
        }
    }

    private fun createGeckoLinkPeekPreview(
        sourceTab: BrowserTab,
        url: String,
        onProgressChanged: (Int) -> Unit,
        onCommittedUrlChanged: (String) -> Unit,
        onDownload: ((LinkPeekDownload) -> Unit)? = null,
        offscreen: Boolean = false,
    ): View {
        val previewTabId = "link-peek-${++nextGeckoLinkPeekId}"
        var binding: GeckoLinkPeekBinding? = null
        val initialContext = protectionRequestContextFor(sourceTab, url)
        lateinit var session: AndroidBrowserEngineSessionPort
        session = browserEngineSessionFactory.create(
            tabId = previewTabId,
            profileId = sourceTab.profileId,
            isolationEnabled = profileForId(sourceTab.profileId)?.isolationEnabled == true,
            isPrivate = sourceTab.isIncognito,
            contentKind = BrowserEngineContentKind.LinkPeek,
            privacyPolicy = geckoPrivacyPolicyFor(
                tab = sourceTab,
                pageUrl = url,
                context = initialContext,
                cssSafeAreaTopInsetPx = 0,
            ),
            privacyEventSink = GeckoPrivacyEventSink { },
            eventSink = { event ->
                event.address?.let(BrowserUriPolicy::normalizeHttpUrl)?.let { committedUrl ->
                    binding?.committedUrl = committedUrl
                    binding?.title = event.title?.takeIf(String::isNotBlank)
                    session.setDesktopMode(isDesktopView(sourceTab, committedUrl))
                    session.updatePrivacyPolicy(
                        geckoPrivacyPolicyFor(
                            tab = sourceTab,
                            pageUrl = committedUrl,
                            context = protectionRequestContextFor(sourceTab, committedUrl),
                            cssSafeAreaTopInsetPx = 0,
                        ),
                    )
                    onCommittedUrlChanged(committedUrl)
                }
                when (event.type) {
                    BrowserEngineEventType.NavigationStarted -> {
                        binding?.isLoading = true
                        binding?.progress = 0
                        onProgressChanged(0)
                    }
                    BrowserEngineEventType.NavigationCommitted,
                    BrowserEngineEventType.NavigationFailed,
                    -> {
                        // Ignore Gecko's internal bootstrap document before the requested page.
                        if (BrowserUriPolicy.normalizeHttpUrl(event.address.orEmpty()) != null) {
                            binding?.isLoading = false
                            binding?.progress = 100
                            onProgressChanged(100)
                        }
                    }
                    BrowserEngineEventType.StateChanged -> {
                        if (
                            event.isLoading == false && binding?.isLoading == true &&
                            BrowserUriPolicy.normalizeHttpUrl(event.address.orEmpty()) != null
                        ) {
                            binding?.isLoading = false
                            binding?.progress = 100
                            onProgressChanged(100)
                        }
                    }
                    BrowserEngineEventType.Crashed,
                    BrowserEngineEventType.Closed,
                    -> Unit
                }
            },
        )
        val offscreenSurface = if (offscreen) session.createOffscreenSurface(
            activity.resources.displayMetrics.widthPixels.coerceAtLeast(1),
            activity.resources.displayMetrics.heightPixels.coerceAtLeast(1),
        ) else null
        val view = (if (offscreenSurface != null) View(activity) else session.createView(activity)).apply {
            isFocusable = false
            isFocusableInTouchMode = false
            isEnabled = false
            isLongClickable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        if (offscreen) session.setAudioMuted(true)
        session.setVideoAutoplayBlocked(offscreen || isVideoAutoplayBlocked)
        session.setDesktopMode(isDesktopView(sourceTab, url))
        binding = GeckoLinkPeekBinding(
            sourceTabId = sourceTab.id,
            contentRevision = contentActions.revision,
            session = session,
            view = view,
            committedUrl = url,
            offscreenSurface = offscreenSurface,
        )
        geckoLinkPeekBindings[view] = binding
        if (onDownload != null) {
            session.setDownloadResponseListener { response ->
                // A long press only previews metadata. The explicit action owns any later transfer.
                response.close()
                if (geckoLinkPeekBindings[view] === binding) {
                    BrowserEngineDownloadRules.preview(response.metadata)?.let(onDownload)
                }
            }
        }
        dispatchCurrentWindowInsets(view, tabId = null, isInsideSafeDrawingHost = true)
        session.execute(BrowserEngineCommands.load(url))
        return view
    }

    fun openExternalLinkPreview(
        url: String,
        allowInitialAppHandoff: Boolean = false,
        restoredAppHandoffExpirationElapsedRealtime: Long? = null,
    ): Boolean {
        val safeUrl = ExternalLinkPreviewRules.safeCurrentUrl(url) ?: return false
        val nowElapsedRealtime = SystemClock.elapsedRealtime()
        val appHandoffExpiration = restoredAppHandoffExpirationElapsedRealtime
            ?.takeIf { expiration -> expiration >= nowElapsedRealtime }
            ?: if (allowInitialAppHandoff) {
                nowElapsedRealtime + ExternalNavigationGrantRules.MAX_LIFETIME_MILLIS
            } else {
                null
            }
        val targetProfileId = ExternalLinkPreviewRules.targetProfileId(
            profiles = localBrowserProfiles,
            profilesEnabled = profilesEnabled,
            requestedProfileId = externalLinkPreviewProfileId,
            activeProfileId = activeProfileId,
            lockedProfileIds = lockedProfileIds,
        ) ?: return false
        leaveSiteCapsule()
        closeFindInPage()
        contentActions.dismiss()
        releaseExternalLinkPreviewRuntime(resumeSelectedTab = false)
        minimizeGeckoMediaForTabDeparture(selectedTabId)
        browserEngineSessions[selectedTabId]?.setActive(false)

        val sessionId = ++nextExternalLinkPreviewSessionId
        externalLinkPreviewState = ExternalLinkPreviewState(
            sessionId = sessionId,
            generation = 0,
            currentUrl = safeUrl,
            targetProfileId = targetProfileId,
            appHandoffExpiresAtElapsedRealtime = appHandoffExpiration,
        )
        return true
    }

    fun prepareExternalLinkPreview(sessionId: Long): Boolean {
        externalLinkPreviewRuntime?.let { runtime ->
            return runtime.sessionId == sessionId
        }
        val state = externalLinkPreviewState?.takeIf { it.sessionId == sessionId }
            ?: return false
        if (state.targetProfileId in lockedProfileIds) return false
        createExternalLinkPreviewRuntime(state)
        return true
    }

    fun selectExternalLinkPreviewProfile(sessionId: Long, profileId: String): Boolean {
        val current = externalLinkPreviewState?.takeIf { it.sessionId == sessionId }
            ?: return false
        val requestId = ++externalLinkPreviewProfileRequestId
        val targetProfileId = ExternalLinkPreviewRules.targetProfileId(
            profiles = localBrowserProfiles,
            profilesEnabled = profilesEnabled,
            requestedProfileId = profileId,
            activeProfileId = activeProfileId,
        ) ?: return false
        if (targetProfileId == current.targetProfileId) return false
        if (targetProfileId in lockedProfileIds) {
            fun isRequestCurrent(): Boolean =
                !destroyed && requestId == externalLinkPreviewProfileRequestId &&
                    ExternalLinkPreviewRules.isCurrent(
                        state = externalLinkPreviewState,
                        sessionId = sessionId,
                        generation = current.generation,
                    ) && ExternalLinkPreviewRules.targetProfileId(
                        profiles = localBrowserProfiles,
                        profilesEnabled = profilesEnabled,
                        requestedProfileId = profileId,
                        activeProfileId = activeProfileId,
                    ) == targetProfileId

            return requestProfileAccess(
                profileId = targetProfileId,
                isRequestCurrent = ::isRequestCurrent,
            ) { authenticated ->
                if (authenticated && isRequestCurrent()) {
                    externalLinkPreviewState?.let { state ->
                        selectExternalLinkPreviewProfileNow(state, targetProfileId)
                    }
                }
            }
        }
        return selectExternalLinkPreviewProfileNow(current, targetProfileId)
    }

    private fun selectExternalLinkPreviewProfileNow(
        current: ExternalLinkPreviewState,
        targetProfileId: String,
    ): Boolean {
        if (targetProfileId in lockedProfileIds) return false
        val safeUrl = ExternalLinkPreviewRules.safeCurrentUrl(current.currentUrl) ?: return false
        releaseExternalLinkPreviewRuntime(resumeSelectedTab = false)
        val updatedState = current.copy(
            generation = current.generation + 1,
            currentUrl = safeUrl,
            targetProfileId = targetProfileId,
            appHandoffExpiresAtElapsedRealtime = null,
            progress = 0,
            isLoading = true,
            canGoBack = false,
            isContentReady = false,
            error = null,
            failureKind = null,
        )
        createExternalLinkPreviewRuntime(updatedState)
        return true
    }

    fun dismissExternalLinkPreview(sessionId: Long? = null): Boolean {
        val state = externalLinkPreviewState ?: return false
        if (sessionId != null && state.sessionId != sessionId) return false
        releaseExternalLinkPreviewRuntime(resumeSelectedTab = true)
        return true
    }

    fun goBackInExternalLinkPreview(sessionId: Long): Boolean {
        val runtime = externalLinkPreviewRuntime
            ?.takeIf { it.sessionId == sessionId }
            ?: return false
        runtime.geckoBinding.let { binding ->
            if (externalLinkPreviewState?.isFullscreen == true) {
                binding.session.exitFullscreen()
                return true
            }
            if (externalLinkPreviewState?.canGoBack != true) return false
            clearExternalNavigationAuthorization(runtime.policyTab.id)
            runtime.downloadGrant = null
            externalNavigationGrants.remove(runtime.policyTab.id)
            clearExternalLinkPreviewAppHandoff(sessionId)
            binding.session.historyUrlAtOffset(-1)?.let { targetUrl ->
                binding.session.setDesktopMode(isDesktopView(runtime.policyTab, targetUrl))
            }
            binding.session.execute(BrowserEngineCommands.stop())
            binding.session.execute(BrowserEngineCommands.back())
            return true
        }
        return false
    }

    fun retryExternalLinkPreview(sessionId: Long): Boolean {
        val state = externalLinkPreviewState?.takeIf { it.sessionId == sessionId && it.error != null }
            ?: return false
        val runtime = externalLinkPreviewRuntime?.takeIf { it.sessionId == sessionId } ?: return false
        if (state.targetProfileId in lockedProfileIds) return false
        if (runtime.wasInterrupted) {
            recreateExternalLinkPreviewRuntime(state)
            return true
        }
        runtime.pendingInternalNavigationUrl = state.currentUrl
        runtime.geckoBinding.session.execute(BrowserEngineCommands.retryFailedPage(state.currentUrl))
        return true
    }

    fun commitExternalLinkPreview(
        sessionId: Long,
        onComplete: (ExternalLinkPreviewCommitResult) -> Unit,
    ) {
        val state = externalLinkPreviewState?.takeIf { it.sessionId == sessionId }
            ?: return onComplete(ExternalLinkPreviewCommitResult.MissingPreview)
        val targetProfileId = ExternalLinkPreviewRules.targetProfileId(
            profiles = localBrowserProfiles,
            profilesEnabled = profilesEnabled,
            requestedProfileId = state.targetProfileId,
            activeProfileId = activeProfileId,
        ) ?: return onComplete(ExternalLinkPreviewCommitResult.MissingPreview)
        if (targetProfileId in lockedProfileIds ||
            profilesEnabled && targetProfileId != activeProfileId
        ) {
            requestProfileSelection(targetProfileId) { selected ->
                onComplete(
                    if (selected) commitExternalLinkPreviewNow(sessionId)
                    else ExternalLinkPreviewCommitResult.MissingPreview,
                )
            }
        } else {
            onComplete(commitExternalLinkPreviewNow(sessionId))
        }
    }

    private fun commitExternalLinkPreviewNow(sessionId: Long): ExternalLinkPreviewCommitResult {
        val state = externalLinkPreviewState?.takeIf { it.sessionId == sessionId }
            ?: return ExternalLinkPreviewCommitResult.MissingPreview
        pruneStaleTabs()
        if (tabs.size >= MAX_TABS) {
            showTabLimitReached()
            return ExternalLinkPreviewCommitResult.TabLimitReached
        }
        val safeUrl = ExternalLinkPreviewRules.safeCurrentUrl(state.currentUrl)
            ?: return ExternalLinkPreviewCommitResult.MissingPreview
        val targetProfileId = ExternalLinkPreviewRules.targetProfileId(
            profiles = localBrowserProfiles,
            profilesEnabled = profilesEnabled,
            requestedProfileId = state.targetProfileId,
            activeProfileId = activeProfileId,
        ) ?: return ExternalLinkPreviewCommitResult.MissingPreview
        if (targetProfileId in lockedProfileIds ||
            profilesEnabled && targetProfileId != activeProfileId
        ) {
            return ExternalLinkPreviewCommitResult.MissingPreview
        }
        if (!prepareExternalLinkPreview(sessionId)) {
            return ExternalLinkPreviewCommitResult.MissingPreview
        }
        if (externalLinkPreviewRuntime?.wasInterrupted == true) recreateExternalLinkPreviewRuntime(state)
        val runtime = externalLinkPreviewRuntime?.takeIf {
            it.sessionId == sessionId && it.policyTab.profileId == targetProfileId
        } ?: return ExternalLinkPreviewCommitResult.MissingPreview
        val session = runtime.geckoBinding.session
        val nowMillis = System.currentTimeMillis()
        val tab = newTabState(
            url = safeUrl,
            nowMillis = nowMillis,
            isIncognito = false,
            openerTabId = selectedTabId,
            profileId = targetProfileId,
        ).copy(
            id = runtime.policyTab.id,
            title = runtime.lastEngineEvent?.title.orEmpty().ifBlank {
                AddressResolver.displayText(safeUrl)
            },
            isLoading = !runtime.hasStarted || state.isLoading,
            progress = if (runtime.hasStarted) state.progress else 0,
            canGoBack = runtime.hasStarted && state.canGoBack,
            canGoForward = runtime.lastEngineEvent?.canGoForward == true,
            error = runtime.lastEngineEvent?.failureDescription,
            failureKind = runtime.lastEngineEvent?.failureKind,
            httpStatusCode = runtime.lastEngineEvent?.httpStatusCode,
        )
        leaveSiteCapsule()
        clearPermissionActivity(selectedTabId)
        touchTab(selectedTabId, nowMillis)
        invalidateExternalAppPromptForNavigation(tab.id)
        releaseDownloadChoicesForSource(tab.id)
        pendingAutomaticExternalAppRequests.remove(tab.id)
        externalNavigationGrants.remove(tab.id)
        if (pendingExternalNavigationRollback?.tabId == tab.id) {
            pendingExternalNavigationRollback = null
        }
        if (findInPageSession?.geckoSession === session) closeFindInPage()
        externalLinkPreviewRuntime = null
        externalLinkPreviewState = null
        tabs += tab
        inheritCurrentTabStack(tab, tab.openerTabId)
        browserEngineSessions[tab.id] = session
        session.promoteToRegularTab()
        navigationGenerations[tab.id] = runtime.safeAreaNavigationGeneration
        pageUrls[tab.id] = safeUrl
        if (runtime.nativeTopSafeArea) automaticNativeTopSafeAreaTabIds += tab.id
        if (runtime.nativeTopHeaderSafeArea) {
            webContentTopBarStates[tab.id] = WebContentTopBarState(statusBarAppearance = null)
        }
        val view = runtime.binding.view
        val container = view.parent as? FrameLayout
        if (container != null) {
            geckoViewBindings[container] = GeckoViewBinding(tab.id, session, view)
        } else {
            releaseGeckoView(session, view)
        }
        if (!runtime.hasStarted) {
            setPendingInitialBrowserEngineNavigation(
                tab.id,
                PendingInitialBrowserEngineNavigation(
                    session = session,
                    command = BrowserEngineCommands.load(safeUrl),
                ),
            )
        }
        markSyncedTabPending(tab)
        updateSelectedTabId(tab.id)
        configureBrowserEngineSession(tab, session)
        session.setBackdropBlurRegion(null)
        session.updatePrivacyPolicy(requireNotNull(geckoPrivacyPolicyFor(tab.id)))
        rememberSelectedTab(targetProfileId, tab.id)
        val historyEvent = runtime.lastHistoryEvent
        if (historyEvent != null) {
            onGeckoTrailHistoryEvent(session, historyEvent)
        } else {
            persistBrowserEngineSessionState(tab.id, session)
        }
        recordHistory(tab.id, safeUrl, tab.title)
        markResidentSessionAccess(tab.id)
        scheduleResidentSessionTrim()
        enqueueSyncedTab(tab.id)
        engineViewRevision++
        persist()
        return ExternalLinkPreviewCommitResult.Opened(tab.id)
    }

    fun attachExternalLinkPreview(
        container: FrameLayout,
        backdropCaptureEnabled: Boolean = false,
    ) {
        val runtime = externalLinkPreviewRuntime ?: run {
            container.removeAllViews()
            return
        }
        runtime.geckoBinding.session.setBackdropCaptureEnabled(backdropCaptureEnabled)
        runtime.geckoBinding.session.setBackdropBlurRegion(runtime.backdropBlurRegion)
        val view = runtime.binding.view
        if (view.parent === container && container.childCount == 1) return
        (view.parent as? ViewGroup)?.removeView(view)
        container.removeAllViews()
        container.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        dispatchCurrentWindowInsets(view, tabId = null)
        startExternalLinkPreviewIfReady(runtime)
        if (isActivityResumed) {
            runtime.geckoBinding.session.setActive(true)
        }
    }

    fun detachExternalLinkPreview(container: FrameLayout) {
        externalLinkPreviewRuntime
            ?.takeIf { runtime -> runtime.binding.view.parent === container }
            ?.geckoBinding
            ?.session
            ?.setActive(false)
        container.removeAllViews()
    }

    fun shareExternalLinkPreview(sessionId: Long) {
        val state = externalLinkPreviewState?.takeIf { it.sessionId == sessionId } ?: return
        val request = PageShareRequest.create(url = state.currentUrl, title = "") ?: return
        if (pageShare.launch(request) == PageShareResult.Unsupported) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_no_matching_app),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun openExternalLinkPreviewFindInPage(sessionId: Long): Boolean {
        val runtime = externalLinkPreviewRuntime
            ?.takeIf { it.sessionId == sessionId }
            ?: return false
        val session = runtime.geckoBinding.session
        closeFindInPage()
        findInPageSession = FindInPageSession(
            id = ++nextFindInPageSessionId,
            tabId = runtime.policyTab.id,
            geckoSession = session,
            navigationGeneration = runtime.generation,
        )
        findInPageState = FindInPageState(tabId = runtime.policyTab.id)
        return true
    }

    val isExternalLinkPreviewDesktopView: Boolean
        get() {
            val runtime = externalLinkPreviewRuntime ?: return false
            return isDesktopView(runtime.policyTab, externalLinkPreviewState?.currentUrl)
        }

    fun setExternalLinkPreviewDesktopView(sessionId: Long, enabled: Boolean): Boolean {
        val runtime = externalLinkPreviewRuntime
            ?.takeIf { it.sessionId == sessionId }
            ?: return false
        val state = externalLinkPreviewState ?: return false
        val domain = DesktopSiteRules.domainForUrl(state.currentUrl) ?: return false
        val current = permanentDesktopViewDomains[runtime.policyTab.profileId].orEmpty()
        val updated = DesktopSiteRules.withDesktopViewState(
            current = current,
            domain = domain,
            enabled = enabled,
        )
        if (updated == current) return false
        if (updated.isEmpty()) permanentDesktopViewDomains.remove(runtime.policyTab.profileId)
        else permanentDesktopViewDomains[runtime.policyTab.profileId] = updated
        store.saveDesktopViewDomains(permanentDesktopViewDomains.toMap())
        reloadDesktopViewDomain(runtime.policyTab.profileId, isIncognito = false, domain = domain)
        recreateExternalLinkPreviewRuntime(state)
        return true
    }

    private fun recreateExternalLinkPreviewRuntime(state: ExternalLinkPreviewState) {
        releaseExternalLinkPreviewRuntime(resumeSelectedTab = false)
        createExternalLinkPreviewRuntime(
            state.copy(
                generation = state.generation + 1,
                appHandoffExpiresAtElapsedRealtime = null,
                progress = 0,
                isLoading = true,
                canGoBack = false,
                error = null,
                failureKind = null,
            ),
        )
    }

    private fun createExternalLinkPreviewRuntime(state: ExternalLinkPreviewState) {
        externalAppFeedback?.let { dismissExternalAppFeedback(it.id) }
        if (destroyed || state.targetProfileId in lockedProfileIds) return
        val policyTab = BrowserTab(
            id = UUID.randomUUID().toString(),
            lastAccessedAt = System.currentTimeMillis(),
            profileId = state.targetProfileId,
            url = state.currentUrl,
            isLoading = true,
        )
        createExternalLinkPreviewGeckoRuntime(state, policyTab)
    }

    private fun createExternalLinkPreviewGeckoRuntime(
        state: ExternalLinkPreviewState,
        policyTab: BrowserTab,
    ) {
        val requestContext = protectionRequestContextFor(policyTab, state.currentUrl)
        synchronized(privacyEventLock) {
            protectionRequestContexts[policyTab.id] = requestContext
        }
        lateinit var session: AndroidBrowserEngineSessionPort
        session = browserEngineSessionFactory.create(
            tabId = policyTab.id,
            profileId = policyTab.profileId,
            isolationEnabled = profileForId(policyTab.profileId)?.isolationEnabled == true,
            isPrivate = false,
            contentKind = BrowserEngineContentKind.ExternalPreview,
            privacyPolicy = geckoPrivacyPolicyFor(
                tab = policyTab,
                pageUrl = state.currentUrl,
                context = requestContext,
                topInsetPx = 0,
                navigationGeneration = state.generation,
            ),
            privacyEventSink = GeckoPrivacyEventSink { event ->
                mainHandler.post {
                    if (browserEngineSessions[policyTab.id] === session) {
                        onGeckoPrivacyEvent(policyTab.id, event)
                    } else {
                        onExternalLinkPreviewPrivacyEvent(
                            sessionId = state.sessionId,
                            generation = state.generation,
                            session = session,
                            event = event,
                        )
                    }
                }
            },
            trailHistoryEventSink = { source, event ->
                if (browserEngineSessions[policyTab.id] === source) {
                    onGeckoTrailHistoryEvent(source, event)
                } else {
                    externalLinkPreviewRuntime
                        ?.takeIf { it.geckoBinding.session === source }
                        ?.lastHistoryEvent = event
                }
            },
            eventSink = { event ->
                mainHandler.post {
                    if (browserEngineSessions[policyTab.id] === session) {
                        onGeckoEngineEvent(event)
                    } else {
                        onExternalLinkPreviewGeckoEvent(
                            sessionId = state.sessionId,
                            generation = state.generation,
                            session = session,
                            event = event,
                        )
                    }
                }
            },
        )
        session.setNavigationRequestListener { request ->
            onExternalLinkPreviewGeckoNavigationRequest(
                sessionId = state.sessionId,
                generation = state.generation,
                session = session,
                request = request,
            )
        }
        session.setDownloadResponseListener { response ->
            val runtime = currentExternalLinkPreviewGeckoRuntime(
                sessionId = state.sessionId,
                generation = state.generation,
                session = session,
            ) ?: return@setDownloadResponseListener response.close()
            onExternalPreviewDownloadResponse(runtime, response)
        }
        session.setFullscreenStateListener { fullscreen ->
            mainHandler.post {
                currentExternalLinkPreviewGeckoRuntime(state.sessionId, state.generation, session)
                    ?: return@post
                externalLinkPreviewState = externalLinkPreviewState?.copy(isFullscreen = fullscreen)
            }
        }
        session.setInlineVideoOpenRequestListener { request ->
            mainHandler.post {
                val runtime = currentExternalLinkPreviewGeckoRuntime(
                    sessionId = state.sessionId,
                    generation = state.generation,
                    session = session,
                ) ?: return@post
                if (request.navigationGeneration != runtime.safeAreaNavigationGeneration) return@post
                session.setInlineVideoPresentation(
                    identity = request.identity.takeIf { request.expected },
                    expected = request.expected,
                    onResult = {},
                )
            }
        }
        session.setVideoAutoplayBlocked(isVideoAutoplayBlocked)
        session.setHttpPasswordManagerSelectionEnabled(isHttpPasswordAutofillEnabled)
        session.setAudioMuted(isTabAudioMuted(policyTab, state.currentUrl))
        session.setNativeVerticalScrollBarEnabled(!isScrollBarEnabled)
        session.setDesktopMode(isDesktopView(policyTab, state.currentUrl))
        val view = session.createView(activity)
        val runtime = ExternalLinkPreviewRuntime(
            sessionId = state.sessionId,
            generation = state.generation,
            policyTab = policyTab,
            binding = ExternalLinkPreviewEngineBinding.Gecko(
                session = session,
                view = view,
            ),
        )
        externalLinkPreviewRuntime = runtime
        externalLinkPreviewState = state.copy(isContentReady = true, isFullscreen = false)
        view.doOnAttach { startExternalLinkPreviewIfReady(runtime) }
    }

    private fun onExternalPreviewDownloadResponse(
        runtime: ExternalLinkPreviewRuntime,
        response: GeckoExternalDownloadResponse,
    ) {
        val metadata = response.metadata
        if (!ExternalPreviewDownloadGrantRules.canConsume(
                grant = runtime.downloadGrant,
                url = metadata.url,
                nowElapsedRealtime = SystemClock.elapsedRealtime(),
            )
        ) return response.close()
        val request = BrowserEngineDownloadRules.request(
            response = metadata,
            referrer = externalLinkPreviewState?.currentUrl,
        ) ?: return response.close()
        runtime.downloadGrant = null
        externalNavigationGrants.remove(runtime.policyTab.id)
        routeExternalPreviewDownload(runtime, response, request)
    }

    private fun routeExternalPreviewDownload(
        runtime: ExternalLinkPreviewRuntime,
        response: GeckoExternalDownloadResponse,
        request: BrowserDownloadRequest,
    ) {
        val session = runtime.geckoBinding.session
        val navigationRevision = runtime.downloadNavigationRevision
        val isSourceCurrent = {
            currentExternalLinkPreviewGeckoRuntime(runtime.sessionId, runtime.generation, session) === runtime &&
                runtime.downloadNavigationRevision == navigationRevision
        }
        routeDownload(
            request = request,
            tabId = runtime.policyTab.id,
            builtInDownload = {
                if (isSourceCurrent()) {
                    response.start(
                        object : GeckoDownloadTransferListener {
                            override fun onStarted(start: GeckoDownloadTransferStart) {
                                showDownloadResult(DownloadActionResult.Enqueued(start.id.toLong(), start.fileName))
                                mainHandler.post {
                                    if (isSourceCurrent()) dismissExternalLinkPreview(runtime.sessionId)
                                }
                            }

                            override fun onFailed(reason: GeckoDownloadFailure) {
                                showDownloadResult(DownloadActionResult.Failed(
                                    activity.getString(R.string.error_download_start_failed),
                                ))
                            }
                        },
                    )
                } else {
                    response.close()
                }
                null
            },
            releaseResponse = {
                response.close()
                if (isSourceCurrent()) dismissExternalLinkPreview(runtime.sessionId)
            },
            isSourceCurrent = isSourceCurrent,
        )?.let(::showDownloadResult)
    }

    private fun onExternalLinkPreviewGeckoEvent(
        sessionId: Long,
        generation: Int,
        session: AndroidBrowserEngineSessionPort,
        event: BrowserEngineEvent,
    ) {
        val runtime = currentExternalLinkPreviewGeckoRuntime(
            sessionId = sessionId,
            generation = generation,
            session = session,
        ) ?: return
        val state = externalLinkPreviewState ?: return
        if (BrowserInitialNavigationRules.shouldIgnoreInitialBlank(
                currentUrl = state.currentUrl,
                pendingUrl = if (runtime.hasStarted) runtime.pendingInternalNavigationUrl else state.currentUrl,
                eventUrl = event.address,
                eventType = event.type,
            )
        ) return
        if (event.type == BrowserEngineEventType.NavigationStarted) {
            invalidateExternalAppPromptForNavigation(runtime.policyTab.id)
            invalidateExternalAppFeedbackForNavigation(runtime.policyTab.id, event.address)
        }
        runtime.lastEngineEvent = event
        if (event.type == BrowserEngineEventType.NavigationStarted) runtime.downloadNavigationRevision++
        val wasSafeAreaForced = isExternalLinkPreviewSafeAreaForced(runtime.binding.view)
        val safeUrl = ExternalLinkPreviewRules.safeCurrentUrl(event.address)
        val startsSafeAreaNavigation = event.type == BrowserEngineEventType.NavigationStarted ||
            (event.type == BrowserEngineEventType.StateChanged &&
                safeUrl != null && safeUrl != state.currentUrl && !state.isLoading)
        if (startsSafeAreaNavigation) {
            runtime.safeAreaNavigationGeneration++
            val remembered = webContentSafeAreaSession.contains(runtime.policyTab, safeUrl)
            runtime.nativeTopSafeArea = remembered
            runtime.nativeTopHeaderSafeArea = remembered
        }
        if (event.type == BrowserEngineEventType.NavigationStarted &&
            findInPageSession?.geckoSession === session
        ) {
            closeFindInPage()
        }
        if (startsSafeAreaNavigation && safeUrl != null) {
            val requestContext = protectionRequestContextFor(runtime.policyTab, safeUrl)
            synchronized(privacyEventLock) {
                protectionRequestContexts[runtime.policyTab.id] = requestContext
            }
            session.updatePrivacyPolicy(
                policy = geckoPrivacyPolicyFor(
                    tab = runtime.policyTab,
                    pageUrl = safeUrl,
                    context = requestContext,
                    topInsetPx = 0,
                    navigationGeneration = runtime.safeAreaNavigationGeneration,
                ),
                reloadOnCookiePermissionChange = true,
            )
        }
        if (event.type == BrowserEngineEventType.NavigationCommitted && safeUrl != null) {
            if (
                clearExternalNavigationGrantForCallback(
                    tabId = runtime.policyTab.id,
                    callbackUrl = safeUrl,
                    currentBrowserUrl = safeUrl,
                )
            ) {
                clearExternalLinkPreviewAppHandoff(sessionId)
            }
        }
        externalLinkPreviewState = when (event.type) {
            BrowserEngineEventType.NavigationStarted -> state.copy(
                currentUrl = safeUrl ?: state.currentUrl,
                progress = 0,
                isLoading = true,
                isFullscreen = false,
                canGoBack = event.canGoBack,
                error = null,
                failureKind = null,
            )
            BrowserEngineEventType.NavigationCommitted -> state.copy(
                currentUrl = safeUrl ?: state.currentUrl,
                progress = 100,
                isLoading = false,
                canGoBack = event.canGoBack,
                error = null,
                failureKind = null,
            )
            BrowserEngineEventType.NavigationFailed -> state.copy(
                currentUrl = safeUrl ?: state.currentUrl,
                progress = 100,
                isLoading = false,
                canGoBack = event.canGoBack,
                error = event.failureDescription ?: "Gecko navigation failed",
                failureKind = event.failureKind,
            )
            BrowserEngineEventType.StateChanged -> state.copy(
                currentUrl = safeUrl ?: state.currentUrl,
                progress = event.progress?.takeIf { safeUrl != null } ?: state.progress,
                isLoading = event.isLoading?.takeIf { safeUrl != null } ?: state.isLoading,
                canGoBack = event.canGoBack,
            )
            BrowserEngineEventType.Crashed,
            BrowserEngineEventType.Closed,
            -> state.copy(
                progress = 100,
                isLoading = false,
                isContentReady = false,
                isFullscreen = false,
                canGoBack = false,
                error = activity.getString(R.string.error_renderer_crashed),
                failureKind = BrowserEngineFailureKind.Other,
            )
        }
        if (
            event.type == BrowserEngineEventType.NavigationCommitted ||
            event.type == BrowserEngineEventType.NavigationFailed
        ) {
            completeExternalNavigationRollback(runtime.policyTab.id)
        }
        if (startsSafeAreaNavigation ||
            wasSafeAreaForced != isExternalLinkPreviewSafeAreaForced(runtime.binding.view)
        ) {
            lastWindowInsets?.let { insets ->
                applyGeckoWindowInsets(runtime.binding.view, tabId = null, insets)
            }
        }
    }

    private fun onExternalLinkPreviewGeckoNavigationRequest(
        sessionId: Long,
        generation: Int,
        session: AndroidBrowserEngineSessionPort,
        request: GeckoMainFrameNavigationRequest,
    ): GeckoNavigationRequestDecision {
        val runtime = currentExternalLinkPreviewGeckoRuntime(
            sessionId = sessionId,
            generation = generation,
            session = session,
        ) ?: return GeckoNavigationRequestDecision.Deny
        val safeHttpUrl = ExternalLinkPreviewRules.safeCurrentUrl(request.url)
        if (safeHttpUrl != null && runtime.pendingInternalNavigationUrl == safeHttpUrl) {
            runtime.pendingInternalNavigationUrl = null
            return GeckoNavigationRequestDecision.Allow
        }
        val scheme = runCatching { Uri.parse(request.url).scheme }.getOrNull()?.lowercase()
        val nowElapsedRealtime = SystemClock.elapsedRealtime()
        if (safeHttpUrl != null) {
            runtime.downloadGrant = if (request.hasUserGesture) {
                ExternalPreviewDownloadGrantRules.start(
                    url = safeHttpUrl,
                    nowElapsedRealtime = nowElapsedRealtime,
                )
            } else {
                runtime.downloadGrant?.let { grant ->
                    ExternalPreviewDownloadGrantRules.followRedirect(
                        grant = grant,
                        url = safeHttpUrl,
                        isForMainFrame = true,
                        isRedirect = request.isRedirect,
                        nowElapsedRealtime = nowElapsedRealtime,
                    )
                }
            }
            updateExternalNavigationGrant(
                tabId = runtime.policyTab.id,
                url = safeHttpUrl,
                sourceUrl = externalLinkPreviewState?.currentUrl ?: runtime.policyTab.url,
                isForMainFrame = true,
                hasGesture = request.hasUserGesture,
                isRedirect = request.isRedirect,
                nowElapsedRealtime = nowElapsedRealtime,
            )
            val hasUserNavigationGrant = ExternalNavigationGrantRules.isActive(
                externalNavigationGrants[runtime.policyTab.id],
                nowElapsedRealtime,
            )
            val handoffGrant = externalNavigationGrants[runtime.policyTab.id]
            val shouldAttemptExternalLaunch = ExternalNavigationPolicy.shouldAttemptExternalLaunch(
                scheme = scheme,
                isForMainFrame = true,
                hasGesture = request.hasUserGesture,
                isRedirect = request.isRedirect,
                hasUserNavigationGrant = hasUserNavigationGrant,
                currentPageUrl = externalLinkPreviewState?.currentUrl
                    ?: runtime.policyTab.url,
                targetUrl = safeHttpUrl,
            )
            val source = runtime.externalAppHandoffSource()
            val appNavigationHandling = if (shouldAttemptExternalLaunch) {
                prepareExternalAppNavigation(
                    requestUrl = request.url,
                    safeHttpUrl = safeHttpUrl,
                    webTargetUrl = safeHttpUrl,
                    source = source,
                    grant = handoffGrant,
                    isRedirect = request.isRedirect,
                )
            } else {
                ExternalAppNavigationHandling.Unavailable
            }
            if (appNavigationHandling == ExternalAppNavigationHandling.Prompted ||
                appNavigationHandling == ExternalAppNavigationHandling.OpenedInCandy
            ) {
                clearExternalLinkPreviewAppHandoff(sessionId)
                return GeckoNavigationRequestDecision.Deny
            }
            if (appNavigationHandling == ExternalAppNavigationHandling.Automatic) {
                clearExternalLinkPreviewAppHandoff(sessionId)
                postAutomaticExternalAppLaunch(
                    requestUrl = request.url,
                    safeHttpUrl = safeHttpUrl,
                    webTargetUrl = safeHttpUrl,
                    source = source,
                    grant = handoffGrant,
                    isRedirect = request.isRedirect,
                )
                return GeckoNavigationRequestDecision.Deny
            }
            session.setDesktopMode(isDesktopView(runtime.policyTab, safeHttpUrl))
            return GeckoNavigationRequestDecision.Allow
        }
        val hasUserNavigationGrant = ExternalNavigationGrantRules.isActive(
            externalNavigationGrants[runtime.policyTab.id],
            nowElapsedRealtime,
        )
        val handoffGrant = externalNavigationGrants[runtime.policyTab.id]
        if (
            !ExternalNavigationPolicy.shouldAttemptExternalLaunch(
                scheme = scheme,
                isForMainFrame = true,
                hasGesture = request.hasUserGesture,
                isRedirect = request.isRedirect,
                hasUserNavigationGrant = hasUserNavigationGrant,
            )
        ) return GeckoNavigationRequestDecision.Deny
        externalNavigationGrants.remove(runtime.policyTab.id)
        clearExternalLinkPreviewAppHandoff(sessionId)
        val requestUri = Uri.parse(request.url)
        val webTargetUrl = externalApps.webTargetUrl(requestUri)
        val source = runtime.externalAppHandoffSource()
        return when (
            prepareExternalAppNavigation(
                requestUrl = request.url,
                safeHttpUrl = null,
                webTargetUrl = webTargetUrl,
                source = source,
                grant = handoffGrant,
                isRedirect = request.isRedirect,
            )
        ) {
            ExternalAppNavigationHandling.Prompted,
            ExternalAppNavigationHandling.OpenedInCandy,
            ExternalAppNavigationHandling.Unavailable,
            -> GeckoNavigationRequestDecision.Deny
            ExternalAppNavigationHandling.Automatic -> {
                postAutomaticExternalAppLaunch(
                    requestUrl = request.url,
                    safeHttpUrl = null,
                    webTargetUrl = webTargetUrl,
                    source = source,
                    grant = handoffGrant,
                    isRedirect = request.isRedirect,
                )
                GeckoNavigationRequestDecision.Deny
            }
        }
    }

    private fun currentExternalLinkPreviewGeckoRuntime(
        sessionId: Long,
        generation: Int,
        session: AndroidBrowserEngineSessionPort,
    ): ExternalLinkPreviewRuntime? {
        val runtime = externalLinkPreviewRuntime ?: return null
        if (destroyed || !ExternalLinkPreviewRules.isCurrent(
                state = externalLinkPreviewState,
                sessionId = sessionId,
                generation = generation,
            ) || runtime.sessionId != sessionId || runtime.generation != generation ||
            runtime.geckoBinding.session !== session || runtime.policyTab.id != session.tabId
        ) return null
        return runtime
    }

    private fun ExternalLinkPreviewRuntime.externalAppHandoffSource() =
        ExternalAppHandoffSource.Preview(
            sessionId = sessionId,
            generation = generation,
            profileId = policyTab.profileId,
            session = geckoBinding.session,
        )

    private fun onExternalLinkPreviewPrivacyEvent(
        sessionId: Long,
        generation: Int,
        session: AndroidBrowserEngineSessionPort,
        event: GeckoPrivacyEvent,
    ) {
        val runtime = currentExternalLinkPreviewGeckoRuntime(
            sessionId = sessionId,
            generation = generation,
            session = session,
        ) ?: return
        event.safeAreaFallbackNavigationGeneration?.let { navigationGeneration ->
            if (navigationGeneration != runtime.safeAreaNavigationGeneration) return
            webContentSafeAreaSession.remember(
                runtime.policyTab,
                externalLinkPreviewState?.currentUrl,
                WebContentStatusBarAppearanceRules.fromReportedColor(event.safeAreaFallbackThemeColor),
            )
            if (runtime.nativeTopSafeArea &&
                (!event.safeAreaFallbackIsTopHeader || runtime.nativeTopHeaderSafeArea)
            ) return
            runtime.nativeTopSafeArea = true
            runtime.nativeTopHeaderSafeArea = runtime.nativeTopHeaderSafeArea ||
                event.safeAreaFallbackIsTopHeader
            lastWindowInsets?.let { insets ->
                applyGeckoWindowInsets(runtime.binding.view, tabId = null, insets)
            }
            refreshExternalLinkPreviewSafeAreaPolicy(forceNativeChanged = false)
            return
        }
        if (!event.isCloudflareChallengeResponse) return
        val state = externalLinkPreviewState ?: return
        val currentHost = PrivacyRequestSanitizer.webHost(state.currentUrl) ?: return
        val responseHost = PrivacyRequestSanitizer.webHost(event.requestUrl) ?: return
        val observedPageHost = event.pageUrl?.let(PrivacyRequestSanitizer::webHost) ?: return
        if (responseHost != currentHost || observedPageHost != currentHost) return
        commitExternalLinkPreview(runtime.sessionId) { }
    }

    private fun navigateExternalLinkPreviewGecko(
        runtime: ExternalLinkPreviewRuntime,
        url: String,
    ) {
        val safeUrl = ExternalLinkPreviewRules.safeCurrentUrl(url) ?: return
        val binding = runtime.geckoBinding
        if (externalLinkPreviewRuntime !== runtime) return
        pendingExternalAppFeedback?.takeIf { it.source.policyTabId() == runtime.policyTab.id }
            ?.let { dismissExternalAppFeedback(it.feedback.id) }
        externalLinkPreviewState = externalLinkPreviewState?.copy(
            currentUrl = safeUrl,
            progress = 0,
            isLoading = true,
            error = null,
            failureKind = null,
        )
        runtime.pendingInternalNavigationUrl = safeUrl
        binding.session.setDesktopMode(isDesktopView(runtime.policyTab, safeUrl))
        binding.session.execute(BrowserEngineCommands.stop())
        binding.session.execute(BrowserEngineCommands.load(safeUrl))
    }

    private fun startExternalLinkPreviewIfReady(runtime: ExternalLinkPreviewRuntime) {
        if (
            runtime !== externalLinkPreviewRuntime ||
            runtime.hasStarted ||
            !runtime.binding.view.isAttachedToWindow
        ) return
        runtime.hasStarted = true
        val state = externalLinkPreviewState?.takeIf { it.sessionId == runtime.sessionId } ?: return
        runtime.downloadGrant = ExternalPreviewDownloadGrantRules.start(
            url = state.currentUrl,
            nowElapsedRealtime = SystemClock.elapsedRealtime(),
        )
        state.appHandoffExpiresAtElapsedRealtime?.let { expiration ->
            val grant = ExternalNavigationGrant(
                currentUrl = state.currentUrl,
                expiresAtElapsedRealtime = expiration,
            )
            if (ExternalNavigationGrantRules.isActive(grant, SystemClock.elapsedRealtime())) {
                externalNavigationGrants[runtime.policyTab.id] = grant
            }
        }
        val binding = runtime.geckoBinding
        runtime.pendingInternalNavigationUrl = state.currentUrl
        binding.session.setActive(isActivityResumed)
        binding.session.execute(BrowserEngineCommands.load(state.currentUrl))
    }

    private fun clearExternalLinkPreviewAppHandoff(sessionId: Long) {
        val state = externalLinkPreviewState?.takeIf { it.sessionId == sessionId } ?: return
        if (state.appHandoffExpiresAtElapsedRealtime != null) {
            externalLinkPreviewState = state.copy(appHandoffExpiresAtElapsedRealtime = null)
        }
    }

    private fun releaseExternalLinkPreviewRuntime(resumeSelectedTab: Boolean) {
        val runtime = externalLinkPreviewRuntime
        if (
            pendingExternalAppPrompt?.source is ExternalAppHandoffSource.Preview &&
            pendingExternalAppPrompt?.source?.policyTabId() == runtime?.policyTab?.id
        ) {
            pendingExternalAppPrompt = null
            externalAppPrompt = null
        }
        if (findInPageSession?.geckoSession === runtime?.geckoBinding?.session) closeFindInPage()
        externalLinkPreviewRuntime = null
        externalLinkPreviewState = null
        runtime?.policyTab?.id?.let { policyTabId ->
            clearExternalNavigationAuthorization(policyTabId)
            releaseDownloadChoicesForSource(policyTabId)
            pendingAutomaticExternalAppRequests.remove(policyTabId)
            externalNavigationGrants.remove(policyTabId)
            if (pendingExternalNavigationRollback?.tabId == policyTabId) {
                pendingExternalNavigationRollback = null
            }
            synchronized(privacyEventLock) {
                protectionRequestContexts.remove(policyTabId)?.let(::flushPendingFilterHits)
            }
        }
        runtime?.geckoBinding?.let { binding ->
            (binding.view.parent as? ViewGroup)?.removeView(binding.view)
            binding.session.setBackdropBlurRegion(null)
            binding.session.setActive(false)
            releaseGeckoView(binding.session, binding.view)
            binding.session.execute(BrowserEngineCommands.close())
        }
        if (resumeSelectedTab && isActivityResumed) {
            browserEngineSessions[selectedTabId]?.setActive(true)
            scheduleSelectedAddressBarAutoDockProbe()
        }
    }

    private fun dispatchCurrentWindowInsets(
        view: View,
        tabId: String?,
        isInsideSafeDrawingHost: Boolean = false,
    ) {
        // A newly bound GeckoView can attach after the root traversal owned by Compose.
        view.doOnAttach { attachedView ->
            fun applyCurrentInsets() {
                val insets = ViewCompat.getRootWindowInsets(attachedView) ?: lastWindowInsets
                if (insets != null) {
                    applyGeckoWindowInsets(
                        view = attachedView,
                        tabId = tabId,
                        insets = insets,
                        isInsideSafeDrawingHost = isInsideSafeDrawingHost,
                    )
                }
            }
            applyCurrentInsets()
            if (!isInsideSafeDrawingHost) {
                attachedView.post {
                    if (attachedView.isAttachedToWindow) applyCurrentInsets()
                }
            }
        }
    }

    private fun applyGeckoWindowInsets(
        view: View,
        tabId: String?,
        insets: WindowInsetsCompat,
        isInsideSafeDrawingHost: Boolean = false,
    ) {
        val effectiveInsets = if (browserChromeOwnsIme) {
            WindowInsetsCompat.Builder(insets)
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
                .setVisible(WindowInsetsCompat.Type.ime(), false)
                .build()
        } else {
            insets
        }
        val safeArea = effectiveInsets.getInsets(SAFE_AREA_INSET_TYPES).toGeckoViewInsets().let {
            if (isFullImmersiveModeEnabled) {
                GeckoViewInsets.Zero
            } else if (tabId != null && isActiveFirefoxExtensionOptionsPage(tabId)) {
                it.copy(top = 0)
            } else {
                it
            }
        }
        val isFullscreenContent = tabId != null &&
            tabId in browserEngineContentFullscreenTabIds
        val forceNativeSafeArea = if (tabId != null) {
            usesNativeSafeArea(tabId)
        } else {
            isExternalLinkPreviewSafeAreaForced(view)
        }
        val previewRuntime = externalLinkPreviewRuntime?.takeIf { it.binding.view === view }
        val nativeTopHeaderSafeArea = if (tabId != null) {
            webContentTopBarStates.containsKey(tabId) || hasSessionTopSafeArea(tabId) ||
                tabId in outgoingNativeTopSafeAreaTabIds
        } else {
            previewRuntime?.nativeTopHeaderSafeArea == true
        }
        val forceNativeTopSafeArea = if (tabId != null) {
            tabId in automaticNativeTopSafeAreaTabIds || nativeTopHeaderSafeArea
        } else {
            previewRuntime?.nativeTopSafeArea == true
        }
        val layout = GeckoViewInsetRules.resolve(
            safeArea = safeArea,
            forceNativeSafeArea = forceNativeSafeArea,
            forceNativeTopSafeArea = developerSettings.forceSafeAreaFallback ||
                forceNativeTopSafeArea,
            isFullscreenContent = isFullscreenContent,
            isInsideSafeDrawingHost = isInsideSafeDrawingHost ||
                (isFullscreenContent && fullscreenVideoInsideSafeDrawingHost),
            useNativeCssSafeArea = true,
            keyboardBottomInsetPx = if (
                view is GeckoViewInsetHost && !view.resizesViewportForKeyboard &&
                effectiveInsets.isVisible(WindowInsetsCompat.Type.ime())
            ) {
                effectiveInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            } else {
                0
            },
            nativeTopHeaderSafeArea = nativeTopHeaderSafeArea,
        )
        (view.layoutParams as? FrameLayout.LayoutParams)?.let { layoutParams ->
            if (
                layoutParams.leftMargin != 0 ||
                layoutParams.topMargin != 0 ||
                layoutParams.rightMargin != 0 ||
                layoutParams.bottomMargin != 0
            ) {
                layoutParams.setMargins(0, 0, 0, 0)
                view.layoutParams = layoutParams
            }
        }
        // Both engine hosts assign each edge to renderer CSS or native margins from this layout.
        (view as? GeckoViewInsetHost)?.updateInsets(layout, effectiveInsets)
    }

    private fun isFullscreenVideoInsideSafeDrawingHost(view: View): Boolean =
        fullscreenVideoInsideSafeDrawingHost && geckoMediaPresentation?.view === view

    private fun Insets.toGeckoViewInsets(): GeckoViewInsets = GeckoViewInsets(
        left = left,
        top = top,
        right = right,
        bottom = bottom,
    )

    private fun hasSameNonImeInsets(
        previous: WindowInsetsCompat,
        current: WindowInsetsCompat,
    ): Boolean = NON_IME_INSET_TYPES.all { type ->
        previous.getInsets(type) == current.getInsets(type) &&
            previous.isVisible(type) == current.isVisible(type)
    }

    fun submitAddressFromAddressBar(
        input: String,
        searchMode: SearchMode = SearchMode.Web,
        searchEngineOverride: SearchEngine? = null,
    ) = submitAddress(
        input,
        searchMode,
        initialExternalNavigationGrant = null,
        allowExternalApps = true,
        searchEngineOverride = searchEngineOverride,
    )

    fun submitAddress(
        input: String,
        searchMode: SearchMode = SearchMode.Web,
        searchEngineOverride: SearchEngine? = null,
    ) = submitAddress(
        input,
        searchMode,
        initialExternalNavigationGrant = null,
        searchEngineOverride = searchEngineOverride,
    )

    private fun submitAddress(
        input: String,
        searchMode: SearchMode,
        initialExternalNavigationGrant: ExternalNavigationGrant?,
        allowExternalApps: Boolean = false,
        searchEngineOverride: SearchEngine? = null,
    ) {
        val effectiveEngine = searchEngineOverride ?: searchEngine
        // Explicit address entry is not the link that originally opened a native popup.
        linkedNativePopupOpeners.remove(selectedTabId)
        bottomBarCompactStates[selectedTabId] = false
        pendingExternalAppHandoff = null
        clearExternalNavigationAuthorization(selectedTabId)
        val externalUri = BrowserUriPolicy.normalizeExternalUri(input)?.let(Uri::parse)
        var externalSource: ExternalAppHandoffSource? = null
        val externalResult = externalUri?.let { uri ->
            if (externalAppLinkHandling == ExternalAppLinkHandling.Never) {
                val webTarget = externalApps.browserOnlyIntentTarget(uri)
                if (webTarget != null) return@let ExternalLaunchResult.OpenInBrowser(webTarget)
                Toast.makeText(activity, R.string.toast_external_app_link_blocked, Toast.LENGTH_SHORT).show()
                return
            }
            val tab = selectedTab
            val source = (browserEngineSessions[tab.id]
                ?: externalApps.webTargetUrl(uri)?.let { browserEngineSessionFor(tab.id) })?.let { session ->
                ExternalAppHandoffSource.Tab(
                    tabId = tab.id,
                    profileId = tab.profileId,
                    isPrivate = tab.isIncognito,
                    session = session,
                )
            }
            externalSource = source
            if (externalAppLinkHandling == ExternalAppLinkHandling.AskEveryTime && source == null) {
                return
            }
            if (
                source?.let {
                    prepareExternalAppNavigation(
                        requestUrl = uri.toString(),
                        safeHttpUrl = null,
                        webTargetUrl = externalApps.webTargetUrl(uri),
                        source = it,
                        grant = null,
                        isRedirect = false,
                    )
                }?.let { handling ->
                    handling == ExternalAppNavigationHandling.Prompted ||
                        handling == ExternalAppNavigationHandling.OpenedInCandy
                } == true
            ) return
            externalApps.open(uri)
        }
        val target = when (val result = externalResult) {
            ExternalLaunchResult.Launched -> {
                externalSource?.let { source ->
                    showExternalAppFeedback(externalApps.webTargetUrl(requireNotNull(externalUri)), source)
                } ?: showExternalAppOpenedToast()
                return
            }
            ExternalLaunchResult.AppChooserShown -> return
            is ExternalLaunchResult.OpenInBrowser -> result.url
            ExternalLaunchResult.Unsupported -> {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.toast_no_matching_app),
                    Toast.LENGTH_SHORT,
                ).show()
                return
            }
            null -> {
                if (
                    effectiveEngine == SearchEngine.SearXNG &&
                    SearchShortcutRules.resolve(input, searchShortcuts) == null &&
                    AddressResolver.isSearchQuery(input, allowGeckoInternalPages = usesGeckoEngine) &&
                    SearxngRules.normalizedInstanceUrl(searxngSettings.instanceUrl) == null
                ) {
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.toast_searxng_instance_required),
                        Toast.LENGTH_SHORT,
                    ).show()
                    return
                }
                AddressResolver.resolve(
                    input = input,
                    searchEngine = effectiveEngine,
                    searchMode = searchMode,
                    searxngInstanceUrl = searxngSettings.instanceUrl,
                    allowGeckoInternalPages = usesGeckoEngine,
                    searchShortcuts = searchShortcuts,
                )
            }
        }
        activeCapsuleForTab(selectedTabId)?.let { capsule ->
            if (
                CapsuleNavigationRules.decide(capsule, target) ==
                CapsuleNavigationDecision.OpenInFullCandy
            ) {
                openCapsuleTargetInFullCandy(selectedTabId, target)
                return
            }
        }
        val tabId = selectedTabId
        val explicitWebUrl = target.takeIf {
            allowExternalApps &&
                !AddressResolver.isSearchQuery(input, allowGeckoInternalPages = usesGeckoEngine)
        }?.let(BrowserUriPolicy::normalizeHttpUrl)
        val navigationGrant = if (explicitWebUrl != null) {
            val tab = selectedTab
            val session = browserEngineSessionFor(tabId)
            stopLoading()
            val source = ExternalAppHandoffSource.Tab(
                tabId = tabId,
                profileId = tab.profileId,
                isPrivate = tab.isIncognito,
                session = session,
            )
            val grant = ExternalNavigationGrantRules.start(
                url = explicitWebUrl,
                sourceUrl = session.historyUrlAtOffset(0) ?: tab.url,
                nowElapsedRealtime = SystemClock.elapsedRealtime(),
            )
            when (prepareExternalAppNavigation(
                requestUrl = explicitWebUrl,
                safeHttpUrl = explicitWebUrl,
                webTargetUrl = explicitWebUrl,
                source = source,
                grant = grant,
                isRedirect = false,
            )) {
                ExternalAppNavigationHandling.Automatic -> {
                    postAutomaticExternalAppLaunch(
                        requestUrl = explicitWebUrl,
                        safeHttpUrl = explicitWebUrl,
                        webTargetUrl = explicitWebUrl,
                        source = source,
                        grant = grant,
                        isRedirect = false,
                        allowStoppedSourceNavigation = true,
                        requireChoiceWithoutDefault = false,
                    )
                    return
                }
                ExternalAppNavigationHandling.Prompted,
                ExternalAppNavigationHandling.OpenedInCandy,
                -> return
                ExternalAppNavigationHandling.Unavailable -> grant
            }
        } else {
            initialExternalNavigationGrant
        }
        pendingBootstrapRecoveryTabIds.remove(tabId)
        val existingSession = browserEngineSessions[tabId]
        navigationGrant?.let { grant ->
            externalNavigationGrants[tabId] = grant
            pendingInitialExternalNavigationGrants[tabId] = grant
        }
        updateTab(tabId) {
            it.copy(
                url = target,
                title = "",
                isLoading = target != BLANK_URL,
                progress = 0,
                canGoBack = target != BLANK_URL && it.canGoBack,
                canGoForward = target != BLANK_URL && it.canGoForward,
                blockedCount = if (target == BLANK_URL) 0 else it.blockedCount,
                error = null,
                failureKind = null,
                httpStatusCode = null,
            )
        }
        markLocalSyncNavigationPending(tabId, target)
        if (target == BLANK_URL) {
            closeBrowserEngineSession(tabId)
            persist()
        } else if (existingSession == null) {
            browserEngineSessionFor(tabId)
        } else {
            loadGeckoWithPrivacy(tabId, existingSession, target)
        }
    }

    fun openUrl(
        url: String,
        inNewTab: Boolean = false,
        authorizeInitialExternalNavigation: Boolean = false,
    ): Boolean {
        leaveSiteCapsule()
        if (inNewTab) {
            val previousTabId = selectedTabId
            return createTab(
                initialUrl = url,
                openerTabId = previousTabId,
                authorizeInitialExternalNavigation = authorizeInitialExternalNavigation,
            ) != previousTabId
        }
        submitAddress(url)
        return true
    }

    val canOpenConstellations: Boolean
        get() = !selectedTab.isIncognito && !isActiveProfileLocked &&
            !isSyncedProfile(activeProfileId) && !isSessionEphemeralTab(selectedTabId) &&
            !GuestBubbleSessionStore(activity).isLocked()

    fun openConstellations() {
        if (canOpenConstellations) onOpenConstellations(activeProfileId)
    }

    fun openConstellationPage(url: String, profileId: String): Boolean {
        if (!canOpenConstellations || profileId != activeProfileId) return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return false
        return openHistoryEntryNow(safeUrl)
    }

    fun openHistoryEntry(
        url: String,
        profileId: String,
        onComplete: (Boolean) -> Unit,
    ) {
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return onComplete(false)
        val targetProfileId = profileId.takeIf { id -> profiles.any { it.id == id } }
            ?: return onComplete(false)
        if (targetProfileId in lockedProfileIds ||
            profilesEnabled && targetProfileId != activeProfileId
        ) {
            requestProfileSelection(targetProfileId) { selected ->
                onComplete(selected && openHistoryEntryNow(safeUrl))
            }
        } else {
            onComplete(openHistoryEntryNow(safeUrl))
        }
    }

    private fun openHistoryEntryNow(safeUrl: String): Boolean {
        if (selectedTab.isIncognito) {
            createTab(initialUrl = safeUrl, isIncognito = false)
        } else {
            openUrl(safeUrl)
        }
        return true
    }

    fun openFavorite(url: String): Boolean {
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return false
        if (selectedTab.isIncognito) {
            val previousTabId = selectedTabId
            return createTab(initialUrl = safeUrl, isIncognito = false) != previousTabId
        }
        return openUrl(safeUrl)
    }

    internal fun applyHistoryClearRequests(requests: List<HistoryClearRequest>) {
        if (requests.isEmpty()) return
        thirdPartyCookieNotices.clearProfiles(requests.flatMap { it.profileIds }.toSet())
        val tabsById = (tabs + snoozedTabs.map { snoozed -> snoozed.tab })
            .associateBy(BrowserTab::id)
        val redactions = requests.mapIndexedNotNull { index, request ->
            val tabIds = tabsById.values.asSequence()
                .filterNot(BrowserTab::isIncognito)
                .filter { tab -> tab.profileId in request.profileIds }
                .mapTo(linkedSetOf(), BrowserTab::id)
            if (tabIds.isEmpty()) return@mapIndexedNotNull null
            PendingCandyTrailRedaction(
                id = "activity-result-$index",
                tabIds = tabIds,
                sinceInclusiveMillis = request.sinceInclusiveMillis,
                untilExclusiveMillis = request.untilExclusiveMillis,
            )
        }
        applyCandyTrailRedactions(redactions, tabsById)
    }

    private fun applyCandyTrailRedactions(
        redactions: List<PendingCandyTrailRedaction>,
        tabsById: Map<String, BrowserTab> =
            (tabs + snoozedTabs.map { snoozed -> snoozed.tab }).associateBy(BrowserTab::id),
    ) {
        if (redactions.isEmpty()) return
        if (isCandyTrailRestoreInProgress) candyTrailRedactionsDuringRestore += redactions
        var changed = false
        candyTrails.toMap().forEach { (tabId, trail) ->
            val tab = tabsById[tabId]?.takeUnless(BrowserTab::isIncognito) ?: return@forEach
            val matchingRedactions = redactions.filter { redaction -> tabId in redaction.tabIds }
            if (matchingRedactions.isEmpty()) return@forEach
            val retained = matchingRedactions.fold(trail) { current, redaction ->
                CandyTrailRules.removeVisitedRange(
                    trail = current,
                    sinceInclusiveMillis = redaction.sinceInclusiveMillis,
                    untilExclusiveMillis = redaction.untilExclusiveMillis,
                )
            }
            if (retained == trail) return@forEach
            changed = true
            val retainedNodeIds = retained.nodes.mapTo(mutableSetOf(), CandyTrailNode::id)
            candyTrailHistoryBindings[tabId]?.let { binding ->
                candyTrailHistoryBindings[tabId] = CandyTrailHistoryReconciler.retainNodeIds(
                    binding = binding,
                    retainedNodeIds = retainedNodeIds,
                )
            }
            pendingCandyTrailTargets[tabId]?.takeUnless(retainedNodeIds::contains)?.let {
                pendingCandyTrailTargets.remove(tabId)
            }
            if (trail.currentNodeId !in retainedNodeIds) suppressedCandyTrailTabIds += tabId
            setCandyTrail(tab, retained)
        }
        if (changed) reconcileCandyTrailForks(System.currentTimeMillis())
    }

    private var capsuleWindowSessionInvalidated = false
    private val deviceSearchNavigator = DeviceSearchNavigator(activity, this)
    var deviceSearchReaderSnapshot by mutableStateOf<ReaderSnapshot?>(null)
        private set

    fun cancelDeviceSearchNavigation() = deviceSearchNavigator.cancelPending()

    fun openDeviceSearchItem(itemId: String?, onOpened: () -> Unit) =
        deviceSearchNavigator.open(itemId, onOpened)

    internal fun showDeviceSearchReaderSnapshot(snapshot: ReaderSnapshot) {
        deviceSearchReaderSnapshot = snapshot
    }

    fun consumeDeviceSearchReaderSnapshot(): ReaderSnapshot? = deviceSearchReaderSnapshot.also {
        deviceSearchReaderSnapshot = null
    }

    fun resolveCapsuleLaunch(action: String?, capsuleId: String?): CapsuleLaunchResolution =
        CapsuleIntentRules.resolve(action, capsuleId, siteCapsules)

    fun openSiteCapsule(capsuleId: String, navigateToStart: Boolean = true): Boolean {
        val capsule = siteCapsules.firstOrNull { it.id == capsuleId } ?: return false
        if (profiles.none { it.id == capsule.profileId }) return false
        if (activeProfileId != capsule.profileId || capsule.profileId in lockedProfileIds) {
            requestProfileSelection(capsule.profileId) { selected ->
                if (selected) openSiteCapsule(capsuleId, navigateToStart)
            }
            return true
        }
        val rememberedTab = capsuleTabIds[capsule.id]
            ?.let { tabId -> activeTabs.firstOrNull { it.id == tabId && !it.isIncognito } }
        val matchingSelectedTab = selectedTab.takeIf { tab ->
            !tab.isIncognito &&
                tab.profileId == capsule.profileId &&
                (tab.isFreshBlankTab || tab.url == capsule.startUrl)
        }
        val targetTab = rememberedTab ?: matchingSelectedTab ?: run {
            val previousTabId = selectedTabId
            val createdTabId = createTab(isIncognito = false)
            if (createdTabId == previousTabId && !selectedTab.isFreshBlankTab) return false
            selectedTab
        }
        if (selectedTabId != targetTab.id) selectTab(targetTab.id)
        activeCapsuleId = capsule.id
        activeCapsuleTabId = targetTab.id
        capsuleTabIds[capsule.id] = targetTab.id
        capsuleShortcuts.reportUsed(capsule)
        if (navigateToStart && targetTab.url != capsule.startUrl) submitAddress(capsule.startUrl)
        return true
    }

    fun openRoutedSiteCapsule(capsuleId: String, targetUrl: String): Boolean {
        val capsule = siteCapsules.firstOrNull { it.id == capsuleId } ?: return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(targetUrl) ?: return false
        if (CapsuleNavigationRules.decide(capsule, safeUrl) !=
            CapsuleNavigationDecision.StayInCapsule
        ) return false
        if (capsuleWindowId == null && CapsuleWindowRules.canOpen(capsule, profiles)) {
            activity.startActivity(CapsuleWindowLauncher.intent(activity, capsule, safeUrl))
            return true
        }
        if (activeProfileId != capsule.profileId || capsule.profileId in lockedProfileIds) {
            requestProfileSelection(capsule.profileId) { selected ->
                if (selected) openRoutedSiteCapsule(capsuleId, safeUrl)
            }
            return true
        }
        if (!openSiteCapsule(capsuleId, navigateToStart = false)) return false
        submitAddress(safeUrl)
        return true
    }

    fun restoreSiteCapsule(capsuleId: String, tabId: String?): Boolean {
        val capsule = siteCapsules.firstOrNull { it.id == capsuleId } ?: return false
        val targetTab = tabId?.let { restoredId -> tabs.firstOrNull { it.id == restoredId } }
            ?: return false
        if (targetTab.isIncognito || targetTab.profileId != capsule.profileId) return false
        if (targetTab.url != BLANK_URL &&
            CapsuleNavigationRules.decide(capsule, targetTab.url) !=
            CapsuleNavigationDecision.StayInCapsule
        ) {
            return false
        }
        if (activeProfileId != capsule.profileId || capsule.profileId in lockedProfileIds) {
            requestProfileSelection(capsule.profileId) { selected ->
                if (selected) restoreSiteCapsule(capsuleId, tabId)
            }
            return true
        }
        if (selectedTabId != targetTab.id) selectTab(targetTab.id)
        activeCapsuleId = capsule.id
        activeCapsuleTabId = targetTab.id
        capsuleTabIds[capsule.id] = targetTab.id
        capsuleShortcuts.reportUsed(capsule)
        if (targetTab.url == BLANK_URL) submitAddress(capsule.startUrl)
        return true
    }

    fun leaveSiteCapsule() {
        activeCapsuleId = null
        activeCapsuleTabId = null
    }

    fun openSiteCapsuleInFullCandy() {
        val capsule = activeSiteCapsule ?: return
        val transition = CapsuleFullCandyTransitionRules.resolve(
            capsule = capsule,
            activeCapsuleTabId = activeCapsuleTabId,
            selectedTabId = selectedTabId,
            selectedProfileId = selectedTab.profileId,
            selectedTabIsPrivate = selectedTab.isIncognito,
        )
        if (transition !is CapsuleFullCandyTransition.KeepCurrentTab) return
        if (capsuleWindowId != null) {
            CapsuleWindowLauncher.openInBrowser(activity, capsule, selectedTab.url)
            return
        }
        leaveSiteCapsule()
    }

    fun openSiteCapsuleTargetInBrowser(capsuleId: String, targetUrl: String): Boolean {
        val capsule = siteCapsules.firstOrNull { it.id == capsuleId } ?: return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(targetUrl) ?: return false
        if (activeProfileId != capsule.profileId || capsule.profileId in lockedProfileIds) {
            requestProfileSelection(capsule.profileId) { selected ->
                if (selected) openSiteCapsuleTargetInBrowser(capsuleId, safeUrl)
            }
            return true
        }
        leaveSiteCapsule()
        return openUrl(safeUrl)
    }

    fun openNormalHomeFromInvalidCapsule() {
        leaveSiteCapsule()
        pendingBootstrapRecoveryTabIds.remove(selectedTabId)
        if (selectedTab.isIncognito) {
            updateTab(selectedTabId) {
                it.copy(
                    title = "",
                    url = BLANK_URL,
                    progress = 0,
                    isLoading = false,
                    canGoBack = false,
                    canGoForward = false,
                    blockedCount = 0,
                    error = null,
                    failureKind = null,
                    httpStatusCode = null,
                )
            }
            setBlankTabIncognito(false)
            clearExternalNavigationAuthorization(selectedTabId)
            closeBrowserEngineSession(selectedTabId)

        } else if (!selectedTab.isFreshBlankTab) {
            val previousTabId = selectedTabId
            if (createTab(BLANK_URL, isIncognito = false) == previousTabId) {
                submitAddress(BLANK_URL)
            }
        }
    }

    fun updateHomePageSettings(settings: HomePageSettings) {
        homePageSettings = HomePageRules.sanitize(settings)
        store.saveHomePageSettings(homePageSettings)
    }

    /** Explicit Home action only; startup and recovery keep their internal-page behavior. */
    fun openHomePage(): Boolean {
        val settings = homePageSettings
        if (settings.homeUrl.isEmpty() && !settings.openHomeInCurrentTab) return openNormalHome()
        leaveSiteCapsule()
        submitAddress(settings.homeUrl)
        return true
    }

    internal fun shouldFocusAddressOnNewTab(url: String = selectedTab.url): Boolean =
        isNewTabAddressFocusEnabled && url == BLANK_URL

    /** User-requested empty tabs only; links, popups and engine bootstrap keep createTab. */
    fun createUserTab(isIncognito: Boolean = selectedTab.isIncognito): String = createTab(
        initialUrl = HomePageRules.newTabUrl(homePageSettings, isIncognito),
        isIncognito = isIncognito,
    )

    fun openNormalHome(): Boolean {
        leaveSiteCapsule()
        StartupHomeRules.reusableBlankTabId(activeTabs)?.let { tabId ->
            pendingBootstrapRecoveryTabIds.remove(tabId)
            if (selectedTabId != tabId) selectTab(tabId)
            return true
        }
        val previousTabId = selectedTabId
        return createTab(BLANK_URL, isIncognito = false) != previousTabId
    }

    fun upsertSiteCapsule(
        draft: SiteCapsuleDraft,
        sourceFavicon: Bitmap? = null,
        customIcon: Bitmap? = null,
    ): CapsuleSaveResult {
        val existing = draft.id?.let { id -> siteCapsules.firstOrNull { it.id == id } }
        if (
            draft.profileId in lockedProfileIds ||
            existing?.profileId in lockedProfileIds
        ) return CapsuleSaveResult.Invalid
        if (existing == null && !SiteCapsuleRules.canCreate(siteCapsules.size)) {
            return CapsuleSaveResult.LimitReached
        }
        if (
            profiles.none { it.id == draft.profileId } ||
            isSyncedProfile(draft.profileId)
        ) return CapsuleSaveResult.Invalid
        val nowMillis = System.currentTimeMillis()
        val proposedCapsule = if (existing == null) {
            SiteCapsuleRules.create(
                draft = draft,
                id = UUID.randomUUID().toString(),
                nowMillis = nowMillis,
                multiProfileSupported = isProfileIsolationSupported,
            )
        } else {
            SiteCapsuleRules.update(
                existing = existing,
                draft = draft,
                nowMillis = nowMillis,
                multiProfileSupported = isProfileIsolationSupported,
            )
        } ?: return CapsuleSaveResult.Invalid
        if (existing != null && existing.profileId != proposedCapsule.profileId &&
            !BrowserSessionStore.clearCapsuleSession(activity, existing.id)
        ) return CapsuleSaveResult.Invalid
        val storedIcon = siteCapsuleIconStore.load(proposedCapsule.id)
        val storedSourceFavicon = siteCapsuleIconStore.loadSource(proposedCapsule.id)
        val storedCustomIcon = siteCapsuleIconStore.loadCustom(proposedCapsule.id)
        val customIconChanged = customIcon != null && runCatching {
            storedCustomIcon?.sameAs(customIcon) != true
        }.getOrDefault(true)
        if (
            customIconChanged &&
            !siteCapsuleIconStore.saveCustom(proposedCapsule.id, checkNotNull(customIcon))
        ) return CapsuleSaveResult.IconSaveFailed
        val iconCustomizationChanged = existing == null ||
            existing.iconMode != proposedCapsule.iconMode ||
            existing.iconEmoji != proposedCapsule.iconEmoji ||
            existing.iconColor != proposedCapsule.iconColor
        val capsule = proposedCapsule.copy(
            iconMode = CapsuleIconUpdateRules.resolveMode(
                requestedMode = proposedCapsule.iconMode,
                hasSourceFavicon = sourceFavicon != null || storedSourceFavicon != null,
                hasCustomIcon = customIcon != null || storedCustomIcon != null,
                hasRenderedIcon = storedIcon != null,
                customizationChanged = iconCustomizationChanged,
            ),
        )
        val updated = siteCapsules.filterNot { it.id == capsule.id } + capsule
        siteCapsules.clear()
        siteCapsules += SiteCapsuleRules.bounded(updated)
        siteCapsuleStore.save(siteCapsules)
        if (sourceFavicon != null) siteCapsuleIconStore.saveSource(capsule.id, sourceFavicon)
        val icon = when {
            capsule.iconMode == CapsuleIconMode.Custom -> {
                CapsuleIconRenderer.render(
                    name = capsule.name,
                    iconEmoji = capsule.iconEmoji,
                    iconColor = capsule.iconColor,
                    favicon = null,
                    customIcon = checkNotNull(customIcon ?: storedCustomIcon),
                )
            }
            capsule.iconMode == CapsuleIconMode.Favicon &&
                sourceFavicon == null && storedSourceFavicon == null &&
                storedIcon != null -> storedIcon
            else -> CapsuleIconRenderer.render(
                name = capsule.name,
                iconEmoji = capsule.iconEmoji,
                iconColor = capsule.iconColor,
                favicon = if (capsule.iconMode == CapsuleIconMode.Favicon) {
                    sourceFavicon ?: storedSourceFavicon
                } else {
                    null
                },
            )
        }
        siteCapsuleIconStore.save(capsule.id, icon)
        return if (existing == null) {
            if (!capsuleShortcuts.isPinningSupported()) {
                CapsuleSaveResult.PinningUnsupported
            } else if (capsuleShortcuts.requestPin(capsule, icon)) {
                CapsuleSaveResult.PinRequested
            } else {
                CapsuleSaveResult.PinRequestFailed
            }
        } else if (!capsuleShortcuts.isPinned(capsule)) {
            if (!capsuleShortcuts.isPinningSupported()) {
                CapsuleSaveResult.PinningUnsupported
            } else if (capsuleShortcuts.requestPin(capsule, icon)) {
                CapsuleSaveResult.PinRequested
            } else {
                CapsuleSaveResult.PinRequestFailed
            }
        } else {
            if (capsuleShortcuts.update(capsule, icon)) {
                CapsuleSaveResult.Updated
            } else {
                CapsuleSaveResult.UpdateFailed
            }
        }
    }

    /** A deliberate re-pin targets the current launcher, not the combined pinned-shortcut inventory. */
    internal fun requestSiteCapsulePin(capsuleId: String): CapsulePinResult {
        val capsule = siteCapsules.firstOrNull { it.id == capsuleId } ?: return CapsulePinResult.Unavailable
        if (capsule.profileId in lockedProfileIds || profiles.none { it.id == capsule.profileId } ||
            isSyncedProfile(capsule.profileId)
        ) return CapsulePinResult.Unavailable
        return runCatching {
            if (!capsuleShortcuts.isPinningSupported()) {
                CapsulePinResult.Unsupported
            } else {
                val icon = siteCapsuleIconStore.load(capsule.id) ?: CapsuleIconRenderer.render(
                    name = capsule.name,
                    iconEmoji = capsule.iconEmoji,
                    iconColor = capsule.iconColor,
                    favicon = null,
                )
                if (capsuleShortcuts.requestPin(capsule, icon)) {
                    CapsulePinResult.Requested
                } else {
                    CapsulePinResult.Failed
                }
            }
        }.getOrDefault(CapsulePinResult.Failed)
    }

    fun deleteSiteCapsule(capsuleId: String, deleteDedicatedProfileConfirmed: Boolean): Boolean {
        val capsule = siteCapsules.firstOrNull { it.id == capsuleId } ?: return false
        if (capsule.profileId in lockedProfileIds) return false
        val remaining = siteCapsules.filterNot { it.id == capsuleId }
        val plan = CapsuleDeletionRules.plan(
            capsule = capsule,
            remainingCapsules = remaining,
            deleteDedicatedProfileConfirmed = deleteDedicatedProfileConfirmed,
        )
        if (plan.deleteDedicatedProfile) {
            if (profiles.size == 1 && profiles.single().id != DEFAULT_PROFILE_ID) {
                profiles += DEFAULT_BROWSER_PROFILE
            }
            if (!deleteProfile(capsule.profileId, capsuleId)) return false
        }
        return finishSiteCapsuleDeletion(capsuleId)
    }

    fun deleteSiteCapsuleAsync(
        capsuleId: String,
        deleteDedicatedProfileConfirmed: Boolean,
        onComplete: (Boolean) -> Unit,
    ) {
        val capsule = siteCapsules.firstOrNull { it.id == capsuleId }
        if (capsule == null) {
            onComplete(false)
            return
        }
        if (capsule.profileId in lockedProfileIds) {
            onComplete(false)
            return
        }
        val plan = CapsuleDeletionRules.plan(
            capsule = capsule,
            remainingCapsules = siteCapsules.filterNot { it.id == capsuleId },
            deleteDedicatedProfileConfirmed = deleteDedicatedProfileConfirmed,
        )
        if (!plan.deleteDedicatedProfile) {
            onComplete(finishSiteCapsuleDeletion(capsuleId))
            return
        }
        if (profiles.size == 1 && profiles.single().id != DEFAULT_PROFILE_ID) {
            profiles += DEFAULT_BROWSER_PROFILE
        }
        deleteProfileAsync(capsule.profileId, capsuleId) { deleted ->
            onComplete(deleted && finishSiteCapsuleDeletion(capsuleId))
        }
    }

    private fun finishSiteCapsuleDeletion(capsuleId: String): Boolean {
        val capsule = siteCapsules.firstOrNull { it.id == capsuleId } ?: return false
        if (capsule.profileId in lockedProfileIds) return false
        if (!BrowserSessionStore.clearCapsuleSession(activity, capsuleId)) return false
        val remaining = siteCapsules.filterNot { it.id == capsuleId }
        if (activeCapsuleId == capsuleId) leaveSiteCapsule()
        capsuleTabIds.remove(capsuleId)
        siteCapsules.clear()
        siteCapsules += remaining
        siteCapsuleStore.save(siteCapsules)
        siteCapsuleIconStore.delete(capsuleId)
        capsuleShortcuts.disable(capsule, activity.getString(R.string.capsule_shortcut_deleted))
        return true
    }

    fun siteCapsuleSourceIcon(capsuleId: String): Bitmap? {
        val capsule = siteCapsules.firstOrNull { it.id == capsuleId } ?: return null
        if (capsule.profileId in lockedProfileIds) return null
        return siteCapsuleIconStore.loadSource(capsuleId)
    }

    fun siteCapsuleCustomIcon(capsuleId: String): Bitmap? {
        val capsule = siteCapsules.firstOrNull { it.id == capsuleId } ?: return null
        if (capsule.profileId in lockedProfileIds) return null
        return siteCapsuleIconStore.loadCustom(capsuleId)
    }

    fun siteCapsuleRenderedIcon(capsuleId: String): Bitmap? = siteCapsuleIconStore.load(capsuleId)

    internal fun refreshToppingCatalog() {
        val generation = ++toppingCatalogRefreshGeneration
        isToppingCatalogLoading = true
        toppingCatalogRepository.refresh { result ->
            if (destroyed || generation != toppingCatalogRefreshGeneration) return@refresh
            isToppingCatalogLoading = false
            toppingCatalogResult = result
        }
    }

    internal fun setToppingEnabled(
        toppingId: String,
        enabled: Boolean,
        onComplete: (Boolean) -> Unit = {},
    ) {
        val entry = toppingCatalogEntry(toppingId)
        if (entry == null || toppingId in busyToppingIds) {
            onComplete(false)
            return
        }
        val scriptId = ToppingCatalogRules.stableScriptId(toppingId)
        val installed = userScripts.firstOrNull { script -> script.id == scriptId }
        if (installed != null) {
            busyToppingIds += toppingId
            setUserScriptEnabled(scriptId, enabled) { saved ->
                busyToppingIds.remove(toppingId)
                onComplete(saved)
            }
            return
        }
        if (!enabled) {
            onComplete(true)
            return
        }
        downloadAndSaveTopping(entry = entry, preserveEnabled = false, onComplete = onComplete)
    }

    internal fun updateTopping(
        toppingId: String,
        onComplete: (Boolean) -> Unit = {},
    ) {
        val entry = toppingCatalogEntry(toppingId)
        val installed = userScripts.any { script ->
            script.id == ToppingCatalogRules.stableScriptId(toppingId)
        }
        if (entry == null || !installed || toppingId in busyToppingIds) {
            onComplete(false)
            return
        }
        downloadAndSaveTopping(entry = entry, preserveEnabled = true, onComplete = onComplete)
    }

    private fun toppingCatalogEntry(id: String): ToppingCatalogEntry? {
        val catalog = when (val result = toppingCatalogResult) {
            is ToppingCatalogRefreshResult.Fresh -> result.catalog
            is ToppingCatalogRefreshResult.Cached -> result.catalog
            is ToppingCatalogRefreshResult.Error,
            null,
            -> return null
        }
        return catalog.toppings.firstOrNull { entry -> entry.id == id }
    }

    private fun downloadAndSaveTopping(
        entry: ToppingCatalogEntry,
        preserveEnabled: Boolean,
        onComplete: (Boolean) -> Unit,
    ) {
        busyToppingIds += entry.id
        toppingCatalogRepository.download(entry) { result ->
            if (destroyed) return@download
            val downloaded = (result as? ToppingDownloadResult.Accepted)?.script
            if (downloaded == null) {
                busyToppingIds.remove(entry.id)
                onComplete(false)
                return@download
            }
            val existing = userScripts.firstOrNull { script -> script.id == downloaded.id }
            val script = downloaded.copy(
                enabled = if (preserveEnabled) existing?.enabled ?: true else true,
                allowedFrameScope = existing?.allowedFrameScope
                    ?.restrictedTo(downloaded.declaredFrameScope)
                    ?: downloaded.declaredFrameScope,
            )
            userScriptRepository.resolveDependencies(script) { resolution ->
                mainHandler.post {
                    if (destroyed) return@post
                    val resolved = (resolution as? UserScriptDependencyResolution.Resolved)?.script
                    if (resolved == null) {
                        busyToppingIds.remove(entry.id)
                        onComplete(false)
                        return@post
                    }
                    val proposed = userScripts.toMutableList()
                    val index = proposed.indexOfFirst { candidate -> candidate.id == resolved.id }
                    if (index >= 0) proposed[index] = resolved else proposed += resolved
                    if (!UserScriptRules.isWithinCollectionBounds(proposed)) {
                        busyToppingIds.remove(entry.id)
                        onComplete(false)
                        return@post
                    }
                    commitUserScripts(proposed) { persisted ->
                        busyToppingIds.remove(entry.id)
                        onComplete(persisted)
                    }
                }
            }
        }
    }

    private fun isRegularUserscriptManagerContext(): Boolean =
        usesGeckoEngine && capsuleWindowId == null && activeCapsuleId == null &&
            externalLinkPreviewState == null && !selectedTab.isIncognito

    private fun handledByUserscriptManager(tabId: String): Boolean =
        GeckoUserscriptManagerRules.handlesInstall(
            gecko = isRegularUserscriptManagerContext(),
            tabId = tabId,
            selectedTabId = selectedTabId,
            isPrivate = selectedTab.isIncognito,
            actions = firefoxExtensionActions,
        )

    private fun beginGreasyForkInstall(tabId: String, url: String) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val prompt = GreasyForkInstallPrompt(
            tabId = tabId,
            stage = if (tab.isIncognito) {
                GreasyForkInstallStage.PrivateBlocked
            } else {
                GreasyForkInstallStage.Loading
            },
        )
        greasyForkInstallPrompt = prompt
        if (tab.isIncognito) return
        val onDownloaded: (GreasyForkDownloadResult) -> Unit = { result ->
            mainHandler.post {
                if (destroyed || greasyForkInstallPrompt !== prompt) return@post
                if (tabs.none { it.id == tabId }) {
                    greasyForkInstallPrompt = null
                    return@post
                }
                val stage = when (result) {
                    is GreasyForkDownloadResult.Success -> GreasyForkInstallStage.Review(result.script)
                    GreasyForkDownloadResult.InvalidUrl,
                    GreasyForkDownloadResult.Network,
                    -> GreasyForkInstallStage.Failed(GreasyForkInstallError.Network)
                    GreasyForkDownloadResult.TooLarge ->
                        GreasyForkInstallStage.Failed(GreasyForkInstallError.TooLarge)
                    GreasyForkDownloadResult.InvalidUtf8 ->
                        GreasyForkInstallStage.Failed(GreasyForkInstallError.InvalidUtf8)
                    is GreasyForkDownloadResult.InvalidScript -> GreasyForkInstallStage.Failed(
                        if (result.reason == UserScriptRejectionReason.PrivilegedGrant) {
                            GreasyForkInstallError.UnsupportedGrant
                        } else {
                            GreasyForkInstallError.InvalidScript
                        },
                    )
                }
                greasyForkInstallPrompt = prompt.copy(stage = stage)
            }
        }
        val testDownload = greasyForkDownloadForTesting
        if (testDownload != null) testDownload(url, onDownloaded)
        else userScriptRepository.downloadGreasyForkScript(url, onDownloaded)
    }

    internal fun dismissGreasyForkInstall() {
        greasyForkInstallPrompt = null
    }

    internal fun confirmGreasyForkInstall() {
        val prompt = greasyForkInstallPrompt ?: return
        val review = prompt.stage as? GreasyForkInstallStage.Review ?: return
        if (review.isSaving || selectedTabId != prompt.tabId ||
            tabs.none { it.id == prompt.tabId && !it.isIncognito }
        ) return
        val saving = prompt.copy(stage = review.copy(isSaving = true))
        greasyForkInstallPrompt = saving
        val installed = userScripts.firstOrNull { it.source == review.script.source }
        if (installed != null) {
            setUserScriptEnabled(installed.id, true) { enabled ->
                if (greasyForkInstallPrompt !== saving) return@setUserScriptEnabled
                greasyForkInstallPrompt = saving.copy(
                    stage = if (enabled) GreasyForkInstallStage.Installed
                    else GreasyForkInstallStage.Failed(GreasyForkInstallError.SaveFailed),
                )
            }
            return
        }
        saveUserScript(id = null, source = review.script.source) { outcome ->
            if (greasyForkInstallPrompt !== saving) return@saveUserScript
            greasyForkInstallPrompt = saving.copy(
                stage = when (outcome) {
                    UserScriptSaveOutcome.Saved -> GreasyForkInstallStage.Installed
                    is UserScriptSaveOutcome.DependencyFailed ->
                        GreasyForkInstallStage.Failed(GreasyForkInstallError.DependencyFailed)
                    else -> GreasyForkInstallStage.Failed(GreasyForkInstallError.SaveFailed)
                },
            )
        }
    }

    internal fun saveUserScript(
        id: String?,
        source: String,
        onComplete: (UserScriptSaveOutcome) -> Unit,
    ) {
        val existing = id?.let { candidate -> userScripts.firstOrNull { it.id == candidate } }
        if (id != null && existing == null) {
            onComplete(UserScriptSaveOutcome.Missing)
            return
        }
        if (existing == null && userScripts.size >= UserScriptParser.MAX_SCRIPTS) {
            onComplete(UserScriptSaveOutcome.LimitReached)
            return
        }
        val result = UserScriptParser.parse(
            id = existing?.id ?: UUID.randomUUID().toString(),
            source = source,
            enabled = existing?.enabled ?: true,
            updatedAtMillis = System.currentTimeMillis(),
        )
        val script = when (result) {
            is UserScriptParseResult.Accepted -> result.script.copy(
                allowedFrameScope = existing?.allowedFrameScope
                    ?.restrictedTo(result.script.declaredFrameScope)
                    ?: result.script.declaredFrameScope,
            )
            is UserScriptParseResult.Rejected -> {
                onComplete(UserScriptSaveOutcome.Rejected(result.reason))
                return
            }
        }
        userScriptRepository.resolveDependencies(script) { resolution ->
            mainHandler.post {
                if (destroyed) return@post
                val resolved = when (resolution) {
                    is UserScriptDependencyResolution.Resolved -> resolution.script
                    is UserScriptDependencyResolution.Failed -> {
                        onComplete(UserScriptSaveOutcome.DependencyFailed(resolution.reason))
                        return@post
                    }
                }
                val proposed = userScripts.toMutableList()
                val index = proposed.indexOfFirst { it.id == resolved.id }
                if (index >= 0) proposed[index] = resolved else proposed += resolved
                if (!UserScriptRules.isWithinCollectionBounds(proposed)) {
                    onComplete(UserScriptSaveOutcome.LimitReached)
                    return@post
                }
                commitUserScripts(proposed) { persisted ->
                    onComplete(
                        if (persisted) {
                            UserScriptSaveOutcome.Saved
                        } else {
                            UserScriptSaveOutcome.PersistenceFailed
                        },
                    )
                }
            }
        }
    }

    internal fun setUserScriptEnabled(
        id: String,
        enabled: Boolean,
        onComplete: (Boolean) -> Unit = {},
    ) {
        val index = userScripts.indexOfFirst { it.id == id }
        if (index < 0 || userScripts[index].enabled == enabled) {
            onComplete(index >= 0)
            return
        }
        val proposed = userScripts.toMutableList()
        proposed[index] = proposed[index].copy(
            enabled = enabled,
            updatedAtMillis = System.currentTimeMillis(),
        )
        if (!UserScriptRules.isWithinCollectionBounds(proposed)) {
            onComplete(false)
            return
        }
        commitUserScripts(proposed = proposed, onComplete = onComplete)
    }

    internal fun setUserScriptFrameScope(
        id: String,
        allowedFrameScope: ToppingFrameScope,
        onComplete: (Boolean) -> Unit = {},
    ) {
        val index = userScripts.indexOfFirst { it.id == id }
        val script = userScripts.getOrNull(index)
        if (script == null || !allowedFrameScope.isWithin(script.declaredFrameScope)) {
            onComplete(false)
            return
        }
        if (script.allowedFrameScope == allowedFrameScope) {
            onComplete(true)
            return
        }
        val proposed = userScripts.toMutableList()
        proposed[index] = script.copy(
            allowedFrameScope = allowedFrameScope,
            updatedAtMillis = System.currentTimeMillis(),
        )
        commitUserScripts(proposed = proposed, onComplete = onComplete)
    }

    internal fun deleteUserScript(id: String, onComplete: (Boolean) -> Unit = {}) {
        if (userScripts.none { it.id == id }) {
            onComplete(false)
            return
        }
        commitUserScripts(
            proposed = userScripts.filterNot { it.id == id },
            onComplete = onComplete,
            onPersisted = { browserEngineSessionFactory.clearToppingValues(id) },
        )
    }

    private fun commitUserScripts(
        proposed: List<UserScript>,
        onPersisted: () -> Unit = {},
        onComplete: (Boolean) -> Unit,
    ) {
        if (userScriptMutationPending) {
            onComplete(false)
            return
        }
        userScriptMutationPending = true
        val snapshot = proposed.toList()
        userScriptRepository.save(snapshot) { persisted ->
            if (persisted) onPersisted()
            mainHandler.post {
                if (destroyed) return@post
                userScriptMutationPending = false
                if (persisted) {
                    userScripts.clear()
                    userScripts += snapshot
                    browserEngineSessionFactory.reconcileToppings(snapshot)
                }
                onComplete(persisted)
            }
        }
    }

    private fun reassignSiteCapsules(
        sourceProfileId: String,
        fallbackProfile: BrowserProfile,
        excludedCapsuleId: String? = null,
    ): Boolean {
        val affected = siteCapsules.filter {
            it.profileId == sourceProfileId && it.id != excludedCapsuleId
        }
        if (affected.isEmpty()) return true
        if (affected.any { !BrowserSessionStore.clearCapsuleSession(activity, it.id) }) return false
        val nowMillis = System.currentTimeMillis()
        val replacements = affected.associate { capsule ->
            capsule.id to capsule.copy(
                profileId = fallbackProfile.id,
                ownsDedicatedProfile = false,
                isolatedStorageRequested = false,
                updatedAtMillis = nowMillis,
            )
        }
        siteCapsules.replaceAll { capsule -> replacements[capsule.id] ?: capsule }
        siteCapsuleStore.save(siteCapsules)
        replacements.values.forEach { capsule ->
            val icon = if (capsule.iconMode == CapsuleIconMode.ProfileFallback) {
                CapsuleIconRenderer.render(
                    name = capsule.name,
                    iconEmoji = capsule.iconEmoji,
                    iconColor = capsule.iconColor,
                    favicon = null,
                )
            } else {
                siteCapsuleIconStore.load(capsule.id) ?: CapsuleIconRenderer.render(
                    name = capsule.name,
                    iconEmoji = capsule.iconEmoji,
                    iconColor = capsule.iconColor,
                    favicon = null,
                )
            }
            siteCapsuleIconStore.save(capsule.id, icon)
            capsuleShortcuts.update(capsule, icon)
        }
        return true
    }

    fun hasTabCapacity(nowMillis: Long = System.currentTimeMillis()): Boolean =
        tabs.size - staleTabIds(nowMillis).size < MAX_TABS

    fun prepareTabCreation(
        targetProfileId: String = activeProfileId,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        pruneStaleTabs(nowMillis)
        val requiredTabCount = if (
            targetProfileId != activeProfileId && tabs.none { it.profileId == targetProfileId }
        ) {
            2
        } else {
            1
        }
        return tabs.size <= MAX_TABS - requiredTabCount
    }

    fun createTab(
        initialUrl: String = BLANK_URL,
        isIncognito: Boolean = selectedTab.isIncognito,
        openerTabId: String? = null,
        authorizeInitialExternalNavigation: Boolean = false,
        openedFromPageLink: Boolean = false,
        placeNextToOpener: Boolean = false,
    ): String {
        val nowMillis = System.currentTimeMillis()
        if (!prepareTabCreation(nowMillis = nowMillis)) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_tab_limit_reached, MAX_TABS),
                Toast.LENGTH_SHORT,
            ).show()
            return selectedTabId
        }
        if (activeCapsuleTabId != null) leaveSiteCapsule()
        clearPermissionActivity(selectedTabId)
        touchTab(selectedTabId, nowMillis)
        val resolvedUrl = if (initialUrl == BLANK_URL) {
            BLANK_URL
        } else {
            AddressResolver.resolve(
                input = initialUrl,
                searchEngine = searchEngine,
                searxngInstanceUrl = searxngSettings.instanceUrl,
                allowGeckoInternalPages = usesGeckoEngine,
            )
        }
        val tab = newTabState(
            url = resolvedUrl,
            nowMillis = nowMillis,
            isIncognito = isIncognito && !isSyncedProfile(activeProfileId),
            openerTabId = openerTabId,
        )
        if (authorizeInitialExternalNavigation) {
            ExternalNavigationGrantRules.start(
                url = resolvedUrl,
                nowElapsedRealtime = SystemClock.elapsedRealtime(),
            )?.let { grant ->
                pendingInitialExternalNavigationGrants[tab.id] = grant
            }
        }
        GeckoLogging.setPrivateBrowsingActive(
            active = tab.isIncognito || tabs.any(BrowserTab::isIncognito),
            owner = appLogPrivacyOwner,
        )
        AppLogging.setPrivateBrowsingActive(
            active = tab.isIncognito || tabs.any(BrowserTab::isIncognito),
            owner = appLogPrivacyOwner,
        )
        insertCreatedTab(tab, openerTabId, placeNextToOpener)
        inheritCurrentTabStack(tab, openerTabId ?: selectedTabId, placeNextToOpener)
        if (openedFromPageLink && openerTabId != null && BrowserUriPolicy.normalizeHttpUrl(initialUrl) != null) {
            createStackForLinkedTab(openerTabId, tab.id)
        }
        markSyncedTabPending(tab)
        updateSelectedTabId(tab.id)
        rememberSelectedTab(activeProfileId, tab.id)
        enqueueSyncedTab(tab.id)
        persist()
        return tab.id
    }

    private fun insertCreatedTab(tab: BrowserTab, openerTabId: String?, placeNextToOpener: Boolean) {
        if (placeNextToOpener) {
            tabs.add(TabReorderingRules.insertionIndexAfterOpener(tabs, tab, openerTabId), tab)
        } else {
            tabs += tab
        }
    }

    fun duplicateSelectedTab(): String? {
        val sourceTab = selectedTab
        if (sourceTab.url == BLANK_URL) return null
        val duplicateTabId = createTab(
            initialUrl = sourceTab.url,
            isIncognito = sourceTab.isIncognito,
        )
        return duplicateTabId.takeUnless { it == sourceTab.id }
    }

    fun createBackgroundTab(
        initialUrl: String,
        openerTabId: String? = null,
        isIncognito: Boolean? = null,
        transientPopup: Boolean = false,
        showContentActionFeedback: Boolean = true,
        openedFromPageLink: Boolean = false,
        placeNextToOpener: Boolean = false,
    ): String? {
        pruneStaleTabs()
        if (tabs.size >= MAX_TABS) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_tab_limit_reached, MAX_TABS),
                Toast.LENGTH_SHORT,
            ).show()
            return null
        }
        val openerTab = openerTabId?.let { id -> tabs.firstOrNull { tab -> tab.id == id } }
        val resolvedUrl = if (initialUrl == BLANK_URL) {
            BLANK_URL
        } else {
            AddressResolver.resolve(
                input = initialUrl,
                searchEngine = searchEngine,
                searxngInstanceUrl = searxngSettings.instanceUrl,
                allowGeckoInternalPages = usesGeckoEngine,
            )
        }
        val tab = newTabState(
            url = resolvedUrl,
            nowMillis = System.currentTimeMillis(),
            isIncognito = isIncognito ?: openerTab?.isIncognito ?: selectedTab.isIncognito,
            openerTabId = openerTabId,
            profileId = openerTab?.profileId ?: activeProfileId,
        )
        GeckoLogging.setPrivateBrowsingActive(
            active = tab.isIncognito || tabs.any(BrowserTab::isIncognito),
            owner = appLogPrivacyOwner,
        )
        AppLogging.setPrivateBrowsingActive(
            active = tab.isIncognito || tabs.any(BrowserTab::isIncognito),
            owner = appLogPrivacyOwner,
        )
        insertCreatedTab(tab, openerTabId, placeNextToOpener)
        inheritCurrentTabStack(tab, openerTabId ?: selectedTabId, placeNextToOpener)
        if (openedFromPageLink && openerTabId != null && BrowserUriPolicy.normalizeHttpUrl(initialUrl) != null) {
            createStackForLinkedTab(openerTabId, tab.id)
        }
        if (!transientPopup) {
            markSyncedTabPending(tab)
            enqueueSyncedTab(tab.id)
        }
        if (transientPopup) transientPopupTabIds += tab.id
        persist()
        if (!transientPopup && showContentActionFeedback) {
            contentActions.requestAddressBarPulse()
            contentActions.dismiss()
        }
        return tab.id
    }

    fun openBlockedPopup(token: Long) {
        val offer = blockedPopupOffer?.takeIf { it.token == token } ?: return
        val tab = tabs.firstOrNull { it.id == offer.popupTabId } ?: run {
            blockedPopupOffer = null
            return
        }
        val view = browserEngineSessions[tab.id] ?: run {
            blockedPopupOffer = null
            closeTab(tab.id)
            return
        }
        if (tab.profileId != activeProfileId || tab.profileId in lockedProfileIds) {
            requestProfileSelection(tab.profileId) { selected ->
                if (selected) openBlockedPopup(token)
            }
            return
        }
        blockedPopupOffer = null
        transientPopupTabIds.remove(tab.id)
        if (!FederatedLoginRules.isProviderNavigation(offer.targetUrl)) {
            federatedLoginCompatibilityTabIds.remove(tab.id)
        }
        updateTab(tab.id) { current ->
            current.copy(
                url = offer.targetUrl,
                isLoading = true,
                progress = 0,
                error = null,
                failureKind = null,
                httpStatusCode = null,
            )
        }
        tabs.firstOrNull { it.id == tab.id }?.let(::markSyncedTabPending)
        scheduleSyncedTabNavigation(tab.id)
        loadGeckoWithPrivacy(tab.id, view, offer.targetUrl)
        selectTab(tab.id)
    }

    fun dismissBlockedPopup(token: Long) {
        val offer = blockedPopupOffer?.takeIf { it.token == token } ?: return
        blockedPopupOffer = null
        closeTab(offer.popupTabId)
    }

    fun showFederatedLoginOptions(token: Long) {
        val offer = federatedLoginOffer?.takeIf { it.token == token } ?: return
        if (!isCurrentFederatedLoginOffer(offer)) {
            federatedLoginOffer = null
            return
        }
        federatedLoginOffer = offer.copy(showDialog = true)
    }

    fun respondToFederatedLoginOffer(
        token: Long,
        choice: FederatedLoginPromptChoice,
    ) {
        val offer = federatedLoginOffer?.takeIf { it.token == token } ?: return
        federatedLoginOffer = null
        if (choice == FederatedLoginPromptChoice.Deny || !isCurrentFederatedLoginOffer(offer)) {
            return
        }
        if (choice == FederatedLoginPromptChoice.AllowForProfile && offer.isPrivate) return
        updateSitePrivacyOverrides(
            tabId = offer.tabId,
            persistently = choice == FederatedLoginPromptChoice.AllowForProfile,
        ) { current, _ ->
            current.copy(thirdPartyLoginAllowed = true)
        }
    }

    fun revokeFederatedLoginCompatibility(tabId: String): Boolean =
        updateSitePrivacyOverrides(tabId) { current, _ ->
            current.copy(thirdPartyLoginAllowed = null)
        }

    fun showCaptchaCompatibilityOptions(token: Long) {
        val offer = captchaCompatibilityOffer?.takeIf { it.token == token } ?: return
        if (!isCurrentCaptchaCompatibilityOffer(offer)) {
            captchaCompatibilityOffer = null
            return
        }
        captchaCompatibilityOffer = offer.copy(showDialog = true)
    }

    fun respondToCaptchaCompatibilityOffer(
        token: Long,
        choice: CaptchaCompatibilityPromptChoice,
    ) {
        val offer = captchaCompatibilityOffer?.takeIf { it.token == token } ?: return
        captchaCompatibilityOffer = null
        if (choice == CaptchaCompatibilityPromptChoice.Deny ||
            !isCurrentCaptchaCompatibilityOffer(offer)
        ) return
        if (choice == CaptchaCompatibilityPromptChoice.AllowForProfile && offer.isPrivate) return
        updateSitePrivacyOverrides(
            tabId = offer.tabId,
            persistently = choice == CaptchaCompatibilityPromptChoice.AllowForProfile,
        ) { current, _ ->
            current.copy(captchaCompatibilityAllowed = true)
        }
    }

    fun allowThirdPartyCookiesForTab(tabId: String, expectedHost: String): Boolean {
        if (selectedTabId != tabId || !workerSettings.blockThirdPartyCookies) return false
        val state = siteProtectionState(tabId)
        if (state.host != expectedHost || state.isPaused ||
            state.thirdPartyLoginAllowed || state.captchaCompatibilityAllowed
        ) return false
        return updateSitePrivacyOverrides(tabId, persistently = false) { current, _ ->
            current.copy(captchaCompatibilityAllowed = true)
        }
    }

    fun revokeThirdPartyCookieCompatibility(tabId: String): Boolean =
        updateSitePrivacyOverrides(tabId) { current, _ ->
            current.copy(
                thirdPartyLoginAllowed = null,
                captchaCompatibilityAllowed = null,
            )
        }

    fun createProfile(emoji: String, isolationEnabled: Boolean = false): String? {
        if (!profilesEnabled) return null
        if (localProfiles.size >= MAX_PROFILES) {
            Toast.makeText(
                activity,
                activity.resources.getQuantityString(
                    R.plurals.toast_profile_limit_reached,
                    MAX_PROFILES,
                    MAX_PROFILES,
                ),
                Toast.LENGTH_SHORT,
            ).show()
            return null
        }
        if (tabs.size >= MAX_TABS) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_tab_limit_reached, MAX_TABS),
                Toast.LENGTH_SHORT,
            ).show()
            return null
        }
        val profile = BrowserProfileRules.create(
            draft = BrowserProfileDraft(
                emoji = emoji,
                isolationRequested = isolationEnabled,
            ),
            profileId = UUID.randomUUID().toString(),
            isolationSupported = isProfileIsolationSupported,
        ) ?: return null
        dismissClosedTabUndo()
        val previousTabId = selectedTabId
        clearPermissionActivity(previousTabId)
        touchTab(previousTabId, System.currentTimeMillis())
        profiles += profile
        activeProfileId = profile.id
        refreshActiveProfileWallpaper()
        val tab = newTabState()
        tabs += tab
        updateSelectedTabId(tab.id)
        rememberSelectedTab(profile.id, tab.id)
        persist()
        return profile.id
    }

    fun selectProfile(profileId: String): Boolean {
        if (!profilesEnabled) return false
        if (profileId == activeProfileId || profiles.none { it.id == profileId }) return false
        profiles.firstOrNull { it.id == profileId && it.syncProvider == SyncProvider.Mozilla }
            ?.syncedDeviceId?.let { viewedMozillaDeviceId = it; return true }
        if (profileId in lockedProfileIds) return false
        return selectProfileNow(profileId)
    }

    fun requestProfileSelection(profileId: String, onComplete: (Boolean) -> Unit): Boolean {
        if (destroyed) return false
        if (profiles.none { profile -> profile.id == profileId }) {
            mainHandler.post { if (!destroyed) onComplete(false) }
            return true
        }
        if (profileId == activeProfileId) {
            if (!isActiveProfileLocked) {
                mainHandler.post { if (!destroyed) onComplete(true) }
            } else {
                if (!isProfileProtectionSupported || profileAuthenticationInFlight) {
                    mainHandler.post { if (!destroyed) onComplete(false) }
                    return true
                }
                requestProfileAuthentication(ProfileAuthenticationPurpose.Unlock) { authenticated ->
                    if (authenticated) unlockProfile(profileId)
                    onComplete(authenticated)
                }
            }
            return true
        }
        if (!profilesEnabled) {
            mainHandler.post { if (!destroyed) onComplete(false) }
            return true
        }
        profiles.firstOrNull { it.id == profileId && it.syncProvider == SyncProvider.Mozilla }
            ?.syncedDeviceId?.let { deviceId ->
                viewedMozillaDeviceId = deviceId
                mainHandler.post { if (!destroyed) onComplete(true) }
                return true
            }
        if (profileId !in lockedProfileIds) {
            val selected = selectProfileNow(profileId)
            mainHandler.post { if (!destroyed) onComplete(selected) }
            return true
        }
        if (!isProfileProtectionSupported || profileAuthenticationInFlight) {
            mainHandler.post { if (!destroyed) onComplete(false) }
            return true
        }
        requestProfileAuthentication(ProfileAuthenticationPurpose.Unlock) { authenticated ->
            if (!authenticated) {
                onComplete(false)
                return@requestProfileAuthentication
            }
            unlockProfile(profileId)
            onComplete(selectProfileNow(profileId))
        }
        return true
    }

    fun requestProfileAccess(
        profileId: String,
        isRequestCurrent: () -> Boolean = { true },
        onComplete: (Boolean) -> Unit,
    ): Boolean {
        if (destroyed) return false
        if (profiles.none { profile -> profile.id == profileId }) {
            mainHandler.post { if (!destroyed) onComplete(false) }
            return true
        }
        if (profileId !in lockedProfileIds) {
            mainHandler.post { if (!destroyed) onComplete(isRequestCurrent()) }
            return true
        }
        requestProfileAuthentication(ProfileAuthenticationPurpose.Unlock) { authenticated ->
            if (!authenticated || !isRequestCurrent() ||
                profiles.none { profile -> profile.id == profileId }
            ) {
                onComplete(false)
                return@requestProfileAuthentication
            }
            unlockProfile(profileId)
            onComplete(profileId !in lockedProfileIds)
        }
        return true
    }

    private fun selectProfileNow(profileId: String): Boolean {
        if (!profilesEnabled) return false
        if (profileId == activeProfileId || profiles.none { it.id == profileId }) return false
        if (profiles.any { it.id == profileId && it.syncProvider == SyncProvider.Mozilla }) return false
        dismissClosedTabUndo()
        val previousTabId = selectedTabId
        clearPermissionActivity(previousTabId)
        touchTab(previousTabId, System.currentTimeMillis())
        rememberSelectedTab(activeProfileId, previousTabId)
        activeProfileId = profileId
        refreshActiveProfileWallpaper()
        releaseActiveProfileTabSwitcherWallpaper()
        val profile = profiles.first { it.id == profileId }
        val targetTab = profile.selectedTabId
            ?.let { tabId -> tabs.firstOrNull { it.id == tabId && it.profileId == profileId } }
            ?: activeTabs.maxByOrNull(BrowserTab::lastAccessedAt)
            ?: newTabState().also(tabs::add)
        updateSelectedTabId(targetTab.id)
        touchTab(targetTab.id, System.currentTimeMillis())
        rememberSelectedTab(profileId, targetTab.id)
        persist()
        return true
    }

    fun retryActiveProfileAuthentication() {
        if (!isActiveProfileLocked) return
        requestProfileAuthentication(ProfileAuthenticationPurpose.Unlock) { authenticated ->
            if (authenticated) unlockProfile(activeProfileId)
        }
    }

    fun leaveLockedProfile(): Boolean {
        if (!isActiveProfileLocked) return false
        val targetProfileId = profiles.firstOrNull { profile ->
            profile.id != activeProfileId && profile.syncProvider != SyncProvider.Mozilla &&
                profile.id !in lockedProfileIds
        }?.id ?: return false
        if (!profilesEnabled) {
            profilesEnabled = true
            store.saveProfilesEnabled(true)
        }
        return selectProfileNow(targetProfileId)
    }

    fun updateProfileProtection(
        profileId: String,
        protection: ProfileProtection?,
        onComplete: (Boolean) -> Unit = {},
    ) {
        val index = profiles.indexOfFirst { profile -> profile.id == profileId }
        if (index < 0) {
            onComplete(false)
            return
        }
        val current = profiles[index]
        val candidate = BrowserProfileRules.updateProtection(
            profile = current,
            protection = protection,
            protectionSupported = isProfileProtectionSupported,
        )
        if (candidate == null) {
            onComplete(false)
            return
        }
        requestProfileAuthentication(ProfileAuthenticationPurpose.Configure) { authenticated ->
            if (!authenticated) {
                onComplete(false)
                return@requestProfileAuthentication
            }
            val currentIndex = profiles.indexOfFirst { profile -> profile.id == profileId }
            if (currentIndex < 0 || profiles[currentIndex] != current || destroyed) {
                onComplete(false)
                return@requestProfileAuthentication
            }
            profiles[currentIndex] = candidate
            if (candidate.protection == null) {
                lockedProfileIds -= profileId
                ProfileProtectionSession.forget(profileId)
            } else {
                unlockProfile(profileId)
            }
            persist()
            onComplete(true)
        }
    }

    fun authenticateProtectedProfilesForExport(onComplete: (Boolean) -> Unit) {
        if (!hasProtectedProfiles) {
            onComplete(true)
            return
        }
        requestProfileAuthentication(ProfileAuthenticationPurpose.Export, onComplete)
    }

    private fun requestProfileAuthentication(
        purpose: ProfileAuthenticationPurpose,
        onComplete: (Boolean) -> Unit,
    ) {
        if (!isProfileProtectionSupported || profileAuthenticationInFlight || destroyed) {
            onComplete(false)
            return
        }
        profileAuthenticationInFlight = true
        val lockGeneration = profileLockGeneration
        authenticateProfile(purpose) { authenticated ->
            profileAuthenticationInFlight = false
            onComplete(
                authenticated && !destroyed && lockGeneration == profileLockGeneration,
            )
        }
    }

    private fun unlockProfile(profileId: String) {
        val isProtected = profiles.any { profile ->
            profile.id == profileId && profile.protection != null
        }
        if (!isProtected) return
        ProfileProtectionSession.unlock(profileId)
        lockedProfileIds -= profileId
        engineViewRevision++
        if (profileId == activeProfileId && isActivityResumed) {
            if (externalLinkPreviewState == null) {
                browserEngineSessions[selectedTabId]?.setActive(true)
            }
            externalLinkPreviewRuntime?.geckoBinding?.session?.setActive(true)
            retryExternalNavigationRollbackAfterResume()
            scheduleSelectedAddressBarAutoDockProbe()
        }
    }

    fun updateProfileEmoji(profileId: String, emoji: String): Boolean {
        if (profileId in lockedProfileIds) return false
        val index = profiles.indexOfFirst { it.id == profileId }
        if (index < 0) return false
        val updatedProfile = BrowserProfileRules.updateEmoji(
            profile = profiles[index],
            emoji = emoji,
        ) ?: return false
        profiles[index] = updatedProfile
        persist()
        return true
    }

    fun updateProfileWallpaper(
        profileId: String,
        wallpaperTarget: ProfileWallpaperTarget,
        wallpaper: ProfileWallpaper?,
    ): Boolean {
        if (isSyncedProfile(profileId) || profileId in lockedProfileIds) return false
        val index = profiles.indexOfFirst { it.id == profileId }
        if (index < 0) return false
        profiles[index] = profiles[index].withWallpaper(
            target = wallpaperTarget,
            wallpaper = wallpaper?.let(ProfileWallpaperRules::sanitize),
        )
        persist()
        return true
    }

    fun releaseActiveProfileWallpaperForEditing(profileId: String) {
        if (profileId != activeProfileId) return
        profileWallpaperLoadGeneration += 1
        profileTabSwitcherWallpaperLoadGeneration += 1
        activeProfileWallpaperBitmap = null
        activeProfileTabSwitcherWallpaperBitmap = null
    }

    fun restoreActiveProfileWallpapersAfterEditing() {
        refreshActiveProfileWallpaper()
        loadActiveProfileTabSwitcherWallpaper()
    }

    private fun refreshActiveProfileWallpaper() {
        val profile = localProfiles.firstOrNull { it.id == activeProfileId }
        val wallpaper = profile?.newTabWallpaper
        val profileId = profile?.id
        val generation = ++profileWallpaperLoadGeneration
        activeProfileWallpaperBitmap = null
        if (uiMemoryTrimmed || profileId == null || wallpaper == null) return
        profileWallpaperExecutor.execute {
            val loaded = profileWallpaperStore.load(profileId, ProfileWallpaperTarget.NewTab)
            mainHandler.post {
                if (
                    destroyed ||
                    generation != profileWallpaperLoadGeneration ||
                    activeProfileId != profileId
                ) {
                    loaded?.recycle()
                    return@post
                }
                if (loaded != null) {
                    activeProfileWallpaperBitmap = loaded
                    return@post
                }
                val index = profiles.indexOfFirst { candidate -> candidate.id == profileId }
                if (index >= 0 && profiles[index].newTabWallpaper == wallpaper) {
                    profiles[index] = profiles[index].copy(newTabWallpaper = null)
                    persist()
                }
            }
        }
    }

    fun loadActiveProfileTabSwitcherWallpaper(onReady: () -> Unit = {}) {
        isProfileTabSwitcherWallpaperRequested = true
        val profile = localProfiles.firstOrNull { it.id == activeProfileId }
        val wallpaper = profile?.tabSwitcherWallpaper
        val profileId = profile?.id
        val generation = ++profileTabSwitcherWallpaperLoadGeneration
        activeProfileTabSwitcherWallpaperBitmap = null
        if (uiMemoryTrimmed || profileId == null || wallpaper == null) {
            onReady()
            return
        }
        pendingTabSwitcherWallpaperCallbacks[generation] = onReady
        profileWallpaperExecutor.execute {
            val loaded = profileWallpaperStore.load(
                profileId,
                ProfileWallpaperTarget.TabSwitcher,
            )
            mainHandler.post {
                val readyCallback = pendingTabSwitcherWallpaperCallbacks.remove(generation)
                if (
                    destroyed ||
                    generation != profileTabSwitcherWallpaperLoadGeneration ||
                    activeProfileId != profileId
                ) {
                    loaded?.recycle()
                    return@post
                }
                if (loaded != null) {
                    activeProfileTabSwitcherWallpaperBitmap = loaded
                    readyCallback?.invoke()
                    return@post
                }
                val index = profiles.indexOfFirst { candidate -> candidate.id == profileId }
                if (index >= 0 && profiles[index].tabSwitcherWallpaper == wallpaper) {
                    profiles[index] = profiles[index].copy(tabSwitcherWallpaper = null)
                    persist()
                }
                readyCallback?.invoke()
            }
        }
    }

    fun releaseActiveProfileTabSwitcherWallpaper() {
        isProfileTabSwitcherWallpaperRequested = false
        profileTabSwitcherWallpaperLoadGeneration += 1
        activeProfileTabSwitcherWallpaperBitmap = null
    }

    fun setProfileIsolation(profileId: String, enabled: Boolean): Boolean {
        if (
            profileId in lockedProfileIds ||
            profileId in pendingRecallProfileDeletions ||
            profileId in pendingProfileIsolationChanges
        ) return false
        val current = profiles.firstOrNull { it.id == profileId } ?: return false
        if (current.isolationEnabled && !enabled && !BuildConfig.SYSTEM_WEBVIEW_ONLY) return false
        return applyProfileIsolation(profileId, enabled)
    }

    fun setProfileIsolationAsync(
        profileId: String,
        enabled: Boolean,
        onComplete: (Boolean) -> Unit,
    ) {
        if (profileId in lockedProfileIds || profileId in pendingRecallProfileDeletions ||
            !pendingProfileIsolationChanges.add(profileId)
        ) {
            onComplete(false)
            return
        }
        val current = profiles.firstOrNull { it.id == profileId }
        if (current == null || BrowserProfileRules.updateIsolation(
                profile = current,
                enabled = enabled,
                isolationSupported = isProfileIsolationSupported,
            ) == null
        ) {
            pendingProfileIsolationChanges.remove(profileId)
            onComplete(false)
            return
        }
        if (!current.isolationEnabled || BuildConfig.SYSTEM_WEBVIEW_ONLY) {
            val result = applyProfileIsolation(profileId, enabled)
            pendingProfileIsolationChanges.remove(profileId)
            onComplete(result)
            return
        }
        historyMutationExecutor.execute {
            val pushCleared = runCatching {
                runBlocking {
                    GeckoWebPushCoordinator.removeProfileSubscriptions(
                        activity.applicationContext,
                        profileId,
                    )
                }
            }.getOrDefault(false)
            mainHandler.post {
                val result = pushCleared && !destroyed &&
                    profiles.firstOrNull { it.id == profileId }?.isolationEnabled == true &&
                    applyProfileIsolation(profileId, enabled)
                pendingProfileIsolationChanges.remove(profileId)
                onComplete(result)
            }
        }
    }

    private fun applyProfileIsolation(profileId: String, enabled: Boolean): Boolean {
        val index = profiles.indexOfFirst { it.id == profileId }
        if (index < 0) return false
        val updatedProfile = BrowserProfileRules.updateIsolation(
            profile = profiles[index],
            enabled = enabled,
            isolationSupported = isProfileIsolationSupported,
        ) ?: return false
        val affectedTabIds = GeckoProfileStorageRules.affectedTabIds(tabs, profileId)
        profiles[index] = updatedProfile
        recreateEngineSessions(affectedTabIds)
        externalLinkPreviewState
            ?.takeIf { it.targetProfileId == profileId }
            ?.let(::recreateExternalLinkPreviewRuntime)
        persist()
        return true
    }

    fun deleteProfile(profileId: String, excludedCapsuleId: String? = null): Boolean {
        if (profileId in pendingProfileIsolationChanges) return false
        if (!BuildConfig.SYSTEM_WEBVIEW_ONLY &&
            profiles.firstOrNull { it.id == profileId }?.isolationEnabled == true
        ) return false
        return deleteProfileInternal(
            profileId = profileId,
            excludedCapsuleId = excludedCapsuleId,
            recallAlreadyDeleted = false,
        )
    }

    fun deleteProfileAsync(
        profileId: String,
        excludedCapsuleId: String? = null,
        onComplete: (Boolean) -> Unit,
    ) {
        if (
            localProfiles.size <= 1 ||
            isSyncedProfile(profileId) ||
            isBoundSyncProfile(profileId) ||
            isBoundMozillaProfile(profileId) ||
            profileId in lockedProfileIds ||
            profileId in pendingProfileIsolationChanges ||
            profiles.none { it.id == profileId }
        ) {
            onComplete(false)
            return
        }
        if (!pendingRecallProfileDeletions.add(profileId)) {
            onComplete(false)
            return
        }
        recallRepository.deleteProfilesAsync(setOf(profileId)) { deleted ->
            if (!deleted || destroyed) {
                pendingRecallProfileDeletions.remove(profileId)
                onComplete(false)
                return@deleteProfilesAsync
            }
            val isolated = profiles.firstOrNull { it.id == profileId }?.isolationEnabled == true
            if (!isolated || BuildConfig.SYSTEM_WEBVIEW_ONLY) {
                val result = deleteProfileInternal(
                    profileId = profileId,
                    excludedCapsuleId = excludedCapsuleId,
                    recallAlreadyDeleted = true,
                )
                pendingRecallProfileDeletions.remove(profileId)
                onComplete(result)
                return@deleteProfilesAsync
            }
                historyMutationExecutor.execute {
                val pushCleared = runCatching {
                    runBlocking {
                        GeckoWebPushCoordinator.removeProfileSubscriptions(
                            activity.applicationContext,
                            profileId,
                        )
                    }
                }.getOrDefault(false)
                mainHandler.post {
                    val result = pushCleared && !destroyed &&
                        profiles.firstOrNull { it.id == profileId }?.isolationEnabled == true &&
                        deleteProfileInternal(
                            profileId = profileId,
                            excludedCapsuleId = excludedCapsuleId,
                            recallAlreadyDeleted = true,
                        )
                    pendingRecallProfileDeletions.remove(profileId)
                    onComplete(result)
                }
            }
        }
    }

    private fun deleteProfileInternal(
        profileId: String,
        excludedCapsuleId: String?,
        recallAlreadyDeleted: Boolean,
    ): Boolean {
        if (
            localProfiles.size <= 1 ||
            isSyncedProfile(profileId) ||
            isBoundSyncProfile(profileId) ||
            isBoundMozillaProfile(profileId) ||
            profileId in lockedProfileIds
        ) {
            return false
        }
        val profileIndex = profiles.indexOfFirst { it.id == profileId }
        if (profileIndex < 0) return false
        webAnnotations.deleteProfile(profileId)
        formDrafts.deleteProfile(profileId)
        if (closedTabUndoOffer?.tab?.profileId == profileId) dismissClosedTabUndo()
        val remainingLocalProfiles = localProfiles.filterNot { it.id == profileId }
        val fallbackProfile = remainingLocalProfiles.firstOrNull { it.id == activeProfileId }
            ?: remainingLocalProfiles.first()
        val removedProfileTrailTabIds = (
            tabs.asSequence() + snoozedTabs.asSequence().map { snoozed -> snoozed.tab }
        )
            .filter { tab -> tab.profileId == profileId && !tab.isIncognito }
            .mapTo(linkedSetOf(), BrowserTab::id)
        val previewToRecreate = externalLinkPreviewState
            ?.takeIf { it.targetProfileId == profileId }
            ?.copy(targetProfileId = fallbackProfile.id)
        if (previewToRecreate != null) {
            releaseExternalLinkPreviewRuntime(resumeSelectedTab = false)
        }
        val movedPrivateTabs = tabs.any { it.profileId == profileId && it.isIncognito }
        val movedTabIds = GeckoProfileStorageRules.affectedTabIds(tabs, profileId)
        // Native context deletion requires every session in that context to be closed first.
        dismissFirefoxExtensionPopup()
        contentActions.dismiss()
        destroyLinkPeekPreviewSessions()
        movedTabIds.forEach(::closeBrowserEngineSession)
        val removedProfile = profiles[profileIndex]
        if (GeckoProfileStorageRules.requiresContextDeletion(removedProfile.isolationEnabled) &&
            !browserEngineSessionFactory.requestProfileDataDeletion(profileId)
        ) return false
        val historyMutation = historyRepository.clearProfiles(
            profileIds = setOf(profileId),
            trailTabIds = removedProfileTrailTabIds,
            recallAlreadyDeleted = recallAlreadyDeleted,
        )
        if (!historyMutation.committed) return false
        if (historyMutation.changed) historyRevision++
        if (!reassignSiteCapsules(profileId, fallbackProfile, excludedCapsuleId)) return false
        removedProfileTrailTabIds.forEach { tabId ->
            geckoSessionStateStore.delete(tabId)
            webViewStateRepository.delete(tabId)
        }
        movedTabIds.forEach(extensionTabMuteOverrides::remove)
        movedTabIds.forEach(::clearPrivacyDataForTab)
        val profileRuleIds = filterRules.filter { it.profileId == profileId }.map(CandyRule::id).toSet()
        if (profileRuleIds.isNotEmpty()) {
            filterRules.removeAll { it.id in profileRuleIds }
            ephemeralRuleIds.removeAll(profileRuleIds)
            onFilterRulesChanged(persist = true)
        }
        if (permanentSiteExceptions.containsKey(profileId)) {
            permanentSiteExceptions = permanentSiteExceptions - profileId
            store.savePermanentSiteExceptions(permanentSiteExceptions)
            siteExceptionRevision++
        }
        if (permanentSitePrivacyOverrides.containsKey(profileId)) {
            permanentSitePrivacyOverrides = permanentSitePrivacyOverrides - profileId
            store.saveSitePrivacyOverrides(permanentSitePrivacyOverrides)
            siteExceptionRevision++
        }
        if (permanentMutedDomains.remove(profileId) != null) {
            store.saveMutedDomains(permanentMutedDomains.toMap())
        }
        temporaryMutedDomains.remove(profileId)
        permanentStatusBarScrollDisabledDomains.remove(profileId)?.let {
            store.saveStatusBarScrollDisabledDomains(
                permanentStatusBarScrollDisabledDomains.toMap(),
            )
        }
        temporaryStatusBarScrollDisabledDomains.remove(profileId)
        if (permanentDesktopViewDomains.remove(profileId) != null) {
            store.saveDesktopViewDomains(permanentDesktopViewDomains.toMap())
        }
        temporaryDesktopViewDomains.remove(profileId)
        if (permanentAlwaysBlockPopupDomains.remove(profileId) != null) {
            store.saveAlwaysBlockPopupDomains(permanentAlwaysBlockPopupDomains.toMap())
        }
        temporaryAlwaysBlockPopupDomains.remove(profileId)
        thirdPartyCookieNotices.clearProfiles(setOf(profileId))
        permissionRepository.removeProfile(profileId)
        permissionRevision++
        val movedTabs = GeckoProfileStorageRules.movedTabs(
            tabs = tabs,
            sourceProfileId = profileId,
            targetProfileId = fallbackProfile.id,
        )
        tabs.clear()
        tabs += movedTabs
        if (movedPrivateTabs) clearUnusedIncognitoProfiles()
        val reassignedSnoozed = snoozedTabs.map { snoozed ->
            if (snoozed.tab.profileId == profileId) {
                snoozed.copy(tab = snoozed.tab.copy(profileId = fallbackProfile.id))
            } else {
                snoozed
            }
        }
        if (snoozedTabStore.save(reassignedSnoozed)) {
            snoozedTabs.clear()
            snoozedTabs += reassignedSnoozed
        }
        movedTabIds.forEach { tabId ->
            updateProtectionRequestContext(tabId, pageUrls[tabId])

        }
        profiles.removeAt(profileIndex)
        lockedProfileIds -= profileId
        ProfileProtectionSession.forget(profileId)
        dev.sk2andy.materialbrowser.feeds.FeedPlaybackManager.get(activity.applicationContext).invalidate(profileId)
        dev.sk2andy.materialbrowser.feeds.FeedRepository.invalidate(setOf(profileId))
        profileWallpaperExecutor.execute { profileWallpaperStore.delete(profileId) }
        val profileTrailRedactions = store.loadPendingCandyTrailRedactions().filter { redaction ->
            redaction.tabIds.any(removedProfileTrailTabIds::contains)
        }
        applyCandyTrailRedactions(profileTrailRedactions)
        candyTrailRepository.processPendingRedactions()
        if (profileId == activeProfileId) {
            activeProfileId = fallbackProfile.id
            refreshActiveProfileWallpaper()
            loadActiveProfileTabSwitcherWallpaper()
        }
        val fallbackTabs = tabs.filter { it.profileId == fallbackProfile.id }
        replaceProfileTabs(fallbackProfile.id, TabPinningRules.orderedTabs(fallbackTabs))
        val fallbackSelection = selectedTabId.takeIf { selectedId ->
            tabs.any { it.id == selectedId && it.profileId == fallbackProfile.id }
        } ?: fallbackProfile.selectedTabId?.takeIf { selectedId ->
            tabs.any { it.id == selectedId && it.profileId == fallbackProfile.id }
        } ?: activeTabs.first().id
        if (activeProfileId == fallbackProfile.id) {
            updateSelectedTabId(fallbackSelection)
            rememberSelectedTab(fallbackProfile.id, fallbackSelection)
        }
        reconcileCandyTrailForks(System.currentTimeMillis())
        persist()
        dev.sk2andy.materialbrowser.feeds.FeedProfileLifecycle.remove(activity.applicationContext, profileId)
        previewToRecreate?.let(::createExternalLinkPreviewRuntime)
        return true
    }

    fun moveTabToProfile(tabId: String, profileId: String): Boolean {
        if (!profilesEnabled) return false
        val sourceTab = tabs.firstOrNull { it.id == tabId } ?: return false
        if (isSessionEphemeralTab(tabId)) return false
        if (
            sourceTab.profileId == profileId ||
            profileId in lockedProfileIds ||
            profiles.any { it.id == profileId && it.syncProvider == SyncProvider.Mozilla } ||
            profiles.none { it.id == profileId }
        ) return false
        val targetIsSynced = isSyncedProfile(profileId)
        val targetSyncs = isSyncTargetProfile(profileId)
        if (sourceTab.isIncognito && targetIsSynced) return false
        if (sourceTab.profileId == activeProfileId && activeTabs.size == 1 && tabs.size >= MAX_TABS) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_tab_limit_reached, MAX_TABS),
                Toast.LENGTH_SHORT,
            ).show()
            return false
        }
        val sourceIndex = activeTabs.indexOfFirst { it.id == tabId }
        if (isSyncTargetProfile(sourceTab.profileId)) enqueueSyncedTabClose(sourceTab)
        if (restorationPreviewTabId == tabId) invalidateRestorationPreview()
        val movedTab = sourceTab.copy(
            profileId = profileId,
            isIncognito = sourceTab.isIncognito && !targetIsSynced,
            blockedCount = 0,
            syncCandyId = if (targetSyncs && !sourceTab.isIncognito) {
                sourceTab.syncCandyId ?: UUID.randomUUID().toString()
            } else {
                null
            },
        )
        if (tabId == selectedTabId) {
            clearPermissionActivity(tabId)
        }
        clearPrivacyDataForTab(tabId)
        if (GeckoProfileStorageRules.contextChanged(sourceTab, movedTab)) {
            closeBrowserEngineSession(tabId)
            geckoSessionStateStore.delete(tabId)
            webViewStateRepository.delete(tabId)
        }
        updateTab(tabId) { movedTab }
        if (sourceTab.isIncognito) clearUnusedIncognitoProfiles()
        updateProtectionRequestContext(tabId, pageUrls[tabId])

        replaceProfileTabs(
            profileId,
            TabPinningRules.orderedTabs(tabs.filter { it.profileId == profileId }),
        )
        if (targetSyncs && !movedTab.isIncognito) {
            markSyncedTabPending(movedTab)
            enqueueSyncedTab(movedTab.id)
        }
        if (tabId == selectedTabId) {
            updateSelectedTabId(
                activeTabs.getOrNull(sourceIndex.coerceAtMost(activeTabs.lastIndex))?.id
                    ?: newTabState(isIncognito = sourceTab.isIncognito).also(tabs::add).id,
            )
            touchTab(selectedTabId, System.currentTimeMillis())
            rememberSelectedTab(activeProfileId, selectedTabId)
        }
        reconcileCandyTrailForks(System.currentTimeMillis())
        persist()
        return true
    }

    fun compatibleMoveTargetProfiles(tabId: String): List<BrowserProfile> {
        if (!profilesEnabled || isSessionEphemeralTab(tabId)) return emptyList()
        val sourceTab = tabs.firstOrNull { tab -> tab.id == tabId } ?: return emptyList()
        return profiles.filter { profile ->
            profile.id != sourceTab.profileId &&
                profile.syncProvider != SyncProvider.Mozilla &&
                profile.id !in lockedProfileIds &&
                (!sourceTab.isIncognito || !profile.isSynced)
        }
    }

    fun downloadContextImage() {
        val tabId = currentContentActionTabId() ?: return
        val imageUrl = contentActions.target?.imageUrl ?: return
        requestContextDownload(tabId, imageUrl)
    }

    fun downloadContextLink() {
        val tabId = currentContentActionTabId() ?: return
        val linkUrl = contentActions.target?.linkUrl ?: return
        requestContextDownload(tabId, linkUrl)
    }

    private fun requestContextDownload(tabId: String, url: String) {
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return
        val request = BrowserDownloadRequestFactory.create(
            url = safeUrl,
            referrer = referrerFor(tabId),
        ) ?: return
        val session = browserEngineSessionFor(tabId)
        val generation = navigationGenerations[tabId]
        val sourceUrl = tabs.firstOrNull { it.id == tabId }?.url
        val isSourceCurrent = {
            isGeckoRendererCurrent(tabId, session, generation) &&
                tabs.firstOrNull { it.id == tabId }?.url == sourceUrl
        }
        var reported = false
        fun report(result: DownloadActionResult) {
            if (reported) return
            reported = true
            contentActions.reportDownload(result)
            showDownloadResult(result)
        }
        fun reportFailure() = report(
            DownloadActionResult.Failed(activity.getString(R.string.error_download_start_failed)),
        )
        contentActions.dismiss()
        val result = routeDownload(
            request = request,
            tabId = tabId,
            builtInDownload = {
                if (isSourceCurrent()) {
                    val cancellation = session.startContextDownload(
                        request = GeckoContextDownloadRequest(safeUrl, referrer = request.referrer),
                        listener = object : GeckoDownloadTransferListener {
                            override fun onStarted(start: GeckoDownloadTransferStart) {
                                report(DownloadActionResult.Enqueued(start.id.toLong(), start.fileName))
                            }

                            override fun onFailed(reason: GeckoDownloadFailure) = reportFailure()
                        },
                    )
                    if (cancellation == null) reportFailure()
                }
                null
            },
            isSourceCurrent = isSourceCurrent,
        )
        result?.let(::report)
    }

    private fun contextActionSourceTab(): BrowserTab? {
        val tabId = contentActions.sourceTabId ?: selectedTabId
        if (tabId != selectedTabId) return null
        return tabs.firstOrNull { tab -> tab.id == tabId }
    }

    private fun contextLinkSourceTab(): BrowserTab? = contextActionSourceTab()
        ?.takeIf { contentActions.target?.linkUrl != null }

    val canPersistContextLink: Boolean
        get() = contextLinkSourceTab()?.isIncognito == false

    val canOpenContextLinkInNewStack: Boolean
        get() = contextLinkSourceTab()?.let { sourceTab ->
            !isSessionEphemeralTab(sourceTab.id) &&
                hasTabCapacity() &&
                TabStackRules.removeTab(tabStacks, sourceTab.id).size < TabStackRules.MAX_STACKS
        } == true

    val contextLinkSourceTabId: String?
        get() = contextLinkSourceTab()?.id

    val canSnoozeContextLink: Boolean
        get() = contextLinkSourceTab()?.let { tab ->
            !tab.isIncognito &&
                !isSyncedProfile(tab.profileId) &&
                !isSessionEphemeralTab(tab.id)
        } == true

    private fun currentContentActionTabId(): String? {
        contextActionSourceTab()?.let { tab -> return tab.id }
        contentActions.dismiss()
        return null
    }

    fun confirmDownloadChoice(
        managerId: String?,
        expectedChoice: PendingDownloadChoice? = pendingDownloadChoice,
    ) {
        val choice = pendingDownloadChoice ?: return
        if (choice !== expectedChoice) return
        pendingDownloadChoice = null
        if (choice.isSourceCurrent?.invoke() == false) {
            choice.releaseResponse?.invoke()
            showNextDownloadChoice()
            return
        }
        choice.downloadAgain?.let { downloadAgain ->
            downloadAgain()?.let(::showDownloadResult)
            showNextDownloadChoice()
            return
        }
        val builtInDownload = choice.builtInDownload ?: { downloadManager.enqueue(choice.request) }
        val result = if (managerId == null) {
            builtInDownload()
        } else {
            val app = choice.apps.firstOrNull { it.id == managerId }
            if (app == null) {
                builtInDownload()
            } else {
                launchExternallyOrFallback(
                    choice.request,
                    app,
                    choice.isIncognito,
                    builtInDownload,
                    choice.releaseResponse,
                )
            }
        }
        result?.let(::showDownloadResult)
        showNextDownloadChoice()
    }

    fun dismissDownloadChoice(expectedChoice: PendingDownloadChoice? = pendingDownloadChoice) {
        val choice = pendingDownloadChoice ?: return
        if (choice !== expectedChoice) return
        pendingDownloadChoice = null
        choice.releaseResponse?.invoke()
        showNextDownloadChoice()
    }

    fun openExistingDownload(expectedChoice: PendingDownloadChoice) {
        val choice = pendingDownloadChoice?.takeIf { it === expectedChoice } ?: return
        val existing = choice.existingDownload ?: return
        if (choice.isSourceCurrent?.invoke() == false) {
            dismissDownloadChoice(choice)
            return
        }
        runCatching {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(existing.uri, existing.mimeType.ifBlank { "*/*" })
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
        }.onSuccess {
            dismissDownloadChoice(choice)
        }.onFailure {
            Toast.makeText(activity, R.string.downloads_open_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun openContextLinkInBackground() {
        val url = contentActions.target?.openLinkInBackgroundAction()?.url ?: return
        openContextLinkInBackground(url)
    }

    fun openContextLinkInBackground(url: String): Boolean {
        val sourceTab = contextLinkSourceTab() ?: return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return false
        contentActions.dismiss()
        if (createBackgroundTab(
                initialUrl = safeUrl,
                openerTabId = sourceTab.id,
                openedFromPageLink = true,
                placeNextToOpener = linkPeekTabsNextToCurrentEnabled && !automaticTabSortingEnabled,
            ) != null
        ) {
            contentActions.requestLinkPeekNewTabPulse()
            return true
        }
        return false
    }

    fun openContextLinkInNewStack(url: String): Boolean {
        val sourceTab = contextLinkSourceTab() ?: return false
        if (!canOpenContextLinkInNewStack) return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return false
        val stackName = Uri.parse(safeUrl).host ?: return false
        val tabId = createBackgroundTab(
            initialUrl = safeUrl,
            openerTabId = sourceTab.id,
            showContentActionFeedback = false,
        ) ?: return false
        if (sourceTab.isPinned) setTabPinned(tabId, isPinned = true)
        val stackId = createTabStack(
            tabIds = listOf(sourceTab.id, tabId),
            name = stackName,
            color = TabStackColor.Grape,
            previewTabId = tabId,
        )
        if (stackId == null) {
            if (sourceTab.isPinned) setTabPinned(tabId, isPinned = false)
            closeTab(tabId)
            return false
        }
        contentActions.dismiss()
        contentActions.requestLinkPeekNewTabPulse()
        return true
    }

    fun openContextLinkInForeground(url: String): Boolean {
        val sourceTab = contextLinkSourceTab() ?: return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return false
        contentActions.dismiss()
        val tabId = createTab(
            initialUrl = safeUrl,
            isIncognito = sourceTab.isIncognito,
            openerTabId = sourceTab.id,
            openedFromPageLink = true,
            placeNextToOpener = linkPeekTabsNextToCurrentEnabled && !automaticTabSortingEnabled,
        )
        return tabId != sourceTab.id && selectedTabId == tabId
    }

    private fun handleWebContentLongPress(target: WebContentTarget, tabId: String) {
        val workflowBinding = CustomWorkflowRules.binding(
            customWorkflowConfiguration, CustomWorkflowPlacement.LinkLongPress,
        )
        if (target.linkUrl != null && workflowBinding != null) {
            if (selectedTabId == tabId) {
                contentActions.requestLongPressActionHaptic()
                contentActions.dismiss()
                runCustomWorkflow(workflowBinding.workflowId, inputUrl = target.linkUrl)
            }
            return
        }
        val outcome = LinkLongPressRules.outcome(
            action = linkLongPressAction,
            hasLinkTarget = target.linkUrl != null,
            canOpenInPrivate = canOpenLinkInPrivate,
        )
        contentActions.requestLongPressActionHaptic()
        when (outcome) {
            LinkLongPressOutcome.ShowContext -> contentActions.show(target, tabId)
            LinkLongPressOutcome.CopyLink -> {
                contentActions.dismiss()
                copyLink(requireNotNull(target.linkUrl))
            }
            LinkLongPressOutcome.Share -> {
                contentActions.dismiss()
                shareLink(requireNotNull(target.linkUrl))
            }
            LinkLongPressOutcome.DownloadLink -> {
                contentActions.show(target, tabId)
                downloadContextLink()
            }
            LinkLongPressOutcome.OpenInNewTabInBackground -> {
                contentActions.dismiss()
                createBackgroundTab(
                    initialUrl = requireNotNull(target.linkUrl),
                    openerTabId = tabId,
                    openedFromPageLink = true,
                )
            }
            LinkLongPressOutcome.OpenInNewTabInForeground -> {
                contentActions.dismiss()
                val sourceTab = tabs.firstOrNull { tab -> tab.id == tabId } ?: return
                createTab(
                    initialUrl = requireNotNull(target.linkUrl),
                    isIncognito = sourceTab.isIncognito,
                    openerTabId = tabId,
                    openedFromPageLink = true,
                )
            }
            LinkLongPressOutcome.OpenInPrivateTabInBackground -> {
                if (!openLinkInPrivateBackground(requireNotNull(target.linkUrl))) {
                    contentActions.show(target, tabId)
                }
            }
            LinkLongPressOutcome.OpenInPrivateTabInForeground -> {
                if (!openLinkInPrivate(requireNotNull(target.linkUrl))) {
                    contentActions.show(target, tabId)
                }
            }
        }
    }

    fun openLinkInPrivateBackground(url: String): Boolean {
        if (!canOpenLinkInPrivate) return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return false
        val openerTabId = selectedTabId
        contentActions.dismiss()
        return createBackgroundTab(
            initialUrl = safeUrl,
            openerTabId = openerTabId,
            isIncognito = true,
        ) != null
    }

    fun openLinkInPrivate(url: String): Boolean {
        if (!canOpenLinkInPrivate) return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return false
        val openerTabId = selectedTabId
        contentActions.dismiss()
        val tabId = createTab(
            initialUrl = safeUrl,
            isIncognito = true,
            openerTabId = openerTabId,
        )
        return tabId != openerTabId && selectedTab.isIncognito
    }

    fun openDefaultBrowserSettings() {
        if (!DefaultBrowserRole.openSettings(activity)) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_default_browser_selection_unavailable),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun openSelectedPageExternally() = openPageExternally(selectedTabId)

    internal fun handleSelectedTextTranslation(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        text: String,
    ) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val url = pageUrls[tabId] ?: tab.url
        if (BrowserUriPolicy.normalizeHttpUrl(url) == null) return
        val generation = navigationGenerations.getOrDefault(tabId, 0)
        inlineTranslation.open(
            text = text,
            url = url,
            toggleLabel = activity.getString(R.string.inline_translation_toggle),
            isCurrent = {
                !destroyed && isActivityResumed && !browsingDataClearPending &&
                    externalLinkPreviewState == null && selectedTabId == tabId &&
                    tab.profileId !in lockedProfileIds && browserEngineSessions[tabId] === session &&
                    navigationGenerations.getOrDefault(tabId, 0) == generation &&
                    tabs.any { it.id == tabId && it.profileId == tab.profileId && it.isIncognito == tab.isIncognito } &&
                    (pageUrls[tabId] ?: tabs.firstOrNull { it.id == tabId }?.url) == url
            },
            apply = session::executeWebTextOperation,
            fallback = ::translateSelectedPage,
        )
    }

    fun translateSelectedPage() {
        val tab = selectedTab
        val translationUrl = PageTranslationRules.buildTranslationUrl(
            provider = pageTranslationProvider,
            sourceUrl = tab.url,
            targetLanguage = PageTranslationRules.targetLanguage(
                activity.resources.configuration.locales[0].language,
            ),
        ) ?: return
        pageTranslationAttempts[tab.id] = PageTranslationAttempt(
            tabId = tab.id,
            sourceUrl = tab.url,
            provider = pageTranslationProvider,
        )
        if (pageTranslationRecoveryOffer?.tabId == tab.id) {
            pageTranslationRecoveryOffer = null
        }
        submitAddress(translationUrl)
    }

    internal fun recoverPageTranslation(token: Long) {
        val offer = pageTranslationRecoveryOffer?.takeIf { it.token == token } ?: return
        pageTranslationRecoveryOffer = null
        if (!isCurrentPageTranslationRecoveryOffer(offer)) return
        val targetUrl = when (offer.action) {
            PageTranslationRecoveryAction.TryYandex -> {
                val provider = PageTranslationProvider.Yandex
                val translationUrl = PageTranslationRules.buildTranslationUrl(
                    provider = provider,
                    sourceUrl = offer.sourceUrl,
                    targetLanguage = PageTranslationRules.targetLanguage(
                        activity.resources.configuration.locales[0].language,
                    ),
                ) ?: return
                pageTranslationAttempts[offer.tabId] = PageTranslationAttempt(
                    tabId = offer.tabId,
                    sourceUrl = offer.sourceUrl,
                    provider = provider,
                )
                translationUrl
            }
            PageTranslationRecoveryAction.OpenOriginal -> offer.sourceUrl
        }
        submitAddress(targetUrl)
    }

    internal fun dismissPageTranslationRecovery(token: Long) {
        if (pageTranslationRecoveryOffer?.token == token) pageTranslationRecoveryOffer = null
    }

    fun resetExternalAppSiteException(domain: String) {
        externalAppSiteExceptions = ExternalAppSiteRules.withState(
            externalAppSiteExceptions, domain, enabled = false,
        )
        store.saveExternalAppSiteExceptions(externalAppSiteExceptions)
    }

    fun resetAllExternalAppSiteExceptions() {
        externalAppSiteExceptions = emptyList()
        store.saveExternalAppSiteExceptions(externalAppSiteExceptions)
    }

    private fun showExternalAppFeedback(url: String?, source: ExternalAppHandoffSource) {
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url)
        if (safeUrl == null) {
            showExternalAppOpenedToast()
            return
        }
        if (!isExternalAppSourceCurrent(source)) return
        val feedback = ExternalAppFeedback(
            id = ++externalAppFeedbackSequence,
            stage = ExternalAppFeedbackStage.Opened,
            site = ExternalAppSiteRules.siteForUrl(safeUrl),
            isPrivate = source is ExternalAppHandoffSource.Tab && source.isPrivate,
        )
        pendingExternalAppFeedback = PendingExternalAppFeedback(
            feedback = feedback,
            url = safeUrl,
            source = source,
            sourcePageUrl = BrowserUriPolicy.normalizeHttpUrl(source.engineSession().historyUrlAtOffset(0))
                ?: currentExternalAppSourcePageUrl(source),
        )
        externalAppFeedback = feedback
    }

    internal fun openExternalAppInCandy(id: Long) {
        val pending = pendingExternalAppFeedback?.takeIf {
            it.feedback.id == id && it.feedback.stage == ExternalAppFeedbackStage.Opened
        } ?: return
        dismissExternalAppFeedback(id)
        if (!isExternalAppSourceCurrent(pending.source)) return
        pendingExternalAppHandoff = null
        clearExternalNavigationRollback(pending.source)
        clearExternalAppNavigationRecovery(pending.source)
        // The explicit return action opens the exact target in the source browsing context.
        val source = when (val original = pending.source) {
            is ExternalAppHandoffSource.Tab -> original.copy(target = BrowserEngineNavigationTarget.Current)
            is ExternalAppHandoffSource.Preview -> original
        }
        openExternalAppFallback(source, pending.url, grant = null)
        val site = pending.feedback.site ?: return
        browserOnlyExternalAppSites[source.policyTabId()] = site
        val feedback = pending.feedback.copy(
            id = ++externalAppFeedbackSequence,
            stage = ExternalAppFeedbackStage.ConfirmAlwaysInCandy,
        )
        pendingExternalAppFeedback = pending.copy(feedback = feedback, source = source)
        externalAppFeedback = feedback
    }

    internal fun confirmAlwaysOpenInCandy(id: Long) {
        val pending = pendingExternalAppFeedback?.takeIf {
            it.feedback.id == id && it.feedback.stage == ExternalAppFeedbackStage.ConfirmAlwaysInCandy
        } ?: return
        dismissExternalAppFeedback(id)
        if (!isExternalAppSourceCurrent(pending.source)) return
        val site = pending.feedback.site ?: return
        val currentUrl = when (val source = pending.source) {
            is ExternalAppHandoffSource.Tab -> tabs.firstOrNull { it.id == source.tabId }?.url
            is ExternalAppHandoffSource.Preview -> externalLinkPreviewState?.currentUrl
        }
        if (ExternalAppSiteRules.siteForUrl(currentUrl) != site) return
        if (pending.feedback.isPrivate) {
            privateExternalAppSiteExceptions = ExternalAppSiteRules.withState(
                privateExternalAppSiteExceptions, site, enabled = true,
            )
        } else {
            externalAppSiteExceptions = ExternalAppSiteRules.withState(
                externalAppSiteExceptions, site, enabled = true,
            )
            store.saveExternalAppSiteExceptions(externalAppSiteExceptions)
        }
    }

    internal fun dismissExternalAppFeedback(id: Long) {
        if (pendingExternalAppFeedback?.feedback?.id != id) return
        pendingExternalAppFeedback = null
        externalAppFeedback = null
    }

    private fun invalidateExternalAppFeedbackForNavigation(policyTabId: String, url: String?) {
        val pending = pendingExternalAppFeedback?.takeIf { it.source.policyTabId() == policyTabId }
            ?: return
        if (url == null) return
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url)
        if (safeUrl == null) {
            if (pending.feedback.stage != ExternalAppFeedbackStage.Opened || url != pending.sourcePageUrl) {
                dismissExternalAppFeedback(pending.feedback.id)
            }
            return
        }
        val expectedNavigation = when (pending.feedback.stage) {
            ExternalAppFeedbackStage.Opened -> safeUrl == pending.url || safeUrl == pending.sourcePageUrl
            ExternalAppFeedbackStage.ConfirmAlwaysInCandy ->
                ExternalAppSiteRules.siteForUrl(safeUrl) == pending.feedback.site
        }
        if (!expectedNavigation) dismissExternalAppFeedback(pending.feedback.id)
    }

    private fun shouldKeepExternalAppInCandy(url: String?, source: ExternalAppHandoffSource): Boolean =
        ExternalAppSiteRules.contains(url, externalAppSiteExceptions) ||
            (source is ExternalAppHandoffSource.Tab && source.isPrivate &&
                ExternalAppSiteRules.contains(url, privateExternalAppSiteExceptions)) ||
            ExternalAppSiteRules.siteForUrl(url)?.let { site ->
                browserOnlyExternalAppSites[source.policyTabId()] == site
            } == true

    private fun showExternalAppOpenedToast() {
        Toast.makeText(
            activity,
            activity.getString(R.string.toast_opening_external_app),
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun prepareExternalAppNavigation(
        requestUrl: String,
        safeHttpUrl: String?,
        webTargetUrl: String?,
        source: ExternalAppHandoffSource,
        grant: ExternalNavigationGrant?,
        isRedirect: Boolean,
    ): ExternalAppNavigationHandling {
        val never = externalAppLinkHandling == ExternalAppLinkHandling.Never
        if (never || shouldKeepExternalAppInCandy(webTargetUrl, source)) {
            if (safeHttpUrl != null) return ExternalAppNavigationHandling.Unavailable
            val safeTarget = if (never) {
                externalApps.browserOnlyIntentTarget(Uri.parse(requestUrl))
            } else {
                BrowserUriPolicy.normalizeHttpUrl(webTargetUrl)
            } ?: return ExternalAppNavigationHandling.Unavailable
            val documentGeneration = browserEngineDocumentGenerations.getOrDefault(source.policyTabId(), 0L)
            val requestGeneration = when (source) {
                is ExternalAppHandoffSource.Tab ->
                    browserEngineNavigationRequestGenerations.getOrPut(source.tabId) { 0L }
                is ExternalAppHandoffSource.Preview -> 0L
            }
            val navigationGeneration = currentExternalAppSourceNavigationGeneration(source)
            val pageUrl = currentExternalAppSourcePageUrl(source)
            mainHandler.post {
                if (!destroyed && isExternalAppRequestSourceCurrent(
                        source, documentGeneration, requestGeneration, navigationGeneration, pageUrl,
                    )
                ) {
                    openExternalAppFallback(source, safeTarget, grant = null)
                }
            }
            return ExternalAppNavigationHandling.OpenedInCandy
        }
        externalAppFeedback?.let { dismissExternalAppFeedback(it.id) }
        if (
            safeHttpUrl != null &&
            externalAppLinkHandling == ExternalAppLinkHandling.AskEveryTime &&
            !externalApps.canOpenWebUrlExternally(safeHttpUrl)
        ) {
            return ExternalAppNavigationHandling.Unavailable
        }
        if (externalAppLinkHandling == ExternalAppLinkHandling.Automatic) {
            return ExternalAppNavigationHandling.Automatic
        }
        val destination = BrowserUriPolicy.displayHttpHost(webTargetUrl)
            .ifBlank { runCatching { Uri.parse(requestUrl).scheme }.getOrNull().orEmpty() }
            .ifBlank { activity.getString(R.string.external_app_prompt_fallback_destination) }
        val prompt = ExternalAppPrompt(
            id = ++externalAppPromptSequence,
            destination = destination,
        )
        pendingExternalAppPrompt = PendingExternalAppPrompt(
            prompt = prompt,
            requestUrl = requestUrl,
            safeHttpUrl = safeHttpUrl,
            webTargetUrl = webTargetUrl,
            source = source,
            grant = grant,
            isRedirect = isRedirect,
            sourceNavigationGeneration = currentExternalAppSourceNavigationGeneration(source),
            sourcePageUrl = currentExternalAppSourcePageUrl(source),
            sourceDocumentGeneration = browserEngineDocumentGenerations.getOrDefault(source.policyTabId(), 0L),
            sourceRequestGeneration = when (source) {
                is ExternalAppHandoffSource.Tab ->
                    browserEngineNavigationRequestGenerations.getOrDefault(source.tabId, 0L)
                is ExternalAppHandoffSource.Preview -> 0L
            },
        )
        externalAppPrompt = prompt
        externalNavigationGrants.remove(source.policyTabId())
        return ExternalAppNavigationHandling.Prompted
    }

    private fun postAutomaticExternalAppLaunch(
        requestUrl: String,
        safeHttpUrl: String?,
        webTargetUrl: String?,
        source: ExternalAppHandoffSource,
        grant: ExternalNavigationGrant?,
        isRedirect: Boolean,
        nativePopupResponse: BrowserEngineBooleanResponse? = null,
        allowStoppedSourceNavigation: Boolean = false,
        requireChoiceWithoutDefault: Boolean = true,
    ) {
        val policyTabId = source.policyTabId()
        cancelPendingAutomaticExternalAppRequest(policyTabId)
        val requestId = ++nextAutomaticExternalAppRequestId
        pendingAutomaticExternalAppRequests[policyTabId] = requestId
        nativePopupResponse?.let { pendingNativePopupResponses[policyTabId] = it }
        fun completeNativePopup(allowed: Boolean) {
            if (nativePopupResponse != null &&
                pendingNativePopupResponses[policyTabId] === nativePopupResponse
            ) {
                pendingNativePopupResponses.remove(policyTabId)
                if (allowed) {
                    ExternalNavigationGrantRules.resumeInBrowser(
                        grant = grant,
                        url = safeHttpUrl,
                        nowElapsedRealtime = SystemClock.elapsedRealtime(),
                    )?.let { externalNavigationGrants[policyTabId] = it }
                }
                nativePopupResponse.complete(allowed)
            }
        }
        val sourceNavigationGeneration = currentExternalAppSourceNavigationGeneration(source)
        val sourcePageUrl = currentExternalAppSourcePageUrl(source)
        val sourceDocumentGeneration =
            browserEngineDocumentGenerations.getOrDefault(source.policyTabId(), 0L)
        val sourceRequestGeneration = when (source) {
            is ExternalAppHandoffSource.Tab ->
                browserEngineNavigationRequestGenerations.getOrPut(source.tabId) { 0L }
            is ExternalAppHandoffSource.Preview -> 0L
        }
        val pendingWebPopup = (source as? ExternalAppHandoffSource.Tab)?.takeIf { popup ->
            !usesGeckoEngine && isRedirect && safeHttpUrl != null &&
                BrowserUriPolicy.normalizeHttpUrl(requestUrl) == safeHttpUrl &&
                popup.target == BrowserEngineNavigationTarget.Current &&
                nativePopupSessions[popup.tabId] === popup.session &&
                popup.session.historyUrlAtOffset(0) == null
        }
        val pendingWebPopupOpener = pendingWebPopup?.let { popup ->
            tabs.firstOrNull { it.id == popup.tabId }?.openerTabId
        }
        externalNavigationGrants.remove(source.policyTabId())
        scheduleExternalNavigationRollback(
            source = source,
            navigationGeneration = sourceNavigationGeneration,
            grant = grant,
            isRedirect = isRedirect,
        )
        fun completeLaunch(prepared: PreparedWebAppLaunch?) {
            if (pendingAutomaticExternalAppRequests[policyTabId] != requestId) {
                completeNativePopup(false)
                return
            }
            pendingAutomaticExternalAppRequests.remove(policyTabId)
            if (
                destroyed ||
                externalAppLinkHandling != ExternalAppLinkHandling.Automatic ||
                !isExternalAppRequestSourceCurrent(
                    source = source,
                    documentGeneration = sourceDocumentGeneration,
                    requestGeneration = sourceRequestGeneration,
                    navigationGeneration = sourceNavigationGeneration,
                    pageUrl = sourcePageUrl,
                    allowStoppedSourceNavigation = allowStoppedSourceNavigation,
                )
            ) {
                clearExternalNavigationRollback(source)
                clearExternalAppNavigationRecovery(source)
                completeNativePopup(false)
                // Reject stale app launches as before. An empty native WebView popup can
                // still emit its initial about:blank after its first HTTP redirect was denied
                // for app lookup. With no handler, resume only the ordinary web navigation.
                if (
                    !destroyed && externalAppLinkHandling == ExternalAppLinkHandling.Automatic &&
                    safeHttpUrl != null && prepared?.hasDefaultHandler == false &&
                    prepared.matchingPackages.isEmpty() && pendingWebPopup != null &&
                    pendingWebPopupOpener != null && isExternalAppSourceCurrent(pendingWebPopup) &&
                    !browserChromeOwnsIme && nativePopupSessions[policyTabId] === pendingWebPopup.session &&
                    browserEngineNavigationRequestGenerations[policyTabId] == sourceRequestGeneration &&
                    browserEngineDocumentGenerations[policyTabId] == sourceDocumentGeneration + 1 &&
                    navigationGenerations[policyTabId] == sourceNavigationGeneration + 1 &&
                    pageUrls[policyTabId] == BLANK_URL &&
                    pendingWebPopup.session.historyUrlAtOffset(0) == null &&
                    tabs.firstOrNull { it.id == policyTabId }?.openerTabId == pendingWebPopupOpener &&
                    tabs.any { tab ->
                        tab.id == pendingWebPopupOpener && tab.profileId == pendingWebPopup.profileId &&
                            tab.isIncognito == pendingWebPopup.isPrivate
                    }
                ) {
                    openExternalAppFallback(pendingWebPopup, safeHttpUrl, grant = null)
                }
                return
            }
            val result = if (safeHttpUrl != null) {
                prepared?.let {
                    externalApps.openWebUrlInChosenApp(
                        it,
                        requireChoiceWithoutDefault = requireChoiceWithoutDefault,
                    )
                } ?: ExternalLaunchResult.Unsupported
            } else {
                externalApps.open(Uri.parse(requestUrl))
            }
            when (result) {
                ExternalLaunchResult.Launched,
                ExternalLaunchResult.AppChooserShown,
                -> {
                    completeNativePopup(false)
                    linkedNativePopupOpeners.remove(policyTabId)
                    pendingExternalAppHandoff = ExternalAppHandoffRules.start(
                        targetUrl = webTargetUrl,
                        nowElapsedRealtime = SystemClock.elapsedRealtime(),
                    )?.let { handoff ->
                        PendingExternalAppHandoff(match = handoff, source = source)
                    }
                    if (result == ExternalLaunchResult.Launched) {
                        showExternalAppFeedback(webTargetUrl, source)
                    }
                }
                is ExternalLaunchResult.OpenInBrowser -> {
                    clearExternalNavigationRollback(source)
                    clearExternalAppNavigationRecovery(source)
                    if (nativePopupResponse != null &&
                        BrowserUriPolicy.normalizeHttpUrl(result.url) == safeHttpUrl
                    ) {
                        completeNativePopup(true)
                    } else {
                        completeNativePopup(false)
                        openExternalAppFallback(source, result.url, grant)
                    }
                }
                ExternalLaunchResult.Unsupported -> {
                    clearExternalNavigationRollback(source)
                    clearExternalAppNavigationRecovery(source)
                    if (nativePopupResponse != null && safeHttpUrl != null) {
                        completeNativePopup(true)
                    } else if (safeHttpUrl != null) {
                        openExternalAppFallback(source, safeHttpUrl, grant)
                    } else {
                        if (isRedirect && externalApps.browserOnlyIntentTarget(Uri.parse(requestUrl)) == null) {
                            closeEmptySystemAppRedirectPopup(
                                source, isRedirect, expectedMode = ExternalAppLinkHandling.Automatic,
                            )
                        }
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.toast_no_matching_app),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
        mainHandler.post {
            if (destroyed) return@post
            if (safeHttpUrl == null) {
                completeLaunch(null)
            } else {
                externalAppLookupExecutor.execute {
                    val prepared = runCatching {
                        externalApps.prepareWebUrlInChosenApp(safeHttpUrl)
                    }.getOrNull()
                    mainHandler.post { completeLaunch(prepared) }
                }
            }
        }
    }

    private fun cancelPendingAutomaticExternalAppRequest(policyTabId: String) {
        pendingAutomaticExternalAppRequests.remove(policyTabId)
        pendingNativePopupResponses.remove(policyTabId)?.complete(false)
    }

    fun confirmExternalAppPrompt(promptId: Long) {
        val pending = pendingExternalAppPrompt?.takeIf { it.prompt.id == promptId } ?: return
        pendingExternalAppPrompt = null
        externalAppPrompt = null
        if (!isExternalAppPromptCurrent(pending)) return
        scheduleExternalNavigationRollback(pending)
        val result = if (pending.safeHttpUrl != null) {
            externalApps.openWebUrlExternally(pending.safeHttpUrl)
        } else {
            externalApps.open(Uri.parse(pending.requestUrl))
        }
        when (result) {
            ExternalLaunchResult.Launched,
            ExternalLaunchResult.AppChooserShown,
            -> {
                pendingExternalAppHandoff = ExternalAppHandoffRules.start(
                    targetUrl = pending.webTargetUrl,
                    nowElapsedRealtime = SystemClock.elapsedRealtime(),
                )?.let { handoff ->
                    PendingExternalAppHandoff(match = handoff, source = pending.source)
                }
                if (result == ExternalLaunchResult.Launched) {
                    showExternalAppFeedback(pending.webTargetUrl, pending.source)
                }
            }
            is ExternalLaunchResult.OpenInBrowser -> {
                clearExternalNavigationRollback(pending.source)
                clearExternalAppNavigationRecovery(pending.source)
                openExternalAppFallback(pending.source, result.url, pending.grant)
            }
            ExternalLaunchResult.Unsupported -> {
                if (pending.safeHttpUrl != null) {
                    clearExternalNavigationRollback(pending.source)
                    clearExternalAppNavigationRecovery(pending.source)
                    openExternalAppFallback(pending.source, pending.safeHttpUrl, pending.grant)
                } else {
                    closeEmptyPromptPopupWithoutWebFallback(pending)
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.toast_no_matching_app),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    fun dismissExternalAppPrompt(promptId: Long? = null) {
        val pending = pendingExternalAppPrompt ?: return
        if (promptId != null && pending.prompt.id != promptId) return
        pendingExternalAppPrompt = null
        externalAppPrompt = null
        if (isExternalAppPromptCurrent(pending)) {
            scheduleExternalNavigationRollback(pending)
            if (promptId != null) closeEmptyPromptPopupWithoutWebFallback(pending)
        }
    }

    private fun closeEmptyPromptPopupWithoutWebFallback(pending: PendingExternalAppPrompt) {
        if (pending.safeHttpUrl != null || pending.webTargetUrl != null ||
            !isExternalAppPromptCurrent(pending)
        ) return
        val requestUri = Uri.parse(pending.requestUrl)
        if (externalApps.browserOnlyIntentTarget(requestUri) != null) return
        closeEmptySystemAppRedirectPopup(
            pending.source, pending.isRedirect, expectedMode = ExternalAppLinkHandling.AskEveryTime,
        )
    }

    private fun scheduleExternalNavigationRollback(pending: PendingExternalAppPrompt) {
        scheduleExternalNavigationRollback(
            source = pending.source,
            navigationGeneration = pending.sourceNavigationGeneration,
            grant = pending.grant,
            isRedirect = pending.isRedirect,
        )
    }

    private fun scheduleExternalNavigationRollback(
        source: ExternalAppHandoffSource,
        navigationGeneration: Int,
        grant: ExternalNavigationGrant?,
        isRedirect: Boolean,
    ) {
        when (source) {
            is ExternalAppHandoffSource.Tab -> scheduleExternalNavigationRollback(
                tabId = source.tabId,
                session = source.session,
                navigationGeneration = navigationGeneration,
                grant = grant,
                isRedirect = isRedirect,
            )
            is ExternalAppHandoffSource.Preview -> scheduleExternalNavigationRollback(
                tabId = source.policyTabId(),
                session = source.session,
                navigationGeneration = source.generation,
                grant = grant,
                isRedirect = isRedirect,
            )
        }
    }

    private fun isExternalAppRequestSourceCurrent(
        source: ExternalAppHandoffSource,
        documentGeneration: Long,
        requestGeneration: Long,
        navigationGeneration: Int,
        pageUrl: String?,
        allowStoppedSourceNavigation: Boolean = false,
    ): Boolean = when (source) {
        is ExternalAppHandoffSource.Tab ->
            isExternalAppSourceCurrent(source) &&
                (browserEngineDocumentGenerations.getOrDefault(source.tabId, 0L) == documentGeneration ||
                    (allowStoppedSourceNavigation && pageUrl != null &&
                        currentExternalAppSourcePageUrl(source) == pageUrl)) &&
                browserEngineNavigationRequestGenerations.getOrDefault(source.tabId, 0L) == requestGeneration
        is ExternalAppHandoffSource.Preview -> isExternalAppSourceSnapshotCurrent(
            source = source,
            navigationGeneration = navigationGeneration,
            pageUrl = pageUrl,
        )
    }

    private fun isExternalAppPromptCurrent(pending: PendingExternalAppPrompt): Boolean =
        isExternalAppRequestSourceCurrent(
            source = pending.source,
            documentGeneration = pending.sourceDocumentGeneration,
            requestGeneration = pending.sourceRequestGeneration,
            navigationGeneration = pending.sourceNavigationGeneration,
            pageUrl = pending.sourcePageUrl,
        )

    private fun isExternalAppSourceSnapshotCurrent(
        source: ExternalAppHandoffSource,
        navigationGeneration: Int,
        pageUrl: String?,
    ): Boolean = isExternalAppSourceCurrent(source) &&
        currentExternalAppSourceNavigationGeneration(source) == navigationGeneration &&
        currentExternalAppSourcePageUrl(source) == pageUrl

    private fun currentExternalAppSourceNavigationGeneration(
        source: ExternalAppHandoffSource,
    ): Int = when (source) {
        is ExternalAppHandoffSource.Tab ->
            navigationGenerations.getOrDefault(source.tabId, 0)
        is ExternalAppHandoffSource.Preview -> source.generation
    }

    private fun currentExternalAppSourcePageUrl(source: ExternalAppHandoffSource): String? =
        when (source) {
            is ExternalAppHandoffSource.Tab -> {
                val recovery = externalAppNavigationRecoveries[source.tabId]
                if (
                    recovery?.restored == true &&
                    recovery.session === source.session &&
                    recovery.navigationGeneration == navigationGenerations[source.tabId]
                ) {
                    recovery.targetUrl
                } else {
                    pageUrls[source.tabId]
                        ?: tabs.firstOrNull { tab -> tab.id == source.tabId }?.url
                }
            }
            is ExternalAppHandoffSource.Preview -> externalLinkPreviewState
                ?.takeIf { state -> state.sessionId == source.sessionId }
                ?.currentUrl
        }

    private fun rememberExternalAppNavigationRecovery(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        targetUrl: String,
    ) {
        val sourceUrl = BrowserUriPolicy.normalizeHttpUrl(session.historyUrlAtOffset(0)) ?: return
        if (ExternalNavigationRollbackRules.isAtSource(sourceUrl, targetUrl)) return
        val currentTab = tabs.firstOrNull { tab -> tab.id == tabId } ?: return
        val sourceTab = listOfNotNull(navigationSourceTabs[tabId], currentTab)
            .firstOrNull { tab -> ExternalNavigationRollbackRules.isAtSource(tab.url, sourceUrl) }
            ?: currentTab.copy(
                url = sourceUrl,
                title = "",
                isLoading = false,
                progress = 100,
                error = null,
                failureKind = null,
                httpStatusCode = null,
            )
        externalAppNavigationRecoveries[tabId] = ExternalAppNavigationRecovery(
            session = session,
            targetUrl = targetUrl,
            sourceTab = sourceTab,
            navigationGeneration = navigationGenerations.getOrDefault(tabId, 0),
        )
    }

    private fun clearExternalAppNavigationRecovery(source: ExternalAppHandoffSource) {
        if (source is ExternalAppHandoffSource.Tab) {
            externalAppNavigationRecoveries.remove(source.tabId)
        }
    }

    private fun restoreExternalAppNavigationSource(event: BrowserEngineEvent): Boolean {
        val recovery = externalAppNavigationRecoveries[event.tabId] ?: return false
        if (
            browserEngineSessions[event.tabId] !== recovery.session ||
            navigationGenerations[event.tabId] != recovery.navigationGeneration ||
            event.address != recovery.targetUrl ||
            !ExternalNavigationRollbackRules.isAtSource(
                recovery.sourceTab.url,
                recovery.session.historyUrlAtOffset(0),
            )
        ) {
            externalAppNavigationRecoveries.remove(event.tabId)
            return false
        }
        recovery.restored = true
        navigationSourceTabs.remove(event.tabId)
        pendingLocalSyncNavigationUrls.remove(event.tabId)
        clearRemoteSyncNavigationTracking(event.tabId)
        pageUrls[event.tabId] = recovery.sourceTab.url
        updateTab(event.tabId) { tab ->
            tab.copy(
                url = recovery.sourceTab.url,
                title = recovery.sourceTab.title,
                isLoading = false,
                progress = 100,
                canGoBack = recovery.sourceTab.canGoBack,
                canGoForward = recovery.sourceTab.canGoForward,
                error = null,
                failureKind = null,
                httpStatusCode = recovery.sourceTab.httpStatusCode,
            )
        }
        persist()
        return true
    }

    private fun clearExternalNavigationRollback(source: ExternalAppHandoffSource) {
        if (
            pendingExternalNavigationRollback?.let { rollback ->
                rollback.tabId == source.policyTabId() &&
                    rollback.session === source.engineSession()
            } == true
        ) {
            pendingExternalNavigationRollback = null
        }
    }

    private fun invalidateExternalAppPromptForNavigation(policyTabId: String) {
        if (pendingExternalAppPrompt?.source?.policyTabId() != policyTabId) return
        pendingExternalAppPrompt = null
        externalAppPrompt = null
    }

    private fun openExternalAppFallback(
        source: ExternalAppHandoffSource,
        url: String,
        grant: ExternalNavigationGrant?,
    ) {
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return
        val fallbackGrant = ExternalNavigationGrantRules.resumeInBrowser(
            grant = grant,
            url = safeUrl,
            nowElapsedRealtime = SystemClock.elapsedRealtime(),
        )
        when (source) {
            is ExternalAppHandoffSource.Tab -> if (isExternalAppSourceCurrent(source)) {
                if (source.target == BrowserEngineNavigationTarget.New) {
                    openExternalAppFallbackPopup(source.tabId, safeUrl, fallbackGrant)
                } else {
                    leaveSiteCapsule()
                    submitAddress(safeUrl, SearchMode.Web, fallbackGrant)
                }
            }
            is ExternalAppHandoffSource.Preview -> currentExternalLinkPreviewGeckoRuntime(
                sessionId = source.sessionId,
                generation = source.generation,
                session = source.session,
            )?.let { runtime ->
                fallbackGrant?.let { externalNavigationGrants[runtime.policyTab.id] = it }
                navigateExternalLinkPreviewGecko(runtime, safeUrl)
            }
        }
    }

    private fun openExternalAppFallbackPopup(
        openerTabId: String,
        url: String,
        grant: ExternalNavigationGrant?,
    ) {
        val popupTabId = createGeckoPopupTab(openerTabId) ?: return
        val session = browserEngineSessionFor(popupTabId)
        if (handlePendingPopupNavigation(popupTabId, session, url).isBlocked) return
        updateTab(popupTabId) { tab ->
            tab.copy(url = url, title = "", isLoading = true, progress = 0)
        }
        grant?.copy(sourceUrl = null)?.let {
            externalNavigationGrants[popupTabId] = it
            pendingInitialExternalNavigationGrants[popupTabId] = it
        }
        markLocalSyncNavigationPending(popupTabId, url)
        loadGeckoWithPrivacy(popupTabId, session, url)
    }

    private fun isExternalAppSourceCurrent(source: ExternalAppHandoffSource): Boolean = when (source) {
        is ExternalAppHandoffSource.Tab -> {
            val tab = tabs.firstOrNull { candidate -> candidate.id == source.tabId }
            tab?.profileId == source.profileId &&
                tab.isIncognito == source.isPrivate &&
                selectedTabId == source.tabId &&
                activeProfileId == source.profileId &&
                externalLinkPreviewState == null &&
                browserEngineSessions[source.tabId] === source.session
        }
        is ExternalAppHandoffSource.Preview -> currentExternalLinkPreviewGeckoRuntime(
            sessionId = source.sessionId,
            generation = source.generation,
            session = source.session,
        ) != null
    }

    private fun ExternalAppHandoffSource.policyTabId(): String = when (this) {
        is ExternalAppHandoffSource.Tab -> tabId
        is ExternalAppHandoffSource.Preview -> session.tabId
    }

    private fun ExternalAppHandoffSource.engineSession(): AndroidBrowserEngineSessionPort =
        when (this) {
            is ExternalAppHandoffSource.Tab -> session
            is ExternalAppHandoffSource.Preview -> session
        }

    private fun updateExternalNavigationGrant(
        tabId: String,
        url: String,
        sourceUrl: String?,
        isForMainFrame: Boolean,
        hasGesture: Boolean,
        isRedirect: Boolean,
        nowElapsedRealtime: Long,
    ) {
        if (isForMainFrame && hasGesture) {
            browserOnlyExternalAppSites.remove(tabId)
            pendingExternalAppFeedback?.takeIf { it.source.policyTabId() == tabId }
                ?.let { dismissExternalAppFeedback(it.feedback.id) }
        }
        val updatedGrant = if (isForMainFrame && hasGesture) {
            ExternalNavigationGrantRules.start(
                url = url,
                nowElapsedRealtime = nowElapsedRealtime,
                sourceUrl = sourceUrl,
            )
        } else {
            externalNavigationGrants[tabId]?.let { grant ->
                ExternalNavigationGrantRules.followRedirect(
                    grant = grant,
                    url = url,
                    isForMainFrame = isForMainFrame,
                    isRedirect = isRedirect,
                    nowElapsedRealtime = nowElapsedRealtime,
                )
            }
        }
        if (updatedGrant == null) externalNavigationGrants.remove(tabId)
        else externalNavigationGrants[tabId] = updatedGrant
    }

    private fun scheduleExternalNavigationRollback(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        navigationGeneration: Int,
        grant: ExternalNavigationGrant?,
        isRedirect: Boolean,
    ) {
        val sourceUrl = grant?.sourceUrl?.takeIf { isRedirect } ?: return
        val rollback = ExternalNavigationRollback(
            tabId = tabId,
            session = session,
            navigationGeneration = navigationGeneration,
            sourceUrl = sourceUrl,
        )
        pendingExternalNavigationRollback = rollback
        rollback.session.execute(BrowserEngineCommands.stop())
        retryExternalNavigationRollback(rollback)
    }

    private fun completeExternalNavigationRollback(
        rollback: ExternalNavigationRollback,
        clearIfStillAtSource: Boolean = false,
    ) {
        if (pendingExternalNavigationRollback !== rollback) return
        val currentNavigationGeneration = navigationGenerations.getOrDefault(rollback.tabId, 0)
        val regularSessionIsCurrent = browserEngineSessions[rollback.tabId] === rollback.session &&
            (
                currentNavigationGeneration == rollback.navigationGeneration ||
                    rollback.restoringSource &&
                    currentNavigationGeneration == rollback.navigationGeneration + 1
                )
        val previewSessionIsCurrent = externalLinkPreviewRuntime?.let { runtime ->
            runtime.policyTab.id == rollback.tabId &&
                runtime.geckoBinding.session === rollback.session &&
                runtime.generation == rollback.navigationGeneration
        } == true
        if (!regularSessionIsCurrent && !previewSessionIsCurrent) {
            pendingExternalNavigationRollback = null
            return
        }
        if (
            ExternalNavigationRollbackRules.isAtSource(
                sourceUrl = rollback.sourceUrl,
                currentUrl = rollback.session.historyUrlAtOffset(0),
            )
        ) {
            if (rollback.restoringSource) {
                pendingExternalNavigationRollback = null
                rollback.session.execute(
                    BrowserEngineCommands.replaceHistory(rollback.sourceUrl),
                )
            } else if (clearIfStillAtSource) {
                pendingExternalNavigationRollback = null
            }
            return
        }
        if (rollback.restoringSource) return
        val previousUrl = rollback.session.historyUrlAtOffset(-1)
        if (
            ExternalNavigationRollbackRules.canGoBackToSource(
                sourceUrl = rollback.sourceUrl,
                previousUrl = previousUrl,
            )
        ) {
            rollback.restoringSource = true
            rollback.session.execute(BrowserEngineCommands.back())
        }
    }

    private fun retryExternalNavigationRollbackAfterResume() {
        val rollback = pendingExternalNavigationRollback ?: return
        retryExternalNavigationRollback(rollback)
    }

    private fun retryExternalNavigationRollback(rollback: ExternalNavigationRollback) {
        mainHandler.post {
            completeExternalNavigationRollback(rollback)
        }
        EXTERNAL_NAVIGATION_ROLLBACK_RESUME_RETRY_DELAYS_MILLIS.forEach { delayMillis ->
            mainHandler.postDelayed(
                {
                    completeExternalNavigationRollback(
                        rollback = rollback,
                        clearIfStillAtSource = delayMillis ==
                            EXTERNAL_NAVIGATION_ROLLBACK_RESUME_RETRY_DELAYS_MILLIS.last(),
                    )
                },
                delayMillis,
            )
        }
    }

    private fun completeExternalNavigationRollback(tabId: String) {
        val rollback = pendingExternalNavigationRollback?.takeIf { it.tabId == tabId } ?: return
        completeExternalNavigationRollback(rollback)
    }

    private fun clearExternalNavigationGrantForCallback(
        tabId: String,
        callbackUrl: String?,
        currentBrowserUrl: String?,
        nowElapsedRealtime: Long = SystemClock.elapsedRealtime(),
    ): Boolean {
        val grant = externalNavigationGrants[tabId] ?: return false
        if (
            ExternalNavigationGrantRules.shouldClearForMainFrameCallback(
                grant = grant,
                callbackUrl = callbackUrl,
                currentBrowserUrl = currentBrowserUrl,
                nowElapsedRealtime = nowElapsedRealtime,
            )
        ) {
            externalNavigationGrants.remove(tabId)
            return true
        }
        return false
    }

    private fun clearExternalNavigationAuthorization(tabId: String) {
        pendingExternalAppFeedback?.takeIf { it.source.policyTabId() == tabId }
            ?.let { dismissExternalAppFeedback(it.feedback.id) }
        browserOnlyExternalAppSites.remove(tabId)
        cancelPendingAutomaticExternalAppRequest(tabId)
        pendingNativePopupNavigations.remove(tabId)
        browserEngineNavigationRequestGenerations[tabId]?.let { generation ->
            browserEngineNavigationRequestGenerations[tabId] = generation + 1L
        }
        externalNavigationGrants.remove(tabId)
        pendingInitialExternalNavigationGrants.remove(tabId)
        navigationSourceTabs.remove(tabId)
        externalAppNavigationRecoveries.remove(tabId)
        if (pendingExternalNavigationRollback?.tabId == tabId) {
            pendingExternalNavigationRollback = null
        }
    }

    private fun activatePendingInitialExternalNavigationGrant(
        tabId: String,
        pageUrl: String,
        nowElapsedRealtime: Long = SystemClock.elapsedRealtime(),
    ): Boolean {
        val pendingGrant = pendingInitialExternalNavigationGrants.remove(tabId) ?: return false
        if (
            pendingGrant.currentUrl == BrowserUriPolicy.normalizeHttpUrl(pageUrl) &&
            ExternalNavigationGrantRules.isActive(pendingGrant, nowElapsedRealtime)
        ) {
            externalNavigationGrants[tabId] = pendingGrant
            return true
        }
        return false
    }

    fun openPageExternally(tabId: String) {
        if (destroyed) return
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val url = tab.url
        if (url == BLANK_URL) return
        val profileId = tab.profileId
        val isPrivate = tab.isIncognito
        val selectedTabIdAtLookup = selectedTabId
        val activeProfileIdAtLookup = activeProfileId
        val navigationGeneration = navigationGenerations.getOrDefault(tabId, 0)
        externalAppLookupExecutor.execute {
            val prepared = runCatching {
                externalApps.prepareWebUrlInChosenApp(url)
            }.getOrNull()
            mainHandler.post {
                if (
                    destroyed ||
                    selectedTabId != selectedTabIdAtLookup ||
                    activeProfileId != activeProfileIdAtLookup ||
                    navigationGenerations.getOrDefault(tabId, 0) != navigationGeneration ||
                    tabs.none { current ->
                        current.id == tabId && current.url == url &&
                            current.profileId == profileId && current.isIncognito == isPrivate
                    }
                ) return@post
                when (prepared?.let(externalApps::openWebUrlInChosenApp)) {
                    ExternalLaunchResult.Launched -> browserEngineSessions[tabId]?.let { session ->
                        showExternalAppFeedback(
                            url,
                            ExternalAppHandoffSource.Tab(tabId, profileId, isPrivate, session),
                        )
                    }
                    ExternalLaunchResult.AppChooserShown -> Unit
                    is ExternalLaunchResult.OpenInBrowser,
                    ExternalLaunchResult.Unsupported,
                    null,
                    -> Toast.makeText(
                        activity,
                        activity.getString(R.string.toast_no_external_app),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    internal fun openReturnedExternalAppLink(url: String): Boolean {
        val pending = pendingExternalAppHandoff ?: return false
        pendingExternalAppHandoff = null
        val nowElapsedRealtime = SystemClock.elapsedRealtime()
        val returnedUrl = ExternalAppHandoffRules.returnedUrl(
            handoff = pending.match,
            url = url,
            nowElapsedRealtime = nowElapsedRealtime,
        ) ?: return false
        return when (val source = pending.source) {
            is ExternalAppHandoffSource.Preview -> {
                val runtime = externalLinkPreviewRuntime?.takeIf { candidate ->
                    candidate.sessionId == source.sessionId &&
                        candidate.generation == source.generation &&
                        candidate.policyTab.profileId == source.profileId &&
                        candidate.geckoBinding.session === source.session
                } ?: return false
                if (
                    pendingExternalNavigationRollback?.let { rollback ->
                        rollback.tabId == runtime.policyTab.id &&
                            rollback.session === source.session
                    } == true
                ) {
                    pendingExternalNavigationRollback = null
                }
                externalNavigationGrants.remove(runtime.policyTab.id)
                clearExternalLinkPreviewAppHandoff(runtime.sessionId)
                navigateExternalLinkPreviewGecko(runtime, returnedUrl)
                true
            }
            is ExternalAppHandoffSource.Tab -> {
                val tab = tabs.firstOrNull { candidate -> candidate.id == source.tabId }
                val sourceIsCurrent = tab?.profileId == source.profileId &&
                    tab.isIncognito == source.isPrivate &&
                    selectedTabId == source.tabId &&
                    activeProfileId == source.profileId &&
                    externalLinkPreviewState == null &&
                    browserEngineSessions[source.tabId] === source.session
                if (!sourceIsCurrent) return false
                if (
                    pendingExternalNavigationRollback?.let { rollback ->
                        rollback.tabId == source.tabId && rollback.session === source.session
                    } == true
                ) {
                    pendingExternalNavigationRollback = null
                }
                submitAddress(returnedUrl)
                true
            }
        }
    }

    fun summarizeSelectedPageWithAssistant() = summarizePageWithAssistant(selectedTabId)

    fun summarizePageWithAssistant(tabId: String) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val request = AssistantSummaryRequest.create(
            url = tab.url,
            title = tab.title,
            instruction = activity.getString(R.string.assistant_summary_prompt),
        ) ?: return
        if (assistantSummary.launch(request) == AssistantSummaryResult.Unsupported) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_assistant_unavailable),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun extractSelectedPageForReader(onResult: (ReaderExtractionResult) -> Unit) {
        val tab = selectedTab
        if (
            !tab.url.startsWith("https://", ignoreCase = true) &&
            !tab.url.startsWith("http://", ignoreCase = true)
        ) {
            onResult(ReaderExtractionResult.Failure(ReaderExtractionFailure.UnsupportedPage))
            return
        }
        val engineSession = browserEngineSessions[tab.id]
        if (engineSession == null) {
            onResult(ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse))
            return
        }
        val expectedUrl = tab.url
        val expectedNavigationGeneration = navigationGenerations.getOrDefault(tab.id, 0)
        engineSession.extractPageForReader { result ->
            val currentTab = tabs.firstOrNull { candidate -> candidate.id == tab.id }
            if (
                destroyed ||
                selectedTabId != tab.id ||
                currentTab?.url != expectedUrl ||
                navigationGenerations.getOrDefault(tab.id, 0) !=
                expectedNavigationGeneration ||
                browserEngineSessions[tab.id] !== engineSession
            ) {
                onResult(
                    ReaderExtractionResult.Failure(
                        ReaderExtractionFailure.InvalidResponse,
                    ),
                )
            } else {
                onResult(ReaderExtractionParser.parseJson(result))
            }
        }
    }

    fun saveSelectedPageToReader(onResult: (ReaderExtractionResult) -> Unit) {
        val sourceProfileId = selectedTab.profileId
        val expectedUrl = BrowserUriPolicy.normalizeHttpUrl(selectedTab.url)
        if (selectedTab.isIncognito || expectedUrl == null) {
            onResult(ReaderExtractionResult.Failure(ReaderExtractionFailure.UnsupportedPage))
            return
        }
        extractSelectedPageForReader { result ->
            val document = (result as? ReaderExtractionResult.Success)?.document
            if (document == null) {
                onResult(result)
                return@extractSelectedPageForReader
            }
            if (BrowserUriPolicy.normalizeHttpUrl(document.sourceUrl) != expectedUrl) {
                onResult(ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse))
                return@extractSelectedPageForReader
            }
            ReaderLibraryRepository.get(activity).saveSnapshotWithResult(
                document = document,
                progress = 0f,
                isPrivate = false,
                sourceProfileId = sourceProfileId,
            ) { snapshot ->
                onResult(
                    if (snapshot == null) {
                        ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse)
                    } else {
                        result
                    },
                )
            }
        }
    }

    fun saveLinkPeekToReader(
        previewView: View,
        expectedUrl: String,
        onResult: (ReaderExtractionResult) -> Unit,
    ) {
        val safeExpectedUrl = BrowserUriPolicy.normalizeHttpUrl(expectedUrl)
        val binding = geckoLinkPeekBindings[previewView]
        val sourceTab = binding?.sourceTabId?.let { sourceTabId ->
            tabs.firstOrNull { tab -> tab.id == sourceTabId }
        }
        if (
            safeExpectedUrl == null ||
            binding == null ||
            sourceTab == null ||
            sourceTab.isIncognito
        ) {
            onResult(ReaderExtractionResult.Failure(ReaderExtractionFailure.UnsupportedPage))
            return
        }
        if (
            binding.isLoading ||
            binding.progress < 100 ||
            !isCurrentLinkPeekPreview(previewView, binding, safeExpectedUrl)
        ) {
            onResult(ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse))
            return
        }

        binding.session.extractPageForReader { rawResult ->
            if (!isCurrentLinkPeekPreview(previewView, binding, safeExpectedUrl)) {
                onResult(ReaderExtractionResult.Failure(ReaderExtractionFailure.InvalidResponse))
                return@extractPageForReader
            }
            val result = ReaderExtractionParser.parseJson(rawResult)
            val document = (result as? ReaderExtractionResult.Success)?.document
            if (
                document == null ||
                BrowserUriPolicy.normalizeHttpUrl(document.sourceUrl) != safeExpectedUrl
            ) {
                onResult(
                    result.takeIf { document == null }
                        ?: ReaderExtractionResult.Failure(
                            ReaderExtractionFailure.InvalidResponse,
                        ),
                )
                return@extractPageForReader
            }
            ReaderLibraryRepository.get(activity).saveSnapshotWithResult(
                document = document,
                progress = 0f,
                isPrivate = false,
                sourceProfileId = sourceTab.profileId,
            ) { snapshot ->
                if (snapshot == null) {
                    onResult(
                        ReaderExtractionResult.Failure(
                            ReaderExtractionFailure.InvalidResponse,
                        ),
                    )
                    return@saveSnapshotWithResult
                }
                if (isCurrentLinkPeekPreview(previewView, binding, safeExpectedUrl)) {
                    contentActions.dismiss()
                }
                onResult(result)
            }
        }
    }

    private fun isCurrentLinkPeekPreview(
        previewView: View,
        binding: GeckoLinkPeekBinding,
        expectedUrl: String,
    ): Boolean = !destroyed &&
        geckoLinkPeekBindings[previewView] === binding &&
        contentActions.isLinkPeekVisible &&
        contentActions.revision == binding.contentRevision &&
        (contentActions.sourceTabId ?: selectedTabId) == binding.sourceTabId &&
        selectedTabId == binding.sourceTabId &&
        tabs.firstOrNull { tab -> tab.id == binding.sourceTabId }?.isIncognito == false &&
        binding.committedUrl == expectedUrl &&
        !binding.isLoading

    fun openFindInPage(): Boolean {
        val tab = selectedTab
        if (tab.url == BLANK_URL) return false
        val session = browserEngineSessions[tab.id] ?: return false
        closeFindInPage()
        findInPageSession = FindInPageSession(
            id = ++nextFindInPageSessionId,
            tabId = tab.id,
            geckoSession = session,
            navigationGeneration = navigationGenerations.getOrDefault(tab.id, 0),
        )
        findInPageState = FindInPageState(tabId = tab.id)
        return true

    }

    private fun isFindInPageSessionCurrent(session: FindInPageSession): Boolean {
        if (session.geckoSession != null) {
            val previewRuntime = externalLinkPreviewRuntime
            if (
                previewRuntime?.policyTab?.id == session.tabId &&
                previewRuntime.geckoBinding.session === session.geckoSession
            ) {
                return previewRuntime.generation == session.navigationGeneration &&
                    ExternalLinkPreviewRules.isCurrent(
                        state = externalLinkPreviewState,
                        sessionId = previewRuntime.sessionId,
                        generation = previewRuntime.generation,
                    )
            }
            return selectedTabId == session.tabId &&
                browserEngineSessions[session.tabId] === session.geckoSession &&
                navigationGenerations.getOrDefault(session.tabId, 0) ==
                session.navigationGeneration
        }

        return false
    }

    fun updateFindInPageQuery(query: String) {
        val session = findInPageSession ?: return
        val state = findInPageState?.takeIf { it.tabId == session.tabId } ?: return
        val updated = FindInPageRules.withQuery(state, query)
        if (updated === state) return
        findInPageState = updated
        if (query.isEmpty()) {
            session.geckoSession?.clearFindInPage()
        } else {
            session.geckoSession?.findInPage(
                query = query,
                forward = true,
            ) findComplete@{ result ->
                val currentSession = findInPageSession
                val currentState = findInPageState
                if (
                    result == null ||
                    currentSession?.id != session.id ||
                    currentState?.tabId != session.tabId ||
                    currentState.query != query ||
                    !isFindInPageSessionCurrent(session)
                ) {
                    return@findComplete
                }
                findInPageState = FindInPageRules.withResult(
                    state = currentState,
                    activeMatchOrdinal = result.activeMatchOrdinal,
                    matchCount = result.matchCount,
                    isDoneCounting = result.isDoneCounting,
                )
            }
        }
    }

    fun findNextInPage(forward: Boolean): Boolean {
        val session = findInPageSession ?: return false
        val state = findInPageState ?: return false
        if (!FindInPageRules.canNavigate(state)) return false
        session.geckoSession?.findInPage(
            query = state.query,
            forward = forward,
        ) findComplete@{ result ->
            val currentSession = findInPageSession
            val currentState = findInPageState
            if (
                result == null ||
                currentSession?.id != session.id ||
                currentState?.tabId != session.tabId ||
                currentState.query != state.query ||
                !isFindInPageSessionCurrent(session)
            ) {
                return@findComplete
            }
            findInPageState = FindInPageRules.withResult(
                state = currentState,
                activeMatchOrdinal = result.activeMatchOrdinal,
                matchCount = result.matchCount,
                isDoneCounting = result.isDoneCounting,
            )
        }
        return true
    }

    fun closeFindInPage() {
        val session = findInPageSession
        findInPageSession = null
        findInPageState = null
        nextFindInPageSessionId++

        session?.geckoSession?.clearFindInPage()
    }

    fun shareSelectedPage() = sharePage(selectedTabId)

    fun copyLink(url: String) {
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(
            ClipData.newPlainText(
                activity.getString(R.string.external_link_preview_copy_label),
                safeUrl,
            ),
        )
        Toast.makeText(activity, R.string.toast_link_copied, Toast.LENGTH_SHORT).show()
    }

    fun shareLink(url: String) {
        val request = PageShareRequest.create(url = url, title = "") ?: return
        if (pageShare.launch(request) == PageShareResult.Unsupported) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_no_matching_app),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun sharePage(tabId: String) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val request = PageShareRequest.create(
            url = tab.url,
            title = tab.title,
        ) ?: return
        if (pageShare.launch(request) == PageShareResult.Unsupported) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_no_matching_app),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun printSelectedPage() = printPage(selectedTabId)

    internal fun clickFirefoxExtensionAction(key: GeckoExtensionActionKey): Boolean =
        !BuildConfig.SYSTEM_WEBVIEW_ONLY &&
            usesGeckoEngine &&
            browserEngineSessionFactory.clickExtensionAction(key)

    internal fun openSelectedFirefoxExtensionOptionsPage(
        target: GeckoExtensionOptionsTarget,
    ): Boolean {
        if (!usesGeckoEngine) return false
        val ownerTab = selectedTab.takeUnless(BrowserTab::isIncognito) ?: return false
        return createFirefoxExtensionOptionsTab(
            openerTabId = ownerTab.id,
            isPrivate = false,
            title = target.title,
            url = target.url,
        ) != null
    }

    internal fun dismissFirefoxExtensionPopup() {
        if (!BuildConfig.SYSTEM_WEBVIEW_ONLY && usesGeckoEngine) {
            browserEngineSessionFactory.dismissExtensionPopup()
        }
        releaseFirefoxExtensionPopupView()
    }

    private fun showFirefoxExtensionChoice(
        popup: GeckoExtensionPopupIdentity,
        request: BrowserEngineWebPromptRequest,
    ) {
        firefoxExtensionChoice?.let { completeFirefoxExtensionChoice(it.id, null) }
        val prompt = BrowserWebPromptRules.sanitized(
            id = ++webPromptSequence,
            tabId = popup.owner.tabId,
            kind = request.kind,
            title = request.title,
            message = request.message,
            defaultValue = request.defaultValue,
            choices = request.choices,
            allowMultiple = request.allowMultiple,
        )
        if (prompt == null || prompt.choices.isEmpty()) {
            request.response.dismiss()
            return
        }
        firefoxExtensionChoiceResponse = request.response
        firefoxExtensionChoice = prompt
    }

    internal fun completeFirefoxExtensionChoice(promptId: Long, value: String?) {
        if (firefoxExtensionChoice?.id != promptId) return
        val response = firefoxExtensionChoiceResponse
        firefoxExtensionChoiceResponse = null
        firefoxExtensionChoice = null
        if (value == null) response?.dismiss() else response?.confirm(value)
    }

    private fun releaseFirefoxExtensionPopupView() {
        firefoxExtensionChoice?.let { completeFirefoxExtensionChoice(it.id, null) }
        firefoxExtensionPopupView?.let(browserEngineSessionFactory::releaseExtensionPopupView)
        firefoxExtensionPopupView = null
        firefoxExtensionPopupIdentity = null
    }

    private fun openFirefoxExtensionOptionsPage(
        owner: GeckoExtensionSessionIdentity,
        title: String,
        url: String,
    ): String? {
        if (
            browserEngineSessions[owner.tabId] == null ||
            browserEngineSessionFactory.extensionSessionIdentity(owner.tabId) != owner
        ) {
            return null
        }
        return createFirefoxExtensionOptionsTab(
            openerTabId = owner.tabId,
            isPrivate = owner.isPrivate,
            title = title,
            url = url,
        )
    }

    private fun createFirefoxExtensionOptionsTab(
        openerTabId: String,
        isPrivate: Boolean,
        title: String,
        url: String,
        preparedSession: BrowserEnginePreparedSession? = null,
        preopenedBlank: Boolean = false,
    ): String? {
        val chrome = FirefoxExtensionOptionsTabChrome.create(title, url) ?: return null
        val tabId = createBackgroundTab(
            initialUrl = BLANK_URL,
            isIncognito = isPrivate,
            openerTabId = openerTabId,
            transientPopup = true,
        ) ?: return null
        transientPopupTabIds.remove(tabId)
        firefoxExtensionOptionsTabs[tabId] = chrome
        if (
            preparedSession != null &&
            !browserEngineSessionFactory.prepareSession(tabId, preparedSession)
        ) {
            closeTab(tabId)
            return null
        }
        val session = browserEngineSessionFor(tabId)
        if (!preopenedBlank && !session.loadExtensionUrl(chrome.initialUrl)) {
            closeTab(tabId)
            return null
        }
        selectTab(tabId)
        return tabId
    }

    fun printPage(tabId: String) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (tab.url == BLANK_URL) return
        if (browserEngineSessions[tab.id]?.printPage() != true) showPrintingUnavailable()
    }

    private fun showPrintingUnavailable() {
        Toast.makeText(
            activity,
            activity.getString(R.string.toast_printing_unavailable),
            Toast.LENGTH_SHORT,
        ).show()
    }

    fun selectTab(tabId: String) {
        if (activeTabs.none { it.id == tabId }) return
        if (activeCapsuleTabId != null && activeCapsuleTabId != tabId) leaveSiteCapsule()
        val nowMillis = System.currentTimeMillis()
        touchTab(selectedTabId, nowMillis)
        touchTab(tabId, nowMillis)
        markResidentSessionAccess(tabId)
        scheduleResidentSessionTrim()
        pruneStaleTabs(nowMillis)
        if (tabId == selectedTabId) {
            persist()
            return
        }
        clearPermissionActivity(selectedTabId)
        updateSelectedTabId(tabId)
        rememberSelectedTab(activeProfileId, tabId)
        notifyMediaStateChanged()
        persist()
    }

    internal fun selectTabFromAddressBarSwipe(tabId: String) {
        // Selection updates recency and clears the swipe order. Only a swipe carries it forward.
        val order = if (automaticTabSortingEnabled) {
            AddressBarSwipeOrder(addressBarSwipeTabs, SystemClock.elapsedRealtime())
        } else {
            null
        }
        selectTab(tabId)
        addressBarSwipeOrder = order
    }

    fun selectAdjacentTab(forward: Boolean): Boolean {
        val activeTabIds = activeTabs.map(BrowserTab::id)
        val targetTabId = BrowserHardwareInputRules.adjacentTabId(
            tabIds = activeTabIds,
            selectedTabId = selectedTabId,
            forward = forward,
        ) ?: return false
        selectTab(targetTabId)
        return selectedTabId == targetTabId
    }

    fun openSnoozedWakeTab(tabId: String, onOpened: () -> Unit = {}): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId && !it.isIncognito } ?: return false
        if (tab.profileId != activeProfileId || tab.profileId in lockedProfileIds) {
            requestProfileSelection(tab.profileId) { selected ->
                if (selected) openSnoozedWakeTabNow(tabId, onOpened)
            }
            return true
        }
        return openSnoozedWakeTabNow(tabId, onOpened)
    }

    private fun openSnoozedWakeTabNow(tabId: String, onOpened: () -> Unit): Boolean {
        if (activeTabs.none { tab -> tab.id == tabId && !tab.isIncognito }) return false
        selectTab(tabId)
        if (selectedTabId != tabId) return false
        onOpened()
        return true
    }

    fun switchToOpenTab(tabId: String): Boolean {
        if (tabId == selectedTabId || activeTabs.none { it.id == tabId }) return false
        val blankSourceTabId = selectedTab.takeIf(BrowserTab::isFreshBlankTab)?.id
        selectTab(tabId)
        blankSourceTabId?.let(::closeTab)
        return true
    }

    fun setBlankTabIncognito(enabled: Boolean): Boolean {
        val tab = selectedTab
        if (isSyncedProfile(tab.profileId)) return false
        if (tab.url != BLANK_URL || tab.isIncognito == enabled) return false
        if (enabled && !isProfileIsolationSupported) {
            Toast.makeText(
                activity,
                activity.getString(R.string.toast_incognito_unsupported),
                Toast.LENGTH_SHORT,
            ).show()
            return false
        }
        val wasLastIncognitoTab = tab.isIncognito && tabs.count(BrowserTab::isIncognito) == 1
        if (wasLastIncognitoTab) prepareIncognitoProfileForRemoval()
        removeTabResources(tab.id, preserveFaviconGeneration = true)
        updateTab(tab.id) {
            it.copy(
                isIncognito = enabled,
                title = "",
                progress = 0,
                isLoading = false,
                canGoBack = false,
                canGoForward = false,
                blockedCount = 0,
                error = null,
                failureKind = null,
                httpStatusCode = null,
                syncCandyId = when {
                    enabled -> null
                    isBoundSyncProfile(it.profileId) ->
                        it.syncCandyId ?: UUID.randomUUID().toString()
                    else -> it.syncCandyId
                },
            )
        }
        if (tab.isIncognito) clearUnusedIncognitoProfiles()
        reconcileCandyTrailForks(System.currentTimeMillis())
        engineViewRevision++
        persist()
        return true
    }

    fun closeTab(tabId: String) = closeTab(tabId, offerUndo = false)

    fun closeTabFromUser(tabId: String) = closeTab(tabId, offerUndo = true)

    private fun closeTab(tabId: String, offerUndo: Boolean) {
        val nowMillis = System.currentTimeMillis()
        val index = tabs.indexOfFirst { it.id == tabId }
        if (index < 0) return
        val closingTab = tabs[index]
        if (!TabDeletionRules.canDelete(closingTab)) return
        val canUndo = offerUndo && isClosedTabUndoEnabled &&
            !isSessionEphemeralTab(tabId) && !isSyncedProfile(closingTab.profileId)
        if (offerUndo) dismissClosedTabUndo()
        val closedAtMillis = android.os.SystemClock.elapsedRealtime()
        val originalTrail = candyTrails[tabId]
        val originalPreview = previews[tabId]
        val originalFavicon = favicons[tabId]
        val originalStack = tabStacks.firstOrNull { tabId in it.tabIds }
        val wasSelected = selectedTabId == tabId
        val originalTabIds = tabs.mapTo(hashSetOf(), BrowserTab::id)
        enqueueSyncedTabClose(closingTab)
        if (activeCapsuleTabId == tabId) leaveSiteCapsule()
        val closesLastIncognitoTab =
            closingTab.isIncognito && tabs.count(BrowserTab::isIncognito) == 1
        if (closesLastIncognitoTab) prepareIncognitoProfileForRemoval()
        val profileIndex = activeTabs.indexOfFirst { it.id == tabId }
        val openerTabId = closingTab.openerTabId
        removeTabResources(tabId, preserveRestorableState = canUndo)
        tabs.removeAt(index)
        if (closingTab.isIncognito) clearUnusedIncognitoProfiles()
        if (selectedTabId == tabId) {
            updateSelectedTabId(
                openerTabId?.takeIf { openerId -> activeTabs.any { it.id == openerId } }
                    ?: activeTabs.getOrNull(profileIndex.coerceAtMost(activeTabs.lastIndex))?.id
                    ?: newTabState(
                        nowMillis = nowMillis,
                        isIncognito = closingTab.isIncognito,
                    ).also(tabs::add).id,
            )
            touchTab(selectedTabId, nowMillis)
            rememberSelectedTab(activeProfileId, selectedTabId)
            markSyncedTabPending(selectedTab)
        }
        reconcileCandyTrailForks(nowMillis)
        persist()
        if (canUndo) {
            closedTabUndoTrail = originalTrail
            closedTabUndoPreview = originalPreview
            closedTabUndoFavicon = originalFavicon
            closedTabUndoStack = originalStack
            closedTabUndoStackAfterClose = originalStack?.let { original ->
                tabStacks.firstOrNull { it.id == original.id }
            }
            closedTabUndoOffer = ClosedTabUndoToken(
                tab = closingTab,
                originalIndex = index,
                wasSelected = wasSelected,
                selectedTabIdAfterClose = selectedTabId,
                replacementTabId = tabs.firstOrNull { it.id !in originalTabIds }?.id,
                closedAtMillis = closedAtMillis,
            )
            mainHandler.postDelayed(closedTabUndoExpiry, ClosedTabUndoRules.DURATION_MILLIS)
        }
    }

    internal fun undoClosedTab(token: ClosedTabUndoToken): Boolean {
        if (closedTabUndoOffer != token || !isClosedTabUndoEnabled || destroyed) return false
        if (profiles.none { it.id == token.tab.profileId }) return false
        val result = ClosedTabUndoRules.restore(
            tabs = tabs,
            selectedTabId = selectedTabId,
            activeProfileId = activeProfileId,
            token = token,
            nowMillis = android.os.SystemClock.elapsedRealtime(),
        ) ?: return false
        mainHandler.removeCallbacks(closedTabUndoExpiry)
        result.removedReplacementTabId?.let(::removeTabResources)
        tabs.clear()
        tabs += result.tabs
        closedTabUndoStack?.let { original ->
            tabStacks.replaceWith(
                TabStackRules.restoreSnoozedMember(
                    stacks = tabStacks,
                    tabs = tabs,
                    restoredTabId = token.tab.id,
                    originalStack = original,
                    stackAfterSnooze = closedTabUndoStackAfterClose,
                ),
            )
        }
        closedTabUndoTrail?.let { candyTrails[token.tab.id] = it }
        closedTabUndoPreview?.takeUnless(Bitmap::isRecycled)?.let { previews[token.tab.id] = it }
        closedTabUndoFavicon?.takeUnless(Bitmap::isRecycled)?.let { storeFavicon(token.tab.id, it) }
        clearClosedTabUndoOffer()
        updateSelectedTabId(result.selectedTabId)
        rememberSelectedTab(activeProfileId, selectedTabId)
        reconcileCandyTrailForks(System.currentTimeMillis())
        restoreSnoozedCandyTrail(token.tab)
        markSyncedTabPending(token.tab)
        enqueueSyncedTab(token.tab.id, forceOpen = true)
        enqueueSyncedTabOrder(token.tab.profileId)
        persist()
        return true
    }

    internal fun dismissClosedTabUndo(token: ClosedTabUndoToken? = closedTabUndoOffer) {
        if (token == null || token != closedTabUndoOffer) return
        mainHandler.removeCallbacks(closedTabUndoExpiry)
        geckoSessionStateStore.delete(token.tab.id)
        webViewStateRepository.delete(token.tab.id)
        candyTrailRepository.delete(token.tab.id)
        previewRepository.delete(token.tab.id)
        clearClosedTabUndoOffer()
    }

    private fun clearClosedTabUndoOffer() {
        closedTabUndoOffer = null
        closedTabUndoTrail = null
        closedTabUndoPreview = null
        closedTabUndoFavicon = null
        closedTabUndoStack = null
        closedTabUndoStackAfterClose = null
    }

    fun closeAllTabs(): Int {
        dismissClosedTabUndo()
        val tabIds = TabDeletionRules.deletableTabIds(activeTabs)
        if (tabIds.isEmpty()) return 0
        removeTabs(
            tabIds = tabIds,
            nowMillis = System.currentTimeMillis(),
            persistChanges = true,
        )
        return tabIds.size
    }

    internal fun closeAllPrivateTabs(): Int {
        val tabIds = tabs.asSequence()
            .filter(BrowserTab::isIncognito)
            .mapTo(linkedSetOf(), BrowserTab::id)
        if (tabIds.isEmpty()) return 0
        dismissClosedTabUndo()
        removeTabs(
            tabIds = tabIds,
            nowMillis = System.currentTimeMillis(),
            persistChanges = true,
        )
        return tabIds.size
    }

    internal val selectedRootTabBackDecision: RootTabBackDecision
        get() = RootTabBackRules.decide(
            tabs = activeTabs,
            selectedTabId = selectedTabId,
        )

    internal fun performSelectedRootTabBack(): RootTabBackDecision {
        val decision = selectedRootTabBackDecision
        when (decision) {
            RootTabBackDecision.ReturnToHome -> openUrl(BLANK_URL)
            RootTabBackDecision.ReturnToOpener -> selectedTab.openerTabId?.let { selectTab(it) }
            RootTabBackDecision.CloseAndReturnToOpener,
            RootTabBackDecision.CloseAndShowTabOverview -> closeTabFromUser(selectedTabId)
            RootTabBackDecision.DelegateToSystem -> Unit
        }
        return decision
    }

    fun snoozeContextLink(
        url: String,
        title: String?,
        wakeAtMillis: Long,
    ): SnoozeUndoToken? {
        val sourceTabId = contextLinkSourceTab()?.id ?: return null
        return snoozeContextLink(
            url = url,
            title = title,
            wakeAtMillis = wakeAtMillis,
            sourceTabId = sourceTabId,
        )
    }

    fun snoozeContextLink(
        url: String,
        title: String?,
        wakeAtMillis: Long,
        sourceTabId: String,
        purpose: String = "",
    ): SnoozeUndoToken? = snoozeContextLink(
        url = url,
        title = title,
        wakeAtMillis = wakeAtMillis,
        sourceTabId = sourceTabId,
        nowMillis = System.currentTimeMillis(),
        purpose = purpose,
    )

    @VisibleForTesting
    internal fun snoozeContextLink(
        url: String,
        title: String?,
        wakeAtMillis: Long,
        sourceTabId: String,
        nowMillis: Long,
        purpose: String = "",
    ): SnoozeUndoToken? {
        if (selectedTabId != sourceTabId) return null
        val sourceTab = tabs.firstOrNull { tab -> tab.id == sourceTabId } ?: return null
        if (
            sourceTab.isIncognito ||
            isSyncedProfile(sourceTab.profileId) ||
            isSessionEphemeralTab(sourceTab.id)
        ) return null
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return null
        val snoozedTab = newTabState(
            url = safeUrl,
            nowMillis = nowMillis,
            isIncognito = false,
            openerTabId = sourceTab.id,
            profileId = sourceTab.profileId,
        ).copy(
            snoozePurpose = SnoozePurposeRules.normalize(purpose),
            title = title.orEmpty().trim().take(MAX_CONTEXT_LINK_TITLE_CHARS).ifEmpty {
                AddressResolver.displayText(safeUrl)
            },
        )
        if (!SnoozeRules.canSnooze(snoozedTab, wakeAtMillis, nowMillis)) return null
        val appliedSnoozedTab = SnoozedTab(
            tab = snoozedTab,
            wakeAtMillis = wakeAtMillis,
            createdAtMillis = nowMillis,
        )
        val updatedSnoozed = (snoozedTabs + appliedSnoozedTab)
            .sortedWith(compareBy<SnoozedTab>({ it.wakeAtMillis }, { it.tab.id }))
        if (!store.saveTabsAndSnoozedImmediately(
                tabs = persistableTabs(tabs),
                selectedTabId = selectedTabId,
                snoozedTabs = updatedSnoozed,
            )
        ) return null

        snoozedTabs.clear()
        snoozedTabs += updatedSnoozed
        snoozeScheduler.schedule(updatedSnoozed, nowMillis)
        runCatching(requestSnoozeNotificationPermission)
        contentActions.dismiss()
        return SnoozeUndoToken(
            tabId = snoozedTab.id,
            appliedSnoozedTab = appliedSnoozedTab,
            originalIndex = (tabs.indexOfFirst { tab -> tab.id == sourceTab.id } + 1)
                .coerceAtLeast(0),
            originalSelectedTabId = selectedTabId,
            selectedTabIdAfterSnooze = selectedTabId,
            replacementTabId = null,
            touchedTabBefore = null,
            touchedTabAfter = null,
        )
    }

    fun snoozeTab(
        tabId: String,
        wakeAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        purpose: String? = null,
    ): SnoozeUndoToken? {
        val index = tabs.indexOfFirst { it.id == tabId }
        if (index < 0) return null
        val tab = tabs[index]
        if (isSyncedProfile(tab.profileId)) return null
        if (isSessionEphemeralTab(tabId)) return null
        if (!SnoozeRules.canSnooze(tab, wakeAtMillis, nowMillis)) return null
        val originalTabStack = tabStacks.firstOrNull { tabId in it.tabIds }
        val updatedSnoozed = (snoozedTabs.filterNot { it.tab.id == tabId } +
            SnoozedTab(
                tab.copy(snoozePurpose = SnoozePurposeRules.normalize(purpose ?: tab.snoozePurpose)),
                wakeAtMillis,
                nowMillis,
            ))
            .sortedWith(compareBy<SnoozedTab>({ it.wakeAtMillis }, { it.tab.id }))
        val profileIndex = activeTabs.indexOfFirst { it.id == tabId }
        val openerTabId = tab.openerTabId
        val updatedTabs = tabs.toMutableList().apply { removeAt(index) }
        val originalSelection = selectedTabId
        var updatedSelection = selectedTabId
        var replacementTabId: String? = null
        var touchedTabBefore: BrowserTab? = null
        var touchedTabAfter: BrowserTab? = null
        if (selectedTabId == tabId) {
            val activeRemaining = updatedTabs.filter { it.profileId == activeProfileId }
            updatedSelection = openerTabId
                ?.takeIf { openerId -> activeRemaining.any { it.id == openerId } }
                ?: activeRemaining.getOrNull(
                    profileIndex.coerceAtMost(activeRemaining.lastIndex),
                )?.id
                ?: newTabState(nowMillis = nowMillis).also { replacement ->
                    replacementTabId = replacement.id
                    updatedTabs += replacement
                }.id
            val selectedIndex = updatedTabs.indexOfFirst { it.id == updatedSelection }
            if (selectedIndex >= 0) {
                touchedTabBefore = updatedTabs[selectedIndex]
                touchedTabAfter = updatedTabs[selectedIndex].copy(
                    lastAccessedAt = nowMillis,
                )
                updatedTabs[selectedIndex] = touchedTabAfter
            }
        }
        if (!store.saveTabsAndSnoozedImmediately(
                tabs = persistableTabs(updatedTabs),
                selectedTabId = updatedSelection,
                snoozedTabs = updatedSnoozed,
            )
        ) return null

        enqueueSyncedTabClose(tab)
        if (activeCapsuleTabId == tabId) leaveSiteCapsule()
        removeTabRuntimeForSnooze(tab)
        tabs.clear()
        tabs += updatedTabs
        snoozedTabs.clear()
        snoozedTabs += updatedSnoozed
        if (selectedTabId == tabId) {
            updateSelectedTabId(updatedSelection)
            rememberSelectedTab(activeProfileId, selectedTabId)
        }
        reconcileCandyTrailForks(nowMillis)
        persist()
        snoozeScheduler.schedule(snoozedTabs, nowMillis)
        runCatching(requestSnoozeNotificationPermission)
        return SnoozeUndoToken(
            tabId = tabId,
            appliedSnoozedTab = updatedSnoozed.first { it.tab.id == tabId },
            originalIndex = index,
            originalSelectedTabId = originalSelection,
            selectedTabIdAfterSnooze = updatedSelection,
            replacementTabId = replacementTabId,
            touchedTabBefore = touchedTabBefore,
            touchedTabAfter = touchedTabAfter,
            originalTabStack = originalTabStack,
            tabStackAfterSnooze = originalTabStack?.let { original ->
                tabStacks.firstOrNull { it.id == original.id }
            },
        )
    }

    fun undoSnooze(
        token: SnoozeUndoToken,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val result = SnoozeUndoRules.undo(
            tabs = tabs,
            selectedTabId = selectedTabId,
            snoozedTabs = snoozedTabs,
            token = token,
            maxTabs = MAX_TABS,
        ) ?: return false
        if (!profilesEnabled && result.restoredTab.profileId != profiles.first().id) return false
        if (!store.saveTabsAndSnoozedImmediately(
                tabs = persistableTabs(result.tabs),
                selectedTabId = result.selectedTabId,
                snoozedTabs = result.snoozedTabs,
            )
        ) return false

        result.removedReplacementTabId?.let(::removeTabResources)
        tabs.clear()
        tabs += result.tabs
        token.originalTabStack?.let { originalStack ->
            val restoredStacks = TabStackRules.restoreSnoozedMember(
                stacks = tabStacks,
                tabs = tabs,
                restoredTabId = result.restoredTab.id,
                originalStack = originalStack,
                stackAfterSnooze = token.tabStackAfterSnooze,
            )
            tabStacks.clear()
            tabStacks += restoredStacks
        }
        snoozedTabs.clear()
        snoozedTabs += result.snoozedTabs
        updateSelectedTabId(result.selectedTabId)
        if (selectedTabId == result.restoredTab.id) activeProfileId = result.restoredTab.profileId
        rememberSelectedTab(activeProfileId, selectedTabId)
        reconcileCandyTrailForks(nowMillis)
        restoreSnoozedCandyTrail(result.restoredTab)
        markSyncedTabPending(result.restoredTab)
        enqueueSyncedTab(result.restoredTab.id)
        persist()
        snoozeScheduler.schedule(result.snoozedTabs, nowMillis)
        return true
    }

    fun updateSnoozedTabPurpose(tabId: String, purpose: String): Boolean {
        val updated = SnoozeMutationRules.withPurpose(snoozedTabs, tabId, purpose) ?: return false
        if (!store.saveTabsAndSnoozedImmediately(
                tabs = persistableTabs(tabs),
                selectedTabId = selectedTabId,
                snoozedTabs = updated,
            )
        ) return false
        snoozedTabs.clear()
        snoozedTabs += updated
        return true
    }

    fun rescheduleSnoozedTab(
        tabId: String,
        wakeAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val updated = SnoozeMutationRules.rescheduled(
            tabs = snoozedTabs,
            tabId = tabId,
            wakeAtMillis = wakeAtMillis,
            nowMillis = nowMillis,
        ) ?: return false
        if (!snoozedTabStore.save(updated)) return false
        snoozedTabs.clear()
        snoozedTabs += updated
        snoozeScheduler.schedule(updated, nowMillis)
        return true
    }

    fun openSnoozedTabNow(
        tabId: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val snoozed = snoozedTabs.firstOrNull { it.tab.id == tabId } ?: return false
        if (!profilesEnabled && snoozed.tab.profileId != profiles.first().id) return false
        val result = SnoozeRestoreRules.restoreDue(
            tabs = tabs,
            snoozedTabs = listOf(snoozed.copy(wakeAtMillis = nowMillis)),
            profiles = profiles,
            activeProfileId = activeProfileId,
            nowMillis = nowMillis,
            maxTabs = MAX_TABS,
        )
        if (tabId !in result.completedTabIds || result.tabs.none { it.id == tabId }) return false
        val restoredTab = result.tabs.first { it.id == tabId }
        val remaining = SnoozeMutationRules.deleted(snoozedTabs, tabId) ?: return false
        if (!store.saveTabsAndSnoozedImmediately(
                tabs = persistableTabs(result.tabs),
                selectedTabId = tabId,
                snoozedTabs = remaining,
            )
        ) return false
        tabs.clear()
        tabs += result.tabs
        activeProfileId = restoredTab.profileId
        updateSelectedTabId(tabId)
        rememberSelectedTab(activeProfileId, tabId)
        snoozedTabs.clear()
        snoozedTabs += remaining
        reconcileCandyTrailForks(nowMillis)
        restoreSnoozedCandyTrail(restoredTab)
        markSyncedTabPending(restoredTab)
        enqueueSyncedTab(restoredTab.id)
        persist()
        snoozeScheduler.schedule(remaining, nowMillis)
        return true
    }

    fun deleteSnoozedTab(tabId: String): Boolean {
        val remaining = SnoozeMutationRules.deleted(snoozedTabs, tabId) ?: return false
        if (!snoozedTabStore.save(remaining)) return false
        snoozedTabs.clear()
        snoozedTabs += remaining
        candyTrails.remove(tabId)
        candyTrailGenerations.remove(tabId)
        candyTrailRepository.delete(tabId)
        reconcileCandyTrailForks(System.currentTimeMillis())
        geckoSessionStateStore.delete(tabId)
        webViewStateRepository.delete(tabId)
        snoozeScheduler.schedule(remaining)
        return true
    }

    fun setTabPinned(tabId: String, isPinned: Boolean): Boolean {
        if (isSessionEphemeralTab(tabId)) return false
        val updatedTabs = TabPinningRules.withPinnedState(
            tabs = activeTabs,
            tabId = tabId,
            isPinned = isPinned,
        )
        if (updatedTabs == activeTabs) return false
        replaceProfileTabs(activeProfileId, updatedTabs)
        enqueueSyncedTabPinned(tabId, isPinned)
        persist()
        return true
    }

    fun createTabStack(
        tabIds: List<String>,
        name: String,
        color: TabStackColor,
        previewTabId: String? = null,
    ): String? {
        val activeTabIds = activeTabs.mapTo(hashSetOf(), BrowserTab::id)
        if (tabIds.any { it !in activeTabIds }) return null
        val stackId = UUID.randomUUID().toString()
        val updated = TabStackRules.create(
            stacks = tabStacks,
            tabs = tabs,
            tabIds = tabIds,
            stackId = stackId,
            name = name,
            color = color,
            previewTabId = previewTabId,
        ) ?: return null
        tabStacks.replaceWith(updated)
        persist()
        return stackId
    }

    fun addTabToStack(tabId: String, stackId: String): Boolean {
        val updated = TabStackRules.addTab(
            stacks = tabStacks,
            tabs = tabs,
            tabId = tabId,
            stackId = stackId,
        ) ?: return false
        if (updated == tabStacks) return false
        tabStacks.replaceWith(updated)
        persist()
        return true
    }

    fun updateTabStack(
        stackId: String,
        tabIds: List<String>,
        name: String,
        color: TabStackColor,
        previewTabId: String? = null,
    ): Boolean {
        val activeTabIds = activeTabs.mapTo(hashSetOf(), BrowserTab::id)
        if (tabIds.any { it !in activeTabIds }) return false
        val updated = TabStackRules.update(
            stacks = tabStacks,
            tabs = tabs,
            stackId = stackId,
            tabIds = tabIds,
            name = name,
            color = color,
            previewTabId = previewTabId,
        ) ?: return false
        if (updated == tabStacks) return false
        tabStacks.replaceWith(updated)
        persist()
        return true
    }

    fun removeTabFromStack(tabId: String): Boolean {
        val updated = TabStackRules.removeTab(tabStacks, tabId)
        if (updated == tabStacks) return false
        tabStacks.replaceWith(updated)
        persist()
        return true
    }

    fun toggleTabStackCollapsed(stackId: String, triggerTabId: String? = null): Boolean {
        val updated = TabStackRules.toggleCollapsed(
            stacks = tabStacks,
            stackId = stackId,
            triggerTabId = triggerTabId,
        ) ?: return false
        tabStacks.replaceWith(updated)
        persist()
        return true
    }

    fun setTabStackPreview(stackId: String, tabId: String): Boolean {
        if (activeTabStacks.none { stack -> stack.id == stackId && tabId in stack.tabIds }) {
            return false
        }
        val updated = TabStackRules.setPreviewTab(tabStacks, stackId, tabId) ?: return false
        if (updated == tabStacks) return false
        tabStacks.replaceWith(updated)
        persist()
        return true
    }

    fun reorderTab(tabId: String, destinationIndex: Int): Boolean {
        if (automaticTabSortingEnabled) return false
        if (isSessionEphemeralTab(tabId)) return false
        val updatedTabs = TabReorderingRules.move(
            tabs = activeTabs,
            tabId = tabId,
            requestedIndex = destinationIndex,
        )
        if (updatedTabs == activeTabs) return false
        replaceProfileTabs(activeProfileId, updatedTabs)
        enqueueSyncedTabOrder(activeProfileId)
        persist()
        return true
    }

    private fun positionExtensionCreatedTab(tabId: String, requestedIndex: Int): Boolean {
        if (automaticTabSortingEnabled || isSessionEphemeralTab(tabId)) return false
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId } ?: return false
        if (tab.profileId != activeProfileId) return false
        val currentTabs = activeTabs
        val destinationIndex = TabReorderingRules.clampedDestinationIndex(
            tabs = currentTabs,
            tabId = tabId,
            requestedIndex = requestedIndex,
        ) ?: return false
        if (currentTabs.indexOfFirst { candidate -> candidate.id == tabId } == destinationIndex) {
            return true
        }
        return reorderTab(tabId, requestedIndex)
    }

    fun candyTrail(tabId: String): CandyTrail = candyTrails[tabId] ?: CandyTrail(tabId)

    fun forkCandyTrailNode(tabId: String, nodeId: String): String? {
        val nowMillis = System.currentTimeMillis()
        touchTab(tabId, nowMillis)
        pruneStaleTabs(nowMillis)
        val originTab = activeTabs.firstOrNull { it.id == tabId } ?: return null
        val trail = candyTrails[tabId] ?: return null
        val node = trail.nodes.firstOrNull { it.id == nodeId } ?: return null
        if (!CandyTrailForkRules.canCreateFork(tabs.size, MAX_TABS)) {
            showTabLimitReached()
            return null
        }
        val destinationTab = newTabState(
            url = node.url,
            nowMillis = nowMillis,
            isIncognito = originTab.isIncognito,
        ).copy(title = node.title.ifBlank { AddressResolver.displayText(node.url) })
        val forkedTrail = CandyTrailForkRules.create(
            trail = trail,
            originTab = originTab.toCandyTrailForkTab(),
            originNodeId = nodeId,
            destinationTab = destinationTab.toCandyTrailForkTab(),
            createdAt = nowMillis,
        ) ?: return null

        touchTab(selectedTabId, nowMillis)
        tabs += destinationTab
        inheritCurrentTabStack(destinationTab, originTab.id)
        setCandyTrail(originTab, forkedTrail)
        updateSelectedTabId(destinationTab.id)
        rememberSelectedTab(activeProfileId, destinationTab.id)
        persist()
        return destinationTab.id
    }

    fun activateCandyTrailFork(tabId: String, forkId: String): String? {
        val nowMillis = System.currentTimeMillis()
        touchTab(tabId, nowMillis)
        pruneStaleTabs(nowMillis)
        val originTab = activeTabs.firstOrNull { it.id == tabId } ?: return null
        val trail = candyTrails[tabId] ?: return null
        val fork = trail.forks.firstOrNull { it.id == forkId } ?: return null
        val openDestination = fork.destinationTabId?.let { destinationId ->
            activeTabs.firstOrNull { destination ->
                destination.id == destinationId &&
                    destination.profileId == originTab.profileId &&
                    destination.isIncognito == originTab.isIncognito
            }
        }
        if (openDestination != null) {
            selectTab(openDestination.id)
            return openDestination.id
        }
        if (!CandyTrailForkRules.canCreateFork(tabs.size, MAX_TABS)) {
            showTabLimitReached()
            return null
        }
        val destinationTab = newTabState(
            url = fork.url,
            nowMillis = nowMillis,
            isIncognito = originTab.isIncognito,
        ).copy(title = fork.title.ifBlank { AddressResolver.displayText(fork.url) })
        val reopenedTrail = CandyTrailForkRules.reopen(
            trail = trail,
            forkId = forkId,
            originTab = originTab.toCandyTrailForkTab(),
            destinationTab = destinationTab.toCandyTrailForkTab(),
            reopenedAt = nowMillis,
        ) ?: return null

        touchTab(selectedTabId, nowMillis)
        tabs += destinationTab
        inheritCurrentTabStack(destinationTab, originTab.id)
        setCandyTrail(originTab, reopenedTrail)
        updateSelectedTabId(destinationTab.id)
        rememberSelectedTab(activeProfileId, destinationTab.id)
        persist()
        return destinationTab.id
    }

    fun navigateToCandyTrailNode(tabId: String, nodeId: String): Boolean {
        val tab = activeTabs.firstOrNull { it.id == tabId } ?: return false
        val trail = candyTrails[tabId] ?: return false
        val node = trail.nodes.firstOrNull { it.id == nodeId } ?: return false
        val selectedTrail = CandyTrailRules.selectNode(trail, nodeId, System.currentTimeMillis())
            ?: return false
        clearExternalNavigationAuthorization(tabId)
        stoppedBrowserEngineNavigations.remove(tabId)
        setCandyTrail(tab, selectedTrail)
        pendingCandyTrailTargets[tabId] = nodeId
        selectTab(tabId)

        val existingSession = browserEngineSessions[tabId]
        val binding = candyTrailHistoryBindings[tabId] ?: CandyTrailHistoryBinding()
        val targetIndex = CandyTrailHistoryReconciler.indexOfNode(binding, nodeId)
        updateTab(tabId) {
            it.copy(url = node.url, title = node.title, isLoading = true, progress = 0)
        }
        if (existingSession == null) {
            browserEngineSessionFor(tabId)
        } else if (targetIndex != null && targetIndex != binding.currentIndex) {
            pendingBrowserEngineLoadRequests.remove(tabId)
            existingSession.goToHistoryIndex(targetIndex)
        } else if (targetIndex == binding.currentIndex && pageUrls[tabId] == node.url) {
            pendingCandyTrailTargets.remove(tabId)
            updateTab(tabId) { current -> current.copy(isLoading = false, progress = 100) }
        } else {
            loadGeckoWithPrivacy(tabId, existingSession, node.url)
        }
        return true

    }

    fun goBack() {
        linkedNativePopupOpeners.remove(selectedTabId)
        if (isActiveFirefoxExtensionOptionsPage(selectedTabId)) {
            closeTab(selectedTabId)
            return
        }
        if (!selectedTab.canGoBack) return
        val session = browserEngineSessions[selectedTabId] ?: return
        clearExternalNavigationAuthorization(selectedTabId)
        stoppedBrowserEngineNavigations.remove(selectedTabId)
        pendingBrowserEngineLoadRequests.remove(selectedTabId)
        val capsule = activeCapsuleForTab(selectedTabId)
        val targetUrl = session.historyUrlAtOffset(-1)
        if (
            capsule != null &&
            targetUrl != null &&
            CapsuleNavigationRules.decide(capsule, targetUrl) ==
            CapsuleNavigationDecision.OpenInFullCandy
        ) {
            leaveSiteCapsule()
        }
        session.execute(BrowserEngineCommands.back())
    }
    fun goForward() {
        linkedNativePopupOpeners.remove(selectedTabId)
        if (!selectedTab.canGoForward) return
        clearExternalNavigationAuthorization(selectedTabId)
        stoppedBrowserEngineNavigations.remove(selectedTabId)
        pendingBrowserEngineLoadRequests.remove(selectedTabId)
        val binding = candyTrailHistoryBindings[selectedTabId]
        binding?.entries?.getOrNull(binding.currentIndex + 1)?.nodeId?.let { targetNodeId ->
            pendingCandyTrailTargets[selectedTabId] = targetNodeId
        }
        browserEngineSessions[selectedTabId]?.execute(BrowserEngineCommands.forward())
    }
    fun reload() {
        val tabId = selectedTabId
        linkedNativePopupOpeners.remove(tabId)
        clearExternalNavigationAuthorization(tabId)
        updateTab(tabId) {
            it.copy(
                isLoading = true,
                progress = 0,
                error = null,
                failureKind = null,
                httpStatusCode = null,
            )
        }
        val session = browserEngineSessionFor(tabId)
        val stopped = stoppedBrowserEngineNavigations.remove(tabId)
            ?.takeIf { it.session === session && it.url == selectedTab.url }
        if (stopped != null) {
            if (stopped.waitsForViewport) {
                setPendingInitialBrowserEngineNavigation(
                    tabId,
                    PendingInitialBrowserEngineNavigation(
                        session = session,
                        command = null,
                        expectedUrl = stopped.url,
                    ),
                )
            }
            loadGeckoWithPrivacy(tabId, session, stopped.url)
            return
        }
        reloadBrowserEnginePage(tabId, session)
    }

    internal fun reloadSelectedPageAfterExtensionChange() {
        if (!usesGeckoEngine) return
        val tabId = selectedTabId
        clearExternalNavigationAuthorization(tabId)
        browserEngineSessions[tabId]?.let { session -> reloadBrowserEnginePage(tabId, session) }
    }

    private fun reloadBrowserEnginePage(tabId: String, session: AndroidBrowserEngineSessionPort) {
        val waiting = pendingBrowserEngineLoadRequests.remove(tabId)
        if (usesGeckoEngine && waiting != null && waiting.session === session) {
            // The requested document has not reached Gecko. Retry its exact target through a
            // fresh policy acknowledgement rather than reloading the outgoing native document.
            loadGeckoWithPrivacy(tabId, session, waiting.url)
        } else if (pendingInitialBrowserEngineNavigations[tabId]?.session !== session) {
            session.execute(BrowserEngineCommands.reload())
        }
    }

    fun retryFailedPage(): Boolean {
        linkedNativePopupOpeners.remove(selectedTabId)
        val tabId = selectedTabId
        val existingSession = browserEngineSessions[tabId]
        val failedTab = selectedTab
        val command = FailedPageRetryRules.commandFor(failedTab) ?: return false
        clearExternalNavigationAuthorization(tabId)
        stoppedBrowserEngineNavigations.remove(tabId)
        updateTab(tabId) {
            it.copy(
                isLoading = true,
                progress = 0,
                error = null,
                failureKind = null,
                httpStatusCode = null,
            )
        }
        if (existingSession == null) {
            browserEngineSessionFor(tabId, commandOnCreate = command)
        } else {
            pendingBrowserEngineLoadRequests.remove(tabId)
            existingSession.execute(command)
        }
        return true

    }

    fun stopLoading() {
        linkedNativePopupOpeners.remove(selectedTabId)
        clearExternalNavigationAuthorization(selectedTabId)
        val pending = removePendingInitialBrowserEngineNavigation(selectedTabId)
        val pendingLoad = pendingBrowserEngineLoadRequests.remove(selectedTabId)
        val session = browserEngineSessions[selectedTabId]
        // Only an undispatched URL load needs replay. Native reload must retain POST/history state
        // once Gecko has started the document.
        if (
            usesGeckoEngine && session != null &&
            (pending?.session === session || pendingLoad != null)
        ) {
            BrowserUriPolicy.normalizeHttpUrl(selectedTab.url)?.let { url ->
                stoppedBrowserEngineNavigations[selectedTabId] = StoppedBrowserEngineNavigation(
                    session = session,
                    url = url,
                    waitsForViewport = pending?.session === session,
                )
            }
        }
        session?.execute(BrowserEngineCommands.stop())
        updateTab(selectedTabId) { it.copy(isLoading = false) }
    }

    fun clearCacheAndReload(onComplete: (Boolean) -> Unit): Boolean {
        val tabId = selectedTabId
        if (selectedTab.url == BLANK_URL) return false
        clearGeckoBrowsingDataAndReload(
            tabId = tabId,
            data = GeckoBrowsingData.AllCaches,
            onComplete = onComplete,
        )
        return true
    }

    fun clearCookiesAndReload(onComplete: (Boolean) -> Unit): Boolean {
        val tabId = selectedTabId
        if (selectedTab.url == BLANK_URL) return false
        clearGeckoBrowsingDataAndReload(
            tabId = tabId,
            data = GeckoBrowsingData.Cookies,
            onComplete = onComplete,
        )
        return true
    }

    fun siteDataTarget(tabId: String = selectedTabId): SiteDataTarget? {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return null
        val sharesStorage = if (tab.isIncognito) {
            !usesGeckoEngine
        } else {
            profileForId(tab.profileId)?.isolationEnabled != true
        }
        return SiteDataRules.target(
            tab = tab,
            pageUrl = pageUrls[tabId] ?: tab.url,
            navigationGeneration = navigationGenerations[tabId],
            sharesStorage = sharesStorage,
        )
    }

    fun canClearSiteData(tabId: String = selectedTabId): Boolean =
        !destroyed && !browsingDataClearPending &&
            tabs.firstOrNull { it.id == tabId }?.profileId !in lockedProfileIds &&
            siteDataTarget(tabId) != null &&
            browserEngineSessions[tabId]?.supportsSiteDataDeletion == true

    fun clearSiteDataAndReload(target: SiteDataTarget, onComplete: (Boolean) -> Unit): Boolean {
        if (target.tabId != selectedTabId ||
            !SiteDataRules.isCurrent(target, siteDataTarget(target.tabId)) ||
            !canClearSiteData(target.tabId)
        ) {
            return false
        }
        val session = browserEngineSessions[target.tabId] ?: return false
        clearExternalNavigationAuthorization(target.tabId)
        session.clearSiteData(target.url) { cleared ->
            val unchanged = cleared &&
                canClearSiteData(target.tabId) &&
                browserEngineSessions[target.tabId] === session &&
                SiteDataRules.isCurrent(target, siteDataTarget(target.tabId))
            if (unchanged) {
                updateTab(target.tabId) { tab ->
                    tab.copy(
                        isLoading = true,
                        progress = 0,
                        error = null,
                        failureKind = null,
                        httpStatusCode = null,
                    )
                }
                session.execute(BrowserEngineCommands.reload())
            }
            onComplete(unchanged)
        }
        return true
    }

    private fun clearGeckoBrowsingDataAndReload(
        tabId: String,
        data: GeckoBrowsingData,
        onComplete: (Boolean) -> Unit,
    ) {
        clearExternalNavigationAuthorization(tabId)
        val session = browserEngineSessionFor(tabId)
        val navigationGeneration = navigationGenerations[tabId]
        val capturedUrl = pageUrls[tabId] ?: selectedTab.url
        browserEngineSessionFactory.clearBrowsingData(data) { cleared ->
            if (!cleared) {
                onComplete(false)
                return@clearBrowsingData
            }
            val currentTab = tabs.firstOrNull { tab -> tab.id == tabId }
            val unchanged = GeckoBrowsingDataReloadRules.canReload(
                capturedUrl = capturedUrl,
                currentUrl = currentTab?.let { tab -> pageUrls[tabId] ?: tab.url },
                capturedNavigationGeneration = navigationGeneration,
                currentNavigationGeneration = navigationGenerations[tabId],
                sameSession = browserEngineSessions[tabId] === session,
            )
            if (unchanged) {
                updateTab(tabId) { tab ->
                    tab.copy(
                        isLoading = true,
                        progress = 0,
                        error = null,
                        failureKind = null,
                        httpStatusCode = null,
                    )
                }
                session.execute(BrowserEngineCommands.reload())
            }
            onComplete(unchanged)
        }
    }

    val commandCookieScope: CommandCookieScope
        get() = CommandCookieScope.AllBrowserProfiles

    fun addressSuggestionItems(
        query: String,
        searchQueries: List<String> = emptyList(),
        recallMatches: List<RecallMatch> = emptyList(),
        limit: Int = 10,
        historyCandidates: List<HistoryEntry>? = null,
    ): List<AddressSuggestionItem> {
        if (SearchShortcutRules.match(query, searchShortcuts) != null) {
            return searchQueries.take(limit.coerceAtLeast(0)).map(AddressSuggestionItem::Search)
        }
        if (RecallRules.isExplicitCommand(query)) {
            return AddressSuggestionComposer.compose(
                query = query,
                navigation = emptyList(),
                commands = emptyList(),
                searchQueries = emptyList(),
                recallMatches = recallMatches,
                limit = limit,
            )
        }
        val duplicateTabIds = TabDuplicateRules.tabIdsToClose(activeTabs, selectedTabId)
        val canCreateTab = hasTabCapacity()
        val canMoveSelectedTab = activeTabs.size > 1 || canCreateTab
        val definitions = BrowserCommandRegistry.commands(
            CommandContext(
                selectedTab = selectedTab,
                profiles = profiles,
                activeProfileId = activeProfileId,
                profilesEnabled = profilesEnabled,
                duplicateTabIds = duplicateTabIds,
                canCreateTab = canCreateTab,
                canCreateIncognitoTab = canCreateTab &&
                    isProfileIsolationSupported &&
                    !isSyncedProfile(activeProfileId),
                canMoveSelectedTab = canMoveSelectedTab,
                hasLoadedPage = selectedTab.url != BLANK_URL,
                canClearCookies = true,
                siteDataTarget = siteDataTarget(),
            ),
        )
        val commandMatches = CommandMatcher.match(
            query = query,
            commands = commandCatalog.localize(definitions, commandCookieScope),
            limit = if (CommandMatcher.isExplicitCommandQuery(query)) definitions.size else limit,
        )
        val navigationMatches = if (CommandMatcher.isExplicitCommandQuery(query)) {
            emptyList()
        } else {
            addressSuggestions(query, limit, historyCandidates)
        }
        return AddressSuggestionComposer.compose(
            query = query,
            navigation = navigationMatches,
            commands = commandMatches,
            searchQueries = searchQueries,
            recallMatches = recallMatches,
            limit = if (CommandMatcher.isExplicitCommandQuery(query)) definitions.size else limit,
        )
    }

    fun searchRecallForAddress(query: String, onComplete: (List<RecallMatch>) -> Unit) {
        val tab = selectedTab
        val recallQuery = if (RecallRules.isExplicitCommand(query)) {
            RecallRules.explicitQuery(query)
        } else {
            RecallRules.addressQuery(query)
        }
        if (
            !isRecallEnabled || recallDisablePending || browsingDataClearPending ||
            tab.isIncognito || recallQuery == null ||
            !RecallRules.canSearchFromAddress(query, isHistorySuggestionsEnabled)
        ) {
            onComplete(emptyList())
            return
        }
        val expectedTabId = tab.id
        val expectedProfileId = tab.profileId
        val expectedInput = query
        val limit = if (RecallRules.isExplicitCommand(query)) {
            RecallRules.MAX_COMMAND_RESULTS
        } else {
            RecallRules.MAX_ADDRESS_RESULTS
        }
        recallRepository.search(
            profileIds = setOf(expectedProfileId),
            query = recallQuery,
            limit = limit,
        ) { matches ->
            val current = tabs.firstOrNull { candidate -> candidate.id == expectedTabId }
            val accepted = isRecallEnabled && !recallDisablePending && !browsingDataClearPending &&
                RecallRules.canSearchFromAddress(
                    expectedInput,
                    isHistorySuggestionsEnabled,
                ) &&
                !destroyed &&
                selectedTabId == expectedTabId &&
                current?.isIncognito == false &&
                current.profileId == expectedProfileId
            onComplete(if (accepted && expectedInput == query) matches else emptyList())
        }
    }

    fun closeDuplicateTabs(confirmedTabIds: List<String>): Int {
        val currentlyClosable = TabDuplicateRules.tabIdsToClose(activeTabs, selectedTabId).toSet()
        val closeIds = confirmedTabIds.filter(currentlyClosable::contains)
        if (closeIds.isEmpty()) return 0
        val removedIncognitoTab = tabs.any { it.id in closeIds && it.isIncognito }
        closeIds.forEach(::removeTabResources)
        tabs.removeAll { it.id in closeIds }
        if (removedIncognitoTab) clearUnusedIncognitoProfiles()
        reconcileCandyTrailForks(System.currentTimeMillis())
        persist()
        return closeIds.size
    }

    fun addressSuggestions(
        query: String,
        limit: Int = 8,
        historyCandidates: List<HistoryEntry>? = null,
    ): List<AddressSuggestion> {
        // Observe the database's revision rather than storing every visit in Compose.
        historyRevision
        val history = if (selectedTab.isIncognito || !isHistorySuggestionsEnabled) emptyList() else
            historyCandidates ?: historyRepository.suggestions(selectedTab.profileId, query, limit + activeTabs.size)
        return BrowsingLibraryRules.addressSuggestions(
            history = history,
            tabs = activeTabs,
            selectedTabId = selectedTabId,
            isIncognito = selectedTab.isIncognito,
            query = query,
            limit = limit,
            includeHistory = isHistorySuggestionsEnabled,
        )
    }

    private val addressHistoryQueryMutex = kotlinx.coroutines.sync.Mutex()

    internal suspend fun queryHistorySuggestions(profileId: String, query: String, limit: Int): List<HistoryEntry> =
        addressHistoryQueryMutex.withLock {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                historyRepository.suggestions(profileId, query, limit)
            }
        }

    internal suspend fun queryHistoryDomainCandidate(profileId: String, query: String): List<HistoryEntry> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            historyRepository.domainCandidate(profileId, query)
        }

    fun addressDomainCompletion(query: String, historyCandidates: List<HistoryEntry>? = null): String? {
        historyRevision
        val history = if (query.isBlank() || selectedTab.isIncognito || !isHistorySuggestionsEnabled) emptyList() else
            historyCandidates ?: historyRepository.domainCandidate(selectedTab.profileId, query)
        return BrowsingLibraryRules.domainCompletion(
        history = history,
        favorites = favorites,
        tabs = activeTabs,
        selectedTabId = selectedTabId,
        isIncognito = selectedTab.isIncognito,
        query = query,
        includeHistory = isHistorySuggestionsEnabled,
        )
    }

    val isSelectedTabFavorite: Boolean
        get() = !selectedTab.isIncognito && BrowsingLibraryRules.isFavorite(favorites, selectedTab.url)

    fun isFavorite(url: String): Boolean = BrowsingLibraryRules.isFavorite(favorites, url)

    internal fun importFavoriteBookmarks(
        imported: List<FavoriteEntry>,
        onComplete: (FavoriteBookmarkMergeResult?) -> Unit,
    ) {
        if (favoriteImportInFlight) {
            onComplete(null)
            return
        }
        favoriteImportInFlight = true
        favoriteMutationExecutor.execute {
            val result = store.mergeImportedFavoritesCommitted(imported)
            mainHandler.post {
                favoriteImportInFlight = false
                if (destroyed) return@post
                if (result == null) {
                    onComplete(null)
                    return@post
                }
                if (result.importedCount > 0) {
                    reloadFavorites()
                }
                onComplete(result)
            }
        }
    }

    internal fun addFavorite(url: String, title: String, onComplete: (Boolean) -> Unit) {
        if (destroyed || selectedTab.isIncognito || favoriteImportInFlight) {
            onComplete(false)
            return
        }
        val entry = FavoriteAddRules.entry(url, title, System.currentTimeMillis())
        val before = favoriteLibrary
        val updated = entry?.let { FavoriteAddRules.add(before, it) }
        if (entry == null || updated == null) {
            onComplete(false)
            return
        }
        favoriteImportInFlight = true
        favoriteMutationExecutor.execute {
            val saved = store.saveFavoriteLibraryCommitted(updated, before)
            mainHandler.post {
                favoriteImportInFlight = false
                if (destroyed) return@post
                if (saved) {
                    reloadFavorites()
                    favoriteFaviconRepository.capture(entry.url, bitmap = null)
                    refreshFavoriteFavicons()
                }
                onComplete(saved)
            }
        }
    }

    fun toggleFavorite(tabId: String = selectedTabId): FavoriteMutation? {
        if (favoriteImportInFlight) return null
        val tab = tabs.firstOrNull { it.id == tabId } ?: return null
        if (tab.isIncognito || tab.url == BLANK_URL) return null
        val mutation = toggleFavoriteEntry(
            url = tab.url,
            title = tab.title,
        )
        if (mutation?.added == true) {
            favoriteFaviconRepository.capture(tab.url, favicons[tabId])
        }
        if (mutation != null) refreshFavoriteFavicons()
        return mutation
    }

    fun toggleContextLinkFavorite(url: String, title: String?): FavoriteMutation? {
        if (favoriteImportInFlight) return null
        val sourceTab = contextLinkSourceTab() ?: return null
        if (sourceTab.isIncognito) return null
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return null
        val mutation = toggleFavoriteEntry(
            url = safeUrl,
            title = title.orEmpty(),
        )
        if (mutation != null) {
            if (mutation.added) favoriteFaviconRepository.capture(safeUrl, bitmap = null)
            refreshFavoriteFavicons()
            contentActions.dismiss()
        }
        return mutation
    }

    private fun toggleFavoriteEntry(url: String, title: String): FavoriteMutation? {
        val before = favorites.toList()
        val libraryBefore = favoriteLibrary
        val wasFavorite = BrowsingLibraryRules.isFavorite(favorites, url)
        val updated = BrowsingLibraryRules.toggleFavorite(
            current = favorites,
            entry = FavoriteEntry(
                url = url,
                title = title,
                addedAt = System.currentTimeMillis(),
            ),
        )
        if (updated == before) return null
        val updatedLibrary = if (wasFavorite) {
            FavoriteLibrary(
                favoriteLibrary.entries.filterNot { entry ->
                    entry is FavoriteEntry && CanonicalWebUrl.key(entry.url) == CanonicalWebUrl.key(url)
                },
            )
        } else {
            FavoriteLibrary(entries = listOf(updated.first()) + favoriteLibrary.entries)
        }
        applyFavoriteLibrary(updatedLibrary)
        store.saveFavoriteLibrary(favoriteLibrary)
        favoriteFaviconRepository.prune(updated.map(FavoriteEntry::url).toSet())
        return FavoriteMutation(
            before = before,
            applied = updated,
            added = !wasFavorite,
            revision = ++favoriteRevision,
        ).also { mutation ->
            favoriteLibraryUndoSnapshots[mutation.revision] = libraryBefore
        }
    }

    fun undoFavorite(mutation: FavoriteMutation): Boolean {
        if (favoriteImportInFlight) return false
        val restored = FavoriteUndoRules.restore(
            current = favorites.toList(),
            currentRevision = favoriteRevision,
            mutation = mutation,
        ) ?: return false
        val changed = favoriteLibraryUndoSnapshots.remove(mutation.revision) ?: if (mutation.added) {
            mutation.applied.firstOrNull { applied -> mutation.before.none { it.id == applied.id } }
                ?.let { added ->
                    FavoriteLibrary(favoriteLibrary.entries.filterNot { it.id == added.id })
                }
        } else {
            mutation.before.firstOrNull { before -> mutation.applied.none { it.id == before.id } }
                ?.let { removed -> FavoriteLibrary(listOf(removed) + favoriteLibrary.entries) }
        } ?: return false
        favoriteRevision++
        applyFavoriteLibrary(changed)
        store.saveFavoriteLibrary(favoriteLibrary)
        favoriteFaviconRepository.prune(restored.map(FavoriteEntry::url).toSet())
        if (!mutation.added) {
            mutation.before
                .firstOrNull { entry -> mutation.applied.none { it.url == entry.url } }
                ?.let { entry -> favoriteFaviconRepository.capture(entry.url, bitmap = null) }
        }
        refreshFavoriteFavicons()
        return true
    }

    fun expandBottomBar() {
        compactAddressBarAfterLoadTabId = null
        bottomBarCompactStates[selectedTabId] = false
    }

    internal fun onAddressBarSwipe(tabId: String, engineViewRevision: Int, compact: Boolean) {
        if (
            destroyed ||
            !isAddressBarSwipeModeEnabled ||
            tabId != selectedTabId ||
            engineViewRevision != this.engineViewRevision
        ) return
        if (activeTabs.none { it.id == tabId }) return
        compactAddressBarAfterLoadTabId = null
        if (bottomBarCompactStates[tabId] != compact) {
            bottomBarCompactStates[tabId] = compact
        }
    }

    private fun collapseBottomBar() {
        bottomBarCompactStates[selectedTabId] = true
    }

    fun updateAddressBarDocked(docked: Boolean) {
        if (docked && !isAddressBarDockingEnabled) return
        val placement = if (docked) {
            addressBarDockPlacement ?: lastAddressBarDockPlacement
        } else {
            null
        }
        updateAddressBarDockPlacement(placement)
    }

    fun parkAddressBarOnRight() {
        if (!isAddressBarDockingEnabled) return
        updateAddressBarDockPlacement(
            lastAddressBarDockPlacement.copy(edge = AddressBarDockEdge.Right),
        )
    }

    fun updateAddressBarDockPlacement(placement: AddressBarDockPlacement?) {
        setAddressBarDockPlacement(placement, manualRestoration = true)
    }

    private fun setAddressBarDockPlacement(
        placement: AddressBarDockPlacement?,
        manualRestoration: Boolean,
    ) {
        val normalized = placement?.normalized()
        if (normalized != null && !isAddressBarDockingEnabled) return
        if (addressBarDockPlacement == normalized) {
            if (manualRestoration && normalized != null) clearAutoParkedAddressBar()
            return
        }
        clearAutoParkedAddressBar()
        autoParkRestoreProbePending = false
        cancelAddressBarAutoDockProbe()
        if (normalized == null && isAddressBarDockingEnabled && manualRestoration) {
            manuallyUnparkedAddressBarTabIds += selectedTabId
            AppLogging.record(AppLogEvent.AddressBarManuallyUnparked)
        } else if (normalized != null) {
            manuallyUnparkedAddressBarTabIds.remove(selectedTabId)
        }
        collapseBottomBar()
        addressBarDockPlacement = normalized
        if (normalized != null) lastAddressBarDockPlacement = normalized
        store.saveAddressBarDockPlacement(normalized)
        if (normalized == null) scheduleSelectedAddressBarAutoDockProbe()
    }

    fun updateAddressBarDockingEnabled(enabled: Boolean) {
        if (isAddressBarDockingEnabled == enabled) return
        isAddressBarDockingEnabled = enabled
        store.saveAddressBarDockingEnabled(enabled)
        if (!enabled) cancelAddressBarAutoDockProbe()
        if (!enabled) updateAddressBarDocked(false)
        if (enabled) scheduleSelectedAddressBarAutoDockProbe()
    }

    fun updateExternalLinkPreviewEnabled(enabled: Boolean) {
        if (isExternalLinkPreviewEnabled == enabled) return
        isExternalLinkPreviewEnabled = enabled
        store.saveExternalLinkPreviewEnabled(enabled)
        if (!enabled) dismissExternalLinkPreview()
    }

    fun updateExternalLinkPreviewProfile(profileId: String?) {
        val validProfileId = profileId?.takeIf { requested ->
            localBrowserProfiles.any { it.id == requested } && requested !in lockedProfileIds
        }
        if (externalLinkPreviewProfileId == validProfileId) return
        externalLinkPreviewProfileId = validProfileId
        store.saveExternalLinkPreviewProfileId(validProfileId)
    }

    fun updateExternalAppLinkHandling(handling: ExternalAppLinkHandling) {
        if (externalAppLinkHandling == handling) return
        externalAppLinkHandling = handling
        store.saveExternalAppLinkHandling(handling)
        dismissExternalAppPrompt()
    }

    fun updateLinkLongPressAction(action: LinkLongPressAction) {
        if (linkLongPressAction == action) return
        linkLongPressAction = action
        store.saveLinkLongPressAction(action)
    }

    fun updateLinkPeekSwipeAction(action: LinkPeekSwipeAction) {
        if (linkPeekSwipeAction == action) return
        linkPeekSwipeAction = action
        store.saveLinkPeekSwipeAction(action)
    }

    fun updateLinkPeekTabsNextToCurrentEnabled(enabled: Boolean) {
        if (linkPeekTabsNextToCurrentEnabled == enabled) return
        linkPeekTabsNextToCurrentEnabled = enabled
        store.saveLinkPeekTabsNextToCurrentEnabled(enabled)
    }

    fun updateAddressBarLongPressAction(action: AddressBarLongPressAction) {
        if (addressBarLongPressAction == action) return
        addressBarLongPressAction = action
        store.saveAddressBarLongPressAction(action)
    }

    fun updateAddressBarActionLayout(layout: AddressBarActionLayout) {
        val normalized = AddressBarActionLayoutRules.normalize(layout)
        if (addressBarActionLayout == normalized) return
        addressBarActionLayout = normalized
        store.saveAddressBarActionLayout(normalized)
    }

    fun updateBrowserMenuLocation(
        entry: BrowserMenuEntry,
        location: BrowserMenuLocation,
    ) {
        val updated = BrowserMenuLayoutRules.update(browserMenuLayout, entry, location)
        if (updated == browserMenuLayout) return
        browserMenuLayout = updated
        store.saveBrowserMenuLayout(updated)
    }

    fun updateBrowserMenuPresentation(presentation: BrowserMenuPresentation) {
        if (browserMenuLayout.presentation == presentation) return
        browserMenuLayout = browserMenuLayout.copy(presentation = presentation)
        store.saveBrowserMenuLayout(browserMenuLayout)
    }

    fun updateBrowserMenuBottomSheetContentLayout(layout: BrowserMenuBottomSheetContentLayout) {
        if (browserMenuLayout.bottomSheetContentLayout == layout) return
        browserMenuLayout = browserMenuLayout.copy(bottomSheetContentLayout = layout)
        store.saveBrowserMenuLayout(browserMenuLayout)
    }

    fun updateBrowserMenuBottomSheetToolbarEntries(entries: List<BrowserMenuEntry?>) {
        val updated = browserMenuLayout.copy(
            bottomSheetToolbarEntries = BrowserMenuBottomSheetToolbarRules.normalize(entries),
        )
        if (browserMenuLayout == updated) return
        browserMenuLayout = updated
        store.saveBrowserMenuLayout(updated)
    }

    fun updateLinkPeekActionLayout(layout: LinkPeekActionLayout) {
        val normalized = LinkPeekActionLayoutRules.normalize(layout)
        if (linkPeekActionLayout == normalized) return
        linkPeekActionLayout = normalized
        store.saveLinkPeekActionLayout(normalized)
    }

    fun updateFullImmersiveModeEnabled(enabled: Boolean) {
        if (isFullImmersiveModeEnabled == enabled) return
        isFullImmersiveModeEnabled = enabled
        store.saveFullImmersiveModeEnabled(enabled)
        onFullImmersiveModeChanged(enabled)
        refreshGeckoContentTopInsetPolicies()
        lastWindowInsets?.let(::dispatchWindowInsetsToAttachedEngineViews)
    }

    fun updateCompactAddressBarAfterLoadEnabled(enabled: Boolean) {
        if (isCompactAddressBarAfterLoadEnabled == enabled) return
        isCompactAddressBarAfterLoadEnabled = enabled
        compactAddressBarAfterLoadTabId = null
        store.saveCompactAddressBarAfterLoadEnabled(enabled)
    }

    fun updateHideAddressBarOnScrollEnabled(enabled: Boolean) {
        if (isHideAddressBarOnScrollEnabled == enabled) return
        isHideAddressBarOnScrollEnabled = enabled
        expandBottomBar()
        store.saveHideAddressBarOnScrollEnabled(enabled)
    }

    fun updateAddressBarSwipeModeEnabled(enabled: Boolean) {
        if (isAddressBarSwipeModeEnabled == enabled) return
        isAddressBarSwipeModeEnabled = enabled
        browserChromeScrollStates.clear()
        store.saveAddressBarSwipeModeEnabled(enabled)
    }

    fun updateStartupAnimationEnabled(enabled: Boolean) {
        if (isStartupAnimationEnabled == enabled) return
        isStartupAnimationEnabled = enabled
        store.saveStartupAnimationEnabled(enabled)
    }

    fun updateStartupAddressFocusMode(mode: StartupAddressFocusMode) {
        if (startupAddressFocusMode == mode) return
        startupAddressFocusMode = mode
        store.saveStartupAddressFocusMode(mode)
    }

    fun updateHttpPasswordAutofillEnabled(enabled: Boolean) {
        if (enabled && !isHttpPasswordAutofillSupported) return
        if (isHttpPasswordAutofillEnabled == enabled) return
        isHttpPasswordAutofillEnabled = enabled
        store.saveHttpPasswordAutofillEnabled(enabled)
        browserEngineSessions.values.forEach { session ->
            session.setHttpPasswordManagerSelectionEnabled(enabled)
        }
    }

    fun updateFavoriteLaunchAnimationEnabled(enabled: Boolean) {
        if (isFavoriteLaunchAnimationEnabled == enabled) return
        isFavoriteLaunchAnimationEnabled = enabled
        store.saveFavoriteLaunchAnimationEnabled(enabled)
    }

    fun updateFavoriteAnimationSpeed(speed: FavoriteAnimationSpeed) {
        if (favoriteAnimationSpeed == speed) return
        favoriteAnimationSpeed = speed
        store.saveFavoriteAnimationSpeed(speed)
    }

    fun updateOpenHomeOnStartupEnabled(enabled: Boolean) {
        if (isOpenHomeOnStartupEnabled == enabled) return
        isOpenHomeOnStartupEnabled = enabled
        store.saveOpenHomeOnStartupEnabled(enabled)
    }

    fun updateScrollBarEnabled(enabled: Boolean) {
        if (isScrollBarEnabled == enabled) return
        isScrollBarEnabled = enabled
        store.saveScrollBarEnabled(enabled)
        browserEngineSessions.values.forEach { session ->
            session.setNativeVerticalScrollBarEnabled(!enabled)
        }
        if (usesGeckoEngine) refreshGeckoContentTopInsetPolicies()
    }

    fun unlockDeveloperOptions(): Boolean {
        if (isDeveloperOptionsUnlocked) return false
        isDeveloperOptionsUnlocked = true
        store.saveDeveloperOptionsUnlocked(true)
        return true
    }

    fun updateDeveloperSettings(settings: DeveloperSettings) {
        val normalized = settings.normalized()
        if (developerSettings == normalized) return
        val safeAreaModeChanged =
            developerSettings.forceSafeAreaFallback != normalized.forceSafeAreaFallback
        val appLoggingChanged = developerSettings.appLoggingEnabled != normalized.appLoggingEnabled
        val memorySettingsChanged =
            developerSettings.browserMemorySettings != normalized.browserMemorySettings
        developerSettings = normalized
        GeckoLogging.configure(normalized)
        if (appLoggingChanged && !AppLogging.setEnabled(normalized.appLoggingEnabled)) {
            Toast.makeText(activity, R.string.developer_options_logs_clear_failed, Toast.LENGTH_SHORT)
                .show()
        }
        publishBrowserChromeScrollDispatchMode(normalized.browserChromeScrollDispatchMode)
        store.saveDeveloperSettings(normalized)
        refreshDeveloperSafeAreaConfiguration(safeAreaModeChanged)
        if (memorySettingsChanged) refreshMemorySettings()
    }

    fun updateInputDiagnosticsEnabled(enabled: Boolean) {
        if (isInputDiagnosticsEnabled == enabled) return
        BrowserInputDiagnostics.setSessionEnabled(enabled)
        isInputDiagnosticsEnabled = enabled
    }

    internal fun developerDiagnostics(): String = DeveloperDiagnosticsReport.render(
        DeveloperDiagnosticsSnapshot(
            appVersion = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE.toLong(),
            buildType = BuildConfig.BUILD_TYPE,
            sdkInt = Build.VERSION.SDK_INT,
            engine = browserEngineKind,
            engineVersion = browserEngineSessionFactory.runtimeVersionName,
            activeTabCount = activeTabs.size,
            rendererSessionCount = browserEngineSessions.size,
            fullscreenActive = fullscreenVideoState != null,
            externalPreviewActive = externalLinkPreviewState != null,
            inputDiagnosticsEnabled = isInputDiagnosticsEnabled,
            developerSettings = developerSettings,
        ),
    )

    fun copyDeveloperDiagnostics() {
        val report = developerDiagnostics()
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(
            ClipData.newPlainText(
                activity.getString(R.string.developer_options_copy_diagnostics),
                report,
            ),
        )
        Toast.makeText(
            activity,
            R.string.developer_options_diagnostics_copied,
            Toast.LENGTH_SHORT,
        ).show()
    }

    internal fun selectedBrowserEngineScrollMetrics(): BrowserEngineScrollMetrics? =
        browserEngineSessions[selectedTabId]?.scrollMetrics()

    internal fun scrollSelectedBrowserEngineToVerticalOffset(offsetPx: Int): Boolean {
        val session = browserEngineSessions[selectedTabId] ?: return false
        session.scrollToVerticalOffset(offsetPx.coerceAtLeast(0))
        return true
    }

    internal fun scrollSelectedBrowserEngineToTopSmoothly() {
        browserEngineSessions[selectedTabId]?.scrollToTopSmoothly()
    }

    internal fun scrollSelectedBrowserEngineByVerticalOffset(deltaPx: Int): Boolean {
        val session = browserEngineSessions[selectedTabId] ?: return false
        session.scrollByVerticalOffset(deltaPx)
        return true
    }

    fun updateVideoAutoplayBlocked(blocked: Boolean) {
        if (blocked && !isVideoAutoplayBlockingSupported) return
        if (isVideoAutoplayBlocked == blocked) return
        isVideoAutoplayBlocked = blocked
        store.saveVideoAutoplayBlocked(blocked)
        browserEngineSessions.values.forEach { session ->
            session.setVideoAutoplayBlocked(blocked)
        }
    }

    fun updateInlineMediaPlayerMode(mode: InlineMediaPlayerMode) {
        if (!isInlineMediaPlayerSupported || inlineMediaPlayerMode == mode) return
        val shouldEndInlinePresentation =
            !InlineMediaPlayerModeRules.supportsInlinePresentation(mode)
        inlineMediaPlayerMode = mode
        if (shouldEndInlinePresentation) {
            cancelPendingInlineMediaPlayerOpen()
            browserEngineSessions.values.forEach { session ->
                session.setInlineVideoPresentation(
                    identity = null,
                    expected = false,
                    onResult = {},
                )
            }
        }
        store.saveInlineMediaPlayerMode(mode)
        if (shouldEndInlinePresentation && geckoMediaPresentation?.inlineVideoIdentity != null) {
            clearGeckoMediaPresentation()
        }
        refreshGeckoContentTopInsetPolicies()
    }

    fun updateInlineMediaPlayerSeekSettings(settings: InlineMediaPlayerSeekSettings) {
        if (!isInlineMediaPlayerSupported) return
        val normalized = InlineMediaPlayerSeekSettingsRules.normalize(settings)
        if (inlineMediaPlayerSeekSettings == normalized) return
        inlineMediaPlayerSeekSettings = normalized
        store.saveInlineMediaPlayerSeekSettings(normalized)
        refreshGeckoContentTopInsetPolicies()
    }

    @VisibleForTesting
    internal fun updateInlineMediaPlayerEnabled(enabled: Boolean) {
        updateInlineMediaPlayerMode(
            if (enabled) {
                InlineMediaPlayerMode.ButtonInlineAndFullscreen
            } else {
                InlineMediaPlayerMode.ButtonFullscreen
            },
        )
    }

    fun updateWebRtcProtectionMode(mode: WebRtcProtectionMode) {
        if (webRtcProtectionMode == mode) return
        webRtcProtectionMode = mode
        store.saveWebRtcProtectionMode(mode)
        browserEngineSessionFactory.setWebRtcProtectionMode(mode)
    }

    fun updatePrivacySignalSettings(settings: PrivacySignalSettings) {
        if (privacySignalSettings == settings) return
        privacySignalRevision = PRIVACY_SIGNAL_REVISIONS.incrementAndGet()
        privacySignalSettings = settings
        store.savePrivacySignalSettings(settings)
        browserEngineSessions.forEach { (tabId, session) ->
            val policy = geckoPrivacyPolicyFor(tabId) ?: return@forEach
            session.updatePrivacyPolicy(policy) {
                if (
                    browserEngineSessions[tabId] === session &&
                    BrowserUriPolicy.normalizeHttpUrl(pageUrls[tabId]) != null
                ) {
                    session.execute(BrowserEngineCommands.reload())
                }
            }
        }
        geckoLinkPeekBindings.forEach { (view, binding) ->
            val sourceTab = tabs.firstOrNull { tab -> tab.id == binding.sourceTabId }
                ?: return@forEach
            val pageUrl = BrowserUriPolicy.normalizeHttpUrl(binding.committedUrl)
                ?: return@forEach
            binding.session.updatePrivacyPolicy(
                geckoPrivacyPolicyFor(
                    tab = sourceTab,
                    pageUrl = pageUrl,
                    context = protectionRequestContextFor(sourceTab, pageUrl),
                    cssSafeAreaTopInsetPx = 0,
                ),
            ) {
                if (geckoLinkPeekBindings[view] === binding) {
                    binding.session.execute(BrowserEngineCommands.reload())
                }
            }
        }
        val previewRuntime = externalLinkPreviewRuntime
        val previewState = externalLinkPreviewState
        if (previewRuntime != null && previewState?.sessionId == previewRuntime.sessionId) {
            val pageUrl = ExternalLinkPreviewRules.safeCurrentUrl(previewState.currentUrl)
            if (pageUrl != null) {
                previewRuntime.geckoBinding.session.updatePrivacyPolicy(
                    geckoPrivacyPolicyFor(
                        tab = previewRuntime.policyTab,
                        pageUrl = pageUrl,
                        context = protectionRequestContextFor(previewRuntime.policyTab, pageUrl),
                        topInsetPx = 0,
                        navigationGeneration = previewRuntime.generation,
                    ),
                ) {
                    if (
                        externalLinkPreviewRuntime === previewRuntime &&
                        externalLinkPreviewState?.sessionId == previewRuntime.sessionId
                    ) {
                        previewRuntime.geckoBinding.session.execute(BrowserEngineCommands.reload())
                    }
                }
            }
        }
    }

    fun updateAutoDeAmpEnabled(enabled: Boolean) {
        if (isAutoDeAmpEnabled == enabled) return
        isAutoDeAmpEnabled = enabled
        store.saveAutoDeAmpEnabled(enabled)
    }

    fun updateHttpsOnlyMode(mode: HttpsOnlyMode) {
        if (!isHttpsOnlySupported || httpsOnlyMode == mode) return
        httpsOnlyMode = mode
        store.saveHttpsOnlyMode(mode)
        browserEngineSessionFactory.setHttpsOnlyMode(mode)
    }

    fun updateDnsOverHttpsSettings(settings: DnsOverHttpsSettings) {
        if (!isDnsOverHttpsSupported) return
        val sanitized = DnsOverHttpsRules.sanitize(settings)
        if (dnsOverHttpsSettings == sanitized) return
        dnsOverHttpsSettings = sanitized
        store.saveDnsOverHttpsSettings(sanitized)
        browserEngineSessionFactory.setDnsOverHttpsSettings(sanitized)
    }

    fun updateBrowserEngineKind(kind: AndroidBrowserEngineKind) {
        if (kind == browserEngineKind) return
        if (!store.saveAndroidBrowserEngineKind(kind)) return
        if (!BuildConfig.SYSTEM_WEBVIEW_ONLY) {
            GeckoWebPushCoordinator.onBrowserEngineChanged(activity.applicationContext, kind)
        }
        persist()
        store.saveTabsImmediately(persistableTabs(tabs), selectedTabId)
        store.flush()
        onBrowserEngineChangeRequested(kind)
    }

    fun updateAppearanceSettings(settings: AppearanceSettings) {
        val normalized = settings.normalized()
        if (appearanceSettings == normalized) return
        val animationsChanged = appearanceSettings.animationsEnabled != normalized.animationsEnabled
        val fontSizeChanged =
            appearanceSettings.webContentFontSizePercent != normalized.webContentFontSizePercent
        val webContentAppearanceChanged =
            appearanceSettings.appearanceMode != normalized.appearanceMode ||
                appearanceSettings.forceDarkWebsites != normalized.forceDarkWebsites
        if (animationsChanged) {
            animationPolicyRevision = ANIMATION_POLICY_REVISIONS.incrementAndGet()
        }
        appearanceSettings = normalized
        store.saveAppearanceSettings(normalized)
        if (animationsChanged) applyAnimationPolicyToActiveSessions()
        if (webContentAppearanceChanged) applyWebContentAppearance(normalized)
        if (fontSizeChanged) {
            browserEngineSessionFactory.setWebContentFontSizeFactor(
                normalized.webContentFontSizePercent / 100f,
            )
            browserEngineSessions[selectedTabId]?.execute(BrowserEngineCommands.reload())
        }
    }

    private fun applyAnimationPolicyToActiveSessions() {
        browserEngineSessions.forEach { (tabId, session) ->
            val policy = geckoPrivacyPolicyFor(tabId) ?: return@forEach
            session.updatePrivacyPolicy(policy) {
                if (
                    browserEngineSessions[tabId] === session &&
                    BrowserUriPolicy.normalizeHttpUrl(pageUrls[tabId]) != null
                ) {
                    session.execute(BrowserEngineCommands.reload())
                }
            }
        }
        geckoLinkPeekBindings.forEach { (view, binding) ->
            val sourceTab = tabs.firstOrNull { tab -> tab.id == binding.sourceTabId }
                ?: return@forEach
            val pageUrl = BrowserUriPolicy.normalizeHttpUrl(binding.committedUrl)
                ?: return@forEach
            binding.session.updatePrivacyPolicy(
                geckoPrivacyPolicyFor(
                    tab = sourceTab,
                    pageUrl = pageUrl,
                    context = protectionRequestContextFor(sourceTab, pageUrl),
                    cssSafeAreaTopInsetPx = 0,
                ),
            ) {
                if (geckoLinkPeekBindings[view] === binding) {
                    binding.session.execute(BrowserEngineCommands.reload())
                }
            }
        }
        val previewRuntime = externalLinkPreviewRuntime
        val previewState = externalLinkPreviewState
        if (previewRuntime != null && previewState?.sessionId == previewRuntime.sessionId) {
            val pageUrl = ExternalLinkPreviewRules.safeCurrentUrl(previewState.currentUrl)
                ?: return
            previewRuntime.geckoBinding.session.updatePrivacyPolicy(
                geckoPrivacyPolicyFor(
                    tab = previewRuntime.policyTab,
                    pageUrl = pageUrl,
                    context = protectionRequestContextFor(previewRuntime.policyTab, pageUrl),
                    topInsetPx = 0,
                    navigationGeneration = previewRuntime.generation,
                ),
            ) {
                if (
                    externalLinkPreviewRuntime === previewRuntime &&
                    externalLinkPreviewState?.sessionId == previewRuntime.sessionId
                ) {
                    previewRuntime.geckoBinding.session.execute(BrowserEngineCommands.reload())
                }
            }
        }
    }

    fun configureSync(settings: SyncConnectionSettings): Boolean =
        settings.localProfileId
            ?.takeIf { profileId -> localProfiles.any { it.id == profileId } }
            ?.let { syncRepository.configure(settings) }
            ?: false

    fun enrollSync(
        serverPassword: CharArray,
        passphrase: CharArray,
        onComplete: (SyncEnrollmentOutcome) -> Unit,
    ) {
        syncRepository.enroll(serverPassword, passphrase).whenComplete { outcome, _ ->
            mainHandler.post {
                if (!destroyed) {
                    onComplete(outcome ?: SyncEnrollmentOutcome.Failed)
                    if (outcome == SyncEnrollmentOutcome.Enrolled) syncRepository.refresh()
                }
            }
        }
    }

    fun refreshSync() {
        syncRepository.refresh()
    }

    fun connectMozillaSync(profileId: String, deviceName: String): Boolean {
        if (!usesGeckoEngine) return false
        if (localProfiles.none { it.id == profileId }) return false
        if (!mozillaSyncRepository.configureLocalProfile(profileId, deviceName)) return false
        mozillaSyncScope.launch {
            mozillaSyncRepository.start()
            val url = mozillaSyncRepository.beginAuthentication() ?: return@launch
            val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return@launch
            requestProfileSelection(profileId) { selected ->
                if (selected) openMozillaAuthTab(safeUrl)
                else mozillaSyncRepository.authenticationCancelled()
            }
        }
        return true
    }

    private fun openMozillaAuthTab(url: String) {
        if (!usesGeckoEngine) return mozillaSyncRepository.authenticationCancelled()
        val previousAuthTabId = mozillaAuthTabId
        mozillaAuthTabId = null
        mozillaAuthWebChannel?.close()
        mozillaAuthWebChannel = null
        previousAuthTabId?.let(::closeTab)
        val tabId = createBackgroundTab(
            initialUrl = BLANK_URL,
            openerTabId = selectedTabId,
            isIncognito = false,
            transientPopup = true,
        ) ?: return mozillaSyncRepository.authenticationCancelled()
        transientPopupTabIds.remove(tabId)
        federatedLoginPopupTabIds += tabId
        mozillaAuthTabId = tabId
        updateTab(tabId) { it.copy(syncCandyId = null) }
        selectTab(tabId)
        val session = browserEngineSessionFor(tabId)
        mozillaAuthWebChannel = session.bindMozillaAccountWebChannel(
            handler = mozillaSyncRepository::handleWebChannelMessage,
            onReady = { ready ->
                if (!destroyed && mozillaAuthTabId == tabId && browserEngineSessions[tabId] === session) {
                    if (ready) {
                        updateTab(tabId) { it.copy(url = url, isLoading = true) }
                        loadGeckoWithPrivacy(tabId, session, url)
                    } else {
                        closeTab(tabId)
                    }
                }
            },
        )
        if (mozillaAuthWebChannel == null) {
            closeTab(tabId)
            mozillaSyncRepository.authenticationCancelled()
        }
    }

    fun refreshMozillaSync() {
        lastPublishedMozillaTabs = null
        scheduleMozillaTabsPublish()
        mozillaSyncScope.launch { mozillaSyncRepository.refresh() }
    }

    fun disconnectMozillaSync() {
        mozillaSyncScope.launch { mozillaSyncRepository.logout() }
    }

    fun dismissMozillaDevice() {
        viewedMozillaDeviceId = null
    }

    fun openMozillaTab(tab: MozillaSyncTab): Boolean {
        val url = BrowserUriPolicy.normalizeHttpUrl(tab.url) ?: return false
        val profileId = mozillaSyncState.localProfileId ?: return false
        if (localProfiles.none { it.id == profileId }) return false
        return requestProfileSelection(profileId) { selected ->
            if (selected) {
                dismissMozillaDevice()
                createTab(initialUrl = url, isIncognito = false)
            }
        }
    }

    val canSendSelectedTabToMozilla: Boolean
        get() = selectedTab.let { tab ->
            !tab.isIncognito && !isSessionEphemeralTab(tab.id) &&
                tab.id !in activeFederatedLoginFlowTabIds() && !isSyncedProfile(tab.profileId) &&
                tab.profileId !in lockedProfileIds && BrowserUriPolicy.normalizeHttpUrl(tab.url) != null
        }

    fun sendSelectedTabToMozillaDevice(deviceId: String, onComplete: (Boolean) -> Unit) {
        val tab = selectedTab
        val url = BrowserUriPolicy.normalizeHttpUrl(tab.url)
        val device = mozillaSyncState.devices.firstOrNull { it.id == deviceId && it.canReceiveTabs }
        if (!canSendSelectedTabToMozilla || url == null || device == null) {
            onComplete(false)
            return
        }
        mozillaSyncScope.launch {
            onComplete(mozillaSyncRepository.sendTab(deviceId, tab.title, url))
        }
    }

    fun onAppearanceConfigurationChanged() {
        val externalPreview = externalLinkPreviewState
        browserEngineSessionFactory.onConfigurationChanged(activity.resources.configuration)
        applyWebContentAppearance(appearanceSettings)
        if (geckoLinkPeekBindings.isNotEmpty()) {
            contentActions.dismiss()
        }
        destroyLinkPeekPreviewSessions()
        if (usesGeckoEngine) {
            browserEngineSessions.values.forEach { session ->
                session.execute(BrowserEngineCommands.reload())
            }
        } else {
            recreateSystemWebViewSessionsForAppearance()
        }
        if (externalPreview != null) recreateExternalLinkPreviewRuntime(externalPreview)
    }

    fun onViewportAspectRatioChanged() {
        previewEpoch++
        invalidateRestorationPreview()
        pendingGeckoPreviewCaptures.keys.toList().forEach(::cancelPendingGeckoPreviewCapture)
        previews.clear()
        previewRepository.clear()
    }

    private fun applyWebContentAppearance(settings: AppearanceSettings) {
        browserEngineSessionFactory.setWebContentColorScheme(
            BrowserWebContentAppearanceRules.colorScheme(
                settings = settings,
                systemDark = activity.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
            ),
        )
        browserEngineSessionFactory.setForceDarkWebsites(settings.forceDarkWebsites)
    }

    fun updateDownloadSettings(settings: BrowserDownloadSettings) {
        val normalized = settings.normalized()
        if (downloadSettings == normalized) return
        downloadSettings = normalized
        store.saveDownloadSettings(normalized)
    }

    fun updateProfilesEnabled(enabled: Boolean) {
        if (profilesEnabled == enabled) return
        dismissClosedTabUndo()
        if (!enabled) {
            val firstProfileId = profiles.first().id
            if (activeProfileId != firstProfileId && !selectProfile(firstProfileId)) return
        }
        profilesEnabled = enabled
        store.saveProfilesEnabled(enabled)
        if (!enabled) {
            externalLinkPreviewState
                ?.takeIf { it.targetProfileId != profiles.first().id }
                ?.copy(targetProfileId = profiles.first().id)
                ?.let(::recreateExternalLinkPreviewRuntime)
        }
    }

    fun prepareTabOverview(onReady: () -> Unit = {}) {
        addressBarSwipeOrder = null
        pruneStaleTabs()
        refreshSelectedTabPreview(onReady)
    }

    fun refreshSelectedTabPreview(onReady: () -> Unit = {}) {
        captureVisiblePreview(selectedTabId, onComplete = onReady)
    }

    internal fun beginAddressBarTabSwipe() {
        // Check once per drag so the preview and the final selection use the same order.
        if (addressBarSwipeOrder?.isExpired(SystemClock.elapsedRealtime()) == true) {
            addressBarSwipeOrder = null
        }
        captureVisiblePreview(selectedTabId, acceptAfterDeparture = true)
    }

    internal fun setSelectedBrowserBackdropBlurRegion(region: BrowserBackdropBlurRegion?) {
        if (selectedBrowserBackdropBlurRegion == region) return
        selectedBrowserBackdropBlurRegion = region
        browserEngineSessions[selectedTabId]?.setBackdropBlurRegion(region)
    }

    internal fun setExternalLinkPreviewBackdropBlurRegion(
        sessionId: Long,
        region: BrowserBackdropBlurRegion?,
    ) {
        val runtime = externalLinkPreviewRuntime
            ?.takeIf { candidate -> candidate.sessionId == sessionId }
            ?: return
        if (runtime.backdropBlurRegion == region) return
        runtime.backdropBlurRegion = region
        runtime.geckoBinding.session.setBackdropBlurRegion(region)
    }

    fun setAddressBarBoundsInViewport(
        leftPx: Float,
        topPx: Float,
        rightPx: Float,
        bottomPx: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
    ) {
        val updatedRect = AddressBarAutoDockRules.viewportRect(
            leftPx = leftPx,
            topPx = topPx,
            rightPx = rightPx,
            bottomPx = bottomPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
        )
        if (addressBarViewportRect == updatedRect) return
        addressBarViewportRect = updatedRect
        scheduleSelectedAddressBarAutoDockProbe()
    }

    fun clearAddressBarBoundsInViewport() {
        addressBarViewportRect = null
        cancelAddressBarAutoDockProbe()
    }

    fun setAutoParkedAddressBarBoundsInViewport(
        leftPx: Float,
        topPx: Float,
        rightPx: Float,
        bottomPx: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
    ) {
        val rect = AddressBarAutoDockRules.viewportRect(
            leftPx, topPx, rightPx, bottomPx, viewportWidthPx, viewportHeightPx,
        )
        if (autoParkedAddressBarRect == rect) return
        autoParkedAddressBarRect = rect
        scheduleAutoParkedAddressBarProbe(350L)
    }

    fun clearAutoParkedAddressBarBounds() {
        autoParkedAddressBarRect = null
        pendingAutoParkedAddressBarProbe?.let(mainHandler::removeCallbacks)
        pendingAutoParkedAddressBarProbe = null
    }

    private fun clearAutoParkedAddressBar() {
        clearAutoParkedAddressBarBounds()
        autoParkedAddressBar = null
        autoParkedAddressBarOffsetFraction = 0f
    }

    private fun scheduleAutoParkedAddressBarProbe(delayMillis: Long) {
        pendingAutoParkedAddressBarProbe?.let(mainHandler::removeCallbacks)
        if (
            !isAddressBarAutomaticallyParked ||
            autoParkedAddressBarRect == null ||
            autoParkedAddressBarOffsetFraction > 0f
        ) return
        val probe = Runnable {
            pendingAutoParkedAddressBarProbe = null
            val parked = autoParkedAddressBar ?: return@Runnable
            val rect = autoParkedAddressBarRect ?: return@Runnable
            val session = browserEngineSessions[parked.first] ?: return@Runnable
            if (!isAddressBarAutomaticallyParked || !isAddressBarAutoDockBrowserVisible()) return@Runnable
            session.probeTextInputOcclusion(rect, TextInputOcclusionProbeMode.AllEditors) { result ->
                if (
                    autoParkedAddressBar !== parked ||
                    autoParkedAddressBarRect != rect ||
                    autoParkedAddressBarOffsetFraction > 0f ||
                    browserEngineSessions[parked.first] !== session ||
                    !isAddressBarAutomaticallyParked ||
                    !isAddressBarAutoDockBrowserVisible()
                ) return@probeTextInputOcclusion
                if (result == TextInputOcclusionProbeResult.Occluded) {
                    val available = 1f - (addressBarDockPlacement?.verticalFraction ?: 0f)
                    // Use one clearance nudge per automatic park. The new layout must not
                    // trigger another nudge over the same editor and push the pill up the edge.
                    autoParkedAddressBarOffsetFraction =
                        (rect.bottomFraction - rect.topFraction).coerceIn(0f, available)
                }
            }
        }
        pendingAutoParkedAddressBarProbe = probe
        mainHandler.postDelayed(probe, delayMillis)
    }

    fun previewTopInsetPx(tabId: String): Int = if (
        !developerSettings.forceSafeAreaFallback &&
        !isSafeAreaForced(tabId) &&
        tabId !in automaticNativeTopSafeAreaTabIds &&
        tabId !in outgoingNativeTopSafeAreaTabIds &&
        !webContentTopBarStates.containsKey(tabId) &&
        !hasSessionTopSafeArea(tabId)
    ) {
        0
    } else {
        currentSafeAreaTopInsetPx()
    }

    fun updateBlockerSettings(settings: BlockerSettings) {
        val thirdPartyCookieSettingChanged =
            workerSettings.blockThirdPartyCookies != settings.blockThirdPartyCookies
        val cookieConsentSettingChanged =
            workerSettings.hideCookieConsent != settings.hideCookieConsent
        blockerSettings = settings
        workerSettings = settings
        store.saveBlockerSettings(settings)
        if (!thirdPartyCookieSettingChanged && !cookieConsentSettingChanged) return
        if (thirdPartyCookieSettingChanged) {
            browserEngineSessionFactory.setBlockThirdPartyCookies(settings.blockThirdPartyCookies)
        }
        browserEngineSessions.forEach { (tabId, session) ->
            updateProtectionRequestContext(tabId, pageUrls[tabId])
            geckoPrivacyPolicyFor(tabId)?.let { policy ->
                session.updatePrivacyPolicy(policy) {
                    session.execute(BrowserEngineCommands.reload())
                }
            }
        }
        geckoLinkPeekBindings.values.forEach { binding ->
            val sourceTab = tabs.firstOrNull { tab -> tab.id == binding.sourceTabId }
                ?: return@forEach
            val pageUrl = binding.committedUrl
            binding.session.updatePrivacyPolicy(
                geckoPrivacyPolicyFor(
                    tab = sourceTab,
                    pageUrl = pageUrl,
                    context = protectionRequestContextFor(sourceTab, pageUrl),
                    cssSafeAreaTopInsetPx = 0,
                ),
            )
        }
        externalLinkPreviewRuntime?.let { runtime ->
            val pageUrl = externalLinkPreviewState?.currentUrl ?: runtime.policyTab.url
            runtime.geckoBinding.session.updatePrivacyPolicy(
                geckoPrivacyPolicyFor(
                    tab = runtime.policyTab,
                    pageUrl = pageUrl,
                    context = protectionRequestContextFor(runtime.policyTab, pageUrl),
                ),
            )
        }
    }

    fun pauseSiteProtection(tabId: String, persistently: Boolean): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val host = PrivacyRequestSanitizer.webHost(pageUrls[tabId] ?: tab.url) ?: return false
        if (persistently && SiteExceptionRules.mayPersist(tab.isIncognito)) {
            permanentSiteExceptions = permanentSiteExceptions + (
                tab.profileId to SiteExceptionRules.withException(
                    permanentSiteExceptions[tab.profileId].orEmpty(),
                    host,
                )
            )
            temporarySiteExceptions.computeIfPresent(tabId) { _, hosts ->
                hosts.filterNot { exception ->
                    SiteExceptionRules.isPaused(host, listOf(exception))
                }.toSet().takeIf(Set<String>::isNotEmpty)
            }
            store.savePermanentSiteExceptions(permanentSiteExceptions)
            refreshProtectionForProfile(tab.profileId)
        } else temporarySiteExceptions[tabId] = setOf(host)
        siteExceptionRevision++
        reloadTabWithProtection(tabId)
        return true
    }

    fun resumeSiteProtection(tabId: String): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val host = PrivacyRequestSanitizer.webHost(pageUrls[tabId] ?: tab.url) ?: return false
        var changed = false
        var persistentChanged = false
        temporarySiteExceptions.computeIfPresent(tabId) { _, hosts ->
            val retained = hosts.filterNot { exception ->
                SiteExceptionRules.isPaused(host, listOf(exception))
            }.toSet()
            changed = changed || retained.size != hosts.size
            retained.takeIf(Set<String>::isNotEmpty)
        }
        if (!tab.isIncognito) {
            val profileHosts = permanentSiteExceptions[tab.profileId].orEmpty()
            val retained = profileHosts.filterNot { exception ->
                SiteExceptionRules.isPaused(host, listOf(exception))
            }.toSet()
            if (retained.size != profileHosts.size) {
                changed = true
                persistentChanged = true
                permanentSiteExceptions = if (retained.isEmpty()) {
                    permanentSiteExceptions - tab.profileId
                } else {
                    permanentSiteExceptions + (tab.profileId to retained)
                }
                store.savePermanentSiteExceptions(permanentSiteExceptions)
            }
        }
        if (!changed) return false
        if (persistentChanged) refreshProtectionForProfile(tab.profileId)
        siteExceptionRevision++
        reloadTabWithProtection(tabId)
        return true
    }

    fun setCookieBannerRemovalDisabled(tabId: String, disabled: Boolean): Boolean =
        updateSitePrivacyOverrides(tabId) { current, host ->
            current.copy(
                cookieBannerRemovalDisabled = SitePrivacyOverrideRules.overrideForSelection(
                    enabled = disabled,
                    bundledDefault = bundledSitePrivacyDefaults.cookieBannerRemovalDisabled(host),
                ),
            )
        }

    fun setForceVerticalScrolling(tabId: String, enabled: Boolean): Boolean =
        updateSitePrivacyOverrides(tabId) { current, host ->
            current.copy(
                forceVerticalScrolling = SitePrivacyOverrideRules.overrideForSelection(
                    enabled = enabled,
                    bundledDefault = bundledSitePrivacyDefaults.forceVerticalScrolling(host),
                ),
            )
        }

    fun setForcePageZooming(tabId: String, enabled: Boolean): Boolean =
        updateSitePrivacyOverrides(tabId) { current, _ ->
            current.copy(
                forcePageZooming = SitePrivacyOverrideRules.overrideForSelection(
                    enabled = enabled,
                    bundledDefault = false,
                ),
            )
        }

    fun setForceSafeArea(tabId: String, enabled: Boolean): Boolean =
        updateSitePrivacyOverrides(tabId, reloadAffectedPages = false) { current, _ ->
            current.copy(
                forceSafeArea = SitePrivacyOverrideRules.overrideForSelection(
                    enabled = enabled,
                    bundledDefault = false,
                ),
            )
        }

    private fun updateSitePrivacyOverrides(
        tabId: String,
        reloadAffectedPages: Boolean = true,
        persistently: Boolean = true,
        transform: (SitePrivacyOverrides, String) -> SitePrivacyOverrides,
    ): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val host = PrivacyRequestSanitizer.webHost(pageUrls[tabId] ?: tab.url) ?: return false
        val current = sitePrivacyOverridesFor(tab)[host] ?: SitePrivacyOverrides()
        val updated = transform(current, host)
        if (updated == current) return false

        val affectedTabIds = linkedSetOf(tabId)
        if (tab.isIncognito || !persistently) {
            val byHost = SitePrivacyOverrideRules.withOverride(
                temporarySitePrivacyOverrides[tabId].orEmpty(),
                host,
                updated,
            )
            if (byHost.isEmpty()) temporarySitePrivacyOverrides.remove(tabId)
            else temporarySitePrivacyOverrides[tabId] = byHost

        } else {
            val byHost = SitePrivacyOverrideRules.withOverride(
                permanentSitePrivacyOverrides[tab.profileId].orEmpty(),
                host,
                updated,
            )
            permanentSitePrivacyOverrides = if (byHost.isEmpty()) {
                permanentSitePrivacyOverrides - tab.profileId
            } else {
                permanentSitePrivacyOverrides + (tab.profileId to byHost)
            }
            store.saveSitePrivacyOverrides(permanentSitePrivacyOverrides)
            temporarySitePrivacyOverrides.computeIfPresent(tabId) { _, overrides ->
                SitePrivacyOverrideRules.withOverride(
                    current = overrides,
                    host = host,
                    overrides = SitePrivacyOverrides(),
                ).takeIf(Map<String, SitePrivacyOverrides>::isNotEmpty)
            }
            tabs.asSequence()
                .filter { candidate -> candidate.profileId == tab.profileId && !candidate.isIncognito }
                .forEach { candidate ->
                    val candidateHost = PrivacyRequestSanitizer.webHost(
                        pageUrls[candidate.id] ?: candidate.url,
                    )
                    if (candidateHost == host) affectedTabIds += candidate.id

                }
        }
        siteExceptionRevision++
        affectedTabIds.forEach { affectedTabId ->
            val hasResidentEngineSession = affectedTabId == tabId ||
                affectedTabId in browserEngineSessions
            val dispatchUpdatedInsets = {
                lastWindowInsets?.let { insets ->
                    geckoViewBindings.values
                        .filter { binding -> binding.tabId == affectedTabId }
                        .forEach { binding ->
                            applyGeckoWindowInsets(binding.view, binding.tabId, insets)
                        }
                }
                Unit
            }
            val residentSession = browserEngineSessions[affectedTabId]
            if (!reloadAffectedPages && residentSession != null) {
                val policy = geckoPrivacyPolicyFor(affectedTabId)
                if (policy != null) {
                    residentSession.updatePrivacyPolicy(policy, onReady = dispatchUpdatedInsets)
                } else {
                    dispatchUpdatedInsets()
                }
            } else {
                dispatchUpdatedInsets()
            }
            if (reloadAffectedPages && hasResidentEngineSession) {
                reloadTabWithProtection(affectedTabId)
            }
        }
        return true
    }

    fun updateInactiveTabLifetime(lifetime: InactiveTabLifetime) {
        inactiveTabLifetime = lifetime
        store.saveInactiveTabLifetime(lifetime)
        pruneStaleTabs()
    }

    fun updateLastActiveTabTimeoutMinutes(minutes: Int) {
        lastActiveTabTimeoutMinutes = TabRetentionRules.normalizeLastActiveTabTimeout(minutes)
        lastActiveTabBackground = null
        store.saveLastActiveTabTimeoutMinutes(lastActiveTabTimeoutMinutes)
    }

    fun updateResidentTabLimit(limit: Int) {
        residentTabLimit = BrowserSessionResidencyRules.normalizedLimit(limit)
        store.saveResidentTabLimit(residentTabLimit)
        scheduleResidentSessionTrim()
    }

    fun updateSearchEngine(engine: SearchEngine) {
        searchEngine = engine
        store.saveSearchEngine(engine)
    }

    fun updateSearchShortcuts(shortcuts: List<SearchShortcut>) {
        searchShortcuts = SearchShortcutRules.sanitize(shortcuts)
        store.saveSearchShortcuts(searchShortcuts)
    }

    fun updatePageTranslationProvider(provider: PageTranslationProvider) {
        pageTranslationProvider = provider
        store.savePageTranslationProvider(provider)
    }

    fun updateSearxngSettings(settings: SearxngSettings) {
        searxngSettings = SearxngRules.sanitize(settings)
        store.saveSearxngSettings(searxngSettings)
    }

    fun updateSearchEnginePickerVisible(visible: Boolean) {
        isSearchEnginePickerVisible = visible
        store.saveSearchEnginePickerVisible(visible)
    }

    fun updateAiModeToggleVisible(visible: Boolean) {
        isAiModeToggleVisible = visible
        store.saveAiModeToggleVisible(visible)
    }

    fun updateStatusBarScrollEnabled(enabled: Boolean) {
        if (isStatusBarScrollEnabled == enabled) return
        isStatusBarScrollEnabled = enabled
        store.saveStatusBarScrollEnabled(enabled)
    }

    fun updateStatusBarScrollTargetWidthPercent(widthPercent: Int) {
        val normalized = StatusBarScrollRules.targetWidthPercent(widthPercent)
        if (statusBarScrollTargetWidthPercent == normalized) return
        statusBarScrollTargetWidthPercent = normalized
        store.saveStatusBarScrollTargetWidthPercent(normalized)
    }
    fun updateFormDraftSavingEnabled(enabled: Boolean) {
        store.saveFormDraftSavingEnabled(enabled)
        formDrafts.setEnabled(enabled) { cleared ->
            if (!cleared) Toast.makeText(activity, R.string.form_drafts_clear_failed, Toast.LENGTH_LONG).show()
        }
        refreshWebAnnotationBinding()
        refreshFormDraftBinding()
    }

    private fun refreshWebAnnotationBinding() {
        val tab = tabs.firstOrNull { it.id == selectedTabId }
        val session = browserEngineSessions[selectedTabId]
        val url = tab?.let { pageUrls[it.id] ?: it.url }
        val generation = navigationGenerations.getOrDefault(selectedTabId, 0)
        if (tab == null || session == null || url == null || tab.isLoading || tab.isIncognito ||
            destroyed || isActiveProfileLocked || browsingDataClearPending ||
            externalLinkPreviewState != null || isSyncedProfile(tab.profileId)) {
            webAnnotations.detach()
            return
        }
        webAnnotations.bind(session, tab.profileId, url, generation, isActive = isActivityResumed) {
            !destroyed && isActivityResumed && !browsingDataClearPending && externalLinkPreviewState == null &&
                selectedTabId == tab.id && tab.profileId !in lockedProfileIds &&
                browserEngineSessions[tab.id] === session && navigationGenerations.getOrDefault(tab.id, 0) == generation &&
                tabs.any { it.id == tab.id && !it.isIncognito && it.profileId == tab.profileId } &&
                (pageUrls[tab.id] ?: tabs.firstOrNull { it.id == tab.id }?.url) == url
        }
    }

    private fun refreshFormDraftBinding() {
        val tab = tabs.firstOrNull { it.id == selectedTabId }
        val session = browserEngineSessions[selectedTabId]
        val url = tab?.let { pageUrls[it.id] ?: it.url }
        val generation = navigationGenerations.getOrDefault(selectedTabId, 0)
        if (tab == null || session == null || url == null || tab.isLoading ||
            !isActivityResumed || destroyed || isActiveProfileLocked ||
            browsingDataClearPending || externalLinkPreviewState != null || isSyncedProfile(tab.profileId)) {
            formDrafts.detach()
            return
        }
        formDrafts.bind(
            session = session,
            profileId = tab.profileId,
            url = url,
            generation = generation,
            tabId = tab.id,
            isPrivate = tab.isIncognito,
        ) {
            !destroyed && isActivityResumed && !browsingDataClearPending &&
                externalLinkPreviewState == null && selectedTabId == tab.id &&
                tab.profileId !in lockedProfileIds && browserEngineSessions[tab.id] === session &&
                navigationGenerations.getOrDefault(tab.id, 0) == generation &&
                tabs.any { it.id == tab.id && it.isIncognito == tab.isIncognito && it.profileId == tab.profileId } &&
                (pageUrls[tab.id] ?: tabs.firstOrNull { it.id == tab.id }?.url) == url
        }
    }

    fun updateRecallEnabled(enabled: Boolean) {
        if (recallDisablePending || isRecallEnabled == enabled) return
        if (enabled) {
            isRecallEnabled = true
            store.saveRecallEnabled(true)
            return
        }
        recallDisablePending = true
        historyMutationExecutor.execute {
            val cleared = recallRepository.clear()
            mainHandler.post {
                if (!destroyed && cleared) {
                    isRecallEnabled = false
                    store.saveRecallEnabled(false)
                }
                recallDisablePending = false
            }
        }
    }

    internal fun updateHistoryRetentionDays(days: Int) {
        if (historyRetentionDays == days || !historyRepository.setRetentionDays(days)) return
        historyRetentionDays = historyRepository.retentionDays()
        historyMutationExecutor.execute {
            val result = historyRepository.pruneExpired()
            mainHandler.post {
                if (!destroyed) {
                    if (result.committed) {
                        historyRevision++
                        applyCandyTrailRedactions(store.loadPendingCandyTrailRedactions())
                        candyTrailRepository.processPendingRedactions()
                    } else {
                        Toast.makeText(activity, activity.getString(R.string.history_clear_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    internal fun updateHistoryRecordingMode(mode: HistoryRecordingMode) {
        if (historyRecordingMode == mode) return
        if (historyRepository.setRecordingMode(mode)) historyRecordingMode = mode
    }

    fun updateSearchSuggestionProvider(provider: SearchSuggestionProvider) {
        searchSuggestionProvider = provider
        store.saveSearchSuggestionProvider(provider)
    }

    fun updateHistorySuggestionsEnabled(enabled: Boolean) {
        isHistorySuggestionsEnabled = enabled
        store.saveHistorySuggestionsEnabled(enabled)
    }

    fun updateDismissResistancePercent(percent: Int) {
        dismissResistancePercent = percent.coerceIn(10, 90)
        store.saveDismissResistancePercent(dismissResistancePercent)
    }

    fun updateTabOverviewMode(mode: TabOverviewMode) {
        tabOverviewMode = mode
        store.saveTabOverviewMode(mode)
    }

    fun updateTabOverviewGridColumns(columns: Int) {
        val normalized = BrowserTabOverviewLayoutRules.normalizeGridColumns(columns)
        if (normalized == tabOverviewGridColumns) return
        tabOverviewGridColumns = normalized
        store.saveTabOverviewGridColumns(normalized)
    }

    fun updateTabStackFolderMode(mode: TabOverviewMode) {
        tabStackFolderMode = mode
        store.saveTabStackFolderMode(mode)
    }

    fun updateTabListStartsAtBottom(enabled: Boolean) {
        tabListStartsAtBottom = enabled
        store.saveTabListStartsAtBottom(enabled)
    }

    fun updateNewTabsInCurrentStackEnabled(enabled: Boolean) {
        newTabsInCurrentStackEnabled = enabled
        store.saveNewTabsInCurrentStackEnabled(enabled)
    }

    fun updateNewTabAddressFocusEnabled(enabled: Boolean) {
        if (isNewTabAddressFocusEnabled == enabled) return
        isNewTabAddressFocusEnabled = enabled
        store.saveNewTabAddressFocusEnabled(enabled)
    }

    fun updateAutoCreateLinkStacksEnabled(enabled: Boolean) {
        autoCreateLinkStacksEnabled = enabled
        store.saveAutoCreateLinkStacksEnabled(enabled)
    }

    private fun inheritCurrentTabStack(
        tab: BrowserTab,
        sourceTabId: String?,
        placeNextToSource: Boolean = false,
    ) {
        val updated = TabStackRules.inheritForNewTab(
            stacks = tabStacks,
            tabs = tabs,
            sourceTabId = sourceTabId,
            newTabId = tab.id,
            enabled = newTabsInCurrentStackEnabled,
            placeNextToSource = placeNextToSource,
        )
        if (updated != tabStacks) tabStacks.replaceWith(updated)
    }

    private fun completeLinkedNativePopupStack(tabId: String, address: String?) {
        val candidate = linkedNativePopupOpeners[tabId] ?: return
        if (address == BLANK_URL) return
        linkedNativePopupOpeners.remove(tabId)
        val linkedUrl = BrowserUriPolicy.normalizeHttpUrl(address) ?: return
        if (
            nativePopupSessions[tabId] !== candidate.session ||
            linkedUrl != candidate.targetUrl ||
            SystemClock.elapsedRealtime() - candidate.acceptedAtElapsedRealtime >
                PopupNavigationRules.pendingTimeoutMillis(preopenedBlank = true) ||
            tabId in transientPopupTabIds ||
            tabId in federatedLoginPopupTabIds ||
            FederatedLoginRules.isProviderNavigation(linkedUrl)
        ) return
        val sourceUrl = BrowserUriPolicy.normalizeHttpUrl(candidate.opener.openerUrl) ?: return
        val opener = tabs.firstOrNull { it.id == candidate.opener.openerTabId } ?: return
        if (opener.profileId != candidate.opener.profileId || opener.isIncognito != candidate.opener.isIncognito) return
        createStackForLinkedTab(sourceTabId = opener.id, newTabId = tabId, sourceUrl = sourceUrl)
    }

    private fun createStackForLinkedTab(sourceTabId: String, newTabId: String, sourceUrl: String? = null) {
        if (!autoCreateLinkStacksEnabled && sourceUrl == null) return
        val source = tabs.firstOrNull { it.id == sourceTabId } ?: return
        val currentUrl = BrowserUriPolicy.normalizeHttpUrl(pageUrls[sourceTabId] ?: source.url) ?: return
        if (sourceUrl != null) {
            if (currentUrl != sourceUrl) return
            val child = tabs.firstOrNull { it.id == newTabId } ?: return
            // When several native links opened before the first commit created a stack, the later
            // links should still honor the independent existing-stack preference at commit time.
            inheritCurrentTabStack(child, sourceTabId)
        }
        if (!autoCreateLinkStacksEnabled) return
        val name = Uri.parse(currentUrl).host ?: return
        val updated = TabStackRules.createForNewLinkedTab(
            stacks = tabStacks,
            tabs = tabs,
            sourceTabId = sourceTabId,
            newTabId = newTabId,
            stackId = UUID.randomUUID().toString(),
            name = name,
        )
        if (updated != tabStacks) tabStacks.replaceWith(updated)
    }

    fun updateAutomaticTabSortingEnabled(enabled: Boolean) {
        addressBarSwipeOrder = null
        automaticTabSortingEnabled = enabled
        store.saveAutomaticTabSortingEnabled(enabled)
        persist()
    }

    fun updateClosedTabUndoEnabled(enabled: Boolean) {
        isClosedTabUndoEnabled = enabled
        store.saveClosedTabUndoEnabled(enabled)
        if (!enabled) dismissClosedTabUndo()
    }

    fun setSelectedDomainMuted(muted: Boolean): Boolean = setDomainMuted(selectedTabId, muted)

    fun setSelectedAlwaysBlockPopups(enabled: Boolean): Boolean =
        setAlwaysBlockPopups(selectedTabId, enabled)

    fun setAlwaysBlockPopups(tabId: String, enabled: Boolean): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val pageUrl = pageUrls[tabId] ?: tab.url
        val domain = PopupSiteRules.domainForUrl(pageUrl) ?: return false
        if (isAlwaysBlockPopupsEnabled(tab, pageUrl) == enabled) return false
        val domainsByProfile = if (tab.isIncognito) {
            temporaryAlwaysBlockPopupDomains
        } else {
            permanentAlwaysBlockPopupDomains
        }
        val updated = PopupSiteRules.withAlwaysBlockState(
            current = domainsByProfile[tab.profileId].orEmpty(),
            domain = domain,
            enabled = enabled,
        )
        if (updated.isEmpty()) domainsByProfile.remove(tab.profileId)
        else domainsByProfile[tab.profileId] = updated
        if (!tab.isIncognito) {
            store.saveAlwaysBlockPopupDomains(permanentAlwaysBlockPopupDomains.toMap())
        }
        return true
    }

    fun setDomainMuted(tabId: String, muted: Boolean): Boolean {
        if (!isDomainMuteSupported) return false
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val pageUrl = pageUrls[tabId] ?: tab.url
        val domain = DomainMuteRules.domainForUrl(pageUrl) ?: return false
        if (isDomainMuted(tab, pageUrl) == muted) return false
        val domainsByProfile = if (tab.isIncognito) {
            temporaryMutedDomains
        } else {
            permanentMutedDomains
        }
        val updated = DomainMuteRules.withMutedState(
            current = domainsByProfile[tab.profileId].orEmpty(),
            domain = domain,
            muted = muted,
        )
        if (updated.isEmpty()) domainsByProfile.remove(tab.profileId)
        else domainsByProfile[tab.profileId] = updated
        if (!tab.isIncognito) store.saveMutedDomains(permanentMutedDomains.toMap())
        refreshDomainMuteForProfile(tab.profileId, tab.isIncognito)
        return true
    }

    fun setStatusBarScrollEnabled(tabId: String, enabled: Boolean): Boolean {
        if (!isStatusBarScrollEnabled) return false
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val pageUrl = pageUrls[tabId] ?: tab.url
        val domain = SiteDomainRules.domainForUrl(pageUrl) ?: return false
        if (isStatusBarScrollDomainEnabled(tabId) == enabled) return false
        val domainsByProfile = if (tab.isIncognito) {
            temporaryStatusBarScrollDisabledDomains
        } else {
            permanentStatusBarScrollDisabledDomains
        }
        val updated = StatusBarScrollRules.withEnabledState(
            disabledDomains = domainsByProfile[tab.profileId].orEmpty(),
            domain = domain,
            enabled = enabled,
        )
        if (updated.isEmpty()) domainsByProfile.remove(tab.profileId)
        else domainsByProfile[tab.profileId] = updated
        if (!tab.isIncognito) {
            store.saveStatusBarScrollDisabledDomains(
                permanentStatusBarScrollDisabledDomains.toMap(),
            )
        }
        publishStatusBarScrollPageContext(visible = true)
        return true
    }

    fun setSelectedStatusBarScrollEnabled(enabled: Boolean): Boolean =
        setStatusBarScrollEnabled(selectedTabId, enabled)

    fun setSelectedDesktopView(enabled: Boolean): Boolean =
        setDesktopView(selectedTabId, enabled)

    fun canExportAppData(): Boolean = tabs.none(BrowserTab::isIncognito)

    fun setDesktopView(tabId: String, enabled: Boolean): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val pageUrl = pageUrls[tabId] ?: tab.url
        val domain = DesktopSiteRules.domainForUrl(pageUrl) ?: return false
        if (isDesktopView(tab, pageUrl) == enabled) return false
        val domainsByProfile = if (tab.isIncognito) {
            temporaryDesktopViewDomains
        } else {
            permanentDesktopViewDomains
        }
        val updated = DesktopSiteRules.withDesktopViewState(
            current = domainsByProfile[tab.profileId].orEmpty(),
            domain = domain,
            enabled = enabled,
        )
        if (updated.isEmpty()) domainsByProfile.remove(tab.profileId)
        else domainsByProfile[tab.profileId] = updated
        if (!tab.isIncognito) {
            store.saveDesktopViewDomains(permanentDesktopViewDomains.toMap())
        }
        reloadDesktopViewDomain(
            profileId = tab.profileId,
            isIncognito = tab.isIncognito,
            domain = domain,
        )
        return true
    }

    fun clearBrowsingData() {
        dismissClosedTabUndo()
        if (browsingDataClearPending) return
        browsingDataClearPending = true
        webAnnotations.detach()
        formDrafts.detach()
        cancelPendingPermissionAccess()
        cancelPendingHttpAuthChallenge()
        cancelPendingFileChooser()
        cancelPendingWebPrompt()
        dismissFirefoxExtensionPopup()
        releaseExternalLinkPreviewRuntime(resumeSelectedTab = false)
        destroyLinkPeekPreviewSessions()
        geckoSessionStateStore.clear()
        webViewStateRepository.clear()
        browserEngineSessionFactory.clearAllData { cleared ->
            if (destroyed) return@clearAllData
            if (!cleared) {
                completeBrowsingDataClear(false)
                return@clearAllData
            }
            formDrafts.clear { draftsCleared ->
                if (!draftsCleared) {
                    completeBrowsingDataClear(false)
                    return@clear
                }
                historyMutationExecutor.execute {
                    val pushCleared = BuildConfig.SYSTEM_WEBVIEW_ONLY || runCatching {
                        runBlocking {
                            GeckoWebPushCoordinator.clearAllData(activity.applicationContext)
                        }
                    }.getOrDefault(false)
                    mainHandler.post { completeBrowsingDataClear(pushCleared) }
                }
            }
        }
    }

    private fun completeBrowsingDataClear(cleared: Boolean) {
        if (destroyed) return
        if (!cleared) {
            browsingDataClearPending = false
            Toast.makeText(activity, R.string.history_clear_failed, Toast.LENGTH_SHORT).show()
            engineViewRevision++
            return
        }
        browserEngineSessions.keys.toList().forEach(::closeBrowserEngineSession)
        finishClearingBrowsingData()
        engineViewRevision++
    }

    private fun finishClearingBrowsingData() {
        activePermissions.clear()
        permissionRepository.clearAll()
        permissionRevision++
        tabs.forEach { tab ->
            updateProtectionRequestContext(tab.id, pageUrls[tab.id] ?: tab.url)
        }
        mainHandler.removeCallbacks(blockerCountFlush)
        synchronized(privacyEventLock) {
            pendingBlockedCounts.clear()
            pendingPrivacyTabs.clear()
            reportedAllowedDecisions.clear()
            blockerFlushScheduled.set(false)
            privacyXRayRepository.clear()
        }
        incognitoRuleHits.clear()
        if (filterRules.any { it.hitCount > 0 }) {
            filterRules.indices.forEach { index ->
                filterRules[index] = filterRules[index].copy(hitCount = 0)
            }
            savePersistentFilterRules()
        }
        privacySnapshots.clear()
        temporarySiteExceptions.clear()
        permanentSiteExceptions = emptyMap()
        store.savePermanentSiteExceptions(emptyMap())
        temporarySitePrivacyOverrides.clear()
        permanentSitePrivacyOverrides = emptyMap()
        store.saveSitePrivacyOverrides(emptyMap())
        temporaryMutedDomains.clear()
        permanentMutedDomains.clear()
        store.saveMutedDomains(emptyMap())
        temporaryStatusBarScrollDisabledDomains.clear()
        permanentStatusBarScrollDisabledDomains.clear()
        store.saveStatusBarScrollDisabledDomains(emptyMap())
        temporaryDesktopViewDomains.clear()
        permanentDesktopViewDomains.clear()
        store.saveDesktopViewDomains(emptyMap())
        temporaryAlwaysBlockPopupDomains.clear()
        permanentAlwaysBlockPopupDomains.clear()
        store.saveAlwaysBlockPopupDomains(emptyMap())
        thirdPartyCookieNotices.clearAll()
        siteExceptionRevision++

        clearIncognitoProfile()
        tabs.indices.forEach { index ->
            tabs[index] = tabs[index].copy(blockedCount = 0, canGoBack = false, canGoForward = false)
        }
        historyMutationExecutor.execute {
            val mutation = historyRepository.clear()
            mainHandler.post {
                if (!destroyed) {
                    if (mutation.committed) {
                        historyRevision++
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.toast_browsing_data_cleared),
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.history_clear_failed),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    browsingDataClearPending = false
                    engineViewRevision++
                }
            }
        }
        snoozedTabs.clear()
        snoozedTabStore.save(emptyList())
        snoozeScheduler.schedule(emptyList())
        previewEpoch++
        invalidateRestorationPreview()
        previews.clear()
        previewRepository.clear()
        faviconEpoch++
        faviconGenerations.clear()
        faviconFetchAttempts.values.forEach { it.cancelled.set(true) }
        faviconFetchAttempts.clear()
        favicons.clear()
        faviconRepository.clear()
        candyTrailEpoch++
        candyTrailGenerations.clear()
        candyTrailHistoryBindings.clear()
        pendingCandyTrailTargets.clear()
        pendingCandyTrailRestoreIds.clear()
        candyTrailRedactionsDuringRestore.clear()
        isCandyTrailRestoreInProgress = false
        suppressedCandyTrailTabIds += tabs.map(BrowserTab::id)
        candyTrails.clear()
        candyTrailRepository.clear()
        geckoSessionStateStore.clear()
        webViewStateRepository.clear()
    }

    fun onPause() {
        customWorkflowRuntime.cancel()
        inlineTranslation.dismiss()
        webAnnotations.suspend()
        formDrafts.detach()
        stopInlineVideoGestureHaptic()
        cancelAddressBarAutoDockProbe()
        pendingAutoParkedAddressBarProbe?.let(mainHandler::removeCallbacks)
        pendingAutoParkedAddressBarProbe = null
        contentActions.dismiss()
        if (externalLinkPreviewState == null) {
            captureVisiblePreview(selectedTabId, acceptAfterDeparture = true)
        }
        isActivityResumed = false
        geckoMediaPresentation
            ?.takeIf { presentation ->
                tabs.firstOrNull { it.id == presentation.tabId }?.isIncognito == true
            }
            ?.let { clearGeckoMediaPresentation() }
        touchTab(selectedTabId, System.currentTimeMillis())
        browserEngineSessions.forEach(::persistBrowserEngineSessionState)
        // Gecko active state represents visibility, while System WebView maps this call to
        // WebView.onPause(). A paused Activity can remain visible behind Android Sharesheet.
        if (!usesGeckoEngine) {
            if (
                geckoMediaPresentation == null &&
                !pictureInPictureTransitionPending &&
                !isInPictureInPicture
            ) {
                browserEngineSessions[selectedTabId]?.setActive(false)
            }
            externalLinkPreviewRuntime?.geckoBinding?.session?.setActive(false)
        }
        persist()
    }

    fun prepareForAppDataTransfer(onReady: (Boolean) -> Unit) {
        customWorkflowRuntime.cancel()
        CustomWorkflowRepository.get(activity).awaitIdle {
            ReaderLibraryRepository.get(activity).awaitIdle {
                externalLinkPreviewRuntime?.geckoBinding?.session?.setActive(false)
                browserEngineSessions.forEach(::persistBrowserEngineSessionState)
                persist()
                val persistentWritersReady = listOf(
                    previewRepository.flush(),
                    faviconRepository.flush(),
                    candyTrailRepository.flush(),
                    candyRuleRepository.flush(),
                    userScriptRepository.flush(),
                    store.flush(),
                    permissionStore.flush(),
                    webViewStateRepository.flush(),
                ).all { ready -> ready }
                if (!persistentWritersReady) resumeEngineSessionsAfterTransferPreparationFailure()
                onReady(persistentWritersReady)
            }
        }
    }

    private fun resumeEngineSessionsAfterTransferPreparationFailure() {
        if (externalLinkPreviewState == null) {

            if (isActivityResumed) browserEngineSessions[selectedTabId]?.setActive(true)
        }
        externalLinkPreviewRuntime?.geckoBinding
            ?.takeIf { binding -> isActivityResumed && binding.view.isAttachedToWindow }
            ?.session
            ?.setActive(true)
    }

    fun onResume() {
        refreshCapsuleWindowFilterRules()
        refreshWindowInsets()
        // The process-wide runtime can retain a night mode from before the app was stopped.
        browserEngineSessionFactory.onConfigurationChanged(activity.resources.configuration)
        applyWebContentAppearance(appearanceSettings)
        if (store.loadPendingTabClearOnTaskRemoval()) {
            store.savePendingTabClearOnTaskRemoval(pending = false)
        }
        reloadHistory()
        historyRepository.latestDocument(activeProfileId, selectedTab.url)?.let { entry -> indexConstellationPage(selectedTabId, entry.url, entry.lastVisitedAt) }
        applyCandyTrailRedactions(store.loadPendingCandyTrailRedactions())
        candyTrailRepository.processPendingRedactions()
        isActivityResumed = true
        refreshWebAnnotationBinding()
        refreshFormDraftBinding()
        if (!isInPictureInPicture && !pictureInPictureTransitionPending) {
            cancelPictureInPictureTransition()
        }
        isDefaultBrowser = DefaultBrowserRole.isHeld(activity)
        refreshExternalDownloadManagers()
        val nowMillis = System.currentTimeMillis()
        restoreDueSnoozedTabs(nowMillis)
        pruneStaleTabs(nowMillis, persistChanges = false)
        touchTab(selectedTabId, nowMillis)
        persist()
        if (!isActiveProfileLocked) {
            if (externalLinkPreviewState == null) {
                browserEngineSessions[selectedTabId]?.setActive(true)
            }
            externalLinkPreviewRuntime?.geckoBinding
                ?.takeIf { binding -> binding.view.isAttachedToWindow }
                ?.session
                ?.setActive(true)
            retryExternalNavigationRollbackAfterResume()
        }
        if (isActiveProfileLocked) retryActiveProfileAuthentication()
        scheduleSelectedAddressBarAutoDockProbe()
        scheduleAutoParkedAddressBarProbe(350L)
    }

    fun onStart() {
        retainedAutofillView?.let { view ->
            geckoViewBindings.entries.firstOrNull { (container, binding) ->
                binding.view === view && binding.tabId == selectedTabId &&
                    view.parent == null && container.isAttachedToWindow
            }?.key?.addView(view)
        }
        clearAutofillViewRetention()
        cancelBackgroundMemoryTrim()
        restoreTrimmedUiResources()
        browserEngineSessionFactory.onConfigurationChanged(activity.resources.configuration)
        applyWebContentAppearance(appearanceSettings)
        isActivityStarted = true
        if (isGeckoViewBindingStopped) {
            isGeckoViewBindingStopped = false
            engineViewRevision++
        }
        if (usesGeckoEngine && !isActiveProfileLocked) {
            if (externalLinkPreviewState == null) {
                browserEngineSessions[selectedTabId]?.setActive(true)
            }
            externalLinkPreviewRuntime?.geckoBinding
                ?.takeIf { binding -> binding.view.isAttachedToWindow }
                ?.session
                ?.setActive(true)
        }
        if (capsuleWindowId == null) {
            syncRepository.startRealtime()
            mainHandler.removeCallbacks(syncRefreshRunnable)
            mainHandler.post(syncRefreshRunnable)
        }
    }

    fun onStop(
        isInPictureInPictureMode: Boolean = false,
        protectedTabIds: Set<String> = emptySet(),
    ) {
        dismissExternalAppPrompt()
        dismissClosedTabUndo()
        val wasActivityStarted = isActivityStarted
        val shouldCloseTabsWhenHidden = wasActivityStarted && !activity.isChangingConfigurations &&
            !capsuleWindowSessionInvalidated
        if (
            shouldCloseTabsWhenHidden &&
            inactiveTabLifetime == InactiveTabLifetime.WhenAppCloses
        ) {
            store.savePendingTabClearOnTaskRemoval(pending = true)
        }
        isActivityStarted = false
        syncRepository.stopRealtime()
        mainHandler.removeCallbacks(syncRefreshRunnable)
        val keepsPictureInPictureMedia = isInPictureInPictureMode ||
            isInPictureInPicture ||
            pictureInPictureTransitionPending
        val keepsBackgroundMedia = media3Publication(
            traceSource = "BrowserController.onStop",
        )?.snapshot?.isPlaying == true
        lastActiveTabProtectedOnStop = lastActiveTabTimeoutMinutes > 0 && (
            selectedTabId in protectedTabIds || keepsPictureInPictureMedia || keepsBackgroundMedia ||
                isLastActiveTabRetentionProtected()
            )
        if (usesGeckoEngine && !keepsPictureInPictureMedia) {
            if (wasActivityStarted) retainSelectedAutofillView()
            // Visibility is independent of audio; inactive Gecko sessions keep media playing.
            browserEngineSessions[selectedTabId]?.setActive(false)
            releaseHiddenGeckoViewBindings()
        }
        externalLinkPreviewRuntime?.geckoBinding?.session?.setActive(false)
        if (!keepsPictureInPictureMedia && !keepsBackgroundMedia) {
            stopPictureInPictureMedia()
        } else if (keepsPictureInPictureMedia && !isInPictureInPictureMode && !isInPictureInPicture) {
            val transitionGeneration = pictureInPictureTransitionGeneration
            mainHandler.postDelayed(
                {
                    if (
                        pictureInPictureTransitionGeneration == transitionGeneration &&
                        !isActivityStarted &&
                        !isInPictureInPicture &&
                        !activity.isInPictureInPictureMode &&
                        !destroyed
                    ) {
                        stopPictureInPictureMedia()
                        if (shouldCloseTabsWhenHidden) {
                            closeTabsOnBackground(protectedTabIds = protectedTabIds)
                        }
                    }
                },
                PICTURE_IN_PICTURE_TRANSITION_TIMEOUT_MILLIS,
            )
        }
        if (
            shouldCloseTabsWhenHidden &&
            !keepsPictureInPictureMedia &&
            !keepsBackgroundMedia
        ) {
            closeTabsOnBackground(protectedTabIds = protectedTabIds)
        }
        if (pendingPermissionAccess?.awaitingRuntime != true) cancelPendingPermissionAccess()
        pendingGeckoAndroidPermissionRequest?.request?.response?.complete(false)
        pendingGeckoAndroidPermissionRequest = null
        cancelPendingHttpAuthChallenge()
        cancelPendingWebPrompt()
        activePermissions.clear()
        permissionRevision++
        browserEngineSessions.forEach(::persistBrowserEngineSessionState)
    }

    fun onTaskRemoved(protectedTabIds: Set<String> = emptySet()) {
        if (capsuleWindowSessionInvalidated) return
        closeTabsOnTaskRemoval(protectedTabIds = protectedTabIds)
        store.savePendingTabClearOnTaskRemoval(pending = false)
        store.flush()
    }

    fun reconcilePendingTaskRemoval(isRestoredTask: Boolean) {
        if (!store.loadPendingTabClearOnTaskRemoval()) return
        if (!isRestoredTask && inactiveTabLifetime == InactiveTabLifetime.WhenAppCloses) {
            closeTabsOnTaskRemoval()
        }
        store.savePendingTabClearOnTaskRemoval(pending = false)
        store.flush()
    }

    fun onAppBackgrounded(nowElapsedRealtime: Long = SystemClock.elapsedRealtime()) {
        if (destroyed) return
        if (!isAppInBackground) {
            lastActiveTabBackground = if (
                lastActiveTabTimeoutMinutes > 0 && !lastActiveTabProtectedOnStop &&
                !isLastActiveTabRetentionProtected()
            ) {
                TabRetentionRules.BackgroundSelection(selectedTabId, activeProfileId, nowElapsedRealtime)
            } else null
            isAppInBackground = true
            backgroundMemoryGeneration++
            cancelPendingMemorySessionChecks()
            mainHandler.removeCallbacks(foregroundMemoryTrim)
            foregroundMemoryTrimScheduled = false
        }
        recordSessionDiagnostic(BrowserSessionDiagnostics.Event.Backgrounded, selectedTabId)
        if (usesGeckoEngine) {
            browserEngineSessions.forEach { (tabId, session) ->
                if (
                    tabId != pictureInPictureOwnerTabId ||
                    (!isInPictureInPicture && !pictureInPictureTransitionPending)
                ) session.setActive(false)
            }
            if (!isInPictureInPicture && !pictureInPictureTransitionPending) {
                releaseHiddenGeckoViewBindings()
            }
        }
        profileLockGeneration++
        ProfileProtectionSession.markBackgrounded(nowElapsedRealtime)
        lockProtectedProfiles { protection ->
            protection.lockTrigger == ProfileLockTrigger.AppBackgrounded
        }
        if (!backgroundSessionBudgetApplied) trimBackgroundMemory()
    }

    fun onAppForegrounded(nowElapsedRealtime: Long = SystemClock.elapsedRealtime()) {
        cancelBackgroundMemoryTrim()
        recordSessionDiagnostic(BrowserSessionDiagnostics.Event.Foregrounded, selectedTabId)
        restoreTrimmedUiResources()
        isProfileProtectionSupported = profileProtectionSupported()
        lockProfilesAfterBackground(nowElapsedRealtime)
        val background = lastActiveTabBackground
        lastActiveTabBackground = null
        lastActiveTabProtectedOnStop = false
        val ids = if (background == null) emptySet() else TabRetentionRules.lastActiveTabToClose(
            background = background,
            selected = selectedTab,
            timeoutMinutes = lastActiveTabTimeoutMinutes,
            nowElapsedRealtime = nowElapsedRealtime,
            isProtected = isLastActiveTabRetentionProtected(),
        )
        if (ids.isNotEmpty()) {
            val nowMillis = System.currentTimeMillis()
            removeTabs(
                tabIds = staleTabIds(nowMillis) + ids,
                nowMillis = nowMillis,
                persistChanges = true,
            )
        }
        if (isActivityResumed && isActiveProfileLocked) retryActiveProfileAuthentication()
    }

    private fun isLastActiveTabRetentionProtected(): Boolean =
        capsuleWindowId != null || activeCapsuleTabId != null || externalLinkPreviewState != null ||
            isActiveProfileLocked || profiles.any { it.id == activeProfileId && it.protection != null } ||
            isSyncedProfile(activeProfileId) || isSessionEphemeralTab(selectedTabId) ||
            isInPictureInPicture || pictureInPictureTransitionPending || retainedAutofillView != null ||
            selectedTabId in protectedResidentTabIds(includeSelected = false, includePreviews = false)

    private fun retainSelectedAutofillView() {
        if (selectedTab.isIncognito || isActiveProfileLocked || externalLinkPreviewState != null) return
        val (container, binding) = geckoViewBindings.entries.firstOrNull { (container, binding) ->
            val view = binding.view as? CandyGeckoView ?: return@firstOrNull false
            binding.tabId == selectedTabId && view.parent === container &&
                view.isAttachedToWindow && view.hasNativeLoginAutofill()
        } ?: return
        val view = binding.view as CandyGeckoView
        retainedAutofillView = view
        // Release the backing surface while keeping the Android View/Autofill IDs.
        container.removeView(view)
        mainHandler.postDelayed(autofillRetentionTimeout, NATIVE_AUTOFILL_VIEW_RETENTION_MILLIS)
    }

    private fun clearAutofillViewRetention() {
        mainHandler.removeCallbacks(autofillRetentionTimeout)
        retainedAutofillView?.clearNativeLoginAutofill()
        retainedAutofillView = null
    }

    private fun releaseHiddenGeckoViewBindings() {
        // Block AndroidView.update from synchronously recreating a renderer during release.
        isGeckoViewBindingStopped = true
        pendingGeckoViewAttachRetries.clear()
        geckoViewBindings.entries
            .filter { (_, binding) ->
                binding.view !== geckoMediaPresentation?.view && binding.view !== retainedAutofillView
            }
            .map { (container, _) -> container }
            .forEach(::detachBrowserEngineView)
        engineViewRevision++
    }

    fun onTrimMemory(level: Int) {
        if (destroyed) return
        val action = BrowserBackgroundMemoryRules.trimAction(
            level = level,
            isProcessInForeground = isActivityStarted || isInPictureInPicture || pictureInPictureTransitionPending,
        )
        when (action) {
            BrowserBackgroundMemoryTrimAction.None -> Unit
            BrowserBackgroundMemoryTrimAction.UiResources -> trimUiResources()
            BrowserBackgroundMemoryTrimAction.UiResourcesAndSessions -> {
                if (
                    retainedAutofillView != null &&
                    !isActivityStarted &&
                    BrowserBackgroundMemoryRules.shouldReleaseNativeAutofillView(level)
                ) {
                    clearAutofillViewRetention()
                    releaseHiddenGeckoViewBindings()
                }
                trimUiResources()
                if (isAppInBackground) trimBackgroundMemory()
            }
        }
    }

    private fun cancelBackgroundMemoryTrim() {
        isAppInBackground = false
        backgroundMemoryGeneration++
        backgroundSessionBudgetApplied = false
        cancelPendingMemorySessionChecks()
        scheduleForegroundMemoryTrim()
    }

    private fun refreshMemorySettings() {
        backgroundMemoryGeneration++
        cancelPendingMemorySessionChecks()
        if (isAppInBackground) {
            trimBackgroundMemory()
        } else {
            trimIdleResidentSessions()
            scheduleForegroundMemoryTrim()
        }
    }

    private fun scheduleForegroundMemoryTrim() {
        if (
            foregroundMemoryTrimScheduled || destroyed || isAppInBackground ||
            browserEngineSessions.size <= 1
        ) return
        foregroundMemoryTrimScheduled = true
        mainHandler.postDelayed(foregroundMemoryTrim, BrowserForegroundMemoryRules.SWEEP_INTERVAL_MILLIS)
    }

    @VisibleForTesting
    internal fun trimBackgroundMemoryForTesting() = trimBackgroundMemory()

    private fun trimBackgroundMemory() {
        if (destroyed || !isAppInBackground) return
        if (!uiMemoryTrimmed && !isInPictureInPicture && !pictureInPictureTransitionPending) trimUiResources()
        if (!backgroundSessionBudgetApplied) AppLogging.record(AppLogEvent.BackgroundMemoryBudgetApplied)
        backgroundSessionBudgetApplied = true
        trimBackgroundResidentSessions()
    }

    private fun trimUiResources() {
        if (destroyed) return
        uiMemoryTrimmed = true
        previewEpoch++
        invalidateRestorationPreview()
        faviconEpoch++
        pendingGeckoPreviewCaptures.keys.toList().forEach(::cancelPendingGeckoPreviewCapture)
        val retainedTabIds = tabs.filter(BrowserTab::isIncognito).mapTo(hashSetOf(), BrowserTab::id)
        previews.keys.filterNot(retainedTabIds::contains).forEach(previews::remove)
        favicons.keys.filterNot(retainedTabIds::contains).forEach(favicons::remove)
        faviconFetchAttempts.values.forEach { it.cancelled.set(true) }
        faviconFetchAttempts.clear()
        favoriteFaviconLoadGeneration++
        favoriteFolderIconLoadGeneration++
        favoriteFavicons.clear()
        favoriteFolderIcons.clear()
        profileWallpaperLoadGeneration++
        profileTabSwitcherWallpaperLoadGeneration++
        activeProfileWallpaperBitmap = null
        activeProfileTabSwitcherWallpaperBitmap = null
        browserEngineSessions.values.forEach(AndroidBrowserEngineSessionPort::trimUiMemory)
        externalLinkPreviewRuntime?.geckoBinding?.session?.trimUiMemory()
        geckoLinkPeekBindings.values.forEach { binding -> binding.session.trimUiMemory() }
        val wallpaperCallbacks = pendingTabSwitcherWallpaperCallbacks.values.toList()
        pendingTabSwitcherWallpaperCallbacks.clear()
        wallpaperCallbacks.forEach { callback -> callback() }
    }

    private fun restoreTrimmedUiResources() {
        if (!uiMemoryTrimmed || destroyed) return
        uiMemoryTrimmed = false
        restorePersistedPreviews()
        restorePersistedFavicons()
        refreshFavoriteFavicons()
        refreshFavoriteFolderIcons()
        refreshActiveProfileWallpaper()
        if (isProfileTabSwitcherWallpaperRequested) loadActiveProfileTabSwitcherWallpaper()
    }

    private fun backgroundSessionEvictionOrder(): List<String> = BrowserBackgroundMemoryRules.evictionOrder(
        residentTabIds = browserEngineSessions.keys,
        accessOrder = residentSessionAccessOrder,
        selectedTabId = selectedTabId,
        protectedTabIds = protectedResidentTabIds() + tabs.filter(BrowserTab::isIncognito).map(BrowserTab::id),
        isProcessInForeground = !isAppInBackground,
        warmTabCount = developerSettings.browserMemorySettings.backgroundWarmTabCount,
    )

    private fun trimBackgroundResidentSessions() {
        if (destroyed || !isAppInBackground) return
        trimMemoryResidentSessions(isBackground = true)
    }

    private fun idleSessionEvictionOrder(nowElapsedRealtime: Long): List<String> =
        BrowserForegroundMemoryRules.evictionOrder(
            residentTabIds = browserEngineSessions.keys,
            lastAccessElapsedRealtime = residentSessionLastAccessElapsedRealtime,
            protectedTabIds = protectedResidentTabIds() + tabs.filter(BrowserTab::isIncognito).map(BrowserTab::id),
            nowElapsedRealtime = nowElapsedRealtime,
            idleTimeoutMillis = developerSettings.browserMemorySettings.foregroundTabIdleTimeoutMinutes * 60_000L,
        )

    @VisibleForTesting
    internal fun trimIdleResidentSessionsForTesting(nowElapsedRealtime: Long) =
        trimIdleResidentSessions(nowElapsedRealtime)

    private fun trimIdleResidentSessions(nowElapsedRealtime: Long = SystemClock.elapsedRealtime()) {
        if (destroyed || isAppInBackground) return
        trimMemoryResidentSessions(isBackground = false, nowElapsedRealtime = nowElapsedRealtime)
    }

    private fun trimMemoryResidentSessions(
        isBackground: Boolean,
        nowElapsedRealtime: Long = SystemClock.elapsedRealtime(),
    ) {
        val evictionOrder = if (isBackground) {
            backgroundSessionEvictionOrder()
        } else {
            idleSessionEvictionOrder(nowElapsedRealtime)
        }
        evictionOrder.forEach { tabId ->
            val session = browserEngineSessions[tabId] ?: return@forEach
            if (tabId in pendingMemorySessionChecks) return@forEach
            val check = PendingMemorySessionCheck(
                tabId = tabId,
                session = session,
                generation = backgroundMemoryGeneration,
                navigationGeneration = navigationGenerations[tabId],
                documentGeneration = browserEngineDocumentGenerations[tabId],
                lastAccess = residentSessionLastAccessElapsedRealtime[tabId],
                accessSequence = residentSessionAccessOrder[tabId],
                isBackground = isBackground,
                nowElapsedRealtime = nowElapsedRealtime,
            )
            pendingMemorySessionChecks[tabId] = check
            startMemorySessionCheck(check)
        }
    }

    private fun isMemorySessionCheckCurrent(check: PendingMemorySessionCheck): Boolean {
        if (
            destroyed || check.generation != backgroundMemoryGeneration ||
            pendingMemorySessionChecks[check.tabId] !== check ||
            isAppInBackground != check.isBackground ||
            browserEngineSessions[check.tabId] !== check.session ||
            navigationGenerations[check.tabId] != check.navigationGeneration ||
            browserEngineDocumentGenerations[check.tabId] != check.documentGeneration ||
            residentSessionLastAccessElapsedRealtime[check.tabId] != check.lastAccess ||
            residentSessionAccessOrder[check.tabId] != check.accessSequence
        ) return false
        val evictionOrder = if (check.isBackground) {
            backgroundSessionEvictionOrder()
        } else {
            idleSessionEvictionOrder(check.nowElapsedRealtime)
        }
        return check.tabId in evictionOrder
    }

    private fun startMemorySessionCheck(check: PendingMemorySessionCheck) {
        if (!isMemorySessionCheckCurrent(check)) {
            if (pendingMemorySessionChecks[check.tabId] === check) cancelPendingMemorySessionCheck(check.tabId)
            return
        }
        check.retry = null
        val timeout = Runnable { completeMemorySessionCheck(check, containsData = null) }
        check.timeout = timeout
        mainHandler.postDelayed(timeout, BrowserBackgroundMemoryRules.INPUT_CHECK_TIMEOUT_MILLIS)
        val onResult: (Boolean?) -> Unit = { containsData ->
            mainHandler.post { completeMemorySessionCheck(check, containsData) }
        }
        if (check.isBackground) check.session.containsUserInput(onResult)
        else check.session.containsFormData(onResult)
    }

    private fun completeMemorySessionCheck(check: PendingMemorySessionCheck, containsData: Boolean?) {
        // Identity belongs to this attempt, not merely this session: late replies must not consume retries.
        if (pendingMemorySessionChecks[check.tabId] !== check) return
        val isCurrent = isMemorySessionCheckCurrent(check)
        cancelPendingMemorySessionCheck(check.tabId)
        if (!isCurrent) return
        if (containsData == false) {
            recordSessionDiagnostic(
                if (check.isBackground) BrowserSessionDiagnostics.Event.BackgroundEviction
                else BrowserSessionDiagnostics.Event.IdleEviction,
                check.tabId,
            )
            evictResidentSession(check.tabId)
            engineViewRevision++
            if (check.isBackground) AppLogging.record(AppLogEvent.BackgroundMemorySessionUnloaded)
            return
        }
        if (!check.isBackground) return
        if (containsData == true) {
            AppLogging.record(AppLogEvent.BackgroundMemoryInputProtected)
            return
        }
        if (!BrowserBackgroundMemoryRules.shouldRetryInputCheck(check.attempt)) {
            AppLogging.record(AppLogEvent.BackgroundMemoryInputUnknown)
            return
        }
        val retryCheck = check.copy(attempt = check.attempt + 1)
        val retry = Runnable { startMemorySessionCheck(retryCheck) }
        retryCheck.retry = retry
        pendingMemorySessionChecks[check.tabId] = retryCheck
        mainHandler.postDelayed(retry, BrowserBackgroundMemoryRules.INPUT_CHECK_RETRY_MILLIS)
    }

    private fun cancelPendingMemorySessionCheck(tabId: String) {
        val check = pendingMemorySessionChecks.remove(tabId) ?: return
        check.timeout?.let(mainHandler::removeCallbacks)
        check.retry?.let(mainHandler::removeCallbacks)
    }

    private fun cancelPendingMemorySessionChecks() {
        pendingMemorySessionChecks.keys.toList().forEach(::cancelPendingMemorySessionCheck)
    }

    private fun stopPictureInPictureMedia() {
        cancelPendingMediaLayoutRestoration()
        val ownerSession = activeMediaCommandSession()
        ownerSession?.setPictureInPicturePlaybackExpected(false)
        notifyGeckoPictureInPictureModeChanged(false)
        pictureInPictureTransitionGeneration++
        pictureInPicturePlaybackRetryGeneration++
        pictureInPictureTransitionPending = false
        pictureInPictureOwnerTabId = null
        pictureInPicturePlaybackExpected = false
        isInPictureInPicture = false
        ownerSession?.executeMediaCommand(GeckoMediaCommand.Pause)
        if (!isActivityResumed) ownerSession?.setActive(false)
        clearGeckoMediaPresentation()
        // A failed PiP entry kept the view protected at onStop. Once that protection ends,
        // release the stopped Activity's selected binding as well as other ordinary views.
        if (usesGeckoEngine && !isActivityStarted && !activity.isInPictureInPictureMode) {
            releaseHiddenGeckoViewBindings()
        }
    }

    fun destroy(lockClosedProfiles: Boolean = false) {
        historyRepository.removeRetentionListener(historyRetentionListener)
        clearAutofillViewRetention()
        customWorkflowRuntime.close()
        inlineTranslation.close()
        webAnnotations.close()
        formDrafts.close()
        deviceSearchNavigator.close()
        incomingLinkRouter.close()
        cancelBackgroundMemoryTrim()
        mainHandler.removeCallbacks(foregroundMemoryTrim)
        foregroundMemoryTrimScheduled = false
        stopInlineVideoGestureHaptic()
        cancelPendingMediaLayoutRestoration()
        if (lockClosedProfiles) {
            lockProtectedProfiles { protection ->
                protection.lockTrigger == ProfileLockTrigger.AppClosed
            }
        }
        cancelAddressBarAutoDockProbe()
        val downloadChoices = listOfNotNull(pendingDownloadChoice) + queuedDownloadChoices.toList()
        pendingDownloadChoice = null
        queuedDownloadChoices.clear()
        downloadChoices.forEach { choice -> choice.releaseResponse?.invoke() }
        dismissClosedTabUndo()
        connectivityMonitor.close()
        if (capsuleWindowId == null && !BuildConfig.SYSTEM_WEBVIEW_ONLY && usesGeckoEngine) {
            // The runtime is process-scoped; do not let it retain this Activity via the listener.
            browserEngineSessionFactory.setExtensionChromeHost(null)
            releaseFirefoxExtensionPopupView()
        }
        if (capsuleWindowId == null) {
            browserEngineSessionFactory.setToppingHostStateListener {}
            browserEngineSessionFactory.setToppingInteractionDelegate(
                GeckoToppingInteractionDelegate.None,
            )
        }
        SnoozeRuntimeRegistry.unregister(snoozeRestoreCallback)
        PrivateTabsRuntimeRegistry.unregister(closeAllPrivateTabsCallback)
        mainHandler.removeCallbacks(syncRefreshRunnable)
        pendingSyncNavigationRunnables.values.forEach(mainHandler::removeCallbacks)
        pendingSyncNavigationRunnables.clear()
        pendingSyncReopenMutationIds.clear()
        remoteSyncNavigationUrls.clear()
        supersededRemoteSyncNavigationUrls.clear()
        syncObservation?.close()
        syncObservation = null
        syncRepository.close()
        mainHandler.removeCallbacks(publishMozillaTabsRunnable)
        mozillaSyncObservation?.close()
        mozillaAuthWebChannel?.close()
        mozillaAuthWebChannel = null
        if (mozillaAuthTabId != null) mozillaSyncRepository.authenticationCancelled()
        mozillaSyncScope.cancel()
        closeFindInPage()
        releaseExternalLinkPreviewRuntime(resumeSelectedTab = false)
        clearGeckoMediaPresentation()
        destroyed = true
        notifyGeckoPictureInPictureModeChanged(false)
        pictureInPicturePlaybackRetryGeneration++
        pictureInPictureTransitionPending = false
        pictureInPictureOwnerTabId = null
        pictureInPicturePlaybackExpected = false
        isInPictureInPicture = false

        pendingGeckoPreviewCaptures.values.forEach { request ->
            request.timeout?.let(mainHandler::removeCallbacks)
            request.capture?.cancel()
        }
        pendingGeckoPreviewCaptures.clear()
        transientPopupTabIds.toList().forEach(::discardTransientPopup)
        pendingPopupTimeouts.values.forEach(mainHandler::removeCallbacks)
        pendingPopupTimeouts.clear()
        pendingPopupNavigations.clear()
        pendingPopunderNavigations.clear()
        transientPopupTabIds.clear()
        nativePopupSessions.clear()
        linkedNativePopupOpeners.clear()
        blockedPopupOffer = null
        federatedLoginOffer = null
        federatedLoginOfferKeys.clear()
        captchaCompatibilityOffer = null
        captchaCompatibilityOfferKeys.clear()
        pageTranslationRecoveryOffer = null
        pageTranslationAttempts.clear()
        cancelPendingPermissionAccess()
        pendingGeckoAndroidPermissionRequest?.request?.response?.complete(false)
        pendingGeckoAndroidPermissionRequest = null
        cancelPendingHttpAuthChallenge()
        cancelPendingWebPrompt()
        cancelPendingFileChooser()
        fileChooserValidationExecutor.shutdownNow()
        downloadDuplicateLookupExecutor.shutdownNow()
        externalAppLookupExecutor.shutdownNow()
        geckoFileUploadStager.releaseAll()
        profileWallpaperLoadGeneration++
        profileTabSwitcherWallpaperLoadGeneration++
        profileWallpaperExecutor.shutdownNow()
        pendingTabSwitcherWallpaperCallbacks.clear()
        historyMutationExecutor.shutdown()
        favoriteMutationExecutor.shutdown()
        favoriteFaviconLoadGeneration++
        mainHandler.removeCallbacks(recycleRetiredFavoriteFavicons)
        activePermissions.clear()
        permissionRepository.clearPrivateSession()
        mainHandler.removeCallbacks(blockerCountFlush)
        synchronized(privacyEventLock) {
            pendingBlockedCounts.clear()
            pendingPrivacyTabs.clear()
            blockerFlushScheduled.set(false)
            privacyXRayRepository.clear()
            protectionRequestContexts.clear()
        }
        temporarySiteExceptions.clear()
        temporarySitePrivacyOverrides.clear()
        temporaryMutedDomains.clear()
        temporaryStatusBarScrollDisabledDomains.clear()
        temporaryDesktopViewDomains.clear()
        temporaryAlwaysBlockPopupDomains.clear()
        savePersistentFilterRules()
        persist()
        federatedLoginPopupTabIds.clear()
        federatedLoginCompatibilityTabIds.clear()
        destroyLinkPeekPreviewSessions()
        if (tabs.any(BrowserTab::isIncognito)) {
            prepareIncognitoProfileForRemoval()
            webContentSafeAreaSession.clearPrivate()
        }
        geckoViewBindings.keys.toList().forEach(::detachBrowserEngineView)
        browserEngineSessions.keys.toList().forEach(::closeBrowserEngineSession)
        webViewStateRepository.flush()
        browserEngineSessionFactory.shutdown()
        GeckoLogging.setPrivateBrowsingActive(active = false, owner = appLogPrivacyOwner)
        AppLogging.setPrivateBrowsingActive(active = false, owner = appLogPrivacyOwner)
        residentSessionAccessOrder.clear()
        castMediaCandidate = null
        pendingConsentCssUrls.clear()
        navigationGenerations.clear()
        automaticNativeTopSafeAreaTabIds.clear()
        outgoingNativeTopSafeAreaTabIds.clear()
        webContentTopBarStates.clear()
        webContentStatusBarBackdrops.clear()
        firefoxExtensionOptionsTabs.clear()
        committedRecallPages.clear()
        pendingAutomaticExternalAppRequests.clear()
        val pendingPopupResponses = pendingNativePopupResponses.values.toList()
        pendingNativePopupResponses.clear()
        pendingNativePopupNavigations.clear()
        pendingPopupResponses.forEach { response -> response.complete(false) }
        externalNavigationGrants.clear()
        pendingInitialExternalNavigationGrants.clear()
        navigationSourceTabs.clear()
        externalAppNavigationRecoveries.clear()
        pendingExternalAppHandoff = null
        pendingExternalAppFeedback = null
        externalAppFeedback = null
        privateExternalAppSiteExceptions = emptyList()
        browserOnlyExternalAppSites.clear()
        pendingExternalAppPrompt = null
        externalAppPrompt = null
        pendingExternalNavigationRollback = null

        pageUrls.clear()
        bottomBarCompactStates.clear()
        browserChromeScrollStates.clear()
        invalidateRestorationPreview()
        previews.clear()
        favicons.clear()
        recycleFavoriteFavicons(favoriteFavicons.values + retiredFavoriteFavicons)
        favoriteFavicons.clear()
        recycleFavoriteFavicons(favoriteFolderIcons.values)
        favoriteFolderIcons.clear()
        favoriteLibraryUndoSnapshots.clear()
        retiredFavoriteFavicons.clear()
        privacySnapshots.clear()
        faviconGenerations.clear()
        faviconFetchAttempts.values.forEach { it.cancelled.set(true) }
        faviconFetchAttempts.clear()
        candyTrailEpoch++
        candyTrailHistoryBindings.clear()
        pendingCandyTrailTargets.clear()
        pendingCandyTrailRestoreIds.clear()
        candyTrailRedactionsDuringRestore.clear()
        isCandyTrailRestoreInProgress = false
        suppressedCandyTrailTabIds.clear()
        candyTrails.clear()
        candyTrailGenerations.clear()
    }

    private fun browserEngineSessionFor(
        tabId: String,
        commandOnCreate: BrowserEngineCommand? = null,
    ): AndroidBrowserEngineSessionPort =
        browserEngineSessions.getOrPut(tabId) {
            val tab = tabs.first { candidate -> candidate.id == tabId }
            BrowserInputDiagnostics.engineCreated(tab.id, browserEngineKind.stableId)
            navigationGenerations.putIfAbsent(tab.id, 0)
            updateProtectionRequestContext(tab.id, tab.url)
            browserEngineSessionFactory.create(
                tabId = tab.id,
                profileId = tab.profileId,
                isolationEnabled = profileForId(tab.profileId)?.isolationEnabled == true,
                isPrivate = tab.isIncognito,
                contentKind = BrowserEngineContentKind.RegularTab,
                privacyPolicy = requireNotNull(geckoPrivacyPolicyFor(tab.id)),
                privacyEventSink = GeckoPrivacyEventSink { event ->
                    mainHandler.post { onGeckoPrivacyEvent(tab.id, event) }
                },
                trailHistoryEventSink = ::onGeckoTrailHistoryEvent,
                eventSink = ::onGeckoEngineEvent,
            ).also { session ->
                BrowserSessionDiagnostics.record(
                    event = BrowserSessionDiagnostics.Event.Created,
                    session = session,
                    selected = tab.id == selectedTabId,
                    inBackground = isAppInBackground,
                    residentCount = browserEngineSessions.size + 1,
                    privateBrowsing = tabs.any(BrowserTab::isIncognito),
                )
                configureBrowserEngineSession(tab, session)
                val replacesInitialAmpUrl = isAutoDeAmpEnabled &&
                    AutoDeAmpRules.publisherUrlFor(tab.url) != null
                // Gecko session snapshots can restore privileged about pages as about:blank.
                val reloadsInternalPage = usesGeckoEngine &&
                    GeckoInternalPageRules.normalizeUrl(tab.url) != null
                val restored = if (replacesInitialAmpUrl || reloadsInternalPage) {
                    false
                } else if (usesGeckoEngine) {
                    val restoreDecision = GeckoSessionStateSnapshotRules.restoreDecision(
                        snapshot = geckoSessionStateStore.load(tab.id),
                        tabId = tab.id,
                        profileId = tab.profileId,
                        isPrivate = tab.isIncognito || isSessionEphemeralTab(tab.id),
                    )
                    (restoreDecision as? GeckoSessionStateRestoreDecision.Restore)
                        ?.snapshot
                        ?.let { snapshot -> session.restoreSessionState(snapshot.encodedState, expectedUrl = tab.url) }
                        ?: false
                } else {
                    transientPlatformViewStates.remove(tab.id)?.let { state ->
                        session.restoreTransientPlatformViewState(state, tab.url)
                    } ?: if (
                        tab.url != BLANK_URL &&
                        !tab.isIncognito &&
                        !isSessionEphemeralTab(tab.id) &&
                        !isSyncedProfile(tab.profileId)
                    ) {
                        webViewStateRepository.load(tab.id)?.let { state ->
                            session.restorePlatformViewState(state, tab.url)
                        } ?: false
                    } else {
                        false
                    }
                }
                if (!restored && tab.url != BLANK_URL) {
                    if (usesGeckoEngine && !tab.isIncognito) {
                        geckoSessionStateStore.delete(tab.id)
                    } else if (!usesGeckoEngine) {
                        webViewStateRepository.delete(tab.id)
                    }
                }
                val extensionUrl = if (commandOnCreate == null && !restored) {
                    firefoxExtensionOptionsTabs[tab.id]?.let { chrome ->
                        GeckoExtensionChromeRules.normalizeOptionsPageUrl(
                            chrome.initialUrl,
                            tab.url,
                        )
                    }
                } else {
                    null
                }
                val initialCommand = commandOnCreate
                    ?: if (!restored && extensionUrl == null && tab.url != BLANK_URL) {
                        BrowserEngineCommands.load(tab.url)
                    } else {
                        null
                    }
                if (initialCommand != null || extensionUrl != null) {
                    val effectiveCommand = initialCommand?.let { command ->
                        autoDeAmpLoadCommand(tab.id, command)
                    }
                    val waitsForViewport = usesGeckoEngine &&
                        tab.id == selectedTabId &&
                        geckoViewBindings.values.none { binding -> binding.session === session }
                    if (waitsForViewport) {
                        setPendingInitialBrowserEngineNavigation(
                            tab.id,
                            PendingInitialBrowserEngineNavigation(
                                session = session,
                                command = effectiveCommand,
                                extensionUrl = extensionUrl,
                            ),
                        )
                    } else {
                        if (extensionUrl != null) {
                            session.loadExtensionUrl(extensionUrl)
                        } else {
                            effectiveCommand?.let(session::execute)
                        }
                    }
                }
            }
        }.also {
            markResidentSessionAccess(tabId)
            scheduleResidentSessionTrim()
        }

    private fun configureBrowserEngineSession(
        tab: BrowserTab,
        session: AndroidBrowserEngineSessionPort,
    ) {
        connectDocumentPresentedListener(tab.id, session)
        session.setSelectedTextActionListener { action, text ->
            val current = tabs.firstOrNull { it.id == tab.id }
            if (current != null && selectedTabId == tab.id && browserEngineSessions[tab.id] === session &&
                !current.isLoading && !destroyed && isActivityResumed && !isActiveProfileLocked &&
                !browsingDataClearPending && externalLinkPreviewState == null) {
                when (action) {
                    WebTextSelectionAction.Search -> createTab(
                        initialUrl = text,
                        isIncognito = current.isIncognito,
                        openerTabId = current.id,
                    )
                    WebTextSelectionAction.Share -> {
                        if (pageShare.launchText(text) == PageShareResult.Unsupported) {
                            Toast.makeText(activity, R.string.toast_no_matching_app, Toast.LENGTH_SHORT).show()
                        }
                    }
                    WebTextSelectionAction.Highlight -> {
                        if (current.isIncognito) {
                            Toast.makeText(activity, R.string.web_annotation_private, Toast.LENGTH_SHORT).show()
                        } else {
                            refreshWebAnnotationBinding()
                            webAnnotations.select(text, current.title)
                        }
                    }
                    WebTextSelectionAction.Translate ->
                        handleSelectedTextTranslation(tab.id, session, text)
                    WebTextSelectionAction.ReadAloud -> activity.startSelectedTextSpeech(text)
                }
            }
        }
        session.setSelectedPriority(tab.id == selectedTabId)
        session.setFaviconListener { pageUrl, bitmap ->
            mainHandler.post {
                onEngineFavicon(tab.id, session, pageUrl, bitmap)
            }
        }
        session.setVideoAutoplayBlocked(isVideoAutoplayBlocked)
        session.setHttpPasswordManagerSelectionEnabled(isHttpPasswordAutofillEnabled)
        session.setAudioMuted(isTabAudioMuted(tab, tab.url))
        session.setNativeVerticalScrollBarEnabled(!isScrollBarEnabled)
        connectBrowserEngineScrollListener(tab.id, session)
        session.setMediaStateListener(
            GeckoMediaSessionStateListener { state ->
                mainHandler.post { onGeckoMediaState(tab.id, session, state) }
            },
        )
        session.setInlineVideoOpenRequestListener(
            GeckoInlineVideoOpenRequestListener { request ->
                mainHandler.post {
                    onGeckoInlineVideoOpenRequest(
                        tabId = tab.id,
                        session = session,
                        request = request,
                    )
                }
            },
        )
        session.setInlineVideoGestureHapticListener(
            GeckoInlineVideoGestureHapticListener { haptic ->
                mainHandler.post {
                    onGeckoInlineVideoGestureHaptic(
                        tabId = tab.id,
                        session = session,
                        haptic = haptic,
                    )
                }
            },
        )
        session.setFullscreenStateListener(
            GeckoFullscreenStateListener { fullscreen ->
                mainHandler.post {
                    onGeckoFullscreenState(tab.id, session, fullscreen)
                }
            },
        )
        session.setContentTargetListener { target ->
            val navigationGeneration = navigationGenerations[tab.id]
            val touchCancellationGeneration = contentTouchCancellationGeneration
            mainHandler.post {
                onGeckoContentTarget(
                    tabId = tab.id,
                    session = session,
                    navigationGeneration = navigationGeneration,
                    touchCancellationGeneration = touchCancellationGeneration,
                    target = target,
                )
            }
        }
        session.setNavigationRequestListener { request ->
            onGeckoNavigationRequest(tab.id, session, request)
        }
        session.setNewSessionListener { request ->
            onGeckoNewSession(tab.id, session, request)
        }
        session.setCloseRequestListener {
            mainHandler.post { onGeckoCloseRequest(tab.id, session) }
        }
        session.setDownloadResponseListener { response ->
            onGeckoDownloadResponse(tab.id, session, response)
        }
        session.setFilePromptListener { request ->
            onGeckoFilePrompt(tab.id, session, request)
        }
        session.setAndroidPermissionRequestListener { request ->
            onGeckoAndroidPermissionRequest(tab.id, session, request)
        }
        session.setContentPermissionRequestListener { request ->
            onGeckoContentPermissionRequest(tab.id, session, request)
        }
        session.setNotificationPermissionDecisionProvider { origin ->
            permissionRepository.decision(
                PermissionSiteKey(tab.profileId, origin),
                SitePermission.Notifications,
                tab.isIncognito,
            )
        }
        session.setMediaPermissionRequestListener { request ->
            onGeckoMediaPermissionRequest(tab.id, session, request)
        }
        session.setAuthPromptListener { request ->
            onGeckoAuthPrompt(tab.id, session, request)
        }
        session.setWebPromptListener { request ->
            onGeckoWebPrompt(tab.id, session, request)
        }
        session.setActive(
            isActivityResumed &&
                externalLinkPreviewState == null &&
                tab.id == selectedTabId,
        )
    }

    private fun connectBrowserEngineScrollListener(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
    ) {
        browserChromeScrollStates.putIfAbsent(
            tabId,
            BrowserChromeScrollState(
                previousScrollYPx = session.scrollMetrics()?.offsetPx?.coerceAtLeast(0) ?: 0,
            ),
        )
        val scrollDispatchers = BrowserEngineScrollDispatchers(
            schedule = { delayMillis, dispatch ->
                mainHandler.postDelayed(dispatch, delayMillis)
            },
            scheduleFrame = { onFrame ->
                Choreographer.getInstance().postFrameCallback { frameTimeNanos ->
                    onFrame(frameTimeNanos)
                }
            },
            nowMillis = SystemClock::uptimeMillis,
            chromeDispatchModeSelection = browserChromeScrollDispatchModeSelection::get,
            dispatchChrome = { event ->
                val eventGeneration = event.navigationGeneration
                onBrowserEngineScroll(
                    tabId = tabId,
                    rendererIsCurrent = browserEngineSessions[tabId] === session &&
                        eventGeneration != null &&
                        eventGeneration == navigationGenerations.getOrDefault(tabId, 0),
                    event = event,
                )
            },
            dispatchScrollBar = { event ->
                val eventGeneration = event.navigationGeneration
                onBrowserEngineScrollBarRefresh(
                    tabId = tabId,
                    rendererIsCurrent = browserEngineSessions[tabId] === session &&
                        eventGeneration != null &&
                        eventGeneration == navigationGenerations.getOrDefault(tabId, 0),
                )
            },
        )
        session.setScrollListener { event ->
            if (
                !destroyed &&
                tabId == selectedTabId &&
                browserEngineSessions[tabId] === session
            ) {
                val currentEvent = event.copy(
                    navigationGeneration = navigationGenerations.getOrDefault(tabId, 0),
                )
                scrollDispatchers.onScrollChanged(
                    event = currentEvent,
                    scrollBarEnabled = isScrollBarEnabled,
                )
            }
        }
    }

    private fun publishBrowserChromeScrollDispatchMode(
        mode: BrowserChromeScrollDispatchMode,
    ) {
        browserChromeScrollDispatchModeSelection.updateAndGet { current ->
            if (current.mode == mode) {
                current
            } else {
                BrowserChromeScrollDispatchModeSelection(
                    mode = mode,
                    revision = current.revision + 1L,
                )
            }
        }
    }

    private fun onGeckoNavigationRequest(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        request: GeckoMainFrameNavigationRequest,
    ): GeckoNavigationRequestDecision {
        if (destroyed || browserEngineSessions[tabId] !== session) {
            return GeckoNavigationRequestDecision.Allow
        }
        val navigationRequestGeneration =
            browserEngineNavigationRequestGenerations.getOrDefault(tabId, 0L) + 1L
        browserEngineNavigationRequestGenerations[tabId] = navigationRequestGeneration
        if (request.hasUserGesture) pendingBrowserEngineLoadRequests.remove(tabId)
        val scheme = runCatching { Uri.parse(request.url).scheme }.getOrNull()?.lowercase()
        val safeHttpUrl = BrowserUriPolicy.normalizeHttpUrl(request.url)
        val pendingNativePopup = pendingNativePopupNavigations.remove(tabId)
        val isOriginalNativePopupRequest = pendingNativePopup != null &&
            pendingNativePopup.session === session &&
            pendingNativePopup.url == safeHttpUrl &&
            !request.isRedirect &&
            request.target == BrowserEngineNavigationTarget.Current
        if (isQuarantinedPopup(tabId)) return GeckoNavigationRequestDecision.Deny
        if (request.target == BrowserEngineNavigationTarget.Current && request.url != BLANK_URL) {
            linkedNativePopupOpeners[tabId]?.let { candidate ->
                when {
                    candidate.session !== session ||
                        safeHttpUrl == null ||
                        FederatedLoginRules.isProviderNavigation(safeHttpUrl) -> linkedNativePopupOpeners.remove(tabId)
                    safeHttpUrl == candidate.targetUrl -> Unit
                    request.isRedirect -> linkedNativePopupOpeners[tabId] = candidate.copy(targetUrl = safeHttpUrl)
                    else -> linkedNativePopupOpeners.remove(tabId)
                }
            }
        }
        val extensionChrome = firefoxExtensionOptionsTabs[tabId]
        val currentUrl = pageUrls[tabId] ?: tabs.firstOrNull { it.id == tabId }?.url
        val isCurrentExtensionPage = currentUrl?.let { extensionChrome?.owns(it) } == true
        if (scheme == "about" && request.url != BLANK_URL) {
            return if (usesGeckoEngine && GeckoInternalPageRules.canNavigate(
                    url = request.url,
                    currentUrl = currentUrl,
                    isDirectNavigation = request.isDirectNavigation,
                    isRedirect = request.isRedirect,
                    target = request.target,
                )
            ) {
                clearExternalNavigationAuthorization(tabId)
                GeckoNavigationRequestDecision.Allow
            } else {
                GeckoNavigationRequestDecision.Deny
            }
        }
        if (isCurrentExtensionPage && request.url == BLANK_URL &&
            request.target == BrowserEngineNavigationTarget.New
        ) return GeckoNavigationRequestDecision.Allow
        if (scheme == "moz-extension") {
            val trustedOrigin = extensionChrome?.initialUrl ?: currentUrl
            val isOwnExtensionUrl = GeckoExtensionChromeRules.normalizeOptionsPageUrl(
                trustedOrigin,
                request.url,
            ) != null
            // Gecko does not report a user gesture for links inside extension pages.
            return if (isOwnExtensionUrl &&
                (request.target != BrowserEngineNavigationTarget.New ||
                    request.hasUserGesture || isCurrentExtensionPage)
            ) {
                if (request.target == BrowserEngineNavigationTarget.Current) {
                    clearExternalNavigationAuthorization(tabId)
                }
                GeckoNavigationRequestDecision.Allow
            } else {
                GeckoNavigationRequestDecision.Deny
            }
        }
        // WebView learns the first popup URL from the child, which still has an empty
        // document. Compare its user-driven HTTP link with the opener for app handoff.
        val firstSystemPopupOpenerUrl = pendingPopupNavigations[tabId]?.takeIf {
            !usesGeckoEngine &&
                nativePopupSessions[tabId] === session &&
                safeHttpUrl != null &&
                request.hasUserGesture &&
                !request.isRedirect &&
                request.target == BrowserEngineNavigationTarget.Current
        }?.openerUrl
        if (handlePendingPopupNavigation(tabId, session, request.url).isBlocked) {
            return GeckoNavigationRequestDecision.Deny
        }
        if (handlePendingPopunderOpenerNavigation(tabId, session, request.url)) {
            return GeckoNavigationRequestDecision.Deny
        }
        if (AmoExtensionInstallRules.mightBePackageUrl(request.url) &&
            usesGeckoEngine && tabId == selectedTabId && !selectedTab.isIncognito &&
            capsuleWindowId == null && activeCapsuleId == null && externalLinkPreviewState == null
        ) {
            val packageUrl = AmoExtensionInstallRules.offerUrl(
                request = request,
                currentPageUrl = session.historyUrlAtOffset(0) ?: currentUrl,
            )
            if (packageUrl != null && onAmoExtensionInstallRequested(packageUrl)) {
                return GeckoNavigationRequestDecision.Deny
            }
        }
        if (GreasyForkInstall.isInstallUrl(request.url) && GreasyForkInstall.shouldOffer(
                request.url,
                BrowserUriPolicy.normalizeHttpUrl(session.historyUrlAtOffset(0)) ?: currentUrl,
                request.hasUserGesture,
            ) && !handledByUserscriptManager(tabId)
        ) {
            beginGreasyForkInstall(tabId, request.url)
            return GeckoNavigationRequestDecision.Deny
        }
        val publisherUrl = if (
            isAutoDeAmpEnabled && request.target == BrowserEngineNavigationTarget.Current
        ) {
            AutoDeAmpRules.publisherUrlFor(request.url)
        } else {
            null
        }
        if (publisherUrl != null) {
            val nowElapsedRealtime = SystemClock.elapsedRealtime()
            val replacementGuard = autoDeAmpReplacementGuards[tabId]
            if (
                !request.hasUserGesture &&
                replacementGuard?.publisherUrl == publisherUrl &&
                replacementGuard.expiresAtElapsedRealtime >= nowElapsedRealtime
            ) {
                return GeckoNavigationRequestDecision.Deny
            }
            rememberAutoDeAmpReplacement(tabId, publisherUrl, nowElapsedRealtime)
            mainHandler.post {
                if (
                    !destroyed &&
                    isAutoDeAmpEnabled &&
                    browserEngineNavigationRequestGenerations[tabId] == navigationRequestGeneration &&
                    browserEngineSessions[tabId] === session
                ) {
                    session.execute(BrowserEngineCommands.load(publisherUrl))
                }
            }
            return GeckoNavigationRequestDecision.Deny
        }
        val nowElapsedRealtime = SystemClock.elapsedRealtime()
        // The engine can report the target as started before asking whether to load it.
        val currentPageUrl = BrowserUriPolicy.normalizeHttpUrl(session.historyUrlAtOffset(0))
            ?: pageUrls[tabId]
            ?: tabs.firstOrNull { tab -> tab.id == tabId }?.url
        // Native POST popups can repeat the accepted request after its external grant expires.
        // Consume that exact first request without refreshing the bounded redirect grant.
        val isInitialGrantedNavigation = isOriginalNativePopupRequest || (
            safeHttpUrl != null &&
                !request.hasUserGesture &&
                !request.isRedirect &&
                request.target == BrowserEngineNavigationTarget.Current &&
                activatePendingInitialExternalNavigationGrant(tabId, safeHttpUrl, nowElapsedRealtime)
            )
        if (isOriginalNativePopupRequest || !isInitialGrantedNavigation) {
            pendingInitialExternalNavigationGrants.remove(tabId)
        }
        if (safeHttpUrl != null && !isInitialGrantedNavigation) {
            updateExternalNavigationGrant(
                tabId = tabId,
                url = safeHttpUrl,
                sourceUrl = currentPageUrl,
                isForMainFrame = true,
                hasGesture = request.hasUserGesture,
                isRedirect = request.isRedirect,
                nowElapsedRealtime = nowElapsedRealtime,
            )
        }
        val hasGrant = ExternalNavigationGrantRules.isActive(
            externalNavigationGrants[tabId],
            nowElapsedRealtime,
        )
        val handoffGrant = externalNavigationGrants[tabId]
        val sourceTab = tabs.firstOrNull { tab -> tab.id == tabId }
        val source = sourceTab?.let { tab ->
            ExternalAppHandoffSource.Tab(
                tabId = tab.id,
                profileId = tab.profileId,
                isPrivate = tab.isIncognito,
                session = session,
                target = request.target,
            )
        }
        // Identity popups need Gecko's native opener channel to return the login result.
        val preserveLoginPopup = FederatedLoginRules.shouldPreservePopupNavigation(
            url = request.url,
            target = request.target,
            hasUserGesture = request.hasUserGesture,
            isNativePopup = nativePopupSessions[tabId] === session,
        )
        if (
            !isInitialGrantedNavigation &&
            !preserveLoginPopup &&
            ExternalNavigationPolicy.shouldAttemptExternalLaunch(
                scheme = scheme,
                isForMainFrame = true,
                hasGesture = request.hasUserGesture,
                isRedirect = request.isRedirect,
                hasUserNavigationGrant = hasGrant,
                currentPageUrl = currentPageUrl,
                targetUrl = safeHttpUrl,
                initialSystemPopupOpenerUrl = firstSystemPopupOpenerUrl,
            )
        ) {
            val requestUri = Uri.parse(request.url)
            val webTargetUrl = externalApps.webTargetUrl(requestUri)
            val appNavigationHandling = source?.let {
                prepareExternalAppNavigation(
                    requestUrl = request.url,
                    safeHttpUrl = safeHttpUrl,
                    webTargetUrl = webTargetUrl,
                    source = it,
                    grant = handoffGrant,
                    isRedirect = request.isRedirect,
                )
            } ?: ExternalAppNavigationHandling.Unavailable
            if (appNavigationHandling == ExternalAppNavigationHandling.Prompted ||
                appNavigationHandling == ExternalAppNavigationHandling.OpenedInCandy
            ) {
                linkedNativePopupOpeners.remove(tabId)
                rememberExternalAppNavigationRecovery(tabId, session, request.url)
                return GeckoNavigationRequestDecision.Deny
            }
            if (appNavigationHandling == ExternalAppNavigationHandling.Automatic) {
                rememberExternalAppNavigationRecovery(tabId, session, request.url)
                val nativePopupResponse = request.nativePopupResponse?.takeIf {
                    safeHttpUrl != null && request.hasUserGesture &&
                        request.target == BrowserEngineNavigationTarget.New
                }
                postAutomaticExternalAppLaunch(
                    requestUrl = request.url,
                    safeHttpUrl = safeHttpUrl,
                    webTargetUrl = webTargetUrl,
                    source = requireNotNull(source),
                    grant = handoffGrant,
                    isRedirect = request.isRedirect,
                    nativePopupResponse = nativePopupResponse,
                )
                return if (nativePopupResponse != null) {
                    GeckoNavigationRequestDecision.Pending
                } else {
                    GeckoNavigationRequestDecision.Deny
                }
            }
            if (safeHttpUrl == null) {
                if (scheme == "intent" || BrowserUriPolicy.canOpenExternally(scheme)) {
                    closeEmptySystemAppRedirectPopup(
                        source, request.isRedirect, expectedMode = ExternalAppLinkHandling.Never,
                    )
                }
                return GeckoNavigationRequestDecision.Deny
            }
        }
        if (scheme == "intent" || BrowserUriPolicy.canOpenExternally(scheme)) {
            return GeckoNavigationRequestDecision.Deny
        }
        if (request.target == BrowserEngineNavigationTarget.New) {
            if ((safeHttpUrl == null && request.url != BLANK_URL) || !request.hasUserGesture) {
                return GeckoNavigationRequestDecision.Deny
            }
            return GeckoNavigationRequestDecision.Allow
        }
        val capsule = activeCapsuleForTab(tabId) ?: return GeckoNavigationRequestDecision.Allow
        if (
            CapsuleNavigationRules.decide(capsule, request.url) !=
            CapsuleNavigationDecision.OpenInFullCandy
        ) {
            return GeckoNavigationRequestDecision.Allow
        }
        mainHandler.post {
            if (!destroyed && browserEngineSessions[tabId] === session) {
                openCapsuleTargetInFullCandy(tabId, request.url)
            }
        }
        return GeckoNavigationRequestDecision.Deny
    }

    private fun closeEmptySystemAppRedirectPopup(
        source: ExternalAppHandoffSource?,
        isRedirect: Boolean,
        expectedMode: ExternalAppLinkHandling,
    ) {
        val popup = source as? ExternalAppHandoffSource.Tab ?: return
        if (usesGeckoEngine || !isRedirect || externalAppLinkHandling != expectedMode ||
            nativePopupSessions[popup.tabId] !== popup.session
        ) return
        val openerId = tabs.firstOrNull { it.id == popup.tabId }?.openerTabId ?: return
        val requestGeneration = browserEngineNavigationRequestGenerations[popup.tabId]
        val documentGeneration = browserEngineDocumentGenerations[popup.tabId]
        val navigationGeneration = navigationGenerations[popup.tabId]
        val grant = externalNavigationGrants[popup.tabId]

        fun stillEmptyAndOwned(): Boolean {
            val currentDocumentGeneration = browserEngineDocumentGenerations[popup.tabId]
            val currentNavigationGeneration = navigationGenerations[popup.tabId]
            val sameDocument = currentDocumentGeneration == documentGeneration &&
                currentNavigationGeneration == navigationGeneration
            // A fast redirect can be rejected before WebView delivers the popup's first native
            // about:blank. Only that initial generation change is compatible with cleanup.
            val initialNativeBlankArrived = documentGeneration == null &&
                currentDocumentGeneration == 1L &&
                currentNavigationGeneration == (navigationGeneration ?: 0) + 1 &&
                pageUrls[popup.tabId] == BLANK_URL
            if (
                destroyed || externalAppLinkHandling != expectedMode ||
                activeProfileId != popup.profileId ||
                (selectedTabId != popup.tabId && selectedTabId != openerId) ||
                (selectedTabId == popup.tabId && browserChromeOwnsIme) ||
                nativePopupSessions[popup.tabId] !== popup.session ||
                browserEngineSessions[popup.tabId] !== popup.session ||
                browserEngineNavigationRequestGenerations[popup.tabId] != requestGeneration ||
                (!sameDocument && !initialNativeBlankArrived) ||
                externalNavigationGrants[popup.tabId]?.let { it != grant } == true
            ) return false
            val tab = tabs.firstOrNull { it.id == popup.tabId } ?: return false
            val opener = tabs.firstOrNull { it.id == openerId } ?: return false
            return tab.openerTabId == opener.id &&
                tab.profileId == popup.profileId && opener.profileId == popup.profileId &&
                tab.isIncognito == popup.isPrivate && opener.isIncognito == popup.isPrivate &&
                popup.session.historyUrlAtOffset(0) == null
        }

        // A web redirect can promote the child before a document exists. Defer destruction until
        // after the WebView callback, and keep it if either tab or the navigation was repurposed.
        if (stillEmptyAndOwned()) mainHandler.post {
            if (stillEmptyAndOwned()) closeTab(popup.tabId)
        }
    }

    private fun onGeckoCloseRequest(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
    ) {
        if (
            destroyed || browserEngineSessions[tabId] !== session ||
            nativePopupSessions[tabId] !== session
        ) return
        closeTab(tabId)
    }

    private fun onGeckoNewSession(
        openerTabId: String,
        openerSession: AndroidBrowserEngineSessionPort,
        request: GeckoNewSessionRequest,
    ): Boolean {
        if (destroyed || browserEngineSessions[openerTabId] !== openerSession) return false
        val extensionChrome = firefoxExtensionOptionsTabs[openerTabId]
        val opener = tabs.firstOrNull { tab -> tab.id == openerTabId } ?: return false
        if (GreasyForkInstall.isInstallUrl(request.url) && GreasyForkInstall.shouldOffer(
                request.url,
                BrowserUriPolicy.normalizeHttpUrl(openerSession.historyUrlAtOffset(0))
                    ?: pageUrls[openerTabId] ?: opener.url,
                hasUserGesture = false,
            ) && !handledByUserscriptManager(openerTabId)
        ) {
            beginGreasyForkInstall(openerTabId, request.url)
            return false
        }
        val extensionUrl = GeckoExtensionChromeRules.normalizeOptionsPageUrl(
            extensionChrome?.initialUrl ?: pageUrls[openerTabId] ?: opener.url,
            request.url,
        )
        val isExtensionBlankWindow = request.url == BLANK_URL &&
            extensionChrome?.owns(pageUrls[openerTabId] ?: opener.url) == true
        if (extensionUrl != null || isExtensionBlankWindow) {
            return createFirefoxExtensionOptionsTab(
                openerTabId = openerTabId,
                isPrivate = opener.isIncognito,
                title = extensionChrome?.title ?: opener.title,
                url = extensionUrl ?: requireNotNull(extensionChrome).initialUrl,
                preparedSession = request.session,
                preopenedBlank = isExtensionBlankWindow,
            ) != null
        }
        if (request.url != BLANK_URL && BrowserUriPolicy.normalizeHttpUrl(request.url) == null) {
            return false
        }
        return createGeckoPopup(
            openerTabId = openerTabId,
            preparedSession = request.session,
            initialUrl = request.url,
        )
    }

    private fun createGeckoPopup(
        openerTabId: String,
        preparedSession: BrowserEnginePreparedSession,
        initialUrl: String,
    ): Boolean {
        val popupTabId = createGeckoPopupTab(openerTabId) ?: return false
        if (!browserEngineSessionFactory.prepareSession(popupTabId, preparedSession)) {
            closeTab(popupTabId)
            return false
        }
        externalNavigationGrants[openerTabId]?.takeIf { grant ->
            grant.currentUrl == BrowserUriPolicy.normalizeHttpUrl(initialUrl) &&
                ExternalNavigationGrantRules.isActive(grant, SystemClock.elapsedRealtime())
        }?.copy(sourceUrl = null)?.let { grant ->
            externalNavigationGrants[popupTabId] = grant
            pendingInitialExternalNavigationGrants[popupTabId] = grant
        }
        val pending = requireNotNull(pendingPopupNavigations[popupTabId])
        val session = browserEngineSessionFor(popupTabId)
        nativePopupSessions[popupTabId] = session
        BrowserUriPolicy.normalizeHttpUrl(initialUrl)?.let { url ->
            pendingNativePopupNavigations[popupTabId] = PendingNativePopupNavigation(session, url)
        }
        // Some native windows omit a child load-request callback; POST popups can repeat it.
        // Route the initial URI here too so accepted windows cannot stay transient indefinitely.
        if (initialUrl != BLANK_URL) handlePendingPopupNavigation(popupTabId, session, initialUrl)
        schedulePendingPopupTimeout(popupTabId, pending, preopenedBlank = initialUrl == BLANK_URL)
        return true
    }

    private fun schedulePendingPopupTimeout(
        popupTabId: String,
        pending: PendingPopupNavigation,
        preopenedBlank: Boolean,
    ) {
        cancelPendingPopupTimeout(popupTabId)
        if (pendingPopupNavigations[popupTabId] !== pending) return
        val timeout = Runnable {
            pendingPopupTimeouts.remove(popupTabId)
            if (pendingPopupNavigations[popupTabId] === pending) {
                pendingPopupNavigations.remove(popupTabId)
                if (popupTabId in transientPopupTabIds) discardTransientPopup(popupTabId)
                scheduleResidentSessionTrim()
            }
        }
        pendingPopupTimeouts[popupTabId] = timeout
        mainHandler.postDelayed(timeout, PopupNavigationRules.pendingTimeoutMillis(preopenedBlank))
    }

    private fun cancelPendingPopupTimeout(tabId: String) {
        pendingPopupTimeouts.remove(tabId)?.let(mainHandler::removeCallbacks)
    }

    private fun createGeckoPopupTab(openerTabId: String): String? {
        val opener = tabs.firstOrNull { it.id == openerTabId } ?: return null
        val openerUrl = pageUrls[openerTabId] ?: opener.url
        val sitePaused = isSiteProtectionPaused(openerTabId, openerUrl)
        if (isAlwaysBlockPopupsEnabled(opener, openerUrl)) return null
        val popupTabId = createBackgroundTab(
            initialUrl = BLANK_URL,
            openerTabId = openerTabId,
            isIncognito = opener.isIncognito,
            transientPopup = true,
        ) ?: return null
        if (isFederatedLoginCompatibilityEnabled(opener, openerUrl)) {
            federatedLoginCompatibilityTabIds += popupTabId
        }
        val pending = PendingPopupNavigation(
            openerTabId = openerTabId,
            openerUrl = openerUrl,
            profileId = opener.profileId,
            isIncognito = opener.isIncognito,
            sitePaused = sitePaused,
            hadUserGesture = true,
        )
        pendingPopupNavigations[popupTabId] = pending
        return popupTabId
    }

    private fun onGeckoDownloadResponse(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        response: GeckoExternalDownloadResponse,
    ) {
        val generation = navigationGenerations[tabId]
        if (!isGeckoRendererCurrent(tabId, session, generation)) {
            response.close()
            return
        }
        val sourceUrl = tabs.firstOrNull { it.id == tabId }?.url
        val isSourceCurrent = {
            isGeckoRendererCurrent(tabId, session, generation) &&
                tabs.firstOrNull { it.id == tabId }?.url == sourceUrl
        }
        val request = BrowserEngineDownloadRules.request(response.metadata, referrerFor(tabId))
            ?: BrowserDownloadRequest(
                url = response.metadata.url,
                fileName = SafeDownloadValues.fileName(
                    response.metadata.url,
                    response.metadata.contentDisposition,
                    SafeDownloadValues.mimeType(response.metadata.mimeType),
                ),
                mimeType = SafeDownloadValues.mimeType(response.metadata.mimeType),
            )
        routeDownload(
            request = request,
            tabId = tabId,
            builtInDownload = {
                if (isSourceCurrent()) {
                    startBuiltInDownloadResponse(response)
                } else {
                    response.close()
                }
                null
            },
            releaseResponse = response::close,
            isSourceCurrent = isSourceCurrent,
        )?.let(::showDownloadResult)
    }

    private fun startBuiltInDownloadResponse(response: GeckoExternalDownloadResponse) {
        response.start(
            object : GeckoDownloadTransferListener {
                override fun onStarted(start: GeckoDownloadTransferStart) {
                    showDownloadResult(
                        DownloadActionResult.Enqueued(start.id.toLong(), start.fileName),
                    )
                }

                override fun onFailed(reason: GeckoDownloadFailure) {
                    showDownloadResult(
                        DownloadActionResult.Failed(
                            activity.getString(R.string.error_download_start_failed),
                        ),
                    )
                }
            },
        )
    }

    private fun onGeckoFilePrompt(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        request: BrowserEngineFilePromptRequest,
    ) {
        cancelPendingFileChooser()
        val generation = navigationGenerations[tabId]
        if (!isGeckoRendererCurrent(tabId, session, generation, requireSelected = true)) {
            request.response.complete(null)
            return
        }
        val identity = FileChooserIdentity(tabId, requireNotNull(generation))
        val delivery = FileChooserResultDelivery<Array<Uri>?> { uris ->
            request.response.complete(uris?.map(Uri::toString))
        }
        val captureAction = FileChooserRules.captureAction(request.capture, request.mimeTypes)
        val captureOutput = captureAction?.let(::createFileCaptureOutput)
        pendingFileChooser = PendingFileChooser(
            identity = identity,
            delivery = delivery,
            geckoSession = session,
            allowMultiple = request.allowMultiple,
            acceptTypes = request.mimeTypes.toTypedArray(),
            captureOutput = captureOutput,
        )
        if (captureAction != null && captureOutput != null) {
            val intent = Intent(captureAction)
                .putExtra(MediaStore.EXTRA_OUTPUT, captureOutput.uri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .apply {
                    when (request.capture) {
                        BrowserEngineFileCapture.User -> putExtra(CAMERA_FACING_EXTRA, CAMERA_FACING_FRONT)
                        BrowserEngineFileCapture.Environment ->
                            putExtra(CAMERA_FACING_EXTRA, CAMERA_FACING_BACK)
                        else -> Unit
                    }
                }
            runCatching { launchFileChooser(intent) }
                .onFailure { cancelPendingFileChooser(tabId) }
            return
        }
        val mimeTypes = request.mimeTypes.filter { value -> value.contains('/') }.distinct()
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mimeTypes.singleOrNull() ?: "*/*"
            if (mimeTypes.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, request.allowMultiple)
        }
        runCatching { launchFileChooser(intent) }
            .onFailure { cancelPendingFileChooser(tabId) }
    }

    private fun onGeckoAndroidPermissionRequest(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        request: BrowserEngineAndroidPermissionRequest,
    ) {
        val generation = navigationGenerations[tabId]
        if (!isGeckoRendererCurrent(tabId, session, generation, requireSelected = true)) {
            request.response.complete(false)
            return
        }
        pendingGeckoAndroidPermissionRequest?.request?.response?.complete(false)
        val missing = request.permissions.filterNotTo(linkedSetOf(), ::hasRuntimePermission)
        if (missing.isEmpty()) {
            request.response.complete(true)
            return
        }
        pendingGeckoAndroidPermissionRequest = PendingGeckoAndroidPermissionRequest(
            tabId = tabId,
            session = session,
            navigationGeneration = requireNotNull(generation),
            request = request,
        )
        runCatching { requestRuntimePermissions(missing) }
            .onFailure {
                pendingGeckoAndroidPermissionRequest = null
                request.response.complete(false)
            }
    }

    private fun onGeckoContentPermissionRequest(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        request: BrowserEngineContentPermissionRequest,
    ) {
        beginGeckoPermissionAccess(
            tabId = tabId,
            session = session,
            origin = request.origin,
            requested = setOf(request.permission),
            requestToken = request.response,
            onPromptShown = request.onPromptShown,
            grant = { allowed -> request.response.complete(request.permission in allowed) },
            deny = { request.response.complete(false) },
        )
    }

    private fun onGeckoMediaPermissionRequest(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        request: BrowserEngineMediaPermissionRequest,
    ) {
        beginGeckoPermissionAccess(
            tabId = tabId,
            session = session,
            origin = request.origin,
            requested = request.permissions,
            requestToken = request.response,
            grant = request.response::complete,
            deny = { request.response.complete(emptySet()) },
        )
    }

    private fun beginGeckoPermissionAccess(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        origin: String,
        requested: Set<SitePermission>,
        requestToken: Any,
        onPromptShown: (() -> Unit)? = null,
        grant: (Set<SitePermission>) -> Unit,
        deny: () -> Unit,
    ) {
        if (pendingPermissionAccess != null) {
            deny()
            return
        }
        val normalizedOrigin = PermissionOrigin.normalize(origin)
        val identity = permissionRequestIdentity(tabId, normalizedOrigin)
        if (
            identity == null ||
            !isGeckoRendererCurrent(
                tabId = tabId,
                session = session,
                navigationGeneration = identity.navigationGeneration,
                requireSelected = true,
            ) ||
            !isPermissionRequestCurrent(identity)
        ) {
            deny()
            return
        }
        beginPermissionAccess(
            identity = identity,
            site = PermissionSiteKey(identity.profileId, identity.origin),
            requested = requested,
            kind = PendingPermissionKind.Gecko,
            requestToken = requestToken,
            onPromptShown = onPromptShown,
            grant = grant,
            deny = deny,
        )
    }

    private fun onGeckoAuthPrompt(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        request: BrowserEngineAuthPromptRequest,
    ) {
        val generation = navigationGenerations[tabId]
        val pageUrl = pageUrls[tabId] ?: tabs.firstOrNull { tab -> tab.id == tabId }?.url
        val challengeHost = request.uri?.let { value ->
            runCatching { java.net.URI(value).host }.getOrNull()
        }
        val details = if (request.isProxy) {
            HttpAuthPromptRules.proxyChallengeDetails(
                host = challengeHost,
                realm = request.realm,
                proxyUrl = request.uri,
            )
        } else {
            HttpAuthPromptRules.challengeDetails(
                host = challengeHost,
                realm = request.realm,
                pageUrl = pageUrl,
            )
        }
        if (
            details == null || (!request.isProxy && request.isCrossOriginSubresource) ||
            !isGeckoRendererCurrent(tabId, session, generation, requireSelected = true)
        ) {
            request.response.dismiss()
            return
        }
        cancelPendingHttpAuthChallenge()
        val promptId = ++httpAuthPromptSequence
        pendingHttpAuthChallenge = PendingHttpAuthChallenge(
            promptId = promptId,
            tabId = tabId,
            geckoSession = session,
            navigationGeneration = requireNotNull(generation),
            confirm = request.response::confirm,
            dismiss = request.response::dismiss,
        )
        httpAuthPrompt = HttpAuthPrompt(
            id = promptId,
            tabId = tabId,
            host = details.host,
            realm = details.realm,
            isPageSecure = details.isPageSecure,
            isProxy = request.isProxy,
        )
    }

    private fun onGeckoWebPrompt(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        request: BrowserEngineWebPromptRequest,
    ) {
        val generation = navigationGenerations[tabId]
        if (!isGeckoRendererCurrent(tabId, session, generation, requireSelected = true)) {
            request.response.dismiss()
            return
        }
        cancelPendingWebPrompt()
        val promptId = ++webPromptSequence
        val prompt = BrowserWebPromptRules.sanitized(
            id = promptId,
            tabId = tabId,
            kind = request.kind,
            title = request.title,
            message = request.message,
            defaultValue = request.defaultValue,
            choices = request.choices,
            allowMultiple = request.allowMultiple,
            shareUri = request.shareUri,
        )
        if (prompt == null) {
            request.response.dismiss()
            return
        }
        pendingWebPrompt = PendingWebPrompt(
            promptId = promptId,
            tabId = tabId,
            session = session,
            navigationGeneration = requireNotNull(generation),
            response = request.response,
        )
        webPrompt = prompt
    }

    private fun isGeckoRendererCurrent(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        navigationGeneration: Int?,
        requireSelected: Boolean = false,
    ): Boolean =
        !destroyed &&
            isActivityStarted &&
            (!requireSelected || selectedTabId == tabId) &&
            browserEngineSessions[tabId] === session &&
            navigationGeneration != null &&
            navigationGenerations[tabId] == navigationGeneration &&
            tabs.any { tab -> tab.id == tabId }

    private fun onGeckoContentTarget(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        navigationGeneration: Int?,
        touchCancellationGeneration: Long,
        target: WebContentTarget,
    ) {
        if (
            destroyed ||
            !isActivityStarted ||
            !isActivityResumed ||
            selectedTabId != tabId ||
            browserEngineSessions[tabId] !== session ||
            navigationGenerations[tabId] != navigationGeneration ||
            contentTouchCancellationGeneration != touchCancellationGeneration
        ) {
            return
        }
        val binding = selectedAttachedBrowserEngineBinding()
        if (binding != null && session.isEngineTouchCancelled(binding.view)) return
        handleWebContentLongPress(target, tabId)
    }

    private fun onGeckoMediaState(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        state: GeckoMediaSessionState,
    ) {
        if (destroyed || browserEngineSessions[tabId] !== session) return
        if (state.isActive) geckoMediaStates[tabId] = state else geckoMediaStates.remove(tabId)
        if (
            GeckoPictureInPictureRules.isInlineVideo(state) &&
            !GeckoPictureInPictureRules.isFullscreenVideo(state)
        ) {
            inlineMediaPlayerReadyTabIds[tabId] = Unit
        } else {
            inlineMediaPlayerReadyTabIds.remove(tabId)
        }
        if (
            tabId in browserEngineContentFullscreenTabIds &&
            (
                GeckoPictureInPictureRules.isFullscreenVideo(state) ||
                    state.isInlineVideoPresented
                )
        ) {
            startGeckoMediaPresentation(
                tabId = tabId,
                session = session,
                inlineVideoIdentity = state
                    .takeIf { media -> media.isInlineVideoPresented }
                    ?.inlineVideoIdentity(),
            )
        }
        val presentation = geckoMediaPresentation
        if (
            presentation?.tabId == tabId &&
            (
                !state.isActive ||
                    (
                        presentation.inlineVideoIdentity != null &&
                            state.inlineVideoIdentity() != presentation.inlineVideoIdentity
                        ) ||
                    (
                        presentation.inlineVideoIdentity == null &&
                            !state.isFullscreen &&
                            !pictureInPictureTransitionPending &&
                            !isInPictureInPicture
                        )
                )
        ) {
            clearGeckoMediaPresentation()
        }
        castMediaCandidate = geckoCastMediaCandidate(tabId, state)
        notifyMediaStateChanged()
    }

    private fun onGeckoInlineVideoOpenRequest(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        request: GeckoInlineVideoOpenRequest,
    ) {
        if (
            destroyed ||
            selectedTabId != tabId ||
            browserEngineSessions[tabId] !== session ||
            navigationGenerations[tabId] != request.navigationGeneration
        ) {
            return
        }
        if (!request.expected) {
            cancelPendingInlineMediaPlayerOpen(session)
            val presentation = geckoMediaPresentation
            if (
                presentation?.tabId == tabId &&
                presentation.inlineVideoIdentity == request.identity
            ) {
                clearGeckoMediaPresentation()
            } else {
                session.setInlineVideoPresentation(
                    identity = null,
                    expected = false,
                    onResult = {},
                )
            }
            return
        }
        openInlineMediaPlayer(requestedIdentity = request.identity)
    }

    private fun onGeckoInlineVideoGestureHaptic(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        haptic: GeckoInlineVideoGestureHaptic,
    ) {
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId } ?: return
        val state = geckoMediaStates[tabId] ?: return
        if (destroyed) return
        if (!GeckoInlineVideoGestureHapticRules.shouldForward(
                isActivityResumed = isActivityResumed,
                isPrivate = tab.isIncognito,
                isSelectedTab = selectedTabId == tabId,
                isCurrentSession = browserEngineSessions[tabId] === session,
                currentNavigationGeneration = navigationGenerations[tabId],
                request = haptic,
                isInlineVideoPresented = state.isInlineVideoPresented,
                currentIdentity = state.inlineVideoIdentity(),
            )
        ) return
        val owner = InlineVideoGestureHapticOwner(
            tabId = tabId,
            session = session,
            navigationGeneration = haptic.navigationGeneration,
            identity = haptic.identity,
        )
        when (haptic.phase) {
            GeckoInlineVideoGestureHapticPhase.RubberbandStart -> {
                if (inlineVideoGestureHapticOwner != owner) stopInlineVideoGestureHaptic()
                inlineVideoGestureHapticOwner = owner
                onInlineVideoGestureHaptic(BrowserGestureHapticFeedback.RubberbandStart)
            }
            GeckoInlineVideoGestureHapticPhase.RubberbandStop -> {
                if (inlineVideoGestureHapticOwner == owner) stopInlineVideoGestureHaptic()
            }
            GeckoInlineVideoGestureHapticPhase.Confirm -> {
                if (
                    inlineVideoGestureHapticOwner != null &&
                    inlineVideoGestureHapticOwner != owner
                ) {
                    stopInlineVideoGestureHaptic()
                }
                inlineVideoGestureHapticOwner = null
                onInlineVideoGestureHaptic(BrowserGestureHapticFeedback.Confirm)
            }
        }
    }

    private fun stopInlineVideoGestureHaptic() {
        if (inlineVideoGestureHapticOwner == null) return
        inlineVideoGestureHapticOwner = null
        onInlineVideoGestureHaptic(BrowserGestureHapticFeedback.RubberbandStop)
    }

    private fun reconcileInlineVideoGestureHapticOwner() {
        val owner = inlineVideoGestureHapticOwner ?: return
        val tab = tabs.firstOrNull { candidate -> candidate.id == owner.tabId }
        val state = geckoMediaStates[owner.tabId]
        if (
            !GeckoInlineVideoGestureHapticRules.ownerRemainsValid(
                isActivityResumed = isActivityResumed,
                isPrivate = tab?.isIncognito == true,
                isSelectedTab = selectedTabId == owner.tabId,
                isCurrentSession = browserEngineSessions[owner.tabId] === owner.session,
                currentNavigationGeneration = navigationGenerations[owner.tabId],
                ownerNavigationGeneration = owner.navigationGeneration,
                isInlineVideoPresented = state?.isInlineVideoPresented == true,
                currentIdentity = state?.inlineVideoIdentity(),
                ownerIdentity = owner.identity,
            )
        ) {
            stopInlineVideoGestureHaptic()
        }
    }

    private fun onGeckoFullscreenState(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        fullscreen: Boolean,
    ) {
        if (destroyed || browserEngineSessions[tabId] !== session) return
        val wasFullscreen = tabId in browserEngineContentFullscreenTabIds
        val safeDrawingPresentationView = geckoMediaPresentation?.view
            ?.takeIf { fullscreenVideoInsideSafeDrawingHost }
        val supersedesPendingLayoutRestoration = fullscreen &&
            geckoMediaPresentation?.let { presentation ->
                presentation.tabId == tabId &&
                    presentation.session === session &&
                    pendingMediaLayoutRestoration?.view === presentation.view
            } == true
        if (fullscreen) {
            cancelPendingMediaLayoutRestoration()
            browserEngineContentFullscreenTabIds[tabId] = Unit
            val state = geckoMediaStates[tabId]
            if (
                GeckoPictureInPictureRules.isFullscreenVideo(state) ||
                state?.isInlineVideoPresented == true
            ) {
                startGeckoMediaPresentation(
                    tabId = tabId,
                    session = session,
                    inlineVideoIdentity = state
                        ?.takeIf { media -> media.isInlineVideoPresented }
                        ?.inlineVideoIdentity(),
                )
            }
        } else {
            browserEngineContentFullscreenTabIds.remove(tabId)
            if (
                geckoMediaPresentation?.tabId == tabId &&
                geckoMediaPresentation?.inlineVideoIdentity == null &&
                !pictureInPictureTransitionPending &&
                !isInPictureInPicture
            ) {
                clearGeckoMediaPresentation()
            }
        }
        if (wasFullscreen != fullscreen) {
            lastWindowInsets?.let { insets ->
                geckoViewBindings.values
                    .filter { binding -> binding.tabId == tabId }
                    .forEach { binding ->
                        applyGeckoWindowInsets(
                            view = binding.view,
                            tabId = binding.tabId,
                            insets = insets,
                            isInsideSafeDrawingHost = binding.view === safeDrawingPresentationView ||
                                isFullscreenVideoInsideSafeDrawingHost(binding.view),
                        )
                    }
            }
            onWebContentFullscreenChanged(fullscreen)
        }
        if (
            !fullscreen &&
            wasFullscreen &&
            !pictureInPictureTransitionPending &&
            !isInPictureInPicture
        ) {
            restoreInlineMediaLayoutAfterFullscreenExit(tabId, session)
        } else if (
            fullscreen &&
            !wasFullscreen &&
            !supersedesPendingLayoutRestoration
        ) {
            geckoPrivacyPolicyFor(tabId)?.let(session::updatePrivacyPolicy)
        }
    }

    private fun restoreInlineMediaLayoutAfterFullscreenExit(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
    ) {
        val presentation = geckoMediaPresentation?.takeIf { current ->
            current.tabId == tabId &&
                current.session === session &&
                current.inlineVideoIdentity != null
        }
        if (presentation == null) {
            geckoPrivacyPolicyFor(tabId)?.let(session::updatePrivacyPolicy)
            return
        }
        val navigationGeneration = navigationGenerations[tabId]
        fun isCurrentPresentation(): Boolean = !destroyed &&
            browserEngineSessions[tabId] === session &&
            navigationGenerations[tabId] == navigationGeneration &&
            geckoMediaPresentation === presentation &&
            tabId !in browserEngineContentFullscreenTabIds &&
            !pictureInPictureTransitionPending &&
            !isInPictureInPicture
        var restoration: PendingMediaLayoutRestoration? = null
        scheduleMediaLayoutRestoration(view = presentation.view) { acceptCompletion ->
            if (restoration == null || pendingMediaLayoutRestoration !== restoration) {
                return@scheduleMediaLayoutRestoration
            }
            val policyTimeout = Runnable {
                if (pendingMediaLayoutRestoration === restoration) {
                    session.setPictureInPicturePlaybackExpected(false)
                    cancelPendingMediaLayoutRestoration()
                }
            }
            mainHandler.postDelayed(policyTimeout, MEDIA_LAYOUT_RESTORATION_POLICY_TIMEOUT_MILLIS)
            lateinit var requestRestoration: () -> Unit
            val restoreAfterPolicy: () -> Unit = restore@{
                if (pendingMediaLayoutRestoration !== restoration) return@restore
                if (!isCurrentPresentation()) {
                    cancelPendingMediaLayoutRestoration()
                } else {
                    session.restorePictureInPicturePresentation restorationResult@{ restored ->
                        if (pendingMediaLayoutRestoration !== restoration) return@restorationResult
                        if (!isCurrentPresentation()) {
                            cancelPendingMediaLayoutRestoration()
                            return@restorationResult
                        }
                        if (!restored) {
                            // A newer inset policy invalidates an in-flight content restore.
                            // Retry its current revision without extending this return's deadline.
                            requestMediaLayoutBeforeContentRestore(presentation.view, requestRestoration)
                            return@restorationResult
                        }
                        mainHandler.removeCallbacks(policyTimeout)
                        if (!acceptCompletion()) return@restorationResult
                        if (
                            browserEngineSessions[tabId] === session &&
                            geckoMediaPresentation === presentation &&
                            tabId !in browserEngineContentFullscreenTabIds
                        ) {
                            requestMediaHostLayout(presentation)
                        }
                    }
                }
            }
            // Direct fullscreen exit can precede restored status-bar insets. Publish after
            // the layout gate and again if a newer inset invalidates the restore request.
            requestRestoration = request@{
                if (pendingMediaLayoutRestoration !== restoration) return@request
                if (!isCurrentPresentation()) {
                    cancelPendingMediaLayoutRestoration()
                    return@request
                }
                val policy = geckoPrivacyPolicyFor(tabId)
                if (policy != null) {
                    session.updatePrivacyPolicy(policy, onReady = restoreAfterPolicy)
                } else {
                    restoreAfterPolicy()
                }
            }
            requestRestoration()
        }
        restoration = pendingMediaLayoutRestoration
    }

    private fun startGeckoMediaPresentation(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        inlineVideoIdentity: GeckoInlineVideoIdentity? = null,
    ): Boolean {
        if (!usesGeckoEngine) return false
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId } ?: return false
        if (tab.isIncognito || tab.id != selectedTabId) return false
        val binding = geckoViewBindings.values.firstOrNull { candidate ->
            candidate.tabId == tabId && candidate.session === session
        } ?: return false
        val current = geckoMediaPresentation
        if (
            current?.tabId == tabId &&
            current.session === session &&
            current.view === binding.view &&
            current.inlineVideoIdentity == inlineVideoIdentity
        ) {
            return true
        }
        if (current != null) clearGeckoMediaPresentation()
        geckoMediaPresentation = GeckoMediaPresentation(
            tabId = tabId,
            session = session,
            view = binding.view,
            inlineVideoIdentity = inlineVideoIdentity,
            minimizedByUser = false,
        )
        publishFullscreenVideoState()
        return true
    }

    private fun geckoSystemMediaState(): BrowserMediaState? {
        val mediaTabId = pictureInPictureOwnerTabId
            ?.takeIf { isInPictureInPicture || pictureInPictureTransitionPending }
            ?: selectedTabId
        val tab = tabs.firstOrNull { candidate -> candidate.id == mediaTabId } ?: return null
        if (tab.isIncognito) return null
        val state = geckoMediaStates[tab.id]?.takeIf { media -> media.isActive } ?: return null
        return geckoMediaStateForSystem(tab.id, state)
    }

    private fun GeckoMediaSessionState.inlineVideoIdentity(): GeckoInlineVideoIdentity? {
        if (!GeckoPictureInPictureRules.isInlineVideo(this)) return null
        return GeckoInlineVideoIdentity(
            documentNonce = inlineVideoDocumentNonce ?: return null,
            elementNonce = inlineVideoElementNonce ?: return null,
        )
    }

    private fun geckoMediaStateForSystem(
        tabId: String,
        state: GeckoMediaSessionState,
    ): BrowserMediaState? {
        if (!state.isActive) return null
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId } ?: return null
        val video = state.videoTrackCount > 0 ||
            tabId in browserEngineContentFullscreenTabIds ||
            geckoMediaPresentation?.tabId == tabId
        return BrowserMediaState(
            tabId = tab.id,
            title = state.title?.take(MAX_WEB_MEDIA_TITLE_LENGTH) ?: tab.title,
            origin = Uri.parse(tab.url).host?.removePrefix("www.").orEmpty(),
            kind = if (video) BrowserMediaKind.Video else BrowserMediaKind.Audio,
            isPlaying = GeckoPictureInPictureRules.publishedPlaybackIsPlaying(
                reportedIsPlaying = state.isPlaying,
                playbackExpected = pictureInPicturePlaybackExpected,
                transitionPending = pictureInPictureTransitionPending,
                inPictureInPicture = isInPictureInPicture,
                isPictureInPictureOwner = pictureInPictureOwnerTabId == tabId,
            ),
            currentPositionMillis = state.currentPositionMillis,
            durationMillis = state.durationMillis,
            playbackRate = state.playbackRate,
            sourceUrl = state.sourceUrl,
            contentType = null,
            posterUrl = null,
        )
    }

    private fun geckoCastMediaCandidate(
        tabId: String,
        state: GeckoMediaSessionState,
    ): CastMediaCandidate? {
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId } ?: return null
        val source = CastMediaRules.source(
            state = geckoMediaStateForSystem(tabId, state),
            isPrivate = tab.isIncognito,
            isSelectedTab = tabId == selectedTabId,
        ) ?: return null
        return CastMediaCandidate(
            identity = CastMediaIdentity(
                tabId = tabId,
                navigationGeneration = navigationGenerations[tabId] ?: 0,
                documentId = state.sourceUrl.orEmpty(),
                mediaId = state.sourceUrl.orEmpty(),
                origin = Uri.parse(tab.url).host.orEmpty(),
            ),
            source = source,
        )
    }

    internal fun pauseCastMedia(candidate: CastMediaCandidate): Boolean {
        val session = browserEngineSessions[candidate.identity.tabId] ?: return false
        val current = geckoMediaStates[candidate.identity.tabId] ?: return false
        if (geckoCastMediaCandidate(candidate.identity.tabId, current)?.source?.url != candidate.source.url) {
            return false
        }
        session.executeMediaCommand(GeckoMediaCommand.Pause)
        return true
    }

    private fun notifyMediaStateChanged() {
        reconcileInlineVideoGestureHapticOwner()
        onMediaStateChanged()
        scheduleResidentSessionTrim()
    }

    private fun minimizeGeckoMediaForTabDeparture(tabId: String) {
        val presentation = geckoMediaPresentation ?: return
        if (presentation.tabId != tabId) return
        val isPrivate = tabs.firstOrNull { tab -> tab.id == tabId }?.isIncognito == true
        if (isPrivate) clearGeckoMediaPresentation()
        else {
            presentation.minimizedByUser = true
            fullscreenVideoInsideSafeDrawingHost = true
            publishFullscreenVideoState()
        }
    }

    private fun autoDeAmpLoadCommand(
        tabId: String,
        command: BrowserEngineCommand,
    ): BrowserEngineCommand {
        if (command.type != BrowserEngineCommandType.Load) return command
        val publisherUrl = autoDeAmpPublisherUrl(tabId, command.address) ?: return command
        return BrowserEngineCommands.load(publisherUrl)
    }

    private fun autoDeAmpPublisherUrl(tabId: String, url: String?): String? {
        if (!isAutoDeAmpEnabled) return null
        val publisherUrl = AutoDeAmpRules.publisherUrlFor(url) ?: return null
        rememberAutoDeAmpReplacement(
            tabId = tabId,
            publisherUrl = publisherUrl,
            nowElapsedRealtime = SystemClock.elapsedRealtime(),
        )
        return publisherUrl
    }

    private fun rememberAutoDeAmpReplacement(
        tabId: String,
        publisherUrl: String,
        nowElapsedRealtime: Long,
    ) {
        autoDeAmpReplacementGuards[tabId] = AutoDeAmpReplacementGuard(
            publisherUrl = publisherUrl,
            expiresAtElapsedRealtime = nowElapsedRealtime + AUTO_DE_AMP_LOOP_GUARD_MILLIS,
        )
    }

    private fun loadGeckoWithPrivacy(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        url: String,
    ) {
        val stopped = stoppedBrowserEngineNavigations.remove(tabId)
        val targetUrl = autoDeAmpPublisherUrl(tabId, url) ?: url
        resetWebContentSafeAreaForDomainNavigation(tabId, targetUrl)
        pageUrls[tabId] = targetUrl
        applySessionTopSafeArea(tabId)
        updateProtectionRequestContext(tabId, targetUrl)
        val policy = geckoPrivacyPolicyFor(tabId) ?: return
        val pending = pendingInitialBrowserEngineNavigations[tabId]
            ?.takeIf { candidate -> candidate.session === session }
        val waitingForPolicy = if (
            pending != null || stopped?.let { it.session === session && it.waitsForViewport } == true
        ) {
            PendingInitialBrowserEngineNavigation(
                session = session,
                command = null,
                expectedUrl = targetUrl,
            ).also { waiting ->
                setPendingInitialBrowserEngineNavigation(tabId, waiting)
            }
        } else null
        val request = PendingBrowserEngineLoadRequest(session, targetUrl)
        pendingBrowserEngineLoadRequests[tabId] = request
        if (!usesGeckoEngine) session.execute(BrowserEngineCommands.stop())
        session.updatePrivacyPolicy(policy) {
            if (
                destroyed ||
                browserEngineSessions[tabId] !== session ||
                pendingBrowserEngineLoadRequests[tabId] !== request
            ) {
                return@updatePrivacyPolicy
            }
            if (
                waitingForPolicy != null &&
                pendingInitialBrowserEngineNavigations[tabId] !== waitingForPolicy
            ) {
                pendingBrowserEngineLoadRequests.remove(tabId)
                return@updatePrivacyPolicy
            }
            pendingBrowserEngineLoadRequests.remove(tabId)
            if (waitingForPolicy == null) {
                session.execute(BrowserEngineCommands.load(targetUrl))
                return@updatePrivacyPolicy
            }
            val ready = PendingInitialBrowserEngineNavigation(
                session = session,
                command = BrowserEngineCommands.load(targetUrl),
            )
            setPendingInitialBrowserEngineNavigation(tabId, ready)
            geckoViewBindings.values
                .firstOrNull { binding -> binding.session === session }
                ?.let(::runPendingInitialNavigationWhenViewReady)
        }
    }

    private fun geckoPrivacyPolicyFor(
        tabId: String,
        topInsetPx: Int = 0,
    ): GeckoPrivacyPolicy? {
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId } ?: return null
        val pageUrl = pageUrls[tabId] ?: tab.url
        val context = protectionRequestContexts[tabId]
            ?: protectionRequestContextFor(tab, pageUrl).also { created ->
                protectionRequestContexts[tabId] = created
            }
        return geckoPrivacyPolicyFor(
            tab = tab,
            pageUrl = pageUrl,
            context = context,
            topInsetPx = topInsetPx,
            navigationGeneration = navigationGenerations.getOrDefault(tabId, 0),
            hideNativePageScrollbar = isScrollBarEnabled,
        )
    }

    private fun geckoPrivacyPolicyFor(
        tab: BrowserTab,
        pageUrl: String,
        context: ProtectionRequestContext,
        topInsetPx: Int = 0,
        navigationGeneration: Int = 0,
        cssSafeAreaTopInsetPx: Int = geckoCssSafeAreaTopInsetPx(tab, pageUrl),
        hideNativePageScrollbar: Boolean = false,
    ): GeckoPrivacyPolicy {
        val siteProtectionPaused = isSiteProtectionPaused(tab.id, context, pageUrl)
        val federatedLoginCompatibilityEnabled =
            isFederatedLoginCompatibilityEnabled(tab, pageUrl) ||
                (tab.id in federatedLoginCompatibilityTabIds &&
                    (pageUrl == BLANK_URL || FederatedLoginRules.isProviderPage(pageUrl)))
        val captchaCompatibilityEnabled = isCaptchaCompatibilityEnabled(tab, pageUrl)
        val policy = GeckoPrivacyPolicyRules.extensionOwnedAdFilteringWithCandyCookieDefaults(
            pageHost = PrivacyRequestSanitizer.webHost(pageUrl),
            pausedHosts = siteExceptionHostsForTab(tab.id),
            hideCookieConsent = workerSettings.hideCookieConsent && !siteProtectionPaused,
            cookieBannerRemovalDisabled = context.cookieBannerRemovalDisabled,
            doNotTrackEnabled = privacySignalSettings.doNotTrackEnabled,
            globalPrivacyControlEnabled = privacySignalSettings.globalPrivacyControlEnabled,
            privacySignalRevision = privacySignalRevision,
            animationsEnabled = appearanceSettings.animationsEnabled,
            animationPolicyRevision = animationPolicyRevision,
            blockThirdPartyCookies = workerSettings.blockThirdPartyCookies,
            allowThirdPartyCookiesForSite =
                siteProtectionPaused ||
                    federatedLoginCompatibilityEnabled ||
                    captchaCompatibilityEnabled,
            topInsetPx = topInsetPx,
            navigationGeneration = navigationGeneration,
            scrollMetricsEnabled = BrowserPullToRefreshRules.shouldCollectScrollMetrics(
                isScrollBarEnabled = isScrollBarEnabled,
                tabId = tab.id,
                selectedTabId = selectedTabId,
            ),
            hideNativePageScrollbar = hideNativePageScrollbar,
            inlineMediaPlayerEnabled = isInlineMediaPlayerSupported &&
                InlineMediaPlayerModeRules.isEnabled(inlineMediaPlayerMode) &&
                !tab.isIncognito,
            inlineMediaPlayerMode = inlineMediaPlayerMode.stableId,
            inlineMediaPlayerSeekBackwardSeconds = inlineMediaPlayerSeekSettings.backwardSeconds,
            inlineMediaPlayerSeekForwardSeconds = inlineMediaPlayerSeekSettings.forwardSeconds,
            inlineMediaPlayerActionLabel =
                activity.getString(R.string.action_open_candy_player),
            inlineMediaPlayerPlayLabel =
                activity.getString(R.string.action_candy_player_play),
            inlineMediaPlayerPauseLabel =
                activity.getString(R.string.action_candy_player_pause),
            inlineMediaPlayerSeekBackwardLabel =
                activity.getString(R.string.action_candy_player_seek_backward, "{seconds}"),
            inlineMediaPlayerSeekForwardLabel =
                activity.getString(R.string.action_candy_player_seek_forward, "{seconds}"),
            inlineMediaPlayerSeekLabel =
                activity.getString(R.string.action_candy_player_seek),
            inlineMediaPlayerEnterFullscreenLabel =
                activity.getString(R.string.cd_expand_fullscreen_video),
            inlineMediaPlayerExitFullscreenLabel =
                activity.getString(R.string.cd_minimize_fullscreen_video),
            inlineMediaPlayerZoomInLabel = activity.getString(R.string.cd_zoom_in),
            inlineMediaPlayerZoomOutLabel = activity.getString(R.string.cd_zoom_out),
            inlineMediaPlayerCloseLabel =
                activity.getString(R.string.cd_close_fullscreen_video),
            inlineMediaPlayerShowControlsLabel =
                activity.getString(R.string.action_candy_player_show_controls),
            inlineMediaPlayerHideControlsLabel =
                activity.getString(R.string.action_candy_player_hide_controls),
            inlineMediaPlayerCaptionsLabel =
                activity.getString(R.string.action_candy_player_captions),
            inlineMediaPlayerCaptionsOffLabel =
                activity.getString(R.string.privacy_policy_off),
            cssSafeAreaTopInsetPx = cssSafeAreaTopInsetPx,
            geckoSafeAreaSettings = developerSettings.geckoSafeAreaSettings,
            safeAreaLayoutQuietPeriodMillis =
                developerSettings.safeAreaLayoutQuietPeriodMillis,
            safeAreaRequiredFailureCount = developerSettings.safeAreaRequiredFailureCount,
        )
        val zoomPolicy = policy.copy(
            nativeTopHeaderAppearanceEnabled = nativeTopHeaderAppearanceEnabled(tab, pageUrl),
            forcePageZooming = PrivacyRequestSanitizer.webHost(pageUrl)
                ?.let { host -> isPageZoomingForced(tab, host) } == true,
        )
        return if (usesGeckoEngine) {
            zoomPolicy
        } else {
            zoomPolicy.copy(
                federatedLoginCompatibilityEnabled = federatedLoginCompatibilityEnabled,
                blockAdsAndTrackers = workerSettings.blockAdsAndTrackers &&
                    !siteProtectionPaused,
                candyRules = filterRules.filter { rule ->
                    rule.active && (rule.profileId == null || rule.profileId == tab.profileId)
                },
            )
        }
    }

    private fun nativeTopHeaderAppearanceEnabled(tab: BrowserTab, pageUrl: String): Boolean =
        developerSettings.geckoSafeAreaSettings.enabled &&
            !developerSettings.forceSafeAreaFallback && !usesNativeSafeArea(tab.id) &&
            tab.id !in browserEngineContentFullscreenTabIds && currentSafeAreaTopInsetPx() > 0 &&
            tabs.any { it.id == tab.id } &&
            (webContentTopBarStates.containsKey(tab.id) ||
                webContentSafeAreaSession.contains(tab, pageUrl))

    private fun geckoCssSafeAreaTopInsetPx(tab: BrowserTab, pageUrl: String): Int =
        if (
            developerSettings.forceSafeAreaFallback ||
            usesNativeSafeArea(tab.id) ||
            PrivacyRequestSanitizer.webHost(pageUrl)?.let { host -> isSafeAreaForced(tab, host) } == true ||
            tab.id in automaticNativeTopSafeAreaTabIds ||
            tab.id in outgoingNativeTopSafeAreaTabIds ||
            webContentTopBarStates.containsKey(tab.id) ||
            webContentSafeAreaSession.contains(tab, pageUrl) ||
            externalLinkPreviewRuntime?.let { runtime ->
                runtime.policyTab.id == tab.id && runtime.nativeTopSafeArea
            } == true ||
            tab.id in browserEngineContentFullscreenTabIds
        ) {
            0
        } else {
            currentSafeAreaTopInsetPx()
        }

    private fun currentSafeAreaTopInsetPx(): Int = if (isFullImmersiveModeEnabled) {
        0
    } else {
        lastWindowInsets?.getInsets(SAFE_AREA_INSET_TYPES)?.top?.coerceAtLeast(0) ?: 0
    }

    private fun usesNativeSafeArea(tabId: String): Boolean =
        isSafeAreaForced(tabId) || isActiveFirefoxExtensionOptionsPage(tabId)

    private fun isActiveFirefoxExtensionOptionsPage(tabId: String): Boolean {
        val chrome = firefoxExtensionOptionsTabs[tabId] ?: return false
        val url = tabs.firstOrNull { tab -> tab.id == tabId }?.url ?: return false
        return chrome.owns(url)
    }

    private fun refreshGeckoContentTopInsetPolicies() {
        browserEngineSessions.forEach { (tabId, session) ->
            geckoPrivacyPolicyFor(tabId)?.let { policy ->
                session.updatePrivacyPolicy(policy)
            }
        }
        refreshExternalLinkPreviewSafeAreaPolicy(forceNativeChanged = false)
    }

    private fun refreshGeckoScrollMetricsPolicies(
        previousTabId: String,
        newSelectedTabId: String,
    ) {
        if (!usesGeckoEngine || isScrollBarEnabled) return
        listOf(previousTabId, newSelectedTabId).distinct().forEach { tabId ->
            val session = browserEngineSessions[tabId] ?: return@forEach
            geckoPrivacyPolicyFor(tabId)?.let(session::updatePrivacyPolicy)
        }
    }

    private fun refreshDeveloperSafeAreaConfiguration(forceNativeChanged: Boolean) {
        browserEngineSessions.forEach { (tabId, session) ->
            val dispatchUpdatedInsets = {
                if (forceNativeChanged) {
                    lastWindowInsets?.let { insets ->
                        geckoViewBindings.values
                            .filter { binding -> binding.tabId == tabId }
                            .forEach { binding ->
                                applyGeckoWindowInsets(binding.view, binding.tabId, insets)
                            }
                    }
                }
                Unit
            }
            geckoPrivacyPolicyFor(tabId)?.let { policy ->
                session.updatePrivacyPolicy(policy, onReady = dispatchUpdatedInsets)
            } ?: dispatchUpdatedInsets()
        }
        refreshExternalLinkPreviewSafeAreaPolicy(forceNativeChanged)
    }

    private fun refreshExternalLinkPreviewSafeAreaPolicy(forceNativeChanged: Boolean) {
        val runtime = externalLinkPreviewRuntime ?: return
        val state = externalLinkPreviewState ?: return
        val pageUrl = ExternalLinkPreviewRules.safeCurrentUrl(state.currentUrl) ?: return
        val context = protectionRequestContexts[runtime.policyTab.id]
            ?: protectionRequestContextFor(runtime.policyTab, pageUrl)
        val dispatchUpdatedInsets = {
            if (forceNativeChanged && externalLinkPreviewRuntime === runtime) {
                lastWindowInsets?.let { insets ->
                    applyGeckoWindowInsets(runtime.binding.view, tabId = null, insets)
                }
            }
            Unit
        }
        runtime.geckoBinding.session.updatePrivacyPolicy(
            policy = geckoPrivacyPolicyFor(
                tab = runtime.policyTab,
                pageUrl = pageUrl,
                context = context,
                topInsetPx = 0,
                navigationGeneration = runtime.safeAreaNavigationGeneration,
            ),
            onReady = dispatchUpdatedInsets,
        )
    }

    private fun onGeckoPrivacyEvent(tabId: String, event: GeckoPrivacyEvent) {
        event.statusBarBackdropNavigationGeneration?.let { navigationGeneration ->
            if (navigationGenerations[tabId] != navigationGeneration) return
            val appearance = WebContentStatusBarAppearanceRules.fromReportedColor(
                event.statusBarBackdropThemeColor,
            )
            val tab = tabs.firstOrNull { it.id == tabId } ?: return
            val pageUrl = pageUrls[tabId] ?: tab.url
            if (nativeTopHeaderAppearanceEnabled(tab, pageUrl)) {
                // The existing native margin stays owned by the same document. Only repaint.
                webContentTopBarStates[tabId] = WebContentTopBarState(appearance, appearanceReported = true)
                webContentSafeAreaSession.updateAppearance(tab, pageUrl, appearance)
                webContentStatusBarBackdrops.remove(tabId)
            } else if (appearance == null) {
                webContentStatusBarBackdrops.remove(tabId)
            } else {
                webContentStatusBarBackdrops[tabId] = appearance
            }
            return
        }
        event.safeAreaFallbackNavigationGeneration?.let { navigationGeneration ->
            if (event.safeAreaFallbackIsTopHeader) {
                enableNativeTopHeaderSafeArea(
                    tabId = tabId,
                    navigationGeneration = navigationGeneration,
                    reportedThemeColor = event.safeAreaFallbackThemeColor,
                )
            } else {
                enableAutomaticNativeTopSafeArea(tabId, navigationGeneration)
            }
            return
        }
        val context = protectionRequestContexts[tabId] ?: return
        if (event.isCloudflareChallengeResponse) {
            val observedPageHost = event.pageUrl?.let(PrivacyRequestSanitizer::webHost) ?: return
            if (observedPageHost != context.pageHost) return
            offerCloudflareMainFrameChallenge(tabId, event.requestUrl, context)
            return
        }
        if (event.isCompatibilityObservation) {
            val observedPageHost = event.pageUrl?.let(PrivacyRequestSanitizer::webHost) ?: return
            if (observedPageHost != context.pageHost) return
            detectFederatedLoginRequest(tabId, event.requestUrl, context)
            detectCaptchaRequest(tabId, event.requestUrl, context)
            return
        }
        if (event.isBuiltIn) {
            if (event.wasBlocked) {
                queueBlockedRequest(
                    tabId = tabId,
                    requestUrl = event.requestUrl,
                    pageUrl = event.pageUrl,
                    expectedContext = context,
                    decision = PrivacyRuleDecisionSummary(
                        ruleId = null,
                        label = activity.getString(R.string.filter_rule_builtin),
                        action = PrivacyRuleDecisionAction.Block,
                    ),
                )
            }
            return
        }
        val rule = filterRules.firstOrNull { candidate -> candidate.id == event.ruleId } ?: return
        queueCandyRuleDecision(
            tabId = tabId,
            requestUrl = event.requestUrl,
            pageUrl = event.pageUrl,
            expectedContext = context,
            decision = CandyRuleDecision(
                action = if (event.wasBlocked) CandyDecisionAction.Block else CandyDecisionAction.Allow,
                ruleId = rule.id,
                rule = rule,
            ),
        )
    }

    private fun resetWebContentSafeAreaForDomainNavigation(tabId: String, nextUrl: String?) {
        if (nextUrl == null ||
            !WebContentSafeAreaNavigationRules.shouldReset(pageUrls[tabId], nextUrl)
        ) return
        if (previewTopInsetPx(tabId) > 0) outgoingNativeTopSafeAreaTabIds.add(tabId)
        navigationGenerations[tabId] = navigationGenerations.getOrDefault(tabId, 0) + 1
        automaticNativeTopSafeAreaTabIds.remove(tabId)
        webContentTopBarStates.remove(tabId)
        webContentStatusBarBackdrops.remove(tabId)
        // Resolve native margins against the incoming site's explicit override.
        pageUrls[tabId] = nextUrl
        lastWindowInsets?.let { insets ->
            geckoViewBindings.values
                .filter { binding -> binding.tabId == tabId }
                .forEach { binding ->
                    applyGeckoWindowInsets(binding.view, binding.tabId, insets)
                }
        }
    }

    private fun hasSessionTopSafeArea(tabId: String): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        return webContentSafeAreaSession.contains(tab, pageUrls[tabId] ?: tab.url)
    }

    private fun rememberSessionTopSafeArea(tabId: String, appearance: WebContentStatusBarAppearance? = null) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        webContentSafeAreaSession.remember(tab, pageUrls[tabId] ?: tab.url, appearance)
    }

    private fun applySessionTopSafeArea(tabId: String) {
        if (!hasSessionTopSafeArea(tabId)) return
        lastWindowInsets?.let { insets ->
            geckoViewBindings.values
                .filter { binding -> binding.tabId == tabId }
                .forEach { binding -> applyGeckoWindowInsets(binding.view, tabId, insets) }
        }
    }

    private fun connectDocumentPresentedListener(tabId: String, session: AndroidBrowserEngineSessionPort) {
        session.setDocumentPresentedListener { url ->
            mainHandler.post {
                val host = url?.let(PrivacyRequestSanitizer::webHost)
                if (destroyed || browserEngineSessions[tabId] !== session || host == null ||
                    host != pageUrls[tabId]?.let(PrivacyRequestSanitizer::webHost)
                ) return@post
                releaseOutgoingNativeTopSafeArea(tabId)
                if (url == pageUrls[tabId]) captureMissingVisiblePreview(tabId, departing = false)
            }
        }
    }

    private fun releaseOutgoingNativeTopSafeArea(tabId: String) {
        if (!outgoingNativeTopSafeAreaTabIds.remove(tabId)) return
        lastWindowInsets?.let { insets ->
            geckoViewBindings.values
                .filter { binding -> binding.tabId == tabId }
                .forEach { binding -> applyGeckoWindowInsets(binding.view, tabId, insets) }
        }
        browserEngineSessions[tabId]?.let { session ->
            geckoPrivacyPolicyFor(tabId)?.let(session::updatePrivacyPolicy)
        }
    }

    private fun enableAutomaticNativeTopSafeArea(
        tabId: String,
        navigationGeneration: Int,
    ) {
        if (
            navigationGenerations[tabId] != navigationGeneration ||
            !automaticNativeTopSafeAreaTabIds.add(tabId)
        ) {
            return
        }
        rememberSessionTopSafeArea(tabId)
        val dispatchUpdatedInsets = {
            lastWindowInsets?.let { insets ->
                geckoViewBindings.values
                    .filter { binding -> binding.tabId == tabId }
                    .forEach { binding ->
                        applyGeckoWindowInsets(binding.view, binding.tabId, insets)
                    }
            }
            Unit
        }
        val session = browserEngineSessions[tabId]
        val policy = geckoPrivacyPolicyFor(tabId)
        dispatchUpdatedInsets()
        if (session != null && policy != null) {
            session.updatePrivacyPolicy(policy)
        }
    }

    private fun enableNativeTopHeaderSafeArea(
        tabId: String,
        navigationGeneration: Int,
        reportedThemeColor: String?,
    ) {
        if (navigationGenerations[tabId] != navigationGeneration) return
        val appearance = WebContentStatusBarAppearanceRules.fromReportedColor(reportedThemeColor)
        rememberSessionTopSafeArea(tabId, appearance)
        val nextState = WebContentTopBarState(appearance)
        if (webContentTopBarStates.put(tabId, nextState) == nextState) return
        lastWindowInsets?.let { insets ->
            geckoViewBindings.values
                .filter { binding -> binding.tabId == tabId }
                .forEach { binding ->
                    applyGeckoWindowInsets(binding.view, binding.tabId, insets)
                }
        }
        browserEngineSessions[tabId]?.let { session ->
            geckoPrivacyPolicyFor(tabId)?.let(session::updatePrivacyPolicy)
        }
    }

    private fun refreshGeckoSafeAreaForSameDocumentNavigation(tabId: String) {
        val session = browserEngineSessions[tabId] ?: return
        val nextNavigationGeneration = navigationGenerations.getOrDefault(tabId, 0) + 1
        val clearedTopHeaderSafeArea = webContentTopBarStates.remove(tabId) != null
        webContentStatusBarBackdrops.remove(tabId)
        val restoreDocumentTopSafeArea =
            tabId in automaticNativeTopSafeAreaTabIds || clearedTopHeaderSafeArea
        navigationGenerations[tabId] = nextNavigationGeneration
        updateProtectionRequestContext(tabId, pageUrls[tabId])
        fun isCurrentNavigation(): Boolean = !destroyed &&
            browserEngineSessions[tabId] === session &&
            navigationGenerations[tabId] == nextNavigationGeneration
        geckoPrivacyPolicyFor(tabId)?.let { policy ->
            session.updatePrivacyPolicy(policy, onReady = {
                val automaticFallbackRemoved =
                    restoreDocumentTopSafeArea &&
                        isCurrentNavigation() &&
                        automaticNativeTopSafeAreaTabIds.remove(tabId)
                if (isCurrentNavigation() &&
                    (automaticFallbackRemoved || clearedTopHeaderSafeArea)) {
                    lastWindowInsets?.let { insets ->
                        geckoViewBindings.values
                            .filter { binding -> binding.tabId == tabId }
                            .forEach { binding ->
                                applyGeckoWindowInsets(binding.view, binding.tabId, insets)
                            }
                    }
                }
                if (automaticFallbackRemoved && isCurrentNavigation()) {
                    geckoPrivacyPolicyFor(tabId)?.let(session::updatePrivacyPolicy)
                }
            })
        }
    }

    private fun onGeckoEngineEvent(event: BrowserEngineEvent) {
        if (destroyed || browserEngineSessions[event.tabId] == null) return
        val pendingInitialNavigation = pendingInitialBrowserEngineNavigations[event.tabId]
            ?.takeIf { pending -> browserEngineSessions[event.tabId] === pending.session }
        if (BrowserInitialNavigationRules.shouldIgnoreInitialBlank(
                currentUrl = tabs.firstOrNull { tab -> tab.id == event.tabId }?.url,
                pendingUrl = pendingInitialNavigation?.expectedUrl,
                eventUrl = event.address,
                eventType = event.type,
            )
        ) return
        if (ignoreSupersededRemoteNavigationEvent(event)) {
            engineViewRevision++
            return
        }
        val recoveredNavigation = externalAppNavigationRecoveries[event.tabId]
            ?.takeIf { recovery -> recovery.restored }
        if (
            recoveredNavigation != null &&
            event.address == recoveredNavigation.targetUrl &&
            (event.type == BrowserEngineEventType.NavigationFailed ||
                event.type == BrowserEngineEventType.StateChanged)
        ) return
        when (event.type) {
            BrowserEngineEventType.NavigationStarted -> {
                if (autoParkedAddressBar?.first == event.tabId) {
                    clearAutoParkedAddressBar()
                    autoParkRestoreProbePending = false
                }
                stoppedBrowserEngineNavigations.remove(event.tabId)
                recordSessionDiagnostic(BrowserSessionDiagnostics.Event.NavigationStarted, event.tabId)
                cancelPendingMemorySessionCheck(event.tabId)
                invalidateExternalAppPromptForNavigation(event.tabId)
                invalidateExternalAppFeedbackForNavigation(event.tabId, event.address)
                cancelAddressBarAutoDockProbe(event.tabId)
                manuallyUnparkedAddressBarTabIds.remove(event.tabId)
                val navigatingSession = browserEngineSessions[event.tabId] ?: return
                browserEngineDocumentGenerations[event.tabId] =
                    browserEngineDocumentGenerations.getOrDefault(event.tabId, 0L) + 1L
                val previousTab = tabs.firstOrNull { it.id == event.tabId }
                if (
                    previousTab != null &&
                    (!previousTab.isLoading || ExternalNavigationRollbackRules.isAtSource(
                        previousTab.url,
                        navigatingSession.historyUrlAtOffset(0),
                    ))
                ) {
                    navigationSourceTabs[event.tabId] = previousTab
                }
                externalAppNavigationRecoveries.remove(event.tabId)
                val previousUrl = previousTab?.url
                event.address?.let { address ->
                    if (previousUrl != null && FaviconRules.changedSite(previousUrl, address)) {
                        invalidateFavicon(event.tabId)
                    }
                }
                cancelPendingInlineMediaPlayerOpen(navigatingSession)
                navigatingSession.setInlineVideoPresentation(
                    identity = null,
                    expected = false,
                    onResult = {},
                )
                if (
                    geckoMediaPresentation?.tabId == event.tabId &&
                    geckoMediaPresentation?.inlineVideoIdentity != null
                ) {
                    clearGeckoMediaPresentation()
                }
                val replaceActiveMediaOwner = BrowserMediaNavigationRules.mayReplaceActiveMediaOwner(
                    currentDocumentUrl = pageUrls[event.tabId]
                        ?: tabs.firstOrNull { tab -> tab.id == event.tabId }?.url,
                    navigationAddress = event.address,
                    mediaIsActive = geckoMediaStates[event.tabId]?.isActive == true,
                )
                resetWebContentSafeAreaForDomainNavigation(event.tabId, event.address)
                val nextNavigationGeneration =
                    navigationGenerations.getOrDefault(event.tabId, 0) + 1
                fun isCurrentNavigation(): Boolean = !destroyed &&
                    browserEngineSessions[event.tabId] === navigatingSession &&
                    navigationGenerations[event.tabId] == nextNavigationGeneration
                val clearedTopHeaderSafeArea = webContentTopBarStates.remove(event.tabId) != null
                webContentStatusBarBackdrops.remove(event.tabId)
                val restoreDocumentTopSafeArea =
                    event.tabId in automaticNativeTopSafeAreaTabIds ||
                        clearedTopHeaderSafeArea
                clearPermissionActivity(event.tabId)
                if (contentActions.sourceTabId == event.tabId) contentActions.dismiss()
                resetBrowserChromeScroll(event.tabId)
                navigationGenerations[event.tabId] = nextNavigationGeneration
                invalidateMedia3OwnerFor(
                    event.tabId,
                    replaceForNavigation = replaceActiveMediaOwner,
                )
                reconcileInlineVideoGestureHapticOwner()
                event.address?.let { address -> pageUrls[event.tabId] = address }
                applySessionTopSafeArea(event.tabId)
                refreshDomainMuteForTab(event.tabId)
                updateProtectionRequestContext(event.tabId, event.address)
                geckoPrivacyPolicyFor(
                    tabId = event.tabId,
                )?.let { policy ->
                    navigatingSession.updatePrivacyPolicy(
                        policy = policy,
                        reloadOnCookiePermissionChange = true,
                        onReady = {
                            val automaticFallbackRemoved =
                                restoreDocumentTopSafeArea &&
                                    isCurrentNavigation() &&
                                    automaticNativeTopSafeAreaTabIds.remove(event.tabId)
                            if (
                                isCurrentNavigation() &&
                                (automaticFallbackRemoved || clearedTopHeaderSafeArea)
                            ) {
                                lastWindowInsets?.let { insets ->
                                    geckoViewBindings.values
                                        .filter { binding -> binding.tabId == event.tabId }
                                        .forEach { binding ->
                                            applyGeckoWindowInsets(
                                                binding.view,
                                                binding.tabId,
                                                insets,
                                            )
                                        }
                                }
                            }
                            if (automaticFallbackRemoved) {
                                // The first policy still excluded the outgoing navigation's
                                // native fallback. Re-enable CSS protection only after its margin
                                // has been removed for this fresh document.
                                if (isCurrentNavigation()) {
                                    geckoPrivacyPolicyFor(event.tabId)?.let { restoredPolicy ->
                                        navigatingSession.updatePrivacyPolicy(restoredPolicy)
                                    }
                                }
                            }
                        },
                    )
                }
                updateTab(event.tabId) { tab ->
                    tab.copy(
                        url = event.address ?: tab.url,
                        title = "",
                        isLoading = true,
                        progress = 0,
                        error = null,
                        failureKind = null,
                        httpStatusCode = null,
                    )
                }
                markLocalSyncNavigationPending(event.tabId, event.address)
            }
            BrowserEngineEventType.NavigationCommitted -> {
                event.address?.let { address -> pageUrls[event.tabId] = address }
                if (event.address != BLANK_URL && usesGeckoEngine &&
                    browserEngineSessions[event.tabId]?.isContentPresented == true
                ) {
                    releaseOutgoingNativeTopSafeArea(event.tabId)
                }
                // Native windows can commit their empty document before the original POST starts.
                if (event.address != BLANK_URL) pendingNativePopupNavigations.remove(event.tabId)
                navigationSourceTabs.remove(event.tabId)
                externalAppNavigationRecoveries.remove(event.tabId)
                val previousUrl = tabs.firstOrNull { it.id == event.tabId }?.url
                event.address?.let { address ->
                    if (previousUrl != null && FaviconRules.changedSite(previousUrl, address)) {
                        invalidateFavicon(event.tabId)
                    }
                }
                refreshDomainMuteForTab(event.tabId)
                val currentTab = tabs.firstOrNull { tab -> tab.id == event.tabId }
                updateTab(event.tabId) { tab ->
                    tab.copy(
                        url = event.address ?: tab.url,
                        title = event.title ?: tab.title,
                        isLoading = false,
                        progress = 100,
                        canGoBack = event.canGoBack,
                        canGoForward = event.canGoForward,
                        error = null,
                        failureKind = null,
                        httpStatusCode = event.httpStatusCode.takeIf { it == 404 },
                    )
                }
                val committedUrl = event.address ?: currentTab?.url
                if (committedUrl != null) {
                    completeLinkedNativePopupStack(event.tabId, event.address)
                    val committedTitle = event.title.orEmpty()
                        .ifBlank { currentTab?.title.orEmpty() }
                    recordHistory(event.tabId, committedUrl, committedTitle)
                    refineGeckoCandyTrailTitle(
                        tabId = event.tabId,
                        url = committedUrl,
                        title = committedTitle,
                        refreshVisitTime = true,
                    )
                }
                scheduleSyncedTabNavigation(
                    tabId = event.tabId,
                    remoteNavigationFinished = true,
                )
                persist()
                committedUrl?.let { url ->
                    // Compact only on a real successful completion, not a title or history update.
                    // Keep the normal occlusion probe: parking still takes precedence if needed.
                    if (
                        isCompactAddressBarAfterLoadEnabled &&
                        currentTab?.isLoading == true &&
                        event.tabId == selectedTabId &&
                        (event.httpStatusCode ?: 200) < 400 &&
                        BrowserUriPolicy.normalizeHttpUrl(url) != null &&
                        isAddressBarAutoDockBrowserVisible() && !isAddressBarDocked &&
                        !isBottomBarCompact &&
                        !browserChromeOwnsIme && !isPageImeVisible() &&
                        findInPageState == null
                    ) {
                        compactAddressBarAfterLoadTabId = event.tabId
                    }
                    scheduleAddressBarAutoDockProbe(event.tabId, url)
                    scheduleGeckoFaviconFetch(event.tabId, url)
                }
            }
            BrowserEngineEventType.NavigationFailed -> {
                linkedNativePopupOpeners.remove(event.tabId)
                pendingNativePopupNavigations.remove(event.tabId)
                if (restoreExternalAppNavigationSource(event)) {
                    engineViewRevision++
                    return
                }
                navigationSourceTabs.remove(event.tabId)
                pendingLocalSyncNavigationUrls.remove(event.tabId)
                clearRemoteSyncNavigationTracking(event.tabId)
                connectivityMonitor.refresh()
                updateTab(event.tabId) { tab ->
                    tab.copy(
                        isLoading = false,
                        progress = 100,
                        canGoBack = event.canGoBack,
                        canGoForward = event.canGoForward,
                        error = event.failureDescription,
                        failureKind = event.failureKind,
                        httpStatusCode = event.httpStatusCode,
                    )
                }
            }
            BrowserEngineEventType.StateChanged -> {
                if (
                    recoveredNavigation != null &&
                    ExternalNavigationRollbackRules.isAtSource(
                        recoveredNavigation.sourceTab.url,
                        event.address,
                    )
                ) externalAppNavigationRecoveries.remove(event.tabId)
                event.address?.let { address -> pageUrls[event.tabId] = address }
                refreshDomainMuteForTab(event.tabId)
                val currentTab = tabs.firstOrNull { tab -> tab.id == event.tabId }
                event.address?.let { address ->
                    if (currentTab != null && FaviconRules.changedSite(currentTab.url, address)) {
                        invalidateFavicon(event.tabId)
                    }
                }
                val previousUrl = currentTab?.url?.let(BrowserUriPolicy::normalizeHttpUrl)
                val normalizedChangedUrl = event.address?.let(BrowserUriPolicy::normalizeHttpUrl)
                updateTab(event.tabId) { tab ->
                    val loadingTab = BrowserLoadingProgressRules.apply(tab, event)
                    tab.copy(
                        url = event.address ?: tab.url,
                        title = event.title ?: tab.title,
                        isLoading = loadingTab.isLoading,
                        progress = loadingTab.progress,
                        canGoBack = event.canGoBack,
                        canGoForward = event.canGoForward,
                        httpStatusCode = event.httpStatusCode
                            ?.takeIf { statusCode -> statusCode == 404 }
                            ?: tab.httpStatusCode,
                    )
                }
                val effectiveChangedUrl = event.address ?: currentTab?.url
                val changedTitle = event.title?.takeIf(String::isNotBlank)
                if (effectiveChangedUrl != null && changedTitle != null) {
                    refineGeckoCandyTrailTitle(event.tabId, effectiveChangedUrl, changedTitle)
                }
                if (currentTab?.isLoading == true && event.isLoading == false) {
                    clearRemoteSyncNavigationTracking(event.tabId)
                }
                if (currentTab?.isLoading == false) {
                    if (event.isLoading != true &&
                        normalizedChangedUrl != null && normalizedChangedUrl != previousUrl) {
                        refreshGeckoSafeAreaForSameDocumentNavigation(event.tabId)
                        markLocalSyncNavigationPending(event.tabId, normalizedChangedUrl)
                        scheduleSyncedTabNavigation(event.tabId)
                        scheduleAddressBarAutoDockProbe(event.tabId, normalizedChangedUrl)
                    }
                    persist()
                }
            }
            BrowserEngineEventType.Crashed -> {
                pendingBrowserEngineLoadRequests.remove(event.tabId)
                pendingNativePopupNavigations.remove(event.tabId)
                stoppedBrowserEngineNavigations.remove(event.tabId)
                recordSessionDiagnostic(BrowserSessionDiagnostics.Event.RendererTerminated, event.tabId)
                cancelPendingMemorySessionCheck(event.tabId)
                removePendingInitialBrowserEngineNavigation(event.tabId)
                browserEngineSessions[event.tabId]?.let(::cancelPendingInlineMediaPlayerOpen)
                cancelPendingGeckoPreviewCapture(event.tabId)
                pendingLocalSyncNavigationUrls.remove(event.tabId)
                clearRemoteSyncNavigationTracking(event.tabId)
                if (geckoMediaPresentation?.tabId == event.tabId) {
                    clearGeckoMediaPresentation()
                }
                geckoMediaStates.remove(event.tabId)
                inlineMediaPlayerReadyTabIds.remove(event.tabId)
                browserEngineContentFullscreenTabIds.remove(event.tabId)
                val crashedBindings = geckoViewBindings.entries
                    .filter { (_, binding) -> binding.tabId == event.tabId }
                crashedBindings.forEach { (host, _) -> geckoViewBindings.remove(host) }
                crashedBindings.forEach { (_, binding) ->
                    releaseGeckoView(binding.session, binding.view)
                    (binding.view.parent as? ViewGroup)?.removeView(binding.view)
                }
                nativePopupSessions.remove(event.tabId)
                linkedNativePopupOpeners.remove(event.tabId)
                browserEngineSessions.remove(event.tabId)?.let(browserEngineMediaSessionIds::remove)
                reconcileInlineVideoGestureHapticOwner()
                updateTab(event.tabId) { tab ->
                    tab.copy(
                        isLoading = false,
                        canGoBack = event.canGoBack,
                        canGoForward = event.canGoForward,
                        error = event.failureDescription,
                        httpStatusCode = null,
                    )
                }
            }
            BrowserEngineEventType.Closed -> {
                pendingBrowserEngineLoadRequests.remove(event.tabId)
                pendingNativePopupNavigations.remove(event.tabId)
                stoppedBrowserEngineNavigations.remove(event.tabId)
                cancelPendingMemorySessionCheck(event.tabId)
                navigationSourceTabs.remove(event.tabId)
                externalAppNavigationRecoveries.remove(event.tabId)
                removePendingInitialBrowserEngineNavigation(event.tabId)
                browserEngineSessions[event.tabId]?.let(::cancelPendingInlineMediaPlayerOpen)
                pendingLocalSyncNavigationUrls.remove(event.tabId)
                clearRemoteSyncNavigationTracking(event.tabId)
                if (geckoMediaPresentation?.tabId == event.tabId) {
                    clearGeckoMediaPresentation()
                }
                geckoMediaStates.remove(event.tabId)
                inlineMediaPlayerReadyTabIds.remove(event.tabId)
                browserEngineContentFullscreenTabIds.remove(event.tabId)
                nativePopupSessions.remove(event.tabId)
                linkedNativePopupOpeners.remove(event.tabId)
                browserEngineSessions.remove(event.tabId)?.let(browserEngineMediaSessionIds::remove)
                reconcileInlineVideoGestureHapticOwner()
            }
        }
        if (
            event.type == BrowserEngineEventType.NavigationCommitted ||
            event.type == BrowserEngineEventType.NavigationFailed
        ) {
            completeExternalNavigationRollback(event.tabId)
        }
        refreshWebAnnotationBinding()
        refreshFormDraftBinding()
        handlePageTranslationEngineEvent(event)
        engineViewRevision++
    }

    private fun scheduleSelectedAddressBarAutoDockProbe() {
        cancelAddressBarAutoDockProbe()
        scheduleAddressBarAutoDockProbe(
            tabId = selectedTab.id,
            url = selectedTab.url,
            requiresPageIme = isPageImeVisible(),
        )
    }

    private fun isAddressBarAutoDockBrowserVisible(): Boolean =
        isActivityResumed && !destroyed && !isActiveProfileLocked && externalLinkPreviewState == null

    private fun scheduleAddressBarAutoDockProbe(
        tabId: String,
        url: String,
        requiresPageIme: Boolean = false,
    ) {
        if (
            selectedTabId != tabId ||
            tabId in manuallyUnparkedAddressBarTabIds ||
            !isAddressBarAutoDockBrowserVisible() ||
            browserChromeOwnsIme ||
            (!requiresPageIme && selectedTab.isLoading)
        ) return
        val expectedUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return
        val session = browserEngineSessions[tabId] ?: return
        val navigationGeneration = navigationGenerations.getOrDefault(tabId, 0)
        cancelAddressBarAutoDockProbe()
        val probeGeneration = addressBarAutoDockProbeGeneration
        scheduleAddressBarAutoDockProbeAttempt(
            tabId = tabId,
            expectedUrl = expectedUrl,
            session = session,
            navigationGeneration = navigationGeneration,
            mode = if (requiresPageIme) {
                TextInputOcclusionProbeMode.FocusedTextInput
            } else {
                TextInputOcclusionProbeMode.AllEditors
            },
            completedRetryCount = 0,
            probeGeneration = probeGeneration,
            delayMillis = ADDRESS_BAR_AUTO_DOCK_PROBE_DELAY_MILLIS,
        )
    }

    private fun scheduleAddressBarAutoDockProbeAttempt(
        tabId: String,
        expectedUrl: String,
        session: AndroidBrowserEngineSessionPort,
        navigationGeneration: Int,
        mode: TextInputOcclusionProbeMode,
        completedRetryCount: Int,
        probeGeneration: Long,
        delayMillis: Long,
    ) {
        val probe = Runnable {
            if (addressBarAutoDockProbeGeneration != probeGeneration) return@Runnable
            pendingAddressBarAutoDockProbe = null
            val viewportRect = addressBarViewportRect
            val requiresPageIme = mode == TextInputOcclusionProbeMode.FocusedTextInput
            if (
                (requiresPageIme && !isPageImeVisible()) ||
                (!requiresPageIme && selectedTab.isLoading) ||
                !AddressBarAutoDockRules.shouldProbe(
                    dockingEnabled = isAddressBarDockingEnabled,
                    addressBarDocked = isAddressBarDocked,
                    selectedTabMatches = selectedTabId == tabId,
                    isHttpPage = true,
                    isPrivatePage = tabs.firstOrNull { tab -> tab.id == tabId }?.isIncognito !=
                        false,
                    hasViewportRect = viewportRect != null,
                    isBrowserVisible = isAddressBarAutoDockBrowserVisible(),
                    browserChromeOwnsIme = browserChromeOwnsIme,
                    manuallyUnparked = tabId in manuallyUnparkedAddressBarTabIds,
                )
            ) {
                cancelAddressBarAutoDockProbe()
                return@Runnable
            }
            val currentUrl = tabs.firstOrNull { tab -> tab.id == tabId }
                ?.url
                ?.let(BrowserUriPolicy::normalizeHttpUrl)
            val probeIsCurrent = AddressBarAutoDockRules.isProbeContextCurrent(
                dockingEnabled = isAddressBarDockingEnabled,
                addressBarDocked = isAddressBarDocked,
                selectedTabMatches = selectedTabId == tabId,
                sessionMatches = browserEngineSessions[tabId] === session,
                navigationMatches = navigationGenerations.getOrDefault(tabId, 0) ==
                    navigationGeneration,
                urlMatches = currentUrl == expectedUrl,
                viewportRectMatches = addressBarViewportRect == viewportRect,
                isPrivatePage = tabs.firstOrNull { tab -> tab.id == tabId }?.isIncognito != false,
                isBrowserVisible = isAddressBarAutoDockBrowserVisible(),
                browserChromeOwnsIme = browserChromeOwnsIme,
                manuallyUnparked = tabId in manuallyUnparkedAddressBarTabIds,
            )
            if (!probeIsCurrent) {
                cancelAddressBarAutoDockProbe()
                return@Runnable
            }
            session.probeTextInputOcclusion(
                viewportRect = requireNotNull(viewportRect),
                mode = mode,
            ) { result ->
                if (addressBarAutoDockProbeGeneration != probeGeneration) {
                    return@probeTextInputOcclusion
                }
                if (requiresPageIme && !isPageImeVisible()) {
                    cancelAddressBarAutoDockProbe()
                    return@probeTextInputOcclusion
                }
                val resultUrl = tabs.firstOrNull { tab -> tab.id == tabId }
                    ?.url
                    ?.let(BrowserUriPolicy::normalizeHttpUrl)
                val resultIsCurrent = AddressBarAutoDockRules.isProbeContextCurrent(
                    dockingEnabled = isAddressBarDockingEnabled,
                    addressBarDocked = isAddressBarDocked,
                    selectedTabMatches = selectedTabId == tabId,
                    sessionMatches = browserEngineSessions[tabId] === session,
                    navigationMatches = navigationGenerations.getOrDefault(tabId, 0) ==
                        navigationGeneration,
                    urlMatches = resultUrl == expectedUrl,
                    viewportRectMatches = addressBarViewportRect == viewportRect,
                    isPrivatePage = tabs.firstOrNull { tab -> tab.id == tabId }?.isIncognito !=
                        false,
                    isBrowserVisible = isAddressBarAutoDockBrowserVisible(),
                    browserChromeOwnsIme = browserChromeOwnsIme,
                    manuallyUnparked = tabId in manuallyUnparkedAddressBarTabIds,
                )
                if (!resultIsCurrent) {
                    cancelAddressBarAutoDockProbe()
                    return@probeTextInputOcclusion
                }
                if (result == TextInputOcclusionProbeResult.Occluded) {
                    updateAddressBarDocked(true)
                    autoParkedAddressBar = tabId to requireNotNull(viewportRect)
                    AppLogging.record(
                        if (mode == TextInputOcclusionProbeMode.FocusedTextInput) {
                            AppLogEvent.AddressBarAutoParkedForFocusedInput
                        } else {
                            AppLogEvent.AddressBarAutoParkedForVisibleControl
                        },
                    )
                    return@probeTextInputOcclusion
                }
                val retry = AddressBarAutoDockRules.nextProbeRetry(
                    mode = mode,
                    result = result,
                    completedRetryCount = completedRetryCount,
                )
                if (retry == null) {
                    cancelAddressBarAutoDockProbe()
                    return@probeTextInputOcclusion
                }
                scheduleAddressBarAutoDockProbeAttempt(
                    tabId = tabId,
                    expectedUrl = expectedUrl,
                    session = session,
                    navigationGeneration = navigationGeneration,
                    mode = retry.mode,
                    completedRetryCount = retry.completedRetryCount,
                    probeGeneration = probeGeneration,
                    delayMillis = retry.delayMillis,
                )
            }
        }
        pendingAddressBarAutoDockProbe = probe
        pendingAddressBarAutoDockTabId = tabId
        mainHandler.postDelayed(probe, delayMillis)
    }

    private fun cancelAddressBarAutoDockProbe(tabId: String? = null) {
        if (tabId != null && pendingAddressBarAutoDockTabId != tabId) return
        pendingAddressBarAutoDockProbe?.let(mainHandler::removeCallbacks)
        pendingAddressBarAutoDockProbe = null
        pendingAddressBarAutoDockTabId = null
        addressBarAutoDockProbeGeneration++
    }

    private fun isPageImeVisible(): Boolean = AddressBarAutoDockRules.shouldProbeForImeState(
        isImeVisible = lastWindowInsets?.isVisible(WindowInsetsCompat.Type.ime()) == true,
        browserChromeOwnsIme = browserChromeOwnsIme,
    )

    private fun handlePageTranslationEngineEvent(event: BrowserEngineEvent) {
        val attempt = pageTranslationAttempts[event.tabId] ?: return
        if (event.type == BrowserEngineEventType.Closed) {
            pageTranslationAttempts.remove(event.tabId)
            return
        }
        val currentTab = tabs.firstOrNull { tab -> tab.id == event.tabId } ?: run {
            pageTranslationAttempts.remove(event.tabId)
            return
        }
        val eventUrl = event.address ?: currentTab.url
        if (!PageTranslationRules.isProviderPage(attempt.provider, eventUrl)) {
            if (event.type == BrowserEngineEventType.NavigationStarted) {
                pageTranslationAttempts.remove(event.tabId)
            }
            return
        }
        if (
            PageTranslationRecoveryRules.isProviderFailure(
                provider = attempt.provider,
                url = eventUrl,
                navigationFailed = event.type == BrowserEngineEventType.NavigationFailed ||
                    event.type == BrowserEngineEventType.Crashed,
                httpStatusCode = event.httpStatusCode,
            ) || PageTranslationRecoveryRules.isRejectedEntryPage(
                provider = attempt.provider,
                url = eventUrl,
                navigationCommitted = event.type == BrowserEngineEventType.NavigationCommitted,
            )
        ) {
            reportPageTranslationFailure(
                attempt = attempt,
                failedUrl = eventUrl,
                navigationGeneration = navigationGenerations.getOrDefault(event.tabId, 0),
            )
            return
        }
        if (event.type != BrowserEngineEventType.NavigationCommitted ||
            !PageTranslationRules.isProviderResultPage(attempt.provider, eventUrl)
        ) return
        if (!PageTranslationRecoveryRules.shouldCheckResultContent(attempt.provider, eventUrl)) {
            pageTranslationAttempts.remove(event.tabId)
            return
        }
        schedulePageTranslationContentCheck(
            attempt = attempt,
            resultUrl = eventUrl,
            navigationGeneration = navigationGenerations.getOrDefault(event.tabId, 0),
        )
    }

    private fun schedulePageTranslationContentCheck(
        attempt: PageTranslationAttempt,
        resultUrl: String,
        navigationGeneration: Int,
        emptyChecksRemaining: Int = PAGE_TRANSLATION_EMPTY_CHECKS_REQUIRED,
        delayMillis: Long = PAGE_TRANSLATION_CONTENT_CHECK_DELAY_MILLIS,
    ) {
        val session = browserEngineSessions[attempt.tabId] ?: return
        mainHandler.postDelayed(
            {
                if (!isCurrentPageTranslationAttempt(
                        attempt = attempt,
                        resultUrl = resultUrl,
                        navigationGeneration = navigationGeneration,
                        session = session,
                    )
                ) return@postDelayed
                session.extractPageForReader { rawResult ->
                    if (!isCurrentPageTranslationAttempt(
                            attempt = attempt,
                            resultUrl = resultUrl,
                            navigationGeneration = navigationGeneration,
                            session = session,
                        )
                    ) return@extractPageForReader
                    when (
                        PageTranslationRecoveryRules.contentAction(
                            outcome = PageTranslationRecoveryRules.contentOutcome(rawResult),
                            emptyChecksRemaining = emptyChecksRemaining,
                        )
                    ) {
                        PageTranslationContentAction.ReportFailure -> {
                            reportPageTranslationFailure(
                                attempt = attempt,
                                failedUrl = resultUrl,
                                navigationGeneration = navigationGeneration,
                            )
                        }
                        PageTranslationContentAction.Retry -> {
                            schedulePageTranslationContentCheck(
                                attempt = attempt,
                                resultUrl = resultUrl,
                                navigationGeneration = navigationGeneration,
                                emptyChecksRemaining = emptyChecksRemaining - 1,
                                delayMillis = PAGE_TRANSLATION_CONTENT_RETRY_DELAY_MILLIS,
                            )
                        }
                        PageTranslationContentAction.Complete ->
                            pageTranslationAttempts.remove(attempt.tabId)
                    }
                }
            },
            delayMillis,
        )
    }

    private fun isCurrentPageTranslationAttempt(
        attempt: PageTranslationAttempt,
        resultUrl: String,
        navigationGeneration: Int,
        session: AndroidBrowserEngineSessionPort,
    ): Boolean {
        val tab = tabs.firstOrNull { candidate -> candidate.id == attempt.tabId } ?: return false
        return !destroyed &&
            pageTranslationAttempts[attempt.tabId] == attempt &&
            browserEngineSessions[attempt.tabId] === session &&
            navigationGenerations.getOrDefault(attempt.tabId, 0) == navigationGeneration &&
            BrowserUriPolicy.normalizeHttpUrl(tab.url) ==
            BrowserUriPolicy.normalizeHttpUrl(resultUrl)
    }

    private fun reportPageTranslationFailure(
        attempt: PageTranslationAttempt,
        failedUrl: String,
        navigationGeneration: Int,
    ) {
        if (pageTranslationAttempts.remove(attempt.tabId) != attempt) return
        pageTranslationRecoveryOfferSequence++
        pageTranslationRecoveryOffer = PageTranslationRecoveryOffer(
            token = pageTranslationRecoveryOfferSequence,
            tabId = attempt.tabId,
            sourceUrl = attempt.sourceUrl,
            failedUrl = failedUrl,
            provider = attempt.provider,
            navigationGeneration = navigationGeneration,
        )
    }

    private fun isCurrentPageTranslationRecoveryOffer(
        offer: PageTranslationRecoveryOffer,
    ): Boolean {
        val tab = tabs.firstOrNull { candidate -> candidate.id == offer.tabId } ?: return false
        return !destroyed &&
            selectedTabId == offer.tabId &&
            navigationGenerations.getOrDefault(offer.tabId, 0) == offer.navigationGeneration &&
            BrowserUriPolicy.normalizeHttpUrl(tab.url) ==
            BrowserUriPolicy.normalizeHttpUrl(offer.failedUrl)
    }

    private fun onGeckoTrailHistoryEvent(
        session: AndroidBrowserEngineSessionPort,
        event: GeckoCandyTrailHistoryEvent,
    ) {
        if (browserEngineSessions[event.tabId] !== session) return
        persistBrowserEngineSessionState(event.tabId, session)
        reconcileCandyTrailHistory(
            tabId = event.tabId,
            snapshot = event.snapshot,
            title = event.title,
        )
    }

    private fun reconcileCandyTrailHistory(
        tabId: String,
        snapshot: CandyTrailHistorySnapshot,
        title: String,
    ) {
        if (isSessionEphemeralTab(tabId)) return
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (snapshot.currentIndex !in snapshot.urls.indices) return
        val currentUrl = snapshot.urls[snapshot.currentIndex]
        if (tabId in suppressedCandyTrailTabIds) {
            if (currentUrl == pageUrls[tabId]) return
            suppressedCandyTrailTabIds.remove(tabId)
        }
        val pendingTargetNodeId = pendingCandyTrailTargets[tabId]?.takeIf { targetNodeId ->
            candyTrails[tabId]?.nodes?.any { node ->
                node.id == targetNodeId && node.url == currentUrl
            } == true
        }
        if (pendingTargetNodeId != null) {
            pendingCandyTrailTargets.remove(tabId)
        }
        val result = CandyTrailHistoryReconciler.reconcile(
            trail = candyTrails[tabId],
            tabId = tabId,
            previous = candyTrailHistoryBindings[tabId] ?: CandyTrailHistoryBinding(),
            snapshot = snapshot,
            title = title.ifBlank { tab.title },
            visitedAt = System.currentTimeMillis(),
            pendingTargetNodeId = pendingTargetNodeId,
        )
        candyTrailHistoryBindings[tabId] = result.binding
        setCandyTrail(tab, result.trail)
    }

    private fun refineGeckoCandyTrailTitle(
        tabId: String,
        url: String,
        title: String,
        refreshVisitTime: Boolean = false,
    ) {
        if (title.isBlank() || isSessionEphemeralTab(tabId)) return
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId } ?: return
        if (isSyncedProfile(tab.profileId)) return
        val trail = candyTrails[tabId] ?: return
        val refined = CandyTrailHistoryReconciler.refineCurrentTitle(
            trail = trail,
            url = url,
            title = title,
            visitedAt = System.currentTimeMillis(),
            refreshVisitTime = refreshVisitTime,
        )
        if (refined == trail) return
        setCandyTrail(
            tab,
            refined,
        )
    }

    private fun closeBrowserEngineSession(tabId: String) {
        stoppedBrowserEngineNavigations.remove(tabId)
        if (tabId in browserEngineSessions) {
            recordSessionDiagnostic(BrowserSessionDiagnostics.Event.Closed, tabId)
        }
        cancelPendingMemorySessionCheck(tabId)
        cancelPendingPopupTimeout(tabId)
        releaseDownloadChoicesForSource(tabId)
        nativePopupSessions.remove(tabId)
        linkedNativePopupOpeners.remove(tabId)
        pendingNativePopupNavigations.remove(tabId)
        removePendingInitialBrowserEngineNavigation(tabId)
        cancelPendingAutomaticExternalAppRequest(tabId)
        browserEngineNavigationRequestGenerations.remove(tabId)
        browserEngineDocumentGenerations.remove(tabId)
        manuallyUnparkedAddressBarTabIds.remove(tabId)
        autoDeAmpReplacementGuards.remove(tabId)
        pendingBrowserEngineLoadRequests.remove(tabId)
        invalidateMedia3OwnerFor(tabId)
        cancelAddressBarAutoDockProbe(tabId)
        cancelPendingGeckoPreviewCapture(tabId)
        pageTranslationAttempts.remove(tabId)
        if (geckoMediaPresentation?.tabId == tabId) clearGeckoMediaPresentation()
        geckoMediaStates.remove(tabId)
        inlineMediaPlayerReadyTabIds.remove(tabId)
        browserEngineContentFullscreenTabIds.remove(tabId)
        val closingBindings = geckoViewBindings.entries
            .filter { (_, binding) -> binding.tabId == tabId }
        closingBindings.forEach { (host, _) -> geckoViewBindings.remove(host) }
        closingBindings.forEach { (_, binding) ->
            releaseGeckoView(binding.session, binding.view)
            (binding.view.parent as? ViewGroup)?.removeView(binding.view)
        }
        browserEngineSessions.remove(tabId)?.let { session ->
            if (findInPageSession?.geckoSession === session) closeFindInPage()
            browserEngineMediaSessionIds.remove(session)
            persistBrowserEngineSessionState(tabId, session)
            session.execute(BrowserEngineCommands.close())
        }
        geckoFileUploadStager.release(tabId)
    }

    private fun persistBrowserEngineSessionState(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
    ) {
        if (capsuleWindowSessionInvalidated) return
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId }
        if (
            tab == null ||
            tab.url == BLANK_URL ||
            tab.isIncognito ||
            isSessionEphemeralTab(tabId) ||
            isSyncedProfile(tab.profileId)
        ) {
            geckoSessionStateStore.delete(tabId)
            webViewStateRepository.delete(tabId)
            return
        }
        if (!usesGeckoEngine) {
            session.platformViewStateSnapshot()?.let { state ->
                webViewStateRepository.save(tabId, state)
            }
            return
        }
        val snapshot = GeckoSessionStateSnapshotRules.forPersistence(
            tabId = tab.id,
            profileId = tab.profileId,
            isPrivate = false,
            encodedState = session.sessionStateSnapshot(),
        ) ?: return
        geckoSessionStateStore.save(snapshot)
    }

    private fun onBrowserEngineScroll(
        tabId: String,
        rendererIsCurrent: Boolean,
        event: BrowserEngineScrollEvent,
    ) {
        if (
            !BrowserChromeScrollRules.accepts(
                eventTabId = tabId,
                selectedTabId = selectedTabId,
                tabExists = activeTabs.any { tab -> tab.id == tabId },
                rendererIsCurrent = rendererIsCurrent,
                destroyed = destroyed,
            )
        ) return
        val density = activity.resources.displayMetrics.density
        val previousScroll = browserChromeScrollStates[tabId] ?: BrowserChromeScrollState()
        val update = BrowserChromeScrollRules.update(
            state = previousScroll,
            event = event,
            collapseThresholdPx = BOTTOM_BAR_COLLAPSE_THRESHOLD_DP * density,
            expandThresholdPx = BOTTOM_BAR_EXPAND_THRESHOLD_DP * density,
        )
        browserChromeScrollStates[tabId] = update.state
        if (update.compact == false) restoreAutoParkedAddressBar(tabId)
        if (isAddressBarAutomaticallyParked) scheduleAutoParkedAddressBarProbe(350L)
        if (isAddressBarSwipeModeEnabled) return
        update.compact?.let { compact ->
            // The redundant scroll-at-top callbacks after navigation are not a reveal gesture.
            if (event.scrollYPx.coerceAtLeast(0) != (previousScroll.previousScrollYPx ?: 0)) {
                compactAddressBarAfterLoadTabId = null
            }
            if (bottomBarCompactStates[tabId] != compact) {
                bottomBarCompactStates[tabId] = compact
            }
        }
    }

    private fun restoreAutoParkedAddressBar(tabId: String) {
        val parked = autoParkedAddressBar?.takeIf { it.first == tabId } ?: return
        if (!isAddressBarDocked || autoParkRestoreProbePending) return
        val session = browserEngineSessions[tabId] ?: return
        autoParkRestoreProbePending = true
        mainHandler.postDelayed({
            if (autoParkedAddressBar !== parked) return@postDelayed
            session.probeTextInputOcclusion(parked.second, TextInputOcclusionProbeMode.AllEditors) { result ->
                if (autoParkedAddressBar !== parked) return@probeTextInputOcclusion
                autoParkRestoreProbePending = false
                if (
                    result != TextInputOcclusionProbeResult.Occluded &&
                    selectedTabId == tabId &&
                    browserEngineSessions[tabId] === session &&
                    isAddressBarDocked &&
                    isAddressBarAutoDockBrowserVisible()
                ) {
                    setAddressBarDockPlacement(null, manualRestoration = false)
                }
            }
        }, 150L)
    }

    private fun onBrowserEngineScrollBarRefresh(
        tabId: String,
        rendererIsCurrent: Boolean,
    ) {
        if (!isScrollBarEnabled) return
        if (
            !BrowserChromeScrollRules.accepts(
                eventTabId = tabId,
                selectedTabId = selectedTabId,
                tabExists = activeTabs.any { tab -> tab.id == tabId },
                rendererIsCurrent = rendererIsCurrent,
                destroyed = destroyed,
            )
        ) return
        scrollBarRefreshNonce++
    }

    private fun resetBrowserChromeScroll(tabId: String) {
        if (compactAddressBarAfterLoadTabId == tabId) compactAddressBarAfterLoadTabId = null
        browserChromeScrollStates.remove(tabId)
        bottomBarCompactStates[tabId] = false
        if (tabId == selectedTabId) scrollBarRefreshNonce++
    }

    private fun markResidentSessionAccess(tabId: String) {
        if (tabId !in browserEngineSessions) return
        residentSessionAccessSequence++
        residentSessionAccessOrder[tabId] = residentSessionAccessSequence
        residentSessionLastAccessElapsedRealtime[tabId] = SystemClock.elapsedRealtime()
        scheduleForegroundMemoryTrim()
    }

    private fun scheduleResidentSessionTrim() {
        if (residentSessionTrimScheduled || destroyed) return
        residentSessionTrimScheduled = true
        mainHandler.post {
            residentSessionTrimScheduled = false
            if (!destroyed) trimResidentSessions()
        }
    }

    private fun trimResidentSessions() {
        if (isAppInBackground && backgroundSessionBudgetApplied) {
            trimBackgroundResidentSessions()
            return
        }
        residentSessionAccessOrder.keys.retainAll(browserEngineSessions.keys)
        val evictionIds = BrowserSessionResidencyRules.evictionOrder(
            residentTabIds = browserEngineSessions.keys,
            accessOrder = residentSessionAccessOrder,
            protectedTabIds = protectedResidentTabIds(),
            limit = residentTabLimit,
        )
        if (evictionIds.isEmpty()) return
        evictionIds.forEach { tabId ->
            recordSessionDiagnostic(BrowserSessionDiagnostics.Event.CapacityEviction, tabId)
            evictResidentSession(tabId)
        }
        engineViewRevision++
    }

    private fun protectedResidentTabIds(
        includeSelected: Boolean = true,
        includePreviews: Boolean = true,
    ): Set<String> = buildSet {
        if (includeSelected) selectedTabId.takeIf(String::isNotBlank)?.let(::add)
        geckoMediaPresentation?.tabId?.let(::add)
        pictureInPictureOwnerTabId?.let(::add)
        media3CapturedOwner?.takeIf(::isCurrentMedia3Owner)?.tabId?.let(::add)
        media3BackgroundOwner?.takeIf(::isCurrentMedia3Owner)?.tabId?.let(::add)
        geckoMediaStates.filterValues { state -> state.isPlaying }.keys.forEach(::add)
        browserEngineSessions.filterValues { it.hasActiveDownload() }.keys.forEach(::add)
        pendingPermissionAccess?.identity?.tabId?.let(::add)
        pendingHttpAuthChallenge?.tabId?.let(::add)
        pendingFileChooser?.identity?.tabId?.let(::add)
        if (includePreviews) addAll(pendingGeckoPreviewCaptures.keys)
        addAll(transientPopupTabIds)
        addAll(activeFederatedLoginFlowTabIds())
        blockedPopupOffer?.popupTabId?.let(::add)
        pendingPopupNavigations.forEach { (popupTabId, pending) ->
            add(popupTabId)
            add(pending.openerTabId)
        }
        pendingPopunderNavigations.values.forEach { pending ->
            add(pending.openerTabId)
            add(pending.popupTabId)
        }
        browserEngineSessions.keys.filterTo(this) { tabId -> hasPermissionActivity(tabId) }
    }

    private fun evictResidentSession(tabId: String) {
        if (tabId !in browserEngineSessions) return
        closeBrowserEngineSession(tabId)
        residentSessionAccessOrder.remove(tabId)
        residentSessionLastAccessElapsedRealtime.remove(tabId)
        updateTab(tabId) { it.copy(isLoading = false) }
    }

    private fun recordSessionDiagnostic(event: BrowserSessionDiagnostics.Event, tabId: String) {
        BrowserSessionDiagnostics.record(
            event = event,
            session = browserEngineSessions[tabId],
            selected = tabId == selectedTabId,
            inBackground = isAppInBackground,
            residentCount = browserEngineSessions.size,
            privateBrowsing = tabs.any(BrowserTab::isIncognito),
        )
    }

    private fun activeCapsuleForTab(tabId: String): SiteCapsule? = activeSiteCapsule
        ?.takeIf { activeCapsuleTabId == tabId && selectedTabId == tabId }

    private fun openCapsuleTargetInFullCandy(tabId: String, targetUrl: String) {
        val capsule = activeCapsuleForTab(tabId) ?: return
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId } ?: return
        val transition = CapsuleFullCandyTransitionRules.resolve(
            capsule = capsule,
            activeCapsuleTabId = activeCapsuleTabId,
            selectedTabId = selectedTabId,
            selectedProfileId = tab.profileId,
            selectedTabIsPrivate = tab.isIncognito,
            targetUrl = targetUrl,
        ) as? CapsuleFullCandyTransition.OpenTargetInNewTab ?: return
        if (capsuleWindowId != null) {
            CapsuleWindowLauncher.openInBrowser(activity, capsule, transition.targetUrl)
            return
        }
        leaveSiteCapsule()
        val previousTabId = selectedTabId
        if (createTab(transition.targetUrl, isIncognito = false) == previousTabId) {
            submitAddress(transition.targetUrl)
        }
    }

    private fun openUserScriptTab(request: UserScriptOpenTabRequest) {
        val sourceTab = tabs.firstOrNull { tab -> tab.id == request.tabId } ?: return
        if (
            sourceTab.isIncognito ||
            sourceTab.profileId != activeProfileId ||
            browserEngineSessions[sourceTab.id] == null ||
            userScripts.none { script ->
                script.id == request.scriptId &&
                    script.enabled &&
                    UserScriptGrant.OpenInTab in script.grants
            }
        ) return
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(request.url) ?: return
        if (request.active) {
            createTab(
                initialUrl = safeUrl,
                isIncognito = false,
                openerTabId = sourceTab.id,
            )
        } else {
            createBackgroundTab(
                initialUrl = safeUrl,
                openerTabId = sourceTab.id,
                isIncognito = false,
            )
        }
    }

    fun playActiveMedia() {
        if (isInPictureInPicture) {
            pictureInPicturePlaybackExpected = true
            resumePictureInPicturePlayback()
        } else {
            activeMediaCommandSession()?.executeMediaCommand(GeckoMediaCommand.Play)
        }
    }

    fun pauseActiveMedia() {
        pictureInPicturePlaybackExpected = false
        pictureInPicturePlaybackRetryGeneration++
        activeMediaCommandSession()?.let { session ->
            session.setPictureInPicturePlaybackExpected(false)
            session.executeMediaCommand(GeckoMediaCommand.Pause)
        }
    }

    fun stopActiveMedia() {
        pictureInPicturePlaybackExpected = false
        pictureInPicturePlaybackRetryGeneration++
        activeMediaCommandSession()?.let { session ->
            session.setPictureInPicturePlaybackExpected(false)
            session.executeMediaCommand(GeckoMediaCommand.Stop)
        }
    }

    fun seekActiveMedia(positionMillis: Long) {
        activeMediaCommandSession()?.seekMedia(positionMillis.coerceAtLeast(0L))
    }

    private fun activeMediaCommandSession(): AndroidBrowserEngineSessionPort? {
        val pictureInPictureTabId = pictureInPictureOwnerTabId
            ?.takeIf { isInPictureInPicture || pictureInPictureTransitionPending }
        return browserEngineSessions[pictureInPictureTabId ?: selectedTabId]
    }

    private fun media3OwnerFor(tabId: String): GeckoMediaPlaybackOwner? {
        val session = browserEngineSessions[tabId] ?: return null
        val navigationGeneration = navigationGenerations[tabId] ?: return null
        val engineSessionId = browserEngineMediaSessionIds.identityFor(session)
        return GeckoMediaPlaybackOwner(tabId, engineSessionId, navigationGeneration)
    }

    private fun isCurrentMedia3Owner(owner: GeckoMediaPlaybackOwner): Boolean =
        media3OwnerFor(owner.tabId) == owner &&
            tabs.firstOrNull { tab -> tab.id == owner.tabId }?.let { tab ->
                !tab.isIncognito && tab.profileId !in lockedProfileIds
            } == true &&
            !AppDataTransferLock.isActive(activity) &&
            !GuestBubbleSessionStore(activity).isLocked()

    private fun invalidateMedia3OwnerFor(
        tabId: String,
        replaceForNavigation: Boolean = false,
    ) {
        if (!BrowserMedia3OwnerInvalidationRules.matches(
                capturedOwner = media3CapturedOwner,
                backgroundOwner = media3BackgroundOwner,
                tabId = tabId,
            )
        ) {
            BrowserMediaLifecycleTrace.record(
                source = "BrowserController.invalidateMedia3OwnerFor",
                action = "ignored:no-matching-owner",
            )
            return
        }
        val invalidatedOwner = media3CapturedOwner ?: media3BackgroundOwner
        // A PiP publication can retain a second, preempted background owner. Once either owner
        // becomes stale, discard the complete handoff so neither can receive a later transport.
        media3CapturedOwner = null
        media3BackgroundOwner = null
        media3PictureInPictureActive = false
        media3PictureInPictureRestorePending = false
        if (replaceForNavigation && geckoMediaStates[tabId]?.isActive == true) {
            media3InvalidationPending = false
            media3NavigationReplacePending = true
            BrowserMediaLifecycleTrace.record(
                source = "BrowserController.invalidateMedia3OwnerFor",
                action = "replace:same-document-navigation",
                owner = invalidatedOwner,
            )
        } else {
            media3NavigationReplacePending = false
            media3InvalidationPending = true
            BrowserMediaLifecycleTrace.record(
                source = "BrowserController.invalidateMedia3OwnerFor",
                action = "clear:owner-invalidated",
                owner = invalidatedOwner,
            )
        }
        notifyMediaStateChanged()
    }
    private fun presentationTabId(): String? =
        geckoMediaPresentation?.tabId

    private fun presentationIsPrivate(): Boolean? = presentationTabId()?.let { tabId ->
        tabs.firstOrNull { it.id == tabId }?.isIncognito
    }

    private fun beginPermissionAccess(
        identity: PermissionRequestIdentity,
        site: PermissionSiteKey,
        requested: Set<SitePermission>,
        kind: PendingPermissionKind,
        requestToken: Any,
        onPromptShown: (() -> Unit)? = null,
        grant: (Set<SitePermission>) -> Unit,
        deny: () -> Unit,
    ) {
        val matrix = PermissionRequestRules.decisions(
            permissions = requested,
            decisionFor = { permission ->
                permissionRepository.decision(site, permission, identity.isPrivate)
            },
            allowedForSession = { permission ->
                permissionRepository.isAllowedForSession(site, permission, identity.isPrivate)
            },
        )
        val promptId = if (matrix.pending.isEmpty()) null else ++permissionPromptSequence
        val pending = PendingPermissionAccess(
            identity = identity,
            site = site,
            requested = requested,
            allowed = matrix.allowed,
            prompted = matrix.pending,
            kind = kind,
            requestToken = requestToken,
            onPromptShown = onPromptShown,
            promptId = promptId,
            awaitingRuntime = false,
            delivery = PermissionResponseDelivery(grant, deny),
        )
        pendingPermissionAccess = pending
        permissionRevision++
        if (promptId != null) {
            permissionPrompt = PermissionPrompt(
                id = promptId,
                tabId = identity.tabId,
                site = site,
                permissions = matrix.pending,
                isPrivate = identity.isPrivate,
            )
        } else {
            continuePermissionAccess(pending)
        }
    }

    private fun continuePermissionAccess(pending: PendingPermissionAccess) {
        if (!isPermissionRequestCurrent(
                pending.identity,
                requireResumed = !pending.awaitingRuntime,
            )
        ) {
            cancelPendingPermissionAccess(pending.identity.tabId)
            return
        }
        pendingPermissionAccess = pending
        val missingRuntimePermissions = pending.allowed.flatMapTo(linkedSetOf()) { permission ->
            if (hasRuntimePermissionFor(permission)) emptySet()
            else permission.runtimePermissions.filterNot(::hasRuntimePermission)
        }
        if (missingRuntimePermissions.isEmpty()) {
            finishPermissionAccess(pending, pending.allowed)
            return
        }
        pendingPermissionAccess = pending.copy(awaitingRuntime = true)
        permissionRevision++
        runCatching { requestRuntimePermissions(missingRuntimePermissions) }
            .onFailure { cancelPendingPermissionAccess(pending.identity.tabId) }
    }

    private fun finishPermissionAccess(
        pending: PendingPermissionAccess,
        granted: Set<SitePermission>,
    ) {
        if (pendingPermissionAccess?.requestToken !== pending.requestToken) return
        if (!isPermissionRequestCurrent(
                pending.identity,
                requireResumed = !pending.awaitingRuntime,
            )
        ) {
            cancelPendingPermissionAccess(pending.identity.tabId)
            return
        }
        pendingPermissionAccess = null
        permissionPrompt = null
        if (
            SitePermission.Notifications in pending.allowed &&
            SitePermission.Notifications !in granted
        ) {
            permissionRepository.setDecision(
                pending.site,
                SitePermission.Notifications,
                SitePermissionDecision.Block,
                pending.identity.isPrivate,
            )
            browserEngineSessions[pending.identity.tabId]?.setNotificationPermission(
                pending.site.origin,
                SitePermissionDecision.Block,
            )
        }
        if (granted.isEmpty()) {
            runCatching { pending.delivery.deny() }
        } else {
            runCatching { pending.delivery.grant(granted) }
                .onSuccess {
                    activePermissions.record(pending.requestToken, ActivePermissionGrant(
                        tabId = pending.identity.tabId,
                        site = pending.site,
                        permissions = granted,
                    ))
                }
                .onFailure { activePermissions.drop(pending.requestToken) }
        }
        permissionRevision++
        scheduleResidentSessionTrim()
    }

    private fun cancelPendingPermissionAccess(tabId: String? = null) {
        val pending = pendingPermissionAccess ?: return
        if (tabId != null && pending.identity.tabId != tabId) return
        pendingPermissionAccess = null
        permissionPrompt = null
        runCatching { pending.delivery.deny() }
        permissionRevision++
        scheduleResidentSessionTrim()
    }

    private fun cancelPendingHttpAuthChallenge(
        tabId: String? = null,
    ) {
        val pending = pendingHttpAuthChallenge ?: return
        if (tabId != null && pending.tabId != tabId) return
        pendingHttpAuthChallenge = null
        httpAuthPrompt = null
        runCatching(pending.dismiss)
        scheduleResidentSessionTrim()
    }

    private fun isHttpAuthChallengeCurrent(pending: PendingHttpAuthChallenge): Boolean =
        !destroyed &&
            isActivityResumed &&
            selectedTabId == pending.tabId &&
            (
                pending.geckoSession?.let { session ->
                    browserEngineSessions[pending.tabId] === session
                } ?: true
            ) &&
            tabs.any { tab -> tab.id == pending.tabId } &&
            navigationGenerations[pending.tabId] == pending.navigationGeneration

    private fun cancelPendingWebPrompt(tabId: String? = null) {
        val pending = pendingWebPrompt ?: return
        if (tabId != null && pending.tabId != tabId) return
        pendingWebPrompt = null
        webPrompt = null
        runCatching(pending.response::dismiss)
    }

    private fun isWebPromptCurrent(pending: PendingWebPrompt): Boolean =
        !destroyed &&
            isActivityResumed &&
            selectedTabId == pending.tabId &&
            browserEngineSessions[pending.tabId] === pending.session &&
            navigationGenerations[pending.tabId] == pending.navigationGeneration

    private fun dropCanceledPermissionAccess(requestToken: Any) {
        val pending = pendingPermissionAccess ?: return
        if (pending.requestToken !== requestToken) return
        pendingPermissionAccess = null
        permissionPrompt = null
        pending.delivery.drop()
        permissionRevision++
        scheduleResidentSessionTrim()
    }

    private fun clearPermissionActivity(tabId: String) {
        cancelPendingPermissionAccess(tabId)
        pendingGeckoAndroidPermissionRequest
            ?.takeIf { pending -> pending.tabId == tabId }
            ?.let { pending ->
                pendingGeckoAndroidPermissionRequest = null
                pending.request.response.complete(false)
            }
        cancelPendingFileChooser(tabId)
        cancelPendingHttpAuthChallenge(tabId)
        cancelPendingWebPrompt(tabId)
        removeActivePermissionsForTab(tabId)
    }

    private fun removeActivePermissionsForTab(tabId: String) {
        val removed = activePermissions.dropTab(tabId)
        if (removed) {
            permissionRevision++
            scheduleResidentSessionTrim()
        }
    }

    private fun permissionRequestIdentity(
        tabId: String,
        normalizedOrigin: String?,
    ): PermissionRequestIdentity? {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return null
        val origin = normalizedOrigin ?: return null
        val generation = navigationGenerations[tabId] ?: return null
        return PermissionRequestIdentity(
            tabId = tabId,
            profileId = tab.profileId,
            origin = origin,
            navigationGeneration = generation,
            isPrivate = tab.isIncognito,
        )
    }

    private fun isPermissionRequestCurrent(
        identity: PermissionRequestIdentity,
        requireResumed: Boolean = true,
    ): Boolean {
        val tab = tabs.firstOrNull { it.id == identity.tabId }
        val currentOrigin = PermissionOrigin.normalize(
            pageUrls[identity.tabId] ?: tab?.url,
        )
        return PermissionRequestRules.isCurrent(
            identity,
            PermissionRequestState(
                tabId = identity.tabId,
                profileId = tab?.profileId.orEmpty(),
                topLevelOrigin = currentOrigin,
                navigationGeneration = navigationGenerations[identity.tabId],
                isPrivate = tab?.isIncognito ?: false,
                isSelected = selectedTabId == identity.tabId,
                isActivityResumed = if (requireResumed) {
                    isActivityResumed && !destroyed
                } else {
                    isActivityStarted && !destroyed
                },
                tabExists = tab != null &&
                    (browserEngineSessions[identity.tabId] != null),
            ),
        )
    }

    private fun hasRuntimePermission(permission: String): Boolean =
        permission == Manifest.permission.POST_NOTIFICATIONS &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED

    private fun hasRuntimePermissionFor(permission: SitePermission): Boolean = when (permission) {
        SitePermission.Location -> permission.runtimePermissions.any(::hasRuntimePermission)
        else -> permission.runtimePermissions.all(::hasRuntimePermission)
    }

    private fun isSafeFileChooserResult(uri: Uri, acceptTypes: Array<String>): Boolean {
        val authority = uri.authority?.lowercase() ?: return false
        val ownPackage = activity.packageName.lowercase()
        if (authority == ownPackage || authority.startsWith("$ownPackage.")) return false
        val resolver = activity.contentResolver
        val mimeType = runCatching { resolver.getType(uri) }.getOrNull()
        if (!FileChooserRules.acceptsMimeType(mimeType, acceptTypes)) return false
        return runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    private fun isFileChooserCurrent(identity: FileChooserIdentity): Boolean =
        FileChooserRules.isCurrent(
            identity,
            FileChooserState(
                selectedTabId = selectedTabId,
                navigationGeneration = navigationGenerations[identity.tabId],
                tabExists = tabs.any { it.id == identity.tabId } &&
                    (
                        pendingFileChooser?.geckoSession?.let { session ->
                            browserEngineSessions[identity.tabId] === session
                        } ?: (browserEngineSessions[identity.tabId] != null)
                    ),
                isActivityResumed = isActivityStarted && !destroyed,
            ),
        )

    private fun cancelPendingFileChooser(tabId: String? = null) {
        val pending = pendingFileChooser ?: return
        if (tabId != null && pending.identity.tabId != tabId) return
        pendingFileChooser = null
        finalizeFileCapture(pending.captureOutput, keep = false)
        pending.delivery.complete(null)
        scheduleResidentSessionTrim()
    }

    private fun createFileCaptureOutput(action: String): FileCaptureOutput? {
        val isVideo = action == MediaStore.ACTION_VIDEO_CAPTURE
        val mimeType = if (isVideo) "video/mp4" else "image/jpeg"
        val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val name = "candy-capture-${System.currentTimeMillis()}.${if (isVideo) "mp4" else "jpg"}"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching { activity.contentResolver.insert(collection, values) }.getOrNull()
            ?: return null
        return FileCaptureOutput(uri = uri, mimeType = mimeType)
    }

    private fun finalizeFileCapture(output: FileCaptureOutput?, keep: Boolean) {
        output ?: return
        runCatching {
            if (keep) {
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    .let { values -> activity.contentResolver.update(output.uri, values, null, null) }
            } else {
                activity.contentResolver.delete(output.uri, null, null)
            }
        }
    }

    private fun publishFullscreenVideoState() {
        val presentation = geckoMediaPresentation
        fullscreenVideoSourceRevision++
        fullscreenVideoState = presentation?.let {
            FullscreenVideoState(
                tabId = it.tabId,
                minimizedByUser = it.minimizedByUser,
                sourceRevision = fullscreenVideoSourceRevision,
                source = FullscreenVideoSource.GeckoView,
                host = if (it.minimizedByUser || it.tabId != selectedTabId) {
                    FullscreenVideoHost.Overlay
                } else {
                    FullscreenVideoHost.BrowserViewport
                },
            )
        }
        scheduleResidentSessionTrim()
    }

    private fun isQuarantinedPopup(tabId: String): Boolean =
        blockedPopupOffer?.popupTabId == tabId

    private fun discardTransientPopup(tabId: String) {
        val index = tabs.indexOfFirst { tab -> tab.id == tabId }
        if (index < 0) {
            transientPopupTabIds.remove(tabId)
            federatedLoginPopupTabIds.remove(tabId)
            federatedLoginCompatibilityTabIds.remove(tabId)
            return
        }
        removeTabResources(tabId)
        tabs.removeAt(index)
    }

    private fun handlePendingPopupNavigation(
        tabId: String,
        view: AndroidBrowserEngineSessionPort,
        targetUrl: String,
    ): PopupNavigationDecision {
        val pending = pendingPopupNavigations[tabId]
            ?: return PopupNavigationDecision.Allow
        if (
            isFederatedLoginCompatibilityEnabled(pending.openerTabId, pending.openerUrl) &&
            FederatedLoginRules.isProviderNavigation(targetUrl)
        ) {
            federatedLoginPopupTabIds += tabId
        }
        val decision = PopupNavigationRules.decide(
            pending = pending,
            targetUrl = targetUrl,
            blockerEnabled = false,
            filterDecision = { _, _ -> PopupFilterDecision.NoMatch },
        )
        if (decision == PopupNavigationDecision.KeepPending) return decision
        if (decision != PopupNavigationDecision.AllowSameSite) {
            pendingPopupNavigations.remove(tabId)
            cancelPendingPopupTimeout(tabId)
            scheduleResidentSessionTrim()
        }
        if (decision == PopupNavigationDecision.AllowSameSite) {
            recordPopunderChildNavigation(pending, tabId, targetUrl)
            promoteTransientPopup(pending, tabId, targetUrl)
        } else if (decision == PopupNavigationDecision.Allow ||
            decision == PopupNavigationDecision.AllowListed
        ) {
            if (decision == PopupNavigationDecision.AllowListed) {
                pendingPopunderNavigations[pending.openerTabId]
                    ?.takeIf { candidate -> candidate.popupTabId == tabId }
                    ?.let { candidate ->
                        pendingPopunderNavigations.remove(candidate.openerTabId)
                        scheduleResidentSessionTrim()
                    }
            } else {
                recordPopunderChildNavigation(pending, tabId, targetUrl)
            }
            promoteTransientPopup(pending, tabId, targetUrl)
        } else if (decision == PopupNavigationDecision.BlockListed) {
            view.execute(BrowserEngineCommands.stop())
            mainHandler.post {
                if (!destroyed && browserEngineSessions[tabId] === view) closeTab(tabId)
            }
        } else if (decision == PopupNavigationDecision.BlockCrossSite) {
            view.execute(BrowserEngineCommands.stop())
            transientPopupTabIds += tabId
            offerBlockedPopup(tabId, targetUrl)
            if (selectedTabId == tabId && tabs.any { tab -> tab.id == pending.openerTabId }) {
                selectTab(pending.openerTabId)
            }
            persist()
        }
        return decision
    }

    private fun promoteTransientPopup(pending: PendingPopupNavigation, tabId: String, targetUrl: String) {
        if (!transientPopupTabIds.remove(tabId)) return
        // An accepted real native link can still hand off to Android; create a stack only
        // after a successful web commit. Blank allocation and explicit app fallbacks do not opt in.
        val linkedSession = nativePopupSessions[tabId]
        val linkedUrl = BrowserUriPolicy.normalizeHttpUrl(targetUrl)
        if (
            autoCreateLinkStacksEnabled &&
            linkedSession != null &&
            linkedUrl != null &&
            BrowserUriPolicy.normalizeHttpUrl(pending.openerUrl) != null &&
            !FederatedLoginRules.isProviderNavigation(linkedUrl)
        ) {
            linkedNativePopupOpeners[tabId] = LinkedNativePopup(
                opener = pending,
                session = linkedSession,
                targetUrl = linkedUrl,
                acceptedAtElapsedRealtime = SystemClock.elapsedRealtime(),
            )
        }
        scheduleResidentSessionTrim()
        val selectedTabIdAtPromotion = selectedTabId
        val activeProfileIdAtPromotion = activeProfileId
        val selectedUrlAtPromotion = tabs.firstOrNull { it.id == selectedTabId }?.url
        val previewSessionIdAtPromotion = externalLinkPreviewState?.sessionId
        captureVisiblePreview(
            tabId = pending.openerTabId,
            onComplete = {
                if (!destroyed &&
                    selectedTabId == selectedTabIdAtPromotion &&
                    activeProfileId == activeProfileIdAtPromotion &&
                    tabs.firstOrNull { it.id == selectedTabId }?.url == selectedUrlAtPromotion &&
                    externalLinkPreviewState?.sessionId == previewSessionIdAtPromotion &&
                    tabId !in transientPopupTabIds &&
                    !isQuarantinedPopup(tabId) &&
                    tabs.any { tab -> tab.id == tabId }
                ) {
                    leaveSiteCapsule()
                    selectTab(tabId)
                }
            },
            acceptAfterDeparture = true,
        )
        persist()
    }

    private fun offerBlockedPopup(tabId: String, targetUrl: String) {
        blockedPopupOffer?.let { previous ->
            blockedPopupOffer = null
            if (previous.popupTabId != tabId) closeTab(previous.popupTabId)
        }
        blockedPopupSequence++
        blockedPopupOffer = BlockedPopupOffer(
            token = blockedPopupSequence,
            popupTabId = tabId,
            targetUrl = targetUrl,
        )
    }

    private fun recordPopunderChildNavigation(
        popup: PendingPopupNavigation,
        popupTabId: String,
        targetUrl: String,
    ) {
        val candidate = pendingPopunderNavigations[popup.openerTabId]
            ?.takeIf { it.popupTabId == popupTabId }
            ?: return
        evaluatePopunder(
            PopunderNavigationRules.withChildUrl(candidate, targetUrl),
            openerView = browserEngineSessions[popup.openerTabId],
        )
    }

    private fun handlePendingPopunderOpenerNavigation(
        openerTabId: String,
        openerView: AndroidBrowserEngineSessionPort,
        targetUrl: String,
    ): Boolean {
        val candidate = pendingPopunderNavigations[openerTabId] ?: return false
        return evaluatePopunder(
            PopunderNavigationRules.withOpenerTarget(candidate, targetUrl),
            openerView = openerView,
        )
    }

    private fun evaluatePopunder(
        candidate: PendingPopunderNavigation,
        openerView: AndroidBrowserEngineSessionPort?,
    ): Boolean {
        val decision = PopunderNavigationRules.decide(
            pending = candidate,
            nowMillis = SystemClock.elapsedRealtime(),
            blockerEnabled = false,
            filterDecision = { _, _ -> PopupFilterDecision.NoMatch },
        )
        if (decision == PopunderNavigationDecision.KeepPending) {
            pendingPopunderNavigations[candidate.openerTabId] = candidate
            return false
        }
        if (pendingPopunderNavigations[candidate.openerTabId]?.popupTabId == candidate.popupTabId) {
            pendingPopunderNavigations.remove(candidate.openerTabId)
            scheduleResidentSessionTrim()
        }
        if (decision != PopunderNavigationDecision.Block) return false
        openerView?.execute(BrowserEngineCommands.stop())
        mainHandler.post {
            if (destroyed || tabs.none { tab -> tab.id == candidate.popupTabId }) return@post
            transientPopupTabIds.remove(candidate.popupTabId)
            val child = tabs.first { tab -> tab.id == candidate.popupTabId }
            if (child.profileId != activeProfileId && profilesEnabled &&
                !selectProfile(child.profileId)
            ) {
                return@post
            }
            selectTab(candidate.popupTabId)
            val opener = tabs.firstOrNull { tab -> tab.id == candidate.openerTabId }
            if (opener?.isPinned == true) {
                openerView?.let { view ->
                    updateTab(opener.id) { tab ->
                        tab.copy(
                            url = candidate.originalOpenerUrl,
                            isLoading = true,
                            progress = 0,
                            error = null,
                            failureKind = null,
                            httpStatusCode = null,
                        )
                    }
                    loadGeckoWithPrivacy(opener.id, view, candidate.originalOpenerUrl)
                }
            } else {
                closeTab(candidate.openerTabId)
            }
        }
        return true
    }

    private fun routeDownload(
        request: BrowserDownloadRequest,
        tabId: String,
        builtInDownload: (() -> DownloadActionResult?)? = null,
        releaseResponse: (() -> Unit)? = null,
        isSourceCurrent: (() -> Boolean)? = null,
        checkExistingDownload: Boolean = true,
    ): DownloadActionResult? {
        val sourceTab = tabs.firstOrNull { it.id == tabId }
        val ownedRequest = request.copy(sourceProfileId = sourceTab?.profileId, isPrivate = sourceTab?.isIncognito != false)
        if (checkExistingDownload) {
            val duplicateLookup = downloadDuplicateLookupForTesting
            if (duplicateLookup != null) {
                val existing = duplicateLookup(ownedRequest)
                if (existing != null) {
                    enqueueExistingDownloadChoice(
                        ownedRequest = ownedRequest,
                        request = request,
                        tabId = tabId,
                        builtInDownload = builtInDownload,
                        releaseResponse = releaseResponse,
                        isSourceCurrent = isSourceCurrent,
                        existing = existing,
                    )
                    return null
                }
            } else {
                runCatching {
                    downloadDuplicateLookupExecutor.execute {
                        val existing = runCatching {
                            downloadRepository.existingDownload(ownedRequest)
                        }.getOrNull()
                        mainHandler.post {
                            if (destroyed || isSourceCurrent?.invoke() == false) {
                                releaseResponse?.invoke()
                            } else if (existing != null) {
                                enqueueExistingDownloadChoice(
                                    ownedRequest = ownedRequest,
                                    request = request,
                                    tabId = tabId,
                                    builtInDownload = builtInDownload,
                                    releaseResponse = releaseResponse,
                                    isSourceCurrent = isSourceCurrent,
                                    existing = existing,
                                )
                            } else {
                                routeDownload(
                                    request,
                                    tabId,
                                    builtInDownload,
                                    releaseResponse,
                                    isSourceCurrent,
                                    false,
                                )?.let(::showDownloadResult)
                            }
                        }
                    }
                }.onFailure {
                    releaseResponse?.invoke()
                }
                return null
            }
        }
        val startBuiltInDownload = {
            if (!DownloadStorage(activity).isAvailable(downloadSettings)) {
                releaseResponse?.invoke()
                DownloadActionResult.Failed(activity.getString(R.string.error_download_storage_unavailable))
            } else {
                runCatching(requestDownloadNotificationPermission)
                if (builtInDownload != null) builtInDownload() else downloadManager.enqueue(ownedRequest)
            }
        }
        if (!SafeDownloadValues.isHttpUrl(request.url)) return startBuiltInDownload()
        return when (downloadSettings.managerMode) {
            DownloadManagerMode.BuiltIn -> startBuiltInDownload()
            DownloadManagerMode.AskEveryTime -> {
                val apps = discoverExternalDownloadManagers(request)
                if (apps.isEmpty()) {
                    startBuiltInDownload()
                } else {
                    enqueueDownloadChoice(
                        PendingDownloadChoice(
                            request = ownedRequest,
                            apps = apps,
                            isIncognito = tabs.firstOrNull { it.id == tabId }?.isIncognito == true,
                            builtInDownload = startBuiltInDownload,
                            releaseResponse = releaseResponse,
                            isSourceCurrent = isSourceCurrent,
                            sourceTabId = tabId,
                        ),
                    )
                    null
                }
            }
            DownloadManagerMode.External -> {
                val app = discoverExternalDownloadManagers(request).firstOrNull {
                    it.id == downloadSettings.externalManagerId
                }
                if (app == null) {
                    startBuiltInDownload()
                } else {
                    launchExternallyOrFallback(
                        request = request,
                        app = app,
                        isIncognito = tabs.firstOrNull { it.id == tabId }?.isIncognito == true,
                        builtInDownload = startBuiltInDownload,
                        releaseResponse = releaseResponse,
                    )
                }
            }
        }
    }

    private fun enqueueDownloadChoice(choice: PendingDownloadChoice) {
        if (pendingDownloadChoice == null) {
            pendingDownloadChoice = choice
        } else {
            queuedDownloadChoices.addLast(choice)
        }
    }

    private fun enqueueExistingDownloadChoice(
        ownedRequest: BrowserDownloadRequest,
        request: BrowserDownloadRequest,
        tabId: String,
        builtInDownload: (() -> DownloadActionResult?)?,
        releaseResponse: (() -> Unit)?,
        isSourceCurrent: (() -> Boolean)?,
        existing: ExistingDownload,
    ) {
        enqueueDownloadChoice(
            PendingDownloadChoice(
                request = ownedRequest,
                apps = emptyList(),
                isIncognito = ownedRequest.isPrivate,
                releaseResponse = releaseResponse,
                isSourceCurrent = isSourceCurrent,
                sourceTabId = tabId,
                existingDownload = existing,
                downloadAgain = {
                    routeDownload(request, tabId, builtInDownload, releaseResponse, isSourceCurrent, false)
                },
            ),
        )
    }

    private fun showNextDownloadChoice() {
        if (pendingDownloadChoice == null) {
            pendingDownloadChoice = queuedDownloadChoices.pollFirst()
        }
    }

    private fun releaseDownloadChoicesForSource(tabId: String) {
        val releasing = queuedDownloadChoices.filter { choice -> choice.sourceTabId == tabId }.toMutableList()
        queuedDownloadChoices.removeAll { choice -> choice.sourceTabId == tabId }
        pendingDownloadChoice?.takeIf { choice -> choice.sourceTabId == tabId }?.let { choice ->
            pendingDownloadChoice = null
            releasing += choice
        }
        // Remove ownership before releasing responses: preview callbacks can reenter teardown.
        releasing.forEach { choice -> choice.releaseResponse?.invoke() }
        if (pendingDownloadChoice == null) showNextDownloadChoice()
    }

    private fun launchExternallyOrFallback(
        request: BrowserDownloadRequest,
        app: ExternalDownloadManagerApp,
        isIncognito: Boolean,
        builtInDownload: () -> DownloadActionResult? = { downloadManager.enqueue(request) },
        releaseResponse: (() -> Unit)? = null,
    ): DownloadActionResult? = when (
        val result = externalDownloadManager.launch(
            request = request,
            app = app,
            settings = downloadSettings,
            allowSessionData = !isIncognito,
        )
    ) {
        is ExternalDownloadLaunchResult.Launched -> {
            releaseResponse?.invoke()
            DownloadActionResult.HandedOff(fileName = request.fileName, appName = result.appName)
        }
        ExternalDownloadLaunchResult.Unavailable -> builtInDownload()
    }

    private fun refreshExternalDownloadManagers() {
        val discovered = discoverExternalDownloadManagers(null)
        if (externalDownloadManagers == discovered) return
        externalDownloadManagers.clear()
        externalDownloadManagers += discovered
    }

    private fun discoverExternalDownloadManagers(request: BrowserDownloadRequest?): List<ExternalDownloadManagerApp> =
        externalDownloadDiscoveryForTesting?.invoke(request) ?: externalDownloadManager.discover(request)

    private fun showDownloadResult(result: DownloadActionResult) {
        Toast.makeText(
            activity,
            when (result) {
                is DownloadActionResult.Enqueued ->
                    activity.getString(R.string.toast_download_started, result.fileName)
                is DownloadActionResult.HandedOff ->
                    activity.getString(R.string.toast_download_handed_off, result.appName)
                is DownloadActionResult.Failed -> result.message
            },
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun queueBlockedRequest(
        tabId: String,
        requestUrl: String,
        pageUrl: String?,
        expectedContext: ProtectionRequestContext,
        decision: PrivacyRuleDecisionSummary? = null,
    ) {
        synchronized(privacyEventLock) {
            if (destroyed || protectionRequestContexts[tabId] !== expectedContext) return
            if (decision == null) {
                privacyXRayRepository.record(tabId, requestUrl, pageUrl)
            } else {
                privacyXRayRepository.recordDecision(
                    tabId = tabId,
                    requestUrl = requestUrl,
                    pageUrl = pageUrl,
                    wasBlocked = true,
                    decision = decision,
                )
            }
            pendingBlockedCounts.computeIfAbsent(tabId) { AtomicInteger() }.incrementAndGet()
            pendingPrivacyTabs += tabId
            if (blockerFlushScheduled.compareAndSet(false, true)) {
                mainHandler.postDelayed(blockerCountFlush, BLOCKER_COUNT_FLUSH_DELAY_MS)
            }
        }
    }

    private fun queueCandyRuleDecision(
        tabId: String,
        requestUrl: String,
        pageUrl: String?,
        expectedContext: ProtectionRequestContext,
        decision: CandyRuleDecision,
    ) {
        synchronized(privacyEventLock) {
            if (destroyed || protectionRequestContexts[tabId] !== expectedContext) return
            expectedContext.pendingFilterHits
                .computeIfAbsent(decision.ruleId) { AtomicInteger() }
                .incrementAndGet()
            if (decision.action == CandyDecisionAction.Allow) {
                val requestHost = CandyHostCanonicalizer.webHost(requestUrl).orEmpty()
                val reported = reportedAllowedDecisions.computeIfAbsent(tabId) {
                    ConcurrentHashMap.newKeySet()
                }
                val key = "$requestHost\u0000${decision.ruleId}"
                if (reported.size >= MAX_REPORTED_ALLOW_DECISIONS || !reported.add(key)) {
                    scheduleBlockerFlush()
                    return
                }
            }
            val wasBlocked = decision.action == CandyDecisionAction.Block
            privacyXRayRepository.recordDecision(
                tabId = tabId,
                requestUrl = requestUrl,
                pageUrl = pageUrl,
                wasBlocked = wasBlocked,
                decision = PrivacyRuleDecisionSummary(
                    ruleId = decision.ruleId,
                    label = "${decision.rule.group} · ${decision.rule.id.take(8)}",
                    action = if (wasBlocked) {
                        PrivacyRuleDecisionAction.Block
                    } else {
                        PrivacyRuleDecisionAction.Allow
                    },
                ),
            )
            if (wasBlocked) {
                pendingBlockedCounts.computeIfAbsent(tabId) { AtomicInteger() }.incrementAndGet()
            }
            pendingPrivacyTabs += tabId
            scheduleBlockerFlush()
        }
    }

    private fun scheduleBlockerFlush() {
        if (blockerFlushScheduled.compareAndSet(false, true)) {
            mainHandler.postDelayed(blockerCountFlush, BLOCKER_COUNT_FLUSH_DELAY_MS)
        }
    }

    private fun updateCandyTrailPage(tabId: String, url: String, title: String) {
        if (isSessionEphemeralTab(tabId)) return
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (isSyncedProfile(tab.profileId)) return
        if (tabId in suppressedCandyTrailTabIds || pageUrls[tabId] != url) return
        val nowMillis = System.currentTimeMillis()
        val trail = candyTrails[tabId]
        if (trail == null) {
            setCandyTrail(
                tab,
                CandyTrailRules.recordNavigation(
                    current = null,
                    tabId = tabId,
                    url = url,
                    title = title,
                    visitedAt = nowMillis,
                ),
            )
            return
        }
        setCandyTrail(
            tab,
            CandyTrailRules.updateCurrentPage(
                trail = trail,
                url = url,
                title = title,
                visitedAt = nowMillis,
            ),
        )
    }

    private fun setCandyTrail(tab: BrowserTab, trail: CandyTrail) {
        if (isSyncedProfile(tab.profileId)) return
        if (isSessionEphemeralTab(tab.id)) return
        if (candyTrails[tab.id] == trail) return
        candyTrailGenerations[tab.id] = candyTrailGenerations.getOrDefault(tab.id, 0) + 1
        candyTrails[tab.id] = trail
        if (tab.id !in pendingCandyTrailRestoreIds) candyTrailRepository.save(tab, trail)
    }

    private fun recordHistory(tabId: String, url: String, title: String): Boolean {
        if (isSessionEphemeralTab(tabId)) return false
        val tab = tabs.firstOrNull { it.id == tabId }?.takeUnless(BrowserTab::isIncognito)
            ?: return false
        if (isSyncedProfile(tab.profileId)) return false
        val visitedAt = System.currentTimeMillis()
        val result = historyRepository.record(
            HistoryEntry(
                url = url,
                title = title,
                lastVisitedAt = visitedAt,
                profileId = tab.profileId,
                visitId = UUID.randomUUID().toString(),
            ),
        )
        if (result.recorded) indexConstellationPage(tabId, url, visitedAt)
        if (result.recorded) historyRevision++
        return result.recorded
    }

    private fun indexConstellationPage(tabId: String, url: String, visitedAt: Long) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (destroyed || !isActivityStarted || tab.isIncognito || tab.profileId in lockedProfileIds ||
            GuestBubbleSessionStore(activity).isLocked() ||
            isSessionEphemeralTab(tabId) || isSyncedProfile(tab.profileId) ||
            browsingDataClearPending || historyRecordingMode == HistoryRecordingMode.Disabled ||
            !constellationRepository.isEnabled(tab.profileId)) return
        val expectedUrl = RecallRules.canonicalUrl(url) ?: return
        if (RecallRules.canonicalUrl(tab.url) != expectedUrl) return
        val session = browserEngineSessions[tabId] ?: return
        val generation = navigationGenerations.getOrDefault(tabId, 0)
        val cleanupEpoch = constellationRepository.captureCleanupEpoch()
        ConstellationPageExtraction.request(
            handler = mainHandler,
            isCurrent = {
                val current = tabs.firstOrNull { it.id == tabId }
                !destroyed && isActivityStarted && current != null && !current.isIncognito &&
                    !GuestBubbleSessionStore(activity).isLocked() &&
                    current.profileId == tab.profileId && current.profileId !in lockedProfileIds &&
                    !isSessionEphemeralTab(tabId) && !isSyncedProfile(current.profileId) &&
                    !browsingDataClearPending && historyRecordingMode != HistoryRecordingMode.Disabled &&
                    RecallRules.canonicalUrl(current.url) == expectedUrl &&
                    navigationGenerations.getOrDefault(tabId, 0) == generation &&
                    browserEngineSessions[tabId] === session &&
                    constellationRepository.isEnabled(tab.profileId) &&
                    constellationRepository.captureCleanupEpoch() == cleanupEpoch
            },
            extract = session::extractPageText,
            onComplete = { rawJson ->
                constellationRepository.indexExtracted(
                    rawJson = rawJson,
                    profileId = tab.profileId,
                    expectedUrl = expectedUrl,
                    visitedAt = visitedAt,
                    expectedCleanupEpoch = cleanupEpoch,
                    isPrivate = tab.isIncognito,
                )
            },
        )
    }

    internal fun reloadHistory() {
        historyRevision++
    }

    internal fun reloadFavorites() {
        val restored = store.loadFavoriteLibrary()
        favoriteRevision++
        applyFavoriteLibrary(restored)
        retireFavoriteFavicons(favoriteFavicons.values.toList())
        favoriteFavicons.clear()
        refreshFavoriteFavicons()
    }

    fun reorderFavorite(entryId: String, destinationIndex: Int): Boolean {
        val current = favoriteLibrary
        val updated = BrowsingFavoritesRules.reorder(
            library = current,
            entryId = entryId,
            destinationIndex = destinationIndex,
        )
        if (updated == current) return false
        favoriteMutationExecutor.execute {
            val saved = store.saveFavoriteLibraryCommitted(
                library = updated,
                expectedCurrent = current,
            )
            mainHandler.post {
                if (destroyed || !saved || favoriteLibrary != current) return@post
                applyFavoriteLibrary(updated)
                favoriteRevision++
                favoriteLibraryUndoSnapshots.clear()
                refreshFavoriteFavicons()
            }
        }
        return true
    }

    private fun applyFavoriteLibrary(library: FavoriteLibrary) {
        favoriteLibrary = BrowsingFavoritesRules.normalizeLibrary(library)
        favorites.clear()
        favorites += favoriteLibrary.favorites
        refreshFavoriteFolderIcons()
    }

    private fun refreshFavoriteFolderIcons() {
        if (destroyed || uiMemoryTrimmed) return
        val folderIds = favoriteLibrary.folders.map { folder -> folder.id }.toSet()
        favoriteFolderIcons.keys.filterNot(folderIds::contains).forEach { id ->
            favoriteFolderIcons.remove(id)?.let { bitmap -> recycleFavoriteFavicons(listOf(bitmap)) }
        }
        val generation = ++favoriteFolderIconLoadGeneration
        favoriteMutationExecutor.execute {
            favoriteFolderIconStore.prune(folderIds)
            val loaded = favoriteFolderIconStore.loadAll(folderIds)
            mainHandler.post {
                if (destroyed || generation != favoriteFolderIconLoadGeneration) {
                    recycleFavoriteFavicons(loaded.values)
                    return@post
                }
                loaded.forEach { (id, bitmap) ->
                    val old = favoriteFolderIcons.put(id, bitmap)
                    if (old != null && old !== bitmap) recycleFavoriteFavicons(listOf(old))
                }
            }
        }
    }

    private fun refreshFavoriteFavicons() {
        if (destroyed || uiMemoryTrimmed) return
        val urls = favorites.map(FavoriteEntry::url)
        val validUrls = urls.toSet()
        val removedBitmaps = favoriteFavicons.keys
            .filterNot(validUrls::contains)
            .mapNotNull(favoriteFavicons::remove)
        retireFavoriteFavicons(removedBitmaps)
        val missingUrls = urls.filterNot(favoriteFavicons::containsKey)
        val generation = ++favoriteFaviconLoadGeneration
        if (missingUrls.isEmpty()) return
        favoriteFaviconRepository.loadAll(missingUrls) { loaded ->
            mainHandler.post {
                val currentUrls = favorites.mapTo(hashSetOf(), FavoriteEntry::url)
                if (destroyed || generation != favoriteFaviconLoadGeneration) {
                    recycleFavoriteFavicons(loaded.values)
                    return@post
                }
                val accepted = loaded.filterKeys(currentUrls::contains)
                val installedBitmaps = mutableSetOf<Bitmap>()
                accepted.forEach { (url, bitmap) ->
                    if (favoriteFavicons.putIfAbsent(url, bitmap) == null) {
                        installedBitmaps += bitmap
                    }
                }
                recycleFavoriteFavicons(loaded.values.filterNot(installedBitmaps::contains))
            }
        }
    }

    private fun retireFavoriteFavicons(bitmaps: Collection<Bitmap>) {
        if (bitmaps.isEmpty()) return
        retiredFavoriteFavicons += bitmaps
        mainHandler.removeCallbacks(recycleRetiredFavoriteFavicons)
        mainHandler.postDelayed(
            recycleRetiredFavoriteFavicons,
            FAVORITE_FAVICON_RECYCLE_DELAY_MILLIS,
        )
    }

    private fun recycleFavoriteFavicons(bitmaps: Collection<Bitmap>) {
        bitmaps.distinct().forEach { bitmap ->
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        val index = tabs.indexOfFirst { it.id == tabId }
        if (index >= 0) tabs[index] = transform(tabs[index])
    }

    fun isTabSessionResident(tabId: String): Boolean = tabId in browserEngineSessions

    fun requestRestorationPreview(tabId: String, owner: Any) {
        if (restorationPreviewOwner === owner && restorationPreviewTabId == tabId) return
        invalidateRestorationPreview()
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (
            destroyed || uiMemoryTrimmed || isAppInBackground || tab.isIncognito ||
            isSessionEphemeralTab(tabId) || tab.url == BLANK_URL ||
            tabId != selectedTabId || tab.profileId != activeProfileId || tab.profileId in lockedProfileIds
        ) return
        restorationPreviewOwner = owner
        restorationPreviewTabId = tabId
        val generation = restorationPreviewGeneration
        val epoch = previewEpoch
        val pageUrl = tab.url
        val profileId = tab.profileId
        previewRepository.loadRestorationPreview(tabId) { bitmap ->
            mainHandler.post {
                if (
                    !destroyed && !uiMemoryTrimmed && !isAppInBackground &&
                    restorationPreviewOwner === owner && restorationPreviewTabId == tabId &&
                    restorationPreviewGeneration == generation && previewEpoch == epoch &&
                    selectedTabId == tabId && activeProfileId == profileId && profileId !in lockedProfileIds &&
                    tabs.any { it.id == tabId && it.url == pageUrl && it.profileId == profileId && !it.isIncognito }
                ) {
                    restorationPreview = bitmap?.let { TabPreview(tabId, it) }
                } else {
                    bitmap?.recycle()
                }
            }
        }
    }

    fun releaseRestorationPreview(owner: Any) {
        if (restorationPreviewOwner === owner) invalidateRestorationPreview()
    }

    private fun invalidateRestorationPreview() {
        restorationPreviewGeneration++
        restorationPreviewOwner = null
        restorationPreviewTabId = null
        // Published images can still belong to the current Compose draw; release their reference.
        restorationPreview = null
    }

    internal fun captureSelectedPageForSiteWidget(
        onComplete: (SiteWidgetCapture?) -> Unit,
    ): BrowserEnginePreviewCapture? {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { onComplete(null) }
            return null
        }
        val tab = tabs.firstOrNull { it.id == selectedTabId }
        val source = tab?.let {
            BrowserUriPolicy.normalizeHttpUrl(it.url)?.let { url ->
                SiteWidgetSource(
                    tabId = it.id,
                    profileId = it.profileId,
                    url = url,
                    title = it.title,
                    navigationGeneration = navigationGenerations.getOrDefault(it.id, 0),
                    isPrivate = it.isIncognito,
                )
            }
        }
        val binding = geckoViewBindings.values.firstOrNull {
            it.tabId == source?.tabId && it.view.parent != null
        }
        if (source == null || binding == null || !isCurrentSiteWidgetSource(source)) {
            onComplete(null)
            return null
        }
        val refreshSource = source.copy(
            engineId = browserEngineKind.stableId,
            viewportWidthPx = binding.view.width,
            viewportHeightPx = binding.view.height,
            scrollY = binding.session.scrollMetrics()?.offsetPx?.coerceAtLeast(0) ?: 0,
            isolationEnabled = profileForId(source.profileId)?.isolationEnabled == true,
            desktopMode = isDesktopView(source.tabId),
        )
        return SiteWidgetCaptureRunner.capture(
            source = refreshSource,
            session = binding.session,
            view = binding.view,
            handler = mainHandler,
            isCurrent = {
                isCurrentSiteWidgetSource(source) &&
                    browserEngineSessions[source.tabId] === binding.session &&
                    geckoViewBindings.values.any { it === binding } &&
                    binding.view.parent != null && binding.view.isAttachedToWindow &&
                    binding.view.isShown
            },
            onComplete = onComplete,
        )
    }

    internal fun isCurrentSiteWidgetSource(source: SiteWidgetSource): Boolean {
        if (
            destroyed || uiMemoryTrimmed || !isActivityResumed || source.isPrivate ||
            source.tabId != selectedTabId || source.profileId != activeProfileId ||
            isSessionEphemeralTab(source.tabId) ||
            navigationGenerations.getOrDefault(source.tabId, 0) != source.navigationGeneration
        ) return false
        val tab = tabs.firstOrNull { it.id == source.tabId } ?: return false
        val profile = profileForId(source.profileId) ?: return false
        return !tab.isIncognito && !tab.isSynced && !profile.isSynced &&
            profile.protection == null && tab.profileId == source.profileId &&
            BrowserUriPolicy.normalizeHttpUrl(tab.url) == source.url &&
            BrowserUriPolicy.normalizeHttpUrl(source.url) == source.url
    }

    private fun captureVisiblePreview(
        tabId: String,
        onComplete: () -> Unit = {},
        acceptAfterDeparture: Boolean = false,
    ) {
        if (uiMemoryTrimmed || isSessionEphemeralTab(tabId)) {
            onComplete()
            return
        }
        captureVisibleGeckoPreview(
            tabId = tabId,
            onComplete = onComplete,
            acceptAfterDeparture = acceptAfterDeparture,
        )
    }

    private fun captureVisibleGeckoPreview(
        tabId: String,
        onComplete: () -> Unit,
        acceptAfterDeparture: Boolean,
    ) {
        pendingGeckoPreviewCaptures[tabId]?.let { pending ->
            if (!pending.uiCompleted) {
                pending.completionCallbacks += onComplete
                if (acceptAfterDeparture) pending.acceptAfterDeparture = true
            } else {
                onComplete()
            }
            return
        }
        val tab = tabs.firstOrNull { it.id == tabId }
        val binding = geckoViewBindings.values.firstOrNull { current ->
            current.tabId == tabId && current.view.parent != null
        }
        val view = binding?.view
        if (
            tab == null ||
            tab.isIncognito ||
            tabId != selectedTabId ||
            !isActivityResumed ||
            binding == null ||
            !binding.session.isContentPresented ||
            view == null ||
            !view.isAttachedToWindow ||
            !view.isShown ||
            view.width <= 0 ||
            view.height <= 0 ||
            tab.url == BLANK_URL
        ) {
            onComplete()
            return
        }
        val decorView = activity.window.decorView
        val targetWidthPx = TabPreviewCaptureRules.targetWidthPx(
            sourceWidthPx = view.width,
            viewportWidthPx = decorView.width,
            viewportHeightPx = decorView.height,
            density = activity.resources.displayMetrics.density,
        )
        if (targetWidthPx <= 0) {
            onComplete()
            return
        }
        val request = PendingGeckoPreviewCapture(
            tabId = tabId,
            session = binding.session,
            view = view,
            pageUrl = tab.url,
            navigationGeneration = navigationGenerations.getOrDefault(tabId, 0),
            previewEpoch = previewEpoch,
            onComplete = onComplete,
            acceptAfterDeparture = acceptAfterDeparture,
        )
        pendingGeckoPreviewCaptures[tabId] = request
        previewCaptureRequestCountForTesting++
        request.timeout = Runnable {
            if (pendingGeckoPreviewCaptures[tabId] !== request) return@Runnable
            pendingGeckoPreviewCaptures.remove(tabId)
            request.expired = true
            request.capture?.cancel()
            completeGeckoPreviewOpening(request)
        }.also { timeout ->
            mainHandler.postDelayed(timeout, GECKO_PREVIEW_CAPTURE_TIMEOUT_MS)
        }
        request.capture = binding.session.capturePreview(
            targetWidthPx = targetWidthPx,
            visibleViewHeightPx = request.viewHeightPx,
            maximumTargetHeightPx = TabPreviewCaptureRules.maximumTargetHeightPx(targetWidthPx),
            onComplete = captureComplete@{ bitmap ->
                if (pendingGeckoPreviewCaptures[tabId] !== request) {
                    bitmap?.takeUnless(Bitmap::isRecycled)?.recycle()
                    return@captureComplete
                }
                pendingGeckoPreviewCaptures.remove(tabId)
                request.timeout?.let(mainHandler::removeCallbacks)
                if (
                    bitmap == null ||
                    request.expired ||
                    !isCurrentGeckoPreviewCapture(request)
                ) {
                    bitmap?.takeUnless(Bitmap::isRecycled)?.recycle()
                    completeGeckoPreviewOpening(request)
                    return@captureComplete
                }
                val candidateQuality = bitmap.previewQuality()
                if (
                    candidateQuality != null &&
                    TabPreviewCaptureRules.shouldStorePixelCopy(candidateQuality)
                ) {
                    val dimensions = requireNotNull(TabPreviewCaptureRules.resolveBitmapDimensions(
                        sourceWidthPx = bitmap.width,
                        sourceHeightPx = bitmap.height,
                        targetWidthPx = previewBitmapTargetWidthPx(),
                        maximumTargetHeightPx = if (isLandscapePreviewLayout()) {
                            TabPreviewCaptureRules.MAX_BITMAP_DIMENSION
                        } else {
                            TabPreviewCaptureRules.maximumTargetHeightPx(
                                TabPreviewCaptureRules.COMPACT_TARGET_WIDTH_PX,
                            )
                        },
                    ))
                    val thumbnail = Bitmap.createScaledBitmap(
                        bitmap,
                        dimensions.widthPx,
                        dimensions.heightPx,
                        true,
                    ).let { scaled ->
                        if (scaled === bitmap) bitmap.copy(Bitmap.Config.ARGB_8888, false) else scaled
                    }
                    if (thumbnail != null) previews[request.tabId] = thumbnail
                    previewRepository.saveCapture(request.tabId, bitmap)
                } else {
                    bitmap.recycle()
                }
                completeGeckoPreviewOpening(request)
            },
        )
        if (request.capture == null && pendingGeckoPreviewCaptures[tabId] === request) {
            pendingGeckoPreviewCaptures.remove(tabId)
            request.timeout?.let(mainHandler::removeCallbacks)
            completeGeckoPreviewOpening(request)
        }
    }

    private fun completeGeckoPreviewOpening(request: PendingGeckoPreviewCapture) {
        if (request.uiCompleted) return
        request.uiCompleted = true
        val callbacks = request.completionCallbacks.toList()
        request.completionCallbacks.clear()
        callbacks.forEach { callback -> callback() }
        scheduleResidentSessionTrim()
    }

    private fun cancelPendingGeckoPreviewCapture(tabId: String) {
        val request = pendingGeckoPreviewCaptures.remove(tabId) ?: return
        request.expired = true
        request.timeout?.let(mainHandler::removeCallbacks)
        request.capture?.cancel()
        completeGeckoPreviewOpening(request)
    }

    private fun isCurrentGeckoPreviewCapture(request: PendingGeckoPreviewCapture): Boolean =
        !destroyed &&
            !isSessionEphemeralTab(request.tabId) &&
            previewEpoch == request.previewEpoch &&
            browserEngineSessions[request.tabId] === request.session &&
            navigationGenerations.getOrDefault(request.tabId, 0) == request.navigationGeneration &&
            tabs.firstOrNull { tab -> tab.id == request.tabId }?.url == request.pageUrl &&
            (
                request.acceptAfterDeparture ||
                    (
                        isActivityResumed &&
                            selectedTabId == request.tabId &&
                            request.view.isAttachedToWindow &&
                            request.view.width == request.viewWidthPx &&
                            request.view.height == request.viewHeightPx
                        )
                )

    private fun View.hasTransparentViewInHierarchy(): Boolean {
        var current: View? = this
        while (current != null) {
            if (current.alpha <= 0f) return true
            current = current.parent as? View
        }
        return false
    }

    private fun Bitmap.previewQuality(): TabPreviewQuality? {
        if (isRecycled || width <= 0 || height <= 0) return null
        var minimumRed = 255
        var minimumGreen = 255
        var minimumBlue = 255
        var maximumRed = 0
        var maximumGreen = 0
        var maximumBlue = 0
        var nearBlackSamples = 0
        val columns = 12
        val rows = 18
        repeat(columns) { column ->
            val x = ((column + 0.5f) * width / columns).toInt().coerceIn(0, width - 1)
            repeat(rows) { row ->
                val sampledHeight = height * 0.72f
                val y = (height * 0.1f + (row + 0.5f) * sampledHeight / rows)
                    .toInt()
                    .coerceIn(0, height - 1)
                val color = getPixel(x, y)
                if (
                    Color.red(color) <= PREVIEW_NEAR_BLACK_CHANNEL_MAX &&
                    Color.green(color) <= PREVIEW_NEAR_BLACK_CHANNEL_MAX &&
                    Color.blue(color) <= PREVIEW_NEAR_BLACK_CHANNEL_MAX
                ) {
                    nearBlackSamples++
                }
                minimumRed = minOf(minimumRed, Color.red(color))
                minimumGreen = minOf(minimumGreen, Color.green(color))
                minimumBlue = minOf(minimumBlue, Color.blue(color))
                maximumRed = maxOf(maximumRed, Color.red(color))
                maximumGreen = maxOf(maximumGreen, Color.green(color))
                maximumBlue = maxOf(maximumBlue, Color.blue(color))
            }
        }
        return TabPreviewQuality(
            visualRange = maxOf(
                maximumRed - minimumRed,
                maximumGreen - minimumGreen,
                maximumBlue - minimumBlue,
            ),
            nearBlackFraction = nearBlackSamples.toFloat() / (columns * rows),
        )
    }

    private fun restorePersistedPreviews() {
        val restoredTabIds = tabs.asSequence()
            .filterNot(BrowserTab::isIncognito)
            .mapTo(linkedSetOf(), BrowserTab::id)
        val restoreEpoch = previewEpoch
        previewRepository.restore(
            validTabIds = restoredTabIds,
            retainedTabIds = BrowserSessionStore.allPersistentTabIds(activity),
            targetWidthPx = previewBitmapTargetWidthPx(),
        ) { tabId, bitmap ->
            mainHandler.post {
                if (
                    !destroyed &&
                    previewEpoch == restoreEpoch &&
                    tabs.any { it.id == tabId } &&
                    previews[tabId] == null
                ) {
                    val quality = bitmap.previewQuality()
                    if (quality == null || TabPreviewCaptureRules.isLikelyFailedCapture(quality)) {
                        bitmap.recycle()
                        previewRepository.delete(tabId)
                        return@post
                    }
                    previews[tabId] = bitmap
                } else {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun previewBitmapTargetWidthPx(): Int =
        if (isLandscapePreviewLayout()) {
            TabPreviewCaptureRules.MAX_TARGET_WIDTH_PX
        } else {
            TabPreviewCaptureRules.COMPACT_TARGET_WIDTH_PX
        }

    private fun isLandscapePreviewLayout(): Boolean =
        activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun restorePersistedFavicons() {
        val restoredTabIds = tabs.asSequence()
            .filterNot(BrowserTab::isIncognito)
            .mapTo(linkedSetOf(), BrowserTab::id)
        val restoreEpoch = faviconEpoch
        val restoreGenerations = restoredTabIds.associateWith { tabId ->
            faviconGenerations[tabId] ?: 0
        }
        faviconRepository.restore(
            validTabIds = restoredTabIds,
            retainedTabIds = BrowserSessionStore.allPersistentTabIds(activity),
        ) { tabId, bitmap ->
            mainHandler.post {
                if (
                    !destroyed &&
                    faviconEpoch == restoreEpoch &&
                    faviconGenerations.getOrDefault(tabId, 0) == restoreGenerations[tabId] &&
                    tabs.any { it.id == tabId && !it.isIncognito } &&
                    favicons[tabId] == null
                ) {
                    favicons[tabId] = bitmap
                } else {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun restorePersistedCandyTrails() {
        isCandyTrailRestoreInProgress = true
        pendingCandyTrailRestoreIds += tabs.asSequence()
            .filterNot(BrowserTab::isIncognito)
            .map(BrowserTab::id)
        val restoreEpoch = candyTrailEpoch
        val restoreGenerations = tabs.associate { tab ->
            tab.id to candyTrailGenerations.getOrDefault(tab.id, 0)
        }
        candyTrailRepository.restore(
            tabs = tabs.toList(),
            retainedTabIds = snoozedTabs.mapTo(linkedSetOf()) { it.tab.id } +
                BrowserSessionStore.allPersistentTabIds(activity),
            onLoaded = { tabId, restoredTrail -> mainHandler.post {
                val tab = tabs.firstOrNull { it.id == tabId && !it.isIncognito }
                val runtimeTrail = candyTrails[tabId]
                val generationUnchanged = candyTrailGenerations.getOrDefault(tabId, 0) ==
                    restoreGenerations[tabId]
                if (
                    !destroyed &&
                    candyTrailEpoch == restoreEpoch &&
                    tab != null
                ) {
                    val safeRestoredTrail = candyTrailRedactionsDuringRestore
                        .asSequence()
                        .filter { redaction -> tabId in redaction.tabIds }
                        .fold(restoredTrail) { current, redaction ->
                            CandyTrailRules.removeVisitedRange(
                                trail = current,
                                sinceInclusiveMillis = redaction.sinceInclusiveMillis,
                                untilExclusiveMillis = redaction.untilExclusiveMillis,
                            )
                        }
                    val runtimeBinding = candyTrailHistoryBindings[tabId]
                    val mergeResult = if (!generationUnchanged && runtimeTrail != null) {
                        CandyTrailRules.mergeRestoredWithRuntime(safeRestoredTrail, runtimeTrail)
                    } else {
                        null
                    }
                    val mergedTrail = mergeResult?.trail ?: safeRestoredTrail
                    val recoveredUrl = if (
                        tabId in pendingBootstrapRecoveryTabIds &&
                        tab.url == BLANK_URL &&
                        navigationGenerations.getOrDefault(tabId, 0) == 0
                    ) {
                        GeckoBootstrapRecoveryRules.recoverUrl(mergedTrail)
                    } else {
                        null
                    }
                    val reconciledTrail = CandyTrailForkRules.reconcile(
                        trail = mergedTrail,
                        originTab = (if (recoveredUrl != null) {
                            tab.copy(url = recoveredUrl)
                        } else {
                            tab
                        }).toCandyTrailForkTab(),
                        openTabs = tabs.map(BrowserTab::toCandyTrailForkTab),
                        reconciledAt = System.currentTimeMillis(),
                    )
                    candyTrails[tabId] = reconciledTrail
                    if (mergeResult != null && runtimeBinding != null) {
                        candyTrailHistoryBindings[tabId] = CandyTrailHistoryReconciler.remapNodeIds(
                            runtimeBinding,
                            mergeResult.runtimeNodeIds,
                        )
                    } else {
                        candyTrailHistoryBindings.remove(tabId)
                    }
                    candyTrailGenerations[tabId] =
                        candyTrailGenerations.getOrDefault(tabId, 0) + 1
                    pendingCandyTrailRestoreIds.remove(tabId)
                    candyTrailRepository.save(tab, reconciledTrail)
                    pendingBootstrapRecoveryTabIds.remove(tabId)
                    if (recoveredUrl != null) {
                        updateTab(tabId) { current -> current.copy(url = recoveredUrl) }
                        persist()
                        browserEngineSessions[tabId]?.let { session ->
                            loadGeckoWithPrivacy(tabId, session, recoveredUrl)
                        }
                    }
                }
            } },
            onComplete = { mainHandler.post {
                isCandyTrailRestoreInProgress = false
                pendingBootstrapRecoveryTabIds.clear()
                candyTrailRedactionsDuringRestore.clear()
                val unresolvedIds = pendingCandyTrailRestoreIds.toList()
                pendingCandyTrailRestoreIds.clear()
                unresolvedIds.forEach { tabId ->
                    val tab = tabs.firstOrNull { it.id == tabId && !it.isIncognito }
                    val trail = candyTrails[tabId]
                    if (tab != null && trail != null) candyTrailRepository.save(tab, trail)
                }
            } },
        )
    }

    private fun storeFavicon(tabId: String, bitmap: Bitmap) {
        val tab = tabs.firstOrNull { it.id == tabId }
        if (bitmap.isRecycled || tab == null) return
        if (!uiMemoryTrimmed || tab.isIncognito) favicons[tabId] = bitmap
        if (!tab.isIncognito && !isSessionEphemeralTab(tabId)) {
            faviconRepository.save(tabId, bitmap)
        }
    }

    private fun onEngineFavicon(
        tabId: String,
        session: AndroidBrowserEngineSessionPort,
        pageUrl: String?,
        bitmap: Bitmap,
    ) {
        if (destroyed || browserEngineSessions[tabId] !== session || bitmap.isRecycled) return
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (!FaviconRules.belongsToDocument(tab.url, pageUrl)) return
        storeFavicon(tabId, bitmap)
    }

    private fun scheduleGeckoFaviconFetch(tabId: String, pageUrl: String) {
        if (uiMemoryTrimmed || !usesGeckoEngine || favicons[tabId] != null) return
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(pageUrl) ?: return
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (tab.isIncognito || isSessionEphemeralTab(tabId) ||
            !FaviconRules.belongsToDocument(tab.url, safeUrl)
        ) return
        val session = browserEngineSessions[tabId] ?: return
        val attempt = TabFaviconFetchAttempt(
            session = session,
            pageUrl = safeUrl,
            navigationGeneration = navigationGenerations.getOrDefault(tabId, 0),
            faviconEpoch = faviconEpoch,
        )
        if (faviconFetchAttempts[tabId] == attempt) return
        faviconFetchAttempts.put(tabId, attempt)?.cancelled?.set(true)
        val accepted = faviconRepository.fetch(
            pageUrl = safeUrl,
            shouldFetch = { !attempt.cancelled.get() },
        ) { bitmap ->
            mainHandler.post {
                val currentTab = tabs.firstOrNull { it.id == tabId }
                if (
                    bitmap != null &&
                    !bitmap.isRecycled &&
                    !destroyed &&
                    faviconFetchAttempts[tabId] == attempt &&
                    browserEngineSessions[tabId] === session &&
                    navigationGenerations.getOrDefault(tabId, 0) == attempt.navigationGeneration &&
                    faviconEpoch == attempt.faviconEpoch &&
                    currentTab != null &&
                    !currentTab.isIncognito &&
                    !isSessionEphemeralTab(tabId) &&
                    favicons[tabId] == null &&
                    FaviconRules.belongsToDocument(currentTab.url, safeUrl)
                ) {
                    storeFavicon(tabId, bitmap)
                } else {
                    bitmap?.takeUnless(Bitmap::isRecycled)?.recycle()
                }
            }
        }
        if (!accepted && faviconFetchAttempts[tabId] == attempt) {
            faviconFetchAttempts.remove(tabId)
        }
    }

    private fun invalidateFavicon(tabId: String) {
        faviconGenerations[tabId] = faviconGenerations.getOrDefault(tabId, 0) + 1
        faviconFetchAttempts.remove(tabId)?.cancelled?.set(true)
        favicons.remove(tabId)
        faviconRepository.delete(tabId)
    }

    private val blockerCountFlush = object : Runnable {
        override fun run() {
            pendingBlockedCounts.forEach { (tabId, count) ->
                val delta = count.getAndSet(0)
                if (delta > 0 && tabs.any { it.id == tabId }) {
                    updateTab(tabId) { it.copy(blockedCount = it.blockedCount + delta) }
                    privacySnapshots[tabId] = privacyXRayRepository.snapshot(tabId)
                } else if (tabs.none { it.id == tabId }) {
                    privacyXRayRepository.remove(tabId)
                }
            }
            pendingBlockedCounts.entries.removeAll { (tabId, count) ->
                count.get() == 0 && tabs.none { it.id == tabId }
            }
            pendingPrivacyTabs.toList().forEach { tabId ->
                if (tabs.any { it.id == tabId }) {
                    privacySnapshots[tabId] = privacyXRayRepository.snapshot(tabId)
                }
                pendingPrivacyTabs.remove(tabId)
            }
            protectionRequestContexts.values.forEach(::flushPendingFilterHits)
            blockerFlushScheduled.set(false)
            if (!destroyed &&
                (
                    pendingBlockedCounts.values.any { it.get() > 0 } ||
                        protectionRequestContexts.values.any { context ->
                            context.pendingFilterHits.values.any { it.get() > 0 }
                        } ||
                        pendingPrivacyTabs.isNotEmpty()
                    ) &&
                blockerFlushScheduled.compareAndSet(false, true)
            ) {
                mainHandler.postDelayed(this, BLOCKER_COUNT_FLUSH_DELAY_MS)
            }
        }
    }

    private fun flushPendingFilterHits(context: ProtectionRequestContext) {
        context.pendingFilterHits.forEach { (ruleId, count) ->
            val delta = count.getAndSet(0)
            if (delta > 0) {
                val index = filterRules.indexOfFirst { it.id == ruleId }
                if (context.isIncognito) {
                    incognitoRuleHits[ruleId] = (
                        incognitoRuleHits.getOrDefault(ruleId, 0).toLong() + delta
                        ).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                } else if (index >= 0) {
                    val current = filterRules[index]
                    filterRules[index] = current.copy(
                        hitCount = (current.hitCount.toLong() + delta)
                            .coerceAtMost(Int.MAX_VALUE.toLong())
                            .toInt(),
                    )
                }
            }
        }
        context.pendingFilterHits.entries.removeAll { (_, count) -> count.get() == 0 }
    }

    private fun persist() {
        if (capsuleWindowSessionInvalidated) return
        GeckoLogging.setPrivateBrowsingActive(
            active = tabs.any(BrowserTab::isIncognito),
            owner = appLogPrivacyOwner,
        )
        AppLogging.setPrivateBrowsingActive(
            active = tabs.any(BrowserTab::isIncognito),
            owner = appLogPrivacyOwner,
        )
        val reconciledStacks = TabStackRules.sanitized(tabStacks, tabs)
        if (reconciledStacks != tabStacks) tabStacks.replaceWith(reconciledStacks)
        val persistentTabs = persistableTabs(tabs)
        store.saveTabs(persistentTabs, selectedTabId)
        store.saveTabStacks(tabStacks, persistentTabs)
        val persistentProfiles = localProfiles
        val persistentActiveProfileId = activeProfileId
            .takeIf { id -> persistentProfiles.any { it.id == id } }
            ?: persistentProfiles.first().id
        if (capsuleWindowId == null) {
            store.saveProfiles(persistentProfiles, persistentActiveProfileId)
        }
        val currentRssWidgetProfile = persistentActiveProfileId to
            persistentProfiles.any { it.id == persistentActiveProfileId && it.protection == null }
        if (capsuleWindowId == null && rssWidgetProfile != currentRssWidgetProfile) {
            rssWidgetProfile = currentRssWidgetProfile
            dev.sk2andy.materialbrowser.RssFeedWidgetProvider.updateAll(activity.applicationContext)
        }
        val allowedWidgetProfiles = persistentProfiles
            .filter { it.protection == null }
            .mapTo(hashSetOf()) { it.id }
        if (capsuleWindowId == null && siteWidgetAllowedProfileIds != allowedWidgetProfiles) {
            siteWidgetAllowedProfileIds = allowedWidgetProfiles
            val appContext = activity.applicationContext
            SiteWidgetProvider.execute {
                SiteWidgetStore(appContext).invalidateProfiles(allowedWidgetProfiles)
                SiteWidgetProvider.refreshAll(appContext)
            }
        }
        savePersistentFilterRules()
        scheduleMozillaTabsPublish()
    }

    private fun lockProfilesAfterBackground(nowElapsedRealtime: Long) {
        val elapsed = ProfileProtectionSession.consumeBackgroundElapsed(nowElapsedRealtime)
            ?: return
        lockProtectedProfiles { protection ->
            ProfileProtectionRules.shouldLockAfterBackground(
                protection = protection,
                elapsedBackgroundMillis = elapsed,
            )
        }
    }

    private fun lockProtectedProfiles(shouldLock: (ProfileProtection) -> Boolean) {
        val profileIds = profiles.asSequence()
            .filter { profile -> profile.protection?.let(shouldLock) == true }
            .mapTo(linkedSetOf(), BrowserProfile::id)
        if (profileIds.isEmpty()) return
        if (tabs.firstOrNull { it.id == restorationPreviewTabId }?.profileId in profileIds) {
            invalidateRestorationPreview()
        }
        profileIds.forEach { profileId ->
            dev.sk2andy.materialbrowser.feeds.FeedPlaybackManager.get(activity.applicationContext).invalidate(profileId)
        }
        ProfileProtectionSession.lock(profileIds)
        dev.sk2andy.materialbrowser.feeds.FeedRepository.invalidate(profileIds)
        lockedProfileIds += profileIds
        if (externalLinkPreviewState?.targetProfileId in profileIds) {
            releaseExternalLinkPreviewRuntime(resumeSelectedTab = false)
        }
        tabs.filter { tab -> tab.profileId in profileIds }
            .forEach { tab -> invalidateMedia3OwnerFor(tab.id) }
        tabs.asSequence()
            .filter { tab -> tab.profileId in profileIds }
            .mapNotNull { tab -> browserEngineSessions[tab.id] }
            .forEach { session -> session.executeMediaCommand(GeckoMediaCommand.Pause) }
        geckoMediaPresentation
            ?.takeIf { presentation ->
                tabs.firstOrNull { tab -> tab.id == presentation.tabId }
                    ?.profileId
                    ?.let(profileIds::contains) == true
            }
            ?.let { clearGeckoMediaPresentation() }
        if (activeProfileId in profileIds) {
            geckoViewBindings
                .filterValues { binding -> binding.tabId == selectedTabId }
                .keys
                .toList()
                .forEach(::detachBrowserEngineView)
            browserEngineSessions[selectedTabId]?.setActive(false)
            externalLinkPreviewRuntime?.geckoBinding?.session?.setActive(false)
            engineViewRevision++
        }
        notifyMediaStateChanged()
    }

    private fun <T> MutableList<T>.replaceWith(values: List<T>) {
        clear()
        addAll(values)
    }

    private fun persistableTabs(source: Collection<BrowserTab>): List<BrowserTab> =
        source.filterNot { tab ->
            isSessionEphemeralTab(tab.id) || isSyncedProfile(tab.profileId)
        }

    private fun isSessionEphemeralTab(tabId: String): Boolean =
        tabId in transientPopupTabIds ||
            tabId in federatedLoginPopupTabIds ||
            tabId in firefoxExtensionOptionsTabs

    private fun activeFederatedLoginFlowTabIds(): Set<String> = buildSet {
        federatedLoginPopupTabIds.forEach { popupTabId ->
            add(popupTabId)
            tabs.firstOrNull { tab -> tab.id == popupTabId }
                ?.openerTabId
                ?.let(::add)
        }
    }

    private fun syncProtectedRuntimeTabIds(): Set<String> = buildSet {
        addAll(activeFederatedLoginFlowTabIds())
        addAll(transientPopupTabIds)
        addAll(pendingLocalSyncNavigationUrls.keys)
        pendingPopupNavigations.forEach { (popupTabId, pending) ->
            add(popupTabId)
            add(pending.openerTabId)
        }
    }

    internal fun discardCapsuleWindowSession() {
        val capsuleId = capsuleWindowId ?: return
        capsuleWindowSessionInvalidated = true
        BrowserSessionStore.clearCapsuleSession(activity, capsuleId)
        tabs.forEach { tab ->
            geckoSessionStateStore.delete(tab.id)
            webViewStateRepository.delete(tab.id)
            previewRepository.delete(tab.id)
            faviconRepository.delete(tab.id)
            candyTrailRepository.delete(tab.id)
        }
    }

    internal fun refreshCapsuleWindowFilterRules() {
        if (capsuleWindowId == null || destroyed) return
        filterRules.clear()
        filterRules += candyRuleRepository.load()
        rebuildCandyMatcher()
    }

    private fun savePersistentFilterRules() {
        if (capsuleWindowId != null) return
        candyRuleRepository.save(filterRules.filterNot { it.id in ephemeralRuleIds })
    }

    private fun applySyncRepositoryState(state: SyncRepositoryState) {
        syncState = state
        val currentDeviceId = state.currentDeviceId
        val settings = state.settings
        val boundProfileId = settings?.localProfileId
            ?.takeIf { candidate -> localProfiles.any { it.id == candidate } }
            ?: activeProfileId.takeIf { candidate -> localProfiles.any { it.id == candidate } }
            ?: localProfiles.firstOrNull()?.id
        if (
            currentDeviceId != null &&
            settings != null &&
            settings.localProfileId == null &&
            boundProfileId != null
        ) {
            syncRepository.configure(settings.copy(localProfileId = boundProfileId))
        }
        profiles.indices.forEach { index ->
            val profile = profiles[index]
            if (!profile.isSynced) {
                val linkedDeviceId = currentDeviceId.takeIf { profile.id == boundProfileId }
                if (profile.linkedSyncDeviceId != linkedDeviceId) {
                    profiles[index] = profile.copy(linkedSyncDeviceId = linkedDeviceId)
                }
            }
        }
        val remoteById = state.profiles
            .filterNot { it.deviceId == currentDeviceId }
            .associateBy(SyncProfile::deviceId)
        pendingLocalSyncNavigationUrls.entries.removeAll { (tabId, expectedUrl) ->
            val tab = tabs.firstOrNull { candidate -> candidate.id == tabId }
                ?: return@removeAll true
            val candyId = tab.syncCandyId ?: return@removeAll true
            val targetDeviceId = profileForId(tab.profileId)?.syncedDeviceId
                ?: currentDeviceId.takeIf { tab.profileId == boundProfileId }
                ?: return@removeAll true
            state.profiles.firstOrNull { profile -> profile.deviceId == targetDeviceId }
                ?.tabs
                ?.firstOrNull { remoteTab -> remoteTab.candyId == candyId }
                ?.url
                ?.let(BrowserUriPolicy::normalizeHttpUrl) == expectedUrl
        }
        locallyPendingSyncCandyIds.removeAll { candyId ->
            candyId !in pendingSyncReopenMutationIds &&
                state.profiles.any { profile -> profile.tabs.any { it.candyId == candyId } }
        }

        val removedProfiles = profiles.filter { profile ->
            profile.isSynced && profile.syncProvider == SyncProvider.Candy &&
                profile.syncedDeviceId !in remoteById
        }
        if (removedProfiles.any { it.id == activeProfileId }) {
            selectProfileNow(localProfiles.first().id)
        }
        val removedProfileIds = removedProfiles.mapTo(hashSetOf(), BrowserProfile::id)
        tabs.filter { it.profileId in removedProfileIds }
            .map(BrowserTab::id)
            .forEach(::removeTabResources)
        tabs.removeAll { it.profileId in removedProfileIds }
        profiles.removeAll { it.id in removedProfileIds }

        val ownProfile = state.profiles.firstOrNull { it.deviceId == currentDeviceId }
        if (ownProfile != null && boundProfileId != null) {
            publishUntrackedLinkedTabs(boundProfileId, ownProfile)
            val linkedCapacity = (
                MAX_TABS - tabs.count { it.profileId != boundProfileId }
                ).coerceAtLeast(0)
            val reconciliation = SyncedProfileRuntimeRules.reconcileLinkedProfile(
                profile = ownProfile,
                localProfileId = boundProfileId,
                existingTabs = tabs,
                nowMillis = System.currentTimeMillis(),
                maxTabs = linkedCapacity,
                locallyPendingCandyIds = locallyPendingSyncCandyIds,
                protectedRuntimeTabIds = syncProtectedRuntimeTabIds(),
            )
            reconciliation.removedRuntimeTabIds.forEach(::removeTabResources)
            replaceProfileTabs(boundProfileId, reconciliation.tabs)
            reconciliation.hydrations.forEach(::prepareSyncedTabHydration)
            reconciliation.navigations.forEach(::applySyncedTabNavigation)
        }

        var remainingCapacity = (MAX_TABS - tabs.count { !isSyncedProfile(it.profileId) })
            .coerceAtLeast(0)
        state.profiles.filterNot { it.deviceId == currentDeviceId }.forEach { remote ->
            val profileId = SyncedProfileRuntimeRules.profileId(remote.deviceId)
            val existingProfile = profiles.firstOrNull { it.id == profileId }
            val reconciliation = SyncedProfileRuntimeRules.reconcile(
                profile = remote,
                existingTabs = tabs,
                nowMillis = System.currentTimeMillis(),
                maxTabs = remainingCapacity,
                locallyPendingCandyIds = locallyPendingSyncCandyIds,
                protectedRuntimeTabIds = syncProtectedRuntimeTabIds(),
            )
            remainingCapacity = (remainingCapacity - reconciliation.tabs.size).coerceAtLeast(0)
            val selectedRuntimeTabId = existingProfile?.selectedTabId
                ?.takeIf { id -> reconciliation.tabs.any { it.id == id } }
                ?: remote.tabs.firstOrNull(SyncTab::active)?.candyId?.let { candyId ->
                    reconciliation.tabs.firstOrNull { it.syncCandyId == candyId }?.id
                }
                ?: reconciliation.tabs.firstOrNull()?.id
            val iconEmoji = syncIconCatalog.icons
                .firstOrNull { it.id == remote.icon.catalogId }
                ?.emoji
                ?: DEFAULT_PROFILE_EMOJI
            val runtimeProfile = SyncedProfileRuntimeRules.runtimeProfile(
                profile = remote,
                iconEmoji = iconEmoji,
                selectedTabId = selectedRuntimeTabId,
            )
            val profileIndex = profiles.indexOfFirst { it.id == profileId }
            if (profileIndex >= 0) profiles[profileIndex] = runtimeProfile else profiles += runtimeProfile

            reconciliation.removedRuntimeTabIds.forEach(::removeTabResources)
            replaceProfileTabs(profileId, reconciliation.tabs)
            reconciliation.hydrations.forEach(::prepareSyncedTabHydration)
            reconciliation.navigations.forEach(::applySyncedTabNavigation)
        }

        if (activeTabs.none { it.id == selectedTabId }) {
            val replacement = profiles.first { it.id == activeProfileId }.selectedTabId
                ?.let { id -> activeTabs.firstOrNull { it.id == id } }
                ?: activeTabs.firstOrNull()
                ?: if (tabs.size < MAX_TABS) newTabState().also(tabs::add) else null
            if (replacement != null) {
                updateSelectedTabId(replacement.id)
                rememberSelectedTab(activeProfileId, replacement.id)
            } else {
                selectProfileNow(localProfiles.first().id)
            }
        }
        persist()
    }

    private fun applyMozillaSyncState(state: MozillaSyncState) {
        val previous = mozillaSyncState
        mozillaSyncState = state
        if (state.status == MozillaSyncStatus.Connected) {
            val authTabId = mozillaAuthTabId
            mozillaAuthTabId = null
            mozillaAuthWebChannel?.close()
            mozillaAuthWebChannel = null
            authTabId?.let(::closeTab)
        }
        if (previous.localProfileId != state.localProfileId ||
            previous.currentDeviceId != state.currentDeviceId ||
            previous.status != state.status
        ) {
            lastPublishedMozillaTabs = null
        }
        profiles.indices.forEach { index ->
            val profile = profiles[index]
            if (!profile.isSynced) {
                val linkedDeviceId = state.currentDeviceId.takeIf { profile.id == state.localProfileId }
                if (profile.linkedMozillaDeviceId != linkedDeviceId) {
                    profiles[index] = profile.copy(linkedMozillaDeviceId = linkedDeviceId)
                }
            }
        }
        val remoteDevices = state.devices.filterNot { it.id == state.currentDeviceId }
        val remoteIds = remoteDevices.mapTo(hashSetOf()) { MozillaSyncRules.profileId(it.id) }
        profiles.removeAll { it.syncProvider == SyncProvider.Mozilla && it.id !in remoteIds }
        remoteDevices.forEach { device ->
            val profile = MozillaSyncRules.profile(device)
            val index = profiles.indexOfFirst { it.id == profile.id }
            if (index >= 0) profiles[index] = profile else profiles += profile
        }
        if (remoteDevices.none { it.id == viewedMozillaDeviceId }) dismissMozillaDevice()
        scheduleMozillaTabsPublish()
    }

    private fun scheduleMozillaTabsPublish() {
        mainHandler.removeCallbacks(publishMozillaTabsRunnable)
        if (mozillaSyncState.status == MozillaSyncStatus.Connected) {
            mainHandler.postDelayed(publishMozillaTabsRunnable, 1_000L)
        }
    }

    private fun publishMozillaTabs() {
        val profileId = mozillaSyncState.localProfileId ?: return
        if (localProfiles.none { it.id == profileId }) return
        val eligibleTabs = MozillaSyncRules.localTabs(
            tabs = tabs,
            profileId = profileId,
            excludedTabIds = tabs.filter { isSessionEphemeralTab(it.id) }
                .mapTo(activeFederatedLoginFlowTabIds().toMutableSet(), BrowserTab::id),
        )
        if (eligibleTabs == lastPublishedMozillaTabs) return
        lastPublishedMozillaTabs = eligibleTabs
        mozillaSyncScope.launch { mozillaSyncRepository.sync(eligibleTabs) }
    }

    private fun publishUntrackedLinkedTabs(
        profileId: String,
        remote: SyncProfile,
    ) {
        val assignedCandyIds = mutableSetOf<String>()
        tabs.indices.forEach { index ->
            val tab = tabs[index]
            if (
                tab.profileId == profileId &&
                !tab.isIncognito &&
                !isSessionEphemeralTab(tab.id) &&
                tab.syncCandyId == null &&
                (tab.url == BLANK_URL || BrowserUriPolicy.normalizeHttpUrl(tab.url) != null)
            ) {
                val candyId = UUID.randomUUID().toString()
                tabs[index] = tab.copy(syncCandyId = candyId)
                assignedCandyIds += candyId
            }
        }
        tabs.filter { tab ->
            tab.profileId == profileId && !tab.isIncognito && !isSessionEphemeralTab(tab.id)
        }
            .forEach { tab ->
                val candyId = tab.syncCandyId ?: return@forEach
                if (candyId !in assignedCandyIds) return@forEach
                val tabIndex = tabs.filter { candidate ->
                    candidate.profileId == profileId &&
                        !candidate.isIncognito &&
                        !isSessionEphemeralTab(candidate.id)
                }
                    .indexOfFirst { it.id == tab.id }
                val outbound = SyncedProfileRuntimeRules.outboundTab(
                    tab = tab,
                    index = tabIndex,
                    selectedTabId = selectedTabId,
                ) ?: return@forEach
                locallyPendingSyncCandyIds += candyId
                mutateSync(
                    SyncPendingMutation.Open(
                        mutationId = UUID.randomUUID().toString(),
                        targetDeviceId = remote.deviceId,
                        tab = outbound,
                    ),
                )
            }
        if (assignedCandyIds.isNotEmpty()) persist()
    }

    private fun markSyncedTabPending(tab: BrowserTab) {
        if (isSessionEphemeralTab(tab.id)) return
        tab.syncCandyId?.let(locallyPendingSyncCandyIds::add)
    }

    private fun markLocalSyncNavigationPending(tabId: String, url: String?) {
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId } ?: return
        if (
            tab.isIncognito ||
            isSessionEphemeralTab(tabId) ||
            !isSyncTargetProfile(tab.profileId)
        ) {
            return
        }
        val safeUrl = url?.let(BrowserUriPolicy::normalizeHttpUrl) ?: return
        if (remoteSyncNavigationUrls[tabId] == safeUrl) return
        pendingLocalSyncNavigationUrls[tabId] = safeUrl
    }

    private fun prepareSyncedTabHydration(navigation: SyncedTabNavigation): String? {
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(navigation.url) ?: return null
        if (tabs.none { tab -> tab.id == navigation.runtimeTabId }) return null
        pendingSyncNavigationRunnables.remove(navigation.runtimeTabId)
            ?.let(mainHandler::removeCallbacks)
        remoteSyncNavigationUrls.put(navigation.runtimeTabId, safeUrl)
            ?.takeIf { previousUrl -> previousUrl != safeUrl }
            ?.let { previousUrl ->
                supersededRemoteSyncNavigationUrls
                    .getOrPut(navigation.runtimeTabId) { mutableSetOf() }
                    .add(previousUrl)
            }
        return safeUrl
    }

    private fun ignoreSupersededRemoteNavigationEvent(event: BrowserEngineEvent): Boolean {
        val safeUrl = event.address?.let(BrowserUriPolicy::normalizeHttpUrl) ?: return false
        if (safeUrl !in supersededRemoteSyncNavigationUrls[event.tabId].orEmpty()) return false
        if (
            event.type == BrowserEngineEventType.NavigationCommitted ||
            event.type == BrowserEngineEventType.NavigationFailed ||
            event.isLoading == false
        ) {
            val expectedUrl = remoteSyncNavigationUrls[event.tabId] ?: return true
            browserEngineSessions[event.tabId]?.let { session ->
                loadGeckoWithPrivacy(event.tabId, session, expectedUrl)
            }
        }
        return true
    }

    private fun clearRemoteSyncNavigationTracking(tabId: String) {
        remoteSyncNavigationUrls.remove(tabId)
        supersededRemoteSyncNavigationUrls.remove(tabId)
    }

    private fun applySyncedTabNavigation(navigation: SyncedTabNavigation) {
        val safeUrl = prepareSyncedTabHydration(navigation) ?: return
        browserEngineSessions[navigation.runtimeTabId]?.let { session ->
            loadGeckoWithPrivacy(navigation.runtimeTabId, session, safeUrl)
        }
    }

    private fun scheduleSyncedTabNavigation(
        tabId: String,
        remoteNavigationFinished: Boolean = false,
    ) {
        if (isSessionEphemeralTab(tabId)) {
            pendingSyncNavigationRunnables.remove(tabId)?.let(mainHandler::removeCallbacks)
            return
        }
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (!isSyncTargetProfile(tab.profileId) || tab.isIncognito) return
        remoteSyncNavigationUrls[tabId]?.let { expectedUrl ->
            if (BrowserUriPolicy.normalizeHttpUrl(tab.url) == expectedUrl) {
                if (remoteNavigationFinished) clearRemoteSyncNavigationTracking(tabId)
                return
            }
            clearRemoteSyncNavigationTracking(tabId)
        }
        pendingSyncNavigationRunnables.remove(tabId)?.let(mainHandler::removeCallbacks)
        val runnable = Runnable {
            pendingSyncNavigationRunnables.remove(tabId)
            enqueueSyncedTab(tabId)
        }
        pendingSyncNavigationRunnables[tabId] = runnable
        mainHandler.postDelayed(runnable, SYNC_NAVIGATION_DEBOUNCE_MILLIS)
    }

    private fun enqueueSyncedTab(tabId: String) = enqueueSyncedTab(tabId, forceOpen = false)

    private fun enqueueSyncedTab(tabId: String, forceOpen: Boolean) {
        if (isSessionEphemeralTab(tabId)) return
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val targetDeviceId = syncTargetDeviceId(tab.profileId) ?: return
        val tabIndex = tabs.filter { candidate ->
            candidate.profileId == tab.profileId && !isSessionEphemeralTab(candidate.id)
        }.indexOfFirst { it.id == tabId }
        if (tabIndex < 0) return
        val outbound = SyncedProfileRuntimeRules.outboundTab(tab, tabIndex, selectedTabId) ?: return
        val remote = syncState.profiles.firstOrNull { it.deviceId == targetDeviceId }
        val remoteTab = remote?.tabs?.firstOrNull { it.candyId == outbound.candyId }
        if (!forceOpen && remoteTab?.url == outbound.url && remoteTab.title == outbound.title) return
        val mutationId = UUID.randomUUID().toString()
        val mutation = if (remoteTab != null && !forceOpen) {
            SyncPendingMutation.Navigate(
                mutationId = mutationId,
                targetDeviceId = targetDeviceId,
                candyId = outbound.candyId,
                title = outbound.title,
                url = outbound.url,
            )
        } else {
            locallyPendingSyncCandyIds += outbound.candyId
            SyncPendingMutation.Open(
                mutationId = mutationId,
                targetDeviceId = targetDeviceId,
                tab = outbound,
            )
        }
        if (forceOpen) {
            val candyId = outbound.candyId
            pendingSyncReopenMutationIds[candyId] = mutationId
            mutateSync(mutation) {
                if (pendingSyncReopenMutationIds[candyId] != mutationId) return@mutateSync
                pendingSyncReopenMutationIds.remove(candyId)
                val reopened = syncState.profiles.firstOrNull { it.deviceId == targetDeviceId }
                    ?.tabs?.any { it.candyId == candyId } == true
                if (reopened) locallyPendingSyncCandyIds.remove(candyId)
            }
        } else {
            mutateSync(mutation)
        }
    }

    private fun enqueueSyncedTabClose(tab: BrowserTab) {
        if (isSessionEphemeralTab(tab.id)) return
        val candyId = tab.syncCandyId ?: return
        val targetDeviceId = syncTargetDeviceId(tab.profileId) ?: return
        pendingSyncNavigationRunnables.remove(tab.id)?.let(mainHandler::removeCallbacks)
        locallyPendingSyncCandyIds.remove(candyId)
        pendingSyncReopenMutationIds.remove(candyId)
        mutateSync(
            SyncPendingMutation.Close(
                mutationId = UUID.randomUUID().toString(),
                targetDeviceId = targetDeviceId,
                candyId = candyId,
            ),
        )
    }

    private fun enqueueSyncedTabOrder(profileId: String) {
        val targetDeviceId = syncTargetDeviceId(profileId) ?: return
        val orderedCandyIds = tabs.filter { tab ->
            tab.profileId == profileId && !isSessionEphemeralTab(tab.id)
        }
            .mapNotNull(BrowserTab::syncCandyId)
        mutateSync(
            SyncPendingMutation.Reorder(
                mutationId = UUID.randomUUID().toString(),
                targetDeviceId = targetDeviceId,
                orderedCandyIds = orderedCandyIds,
            ),
        )
    }

    private fun enqueueSyncedTabPinned(tabId: String, pinned: Boolean) {
        if (isSessionEphemeralTab(tabId)) return
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val candyId = tab.syncCandyId ?: return
        val targetDeviceId = syncTargetDeviceId(tab.profileId) ?: return
        mutateSync(
            SyncPendingMutation.SetPinned(
                mutationId = UUID.randomUUID().toString(),
                targetDeviceId = targetDeviceId,
                candyId = candyId,
                pinned = pinned,
            ),
        )
    }

    private fun mutateSync(
        mutation: SyncPendingMutation,
        onComplete: (() -> Unit)? = null,
    ) {
        syncMutationObserverForTesting?.invoke(mutation)
        val future = syncRepository.mutate(mutation)
        if (onComplete != null) {
            future.whenComplete { _, _ ->
                // Repository listener posts precede completion, so stale close states keep the guard.
                mainHandler.post { if (!destroyed) onComplete() }
            }
        }
    }

    private fun rebuildCandyMatcher() {
        val snapshots = CandyMatcherSnapshots.compile(filterRules.toList(), ephemeralRuleIds)
        matcherSnapshot.set(snapshots.persistent)
        incognitoMatcherSnapshot.set(snapshots.incognito)
    }

    private fun matcherFor(isIncognito: Boolean): CandyMatcherSnapshot =
        if (isIncognito) incognitoMatcherSnapshot.get() else matcherSnapshot.get()

    private fun onFilterRulesChanged(persist: Boolean) {
        rebuildCandyMatcher()
        if (persist) savePersistentFilterRules()
    }

    private fun newTabState(
        url: String = BLANK_URL,
        nowMillis: Long = System.currentTimeMillis(),
        isIncognito: Boolean = false,
        openerTabId: String? = null,
        profileId: String = activeProfileId,
    ) = BrowserTab(
        id = UUID.randomUUID().toString(),
        lastAccessedAt = nowMillis,
        openerTabId = openerTabId,
        profileId = profileId,
        isIncognito = isIncognito && isProfileIsolationSupported && !isSyncedProfile(profileId),
        url = url,
        title = if (url == BLANK_URL) "" else AddressResolver.displayText(url),
        isLoading = url != BLANK_URL,
        syncCandyId = UUID.randomUUID().toString().takeIf {
            !isIncognito && isSyncTargetProfile(profileId)
        },
    )

    private fun touchTab(tabId: String, nowMillis: Long) {
        val index = tabs.indexOfFirst { it.id == tabId }
        if (index >= 0) tabs[index] = tabs[index].copy(lastAccessedAt = nowMillis)
    }

    private fun rememberSelectedTab(profileId: String, tabId: String) {
        if (isSessionEphemeralTab(tabId)) return
        val index = profiles.indexOfFirst { it.id == profileId }
        if (index >= 0 && profiles[index].selectedTabId != tabId) {
            profiles[index] = profiles[index].copy(selectedTabId = tabId)
        }
    }

    private fun replaceProfileTabs(profileId: String, orderedTabs: List<BrowserTab>) {
        val insertionIndex = tabs.indexOfFirst { it.profileId == profileId }
            .takeIf { it >= 0 }
            ?: tabs.size
        tabs.removeAll { it.profileId == profileId }
        tabs.addAll(insertionIndex.coerceAtMost(tabs.size), orderedTabs)
    }

    private fun pruneStaleTabs(
        nowMillis: Long = System.currentTimeMillis(),
        persistChanges: Boolean = true,
    ): Boolean = removeTabs(
        tabIds = staleTabIds(nowMillis),
        nowMillis = nowMillis,
        persistChanges = persistChanges,
    )

    private fun staleTabIds(nowMillis: Long): Set<String> =
        TabRetentionRules.expiredTabIds(
            tabs = tabs,
            selectedTabId = selectedTabId,
            lifetime = inactiveTabLifetime,
            nowMillis = nowMillis,
        ) - activeFederatedLoginFlowTabIds()

    private fun closeTabsOnBackground(
        nowMillis: Long = System.currentTimeMillis(),
        protectedTabIds: Set<String> = emptySet(),
    ): Boolean {
        val closeIds = TabRetentionRules.tabIdsToCloseOnBackground(
            tabs = tabs,
            lifetime = inactiveTabLifetime,
        ) - activeFederatedLoginFlowTabIds() - protectedTabIds
        return removeTabs(
            tabIds = closeIds,
            nowMillis = nowMillis,
            persistChanges = true,
        )
    }

    private fun closeTabsOnTaskRemoval(
        nowMillis: Long = System.currentTimeMillis(),
        protectedTabIds: Set<String> = emptySet(),
    ): Boolean {
        val closeIds = TabRetentionRules.tabIdsToCloseOnTaskRemoval(
            tabs = tabs,
            lifetime = inactiveTabLifetime,
        ) - activeFederatedLoginFlowTabIds() - protectedTabIds
        return removeTabs(
            tabIds = closeIds,
            nowMillis = nowMillis,
            persistChanges = true,
        )
    }

    private fun removeTabs(
        tabIds: Set<String>,
        nowMillis: Long,
        persistChanges: Boolean,
    ): Boolean {
        if (tabIds.isEmpty()) return false
        if (activeCapsuleTabId in tabIds) leaveSiteCapsule()
        val removedIncognitoTab = tabs.any { it.id in tabIds && it.isIncognito }
        if (
            removedIncognitoTab &&
            tabs.none { it.isIncognito && it.id !in tabIds }
        ) {
            prepareIncognitoProfileForRemoval()
        }
        tabs.filter { it.id in tabIds }.forEach(::enqueueSyncedTabClose)
        tabIds.forEach(::removeTabResources)
        tabs.removeAll { it.id in tabIds }
        reconcileCandyTrailForks(nowMillis)
        if (removedIncognitoTab) clearUnusedIncognitoProfiles()
        if (activeTabs.isEmpty()) {
            val replacement = newTabState(nowMillis = nowMillis)
            tabs += replacement
            markSyncedTabPending(replacement)
            updateSelectedTabId(activeTabs.first().id)
        } else if (tabs.none { it.id == selectedTabId }) {
            updateSelectedTabId(activeTabs.maxByOrNull(BrowserTab::lastAccessedAt)!!.id)
        }
        profiles.indices.forEach { index ->
            val profile = profiles[index]
            val selection = profile.selectedTabId
                ?.takeIf { selectedId ->
                    tabs.any { tab -> tab.id == selectedId && tab.profileId == profile.id }
                }
                ?: tabs.asSequence()
                    .filter { tab -> tab.profileId == profile.id }
                    .maxByOrNull(BrowserTab::lastAccessedAt)
                    ?.id
            if (selection != profile.selectedTabId) {
                profiles[index] = profile.copy(selectedTabId = selection)
            }
        }
        rememberSelectedTab(activeProfileId, selectedTabId)
        if (persistChanges) persist()
        return true
    }

    private fun removeTabResources(
        tabId: String,
        preserveFaviconGeneration: Boolean = false,
        preserveRestorableState: Boolean = false,
    ) {
        if (tabId == mozillaAuthTabId) {
            mozillaAuthTabId = null
            mozillaAuthWebChannel?.close()
            mozillaAuthWebChannel = null
            mozillaSyncRepository.authenticationCancelled()
        }
        formDrafts.deleteTab(tabId)
        closeBrowserEngineSession(tabId)
        if (!preserveRestorableState) {
            geckoSessionStateStore.delete(tabId)
            webViewStateRepository.delete(tabId)
        }
        pendingSyncNavigationRunnables.remove(tabId)?.let(mainHandler::removeCallbacks)
        pendingLocalSyncNavigationUrls.remove(tabId)
        clearRemoteSyncNavigationTracking(tabId)
        tabs.firstOrNull { it.id == tabId }?.syncCandyId?.let { candyId ->
            locallyPendingSyncCandyIds.remove(candyId)
            pendingSyncReopenMutationIds.remove(candyId)
        }
        clearPermissionActivity(tabId)
        clearPrivacyDataForTab(tabId)
        residentSessionAccessOrder.remove(tabId)
        residentSessionLastAccessElapsedRealtime.remove(tabId)
        navigationGenerations.remove(tabId)
        automaticNativeTopSafeAreaTabIds.remove(tabId)
        outgoingNativeTopSafeAreaTabIds.remove(tabId)
        webContentTopBarStates.remove(tabId)
        webContentStatusBarBackdrops.remove(tabId)
        firefoxExtensionOptionsTabs.remove(tabId)
        clearExternalNavigationAuthorization(tabId)
        pageUrls.remove(tabId)
        extensionTabMuteOverrides.remove(tabId)
        bottomBarCompactStates.remove(tabId)
        browserChromeScrollStates.remove(tabId)
        candyTrailHistoryBindings.remove(tabId)
        pendingCandyTrailTargets.remove(tabId)
        pendingPopupNavigations.remove(tabId)
        pendingPopunderNavigations.entries.removeAll { (_, pending) ->
            pending.openerTabId == tabId || pending.popupTabId == tabId
        }
        transientPopupTabIds.remove(tabId)
        federatedLoginPopupTabIds.remove(tabId)
        federatedLoginCompatibilityTabIds.remove(tabId)
        nativePopupSessions.remove(tabId)
        linkedNativePopupOpeners.remove(tabId)
        if (blockedPopupOffer?.popupTabId == tabId) blockedPopupOffer = null
        if (federatedLoginOffer?.tabId == tabId) federatedLoginOffer = null
        if (captchaCompatibilityOffer?.tabId == tabId) captchaCompatibilityOffer = null
        if (pageTranslationRecoveryOffer?.tabId == tabId) pageTranslationRecoveryOffer = null
        pendingCandyTrailRestoreIds.remove(tabId)
        suppressedCandyTrailTabIds.remove(tabId)
        candyTrails.remove(tabId)
        candyTrailGenerations.remove(tabId)
        if (!preserveRestorableState) candyTrailRepository.delete(tabId)
        if (restorationPreviewTabId == tabId) invalidateRestorationPreview()
        previews.remove(tabId)
        if (!preserveRestorableState) previewRepository.delete(tabId)
        invalidateFavicon(tabId)
        if (!preserveFaviconGeneration) faviconGenerations.remove(tabId)
    }

    private fun removeTabRuntimeForSnooze(tab: BrowserTab) {
        candyTrails[tab.id]?.let { trail -> candyTrailRepository.save(tab, trail) }
        closeBrowserEngineSession(tab.id)

        clearPrivacyDataForTab(tab.id)
        residentSessionAccessOrder.remove(tab.id)
        residentSessionLastAccessElapsedRealtime.remove(tab.id)
        navigationGenerations.remove(tab.id)
        pageUrls.remove(tab.id)
        bottomBarCompactStates.remove(tab.id)
        browserChromeScrollStates.remove(tab.id)
        candyTrailHistoryBindings.remove(tab.id)
        pendingCandyTrailTargets.remove(tab.id)
        pendingPopupNavigations.remove(tab.id)
        pendingPopunderNavigations.entries.removeAll { (_, pending) ->
            pending.openerTabId == tab.id || pending.popupTabId == tab.id
        }
        transientPopupTabIds.remove(tab.id)
        federatedLoginPopupTabIds.remove(tab.id)
        federatedLoginCompatibilityTabIds.remove(tab.id)
        nativePopupSessions.remove(tab.id)
        linkedNativePopupOpeners.remove(tab.id)
        if (blockedPopupOffer?.popupTabId == tab.id) blockedPopupOffer = null
        if (federatedLoginOffer?.tabId == tab.id) federatedLoginOffer = null
        if (captchaCompatibilityOffer?.tabId == tab.id) captchaCompatibilityOffer = null
        if (pageTranslationRecoveryOffer?.tabId == tab.id) pageTranslationRecoveryOffer = null
        pendingCandyTrailRestoreIds.remove(tab.id)
        suppressedCandyTrailTabIds.remove(tab.id)
        previews.remove(tab.id)
        previewRepository.delete(tab.id)
        invalidateFavicon(tab.id)
        faviconGenerations.remove(tab.id)
    }

    private fun restoreDueSnoozedTabs(nowMillis: Long): Int {
        if (capsuleWindowId != null) return 0
        val result = SnoozeRestoreRules.restoreDue(
            tabs = tabs,
            snoozedTabs = snoozedTabs,
            profiles = profiles,
            activeProfileId = activeProfileId,
            nowMillis = nowMillis,
            maxTabs = MAX_TABS,
        )
        if (result.completedTabIds.isEmpty()) {
            snoozeScheduler.schedule(snoozedTabs, nowMillis)
            return 0
        }
        val oldIds = tabs.mapTo(hashSetOf(), BrowserTab::id)
        val validSelection = selectedTabId.takeIf { selected ->
            result.tabs.any { it.id == selected }
        } ?: result.tabs.firstOrNull { it.profileId == activeProfileId }?.id
            ?: result.tabs.first().id
        val remaining = snoozedTabs.filterNot { it.tab.id in result.completedTabIds }
        if (!store.saveTabsAndSnoozedImmediately(
                tabs = persistableTabs(result.tabs),
                selectedTabId = validSelection,
                snoozedTabs = remaining,
            )
        ) return 0
        tabs.clear()
        tabs += result.tabs
        updateSelectedTabId(validSelection)
        snoozedTabs.clear()
        snoozedTabs += remaining
        reconcileCandyTrailForks(nowMillis)
        result.tabs.asSequence()
            .filter { it.id !in oldIds }
            .forEach { restoredTab ->
                restoreSnoozedCandyTrail(restoredTab)
                markSyncedTabPending(restoredTab)
                enqueueSyncedTab(restoredTab.id)
            }
        persist()
        snoozeScheduler.schedule(remaining, nowMillis)
        val restoredTabs = result.tabs.filter { it.id in result.restoredTabIds }
        SnoozeWakeNotifier(activity).notifyRestored(
            restoredTabs.filter { profilesEnabled || it.profileId == profiles.first().id },
        )
        return restoredTabs.size
    }

    private fun restoreSnoozedCandyTrail(tab: BrowserTab) {
        if (tab.isIncognito || candyTrails.containsKey(tab.id)) return
        val restoreEpoch = candyTrailEpoch
        candyTrailRepository.restoreTab(tab.id) { trail ->
            mainHandler.post {
                val activeTab = tabs.firstOrNull { it.id == tab.id && !it.isIncognito }
                if (!destroyed && candyTrailEpoch == restoreEpoch && activeTab != null &&
                    !candyTrails.containsKey(tab.id)
                ) {
                    candyTrails[tab.id] = CandyTrailForkRules.reconcile(
                        trail = trail,
                        originTab = activeTab.toCandyTrailForkTab(),
                        openTabs = (tabs + snoozedTabs.map(SnoozedTab::tab))
                            .map(BrowserTab::toCandyTrailForkTab),
                        reconciledAt = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    private fun reconcileCandyTrailForks(reconciledAt: Long) {
        val openTabs = (tabs + snoozedTabs.map(SnoozedTab::tab))
            .map(BrowserTab::toCandyTrailForkTab)
        candyTrails.toMap().forEach { (originTabId, trail) ->
            val originTab = tabs.firstOrNull { it.id == originTabId }
            if (originTab == null) return@forEach
            val reconciled = CandyTrailForkRules.reconcile(
                trail = trail,
                originTab = originTab.toCandyTrailForkTab(),
                openTabs = openTabs,
                reconciledAt = reconciledAt,
            )
            setCandyTrail(originTab, reconciled)
        }
    }

    private fun showTabLimitReached() {
        Toast.makeText(
            activity,
            activity.getString(R.string.toast_tab_limit_reached, MAX_TABS),
            Toast.LENGTH_SHORT,
        ).show()
    }


    private fun referrerFor(tabId: String): String? = pageUrls[tabId]
        ?: tabs.firstOrNull { it.id == tabId }?.url

    private fun clearPrivacyDataForTab(
        tabId: String,
        clearTemporarySiteOverrides: Boolean = true,
    ) {
        synchronized(privacyEventLock) {
            protectionRequestContexts.remove(tabId)
            pendingBlockedCounts.remove(tabId)
            privacyXRayRepository.remove(tabId)
        }
        privacySnapshots.remove(tabId)
        reportedAllowedDecisions.remove(tabId)
        pendingConsentCssUrls.remove(tabId)
        temporarySiteExceptions.remove(tabId)
        if (clearTemporarySiteOverrides) temporarySitePrivacyOverrides.remove(tabId)
        federatedLoginOfferKeys.remove(tabId)
        captchaCompatibilityOfferKeys.remove(tabId)
        updateTab(tabId) { tab ->
            if (tab.blockedCount == 0) tab else tab.copy(blockedCount = 0)
        }
        siteExceptionRevision++
    }

    private fun detectFederatedLoginRequest(
        tabId: String,
        requestUrl: String,
        requestContext: ProtectionRequestContext,
    ) {
        if (!workerSettings.blockThirdPartyCookies) return
        val pageHost = requestContext.pageHost ?: return
        val provider = FederatedLoginRules.providerForSubresource(
            requestUrl = requestUrl,
            pageUrl = "https://$pageHost/",
        ) ?: return
        mainHandler.post {
            if (destroyed || selectedTabId != tabId) return@post
            val tab = tabs.firstOrNull { it.id == tabId } ?: return@post
            val currentHost = PrivacyRequestSanitizer.webHost(pageUrls[tabId] ?: tab.url)
            if (currentHost != pageHost || tab.profileId != requestContext.profileId) return@post
            if (navigationGenerations[tabId] != requestContext.navigationGeneration) return@post
            val pageUrl = pageUrls[tabId] ?: tab.url
            if (!workerSettings.blockThirdPartyCookies ||
                isSiteProtectionPaused(tabId, pageUrl) ||
                isFederatedLoginCompatibilityEnabled(tab, pageUrl) ||
                isCaptchaCompatibilityEnabled(tab, pageUrl)
            ) return@post
            val offerKey = "$pageHost:${provider.name}"
            if (federatedLoginOfferKeys[tabId] == offerKey) return@post
            federatedLoginOfferKeys[tabId] = offerKey
            if (!thirdPartyCookieNotices.claim(tab.profileId, pageHost, tab.isIncognito)) return@post
            federatedLoginOfferSequence++
            federatedLoginOffer = FederatedLoginOffer(
                token = federatedLoginOfferSequence,
                tabId = tabId,
                profileId = tab.profileId,
                pageHost = pageHost,
                provider = provider,
                isPrivate = tab.isIncognito,
                navigationGeneration = requestContext.navigationGeneration,
            )
        }
    }

    private fun isCurrentFederatedLoginOffer(offer: FederatedLoginOffer): Boolean {
        val tab = tabs.firstOrNull { it.id == offer.tabId } ?: return false
        val currentHost = PrivacyRequestSanitizer.webHost(pageUrls[tab.id] ?: tab.url)
        return selectedTabId == tab.id &&
            tab.profileId == offer.profileId &&
            tab.isIncognito == offer.isPrivate &&
            currentHost == offer.pageHost &&
            navigationGenerations[tab.id] == offer.navigationGeneration
    }

    private fun detectCaptchaRequest(
        tabId: String,
        requestUrl: String,
        requestContext: ProtectionRequestContext,
    ) {
        if (!workerSettings.blockThirdPartyCookies) return
        val pageHost = requestContext.pageHost ?: return
        val provider = CaptchaCompatibilityRules.providerForSubresource(
            requestUrl = requestUrl,
            pageUrl = "https://$pageHost/",
        ) ?: return
        mainHandler.post {
            if (destroyed || selectedTabId != tabId || !workerSettings.blockThirdPartyCookies) {
                return@post
            }
            val tab = tabs.firstOrNull { it.id == tabId } ?: return@post
            val pageUrl = pageUrls[tabId] ?: tab.url
            val currentHost = PrivacyRequestSanitizer.webHost(pageUrl)
            if (currentHost != pageHost || tab.profileId != requestContext.profileId) return@post
            if (navigationGenerations[tabId] != requestContext.navigationGeneration) return@post
            if (isSiteProtectionPaused(tabId, pageUrl) ||
                isFederatedLoginCompatibilityEnabled(tab, pageUrl) ||
                isCaptchaCompatibilityEnabled(tab, pageUrl)
            ) return@post
            queueCaptchaCompatibilityOffer(tabId, tab, pageHost, provider, requestContext)
        }
    }

    private fun offerCloudflareMainFrameChallenge(
        tabId: String,
        responseUrl: String,
        requestContext: ProtectionRequestContext,
    ) {
        if (!workerSettings.blockThirdPartyCookies) return
        val pageHost = requestContext.pageHost ?: return
        if (PrivacyRequestSanitizer.webHost(responseUrl) != pageHost) return
        if (destroyed || selectedTabId != tabId) return
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val pageUrl = pageUrls[tabId] ?: tab.url
        if (PrivacyRequestSanitizer.webHost(pageUrl) != pageHost) return
        if (tab.profileId != requestContext.profileId) return
        if (navigationGenerations[tabId] != requestContext.navigationGeneration) return
        if (isSiteProtectionPaused(tabId, pageUrl) ||
            isFederatedLoginCompatibilityEnabled(tab, pageUrl) ||
            isCaptchaCompatibilityEnabled(tab, pageUrl)
        ) return
        queueCaptchaCompatibilityOffer(
            tabId = tabId,
            tab = tab,
            pageHost = pageHost,
            provider = CaptchaProvider.Cloudflare,
            requestContext = requestContext,
        )
    }

    private fun queueCaptchaCompatibilityOffer(
        tabId: String,
        tab: BrowserTab,
        pageHost: String,
        provider: CaptchaProvider,
        requestContext: ProtectionRequestContext,
    ) {
        val offerKey = "${requestContext.navigationGeneration}:$pageHost:${provider.name}"
        val tabOfferKeys = captchaCompatibilityOfferKeys.computeIfAbsent(tabId) {
            ConcurrentHashMap.newKeySet()
        }
        if (!tabOfferKeys.add(offerKey)) return
        if (!thirdPartyCookieNotices.claim(tab.profileId, pageHost, tab.isIncognito)) return
        captchaCompatibilityOfferSequence++
        captchaCompatibilityOffer = CaptchaCompatibilityOffer(
            token = captchaCompatibilityOfferSequence,
            tabId = tabId,
            profileId = tab.profileId,
            pageHost = pageHost,
            provider = provider,
            isPrivate = tab.isIncognito,
            navigationGeneration = requestContext.navigationGeneration,
        )
    }

    private fun isCurrentCaptchaCompatibilityOffer(
        offer: CaptchaCompatibilityOffer,
    ): Boolean {
        val tab = tabs.firstOrNull { it.id == offer.tabId } ?: return false
        val currentHost = PrivacyRequestSanitizer.webHost(pageUrls[tab.id] ?: tab.url)
        return selectedTabId == tab.id &&
            tab.profileId == offer.profileId &&
            tab.isIncognito == offer.isPrivate &&
            currentHost == offer.pageHost &&
            navigationGenerations[tab.id] == offer.navigationGeneration
    }

    private fun isSiteProtectionPaused(tabId: String, pageUrl: String?): Boolean {
        val context = protectionRequestContexts[tabId] ?: return false
        return isSiteProtectionPaused(tabId, context, pageUrl)
    }

    private fun isSiteProtectionPaused(
        tabId: String,
        context: ProtectionRequestContext,
        pageUrl: String?,
    ): Boolean {
        val pageHost = pageUrl?.let(PrivacyRequestSanitizer::webHost) ?: context.pageHost ?: return false
        if (SiteExceptionRules.isPaused(pageHost, temporarySiteExceptions[tabId].orEmpty())) {
            return true
        }
        return !context.isIncognito && SiteExceptionRules.isPaused(
            pageHost,
            permanentSiteExceptions[context.profileId].orEmpty(),
        )
    }

    private fun updateProtectionRequestContext(tabId: String, pageUrl: String?) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val context = protectionRequestContextFor(tab, pageUrl ?: tab.url)
        synchronized(privacyEventLock) {
            protectionRequestContexts[tabId] = context
        }
    }

    private fun protectionRequestContextFor(
        tab: BrowserTab,
        pageUrl: String,
    ): ProtectionRequestContext {
        val pageHost = PrivacyRequestSanitizer.webHost(pageUrl)
        return ProtectionRequestContext(
            profileId = tab.profileId,
            isIncognito = tab.isIncognito,
            storageKey = GeckoProfileStorageRules.privacyStorageKey(tab),
            pageHost = pageHost,
            cookieBannerRemovalDisabled = pageHost == null ||
                isCookieBannerRemovalDisabled(tab, pageHost),
            navigationGeneration = navigationGenerations.getOrDefault(tab.id, 0),
        )
    }

    private fun siteExceptionHostsForTab(tabId: String): Set<String> {
        val context = protectionRequestContexts[tabId] ?: return emptySet()
        val temporary = temporarySiteExceptions[tabId].orEmpty()
        return if (context.isIncognito) {
            temporary
        } else {
            temporary + permanentSiteExceptions[context.profileId].orEmpty()
        }
    }

    private fun sitePrivacyOverridesFor(tab: BrowserTab): Map<String, SitePrivacyOverrides> {
        val temporary = temporarySitePrivacyOverrides[tab.id].orEmpty()
        if (tab.isIncognito) return temporary
        val permanent = permanentSitePrivacyOverrides[tab.profileId].orEmpty()
        if (temporary.isEmpty()) return permanent
        return permanent + temporary
    }

    private fun forcedVerticalScrollHostsForTab(
        tabId: String,
        pageUrl: String? = null,
    ): Set<String> {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return emptySet()
        val overridesByHost = sitePrivacyOverridesFor(tab)
        val forcedHosts = overridesByHost.asSequence()
            .filter { (_, overrides) -> overrides.forceVerticalScrolling == true }
            .map { (host, _) -> host }
            .toMutableSet()
        val pageHost = PrivacyRequestSanitizer.webHost(pageUrl ?: pageUrls[tabId] ?: tab.url)
        if (pageHost != null && SitePrivacyOverrideRules.forceVerticalScrolling(
                overrides = overridesByHost[pageHost],
                bundledDefault = bundledSitePrivacyDefaults.forceVerticalScrolling(pageHost),
            )
        ) {
            forcedHosts += pageHost
        }
        return forcedHosts
    }

    private fun isCookieBannerRemovalDisabled(tab: BrowserTab, host: String): Boolean =
        SitePrivacyOverrideRules.cookieBannerRemovalDisabled(
            overrides = sitePrivacyOverridesFor(tab)[host],
            bundledDefault = bundledSitePrivacyDefaults.cookieBannerRemovalDisabled(host),
        )

    private fun isForcedVerticalScrolling(tab: BrowserTab, host: String): Boolean =
        SitePrivacyOverrideRules.forceVerticalScrolling(
            overrides = sitePrivacyOverridesFor(tab)[host],
            bundledDefault = bundledSitePrivacyDefaults.forceVerticalScrolling(host),
        )

    private fun isPageZoomingForced(tab: BrowserTab, host: String): Boolean =
        SitePrivacyOverrideRules.forcePageZooming(sitePrivacyOverridesFor(tab)[host])

    private fun isSafeAreaForced(tab: BrowserTab, host: String): Boolean =
        SitePrivacyOverrideRules.forceSafeArea(sitePrivacyOverridesFor(tab)[host])

    private fun isFederatedLoginCompatibilityEnabled(tab: BrowserTab, pageUrl: String?): Boolean {
        val host = PrivacyRequestSanitizer.webHost(pageUrl ?: tab.url) ?: return false
        return SitePrivacyOverrideRules.thirdPartyLoginAllowed(sitePrivacyOverridesFor(tab)[host])
    }

    private fun isFederatedLoginCompatibilityEnabled(tabId: String, pageUrl: String?): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        return isFederatedLoginCompatibilityEnabled(tab, pageUrl)
    }

    private fun isCaptchaCompatibilityEnabled(tab: BrowserTab, pageUrl: String?): Boolean {
        val host = PrivacyRequestSanitizer.webHost(pageUrl ?: tab.url) ?: return false
        return SitePrivacyOverrideRules.captchaCompatibilityAllowed(
            sitePrivacyOverridesFor(tab)[host],
        )
    }

    private fun isCaptchaCompatibilityEnabled(tabId: String, pageUrl: String?): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        return isCaptchaCompatibilityEnabled(tab, pageUrl)
    }

    private fun isSafeAreaForced(tabId: String): Boolean {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val host = PrivacyRequestSanitizer.webHost(pageUrls[tabId] ?: tab.url) ?: return false
        return isSafeAreaForced(tab, host)
    }

    private fun isExternalLinkPreviewSafeAreaForced(view: View): Boolean {
        val runtime = externalLinkPreviewRuntime
            ?.takeIf { it.binding.view === view }
            ?: return false
        val pageUrl = externalLinkPreviewState
            ?.takeIf { it.sessionId == runtime.sessionId }
            ?.currentUrl
            ?: runtime.policyTab.url
        val host = PrivacyRequestSanitizer.webHost(pageUrl) ?: return false
        return isSafeAreaForced(runtime.policyTab, host)
    }

    private fun isCookieBannerRemovalEnabled(tabId: String, pageUrl: String?): Boolean {
        if (!workerSettings.hideCookieConsent || isSiteProtectionPaused(tabId, pageUrl)) return false
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val host = PrivacyRequestSanitizer.webHost(pageUrl ?: tab.url) ?: return false
        return !isCookieBannerRemovalDisabled(tab, host)
    }

    private fun reloadTabWithProtection(tabId: String) {
        updateProtectionRequestContext(tabId, pageUrls[tabId])
        val session = browserEngineSessionFor(tabId)
        geckoPrivacyPolicyFor(tabId)?.let { policy ->
            session.updatePrivacyPolicy(policy) {
                session.execute(BrowserEngineCommands.reload())
            }
        }
    }

    private fun refreshProtectionForProfile(profileId: String) {
        tabs.asSequence()
            .filter { tab -> tab.profileId == profileId && !tab.isIncognito }
            .forEach { tab ->
                updateProtectionRequestContext(tab.id, pageUrls[tab.id] ?: tab.url)
                browserEngineSessions[tab.id]?.let { session ->
                    geckoPrivacyPolicyFor(tab.id)?.let { policy ->
                        session.updatePrivacyPolicy(policy)
                    }
                }
            }
    }

    private fun recreateEngineSessions(
        tabIds: Set<String>,
        reloadImmediately: Boolean = false,
    ) {
        if (tabIds.isEmpty()) return
        tabIds.forEach(::closeBrowserEngineSession)
        engineViewRevision++
        if (reloadImmediately) {
            tabIds.forEach { tabId ->
                tabs.firstOrNull { tab -> tab.id == tabId && tab.url != BLANK_URL }
                    ?.let { browserEngineSessionFor(tabId) }
            }
        }
    }

    private fun recreateSystemWebViewSessionsForAppearance() {
        val tabIds = browserEngineSessions.keys.toSet()
        if (tabIds.isEmpty()) return
        browserEngineSessions.forEach { (tabId, session) ->
            session.transientPlatformViewStateSnapshot()?.let { state ->
                transientPlatformViewStates[tabId] = state
            }
        }
        try {
            recreateEngineSessions(tabIds, reloadImmediately = true)
        } finally {
            transientPlatformViewStates.keys.removeAll(tabIds)
        }
    }

    private fun prepareIncognitoProfileForRemoval() {
        if (geckoLinkPeekBindings.isNotEmpty()) contentActions.dismiss()
    }

    private fun clearUnusedIncognitoProfiles() {
        val remaining = tabs.asSequence()
            .filter(BrowserTab::isIncognito)
            .mapTo(mutableSetOf(), BrowserTab::profileId)
        thirdPartyCookieNotices.retainPrivateProfiles(remaining)
        if (remaining.isEmpty()) clearIncognitoProfile()
        else browserEngineSessionFactory.clearPrivateData(remaining)
    }

    private fun clearIncognitoProfile() {
        thirdPartyCookieNotices.clearPrivate()
        webContentSafeAreaSession.clearPrivate()
        browserEngineSessionFactory.clearPrivateData()
        privateExternalAppSiteExceptions = emptyList()
        pendingExternalAppFeedback?.takeIf { it.feedback.isPrivate }
            ?.let { dismissExternalAppFeedback(it.feedback.id) }
        incognitoRuleHits.clear()
        temporaryMutedDomains.clear()
        temporaryStatusBarScrollDisabledDomains.clear()
        temporaryDesktopViewDomains.clear()
        temporaryAlwaysBlockPopupDomains.clear()
        permissionRepository.clearPrivateSession()
        permissionRevision++
        if (ephemeralRuleIds.isNotEmpty()) {
            filterRules.removeAll { it.id in ephemeralRuleIds }
            ephemeralRuleIds.clear()
            onFilterRulesChanged(persist = false)
        }
    }

    private fun updateSelectedTabId(tabId: String) {
        if (selectedTabId != tabId) {
            cancelPendingHttpAuthChallenge()
            externalAppFeedback?.let { dismissExternalAppFeedback(it.id) }
        }
        if (contentActions.sourceTabId != null && contentActions.sourceTabId != tabId) {
            contentActions.dismiss()
        }
        val previousTabId = selectedTabId
        if (previousTabId != tabId) {
            captureMissingVisiblePreview(previousTabId, departing = true)
            markResidentSessionAccess(previousTabId)
            markResidentSessionAccess(tabId)
        }
        if (
            previousTabId != tabId &&
            geckoMediaPresentation?.tabId != previousTabId
        ) {
            browserEngineSessions[previousTabId]?.setActive(false)
        }
        if (previousTabId != tabId) {
            browserEngineSessions[previousTabId]?.setSelectedPriority(false)
        }
        selectedTabId = tabId
        refreshWebAnnotationBinding()
        refreshFormDraftBinding()
        recordSessionDiagnostic(BrowserSessionDiagnostics.Event.Selected, tabId)
        if (previousTabId != tabId) {
            browserEngineSessions[tabId]?.setSelectedPriority(true)
            scheduleSelectedAddressBarAutoDockProbe()
            refreshGeckoScrollMetricsPolicies(previousTabId, tabId)
            publishFullscreenVideoState()
            browserEngineSessions[tabId]?.setActive(
                isActivityResumed && externalLinkPreviewState == null,
            )
            if (!BuildConfig.SYSTEM_WEBVIEW_ONLY && usesGeckoEngine) {
                browserEngineSessionFactory.notifySelectedExtensionTabChanged()
                castMediaCandidate = geckoMediaStates[tabId]?.let { state ->
                    geckoCastMediaCandidate(tabId, state)
                }
                notifyMediaStateChanged()
            }
        }
    }

    private fun captureMissingVisiblePreview(tabId: String, departing: Boolean) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        if (
            tabId != selectedTabId ||
            tabId in previews ||
            externalLinkPreviewState != null ||
            tab.profileId != activeProfileId ||
            tab.profileId in lockedProfileIds ||
            isSyncedProfile(tab.profileId) ||
            (departing && tab.isLoading)
        ) return
        // Seed a missing preview while the compositor owns the visible surface.
        captureVisiblePreview(tabId, acceptAfterDeparture = departing)
    }

    private fun destroyLinkPeekPreviewSessions() {
        geckoLinkPeekBindings.keys.toList().forEach(::releaseLinkPeekPreviewView)
    }

    private fun isDomainMuted(tab: BrowserTab, pageUrl: String?): Boolean {
        val mutedDomains = if (tab.isIncognito) {
            temporaryMutedDomains[tab.profileId]
        } else {
            permanentMutedDomains[tab.profileId]
        }
        return DomainMuteRules.isMuted(pageUrl, mutedDomains.orEmpty())
    }

    private fun isTabAudioMuted(tab: BrowserTab, pageUrl: String?): Boolean =
        GeckoExtensionChromeRules.effectiveAudioMuted(
            domainMuted = isDomainMuted(tab, pageUrl),
            extensionOverride = extensionTabMuteOverrides[tab.id],
        )

    private fun setExtensionTabMuted(tabId: String, muted: Boolean): Boolean {
        val tab = tabs.firstOrNull { candidate -> candidate.id == tabId } ?: return false
        extensionTabMuteOverrides[tabId] = muted
        browserEngineSessions[tabId]?.setAudioMuted(
            isTabAudioMuted(tab, pageUrls[tabId] ?: tab.url),
        )
        return true
    }

    private fun isDesktopView(tab: BrowserTab, pageUrl: String?): Boolean {
        val desktopDomains = if (tab.isIncognito) {
            temporaryDesktopViewDomains[tab.profileId]
        } else {
            permanentDesktopViewDomains[tab.profileId]
        }
        return DesktopSiteRules.isDesktopView(pageUrl, desktopDomains.orEmpty())
    }

    private fun isAlwaysBlockPopupsEnabled(tab: BrowserTab, pageUrl: String?): Boolean {
        val domains = if (tab.isIncognito) {
            temporaryAlwaysBlockPopupDomains[tab.profileId]
        } else {
            permanentAlwaysBlockPopupDomains[tab.profileId]
        }
        return PopupSiteRules.shouldAlwaysBlock(pageUrl, domains.orEmpty())
    }

    private fun reloadDesktopViewDomain(
        profileId: String,
        isIncognito: Boolean,
        domain: String,
    ) {
        tabs.asSequence()
            .filter { tab -> tab.profileId == profileId && tab.isIncognito == isIncognito }
            .filter { tab ->
                DesktopSiteRules.domainForUrl(pageUrls[tab.id] ?: tab.url) == domain
            }
            .forEach { tab ->
                val session = browserEngineSessionFor(tab.id)
                session.setDesktopMode(isDesktopView(tab, pageUrls[tab.id] ?: tab.url))
                session.execute(BrowserEngineCommands.reload())
            }
    }

    private fun desktopViewDomains(tab: BrowserTab): Set<String> = if (tab.isIncognito) {
        temporaryDesktopViewDomains[tab.profileId].orEmpty()
    } else {
        permanentDesktopViewDomains[tab.profileId].orEmpty()
    }

    private fun refreshDomainMuteForProfile(profileId: String, isIncognito: Boolean) {
        tabs.filter { it.profileId == profileId && it.isIncognito == isIncognito }
            .forEach { tab -> refreshDomainMuteForTab(tab.id) }
    }

    private fun refreshDomainMuteForTab(tabId: String) {
        val tab = tabs.firstOrNull { it.id == tabId } ?: return
        val session = browserEngineSessions[tabId] ?: return
        session.setAudioMuted(isTabAudioMuted(tab, pageUrls[tabId] ?: tab.url))
    }

    private companion object {
        val ANIMATION_POLICY_REVISIONS = AtomicLong(0L)
        val PRIVACY_SIGNAL_REVISIONS = AtomicLong(0L)
        val ALL_WEB_ORIGINS = setOf("*")
        val WEB_SCHEMES = setOf("http", "https")
        val SAFE_AREA_INSET_TYPES =
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        val NON_IME_INSET_TYPES = intArrayOf(
            WindowInsetsCompat.Type.statusBars(),
            WindowInsetsCompat.Type.navigationBars(),
            WindowInsetsCompat.Type.captionBar(),
            WindowInsetsCompat.Type.systemGestures(),
            WindowInsetsCompat.Type.mandatorySystemGestures(),
            WindowInsetsCompat.Type.tappableElement(),
            WindowInsetsCompat.Type.displayCutout(),
        )
        const val PREVIEW_CAPTURE_TIMEOUT_MS = 64L
        const val ADDRESS_BAR_AUTO_DOCK_PROBE_DELAY_MILLIS = 350L
        const val PAGE_TRANSLATION_CONTENT_CHECK_DELAY_MILLIS = 2_500L
        const val PAGE_TRANSLATION_CONTENT_RETRY_DELAY_MILLIS = 2_500L
        const val PAGE_TRANSLATION_EMPTY_CHECKS_REQUIRED = 2
        const val CAMERA_FACING_EXTRA = "android.intent.extras.CAMERA_FACING"
        const val CAMERA_FACING_BACK = 0
        const val CAMERA_FACING_FRONT = 1
        const val GECKO_PREVIEW_CAPTURE_TIMEOUT_MS = 1_000L
        const val BOTTOM_BAR_COLLAPSE_THRESHOLD_DP = 24f
        const val BOTTOM_BAR_EXPAND_THRESHOLD_DP = 16f
        const val PREVIEW_NEAR_BLACK_CHANNEL_MAX = 16
        const val BLOCKER_COUNT_FLUSH_DELAY_MS = 250L
        const val SYNC_REFRESH_INTERVAL_MILLIS = 15_000L
        const val SYNC_NAVIGATION_DEBOUNCE_MILLIS = 450L
        const val FAVORITE_FAVICON_RECYCLE_DELAY_MILLIS = 64L
        const val MAX_COSMETIC_DOCUMENT_START_RULES = 64
        const val MAX_GENERIC_POLICY_HOST_LENGTH = 253
        const val MAX_GENERIC_POLICY_CACHE_ENTRIES = 64
        const val MAX_REPORTED_ALLOW_DECISIONS = 64
        const val MAX_TLS_MAIN_FRAME_TARGETS = 16
        const val MAX_CONTEXT_LINK_TITLE_CHARS = 500
        const val MAX_WEB_MEDIA_TITLE_LENGTH = 160
        const val MAX_WEB_MEDIA_ORIGIN_LENGTH = 255
        const val MAX_WEB_MEDIA_CHANNELS_PER_WEBVIEW = 32
        const val MAX_RETIRED_WEB_MEDIA_DOCUMENTS = 64
        const val MAX_WEB_MEDIA_MESSAGES_PER_WINDOW = 128
        const val WEB_MEDIA_RATE_WINDOW_MILLIS = 1_000L
        const val AUTO_DE_AMP_LOOP_GUARD_MILLIS = 15_000L
        const val PICTURE_IN_PICTURE_FALLBACK_GRACE_MILLIS = 900L
        const val PICTURE_IN_PICTURE_EXIT_GUARD_DELAY_MILLIS = 350L
        const val MEDIA_LAYOUT_RESTORATION_INSET_TIMEOUT_MILLIS = 350L
        const val MEDIA_LAYOUT_RESTORATION_POLICY_TIMEOUT_MILLIS = 2_000L
        const val MEDIA_LAYOUT_RESTORATION_FRAME_TIMEOUT_MILLIS = 500L
        val PICTURE_IN_PICTURE_PLAY_RETRY_DELAYS_MILLIS = longArrayOf(250L, 1_000L, 2_000L)
        val EXTERNAL_NAVIGATION_ROLLBACK_RESUME_RETRY_DELAYS_MILLIS =
            longArrayOf(250L, 1_000L)
        const val NATIVE_AUTOFILL_VIEW_RETENTION_MILLIS = 120_000L
        const val PICTURE_IN_PICTURE_TRANSITION_TIMEOUT_MILLIS = 5_000L
        const val WEB_PICTURE_IN_PICTURE_FULLSCREEN_CLEANUP_DELAY_MILLIS = 250L
        const val WEB_PICTURE_IN_PICTURE_REQUEST_TIMEOUT_MILLIS = 5_000L
        const val WEB_PERMISSION_REQUEST_CODE = 7_041
        const val FILE_CHOOSER_REQUEST_CODE = 7_042
    }

    private data class PendingPermissionAccess(
        val identity: PermissionRequestIdentity,
        val site: PermissionSiteKey,
        val requested: Set<SitePermission>,
        val allowed: Set<SitePermission>,
        val prompted: Set<SitePermission>,
        val kind: PendingPermissionKind,
        val requestToken: Any,
        val onPromptShown: (() -> Unit)?,
        val promptId: Long?,
        val awaitingRuntime: Boolean,
        val delivery: PermissionResponseDelivery,
    )

    private data class PendingHttpAuthChallenge(
        val promptId: Long,
        val tabId: String,
            val geckoSession: AndroidBrowserEngineSessionPort?,
        val navigationGeneration: Int,
        val confirm: (String, String) -> Unit,
        val dismiss: () -> Unit,
    )

    private data class PendingGeckoAndroidPermissionRequest(
        val tabId: String,
        val session: AndroidBrowserEngineSessionPort,
        val navigationGeneration: Int,
        val request: BrowserEngineAndroidPermissionRequest,
    )

    private data class PendingWebPrompt(
        val promptId: Long,
        val tabId: String,
        val session: AndroidBrowserEngineSessionPort,
        val navigationGeneration: Int,
        val response: BrowserEngineWebPromptResponse,
    )

    private enum class PendingPermissionKind {
        WebResource,
        Geolocation,
        Gecko,
    }

    private data class PendingFileChooser(
        val identity: FileChooserIdentity,
        val delivery: FileChooserResultDelivery<Array<Uri>?>,
        val geckoSession: AndroidBrowserEngineSessionPort?,
        val allowMultiple: Boolean,
        val acceptTypes: Array<String>,
        val captureOutput: FileCaptureOutput?,
    )

    private data class FileCaptureOutput(
        val uri: Uri,
        val mimeType: String,
    )

    private data class ProtectionRequestContext(
        val profileId: String,
        val isIncognito: Boolean,
        val storageKey: String,
        val pageHost: String?,
        val cookieBannerRemovalDisabled: Boolean,
        val navigationGeneration: Int,
        val pendingFilterHits: ConcurrentHashMap<String, AtomicInteger> = ConcurrentHashMap(),
    )

    private data class LinkPeekProtectionState(
        val pageUrl: String,
        val requestContext: ProtectionRequestContext,
    )

    private sealed interface ExternalLinkPreviewEngineBinding {
        val view: View

        data class Gecko(
            val session: AndroidBrowserEngineSessionPort,
            override val view: View,
        ) : ExternalLinkPreviewEngineBinding
    }

    private data class ExternalLinkPreviewRuntime(
        val sessionId: Long,
        val generation: Int,
        val policyTab: BrowserTab,
        val binding: ExternalLinkPreviewEngineBinding,
        var hasStarted: Boolean = false,
        var lastEngineEvent: BrowserEngineEvent? = null,
        var lastHistoryEvent: GeckoCandyTrailHistoryEvent? = null,
        var downloadGrant: ExternalPreviewDownloadGrant? = null,
        var pendingInternalNavigationUrl: String? = null,
        var downloadNavigationRevision: Int = 0,
        var backdropBlurRegion: BrowserBackdropBlurRegion? = null,
        var safeAreaNavigationGeneration: Int = generation,
        var nativeTopSafeArea: Boolean = false,
        var nativeTopHeaderSafeArea: Boolean = false,
    ) {
        val geckoBinding: ExternalLinkPreviewEngineBinding.Gecko
            get() = binding as ExternalLinkPreviewEngineBinding.Gecko

        val wasInterrupted: Boolean
            get() = lastEngineEvent?.type == BrowserEngineEventType.Crashed ||
                lastEngineEvent?.type == BrowserEngineEventType.Closed
    }
}

private fun defaultSearchSuggestionProvider(): SearchSuggestionProvider =
    if (BuildConfig.FOSS_DISTRIBUTION) {
        SearchSuggestionProvider.None
    } else {
        SearchSuggestionProvider.DuckDuckGo
    }

enum class CapsuleSaveResult {
    PinRequested,
    PinningUnsupported,
    PinRequestFailed,
    Updated,
    UpdateFailed,
    IconSaveFailed,
    LimitReached,
    Invalid,
}

private fun BrowserTab.toCandyTrailForkTab() = CandyTrailForkTab(
    id = id,
    profileId = profileId,
    isIncognito = isIncognito,
)
