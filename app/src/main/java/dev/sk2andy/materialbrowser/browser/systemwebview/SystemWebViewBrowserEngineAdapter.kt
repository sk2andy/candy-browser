package dev.sk2andy.materialbrowser.browser.systemwebview

import dev.sk2andy.materialbrowser.browser.annotation.WebTextSelectionAction
import dev.sk2andy.materialbrowser.data.TabPreviewCaptureRules
import dev.sk2andy.materialbrowser.data.AppLogEvent
import dev.sk2andy.materialbrowser.data.AppLogging

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.UiThread
import androidx.core.graphics.Insets
import androidx.core.view.DisplayCutoutCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.JavaScriptExecutionWorld
import androidx.webkit.ProfileStore
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dev.sk2andy.materialbrowser.blocking.ContentBlocker
import dev.sk2andy.materialbrowser.blocking.ConsentRequestRules
import dev.sk2andy.materialbrowser.blocking.CandyDecisionAction
import dev.sk2andy.materialbrowser.blocking.CandyMatcherSnapshot
import dev.sk2andy.materialbrowser.browser.PageTextExtraction
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineCapabilities
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.AntiFingerprintingRules
import dev.sk2andy.materialbrowser.browser.AntiFingerprintingScript
import dev.sk2andy.materialbrowser.browser.BrowserEngineAuthPromptRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineAuthPromptResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineBooleanResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineContentPermissionRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineFileCapture
import dev.sk2andy.materialbrowser.browser.BrowserEngineFilePromptRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineFilePromptResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineMediaPermissionRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineNavigationTarget
import dev.sk2andy.materialbrowser.browser.BrowserEnginePermissionSetResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollListener
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollMetrics
import dev.sk2andy.materialbrowser.browser.BrowserPreviewBitmapRenderer
import dev.sk2andy.materialbrowser.browser.BrowserViewportRect
import dev.sk2andy.materialbrowser.browser.PrivacySignalDocumentScript
import dev.sk2andy.materialbrowser.browser.PrivacySignalSettings
import dev.sk2andy.materialbrowser.browser.TextInputOcclusionProbeMode
import dev.sk2andy.materialbrowser.browser.TextInputOcclusionProbeResult
import dev.sk2andy.materialbrowser.browser.TextInputOcclusionScript
import dev.sk2andy.materialbrowser.browser.BrowserEngineWebPromptRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineWebPromptResponse
import dev.sk2andy.materialbrowser.browser.BrowserWebPromptKind
import dev.sk2andy.materialbrowser.browser.DesktopSiteRules
import dev.sk2andy.materialbrowser.browser.DesktopViewportScript
import dev.sk2andy.materialbrowser.browser.FederatedLoginRules
import dev.sk2andy.materialbrowser.browser.VideoAutoplayBlockerScript
import dev.sk2andy.materialbrowser.browser.WebRtcBlockerScript
import dev.sk2andy.materialbrowser.browser.WebRtcProtectionMode
import dev.sk2andy.materialbrowser.browser.WebRtcProtectionRules
import dev.sk2andy.materialbrowser.browser.WebContentAnimationPolicyScript
import dev.sk2andy.materialbrowser.browser.WebContentTopInsetTransitionRules
import dev.sk2andy.materialbrowser.browser.smoothWebContentTopInsetChange
import dev.sk2andy.materialbrowser.browser.engine.AndroidBrowserEngineFactory
import dev.sk2andy.materialbrowser.browser.engine.BrowserEngineContentKind
import dev.sk2andy.materialbrowser.browser.integration.BrowserUriPolicy
import dev.sk2andy.materialbrowser.browser.systemwebview.credentials.SystemWebViewCredentials
import dev.sk2andy.materialbrowser.browser.systemwebview.commands.WebViewProfileCookies
import dev.sk2andy.materialbrowser.browser.systemwebview.commands.WebViewSiteData
import dev.sk2andy.materialbrowser.browser.gecko.AndroidBrowserEngineSessionPort
import dev.sk2andy.materialbrowser.browser.gecko.BrowserEngineEventSink
import dev.sk2andy.materialbrowser.browser.gecko.BrowserEnginePreviewCapture
import dev.sk2andy.materialbrowser.browser.gecko.BrowserEngineOffscreenSurface
import dev.sk2andy.materialbrowser.browser.gecko.BrowserEnginePreparedSession
import dev.sk2andy.materialbrowser.browser.gecko.GeckoCloseRequestListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoAndroidPermissionRequestListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoAuthPromptListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoBrowsingData
import dev.sk2andy.materialbrowser.browser.gecko.GeckoBrowserHistoryState
import dev.sk2andy.materialbrowser.browser.gecko.GeckoCandyTrailHistoryEventSink
import dev.sk2andy.materialbrowser.browser.gecko.GeckoCandyTrailHistoryTracker
import dev.sk2andy.materialbrowser.browser.gecko.GeckoContentPermissionRequestListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoContextDownloadRequest
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadCancellation
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadFailure
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadResponseListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadTransferListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadTransferStart
import dev.sk2andy.materialbrowser.browser.gecko.GeckoExternalDownloadResponse
import dev.sk2andy.materialbrowser.browser.gecko.GeckoFilePromptListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoFindResult
import dev.sk2andy.materialbrowser.browser.gecko.GeckoFullscreenStateListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoMainFrameNavigationRequest
import dev.sk2andy.materialbrowser.browser.gecko.GeckoMediaCommand
import dev.sk2andy.materialbrowser.browser.gecko.GeckoMediaPermissionRequestListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoMediaSessionState
import dev.sk2andy.materialbrowser.browser.gecko.GeckoMediaSessionStateListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoNavigationRequestDecision
import dev.sk2andy.materialbrowser.browser.gecko.GeckoNavigationRequestListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoNewSessionListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoNewSessionRequest
import dev.sk2andy.materialbrowser.browser.gecko.GeckoPrivacyEvent
import dev.sk2andy.materialbrowser.browser.gecko.GeckoPrivacyEventSink
import dev.sk2andy.materialbrowser.browser.gecko.GeckoPrivacyPolicy
import dev.sk2andy.materialbrowser.browser.gecko.GeckoToppingHostState
import dev.sk2andy.materialbrowser.browser.gecko.GeckoToppingInteractionDelegate
import dev.sk2andy.materialbrowser.browser.gecko.GeckoViewInsetHost
import dev.sk2andy.materialbrowser.browser.gecko.GeckoViewInsetLayout
import dev.sk2andy.materialbrowser.browser.gecko.GeckoViewInsets
import dev.sk2andy.materialbrowser.browser.gecko.GeckoWebPromptListener
import dev.sk2andy.materialbrowser.browser.permissions.SitePermission
import dev.sk2andy.materialbrowser.browser.userscript.UserScript
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptMenuCommand
import dev.sk2andy.materialbrowser.browser.userscript.UserScriptRuntime
import dev.sk2andy.materialbrowser.data.BrowserDownloadRequestFactory
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.DownloadStorage
import dev.sk2andy.materialbrowser.data.UserScriptValueStore
import dev.sk2andy.materialbrowser.recall.RecallExtractionScript
import dev.sk2andy.materialbrowser.reader.ReaderExtractionScript
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineCommand
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineCommandType
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineEvent
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineEventType
import java.io.ByteArrayInputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Android System WebView runtime. No Gecko type is instantiated by this adapter. */
private data class SystemWebViewRequestPrivacyState(
    val policy: GeckoPrivacyPolicy,
    val candyMatcher: CandyMatcherSnapshot,
)

private class SystemWebViewPreparedSession(
    val opener: SystemWebViewBrowserEngineSession,
    val openerUrl: String?,
) : BrowserEnginePreparedSession {
    var claimed = false
    var adoptedSession: SystemWebViewBrowserEngineSession? = null
}

internal class SystemWebViewBrowserEngineFactory(
    private val context: Context,
    cleanupPrivateProfiles: Boolean = true,
) : AndroidBrowserEngineFactory {
    override val kind = AndroidBrowserEngineKind.SystemWebView
    override val capabilities = AndroidBrowserEngineCapabilities.SystemWebView
    override val runtimeVersionName: String?
        get() = WebView.getCurrentWebViewPackage()?.versionName

    private var scripts = emptyList<UserScript>()
    private var toppingDelegate = GeckoToppingInteractionDelegate.None
    private var toppingStateListener: (GeckoToppingHostState) -> Unit = {}
    private var blockThirdPartyCookies = true
    private var webRtcProtectionMode = WebRtcProtectionMode.Default
    private var fontSizeFactor = 1f
    private var forceDarkWebsites = false
    private val sessions = mutableSetOf<SystemWebViewBrowserEngineSession>()
    private val preparedSessions = mutableMapOf<String, SystemWebViewPreparedSession>()
    private val knownCookieManagers = mutableMapOf<String, CookieManager>()
    private val privateProfiles = WebViewPrivateProfiles()
    private val toppingRuntime = UserScriptRuntime(
        valueStore = UserScriptValueStore(context.applicationContext),
        onMenuCommandsChanged = { tabId, commands ->
            toppingDelegate.onMenuCommandsChanged(tabId, commands)
        },
        onOpenTab = { request -> toppingDelegate.onOpenTab(request) },
    )
    private val contentBlocker = ContentBlocker(context.applicationContext)

    init {
        if (cleanupPrivateProfiles) cleanupStalePrivateProfiles()
        contentBlocker.prepareConsentScript()
        contentBlocker.prepareCosmeticRules()
    }

    override fun reconcileToppings(scripts: List<UserScript>) {
        this.scripts = scripts.toList()
        sessions.forEach { it.installToppings(this.scripts) }
        toppingStateListener(GeckoToppingHostState.Ready)
    }

    override fun setToppingHostStateListener(listener: (GeckoToppingHostState) -> Unit) {
        toppingStateListener = listener
        listener(GeckoToppingHostState.Ready)
    }

    override fun setToppingInteractionDelegate(delegate: GeckoToppingInteractionDelegate) {
        toppingDelegate = delegate
    }

    override fun invokeToppingMenuCommand(command: UserScriptMenuCommand) {
        toppingRuntime.invokeMenuCommand(command)
    }

    override fun clearToppingValues(scriptId: String) {
        toppingRuntime.clearValues(scriptId)
    }

    override fun clearBrowsingData(data: GeckoBrowsingData, onComplete: (Boolean) -> Unit) {
        when (data) {
            GeckoBrowsingData.AllCaches -> {
                sessions.forEach { it.clearCache() }
                onComplete(true)
            }
            GeckoBrowsingData.Cookies -> clearCookies(onComplete)
            GeckoBrowsingData.All -> {
                sessions.forEach { it.clearAllData() }
                android.webkit.WebStorage.getInstance().deleteAllData()
                clearCookies(onComplete)
            }
        }
    }

    override fun clearAllData(onComplete: (Boolean) -> Unit) =
        clearBrowsingData(GeckoBrowsingData.All, onComplete)

    override fun requestProfileDataDeletion(profileId: String): Boolean {
        if (!supportsMultiProfile() || profileId.isBlank()) return false
        return runCatching {
            val name = WebViewProfileRules.isolatedProfileName(profileId)
            val store = ProfileStore.getInstance()
            name !in store.allProfileNames || store.deleteProfile(name)
        }.getOrDefault(false)
    }

    override fun setBlockThirdPartyCookies(blocked: Boolean) {
        blockThirdPartyCookies = blocked
        sessions.forEach { it.setGlobalThirdPartyCookieBlocking(blocked) }
    }

    override fun setWebRtcProtectionMode(mode: WebRtcProtectionMode) {
        webRtcProtectionMode = mode
        sessions.forEach { it.setWebRtcProtectionMode(mode) }
    }

    override fun setWebContentFontSizeFactor(factor: Float) {
        fontSizeFactor = factor.coerceIn(0.5f, 2f)
        sessions.forEach { it.setFontSizeFactor(fontSizeFactor) }
    }

    override fun setForceDarkWebsites(enabled: Boolean) {
        forceDarkWebsites = enabled
        sessions.forEach { it.setForceDarkWebsites(enabled) }
    }

    override fun clearPrivateData(remainingProfileIds: Set<String>) {
        if (!supportsMultiProfile()) return
        // WebKit can reject deletion of a loaded profile until process exit. Retire its
        // name before starting asynchronous cleanup so a new tab cannot reuse its data.
        privateProfiles.releaseExcept(remainingProfileIds).forEach { name ->
            knownCookieManagers.remove(name)
            if (deleteProfileIfPresent(name)) return@forEach
            val profile = ProfileStore.getInstance().getProfile(name) ?: return@forEach
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
                WebStorageCompat.deleteBrowsingData(profile.webStorage) {}
            } else {
                val cookies = profile.cookieManager
                cookies.removeAllCookies { cookies.flush() }
                profile.webStorage.deleteAllData()
            }
        }
    }

    override fun shutdown() {
        preparedSessions.clear()
        clearPrivateData()
        knownCookieManagers.clear()
    }

    override fun prepareSession(tabId: String, session: BrowserEnginePreparedSession): Boolean {
        val prepared = session as? SystemWebViewPreparedSession ?: return false
        if (tabId.isBlank() || prepared.claimed || prepared.opener !in sessions ||
            preparedSessions.containsKey(tabId)
        ) return false
        prepared.claimed = true
        preparedSessions[tabId] = prepared
        return true
    }

    override fun create(
        tabId: String,
        profileId: String,
        isolationEnabled: Boolean,
        isPrivate: Boolean,
        contentKind: BrowserEngineContentKind,
        privacyPolicy: GeckoPrivacyPolicy,
        privacyEventSink: GeckoPrivacyEventSink,
        trailHistoryEventSink: GeckoCandyTrailHistoryEventSink,
        eventSink: BrowserEngineEventSink,
    ): AndroidBrowserEngineSessionPort {
        val prepared = preparedSessions.remove(tabId)
        check(prepared == null || prepared.opener.matchesPopupContext(
            profileId = profileId,
            isolationEnabled = isolationEnabled,
            isPrivate = isPrivate,
        )) { "Prepared System WebView popup does not match Candy tab context" }
        val assignment = WebViewProfileRules.assignment(
            profileId = profileId,
            isolationEnabled = isolationEnabled,
            isPrivate = isPrivate,
            multiProfileSupported = supportsMultiProfile(),
            privateProfiles = privateProfiles,
        )
        return SystemWebViewBrowserEngineSession(
            context = context,
            tabId = tabId,
            profileId = profileId,
            isolationEnabled = isolationEnabled,
            isPrivate = isPrivate,
            contentKind = contentKind,
            allowsToppings = contentKind != BrowserEngineContentKind.LinkPeek,
            profileAssignment = assignment,
            contentBlocker = contentBlocker,
            toppingRuntime = toppingRuntime,
            initialScripts = scripts,
            initialPrivacyPolicy = privacyPolicy,
            privacyEventSink = privacyEventSink,
            trailHistoryEventSink = trailHistoryEventSink,
            eventSink = eventSink,
            blockThirdPartyCookies = blockThirdPartyCookies,
            initialWebRtcProtectionMode = webRtcProtectionMode,
            fontSizeFactor = fontSizeFactor,
            forceDarkWebsites = forceDarkWebsites,
            onClosed = sessions::remove,
            preparedPopup = prepared,
        ).also { session ->
            prepared?.adoptedSession = session
            sessions += session
            session.cookieManager()?.let { knownCookieManagers[assignment.storageKey] = it }
        }
    }

    private fun clearCookies(onComplete: (Boolean) -> Unit) {
        val managers = (knownCookieManagers.values +
            sessions.mapNotNull(SystemWebViewBrowserEngineSession::cookieManager))
            .distinctBy { manager -> System.identityHashCode(manager) }
            .ifEmpty { listOf(CookieManager.getInstance()) }
        val remaining = AtomicInteger(managers.size)
        managers.forEach { manager ->
            manager.removeAllCookies {
                manager.flush()
                if (remaining.decrementAndGet() == 0) onComplete(true)
            }
        }
    }

    companion object {
        private const val LEGACY_INCOGNITO_PROFILE_PREFIX = "candy_incognito_v1_"

        fun supportsMultiProfile(): Boolean =
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

        private fun cleanupStalePrivateProfiles() {
            if (!supportsMultiProfile()) return
            runCatching {
                ProfileStore.getInstance().allProfileNames
                    .filter { profileName ->
                        profileName.startsWith(INCOGNITO_WEBVIEW_PROFILE_PREFIX) ||
                            profileName.startsWith(LEGACY_INCOGNITO_PROFILE_PREFIX)
                    }
                    .forEach(::deleteProfileIfPresent)
            }
        }

        private fun deleteProfileIfPresent(profileName: String): Boolean =
            runCatching { ProfileStore.getInstance().deleteProfile(profileName) }.getOrDefault(false)
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
private class SystemWebViewBrowserEngineSession(
    context: Context,
    override val tabId: String,
    profileId: String,
    private val isolationEnabled: Boolean,
    private val isPrivate: Boolean,
    private var contentKind: BrowserEngineContentKind,
    private val allowsToppings: Boolean,
    profileAssignment: WebViewProfileAssignment,
    private val contentBlocker: ContentBlocker,
    private val toppingRuntime: UserScriptRuntime,
    initialScripts: List<UserScript>,
    initialPrivacyPolicy: GeckoPrivacyPolicy,
    private val privacyEventSink: GeckoPrivacyEventSink,
    trailHistoryEventSink: GeckoCandyTrailHistoryEventSink,
    private val eventSink: BrowserEngineEventSink,
    blockThirdPartyCookies: Boolean,
    initialWebRtcProtectionMode: WebRtcProtectionMode,
    fontSizeFactor: Float,
    forceDarkWebsites: Boolean,
    private val onClosed: (SystemWebViewBrowserEngineSession) -> Unit,
    private val preparedPopup: SystemWebViewPreparedSession? = null,
) : AndroidBrowserEngineSessionPort {
    private val appContext = context.applicationContext
    private val profileId = profileId
    private val webView = SystemWebViewHost(
        context,
        ::onSafeAreaFallback,
        ::onStatusBarBackdrop,
        ::refreshDocumentKeyboardMode,
    )
    private val host = webView
    private val formDrafts = SystemWebViewFormDrafts(webView)
    private val annotations = SystemWebViewAnnotations(webView) { generation, url ->
        !closed && !isPrivate && contentKind == BrowserEngineContentKind.RegularTab &&
            generation == pageLoadGeneration && url == webView.url
    }
    private val downloadDiagnostics = SystemWebViewDownloadDiagnostics(isPrivate)
    private val blobDownloadTransfer = SystemWebViewBlobDownloadTransfer(
        appContext,
        webView,
        diagnostic = downloadDiagnostics::record,
        sourceProfileId = profileId,
        isPrivate = isPrivate,
    )
    private var closed = false
    private var pageTextResult: ((String?) -> Unit)? = null
    private var pageTextTimeout: Runnable? = null
    private var pageTextRequest: Any? = null
    private var active = true
    private var desktopMode = false
    private var desktopViewportDomain: String? = null
    private var autoplayBlocked = true
    private var webRtcProtectionMode = initialWebRtcProtectionMode
    private var privacyPolicy = initialPrivacyPolicy
    @Volatile
    private var requestPrivacyState = SystemWebViewRequestPrivacyState(
        policy = initialPrivacyPolicy,
        candyMatcher = CandyMatcherSnapshot.compile(initialPrivacyPolicy.candyRules),
    )
    private var policyRevision = 0L
    private var navigationRequestListener: GeckoNavigationRequestListener? = null
    private var newSessionListener: GeckoNewSessionListener? = null
    private var closeRequestListener: GeckoCloseRequestListener? = null
    private var initialPopupNavigationPending = preparedPopup != null
    private var navigationInProgress = false
    private var pageLoadGeneration = 0L
    private var downloadResponseListener: GeckoDownloadResponseListener? = null
    private var filePromptListener: GeckoFilePromptListener? = null
    private var androidPermissionListener: GeckoAndroidPermissionRequestListener? = null
    private var contentPermissionListener: GeckoContentPermissionRequestListener? = null
    private var mediaPermissionListener: GeckoMediaPermissionRequestListener? = null
    private var authPromptListener: GeckoAuthPromptListener? = null
    private var webPromptListener: GeckoWebPromptListener? = null
    private var mediaStateListener: GeckoMediaSessionStateListener? = null
    private var faviconListener: ((String?, Bitmap) -> Unit)? = null
    private var fullscreenStateListener: GeckoFullscreenStateListener? = null
    private var scrollListener: BrowserEngineScrollListener? = null
    private var documentPresentedListener: ((String?) -> Unit)? = null
    private var contentTargetListener: dev.sk2andy.materialbrowser.browser.actions.BrowserContentTargetListener? = null
    private var antiFingerprintingScriptHandler: ScriptHandler? = null
    private var animationPolicyScriptHandler: ScriptHandler? = null
    private var privacySignalScriptHandler: ScriptHandler? = null
    private var privacySignalHeaderRefreshPending = false
    private var autoplayScriptHandler: ScriptHandler? = null
    private var webRtcScriptHandler: ScriptHandler? = null
    private var safeAreaScriptHandler: ScriptHandler? = null
    private var mediaScriptHandler: ScriptHandler? = null
    private var desktopViewportScriptHandler: ScriptHandler? = null
    private var forcePageZoomScriptHandler: ScriptHandler? = null
    private val antiFingerprintingSeed = UUID.randomUUID().toString().replace("-", "")
    private val mediaBridgeToken = UUID.randomUUID().toString().replace("-", "")
    private var customFullscreenView: View? = null
    private var customFullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var customFullscreenScrollPosition: FullscreenScrollPosition? = null
    private var customFullscreenRevision = 0L
    private var lastFullscreenState = false
    private var latestMediaState = GeckoMediaSessionState()
    private var consentReadyCallbackRegistered = false
    private var cosmeticsReadyCallbackRegistered = false
    private var lastFindQuery: String? = null
    private var lastLoadFailed = false
    private var lastMainFrameHttpResponse: Pair<String, Int>? = null
    @Volatile
    private var currentPageUrl: String? = initialPrivacyPolicy.pageHost
    private val paymentRequestSupported =
        WebViewFeature.isFeatureSupported(WebViewFeature.PAYMENT_REQUEST)
    private val defaultUserAgent: String
    private val assignedProfileName = profileAssignment.storageKey.takeUnless { it == DEFAULT_STORAGE_KEY }
    private val trailHistoryTracker = GeckoCandyTrailHistoryTracker(tabId) { event ->
        trailHistoryEventSink.onHistoryEvent(this, event)
    }

    private companion object {
        const val PLATFORM_STATE_URL = "candy.system_webview.state_url"
        const val POPUP_CAPTURE_TIMEOUT_MILLIS = 5_000L
    }

    init {
        require(tabId.isNotBlank()) { "A System WebView engine session needs a tab ID" }
        if (assignedProfileName != null) WebViewCompat.setProfile(webView, assignedProfileName)
        defaultUserAgent = AntiFingerprintingRules.reduceUserAgent(webView.settings.userAgentString)
            .let { userAgent ->
                if (paymentRequestSupported) "$userAgent GOOGLE_PAY_SUPPORTED" else userAgent
            }
        configureWebView(
            fontSizeFactor = fontSizeFactor,
            forceDarkWebsites = forceDarkWebsites,
        )
        installAntiFingerprintingPolicy()
        installAnimationPolicy()
        installPrivacySignalPolicy()
        installWebRtcPolicy()
        installSafeAreaScript()
        installForcePageZoomPolicy()
        installToppings(initialScripts)
        setGlobalThirdPartyCookieBlocking(blockThirdPartyCookies)
        applyPrivacyPolicy()
    }

    @UiThread
    override fun execute(command: BrowserEngineCommand) {
        if (closed) return
        when (command.type) {
            BrowserEngineCommandType.Load -> loadUrlWithPrivacySignals(
                requireNotNull(command.address),
            )
            BrowserEngineCommandType.ReplaceHistory -> {
                val safeUrl = BrowserUriPolicy.normalizeHttpUrl(
                    requireNotNull(command.address),
                ) ?: return
                webView.evaluateJavascript(
                    "window.location.replace(${org.json.JSONObject.quote(safeUrl)});",
                    null,
                )
            }
            BrowserEngineCommandType.RetryFailedPage -> {
                val safeUrl = BrowserUriPolicy.normalizeHttpUrl(
                    requireNotNull(command.address),
                ) ?: return
                if (BrowserUriPolicy.normalizeHttpUrl(historyUrlAtOffset(0)) == safeUrl) {
                    reloadWithPrivacySignals()
                } else {
                    loadUrlWithPrivacySignals(safeUrl)
                }
            }
            BrowserEngineCommandType.Back -> if (webView.canGoBack()) webView.goBack()
            BrowserEngineCommandType.Forward -> if (webView.canGoForward()) webView.goForward()
            BrowserEngineCommandType.Reload -> reloadWithPrivacySignals()
            BrowserEngineCommandType.Stop -> webView.stopLoading()
            BrowserEngineCommandType.Close -> close()
        }
    }

    override fun createView(context: Context): View {
        check(!closed) { "Cannot bind a closed browser engine session" }
        if (!isPrivate) SystemWebViewCredentials.onAttached(webView)
        return host
    }

    override fun createOffscreenSurface(widthPx: Int, heightPx: Int): BrowserEngineOffscreenSurface? {
        if (closed || widthPx <= 0 || heightPx <= 0) return null
        return SystemWebViewOffscreenSurface(webView, widthPx, heightPx)
    }

    override val supportsSiteDataDeletion: Boolean
        get() = !closed && WebViewSiteData.isSupported(isPrivate || isolationEnabled)

    override fun clearSiteData(url: String, onComplete: (Boolean) -> Unit) {
        if (!supportsSiteDataDeletion) {
            onComplete(false)
            return
        }
        webView.stopLoading()
        WebViewSiteData.clear(webView, url, isPrivate || isolationEnabled, onComplete)
    }

    override fun awaitContentPresented(listener: () -> Unit) {
        if (!closed) host.post(listener)
    }

    override fun releaseView(view: View) {
        if (view === host) (host.parent as? ViewGroup)?.removeView(host)
    }

    override fun setActive(active: Boolean) {
        if (closed || this.active == active) return
        this.active = active
        if (active) {
            webView.onResume()
            webView.restoreEditorOnKeyboardShow = webView.resizesViewportForKeyboard &&
                webView.onCheckIsTextEditor()
        } else {
            // A focused editor can reopen a dismissed keyboard when the task regains focus.
            if (
                webView.isFocused &&
                ViewCompat.getRootWindowInsets(webView)?.isVisible(WindowInsetsCompat.Type.ime()) == false
            ) {
                webView.evaluateJavascript(
                    "document.activeElement?.matches('input,textarea,[contenteditable]') && " +
                        "document.activeElement.blur()",
                    null,
                )
            }
            webView.onPause()
        }
    }

    override fun setFaviconListener(listener: ((String?, Bitmap) -> Unit)?) {
        faviconListener = listener
    }

    override fun setMediaStateListener(listener: GeckoMediaSessionStateListener?) {
        mediaStateListener = listener
        listener?.onStateChanged(latestMediaState)
    }

    override fun setFullscreenStateListener(listener: GeckoFullscreenStateListener?) {
        fullscreenStateListener = listener
    }

    override fun setScrollListener(listener: BrowserEngineScrollListener?) {
        scrollListener = listener
    }

    override fun setDocumentPresentedListener(listener: ((String?) -> Unit)?) {
        documentPresentedListener = if (closed) null else listener
    }

    override fun setNativeVerticalScrollBarEnabled(enabled: Boolean) {
        webView.isVerticalScrollBarEnabled = enabled
    }

    override fun setContentTargetListener(
        listener: dev.sk2andy.materialbrowser.browser.actions.BrowserContentTargetListener?,
    ) {
        contentTargetListener = listener
    }

    override fun setNavigationRequestListener(listener: GeckoNavigationRequestListener?) {
        navigationRequestListener = listener
    }

    override fun setNewSessionListener(listener: GeckoNewSessionListener?) {
        newSessionListener = listener
    }

    override fun setCloseRequestListener(listener: GeckoCloseRequestListener?) {
        closeRequestListener = if (closed) null else listener
    }

    fun matchesPopupContext(profileId: String, isolationEnabled: Boolean, isPrivate: Boolean): Boolean =
        !closed && this.profileId == profileId && this.isolationEnabled == isolationEnabled &&
            this.isPrivate == isPrivate

    override fun setDownloadResponseListener(listener: GeckoDownloadResponseListener?) {
        downloadResponseListener = listener?.let { delegate ->
            GeckoDownloadResponseListener { response ->
                delegate.onDownloadResponse(downloadDiagnostics.response(response))
            }
        }
    }

    override fun startContextDownload(
        request: GeckoContextDownloadRequest,
        listener: GeckoDownloadTransferListener,
    ): GeckoDownloadCancellation? = startDownload(
        url = request.url,
        contentDisposition = request.suggestedFileName?.let { "attachment; filename=\"$it\"" },
        mimeType = null,
        listener = downloadDiagnostics.transferListener(listener),
    )

    override fun setFilePromptListener(listener: GeckoFilePromptListener?) {
        filePromptListener = listener
    }

    override fun setAndroidPermissionRequestListener(
        listener: GeckoAndroidPermissionRequestListener?,
    ) {
        androidPermissionListener = listener
    }

    override fun setContentPermissionRequestListener(
        listener: GeckoContentPermissionRequestListener?,
    ) {
        contentPermissionListener = listener
    }

    override fun setMediaPermissionRequestListener(
        listener: GeckoMediaPermissionRequestListener?,
    ) {
        mediaPermissionListener = listener
    }

    override fun setAuthPromptListener(listener: GeckoAuthPromptListener?) {
        authPromptListener = listener
    }

    override fun setWebPromptListener(listener: GeckoWebPromptListener?) {
        webPromptListener = listener
    }

    override fun setVideoAutoplayBlocked(blocked: Boolean) {
        if (closed || autoplayBlocked == blocked) return
        autoplayBlocked = blocked
        webView.settings.mediaPlaybackRequiresUserGesture = blocked
        installAutoplayPolicy()
        webView.reload()
    }

    fun setWebRtcProtectionMode(mode: WebRtcProtectionMode) {
        if (closed || webRtcProtectionMode == mode) return
        webRtcProtectionMode = mode
        installWebRtcPolicy()
        webView.reload()
    }

    override fun setAudioMuted(muted: Boolean) {
        if (closed) return
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) {
            WebViewCompat.setAudioMuted(webView, muted)
        } else {
            webView.evaluateJavascript(
                "document.querySelectorAll('video,audio').forEach(m=>m.muted=${muted});",
                null,
            )
        }
    }

    override fun executeMediaCommand(command: GeckoMediaCommand) {
        if (closed) return
        val action = when (command) {
            GeckoMediaCommand.Play -> "m.play()"
            GeckoMediaCommand.Pause -> "m.pause()"
            GeckoMediaCommand.Stop -> "m.pause();m.currentTime=0"
        }
        webView.evaluateJavascript(
            "(()=>{const m=[...document.querySelectorAll('video,audio')]" +
                ".find(m=>!m.paused&&!m.ended)||document.querySelector('video,audio');" +
                "if(m){$action;}})()",
            null,
        )
    }

    override fun seekMedia(positionMillis: Long) {
        if (!closed) {
            webView.evaluateJavascript(
                "const m=document.querySelector('video,audio');if(m)m.currentTime=${positionMillis.coerceAtLeast(0) / 1000.0}",
                null,
            )
        }
    }

    override fun goToHistoryIndex(index: Int) {
        val history = webView.copyBackForwardList()
        val offset = index - history.currentIndex
        if (!closed && offset != 0 && webView.canGoBackOrForward(offset)) {
            webView.goBackOrForward(offset)
        }
    }

    override fun historyUrlAtOffset(offset: Int): String? {
        val history = webView.copyBackForwardList()
        return history.getItemAtIndex(history.currentIndex + offset)?.url
    }

    override fun capturePreview(
        targetWidthPx: Int,
        visibleViewHeightPx: Int,
        maximumTargetHeightPx: Int,
        onComplete: (Bitmap?) -> Unit,
    ): BrowserEnginePreviewCapture? {
        if (closed || targetWidthPx <= 0 || visibleViewHeightPx <= 0) return null
        val cancelled = AtomicBoolean(false)
        webView.post {
            if (closed || cancelled.get() || webView.width <= 0 || webView.height <= 0) {
                onComplete(null)
                return@post
            }
            val captureWidth = minOf(targetWidthPx, webView.width)
            val maximumSourceHeight = (maximumTargetHeightPx.toLong() * webView.width / captureWidth)
                .coerceIn(1, Int.MAX_VALUE.toLong())
                .toInt()
            val dimensions = TabPreviewCaptureRules.resolveBitmapDimensions(
                sourceWidthPx = webView.width,
                sourceHeightPx = minOf(visibleViewHeightPx, maximumSourceHeight),
                targetWidthPx = targetWidthPx,
                maximumTargetHeightPx = maximumTargetHeightPx,
            ) ?: run {
                onComplete(null)
                return@post
            }
            val bitmap = runCatching {
                BrowserPreviewBitmapRenderer.render(
                    sourceWidthPx = webView.width,
                    targetWidthPx = dimensions.widthPx,
                    targetHeightPx = dimensions.heightPx,
                    draw = webView::draw,
                )
            }.getOrNull()
            if (!cancelled.get()) onComplete(bitmap) else bitmap?.recycle()
        }
        return BrowserEnginePreviewCapture { cancelled.set(true) }
    }

    override fun findInPage(
        query: String,
        forward: Boolean,
        onComplete: (GeckoFindResult?) -> Unit,
    ) {
        if (closed) return onComplete(null)
        webView.setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
            onComplete(
                GeckoFindResult(
                    activeMatchOrdinal = activeMatchOrdinal,
                    matchCount = numberOfMatches,
                    isDoneCounting = isDoneCounting,
                ),
            )
        }
        when {
            query.isBlank() -> {
                lastFindQuery = null
                webView.clearMatches()
            }
            query != lastFindQuery -> {
                lastFindQuery = query
                webView.findAllAsync(query)
            }
            else -> webView.findNext(forward)
        }
    }

    override fun clearFindInPage() {
        lastFindQuery = null
        webView.setFindListener(null)
        webView.clearMatches()
    }

    override fun printPage(): Boolean {
        val printManager = webView.context.getSystemService(PrintManager::class.java) ?: return false
        printManager.print(
            webView.title?.takeIf(String::isNotBlank) ?: "Candy page",
            webView.createPrintDocumentAdapter(webView.title ?: "Candy page"),
            PrintAttributes.Builder().build(),
        )
        return true
    }

    override fun setDesktopMode(enabled: Boolean) {
        if (closed) return
        val nextDomain = DesktopSiteRules.domainForUrl(currentPageUrl)
            ?: DesktopSiteRules.normalizedDomain(privacyPolicy.pageHost)
        if (desktopMode == enabled && (!enabled || desktopViewportDomain == nextDomain)) return
        desktopMode = enabled
        desktopViewportDomain = nextDomain.takeIf { enabled }
        applyUserAgent()
        installDesktopViewportPolicy()
    }

    override fun scrollMetrics(): BrowserEngineScrollMetrics = BrowserEngineScrollMetrics(
        offsetPx = webView.scrollY,
        extentPx = webView.height,
        rangePx = host.contentScrollRangePx().coerceAtLeast(webView.height),
    )

    override fun scrollToVerticalOffset(offsetPx: Int) {
        webView.scrollTo(webView.scrollX, offsetPx.coerceAtLeast(0))
    }

    override fun scrollToTopSmoothly() {
        webView.pageUp(true)
    }

    override fun scrollByVerticalOffset(deltaPx: Int) {
        webView.scrollBy(0, deltaPx)
    }

    override fun platformViewStateSnapshot(): Bundle? = platformViewStateSnapshot(
        allowPrivate = false,
    )

    override fun transientPlatformViewStateSnapshot(): Bundle? = platformViewStateSnapshot(
        allowPrivate = true,
    )

    private fun platformViewStateSnapshot(allowPrivate: Boolean): Bundle? {
        if (closed || isPrivate && !allowPrivate) return null
        val state = Bundle()
        val history = runCatching { webView.saveState(state) }.getOrNull()
        val currentUrl = history?.currentItem?.url
        if (history == null || history.size == 0 || currentUrl.isNullOrBlank()) return null
        state.putString(PLATFORM_STATE_URL, currentUrl)
        return state
    }

    override fun restorePlatformViewState(state: Bundle, expectedUrl: String): Boolean =
        restorePlatformViewState(state, expectedUrl, allowPrivate = false)

    override fun restoreTransientPlatformViewState(state: Bundle, expectedUrl: String): Boolean =
        restorePlatformViewState(state, expectedUrl, allowPrivate = true)

    private fun restorePlatformViewState(
        state: Bundle,
        expectedUrl: String,
        allowPrivate: Boolean,
    ): Boolean {
        if (closed || isPrivate && !allowPrivate) return false
        if (state.getString(PLATFORM_STATE_URL) != expectedUrl) return false
        val history = runCatching { webView.restoreState(state) }.getOrNull() ?: return false
        val restoredUrl = history.currentItem?.url ?: return false
        if (history.size == 0 || restoredUrl != expectedUrl) return false
        currentPageUrl = restoredUrl
        return true
    }

    override fun exitFullscreen() {
        if (closed) return
        if (customFullscreenView != null) {
            // Let WebView finish DOM fullscreen before onHideCustomView removes its surface.
            val callback = customFullscreenCallback
            customFullscreenCallback = null
            callback?.onCustomViewHidden()
            return
        }
        webView.evaluateJavascript(
            "document.fullscreenElement ? document.exitFullscreen() : undefined",
            null,
        )
    }


    override fun setSelectedTextActionListener(
        listener: ((WebTextSelectionAction, String) -> Unit)?,
    ) {
        webView.selectedTextActionListener = listener
        webView.canHighlight = !isPrivate
        webView.selectedTextActionsEnabled = { !closed && contentKind == BrowserEngineContentKind.RegularTab }
    }

    override fun executeWebTextOperation(payload: String, onComplete: (Boolean) -> Unit) {
        if (closed || payload.length > 2_000_000) {
            onComplete(false)
            return
        }
        val parsedPayload = runCatching { org.json.JSONObject(payload) }.getOrNull()
        val operation = parsedPayload?.optString("operation")
        if (operation in setOf("highlights", "scroll-to-annotation") &&
            (isPrivate || contentKind != BrowserEngineContentKind.RegularTab)) {
            onComplete(false)
            return
        }
        val script = appContext.assets.open("web_text_operations.js").bufferedReader().use { it.readText() }
        val validPayload = parsedPayload?.toString()
        if (validPayload == null) {
            onComplete(false)
            return
        }
        val generation = pageLoadGeneration
        val url = webView.url
        webView.evaluateJavascript(script + "\nCandyWebTextOperations.documentToken") { tokenResult ->
            val token = runCatching { org.json.JSONTokener(tokenResult).nextValue() as? String }.getOrNull()
            if (closed || generation != pageLoadGeneration || url != webView.url || token.isNullOrBlank()) {
                onComplete(false)
                return@evaluateJavascript
            }
            val guardedOperation = "(() => { if (globalThis.CandyWebTextOperations?.documentToken !== " +
                org.json.JSONObject.quote(token) + ") return false; " + annotations.script(generation, url) +
                "return CandyWebTextOperations.apply($validPayload); })()"
            webView.evaluateJavascript(guardedOperation) { applied ->
                onComplete(!closed && generation == pageLoadGeneration && url == webView.url && applied == "true")
            }
        }
    }

    override fun setWebAnnotationClickListener(listener: ((String) -> Unit)?) {
        if (!closed) annotations.setListener(listener.takeIf { !isPrivate && contentKind == BrowserEngineContentKind.RegularTab })
    }

    override fun setFormDraftListener(listener: ((String) -> Unit)?) {
        if (!closed) formDrafts.setListener(listener)
    }

    override fun restoreFormDraft(payload: String, onComplete: (Boolean) -> Unit) {
        if (closed) onComplete(false) else formDrafts.restore(payload, onComplete)
    }

    override fun promoteToRegularTab() {
        if (!closed) contentKind = BrowserEngineContentKind.RegularTab
    }

    override fun extractPageText(onComplete: (String?) -> Unit) {
        if (closed || isPrivate || contentKind != BrowserEngineContentKind.RegularTab ||
            currentPageUrl == null
        ) {
            onComplete(null)
            return
        }
        finishPageTextExtraction(null)
        val expectedGeneration = pageLoadGeneration
        val expectedUrl = currentPageUrl
        val request = Any()
        pageTextRequest = request
        pageTextResult = onComplete
        pageTextTimeout = Runnable { finishPageTextExtraction(null) }.also {
            webView.postDelayed(it, 5_000L)
        }
        runCatching {
            webView.evaluateJavascript(
                RecallExtractionScript.javascript(PageTextExtraction.MAX_TEXT_CHARS),
            ) { result ->
                if (pageTextRequest !== request) return@evaluateJavascript
                val payload = if (!closed && expectedGeneration == pageLoadGeneration &&
                    expectedUrl == currentPageUrl
                ) PageTextExtraction.fromJavascriptResult(result) else null
                finishPageTextExtraction(payload)
            }
        }.onFailure { finishPageTextExtraction(null) }
    }

    private fun finishPageTextExtraction(payload: String?) {
        pageTextTimeout?.let(webView::removeCallbacks)
        pageTextTimeout = null
        pageTextRequest = null
        val callback = pageTextResult
        pageTextResult = null
        callback?.invoke(payload)
    }

    override fun extractPageForReader(onComplete: (String?) -> Unit) {
        if (closed) onComplete(null)
        else webView.evaluateJavascript(ReaderExtractionScript.javascript) { encoded ->
            // The engine port returns JSON text; WebView wraps JavaScript strings once more.
            val json = encoded?.takeIf { it.length <= 4_000_000 }?.let {
                runCatching { org.json.JSONTokener(it).nextValue() as? String }.getOrNull()
            }
            onComplete(json)
        }
    }

    override fun probeTextInputOcclusion(
        viewportRect: BrowserViewportRect,
        mode: TextInputOcclusionProbeMode,
        onComplete: (TextInputOcclusionProbeResult) -> Unit,
    ) {
        if (closed || currentPageUrl == null) {
            onComplete(TextInputOcclusionProbeResult.NoFocusedTextInput)
            return
        }
        webView.evaluateJavascript(TextInputOcclusionScript.javascript(viewportRect, mode)) { result ->
            onComplete(TextInputOcclusionProbeResult.fromWireValue(result.toIntOrNull() ?: 0))
        }
    }

    override fun updatePrivacyPolicy(
        policy: GeckoPrivacyPolicy,
        reloadOnCookiePermissionChange: Boolean,
        onReady: () -> Unit,
    ) {
        if (closed) return
        val cookiePolicyChanged = privacyPolicy.blockThirdPartyCookies != policy.blockThirdPartyCookies ||
            privacyPolicy.allowThirdPartyCookiesForSite != policy.allowThirdPartyCookiesForSite
        val privacySignalsChanged =
            privacyPolicy.doNotTrackEnabled != policy.doNotTrackEnabled ||
                privacyPolicy.globalPrivacyControlEnabled != policy.globalPrivacyControlEnabled
        val animationPolicyChanged = privacyPolicy.animationsEnabled != policy.animationsEnabled
        val zoomPolicyChanged = privacyPolicy.forcePageZooming != policy.forcePageZooming ||
            privacyPolicy.pageHost != policy.pageHost
        val matcher = if (privacyPolicy.candyRules == policy.candyRules) {
            requestPrivacyState.candyMatcher
        } else {
            CandyMatcherSnapshot.compile(policy.candyRules)
        }
        privacyPolicy = policy
        requestPrivacyState = SystemWebViewRequestPrivacyState(policy, matcher)
        policyRevision++
        if (privacySignalsChanged) {
            privacySignalHeaderRefreshPending = true
            installPrivacySignalPolicy()
            webView.evaluateJavascript(
                PrivacySignalDocumentScript.installScript(privacySignalSettings()),
                null,
            )
        }
        if (animationPolicyChanged) {
            installAnimationPolicy()
            webView.evaluateJavascript(
                WebContentAnimationPolicyScript.script(policy.animationsEnabled),
                null,
            )
        }
        if (zoomPolicyChanged) {
            installForcePageZoomPolicy()
            forcePageZoomScript().takeIf(String::isNotEmpty)?.let { script ->
                webView.evaluateJavascript(script, null)
            }
        }
        applyPrivacyPolicy()
        if (reloadOnCookiePermissionChange && cookiePolicyChanged) reloadWithPrivacySignals()
        onReady()
    }

    fun installToppings(scripts: List<UserScript>) {
        if (!closed) {
            toppingRuntime.install(
                tabId = tabId,
                webView = webView,
                scripts = scripts,
                isPrivate = isPrivate || !allowsToppings,
            )
        }
    }

    fun setGlobalThirdPartyCookieBlocking(blocked: Boolean) {
        if (closed) return
        CookieManager.getInstance().setAcceptThirdPartyCookies(
            webView,
            !blocked || privacyPolicy.allowThirdPartyCookiesForSite,
        )
    }

    fun setFontSizeFactor(factor: Float) {
        if (!closed) webView.settings.textZoom = (factor.coerceIn(0.5f, 2f) * 100).toInt()
    }

    fun setForceDarkWebsites(enabled: Boolean) {
        if (!closed) webView.settings.applyWebsiteDarkeningPolicy(enabled)
    }

    fun clearCache() {
        if (!closed) webView.clearCache(true)
    }

    fun cookieManager(): CookieManager? =
        if (closed) null else WebViewProfileCookies.managerFor(webView)

    fun clearAllData() {
        if (closed) return
        webView.clearCache(true)
        webView.clearFormData()
        webView.clearHistory()
    }

    private fun close(publishClosedEvent: Boolean = true) {
        if (closed) return
        documentPresentedListener = null
        val closedEvent = if (publishClosedEvent) {
            BrowserEngineEvent(
                tabId = tabId,
                type = BrowserEngineEventType.Closed,
                address = currentPageUrl,
                title = runCatching { webView.title }.getOrNull(),
                canGoBack = runCatching { webView.canGoBack() }.getOrDefault(false),
                canGoForward = runCatching { webView.canGoForward() }.getOrDefault(false),
                failureDescription = null,
                isLoading = false,
            )
        } else {
            null
        }
        closed = true
        finishPageTextExtraction(null)
        closeRequestListener = null
        newSessionListener = null
        navigationRequestListener = null
        toppingRuntime.remove(webView)
        antiFingerprintingScriptHandler?.remove()
        animationPolicyScriptHandler?.remove()
        privacySignalScriptHandler?.remove()
        autoplayScriptHandler?.remove()
        webRtcScriptHandler?.remove()
        safeAreaScriptHandler?.remove()
        desktopViewportScriptHandler?.remove()
        forcePageZoomScriptHandler?.remove()
        formDrafts.close()
        annotations.close()
        removeMediaBridge()
        blobDownloadTransfer.close()
        dismissCustomFullscreenView(notify = false)
        webView.stopLoading()
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()
        (host.parent as? ViewGroup)?.removeView(host)
        webView.destroy()
        onClosed(this)
        closedEvent?.let(eventSink::onEngineEvent)
    }

    private fun configureWebView(
        fontSizeFactor: Float,
        forceDarkWebsites: Boolean,
    ) {
        webView.settings.apply {
            javaScriptEnabled = true
            if (paymentRequestSupported) {
                WebSettingsCompat.setPaymentRequestEnabled(this, true)
            }
            userAgentString = defaultUserAgent
            useWideViewPort = true
            loadWithOverviewMode = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            setGeolocationEnabled(true)
            safeBrowsingEnabled = true
            mediaPlaybackRequiresUserGesture = autoplayBlocked
            textZoom = (fontSizeFactor.coerceIn(0.5f, 2f) * 100).toInt()
            enablePinchZoom()
            applyWebsiteDarkeningPolicy(forceDarkWebsites)
        }
        webView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        if (isPrivate) {
            webView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            @Suppress("DEPRECATION")
            webView.settings.saveFormData = false
        } else {
            SystemWebViewCredentials.configure(webView)
        }
        webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            scrollListener?.onScrollChanged(
                dev.sk2andy.materialbrowser.browser.BrowserEngineScrollEvent(
                    scrollYPx = scrollY,
                ),
            )
        }
        webView.setOnLongClickListener { dispatchContentTargetFromHitTest() }
        webView.setOnContextClickListener { dispatchContentTargetFromHitTest() }
        webView.webViewClient = browserClient()
        webView.webChromeClient = chromeClient()
        webView.setDownloadListener { url, _, contentDisposition, mimeType, contentLength ->
            val prepared = preparedPopup
            if (initialPopupNavigationPending && prepared != null &&
                SystemWebViewBlobDownloadRules.isPopupBlobDownload(
                    blobUrl = url,
                    pageUrl = prepared.openerUrl.orEmpty(),
                    hasUserGesture = true,
                )
            ) {
                initialPopupNavigationPending = false
                if (!contentBlocker.shouldBlockPopup(url, prepared.openerUrl)) {
                    prepared.opener.dispatchDownloadResponse(url, contentDisposition, mimeType, contentLength)
                }
                closeRequestListener?.onCloseRequest()
            } else {
                dispatchDownloadResponse(url, contentDisposition, mimeType, contentLength)
            }
        }
        installMediaBridge()
        installAutoplayPolicy()
    }

    private fun dispatchDownloadResponse(
        url: String,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long? = null,
    ) {
        if (closed) return
        val pageUrl = webView.url
        val metadata = dev.sk2andy.materialbrowser.browser.BrowserEngineDownloadResponse(
            url = url,
            contentDisposition = contentDisposition,
            mimeType = mimeType,
            contentLength = contentLength,
        )
        downloadResponseListener?.onDownloadResponse(
            GeckoExternalDownloadResponse(
                metadata = metadata,
                startTransfer = { listener ->
                    if (
                        SystemWebViewBlobDownloadRules.isSupportedBlob(
                            url,
                            pageUrl.orEmpty(),
                            mimeType,
                        )
                    ) {
                        downloadDiagnostics.record(AppLogEvent.SystemDownloadBlobHelper)
                        blobDownloadTransfer.start(
                            blobUrl = url,
                            pageUrl = pageUrl,
                            contentDisposition = contentDisposition,
                            mimeType = mimeType,
                            referrer = pageUrl,
                            listener = listener,
                        )
                    } else {
                        startDownload(url, contentDisposition, mimeType, listener)
                    }
                },
                discard = {},
            ),
        )
    }

    private fun dispatchContentTargetFromHitTest(): Boolean {
        val hit = webView.hitTestResult
        val target = WebViewHitTestResolver.resolve(hit.type, hit.extra)
        target?.let { contentTargetListener?.onLongPress(it) }
        return target != null
    }

    private fun refreshDocumentKeyboardMode() {
        refreshDocumentKeyboardMode(webView.url)
    }

    private fun refreshDocumentKeyboardMode(url: String?) {
        if (!host.resizesViewportForKeyboard || closed || lastLoadFailed ||
            BrowserUriPolicy.normalizeHttpUrl(url) == null
        ) return
        val generation = pageLoadGeneration
        webView.evaluateJavascript(SystemWebViewSafeAreaScript.requestsContentResize) { result ->
            if (!closed && !lastLoadFailed && generation == pageLoadGeneration && url == webView.url) {
                host.setDocumentRequestsContentResize(result == "true")
            }
        }
    }

    private fun browserClient() = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (closed) return true
            if (!request.isForMainFrame) {
                val scheme = request.url.scheme
                // Frames cannot hand off to apps. Keep their web content instead of
                // letting WebView commit an unsupported external scheme.
                return scheme.equals("intent", ignoreCase = true) || BrowserUriPolicy.canOpenExternally(scheme)
            }
            val url = request.url.toString()
            if (initialPopupNavigationPending && url != "about:blank") {
                return handleInitialPopupNavigation(url) || dispatchDirectPackageDownload(url)
            }
            val decision = navigationRequestListener?.onNavigationRequest(
                GeckoMainFrameNavigationRequest(
                    url = url,
                    isRedirect = request.isRedirect,
                    hasUserGesture = request.hasGesture(),
                    isDirectNavigation = !request.isRedirect,
                    target = BrowserEngineNavigationTarget.Current,
                ),
            ) ?: GeckoNavigationRequestDecision.Allow
            return decision == GeckoNavigationRequestDecision.Deny ||
                dispatchDirectPackageDownload(url)
        }

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse? {
            val requestState = requestPrivacyState
            val policy = requestState.policy
            val url = request.url.toString()
            if (request.isForMainFrame) return null
            if (request.url.host in policy.compatibilityRequestHosts) {
                privacyEventSink.onEvent(
                    GeckoPrivacyEvent(
                        requestUrl = url,
                        pageUrl = currentPageUrl,
                        ruleId = null,
                        wasBlocked = false,
                        isBuiltIn = false,
                        isCompatibilityObservation = true,
                    ),
                )
            }
            val candyDecision = if (policy.blockAdsAndTrackers) {
                requestState.candyMatcher.decide(
                    requestUrl = url,
                    pageUrl = currentPageUrl,
                    profileId = profileId,
                    isForMainFrame = false,
                )
            } else {
                null
            }
            val blocked = when (candyDecision?.action) {
                CandyDecisionAction.Allow -> false
                CandyDecisionAction.Block -> true
                null -> ConsentRequestRules.shouldBlock(
                    isForMainFrame = false,
                    cookieBannerRemovalEnabled = policy.hideCookieConsent &&
                        !policy.cookieBannerRemovalDisabled,
                    sitePaused = false,
                    requestHost = request.url.host,
                ) || (
                    policy.blockAdsAndTrackers &&
                        contentBlocker.shouldBlock(url, currentPageUrl)
                    )
            }
            if (!blocked) return null
            privacyEventSink.onEvent(
                GeckoPrivacyEvent(
                    requestUrl = url,
                    pageUrl = currentPageUrl,
                    ruleId = candyDecision?.ruleId,
                    wasBlocked = true,
                    isBuiltIn = true,
                    isCompatibilityObservation = false,
                ),
            )
            return WebResourceResponse(
                "text/plain",
                "utf-8",
                204,
                "Blocked",
                emptyMap(),
                ByteArrayInputStream(ByteArray(0)),
            )
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            host.textDocumentGeneration++
            finishPageTextExtraction(null)
            // WebView skips shouldOverrideUrlLoading for a popup's initial POST.
            if (url != null && initialPopupNavigationPending && handleInitialPopupNavigation(url)) {
                view.stopLoading()
                return
            }
            navigationInProgress = true
            pageLoadGeneration++
            host.setDocumentRequestsContentResize(false)
            customFullscreenRevision++
            customFullscreenScrollPosition = null
            blobDownloadTransfer.cancelAll()
            lastLoadFailed = false
            lastMainFrameHttpResponse = null
            currentPageUrl = url
            toppingRuntime.clearMenuCommands(webView)
            latestMediaState = GeckoMediaSessionState()
            mediaStateListener?.onStateChanged(latestMediaState)
            updateFullscreenState(false)
            publish(BrowserEngineEventType.NavigationStarted, address = url, isLoading = true)
        }

        override fun onPageCommitVisible(view: WebView, url: String?) {
            // The document can already be visible while page-finished waits for subresources.
            // Only publish that document if it is also the engine's active history entry.
            if (url != null && !closed && !lastLoadFailed) {
                publishHistoryState(view, visibleCommitUrl = url)
            }
            documentPresentedListener?.invoke(url)
            refreshDocumentKeyboardMode(url)
            if (privacySignalScriptHandler == null) {
                view.evaluateJavascript(
                    PrivacySignalDocumentScript.installScript(privacySignalSettings()),
                    null,
                )
            }
            if (animationPolicyScriptHandler == null) {
                view.evaluateJavascript(
                    WebContentAnimationPolicyScript.script(privacyPolicy.animationsEnabled),
                    null,
                )
            }
            if (safeAreaScriptHandler == null) {
                view.evaluateJavascript(host.safeAreaInstallScript, null)
            }
            forcePageZoomScript().takeIf(String::isNotEmpty)?.let { script ->
                view.evaluateJavascript(script, null)
            }
            applyDocumentCosmetics(url)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (navigationInProgress && url != currentPageUrl) return
            currentPageUrl = url
            val completedGeneration = pageLoadGeneration
            view.post {
                if (!closed && !initialPopupNavigationPending &&
                    pageLoadGeneration == completedGeneration && currentPageUrl == url
                ) {
                    navigationInProgress = false
                    applyUserAgent()
                }
            }
            applyDocumentCosmetics(url)
            publishHistoryState(view)
            val httpStatusCode = lastMainFrameHttpResponse
                ?.takeIf { (responseUrl) -> responseUrl == url }
                ?.second
            publish(
                if (lastLoadFailed) {
                    BrowserEngineEventType.NavigationFailed
                } else {
                    BrowserEngineEventType.NavigationCommitted
                },
                address = url,
                isLoading = false,
                failureDescription = "System WebView navigation failed".takeIf { lastLoadFailed },
                httpStatusCode = httpStatusCode,
            )
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: android.webkit.WebResourceError,
        ) {
            if (request.isForMainFrame) {
                lastLoadFailed = true
                host.setDocumentRequestsContentResize(false)
            }
        }

        override fun onReceivedHttpError(
            view: WebView,
            request: WebResourceRequest,
            errorResponse: WebResourceResponse,
        ) {
            if (request.isForMainFrame) {
                lastMainFrameHttpResponse = request.url.toString() to errorResponse.statusCode
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            publish(BrowserEngineEventType.StateChanged, address = url)
            publishHistoryState(view)
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail,
        ): Boolean {
            if (!closed) {
                if (!isPrivate) AppLogging.record(AppLogEvent.SystemRendererGone)
                publish(
                    type = BrowserEngineEventType.Crashed,
                    address = currentPageUrl,
                    title = null,
                    isLoading = false,
                    failureDescription = "System WebView renderer exited",
                )
                close(publishClosedEvent = false)
            }
            return true
        }

        override fun onReceivedHttpAuthRequest(
            view: WebView,
            handler: HttpAuthHandler,
            host: String,
            realm: String,
        ) {
            val listener = authPromptListener ?: return handler.cancel()
            listener.onAuthPrompt(
                BrowserEngineAuthPromptRequest(
                    uri = "https://$host",
                    realm = realm,
                    onlyPassword = false,
                    isProxy = false,
                    isCrossOriginSubresource = false,
                    response = object : BrowserEngineAuthPromptResponse {
                        override fun confirm(username: String, password: String) {
                            handler.proceed(username, password)
                        }

                        override fun dismiss() = handler.cancel()
                    },
                ),
            )
        }
    }

    private fun chromeClient() = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (closed) return
            publish(
                BrowserEngineEventType.StateChanged,
                progress = newProgress.coerceIn(0, 100),
            )
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            publish(BrowserEngineEventType.StateChanged, title = title)
        }

        override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
            if (!closed && icon != null && !icon.isRecycled) {
                faviconListener?.invoke(view.url, icon)
            }
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (customFullscreenView != null) {
                callback.onCustomViewHidden()
                return
            }
            val activity = webView.context as? Activity ?: return callback.onCustomViewHidden()
            customFullscreenRevision++
            customFullscreenScrollPosition = FullscreenScrollPosition(
                x = webView.scrollX,
                y = webView.scrollY,
                revision = customFullscreenRevision,
                navigationGeneration = privacyPolicy.navigationGeneration,
            )
            customFullscreenView = view
            customFullscreenCallback = callback
            (activity.window.decorView as? ViewGroup)?.addView(
                view,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            // Custom views also host games; the media bridge owns video fullscreen identity.
            updateFullscreenState(true)
        }

        override fun onHideCustomView() {
            dismissCustomFullscreenView(notify = true)
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message,
        ): Boolean {
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            if (closed || !isUserGesture) return false
            val listener = newSessionListener
            if (listener != null) {
                val prepared = SystemWebViewPreparedSession(
                    opener = this@SystemWebViewBrowserEngineSession,
                    openerUrl = currentPageUrl,
                )
                if (!listener.onNewSession(GeckoNewSessionRequest(
                        url = "about:blank",
                        session = prepared,
                    ))
                ) return false
                val child = prepared.adoptedSession ?: return false
                if (child.closed) return false
                // Native popup loading begins before WebView delivers onPageStarted.
                child.navigationInProgress = true
                transport.webView = child.webView
                resultMsg.sendToTarget()
                return true
            }
            val popup = WebView(view.context)
            popup.settings.javaScriptEnabled = false
            assignedProfileName?.let { profileName -> WebViewCompat.setProfile(popup, profileName) }
            if (isPrivate) {
                popup.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
            val popupHandled = AtomicBoolean(false)
            val popupDestroyed = AtomicBoolean(false)
            val destroyPopup = Runnable {
                popupHandled.set(true)
                if (!popupDestroyed.compareAndSet(false, true)) return@Runnable
                runCatching { popup.stopLoading() }
                runCatching { popup.destroy() }
            }
            popup.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    popupView: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    if (!popupHandled.compareAndSet(false, true)) return true
                    val targetUrl = request.url.toString()
                    if (!contentBlocker.shouldBlockPopup(targetUrl, currentPageUrl)) {
                        if (SystemWebViewBlobDownloadRules.isPopupBlobDownload(
                                blobUrl = targetUrl,
                                pageUrl = webView.url.orEmpty(),
                                hasUserGesture = isUserGesture || request.hasGesture(),
                            )
                        ) {
                            dispatchDownloadResponse(targetUrl, null, null)
                        } else {
                            navigationRequestListener?.onNavigationRequest(
                                GeckoMainFrameNavigationRequest(
                                    url = targetUrl,
                                    isRedirect = request.isRedirect,
                                    hasUserGesture = isUserGesture || request.hasGesture(),
                                    isDirectNavigation = !request.isRedirect,
                                    target = BrowserEngineNavigationTarget.New,
                                ),
                            )
                        }
                    } else {
                        privacyEventSink.onEvent(
                            GeckoPrivacyEvent(
                                requestUrl = targetUrl,
                                pageUrl = currentPageUrl,
                                ruleId = null,
                                wasBlocked = true,
                                isBuiltIn = true,
                                isCompatibilityObservation = false,
                            ),
                        )
                    }
                    popupView.removeCallbacks(destroyPopup)
                    destroyPopup.run()
                    return true
                }
            }
            popup.setDownloadListener { url, _, contentDisposition, mimeType, contentLength ->
                if (
                    popupHandled.compareAndSet(false, true) &&
                    isUserGesture &&
                    !contentBlocker.shouldBlockPopup(url, currentPageUrl)
                ) {
                    dispatchDownloadResponse(url, contentDisposition, mimeType, contentLength)
                }
                popup.removeCallbacks(destroyPopup)
                destroyPopup.run()
            }
            popup.postDelayed(destroyPopup, POPUP_CAPTURE_TIMEOUT_MILLIS)
            transport.webView = popup
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            if (!closed && window === webView && preparedPopup != null) {
                closeRequestListener?.onCloseRequest()
            }
        }

        override fun onShowFileChooser(
            view: WebView,
            filePathCallback: android.webkit.ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean {
            val listener = filePromptListener ?: return false
            listener.onFilePrompt(
                BrowserEngineFilePromptRequest(
                    mimeTypes = fileChooserParams.acceptTypes.filter(String::isNotBlank),
                    allowMultiple = fileChooserParams.mode == FileChooserParams.MODE_OPEN_MULTIPLE,
                    capture = if (fileChooserParams.isCaptureEnabled) {
                        BrowserEngineFileCapture.Any
                    } else {
                        BrowserEngineFileCapture.None
                    },
                    response = BrowserEngineFilePromptResponse { values ->
                        filePathCallback.onReceiveValue(
                            values?.map(Uri::parse)?.toTypedArray(),
                        )
                    },
                ),
            )
            return true
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            val requested = buildSet {
                if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in request.resources) {
                    add(SitePermission.Camera)
                }
                if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in request.resources) {
                    add(SitePermission.Microphone)
                }
            }
            val listener = mediaPermissionListener ?: return request.deny()
            listener.onMediaPermissionRequest(
                BrowserEngineMediaPermissionRequest(
                    origin = request.origin.toString(),
                    permissions = requested,
                    response = BrowserEnginePermissionSetResponse { allowed ->
                        val resources = buildList {
                            if (SitePermission.Camera in allowed) {
                                add(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                            }
                            if (SitePermission.Microphone in allowed) {
                                add(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                            }
                        }
                        if (resources.isEmpty()) request.deny()
                        else request.grant(resources.toTypedArray())
                    },
                ),
            )
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String,
            callback: GeolocationPermissions.Callback,
        ) {
            val listener = contentPermissionListener
                ?: return callback.invoke(origin, false, false)
            listener.onContentPermissionRequest(
                BrowserEngineContentPermissionRequest(
                    origin = origin,
                    permission = SitePermission.Location,
                    response = BrowserEngineBooleanResponse { allowed ->
                        callback.invoke(origin, allowed, false)
                    },
                ),
            )
        }

        override fun onJsAlert(
            view: WebView,
            url: String,
            message: String,
            result: JsResult,
        ): Boolean = dispatchPrompt(
            BrowserWebPromptKind.Alert,
            message,
            null,
            onConfirm = { result.confirm() },
            onDismiss = { result.cancel() },
        )

        override fun onJsConfirm(
            view: WebView,
            url: String,
            message: String,
            result: JsResult,
        ): Boolean = dispatchPrompt(
            BrowserWebPromptKind.Confirm,
            message,
            null,
            onConfirm = { result.confirm() },
            onDismiss = { result.cancel() },
        )

        override fun onJsPrompt(
            view: WebView,
            url: String,
            message: String,
            defaultValue: String?,
            result: JsPromptResult,
        ): Boolean = dispatchPrompt(
            BrowserWebPromptKind.Text,
            message,
            defaultValue,
            onConfirm = { value -> result.confirm(value) },
            onDismiss = { result.cancel() },
        )

        override fun onJsBeforeUnload(
            view: WebView,
            url: String,
            message: String,
            result: JsResult,
        ): Boolean = dispatchPrompt(
            BrowserWebPromptKind.BeforeUnload,
            message,
            null,
            onConfirm = { result.confirm() },
            onDismiss = { result.cancel() },
        )
    }

    private fun publishHistoryState(view: WebView, visibleCommitUrl: String? = null) {
        val history = view.copyBackForwardList()
        if (history.currentIndex !in 0 until history.size) return
        if (visibleCommitUrl != null && history.currentItem?.url != visibleCommitUrl) return
        val state = GeckoBrowserHistoryState(
            urls = List(history.size) { index -> history.getItemAtIndex(index).url },
            currentIndex = history.currentIndex,
            currentTitle = view.title,
        )
        if (visibleCommitUrl == null) {
            trailHistoryTracker.onHistoryStateChanged(state)
        } else {
            trailHistoryTracker.onHistoryCheckpoint(state)
        }
    }

    private fun dispatchPrompt(
        kind: BrowserWebPromptKind,
        message: String,
        defaultValue: String?,
        onConfirm: (String?) -> Unit,
        onDismiss: () -> Unit,
    ): Boolean {
        val listener = webPromptListener ?: return false
        listener.onWebPrompt(
            BrowserEngineWebPromptRequest(
                kind = kind,
                title = webView.title,
                message = message,
                defaultValue = defaultValue,
                response = object : BrowserEngineWebPromptResponse {
                    override fun confirm(value: String?) = onConfirm(value)

                    override fun dismiss() = onDismiss()
                },
            ),
        )
        return true
    }

    private fun applyPrivacyPolicy() {
        setGlobalThirdPartyCookieBlocking(privacyPolicy.blockThirdPartyCookies)
        applyUserAgent()
        host.updatePolicy(privacyPolicy, policyRevision)
    }

    private fun applyUserAgent() {
        // Changing the UA during a native POST/redirect restarts it in WebView.
        if (navigationInProgress) return
        val userAgent = if (privacyPolicy.federatedLoginCompatibilityEnabled) {
            FederatedLoginRules.compatibleUserAgent(defaultUserAgent)
        } else {
            defaultUserAgent
        }
        val effectiveUserAgent = if (desktopMode) DesktopSiteRules.desktopUserAgent(userAgent) else userAgent
        if (webView.settings.userAgentString != effectiveUserAgent) {
            webView.settings.userAgentString = effectiveUserAgent
        }
    }

    private fun handleInitialPopupNavigation(url: String): Boolean {
        val prepared = preparedPopup ?: return false
        if (!initialPopupNavigationPending || url == "about:blank") return false
        initialPopupNavigationPending = false
        if (contentBlocker.shouldBlockPopup(url, prepared.openerUrl)) {
            prepared.opener.privacyEventSink.onEvent(
                GeckoPrivacyEvent(
                    requestUrl = url,
                    pageUrl = prepared.openerUrl,
                    ruleId = null,
                    wasBlocked = true,
                    isBuiltIn = true,
                    isCompatibilityObservation = false,
                ),
            )
            closeRequestListener?.onCloseRequest()
            return true
        }
        if (SystemWebViewBlobDownloadRules.isPopupBlobDownload(
                blobUrl = url,
                pageUrl = prepared.openerUrl.orEmpty(),
                hasUserGesture = true,
            )
        ) {
            prepared.opener.dispatchDownloadResponse(url, null, null)
            closeRequestListener?.onCloseRequest()
            return true
        }
        return navigationRequestListener?.onNavigationRequest(
            GeckoMainFrameNavigationRequest(
                url = url,
                isRedirect = false,
                hasUserGesture = true,
                isDirectNavigation = true,
                target = BrowserEngineNavigationTarget.Current,
            ),
        ) == GeckoNavigationRequestDecision.Deny
    }

    private fun applyDocumentCosmetics(url: String?) {
        val policy = privacyPolicy
        if (policy.hideCookieConsent && !policy.cookieBannerRemovalDisabled) {
            val consentScript = contentBlocker.consentScriptIfReady()
            if (consentScript != null) {
                webView.evaluateJavascript(consentScript, null)
            } else if (!consentReadyCallbackRegistered) {
                consentReadyCallbackRegistered = true
                contentBlocker.onConsentScriptReady { readyScript ->
                    webView.post {
                        if (
                            !closed &&
                            privacyPolicy.hideCookieConsent &&
                            !privacyPolicy.cookieBannerRemovalDisabled
                        ) {
                            webView.evaluateJavascript(readyScript, null)
                        }
                    }
                }
            }
        } else {
            webView.evaluateJavascript(contentBlocker.consentRemovalScript, null)
        }
        if (policy.blockAdsAndTrackers) {
            val script = listOf(
                contentBlocker.adCosmeticDocumentStartScript(
                pageUrl = url,
                pausedHosts = policy.pausedHosts,
                ),
                contentBlocker.adProceduralDocumentStartScript(url),
                contentBlocker.bareFilterScript(url, policy.pausedHosts),
                contentBlocker.windowOpenDefuserScript(url),
                candyCosmeticScript(url),
            ).filter(String::isNotBlank).joinToString(";\n")
            if (script.isNotBlank()) webView.evaluateJavascript(script, null)
            if (!cosmeticsReadyCallbackRegistered) {
                cosmeticsReadyCallbackRegistered = true
                contentBlocker.onCosmeticRulesReady {
                    webView.post { if (!closed) applyDocumentCosmetics(currentPageUrl) }
                }
            }
        }
    }

    private fun candyCosmeticScript(url: String?): String {
        val pageUrl = url ?: return ""
        val selectors = requestPrivacyState.candyMatcher.cosmeticRules(pageUrl, profileId)
            .mapNotNull { it.cosmeticSelector }
        if (selectors.isEmpty()) return ""
        val css = selectors.joinToString("\n") { selector ->
            "$selector { display: none !important; }"
        }
        return "(()=>{const s=document.createElement('style');" +
            "s.dataset.candyUserCosmetic='1';s.textContent=${org.json.JSONObject.quote(css)};" +
            "(document.head||document.documentElement).appendChild(s);})()"
    }

    private fun installSafeAreaScript() {
        safeAreaScriptHandler = addDocumentStartScript(host.safeAreaInstallScript)
    }

    private fun installAntiFingerprintingPolicy() {
        antiFingerprintingScriptHandler = addDocumentStartScript(
            AntiFingerprintingScript.create(antiFingerprintingSeed),
        )
    }

    private fun installAnimationPolicy() {
        animationPolicyScriptHandler?.remove()
        animationPolicyScriptHandler = addDocumentStartScript(
            WebContentAnimationPolicyScript.script(privacyPolicy.animationsEnabled),
        )
    }

    private fun installPrivacySignalPolicy() {
        privacySignalScriptHandler?.remove()
        privacySignalScriptHandler = addDocumentStartScript(
            PrivacySignalDocumentScript.installScript(privacySignalSettings()),
        )
    }

    private fun privacySignalSettings() = PrivacySignalSettings(
        doNotTrackEnabled = privacyPolicy.doNotTrackEnabled,
        globalPrivacyControlEnabled = privacyPolicy.globalPrivacyControlEnabled,
    )

    private fun loadUrlWithPrivacySignals(url: String) {
        privacySignalHeaderRefreshPending = false
        webView.loadUrl(url, privacySignalSettings().requestHeaders())
    }

    private fun reloadWithPrivacySignals() {
        if (!privacySignalHeaderRefreshPending) {
            webView.reload()
            return
        }
        privacySignalHeaderRefreshPending = false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(webView.url ?: currentPageUrl)
        if (safeUrl == null) {
            webView.reload()
        } else {
            loadUrlWithPrivacySignals(safeUrl)
        }
    }

    private fun installAutoplayPolicy() {
        autoplayScriptHandler?.remove()
        autoplayScriptHandler = null
        webView.evaluateJavascript(VideoAutoplayBlockerScript.cleanupScript, null)
        if (
            !autoplayBlocked ||
            !supportsDocumentStartInjection()
        ) return
        autoplayScriptHandler = addDocumentStartScript(VideoAutoplayBlockerScript.installScript)
    }

    private fun installWebRtcPolicy() {
        webRtcScriptHandler?.remove()
        webRtcScriptHandler = null
        if (!WebRtcProtectionRules.blocksSystemWebViewPeerConnections(webRtcProtectionMode)) {
            webView.settings.javaScriptEnabled = true
            return
        }
        webRtcScriptHandler = addDocumentStartScript(WebRtcBlockerScript.installScript)
        webView.settings.javaScriptEnabled = webRtcScriptHandler != null
    }

    private fun forcePageZoomScript(): String {
        val host = privacyPolicy.pageHost
        if (!privacyPolicy.forcePageZooming || host == null) return ""
        val script = webView.context.assets.open("candy_privacy/force_page_zoom.js")
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        return "if (window.top === window && location.hostname.toLowerCase() === " +
            org.json.JSONObject.quote(host) + ") {\nif (!globalThis.CandyForcePageZoom) {\n" + script +
            "\n}\nCandyForcePageZoom.setEnabled(true);\n}"
    }

    private fun installForcePageZoomPolicy() {
        forcePageZoomScriptHandler?.remove()
        forcePageZoomScriptHandler = null
        val script = forcePageZoomScript()
        if (script.isNotEmpty()) forcePageZoomScriptHandler = addDocumentStartScript(script)
    }

    private fun installDesktopViewportPolicy() {
        desktopViewportScriptHandler?.remove()
        desktopViewportScriptHandler = null
        if (!desktopMode) return
        val domain = desktopViewportDomain ?: return
        desktopViewportScriptHandler = addDocumentStartScript(
            DesktopViewportScript.create(listOf(domain)),
        )
    }

    private fun installMediaBridge() {
        if (
            !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) ||
            !supportsDocumentStartInjection()
        ) return
        runCatching {
            WebViewCompat.addWebMessageListener(
                webView,
                SystemWebViewMediaBridge.NAME,
                setOf("*"),
            ) { _, message, sourceOrigin, _, _ ->
                if (sourceOrigin.scheme?.lowercase() !in setOf("http", "https")) {
                    return@addWebMessageListener
                }
                val state = SystemWebViewMediaBridge.parse(message.data, mediaBridgeToken)
                    ?: return@addWebMessageListener
                latestMediaState = GeckoMediaSessionState(
                        isActive = state.isActive,
                        isPlaying = state.isPlaying,
                        isFullscreen = state.isFullscreen,
                        title = state.title,
                        currentPositionMillis = state.currentPositionMillis,
                        durationMillis = state.durationMillis,
                        playbackRate = state.playbackRate,
                        sourceUrl = state.sourceUrl,
                        videoWidth = state.videoWidth,
                        videoHeight = state.videoHeight,
                        audioTrackCount = 1,
                        videoTrackCount = if (state.isVideo) 1 else 0,
                    )
                mediaStateListener?.onStateChanged(latestMediaState)
                updateFullscreenState(state.isFullscreen || customFullscreenView != null)
            }
            mediaScriptHandler = addDocumentStartScript(
                SystemWebViewMediaBridge.script(mediaBridgeToken),
            ) ?: error("Document-start injection unavailable")
        }.onFailure { removeMediaBridge() }
    }

    private fun removeMediaBridge() {
        mediaScriptHandler?.remove()
        mediaScriptHandler = null
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            runCatching {
                WebViewCompat.removeWebMessageListener(webView, SystemWebViewMediaBridge.NAME)
            }
        }
    }

    private fun dismissCustomFullscreenView(notify: Boolean) {
        val scrollPosition = customFullscreenScrollPosition
        customFullscreenScrollPosition = null
        customFullscreenView?.let { view -> (view.parent as? ViewGroup)?.removeView(view) }
        customFullscreenView = null
        val callback = customFullscreenCallback
        customFullscreenCallback = null
        callback?.onCustomViewHidden()
        if (notify) {
            clearCustomFullscreenMediaState()
            updateFullscreenState(false)
            if (scrollPosition != null) restoreFullscreenScrollPosition(scrollPosition)
        } else {
            customFullscreenRevision++
        }
    }

    private data class FullscreenScrollPosition(
        val x: Int,
        val y: Int,
        val revision: Long,
        val navigationGeneration: Int,
    )

    private fun restoreFullscreenScrollPosition(position: FullscreenScrollPosition) {
        if (closed) return
        // The inline document and its normal host must render before restoring the entry offset.
        webView.postVisualStateCallback(position.revision, object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                webView.postOnAnimation {
                    if (
                        !closed && customFullscreenView == null &&
                        customFullscreenRevision == position.revision &&
                        privacyPolicy.navigationGeneration == position.navigationGeneration
                    ) {
                        webView.scrollTo(position.x, position.y)
                    }
                }
            }
        })
    }

    private fun clearCustomFullscreenMediaState() {
        val state = latestMediaState
        if (!state.isFullscreen) return
        latestMediaState = state.copy(isFullscreen = false)
        mediaStateListener?.onStateChanged(latestMediaState)
    }

    private fun updateFullscreenState(fullscreen: Boolean) {
        if (lastFullscreenState == fullscreen) return
        lastFullscreenState = fullscreen
        fullscreenStateListener?.onStateChanged(fullscreen)
    }

    private fun pageExecutionWorld(): JavaScriptExecutionWorld? = runCatching {
        WebViewCompat.getExecutionWorld(webView, JavaScriptExecutionWorld.PAGE_WORLD_NAME)
    }.getOrNull()

    private fun supportsDocumentStartInjection(): Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD) ||
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    private fun addDocumentStartScript(script: String): ScriptHandler? = runCatching {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD)) {
            val pageWorld = pageExecutionWorld() ?: return null
            WebViewCompat.addJavaScriptOnEvent(
                webView,
                script,
                WebViewCompat.INJECTION_EVENT_DOCUMENT_START,
                setOf("*"),
                pageWorld,
            )
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, script, setOf("*"))
        } else {
            return null
        }
    }.getOrNull()

    private fun onSafeAreaFallback(
        navigationGeneration: Int,
        revision: Long,
        themeColor: String?,
        isTopHeader: Boolean,
    ) {
        val policy = privacyPolicy
        if (
            closed || navigationGeneration != policy.navigationGeneration ||
            revision != policyRevision
        ) {
            return
        }
        privacyEventSink.onEvent(
            GeckoPrivacyEvent(
                requestUrl = webView.url.orEmpty(),
                pageUrl = webView.url,
                ruleId = null,
                wasBlocked = false,
                isBuiltIn = true,
                isCompatibilityObservation = false,
                safeAreaFallbackNavigationGeneration = navigationGeneration,
                safeAreaFallbackThemeColor = themeColor,
                safeAreaFallbackIsTopHeader = isTopHeader,
            ),
        )
    }

    private fun onStatusBarBackdrop(generation: Int, revision: Long, themeColor: String?) {
        if (closed || generation != privacyPolicy.navigationGeneration || revision != policyRevision) return
        privacyEventSink.onEvent(
            GeckoPrivacyEvent(
                requestUrl = webView.url.orEmpty(),
                pageUrl = webView.url,
                ruleId = null,
                wasBlocked = false,
                isBuiltIn = true,
                isCompatibilityObservation = false,
                statusBarBackdropNavigationGeneration = generation,
                statusBarBackdropThemeColor = themeColor,
            ),
        )
    }

    private fun startDownload(
        url: String,
        contentDisposition: String?,
        mimeType: String?,
        listener: GeckoDownloadTransferListener,
    ): GeckoDownloadCancellation? {
        downloadDiagnostics.record(AppLogEvent.SystemDownloadPlatform)
        val safeUri = runCatching { Uri.parse(url) }.getOrNull()
            ?.takeIf { it.scheme == "http" || it.scheme == "https" }
            ?: run {
                listener.onFailed(GeckoDownloadFailure.InvalidRequest)
                return null
            }
        val downloadRequest = BrowserDownloadRequestFactory.create(
            url = url,
            contentDisposition = contentDisposition,
            mimeType = mimeType,
        )
        val fileName = downloadRequest?.fileName ?: "download"
        val effectiveMimeType = if (
            downloadRequest?.let(BrowserDownloadRequestFactory::isAndroidPackage) == true
        ) {
            "application/vnd.android.package-archive"
        } else {
            mimeType
        }
        val request = DownloadManager.Request(safeUri)
            .setMimeType(effectiveMimeType)
            .setTitle(fileName)
            .setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED,
            )
        WebViewProfileCookies.managerFor(webView)?.getCookie(url)
            ?.let { request.addRequestHeader("Cookie", it) }
        request.addRequestHeader("User-Agent", webView.settings.userAgentString)
        val manager = appContext.getSystemService(DownloadManager::class.java) ?: return null
        val id = runCatching {
            DownloadStorage(appContext).configureDownloadManagerDestination(
                request,
                BrowserSessionStore(appContext).loadDownloadSettings(),
                fileName,
            )
            manager.enqueue(request)
        }.getOrElse {
            downloadDiagnostics.record(AppLogEvent.SystemDownloadEnqueueFailed, it)
            listener.onFailed(GeckoDownloadFailure.Storage)
            return null
        }
        dev.sk2andy.materialbrowser.data.DownloadProvenanceStore(appContext).record(id, fileName, profileId, isPrivate)
        listener.onStarted(
            GeckoDownloadTransferStart(
                id = id.toInt(),
                fileName = fileName,
                mimeType = effectiveMimeType ?: "application/octet-stream",
                sourceUrl = url,
                referrer = webView.url,
                startedAtMillis = System.currentTimeMillis(),
                totalBytes = -1,
            ),
        )
        return GeckoDownloadCancellation { manager.remove(id) }
    }

    private fun dispatchDirectPackageDownload(url: String): Boolean {
        val fileName = runCatching { Uri.parse(url).lastPathSegment }
            .getOrNull()
            ?.takeIf { it.endsWith(".apk", ignoreCase = true) }
            ?: return false
        val listener = downloadResponseListener ?: return false
        val mimeType = "application/vnd.android.package-archive"
        listener.onDownloadResponse(
            GeckoExternalDownloadResponse(
                metadata = dev.sk2andy.materialbrowser.browser.BrowserEngineDownloadResponse(
                    url = url,
                    contentDisposition = "attachment; filename=\"$fileName\"",
                    mimeType = mimeType,
                ),
                startTransfer = { transferListener ->
                    startDownload(
                        url = url,
                        contentDisposition = "attachment; filename=\"$fileName\"",
                        mimeType = mimeType,
                        listener = transferListener,
                    )
                },
                discard = {},
            ),
        )
        return true
    }

    private fun publish(
        type: BrowserEngineEventType,
        address: String? = webView.url,
        title: String? = webView.title,
        isLoading: Boolean? = null,
        failureDescription: String? = null,
        httpStatusCode: Int? = null,
        progress: Int? = null,
    ) {
        eventSink.onEngineEvent(
            BrowserEngineEvent(
                tabId = tabId,
                type = type,
                address = address,
                title = title,
                canGoBack = webView.canGoBack(),
                canGoForward = webView.canGoForward(),
                failureDescription = failureDescription,
                isLoading = isLoading,
                httpStatusCode = httpStatusCode,
                progress = progress,
            ),
        )
    }

}

private class SystemWebViewHost(
    context: Context,
    private val onFallback: (Int, Long, String?, Boolean) -> Unit,
    private val onBackdrop: (Int, Long, String?) -> Unit,
    private val onInputConnectionCreated: () -> Unit,
) : WebView(context), GeckoViewInsetHost {
    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
        super.onCreateInputConnection(outAttrs)?.also {
            // A hydrated page can change its viewport declaration after first paint.
            onInputConnectionCreated()
        }

    var restoreEditorOnKeyboardShow = false
    var textDocumentGeneration = 0L
    var canHighlight = false
    var selectedTextActionsEnabled: () -> Boolean = { false }
    var selectedTextActionListener:
        ((WebTextSelectionAction, String) -> Unit)? = null

    override fun startActionMode(callback: android.view.ActionMode.Callback): android.view.ActionMode? =
        super.startActionMode(selectionCallback(callback))

    override fun startActionMode(callback: android.view.ActionMode.Callback, type: Int): android.view.ActionMode? =
        super.startActionMode(selectionCallback(callback), type)

    private fun selectionCallback(callback: android.view.ActionMode.Callback): android.view.ActionMode.Callback {
        val actionsEnabled = selectedTextActionListener != null && selectedTextActionsEnabled()
        val candyMenuItems = WebSettings.MENU_ITEM_WEB_SEARCH or WebSettings.MENU_ITEM_SHARE
        settings.disabledActionModeMenuItems = if (actionsEnabled) {
            settings.disabledActionModeMenuItems or candyMenuItems
        } else {
            settings.disabledActionModeMenuItems and candyMenuItems.inv()
        }
        if (callback is WebTextActionModeCallback || !actionsEnabled) return callback
        return WebTextActionModeCallback(this, callback, { textDocumentGeneration }, { canHighlight }) { action, text ->
            if (selectedTextActionsEnabled()) selectedTextActionListener?.invoke(action, text)
        }
    }

    val safeAreaInstallScript = SystemWebViewSafeAreaScript.installScript(context)
    private val providerVersion = WebView.getCurrentWebViewPackage()?.versionName
    private val supportsNativeCssSafeArea = SystemWebViewSafeAreaRules.supportsCssSafeAreaInsets(providerVersion)
    override val resizesViewportForKeyboard = SystemWebViewSafeAreaRules.resizesViewportForKeyboard(providerVersion)
    private var privacyPolicy = GeckoPrivacyPolicy.Disabled
    private var policyRevision = 0L
    @Volatile
    private var safeAreaConfiguration = SystemWebViewSafeAreaScript.configuration(privacyPolicy, 0, 0)
    private var documentRequestsContentResize = false
    private var ownsKeyboardInset = false
    private var visibleKeyboardLayout: Pair<GeckoViewInsetLayout, WindowInsetsCompat>? = null
    private var currentLayout = GeckoViewInsetLayout(
        margins = GeckoViewInsets.Zero,
        rendererSafeAreaOverride = GeckoViewInsets.Zero,
        scrollableTopInsetPx = 0,
    )

    init {
        addJavascriptInterface(
            object {
                @android.webkit.JavascriptInterface
                fun configuration(): String = safeAreaConfiguration

                @android.webkit.JavascriptInterface
                fun fallbackToNative(
                    generation: Int,
                    revision: Long,
                    themeColor: String?,
                    isTopHeader: Boolean,
                ) = post { onFallback(generation, revision, themeColor, isTopHeader) }

                @android.webkit.JavascriptInterface
                fun statusBarBackdrop(generation: Int, revision: Long, themeColor: String?) =
                    post { onBackdrop(generation, revision, themeColor) }
            },
            SystemWebViewSafeAreaScript.BRIDGE_NAME,
        )
    }

    fun contentScrollRangePx(): Int = computeVerticalScrollRange()

    fun setDocumentRequestsContentResize(requested: Boolean) {
        if (documentRequestsContentResize == requested) return
        documentRequestsContentResize = requested
        visibleKeyboardLayout?.let { (layout, insets) -> updateInsets(layout, insets) }
    }

    // Clamp before Android calls either a provider listener or WebView.onApplyWindowInsets.
    override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets =
        super.dispatchApplyWindowInsets(rendererWindowInsets(insets))

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets =
        super.onApplyWindowInsets(rendererWindowInsets(insets))

    private fun rendererWindowInsets(insets: WindowInsets): WindowInsets {
        // Pre-144 providers can retain env() after a cutout disappears. Keep their renderer
        // insets zero from the first delivery; the shared CSS policy supplies the safe area.
        val override = if (supportsNativeCssSafeArea) {
            currentLayout.rendererSafeAreaOverride ?: return insets
        } else {
            GeckoViewInsets.Zero
        }
        return WindowInsetsCompat.toWindowInsetsCompat(insets, this)
            .withSafeAreaOverride(override, consumeKeyboard = ownsKeyboardInset)
            .toWindowInsets()
            ?: insets
    }

    fun updatePolicy(policy: GeckoPrivacyPolicy, revision: Long) {
        privacyPolicy = policy
        policyRevision = revision
        refreshSafeAreaConfiguration()
    }

    private fun refreshSafeAreaConfiguration() {
        val layout = currentLayout
        val topInsetPx = if (layout.margins.top == 0) {
            minOf(privacyPolicy.cssSafeAreaTopInsetPx, layout.rendererSafeAreaOverride?.top ?: 0)
        } else {
            0
        }
        val configuration = SystemWebViewSafeAreaScript.configuration(
            policy = privacyPolicy,
            revision = policyRevision,
            topInsetPx = topInsetPx,
            nativeTopInsetPx = layout.margins.top,
        )
        if (safeAreaConfiguration == configuration) return
        safeAreaConfiguration = configuration
        evaluateJavascript(safeAreaInstallScript, null)
    }

    override fun updateInsets(
        layout: GeckoViewInsetLayout,
        windowInsets: WindowInsetsCompat,
    ) {
        val animateTopInsetChange = privacyPolicy.animationsEnabled &&
            WebContentTopInsetTransitionRules.shouldAnimate(
                previousState = currentLayout.topInsetTransitionState,
                nextState = layout.topInsetTransitionState,
            )
        val providerLayout = if (supportsNativeCssSafeArea) {
            layout
        } else {
            val cutout = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
            SystemWebViewSafeAreaRules.withNativeCutoutMargins(
                layout,
                GeckoViewInsets(
                    left = cutout.left,
                    top = cutout.top,
                    right = cutout.right,
                    bottom = cutout.bottom,
                ),
            )
        }
        val ime = WindowInsetsCompat.Type.ime()
        val keyboardBottom = if (windowInsets.isVisible(ime)) windowInsets.getInsets(ime).bottom else 0
        visibleKeyboardLayout = if (resizesViewportForKeyboard && keyboardBottom > 0) layout to windowInsets else null
        val contentLayout = if (documentRequestsContentResize && resizesViewportForKeyboard) {
            SystemWebViewSafeAreaRules.withDocumentKeyboardMargin(providerLayout, keyboardBottom)
        } else {
            null
        }
        currentLayout = contentLayout ?: providerLayout
        ownsKeyboardInset = contentLayout != null
        applyCurrentLayout(animateTopInsetChange)
        // Keep normal inset delivery unchanged. For explicit content resize the
        // host takes the keyboard space, so the provider must not take it again.
        val rendererInsets = if (contentLayout != null) {
            windowInsets
        } else {
            layout.rendererSafeAreaOverride
                ?.let { windowInsets.withSafeAreaOverride(it, consumeKeyboard = false) }
                ?: windowInsets
        }
        ViewCompat.dispatchApplyWindowInsets(this, rendererInsets)
        // WebView can reset the visual viewport offset while Android restores the keyboard.
        // Wait for the focused window's IME insets, not the old snapshot at onResume.
        if (restoreEditorOnKeyboardShow && hasWindowFocus() && windowInsets.isVisible(WindowInsetsCompat.Type.ime())) {
            restoreEditorOnKeyboardShow = false
            evaluateJavascript(TextInputOcclusionScript.restoreFocusedEditor, null)
        }
        refreshSafeAreaConfiguration()
    }

    private fun applyCurrentLayout(animateTopInsetChange: Boolean = false) {
        val layout = currentLayout
        val nativeTopInset = layout.margins.top
        (layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
            val previousTopMargin = params.topMargin
            if (
                params.leftMargin != layout.margins.left ||
                params.topMargin != nativeTopInset ||
                params.rightMargin != layout.margins.right ||
                params.bottomMargin != layout.margins.bottom
            ) {
                params.setMargins(
                    layout.margins.left,
                    nativeTopInset,
                    layout.margins.right,
                    layout.margins.bottom,
                )
                layoutParams = params
                smoothWebContentTopInsetChange(
                    previousTopInsetPx = previousTopMargin,
                    nextTopInsetPx = nativeTopInset,
                    animateChange = animateTopInsetChange,
                )
            }
        }
        setPadding(0, 0, 0, 0)
    }
}

private fun WindowInsetsCompat.withSafeAreaOverride(
    override: GeckoViewInsets,
    consumeKeyboard: Boolean,
): WindowInsetsCompat {
    val builder = WindowInsetsCompat.Builder(this)
    if (consumeKeyboard) {
        builder.setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
        builder.setVisible(WindowInsetsCompat.Type.ime(), false)
    }
    // WebView also reads the platform cutout object; changing its type insets alone leaves env()
    // active on an edge that Candy has already moved into a native margin.
    toWindowInsets()?.displayCutout?.let { cutout ->
        val originalSafeInsets = Insets.of(
            cutout.safeInsetLeft,
            cutout.safeInsetTop,
            cutout.safeInsetRight,
            cutout.safeInsetBottom,
        )
        val originalWaterfallInsets = Insets.toCompatInsets(cutout.waterfallInsets)
        val safeInsets = originalSafeInsets.clampedTo(override)
        val waterfallInsets = originalWaterfallInsets.clampedTo(override)
        if (safeInsets == originalSafeInsets && waterfallInsets == originalWaterfallInsets) return@let
        builder.setDisplayCutout(
            DisplayCutoutCompat(
                safeInsets,
                cutout.boundingRectLeft.takeIf { override.left > 0 },
                cutout.boundingRectTop.takeIf { override.top > 0 },
                cutout.boundingRectRight.takeIf { override.right > 0 },
                cutout.boundingRectBottom.takeIf { override.bottom > 0 },
                waterfallInsets,
            ),
        )
    }
    listOf(
        WindowInsetsCompat.Type.statusBars(),
        WindowInsetsCompat.Type.navigationBars(),
        WindowInsetsCompat.Type.displayCutout(),
    ).forEach { type ->
        builder.setInsets(type, getInsets(type).clampedTo(override))
        builder.setInsetsIgnoringVisibility(
            type,
            getInsetsIgnoringVisibility(type).clampedTo(override),
        )
    }
    return builder.build()
}

private fun Insets.clampedTo(maximum: GeckoViewInsets): Insets = Insets.of(
    left.coerceAtMost(maximum.left),
    top.coerceAtMost(maximum.top),
    right.coerceAtMost(maximum.right),
    bottom.coerceAtMost(maximum.bottom),
)
