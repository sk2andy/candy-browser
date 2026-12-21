package dev.sk2andy.materialbrowser.browser.gecko

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import dev.sk2andy.materialbrowser.browser.BrowserEngineAndroidPermissionRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineAuthPromptRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineBooleanResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineContentPermissionRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineDownloadResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineFilePromptRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineMediaPermissionRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineNavigationTarget
import dev.sk2andy.materialbrowser.browser.BrowserEngineWebPromptRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollListener
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollMetrics
import dev.sk2andy.materialbrowser.browser.BrowserBackdropBlurRegion
import dev.sk2andy.materialbrowser.browser.BrowserViewportRect
import dev.sk2andy.materialbrowser.browser.TextInputOcclusionProbeMode
import dev.sk2andy.materialbrowser.browser.TextInputOcclusionProbeResult
import dev.sk2andy.materialbrowser.browser.actions.BrowserContentTargetListener
import dev.sk2andy.materialbrowser.browser.actions.WebContentTarget
import dev.sk2andy.materialbrowser.browser.annotation.WebTextSelectionAction
import dev.sk2andy.materialbrowser.browser.engine.BrowserEngineContentKind
import dev.sk2andy.materialbrowser.browser.permissions.SitePermissionDecision
import dev.sk2andy.materialbrowser.data.AppLogEvent
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineFailureKind
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebRequestError

internal data class GeckoBrowserSessionState(
    val url: String? = null,
    val title: String? = null,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val lastNavigationSucceeded: Boolean? = null,
    val crashed: Boolean = false,
    val failureDescription: String? = null,
    val failureKind: BrowserEngineFailureKind? = null,
    val httpStatusCode: Int? = null,
)

internal object GeckoNavigationFailureRules {
    fun kindForErrorCode(errorCode: Int): BrowserEngineFailureKind = when (errorCode) {
        WebRequestError.ERROR_OFFLINE -> BrowserEngineFailureKind.Offline
        WebRequestError.ERROR_UNKNOWN_HOST -> BrowserEngineFailureKind.UnknownHost
        WebRequestError.ERROR_HTTPS_ONLY -> BrowserEngineFailureKind.HttpsOnly
        else -> BrowserEngineFailureKind.Other
    }

    /** Fixed event names only: never record a request URI, exception, or certificate. */
    fun appLogEvent(errorCode: Int): AppLogEvent? = when (errorCode) {
        WebRequestError.ERROR_UNKNOWN_HOST -> AppLogEvent.GeckoNavigationDnsFailed
        WebRequestError.ERROR_SECURITY_BAD_CERT,
        WebRequestError.ERROR_SECURITY_SSL,
        WebRequestError.ERROR_BAD_HSTS_CERT,
        -> AppLogEvent.GeckoNavigationTlsFailed
        WebRequestError.ERROR_NET_TIMEOUT -> AppLogEvent.GeckoNavigationTimedOut
        WebRequestError.ERROR_CONNECTION_REFUSED,
        WebRequestError.ERROR_NET_RESET,
        WebRequestError.ERROR_NET_INTERRUPT,
        -> AppLogEvent.GeckoNavigationConnectionFailed
        WebRequestError.ERROR_OFFLINE -> AppLogEvent.GeckoNavigationOffline
        else -> null
    }
}

internal fun interface GeckoBrowserSessionStateListener {
    fun onStateChanged(state: GeckoBrowserSessionState)
}

internal data class GeckoBrowserHistoryState(
    val urls: List<String>,
    val currentIndex: Int,
    val currentTitle: String?,
)

internal fun interface GeckoBrowserHistoryStateListener {
    fun onHistoryStateChanged(state: GeckoBrowserHistoryState)
}

internal data class GeckoMainFrameNavigationRequest(
    val url: String,
    val isRedirect: Boolean,
    val hasUserGesture: Boolean,
    val isDirectNavigation: Boolean,
    val target: BrowserEngineNavigationTarget = BrowserEngineNavigationTarget.Current,
    /** Lets Gecko retain the original popup request while external app lookup completes. */
    val nativePopupResponse: BrowserEngineBooleanResponse? = null,
    val triggerUri: String? = null,
)

internal enum class GeckoNavigationRequestDecision {
    Allow,
    Deny,
    Pending,
}

internal fun interface GeckoNavigationRequestListener {
    fun onNavigationRequest(request: GeckoMainFrameNavigationRequest): GeckoNavigationRequestDecision
}

internal data class GeckoNewSessionRequest(
    val url: String,
    /** Unopened engine session that Candy must adopt before accepting the new window. */
    val session: BrowserEnginePreparedSession,
)

internal fun interface GeckoNewSessionListener {
    fun onNewSession(request: GeckoNewSessionRequest): Boolean
}

internal fun interface GeckoCloseRequestListener {
    fun onCloseRequest()
}

internal class GeckoExternalDownloadResponse(
    val metadata: BrowserEngineDownloadResponse,
    private val startTransfer: (GeckoDownloadTransferListener) -> GeckoDownloadCancellation?,
    private val discard: () -> Unit,
) : AutoCloseable {
    private var consumed = false

    fun start(listener: GeckoDownloadTransferListener): GeckoDownloadCancellation? {
        if (consumed) return null
        consumed = true
        return startTransfer(listener)
    }

    override fun close() {
        if (consumed) return
        consumed = true
        discard()
    }
}

internal fun interface GeckoDownloadResponseListener {
    /** The receiver must start or close the one-shot response. */
    fun onDownloadResponse(response: GeckoExternalDownloadResponse)
}

internal data class GeckoContextDownloadRequest(
    val url: String,
    val suggestedFileName: String? = null,
    val referrer: String? = null,
)

internal fun interface GeckoFilePromptListener {
    fun onFilePrompt(request: BrowserEngineFilePromptRequest)
}

internal fun interface GeckoAndroidPermissionRequestListener {
    fun onAndroidPermissionRequest(request: BrowserEngineAndroidPermissionRequest)
}

internal fun interface GeckoContentPermissionRequestListener {
    fun onContentPermissionRequest(request: BrowserEngineContentPermissionRequest)
}

internal fun interface GeckoMediaPermissionRequestListener {
    fun onMediaPermissionRequest(request: BrowserEngineMediaPermissionRequest)
}

internal fun interface GeckoAuthPromptListener {
    fun onAuthPrompt(request: BrowserEngineAuthPromptRequest)
}

internal fun interface GeckoWebPromptListener {
    fun onWebPrompt(request: BrowserEngineWebPromptRequest)
}

internal fun interface BrowserEnginePreviewCapture {
    fun cancel()
}

internal data class GeckoFindResult(
    val activeMatchOrdinal: Int,
    val matchCount: Int,
    val isDoneCounting: Boolean,
)

internal data class GeckoMediaSessionState(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isFullscreen: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val currentPositionMillis: Long = 0,
    val durationMillis: Long? = null,
    val playbackRate: Float = 1f,
    val sourceUrl: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val audioTrackCount: Int = 0,
    val videoTrackCount: Int = 0,
    val hasInlineVideo: Boolean = false,
    val isInlineVideoPlaying: Boolean = false,
    val isInlineVideoPresented: Boolean = false,
    val inlineVideoWidth: Int = 0,
    val inlineVideoHeight: Int = 0,
    val inlineVideoDocumentNonce: String? = null,
    val inlineVideoElementNonce: String? = null,
)

internal fun interface GeckoMediaSessionStateListener {
    fun onStateChanged(state: GeckoMediaSessionState)
}

internal data class GeckoInlineVideoIdentity(
    val documentNonce: String,
    val elementNonce: String,
)

internal data class GeckoInlineVideoOpenRequest(
    val identity: GeckoInlineVideoIdentity,
    val navigationGeneration: Int,
    val expected: Boolean = true,
)

internal fun interface GeckoInlineVideoOpenRequestListener {
    fun onOpenRequested(request: GeckoInlineVideoOpenRequest)
}

internal enum class GeckoInlineVideoGestureHapticPhase(val stableId: String) {
    RubberbandStart("rubberband-start"),
    RubberbandStop("rubberband-stop"),
    Confirm("confirm"),
}

internal data class GeckoInlineVideoGestureHaptic(
    val identity: GeckoInlineVideoIdentity,
    val navigationGeneration: Int,
    val phase: GeckoInlineVideoGestureHapticPhase,
)

internal fun interface GeckoInlineVideoGestureHapticListener {
    fun onHapticRequested(haptic: GeckoInlineVideoGestureHaptic)
}

internal fun interface GeckoFullscreenStateListener {
    fun onStateChanged(fullscreen: Boolean)
}

internal enum class GeckoMediaCommand {
    Play,
    Pause,
    Stop,
}

/**
 * UI-facing session port. The implementation owns GeckoSession and only exposes an Android View
 * for Compose hosting, so callers cannot reach or replace the process GeckoRuntime.
 */
internal interface GeckoBrowserSession {
    fun bindMozillaAccountWebChannel(
        handler: (String) -> String?,
        onReady: (Boolean) -> Unit,
    ): AutoCloseable? = null

    val supportsSiteDataDeletion: Boolean get() = false

    fun clearSiteData(url: String, onComplete: (Boolean) -> Unit) = onComplete(false)

    fun createOffscreenSurface(widthPx: Int, heightPx: Int): BrowserEngineOffscreenSurface? = null

    val profileId: String
    val isPrivate: Boolean

    fun setStateListener(listener: GeckoBrowserSessionStateListener?)

    fun setDocumentPresentedListener(listener: ((String?) -> Unit)?) = Unit

    fun setHistoryStateListener(listener: GeckoBrowserHistoryStateListener?)

    fun setNavigationRequestListener(listener: GeckoNavigationRequestListener?)

    fun setNewSessionListener(listener: GeckoNewSessionListener?) = Unit

    fun setCloseRequestListener(listener: GeckoCloseRequestListener?) = Unit

    fun setDownloadResponseListener(listener: GeckoDownloadResponseListener?) = Unit

    fun hasActiveDownload(): Boolean = false

    /** Fetches through Gecko so authenticated/profile/private request state stays engine-owned. */
    fun startContextDownload(
        request: GeckoContextDownloadRequest,
        listener: GeckoDownloadTransferListener,
    ): GeckoDownloadCancellation? = null

    fun setFilePromptListener(listener: GeckoFilePromptListener?) = Unit

    fun setAndroidPermissionRequestListener(
        listener: GeckoAndroidPermissionRequestListener?,
    ) = Unit

    fun setContentPermissionRequestListener(
        listener: GeckoContentPermissionRequestListener?,
    ) = Unit

    /** Keeps Gecko's stored notification decision aligned with Permission Radar. */
    fun setNotificationPermission(
        origin: String,
        decision: SitePermissionDecision,
        onComplete: (() -> Unit)? = null,
    ) {
        onComplete?.invoke()
    }

    fun setNotificationPermissionDecisionProvider(
        provider: ((String) -> SitePermissionDecision)?,
    ) = Unit

    fun setMediaPermissionRequestListener(listener: GeckoMediaPermissionRequestListener?) = Unit

    fun setAuthPromptListener(listener: GeckoAuthPromptListener?) = Unit

    fun setWebPromptListener(listener: GeckoWebPromptListener?) = Unit

    fun setContentTargetListener(listener: BrowserContentTargetListener?)

    fun dispatchContentTargetForTesting(target: WebContentTarget) = Unit

    fun setMediaStateListener(listener: GeckoMediaSessionStateListener?)

    fun setInlineVideoOpenRequestListener(listener: GeckoInlineVideoOpenRequestListener?) = Unit

    fun setInlineVideoGestureHapticListener(
        listener: GeckoInlineVideoGestureHapticListener?,
    ) = Unit

    /** Reports the page fullscreen lifecycle independently from media metadata updates. */
    fun setFullscreenStateListener(listener: GeckoFullscreenStateListener?) = Unit

    fun setScrollListener(listener: BrowserEngineScrollListener?)

    /** Bounded document metrics used by Candy's engine-neutral scrollbar overlay. */
    fun scrollMetrics(): BrowserEngineScrollMetrics? = null

    /** Scrolls the Gecko document without synthesizing touch events. */
    fun scrollToVerticalOffset(offsetPx: Int) = Unit

    fun scrollToTopSmoothly() = Unit

    /** Scrolls the Gecko document by a relative hardware-input delta. */
    fun scrollByVerticalOffset(deltaPx: Int) = Unit

    fun setVideoAutoplayBlocked(blocked: Boolean)

    /** Allows explicit Gecko login selection for cleartext HTTP origins. */
    fun setHttpPasswordManagerSelectionEnabled(enabled: Boolean) = Unit

    /** Mutes current and future Gecko media sessions without changing tab activity. */
    fun setAudioMuted(muted: Boolean)

    fun executeMediaCommand(command: GeckoMediaCommand)

    fun seekMedia(positionMillis: Long)

    /** Keeps Gecko's compositor surface in sync with Android picture-in-picture mode. */
    fun notifyPictureInPictureModeChanged(inPictureInPicture: Boolean)

    /** Keeps page media aligned with the user's PiP play or pause intent. */
    fun setPictureInPicturePlaybackExpected(expected: Boolean)

    fun preparePictureInPicturePlayback(
        identity: GeckoInlineVideoIdentity,
        onResult: (GeckoPictureInPicturePreparation?) -> Unit,
    ) = onResult(null)

    fun restorePictureInPicturePresentation(onResult: (Boolean) -> Unit) = onResult(false)

    fun setInlineVideoPresentation(
        identity: GeckoInlineVideoIdentity?,
        expected: Boolean,
        onResult: (Boolean) -> Unit,
    ) = onResult(false)

    /** Requests that Gecko leave DOM fullscreen through its public session API. */
    fun exitFullscreen() = Unit

    /** Reports renderer visibility; selected-session process protection is a separate signal. */
    fun setActive(active: Boolean)

    /** Protects the selected tab's process independently from renderer visibility. */
    fun setSelectedPriority(selected: Boolean) = Unit

    /** Drops reconstructible renderer UI images without closing the page. */
    fun trimUiMemory() = Unit

    /** Null means form state could not be checked and the session must remain resident. */
    fun containsFormData(onResult: (Boolean?) -> Unit) = onResult(null)

    /** Reports trusted user edits; engines without this probe retain their conservative form check. */
    fun containsUserInput(onResult: (Boolean?) -> Unit) = containsFormData(onResult)

    /** Binds Gecko's session delegates to Candy's stable tab identity. */
    fun bindExtensionTab(tabId: String, generation: Long) = Unit

    /** Binds Topping authorization to this exact renderer session and content purpose. */
    fun bindToppingSession(tabId: String, contentKind: BrowserEngineContentKind) = Unit

    /** Applies a compositor-owned backdrop region without replacing Gecko's SurfaceView. */
    fun setBackdropBlurRegion(region: BrowserBackdropBlurRegion?) = Unit

    /** Creates and binds the one View currently rendering this session. */
    fun createView(context: Context): View

    val contentPresentationGeneration: Long
        get() = 0L

    val isContentPresented: Boolean
        get() = true

    /**
     * Runs after Gecko has both started its compositor and painted valid page content.
     * A newer request replaces an older pending request for this session.
     */
    fun awaitContentPresented(listener: () -> Unit)

    /** Releases a View returned by [createView] without closing the navigable session. */
    fun releaseView(view: View)

    /** Captures the currently rendered viewport and returns a bounded tab-preview bitmap. */
    fun capturePreview(
        targetWidthPx: Int,
        visibleViewHeightPx: Int,
        maximumTargetHeightPx: Int,
        onComplete: (Bitmap?) -> Unit,
    ): BrowserEnginePreviewCapture?

    fun findInPage(
        query: String,
        forward: Boolean,
        onComplete: (GeckoFindResult?) -> Unit,
    )

    fun clearFindInPage()

    /** Extracts bounded article JSON through Candy's internal Gecko content-script bridge. */
    fun setSelectedTextActionListener(
        listener: ((WebTextSelectionAction, String) -> Unit)?,
    ) = Unit

    fun executeWebTextOperation(payload: String, onComplete: (Boolean) -> Unit) = onComplete(false)

    fun setWebAnnotationClickListener(listener: ((String) -> Unit)?) = Unit

    fun setFormDraftListener(listener: ((String) -> Unit)?) = Unit

    fun restoreFormDraft(payload: String, onComplete: (Boolean) -> Unit) = onComplete(false)

    fun extractPageForReader(onComplete: (String?) -> Unit)

    fun extractPageText(onComplete: (String?) -> Unit) = onComplete(null)

    /** Checks one committed document for a text editor hidden by browser chrome. */
    fun probeTextInputOcclusion(
        viewportRect: BrowserViewportRect,
        mode: TextInputOcclusionProbeMode,
        onComplete: (TextInputOcclusionProbeResult) -> Unit,
    ) = onComplete(TextInputOcclusionProbeResult.NoFocusedTextInput)

    /** Opens Gecko's Android print flow for the current document. */
    fun printPage(): Boolean

    /** Applies Gecko's native desktop/mobile UA and viewport policy for the next reload. */
    fun setDesktopMode(enabled: Boolean)

    /** Returns Gecko's own opaque session payload for a regular tab, if Gecko has produced one. */
    fun sessionStateSnapshot(): String? = null

    /** Restores the validated regular profile's opaque state at the expected tab address. */
    fun restoreSessionState(encodedState: String, expectedUrl: String? = null): Boolean = false

    /** Loads a validated HTTP(S) URL. Returns false when validation rejects the input. */
    fun loadUrl(url: String): Boolean

    /** Replaces the current history entry with a validated HTTP(S) URL. */
    fun replaceHistoryUrl(url: String): Boolean = loadUrl(url)

    /** Retries a failed URL without duplicating a matching committed history entry. */
    fun retryFailedPage(url: String): Boolean = loadUrl(url)

    /** Loads an already host-validated moz-extension options URL through startup gates. */
    fun loadExtensionUrl(url: String): Boolean = false

    fun updatePrivacyPolicy(
        policy: GeckoPrivacyPolicy,
        reloadOnCookiePermissionChange: Boolean = false,
        onReady: () -> Unit = {},
    ) = onReady()

    fun goBack()

    fun goForward()

    fun goToHistoryIndex(index: Int)

    /** Returns a known history target relative to the current entry without navigating. */
    fun historyUrlAtOffset(offset: Int): String?

    fun reload()

    fun stop()

    /** Permanently releases this session. Private session state must never be persisted. */
    fun close()
}
