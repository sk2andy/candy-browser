package dev.sk2andy.materialbrowser.browser.gecko

import android.content.Context
import android.content.res.Configuration
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.RectF
import android.graphics.Region
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.SparseArray
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.RoundedRectBlurRegion
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewStructure
import android.view.autofill.AutofillValue
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.annotation.UiThread
import androidx.annotation.VisibleForTesting
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.BrowserPerformanceTrace
import dev.sk2andy.materialbrowser.browser.BrowserBackdropBlurRegion
import dev.sk2andy.materialbrowser.browser.BrowserBackdropBlurRules
import dev.sk2andy.materialbrowser.browser.BrowserSurfaceBackdropBlurRegion
import dev.sk2andy.materialbrowser.browser.BrowserEngineAndroidPermissionRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineAuthPromptRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineAuthPromptResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineBooleanResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineContentPermissionRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineDownloadResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineFileCapture
import dev.sk2andy.materialbrowser.browser.BrowserEngineFilePromptRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineFilePromptResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineMediaPermissionRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineNavigationTarget
import dev.sk2andy.materialbrowser.browser.BrowserEnginePermissionRules
import dev.sk2andy.materialbrowser.browser.BrowserEnginePermissionSetResponse
import dev.sk2andy.materialbrowser.browser.BrowserEngineWebPromptRequest
import dev.sk2andy.materialbrowser.browser.BrowserEngineWebPromptResponse
import dev.sk2andy.materialbrowser.browser.BrowserWebPromptKind
import dev.sk2andy.materialbrowser.browser.BrowserWebPromptChoice
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollEvent
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollEventSource
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollListener
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollMetrics
import dev.sk2andy.materialbrowser.browser.BrowserPreviewBitmapRenderer
import dev.sk2andy.materialbrowser.browser.BrowserViewportRect
import dev.sk2andy.materialbrowser.browser.DnsOverHttpsSettings
import dev.sk2andy.materialbrowser.browser.HttpsOnlyMode
import dev.sk2andy.materialbrowser.browser.GeckoInternalPageRules
import dev.sk2andy.materialbrowser.browser.TextInputOcclusionProbeMode
import dev.sk2andy.materialbrowser.browser.TextInputOcclusionProbeResult
import dev.sk2andy.materialbrowser.browser.WebContentTopInsetTransitionRules
import dev.sk2andy.materialbrowser.browser.WebRtcProtectionMode
import dev.sk2andy.materialbrowser.browser.annotation.WebTextSelectionAction
import dev.sk2andy.materialbrowser.browser.smoothWebContentTopInsetChange
import dev.sk2andy.materialbrowser.browser.actions.BrowserContentTargetKind
import dev.sk2andy.materialbrowser.browser.actions.BrowserContentTargetListener
import dev.sk2andy.materialbrowser.browser.actions.BrowserContentTargetRules
import dev.sk2andy.materialbrowser.browser.actions.WebContentTarget
import dev.sk2andy.materialbrowser.browser.credentials.AndroidCredentialPromptHost
import dev.sk2andy.materialbrowser.browser.credentials.CredentialPromptHost
import dev.sk2andy.materialbrowser.browser.credentials.CredentialPromptIdentity
import dev.sk2andy.materialbrowser.browser.credentials.CredentialPromptRules
import dev.sk2andy.materialbrowser.browser.engine.BrowserEngineContentKind
import dev.sk2andy.materialbrowser.browser.engine.BrowserWebContentColorScheme
import dev.sk2andy.materialbrowser.browser.integration.BrowserUriPolicy
import dev.sk2andy.materialbrowser.browser.permissions.SitePermission
import dev.sk2andy.materialbrowser.browser.permissions.PermissionOrigin
import dev.sk2andy.materialbrowser.browser.permissions.SitePermissionDecision
import dev.sk2andy.materialbrowser.browser.gecko.webpush.GeckoWebPushCoordinator
import dev.sk2andy.materialbrowser.data.UserScriptValueStore
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.AppLogEvent
import dev.sk2andy.materialbrowser.data.AppLogging
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineFailureKind
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.Autofill
import org.mozilla.geckoview.CandyGeckoViewSafeAreaBridge
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.ScreenLength
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.PanZoomController
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebResponse
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

internal class GeckoViewRuntimeHandle private constructor(
    private val context: Context,
    private val runtime: GeckoRuntime,
    override val extensions: GeckoExtensionRuntime,
    override val toppings: GeckoToppingHostRuntime,
    private val privacyHost: GeckoViewPrivacyHostRuntime,
    private val downloadTransfers: GeckoDownloadTransferManager,
) : GeckoRuntimeHandle {
    private val siteData = GeckoSiteDataRuntime(runtime.webExtensionController)
    private val cookieBehavior = GeckoCookieBehaviorCoordinator(
        runtime.settings.contentBlocking,
    )
    private val trackingPermissions = GeckoTrackingPermissionCoordinator(
        runtime.storageController,
    )

    override fun createSession(
        profileId: String,
        isolationEnabled: Boolean,
        isPrivate: Boolean,
        privacyPolicy: GeckoPrivacyPolicy,
        privacyEventSink: GeckoPrivacyEventSink,
    ): GeckoBrowserSession {
        require(GeckoProfileRules.isValidProfileId(profileId)) { "Invalid Gecko profile ID" }
        return GeckoViewBrowserSession(
            context = context,
            runtime = runtime,
            extensionController = runtime.webExtensionController,
            extensionRuntime = extensions,
            profileId = profileId,
            isolationEnabled = isolationEnabled,
            isPrivate = isPrivate,
            toppingHost = toppings,
            privacyHost = privacyHost,
            downloadTransfers = downloadTransfers,
            cookieBehavior = cookieBehavior,
            trackingPermissions = trackingPermissions,
            siteData = siteData,
            initialPrivacyPolicy = privacyPolicy,
            privacyEventSink = privacyEventSink,
        )
    }

    override fun adoptExtensionSession(
        session: GeckoSession,
        profileId: String,
        isolationEnabled: Boolean,
        isPrivate: Boolean,
        privacyPolicy: GeckoPrivacyPolicy,
        privacyEventSink: GeckoPrivacyEventSink,
    ): GeckoBrowserSession? {
        if (session.isOpen) return null
        if (session.settings.contextId !=
            GeckoProfileStorageRules.contextId(profileId, isolationEnabled, isPrivate)
        ) return null
        if (session.settings.usePrivateMode != isPrivate) return null
        return GeckoViewBrowserSession(
            context = context,
            runtime = runtime,
            extensionController = runtime.webExtensionController,
            extensionRuntime = extensions,
            profileId = profileId,
            isolationEnabled = isolationEnabled,
            isPrivate = isPrivate,
            toppingHost = toppings,
            privacyHost = privacyHost,
            downloadTransfers = downloadTransfers,
            cookieBehavior = cookieBehavior,
            trackingPermissions = trackingPermissions,
            siteData = siteData,
            initialPrivacyPolicy = privacyPolicy,
            privacyEventSink = privacyEventSink,
            session = session,
            openSession = false,
        )
    }

    override fun clearBrowsingData(
        data: GeckoBrowsingData,
        onComplete: (Boolean) -> Unit,
    ) {
        val flags = when (data) {
            GeckoBrowsingData.AllCaches -> StorageController.ClearFlags.ALL_CACHES
            GeckoBrowsingData.Cookies -> StorageController.ClearFlags.COOKIES
            GeckoBrowsingData.All -> StorageController.ClearFlags.ALL
        }
        runtime.storageController.clearData(flags)
            .withHandler(Handler(Looper.getMainLooper()))
            .accept(
                { onComplete(true) },
                { onComplete(false) },
            )
    }

    override fun requestProfileDataDeletion(profileId: String): Boolean {
        if (profileId.isBlank()) return false
        return runCatching {
            runtime.storageController.clearDataForSessionContext(profileId)
        }.isSuccess
    }

    @UiThread
    override fun setBlockThirdPartyCookies(blocked: Boolean) {
        cookieBehavior.setGloballyBlocked(blocked)
    }

    @UiThread
    override fun setWebRtcProtectionMode(mode: WebRtcProtectionMode, onReady: () -> Unit) {
        privacyHost.setWebRtcProtectionMode(mode, onReady)
    }

    @UiThread
    override fun setDnsOverHttpsSettings(settings: DnsOverHttpsSettings) {
        runtime.settings.applyDnsOverHttpsSettings(settings)
    }

    @UiThread
    override fun setHttpsOnlyMode(mode: HttpsOnlyMode) {
        runtime.settings.applyHttpsOnlyMode(mode)
    }

    @UiThread
    override fun setWebContentFontSizeFactor(factor: Float) {
        runtime.settings.automaticFontSizeAdjustment = false
        runtime.settings.fontSizeFactor = factor
    }

    @UiThread
    override fun setWebContentColorScheme(colorScheme: BrowserWebContentColorScheme) {
        runtime.settings.preferredColorScheme = when (colorScheme) {
            BrowserWebContentColorScheme.System -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
            BrowserWebContentColorScheme.Light -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
            BrowserWebContentColorScheme.Dark -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
        }
    }

    @UiThread
    override fun onConfigurationChanged(configuration: Configuration) {
        runtime.configurationChanged(configuration)
    }

    @UiThread
    override fun bindWebAuthnActivityDelegate(delegate: GeckoRuntime.ActivityDelegate) {
        runtime.activityDelegate = delegate
    }

    @UiThread
    override fun unbindWebAuthnActivityDelegate(delegate: GeckoRuntime.ActivityDelegate) {
        if (runtime.activityDelegate === delegate) runtime.activityDelegate = null
    }

    @VisibleForTesting
    fun preferredColorSchemeForTesting(): Int = runtime.settings.preferredColorScheme

    @VisibleForTesting
    fun dnsOverHttpsModeForTesting(): Int = runtime.settings.getTrustedRecusiveResolverMode()

    @VisibleForTesting
    fun httpsOnlyModeForTesting(): Int = runtime.settings.allowInsecureConnections

    @VisibleForTesting
    fun dnsOverHttpsEndpointForTesting(): String =
        runtime.settings.trustedRecursiveResolverUri

    @VisibleForTesting
    fun webAuthnActivityDelegateForTesting(): GeckoRuntime.ActivityDelegate? =
        runtime.activityDelegate

    @VisibleForTesting
    fun normalCookieBehaviorForTesting(): Int = runtime.settings.contentBlocking.cookieBehavior

    @VisibleForTesting
    fun ensureBuiltInExtensionFixture(): GeckoResult<WebExtension> =
        runtime.webExtensionController.ensureBuiltIn(
            TEST_EXTENSION_FIXTURE_LOCATION,
            TEST_EXTENSION_FIXTURE_ID,
        )

    companion object {
        private const val TEST_EXTENSION_FIXTURE_ID = "candy-firefox-fixture@sk2andy.dev"
        private const val TEST_EXTENSION_FIXTURE_LOCATION =
            "resource://android/assets/candy_extension_fixture/"

        @UiThread
        fun create(context: Context): GeckoViewRuntimeHandle {
            val appContext = context.applicationContext
            val contentBlocking = ContentBlocking.Settings.Builder()
                .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.NONE)
                .antiTracking(ContentBlocking.AntiTracking.NONE)
                .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
                .cookieBehavior(
                    ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY,
                )
                .cookieBehaviorPrivateMode(
                    ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY,
                )
                .build()
            val sessionStore = BrowserSessionStore(appContext)
            val historyCacheConfigPath = GeckoHistoryCacheConfig.write(
                directory = appContext.noBackupFilesDir,
                settings = sessionStore.loadDeveloperSettings().browserMemorySettings,
            )
            val runtimeSettings = GeckoRuntimeSettingsFactory.create(
                contentBlocking = contentBlocking,
                dnsOverHttpsSettings = sessionStore.loadDnsOverHttpsSettings(),
                httpsOnlyMode = sessionStore.loadHttpsOnlyMode(),
                configFilePath = historyCacheConfigPath,
            )
            val runtime = GeckoRuntime.create(appContext, runtimeSettings)
            GeckoLogging.attach(appContext)
            runtime.webNotificationDelegate = GeckoWebNotificationPresenter(appContext)
            GeckoWebPushCoordinator.attach(appContext, runtime)
            val extensionController = runtime.webExtensionController
            val toppingHost = GeckoViewToppingHostRuntime(
                controller = extensionController,
                valueStore = UserScriptValueStore(appContext),
            )
            val privacyHost = GeckoViewPrivacyHostRuntime(
                controller = extensionController,
                initializationBarrier = toppingHost,
            )
            val downloadTransfers = GeckoDownloadTransferManager(
                context = appContext,
                executor = org.mozilla.geckoview.GeckoWebExecutor(runtime),
            )
            val defaultExtensionInstaller = GeckoViewDefaultExtensionInstaller(
                context = appContext,
                controller = extensionController,
            )
            return GeckoViewRuntimeHandle(
                context = appContext,
                runtime = runtime,
                extensions = GeckoViewExtensionRuntime(
                    runtime = runtime,
                    controller = extensionController,
                    downloadTransfers = downloadTransfers,
                    runAfterInternalHostInitialization = privacyHost::runAfterInitialization,
                    defaultExtensionInstaller = defaultExtensionInstaller,
                    defaultExtensionProvisionerFactory = {
                        GeckoDefaultExtensionProvisioner(
                            extensions = GeckoDefaultExtensionCatalog.load(appContext),
                            stateStore = GeckoDefaultExtensionPreferences(appContext),
                            assetVerifier = GeckoDefaultExtensionAssets(appContext),
                            installer = defaultExtensionInstaller,
                            retiredExtensionIds = GeckoDefaultExtensionCatalog.retiredExtensionIds,
                        )
                    },
                ),
                toppings = toppingHost,
                privacyHost = privacyHost,
                downloadTransfers = downloadTransfers,
            )
        }
    }
}

/**
 * GeckoView 155 exposes cookie behavior only on the shared runtime. Keep that runtime strict unless
 * an active session or queued navigation has a confirmed, host-matched compatibility exception.
 */
private class GeckoCookieBehaviorCoordinator(
    private val settings: ContentBlocking.Settings,
) {
    private data class Claim(
        val active: Boolean,
        val allow: Boolean,
        val privateMode: Boolean,
    )

    private val claims = mutableMapOf<Any, Claim>()
    private var globallyBlocked = true
    private var appliedNormalBehavior = ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
    private var appliedPrivateBehavior = ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY

    fun setGloballyBlocked(blocked: Boolean): Boolean {
        globallyBlocked = blocked
        return reconcile()
    }

    fun update(owner: Any, active: Boolean, allow: Boolean, privateMode: Boolean): Boolean {
        claims[owner] = Claim(active = active, allow = allow, privateMode = privateMode)
        return reconcile()
    }

    fun remove(owner: Any): Boolean {
        claims.remove(owner)
        return reconcile()
    }

    private fun reconcile(): Boolean {
        val desiredNormalBehavior = desiredBehavior(privateMode = false)
        val desiredPrivateBehavior = desiredBehavior(privateMode = true)
        var changed = false
        if (desiredNormalBehavior != appliedNormalBehavior) {
            settings.setCookieBehavior(desiredNormalBehavior)
            appliedNormalBehavior = desiredNormalBehavior
            changed = true
        }
        if (desiredPrivateBehavior != appliedPrivateBehavior) {
            settings.setCookieBehaviorPrivateMode(desiredPrivateBehavior)
            appliedPrivateBehavior = desiredPrivateBehavior
            changed = true
        }
        return changed
    }

    private fun desiredBehavior(privateMode: Boolean): Int =
        if (
            !globallyBlocked || claims.values.any { claim ->
                claim.active && claim.allow && claim.privateMode == privateMode
            }
        ) {
            ContentBlocking.CookieBehavior.ACCEPT_ALL
        } else {
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
        }
}

/**
 * Gecko's tracking permission is scoped to site, session context and private mode, not to a tab.
 * Merge all tab claims so sibling tabs cannot alternately grant and revoke the same permission.
 */
private class GeckoTrackingPermissionCoordinator(
    private val storageController: StorageController,
) {
    private data class Key(
        val uri: String,
        val contextId: String?,
        val privateMode: Boolean,
    )

    private data class Claim(
        val allow: Boolean,
        val reload: () -> Unit,
    )

    private data class Entry(
        var permission: GeckoSession.PermissionDelegate.ContentPermission,
        val claims: MutableMap<Any, Claim> = mutableMapOf(),
        var appliedValue: Int? = null,
    )

    private val ownerKeys = mutableMapOf<Any, Key>()
    private val entries = mutableMapOf<Key, Entry>()
    private val initializationCallbacks = mutableListOf<(Boolean) -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val initializationTimeout = Runnable {
        finishInitialization(succeeded = false)
    }
    private var initializationSucceeded: Boolean? = null

    val isReady: Boolean
        get() = initializationSucceeded == true

    init {
        mainHandler.postDelayed(initializationTimeout, INITIALIZATION_TIMEOUT_MILLIS)
        clearPersistedTrackingPermissions(attempt = 0)
    }

    private fun clearPersistedTrackingPermissions(attempt: Int) {
        storageController.getAllPermissions()
            .withHandler(mainHandler)
            .accept(
                { permissions ->
                    val stalePermissions = permissions.orEmpty().filter { permission ->
                        permission.permission ==
                            GeckoSession.PermissionDelegate.PERMISSION_TRACKING &&
                            permission.value ==
                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                    }
                    if (stalePermissions.isEmpty()) {
                        finishInitialization(succeeded = true)
                    } else if (attempt >= MAX_PERMISSION_CLEANUP_ATTEMPTS) {
                        finishInitialization(succeeded = false)
                    } else {
                        stalePermissions.forEach { permission ->
                            storageController.setPermission(
                                permission,
                                GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY,
                            )
                        }
                        mainHandler.postDelayed(
                            { clearPersistedTrackingPermissions(attempt + 1) },
                            PERMISSION_CLEANUP_RETRY_MILLIS,
                        )
                    }
                },
                { finishInitialization(succeeded = false) },
            )
    }

    fun runAfterInitialization(action: (Boolean) -> Unit) {
        val result = initializationSucceeded
        if (result == null) initializationCallbacks += action else action(result)
    }

    fun update(
        owner: Any,
        permission: GeckoSession.PermissionDelegate.ContentPermission,
        allow: Boolean,
        reloadOwnerOnChange: Boolean,
        reload: () -> Unit,
    ) {
        if (permission.permission != GeckoSession.PermissionDelegate.PERMISSION_TRACKING) return
        val key = Key(
            uri = permissionScopeUri(permission.uri),
            contextId = permission.contextId,
            privateMode = permission.privateMode,
        )
        if (ownerKeys[owner] != key) remove(owner)
        ownerKeys[owner] = key
        val entry = entries.getOrPut(key) { Entry(permission = permission) }
        entry.permission = permission
        entry.claims[owner] = Claim(allow = allow, reload = reload)
        reconcile(key, owner.takeUnless { reloadOwnerOnChange })
    }

    fun updateClaim(
        owner: Any,
        allow: Boolean,
        reloadOwnerOnChange: Boolean,
    ) {
        val key = ownerKeys[owner] ?: return
        val entry = entries[key] ?: return
        val claim = entry.claims[owner] ?: return
        entry.claims[owner] = claim.copy(allow = allow)
        reconcile(key, owner.takeUnless { reloadOwnerOnChange })
    }

    fun remove(owner: Any) {
        val key = ownerKeys.remove(owner) ?: return
        val entry = entries[key] ?: return
        entry.claims.remove(owner)
        reconcile(key, skippedReloadOwner = null)
        if (entry.claims.isEmpty()) entries.remove(key)
    }

    private fun reconcile(key: Key, skippedReloadOwner: Any?) {
        val entry = entries[key] ?: return
        val desiredValue = when {
            entry.claims.any { (_, claim) -> claim.allow } ->
                GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
            entry.appliedValue == GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW ||
                entry.permission.value ==
                GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW ->
                GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
            else -> return
        }
        val currentValue = entry.appliedValue ?: entry.permission.value
        if (currentValue == desiredValue) return
        storageController.setPermission(entry.permission, desiredValue)
        entry.appliedValue = desiredValue
        entry.claims.forEach { (owner, claim) ->
            if (owner !== skippedReloadOwner) claim.reload()
        }
    }

    private fun finishInitialization(succeeded: Boolean) {
        if (initializationSucceeded != null) return
        mainHandler.removeCallbacks(initializationTimeout)
        initializationSucceeded = succeeded
        val callbacks = initializationCallbacks.toList()
        initializationCallbacks.clear()
        callbacks.forEach { action -> action(succeeded) }
    }

    private fun permissionScopeUri(rawUri: String): String {
        val parsed = runCatching { URI(rawUri) }.getOrNull() ?: return rawUri
        val scheme = parsed.scheme?.lowercase() ?: return rawUri
        val host = parsed.host?.lowercase() ?: return rawUri
        return runCatching {
            URI(scheme, null, host, parsed.port, null, null, null).toASCIIString()
        }.getOrDefault(rawUri)
    }

    private companion object {
        const val INITIALIZATION_TIMEOUT_MILLIS = 15_000L
        const val MAX_PERMISSION_CLEANUP_ATTEMPTS = 4
        const val PERMISSION_CLEANUP_RETRY_MILLIS = 50L
    }
}

internal class GeckoViewExtensionRuntime(
    private val runtime: GeckoRuntime,
    private val controller: WebExtensionController,
    private val downloadTransfers: GeckoDownloadTransferManager,
    private val runAfterInternalHostInitialization: ((Boolean) -> Unit) -> Unit = { action ->
        action(true)
    },
    private val defaultExtensionInstaller: GeckoViewDefaultExtensionInstaller,
    defaultExtensionProvisionerFactory: suspend () -> GeckoDefaultExtensionProvisioner,
    private val callbackScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate,
    ),
) : GeckoExtensionRuntime {
    private var chrome: GeckoViewExtensionChrome? = null
    private val defaultExtensionStartup: GeckoDefaultExtensionStartup

    @Volatile
    private var permissionPrompt = GeckoExtensionPermissionPrompt {
        GeckoExtensionPermissionDecision.Denied
    }

    @Volatile
    private var changeListener = GeckoExtensionChangeListener { }

    init {
        controller.setPromptDelegate(PromptDelegate())
        controller.setAddonManagerDelegate(AddonManagerDelegate())
        defaultExtensionStartup = GeckoDefaultExtensionStartup(
            scope = callbackScope,
            runAfterInternalHostInitialization = runAfterInternalHostInitialization,
            provisionerFactory = defaultExtensionProvisionerFactory,
        )
    }

    override fun setPermissionPrompt(prompt: GeckoExtensionPermissionPrompt) {
        permissionPrompt = prompt
    }

    override fun setChangeListener(listener: GeckoExtensionChangeListener) {
        changeListener = listener
    }

    @UiThread
    @SuppressLint("WrongThread") // GeckoResult is explicitly rebound to the main Handler below.
    override fun setChromeHost(host: GeckoExtensionChromeHost?) {
        chrome?.close()
        chrome = host?.let {
            GeckoViewExtensionChrome(runtime, controller, it, downloadTransfers)
        }
        if (host == null) return
        controller.list().withHandler(Handler(Looper.getMainLooper())).accept(
            { installed -> chrome?.reconcile(installed.orEmpty()) },
            { chrome?.reconcile(emptyList()) },
        )
    }

    @UiThread
    override fun attachChromeSession(
        session: GeckoSession,
        identity: GeckoExtensionSessionIdentity,
    ) {
        chrome?.attachSession(session, identity)
    }

    @UiThread
    override fun detachChromeSession(session: GeckoSession) {
        chrome?.detachSession(session)
    }

    @UiThread
    override fun onSelectedChromeSessionChanged() {
        chrome?.onSelectedSessionChanged()
    }

    @UiThread
    override fun clickChromeAction(key: GeckoExtensionActionKey): Boolean =
        chrome?.click(key) == true

    @UiThread
    override fun dismissChromePopup() {
        chrome?.dismissPopup()
    }

    override suspend fun listInstalled(): List<GeckoExtension> {
        defaultExtensionStartup.await()
        defaultExtensionStartup.retryFailedIfDue()
        val installed = controller.list().await()
        chrome?.reconcile(installed)
        return installed
            .filterNot { extension ->
                !GeckoExtensionRules.isVisibleToUserManager(extension.id)
            }
            .map { it.toCandyExtension() }
    }

    override suspend fun installSignedXpi(
        uri: String,
        installationMethod: String,
    ): GeckoExtension {
        defaultExtensionStartup.await()
        require(installationMethod == WebExtensionController.INSTALLATION_METHOD_MANAGER) {
            "Signed user extensions must use the add-on manager installation method"
        }
        val installed = try {
            controller.install(
                uri,
                WebExtensionController.INSTALLATION_METHOD_MANAGER,
            ).await()
        } catch (error: WebExtension.InstallException) {
            throw error.toCandyInstallException()
        }
        if (!defaultExtensionStartup.markUserInstallSucceeded(installed.id)) {
            controller.uninstall(installed).awaitCompletion()
            error("Default extension installation state could not be persisted")
        }
        return installed.toCandyExtension()
    }

    override suspend fun enable(extensionId: String): GeckoExtension {
        val extension = requireInstalled(extensionId)
        return controller.enable(
            extension,
            WebExtensionController.EnableSource.USER,
        ).await().toCandyExtension()
    }

    override suspend fun disable(extensionId: String): GeckoExtension {
        val extension = requireInstalled(extensionId)
        return controller.disable(
            extension,
            WebExtensionController.EnableSource.USER,
        ).await().toCandyExtension()
    }

    override suspend fun update(extensionId: String): GeckoExtension {
        val installed = requireInstalled(extensionId)
        return try {
            (controller.update(installed).awaitNullable() ?: installed).toCandyExtension()
        } catch (error: WebExtension.InstallException) {
            throw error.toCandyInstallException()
        }
    }

    override suspend fun setAllowedInPrivateBrowsing(
        extensionId: String,
        allowed: Boolean,
    ): GeckoExtension = controller.setAllowedInPrivateBrowsing(
        requireInstalled(extensionId),
        allowed,
    ).await().toCandyExtension()

    override suspend fun uninstall(extensionId: String) {
        val installed = requireInstalled(extensionId)
        check(defaultExtensionStartup.markRemovalRequested(extensionId)) {
            "Default extension removal state could not be persisted"
        }
        controller.uninstall(installed).awaitCompletion()
    }

    private suspend fun requireInstalled(extensionId: String): WebExtension {
        defaultExtensionStartup.await()
        return requireNotNull(controller.list().await().firstOrNull { extension ->
            GeckoExtensionRules.isVisibleToUserManager(extensionId) &&
            extension.id == extensionId
        }) { "Gecko extension is not installed: $extensionId" }
    }

    private fun <T> promptResult(
        extension: WebExtension,
        kind: GeckoExtensionPermissionRequestKind,
        permissions: Array<String>,
        origins: Array<String>,
        dataCollectionPermissions: Array<String>,
        automaticResponse: suspend () -> T? = { null },
        mapper: (GeckoExtensionPermissionDecision) -> T,
    ): GeckoResult<T> {
        val result = GeckoResult<T>()
        callbackScope.launch {
            val decision = try {
                automaticResponse()?.let { response ->
                    result.complete(response)
                    return@launch
                }
                permissionPrompt.decide(
                    GeckoExtensionPermissionRequest(
                        kind = kind,
                        extensionId = extension.id,
                        extensionName = extension.metaData.name,
                        permissions = permissions.toList(),
                        origins = origins.toList(),
                        dataCollectionPermissions = dataCollectionPermissions.toList(),
                    ),
                )
            } catch (error: CancellationException) {
                GeckoExtensionPermissionDecision.Denied
            } catch (_: Throwable) {
                GeckoExtensionPermissionDecision.Denied
            }
            result.complete(mapper(decision))
        }
        return result
    }

    @SuppressLint("WrongThread") // GeckoResult is explicitly rebound to the main Handler below.
    private fun notifyChanged() {
        controller.list().withHandler(Handler(Looper.getMainLooper())).accept(
            { installed ->
                chrome?.reconcile(installed.orEmpty())
                callbackScope.launch { changeListener.onChanged() }
            },
            { callbackScope.launch { changeListener.onChanged() } },
        )
    }

    private inner class PromptDelegate : WebExtensionController.PromptDelegate {
        override fun onInstallPromptRequest(
            extension: WebExtension,
            permissions: Array<String>,
            origins: Array<String>,
            dataCollectionPermissions: Array<String>,
        ): GeckoResult<WebExtension.PermissionPromptResponse> {
            return promptResult(
                extension = extension,
                kind = GeckoExtensionPermissionRequestKind.Install,
                permissions = permissions,
                origins = origins,
                dataCollectionPermissions = dataCollectionPermissions,
                automaticResponse = {
                    defaultExtensionInstaller.automaticPermissionDecision(extension)?.let { decision ->
                        WebExtension.PermissionPromptResponse(
                            decision.grantPermissions,
                            decision.allowInPrivateBrowsing,
                            false,
                        )
                    }
                },
            ) { decision ->
                WebExtension.PermissionPromptResponse(
                    decision.grantPermissions,
                    decision.allowInPrivateBrowsing,
                    GeckoExtensionRules.grantsTechnicalAndInteractionData(
                        dataCollectionPermissions.toList(),
                        decision,
                    ),
                )
            }
        }

        override fun onUpdatePrompt(
            extension: WebExtension,
            newPermissions: Array<String>,
            newOrigins: Array<String>,
            newDataCollectionPermissions: Array<String>,
        ): GeckoResult<AllowOrDeny> = promptResult(
            extension = extension,
            kind = GeckoExtensionPermissionRequestKind.Update,
            permissions = newPermissions,
            origins = newOrigins,
            dataCollectionPermissions = newDataCollectionPermissions,
            mapper = GeckoExtensionPermissionDecision::toAllowOrDeny,
        )

        override fun onOptionalPrompt(
            extension: WebExtension,
            permissions: Array<String>,
            origins: Array<String>,
            dataCollectionPermissions: Array<String>,
        ): GeckoResult<AllowOrDeny> = promptResult(
            extension = extension,
            kind = GeckoExtensionPermissionRequestKind.Optional,
            permissions = permissions,
            origins = origins,
            dataCollectionPermissions = dataCollectionPermissions,
            mapper = GeckoExtensionPermissionDecision::toAllowOrDeny,
        )
    }

    private inner class AddonManagerDelegate : WebExtensionController.AddonManagerDelegate {
        override fun onInstalled(extension: WebExtension) = notifyChanged()

        override fun onReady(extension: WebExtension) {
            // Gecko resolves the installed options page only after add-on startup.
            if (GeckoExtensionRules.isVisibleToUserManager(extension.id) &&
                !extension.metaData.optionsPageUrl.isNullOrBlank()
            ) {
                callbackScope.launch { changeListener.onChanged() }
            }
        }

        override fun onUninstalled(extension: WebExtension) = notifyChanged()

        override fun onEnabled(extension: WebExtension) = notifyChanged()

        override fun onDisabled(extension: WebExtension) = notifyChanged()

        override fun onOptionalPermissionsChanged(extension: WebExtension) = notifyChanged()
    }
}

private class GeckoViewBrowserSession(
    private val context: Context,
    private val runtime: GeckoRuntime,
    private val extensionController: WebExtensionController,
    private val extensionRuntime: GeckoExtensionRuntime,
    override val profileId: String,
    private val isolationEnabled: Boolean,
    override val isPrivate: Boolean,
    private val toppingHost: GeckoToppingHostRuntime,
    private val privacyHost: GeckoViewPrivacyHostRuntime,
    private val downloadTransfers: GeckoDownloadTransferManager,
    private val cookieBehavior: GeckoCookieBehaviorCoordinator,
    private val trackingPermissions: GeckoTrackingPermissionCoordinator,
    private val siteData: GeckoSiteDataRuntime,
    initialPrivacyPolicy: GeckoPrivacyPolicy,
    privacyEventSink: GeckoPrivacyEventSink,
    private val session: GeckoSession = GeckoSession(
        GeckoSessionSettings.Builder()
            .contextId(GeckoProfileStorageRules.contextId(profileId, isolationEnabled, isPrivate))
            .usePrivateMode(isPrivate)
            .build(),
    ),
    openSession: Boolean = true,
) : GeckoBrowserSession {
    private data class CookieNavigationAttempt(
        val generation: Long,
        val url: String,
    )

    private data class AutoplayPermissionKey(
        val uri: String,
        val contextId: String?,
        val privateMode: Boolean,
        val permission: Int,
    )

    private val storageController = runtime.storageController
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mozillaAccountWebChannel: GeckoMozillaAccountWebChannel? = null

    override fun bindMozillaAccountWebChannel(
        handler: (String) -> String?,
        onReady: (Boolean) -> Unit,
    ): AutoCloseable? {
        if (closed || isPrivate) return null
        mozillaAccountWebChannel?.close()
        return GeckoMozillaAccountWebChannel(session, handler).also {
            mozillaAccountWebChannel = it
            it.install(extensionController, onReady)
        }
    }

    override val supportsSiteDataDeletion: Boolean get() = !closed

    override fun clearSiteData(url: String, onComplete: (Boolean) -> Unit) {
        val target = BrowserUriPolicy.normalizeHttpUrl(url)
        if (closed || target == null || target != BrowserUriPolicy.normalizeHttpUrl(state.url.orEmpty())) {
            onComplete(false)
            return
        }
        val generation = navigationGeneration
        stop()
        siteData.clear(
            url = target,
            contextId = session.settings.contextId,
            isPrivate = isPrivate,
            isCurrent = {
                !closed && navigationGeneration == generation &&
                    BrowserUriPolicy.normalizeHttpUrl(state.url.orEmpty()) == target
            },
            onComplete = onComplete,
        )
    }

    private val mediaRestorationReadback = GeckoMediaRestorationReadback(mainHandler)
    private val cookieBehaviorOwner = Any()
    private val trackingPermissionOwner = Any()

    @Volatile
    private var state = GeckoBrowserSessionState()

    @Volatile
    private var listener: GeckoBrowserSessionStateListener? = null

    @Volatile
    private var historyState: GeckoBrowserHistoryState? = null

    @Volatile
    private var historyStateListener: GeckoBrowserHistoryStateListener? = null

    @Volatile
    private var contentTargetListener: BrowserContentTargetListener? = null

    @Volatile
    private var navigationRequestListener: GeckoNavigationRequestListener? = null

    @Volatile
    private var newSessionListener: GeckoNewSessionListener? = null

    @Volatile
    private var closeRequestListener: GeckoCloseRequestListener? = null

    @Volatile
    private var downloadResponseListener: GeckoDownloadResponseListener? = null

    @Volatile
    private var filePromptListener: GeckoFilePromptListener? = null

    @Volatile
    private var androidPermissionRequestListener: GeckoAndroidPermissionRequestListener? = null

    @Volatile
    private var contentPermissionRequestListener: GeckoContentPermissionRequestListener? = null

    @Volatile
    private var mediaPermissionRequestListener: GeckoMediaPermissionRequestListener? = null

    @Volatile
    private var authPromptListener: GeckoAuthPromptListener? = null

    @Volatile
    private var webPromptListener: GeckoWebPromptListener? = null

    @Volatile
    private var nativeMediaState = GeckoMediaSessionState()

    @Volatile
    private var mediaState = GeckoMediaSessionState()

    private var inlineVideoState = GeckoInlineVideoState(
        isActive = false,
        isPlaying = false,
        isPresented = false,
        width = 0,
        height = 0,
        documentNonce = null,
        elementNonce = null,
    )

    @Volatile
    private var mediaStateListener: GeckoMediaSessionStateListener? = null

    @Volatile
    private var inlineVideoOpenRequestListener: GeckoInlineVideoOpenRequestListener? = null

    @Volatile
    private var inlineVideoGestureHapticListener: GeckoInlineVideoGestureHapticListener? = null

    @Volatile
    private var fullscreenStateListener: GeckoFullscreenStateListener? = null

    @Volatile
    private var scrollListener: BrowserEngineScrollListener? = null

    private var boundView: CandyGeckoView? = null
    private var offscreenSurface: GeckoOffscreenSurface? = null
    private var retainedViewInsetLayout: GeckoViewInsetLayout? = null
    private var backdropBlurRegion: BrowserBackdropBlurRegion? = null
    private val contentPresentationGate = GeckoContentPresentationGate()
    private var activeMediaSession: MediaSession? = null
    private var deactivatedMediaSession: MediaSession? = null
    private var videoAutoplayBlocked = false
    private var audioMuted = false
    private var httpPasswordManagerSelectionEnabled = false
    private var autoplayPolicyRevision = 0
    private var autoplayLocationUrl: String? = null
    private val autoplayPermissions =
        mutableMapOf<Int, GeckoSession.PermissionDelegate.ContentPermission>()
    private val appliedAutoplayValues = mutableMapOf<AutoplayPermissionKey, Int>()
    private var closed = false
    private var loggingPrivacyReady = !isPrivate
    private var active = false
    private var inPictureInPicture = false
    private var pictureInPicturePlaybackExpected = false
    private var extensionIdentity: GeckoExtensionSessionIdentity? = null
    private var credentialPromptHost: CredentialPromptHost? = null
    private var credentialNavigationGeneration = 0L
    private val credentialPromptBridge = GeckoCredentialPromptBridge(
        currentLoginSelectionIdentity = ::currentCredentialLoginSelectionIdentity,
        currentSecureIdentity = ::currentCredentialPromptIdentity,
        currentHost = { credentialPromptHost },
    )
    // Private sessions wait as well: the bundled host must first confirm that Gecko has revoked
    // private-browsing access, including recovery from an older installation that allowed it.
    private var toppingHostWaitRegistered = false
    private var trackingPermissionWaitRegistered = false
    private var pendingInitialUrl: String? = null
    private var retriedInitialPrivacyBinding = false
    private var stoppedInitialUrl: String? = null
    private var replaceBootstrapHistoryOnNextLoad = openSession
    private var latestPageIsBootstrap = false
    private var pendingFailedPageRetryUrl: String? = null
    private var latestSessionState: GeckoSession.SessionState? = null
    private var pendingRestoredSessionState: GeckoSession.SessionState? = null
    private var pendingRestoredHttpsOnlyUrl: String? = null
    private var pendingRestoredHistoryState: GeckoBrowserHistoryState? = null
    private var restoredHistoryPending = false
    private var restoredHistoryTimeout: Runnable? = null
    // Gecko's cookie mode is runtime-wide, so the matching host claim must exist before Gecko
    // starts a queued main-frame load or native restore, even while the Activity is inactive.
    private var navigationTargetUrl: String? = null
    private var navigationGeneration = 0L
    private val sessionPriority = GeckoSessionPriorityController(
        containsFormData = ::containsFormData,
        navigationGeneration = { navigationGeneration },
        setHighPriority = { high ->
            session.setPriorityHint(
                if (high) GeckoSession.PRIORITY_HIGH else GeckoSession.PRIORITY_DEFAULT,
            )
        },
        scheduleExpiry = { expire ->
            val runnable = Runnable { expire() }
            mainHandler.postDelayed(runnable, GeckoSessionPriorityController.FORM_PRIORITY_LIFETIME_MILLIS)
            val cancel: () -> Unit = { mainHandler.removeCallbacks(runnable) }
            cancel
        },
    )
    private val pendingNavigationAttempts = ArrayDeque<CookieNavigationAttempt>()
    private val startedNavigationAttempts = ArrayDeque<CookieNavigationAttempt>()
    private var privacyPolicy = initialPrivacyPolicy
    private var currentPageUrl: String? = null
    private var documentPresentedListener: ((String?) -> Unit)? = null
    private var httpsOnlyRetryUrl: String? = null
    private var httpsOnlyBackGeneration: Long? = null
    private var trackingPermission: GeckoSession.PermissionDelegate.ContentPermission? = null
    private var notificationPermissionDecisionProvider: ((String) -> SitePermissionDecision)? = null
    private val notificationPermissionRevisions = mutableMapOf<String, Int>()
    private var privacyBound = false
    private var privacyFailureDescription: String? = null
    private val privacyBinding: GeckoPrivacyBinding
    private var contentKind: BrowserEngineContentKind? = null
    private var toppingBinding: GeckoToppingSessionBinding = GeckoToppingSessionBinding.None
    init {
        session.settings.setSuspendMediaWhenInactive(false)
        if (BuildConfig.ENABLE_PERFORMANCE_DIAGNOSTICS) {
            GeckoPerformanceDiagnostics.registerSession(session, isPrivate)
            GeckoDomDiagnostics.registerSession(session, isPrivate)
        }
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onFirstComposite(session: GeckoSession) {
                BrowserPerformanceTrace.event(BrowserPerformanceTrace.Phase.GeckoFirstComposite)
                contentPresentationGate.onFirstComposite()
                if (contentPresentationGate.isContentPresented) {
                    documentPresentedListener?.invoke(currentPageUrl)
                    boundView?.onContentPresented()
                }
            }

            override fun onFirstContentfulPaint(session: GeckoSession) {
                BrowserPerformanceTrace.event(
                    BrowserPerformanceTrace.Phase.GeckoFirstContentfulPaint,
                )
                contentPresentationGate.onFirstContentfulPaint()
                if (contentPresentationGate.isContentPresented) {
                    documentPresentedListener?.invoke(currentPageUrl)
                    boundView?.onContentPresented()
                }
            }

            override fun onPaintStatusReset(session: GeckoSession) {
                BrowserPerformanceTrace.event(BrowserPerformanceTrace.Phase.GeckoPaintReset)
                contentPresentationGate.onPaintStatusReset()
                boundView?.onPaintStatusReset()
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                fullscreenStateListener?.onStateChanged(fullScreen)
            }

            override fun onTitleChange(session: GeckoSession, title: String?) =
                updateState { current -> current.copy(title = title) }

            override fun onCloseRequest(session: GeckoSession) {
                closeRequestListener?.onCloseRequest()
            }

            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement,
            ) {
                val target = BrowserContentTargetRules.resolve(
                    kind = element.type.toBrowserContentTargetKind(),
                    linkUrl = element.linkUri,
                    sourceUrl = element.srcUri,
                ) ?: return
                val view = boundView ?: return
                if (
                    !active ||
                    !view.hasWindowFocus() ||
                    view.hasCancelledTouchStream() ||
                    inPictureInPicture ||
                    pictureInPicturePlaybackExpected
                ) return
                contentTargetListener?.onLongPress(target)
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val contentDisposition = response.headers.entries.firstOrNull { (name, _) ->
                    name.equals("content-disposition", ignoreCase = true)
                }?.value
                val contentType = response.headers.entries.firstOrNull { (name, _) ->
                    name.equals("content-type", ignoreCase = true)
                }?.value
                val contentLength = response.headers.entries.firstOrNull { (name, _) ->
                    name.equals("content-length", ignoreCase = true)
                }?.value?.toLongOrNull()
                val listener = downloadResponseListener
                if (listener == null) {
                    runCatching { response.body?.close() }
                    return
                }
                listener.onDownloadResponse(
                    GeckoExternalDownloadResponse(
                        metadata = BrowserEngineDownloadResponse(
                            url = response.uri,
                            contentDisposition = contentDisposition,
                            mimeType = contentType,
                            contentLength = contentLength,
                        ),
                        startTransfer = { transferListener ->
                            // Preview closes on start; its accepted transfer must outlive that session.
                            val ownerKey = if (contentKind == BrowserEngineContentKind.ExternalPreview) Any() else session
                            downloadTransfers.startResponse(
                                owner = GeckoDownloadOwner(profileId, isPrivate, ownerKey),
                                response = response,
                                referrer = currentPageUrl,
                                listener = transferListener,
                            )
                        },
                        discard = { runCatching { response.body?.close() } },
                    ),
                )
            }

            override fun onCrash(session: GeckoSession) {
                if (!isPrivate) AppLogging.record(AppLogEvent.GeckoRendererCrashed)
                onContentProcessTerminated()
            }

            override fun onKill(session: GeckoSession) {
                if (!isPrivate) AppLogging.record(AppLogEvent.GeckoRendererKilled)
                onContentProcessTerminated()
            }
        }
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError,
            ): GeckoResult<String>? {
                if (privacyHost.isBootstrapNavigation(session, uri)) return null
                if (!isPrivate && !closed && contentKind == BrowserEngineContentKind.RegularTab) {
                    GeckoNavigationFailureRules.appLogEvent(error.code)?.let { event ->
                        AppLogging.record(event)
                    }
                }
                invalidateDomProbe()
                httpsOnlyRetryUrl = if (error.code == WebRequestError.ERROR_HTTPS_ONLY) {
                    BrowserUriPolicy.normalizeHttpUrl(uri)?.let { url ->
                        "http:" + url.substringAfter(':')
                    }
                } else {
                    null
                }
                uri?.let(::finishFailedNavigation)
                updateState { current ->
                    current.copy(
                        url = httpsOnlyRetryUrl ?: current.url,
                        failureDescription = GECKO_NAVIGATION_FAILURE,
                        failureKind = GeckoNavigationFailureRules.kindForErrorCode(error.code),
                        isLoading = false,
                        progress = 100,
                        lastNavigationSucceeded = false,
                    )
                }
                if (error.code == WebRequestError.ERROR_HTTPS_ONLY && uri != null) {
                    return GeckoResult.fromValue(
                        GeckoHttpsOnlyErrorPage.uri(
                            url = uri,
                            strings = GeckoHttpsOnlyErrorPageResources.strings(context.resources),
                        ),
                    )
                }
                return null
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                if (
                    privacyHost.isTrustedBootstrapNavigation(
                        session = session,
                        url = request.uri,
                        isDirectNavigation = request.isDirectNavigation,
                        hasUserGesture = request.hasUserGesture,
                        isRedirect = request.isRedirect,
                    )
                ) return GeckoResult.allow()
                if (CandyPrivacyHostContract.isBootstrapDocumentUrl(request.uri)) {
                    return GeckoResult.deny()
                }
                val pendingResult = GeckoResult<AllowOrDeny>()
                var responseCompleted = false
                val nativePopupResponse = if (
                    request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW
                ) {
                    BrowserEngineBooleanResponse { allowed ->
                        if (!responseCompleted) {
                            responseCompleted = true
                            pendingResult.complete(
                                if (allowed && !closed) AllowOrDeny.ALLOW else AllowOrDeny.DENY,
                            )
                        }
                    }
                } else {
                    null
                }
                val decision = navigationRequestListener?.onNavigationRequest(
                    GeckoMainFrameNavigationRequest(
                        url = request.uri,
                        isRedirect = request.isRedirect,
                        hasUserGesture = request.hasUserGesture,
                        isDirectNavigation = request.isDirectNavigation,
                        target = when (request.target) {
                            GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW ->
                                BrowserEngineNavigationTarget.New
                            GeckoSession.NavigationDelegate.TARGET_WINDOW_NONE ->
                                BrowserEngineNavigationTarget.None
                            else -> BrowserEngineNavigationTarget.Current
                        },
                        nativePopupResponse = nativePopupResponse,
                        triggerUri = request.triggerUri,
                    ),
                ) ?: GeckoNavigationRequestDecision.Allow
                return when (decision) {
                    GeckoNavigationRequestDecision.Allow -> {
                        if (request.target != GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW) {
                            ensureNavigation(request.uri)
                        }
                        GeckoResult.allow()
                    }
                    GeckoNavigationRequestDecision.Deny -> {
                        if (request.target != GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW) {
                            finishNavigation(request.uri)
                        }
                        GeckoResult.deny()
                    }
                    GeckoNavigationRequestDecision.Pending -> pendingResult
                }
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String,
            ): GeckoResult<GeckoSession> {
                val child = GeckoSession(GeckoSessionSettings.Builder(session.settings).build())
                val accepted = newSessionListener?.onNewSession(
                    GeckoNewSessionRequest(uri, GeckoPreparedSession(child)),
                ) == true
                if (!accepted || !child.settings.usePrivateMode) {
                    return GeckoResult.fromValue(child.takeIf { accepted })
                }
                val result = GeckoResult<GeckoSession>()
                val loggingBarrierOwner = Any()
                GeckoLogging.beforePrivateSession(loggingBarrierOwner) { stopped ->
                    result.complete(child.takeIf { stopped && GeckoLogging.hasPrivateSessionOwner(child) })
                    GeckoLogging.setPrivateBrowsingActive(false, loggingBarrierOwner)
                }
                return result
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                if (privacyHost.isBootstrapNavigation(session, url)) return
                invalidateDomProbe()
                currentPageUrl = url
                if (!isPrivate) {
                    PermissionOrigin.normalize(url)?.let { origin ->
                        notificationPermissionDecisionProvider?.invoke(origin)?.let { decision ->
                            val revision = nextNotificationPermissionRevision(origin)
                            reconcileNotificationPermission(
                                origin,
                                decision,
                                perms,
                                revision,
                                onChanged = { session.reload() },
                            )
                        }
                    }
                }
                val cookieBehaviorChanged = reconcileCookieBehavior()
                if (autoplayLocationUrl != url) {
                    autoplayLocationUrl = url
                    appliedAutoplayValues.clear()
                }
                autoplayPermissions.clear()
                var autoplayPermissionChanged = false
                perms.filter { permission -> isAutoplayPermission(permission) }
                    .forEach { permission ->
                        autoplayPermissions[permission.permission] = permission
                        autoplayPermissionChanged =
                            reconcileAutoplayPermission(permission) || autoplayPermissionChanged
                    }
                perms.firstOrNull { permission ->
                    permission.permission == GeckoSession.PermissionDelegate.PERMISSION_TRACKING
                }?.let { permission ->
                    trackingPermission = permission
                    trackingPermissions.update(
                        owner = trackingPermissionOwner,
                        permission = permission,
                        allow = privacyPolicy.allowsThirdPartyCookiesForSite(permission),
                        reloadOwnerOnChange = !cookieBehaviorChanged,
                        reload = ::reloadCurrentPage,
                    )
                }
                updateState { current ->
                    // Preserve the HTTP request for tab restore; Gecko commits its failed upgrade as HTTPS.
                    current.copy(
                        url = if (current.failureKind == BrowserEngineFailureKind.HttpsOnly) {
                            httpsOnlyRetryUrl ?: url
                        } else {
                            url
                        },
                    )
                }
                if (state.failureKind == BrowserEngineFailureKind.HttpsOnly) {
                    session.flushSessionState()
                }
                if (autoplayPermissionChanged) {
                    beginAutoplayPermissionSync(url)
                } else if (cookieBehaviorChanged) {
                    reloadCurrentPage()
                }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) =
                updateState { current ->
                    current.copy(canGoBack = navigationCapability(-1, canGoBack))
                }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) =
                updateState { current ->
                    current.copy(canGoForward = navigationCapability(1, canGoForward))
                }
        }
        session.historyDelegate = object : GeckoSession.HistoryDelegate {
            override fun onHistoryStateChange(
                session: GeckoSession,
                historyList: GeckoSession.HistoryDelegate.HistoryList,
            ) {
                (historyList as? GeckoSession.SessionState)?.let { nativeState ->
                    latestSessionState = GeckoSession.SessionState(nativeState)
                }
                val updated = historyList.toBrowserHistoryState()
                historyState = updated
                updateState { current ->
                    current.copy(
                        canGoBack = historyIndexAtOffset(-1) != null,
                        canGoForward = historyIndexAtOffset(1) != null,
                    )
                }
                if (updated.matches(pendingRestoredHistoryState)) {
                    finishRestoredHistoryWait()
                }
                historyStateListener?.onHistoryStateChanged(updated)
                loadPendingUrlIfReady()
            }
        }
        session.scrollDelegate = object : GeckoSession.ScrollDelegate {
            override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
                BrowserPerformanceTrace.section(BrowserPerformanceTrace.Phase.GeckoScroll) {
                    scrollListener?.onScrollChanged(BrowserEngineScrollEvent(scrollYPx = scrollY))
                }
            }
        }
        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback,
            ) {
                val requested = BrowserEnginePermissionRules.runtimePermissions(permissions)
                val requestListener = androidPermissionRequestListener
                if (requested == null || requestListener == null) {
                    callback.reject()
                    return
                }
                requestListener.onAndroidPermissionRequest(
                    BrowserEngineAndroidPermissionRequest(
                        permissions = requested,
                        response = BrowserEngineBooleanResponse { allowed ->
                            if (closed) return@BrowserEngineBooleanResponse
                            if (allowed) callback.grant() else callback.reject()
                        },
                    ),
                )
            }

            @ExperimentalGeckoViewApi
            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission,
            ): GeckoResult<Int>? {
                if (
                    isPrivate &&
                    perm.permission == GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION
                ) {
                    return GeckoResult.fromValue(
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY,
                    )
                }
                val permission = when (perm.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ->
                        GeckoAutoplayPermission.Audible
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE ->
                        GeckoAutoplayPermission.Inaudible
                    else -> GeckoAutoplayPermission.Other
                }
                val value = when (GeckoAutoplayRules.resolve(permission, videoAutoplayBlocked)) {
                    GeckoAutoplayDecision.Allow ->
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                    GeckoAutoplayDecision.Deny ->
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                    GeckoAutoplayDecision.Defer -> {
                        val sitePermission = when (perm.permission) {
                            GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION ->
                                SitePermission.Location
                            GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION ->
                                SitePermission.Notifications
                            GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS ->
                                SitePermission.ProtectedMedia
                            else -> return null
                        }
                        val requestListener = contentPermissionRequestListener
                            ?: return GeckoResult.fromValue(
                                GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY,
                            )
                        val result = GeckoResult<Int>()
                        requestListener.onContentPermissionRequest(
                            BrowserEngineContentPermissionRequest(
                                origin = perm.uri,
                                permission = sitePermission,
                                response = BrowserEngineBooleanResponse { allowed ->
                                    result.complete(
                                        if (!closed && allowed) {
                                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                        } else {
                                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                                        },
                                    )
                                },
                                onPromptShown = perm::notifyShown,
                            ),
                        )
                        return result
                    }
                }
                autoplayPermissions[perm.permission] = perm
                appliedAutoplayValues[perm.autoplayKey()] = value
                return GeckoResult.fromValue(value)
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback,
            ) {
                val videoSources = video.orEmpty()
                val audioSources = audio.orEmpty()
                val requested = BrowserEnginePermissionRules.requestedMediaPermissions(
                    hasCamera = videoSources.any { source ->
                        source.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA
                    },
                    hasMicrophone = audioSources.any { source ->
                        source.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE ||
                            source.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_AUDIOCAPTURE
                    },
                    hasUnsupportedVideoSource = videoSources.any { source ->
                        source.source != GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA
                    },
                    hasUnsupportedAudioSource = audioSources.any { source ->
                        source.source != GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE &&
                            source.source != GeckoSession.PermissionDelegate.MediaSource.SOURCE_AUDIOCAPTURE
                    },
                )
                val requestListener = mediaPermissionRequestListener
                if (requested == null || requestListener == null) {
                    callback.reject()
                    return
                }
                requestListener.onMediaPermissionRequest(
                    BrowserEngineMediaPermissionRequest(
                        origin = uri,
                        permissions = requested,
                        response = BrowserEnginePermissionSetResponse { allowed ->
                            if (closed) return@BrowserEnginePermissionSetResponse
                            val selectedVideo = videoSources.firstOrNull { source ->
                                SitePermission.Camera in allowed &&
                                    source.source ==
                                    GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA
                            }
                            val selectedAudio = audioSources.firstOrNull { source ->
                                SitePermission.Microphone in allowed &&
                                    (source.source ==
                                        GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE ||
                                        source.source ==
                                        GeckoSession.PermissionDelegate.MediaSource.SOURCE_AUDIOCAPTURE)
                            }
                            if (
                                (SitePermission.Camera !in requested || selectedVideo != null) &&
                                (SitePermission.Microphone !in requested || selectedAudio != null) &&
                                allowed.isNotEmpty()
                            ) {
                                callback.grant(selectedVideo, selectedAudio)
                            } else {
                                callback.reject()
                            }
                        },
                    ),
                )
            }
        }
        session.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                if (handleHttpsOnlyWarningAction(prompt.message)) {
                    return GeckoResult.fromValue(prompt.dismiss())
                }
                return dispatchWebPrompt(
                    request = BrowserEngineWebPromptRequest(
                        kind = BrowserWebPromptKind.Alert,
                        title = prompt.title,
                        message = prompt.message,
                        defaultValue = null,
                        response = webActionPromptResponse(
                            confirm = prompt::dismiss,
                            dismiss = prompt::dismiss,
                        ),
                    ),
                    fallback = prompt::dismiss,
                )
            }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt,
            ) = dispatchWebPrompt(
                request = BrowserEngineWebPromptRequest(
                    kind = BrowserWebPromptKind.Confirm,
                    title = prompt.title,
                    message = prompt.message,
                    defaultValue = null,
                    response = webActionPromptResponse(
                        confirm = {
                            prompt.confirm(
                                GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE,
                            )
                        },
                        dismiss = {
                            prompt.confirm(
                                GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE,
                            )
                        },
                    ),
                ),
                fallback = prompt::dismiss,
            )

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt,
            ) = dispatchWebPrompt(
                request = BrowserEngineWebPromptRequest(
                    kind = BrowserWebPromptKind.Text,
                    title = prompt.title,
                    message = prompt.message,
                    defaultValue = prompt.defaultValue,
                    response = webPromptResponse(
                        confirm = { value -> prompt.confirm(value.orEmpty()) },
                        dismiss = prompt::dismiss,
                    ),
                ),
                fallback = prompt::dismiss,
            )

            override fun onBeforeUnloadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt,
            ) = dispatchWebPrompt(
                request = BrowserEngineWebPromptRequest(
                    kind = BrowserWebPromptKind.BeforeUnload,
                    title = null,
                    message = null,
                    defaultValue = null,
                    response = webActionPromptResponse(
                        confirm = { prompt.confirm(AllowOrDeny.ALLOW) },
                        dismiss = { prompt.confirm(AllowOrDeny.DENY) },
                    ),
                ),
                fallback = prompt::dismiss,
            )

            override fun onRepostConfirmPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt,
            ) = dispatchWebPrompt(
                request = BrowserEngineWebPromptRequest(
                    kind = BrowserWebPromptKind.Repost,
                    title = null,
                    message = null,
                    defaultValue = null,
                    response = webActionPromptResponse(
                        confirm = { prompt.confirm(AllowOrDeny.ALLOW) },
                        dismiss = { prompt.confirm(AllowOrDeny.DENY) },
                    ),
                ),
                fallback = prompt::dismiss,
            )

            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val requestListener = filePromptListener
                    ?: return GeckoResult.fromValue(prompt.dismiss())
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                requestListener.onFilePrompt(
                    BrowserEngineFilePromptRequest(
                        mimeTypes = prompt.mimeTypes.orEmpty().toList(),
                        allowMultiple = prompt.type ==
                            GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE,
                        capture = when (prompt.capture) {
                            GeckoSession.PromptDelegate.FilePrompt.Capture.ANY ->
                                BrowserEngineFileCapture.Any
                            GeckoSession.PromptDelegate.FilePrompt.Capture.USER ->
                                BrowserEngineFileCapture.User
                            GeckoSession.PromptDelegate.FilePrompt.Capture.ENVIRONMENT ->
                                BrowserEngineFileCapture.Environment
                            else -> BrowserEngineFileCapture.None
                        },
                        response = BrowserEngineFilePromptResponse { values ->
                            val uris = values.orEmpty().map(android.net.Uri::parse).toTypedArray()
                            val context = boundView?.context?.applicationContext
                            result.complete(
                                if (!closed && context != null && uris.isNotEmpty()) {
                                    prompt.confirm(context, uris)
                                } else {
                                    prompt.dismiss()
                                },
                            )
                        },
                    ),
                )
                return result
            }

            override fun onFolderUploadPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FolderUploadPrompt,
            ) = dispatchWebPrompt(
                BrowserEngineWebPromptRequest(
                    kind = BrowserWebPromptKind.FolderUpload,
                    title = prompt.title,
                    message = prompt.directoryName,
                    defaultValue = null,
                    response = webActionPromptResponse(
                        confirm = { prompt.confirm(AllowOrDeny.ALLOW) },
                        dismiss = { prompt.confirm(AllowOrDeny.DENY) },
                    ),
                ),
                fallback = { prompt.confirm(AllowOrDeny.DENY) },
            )

            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val choices = prompt.choices.orEmpty()
                return dispatchWebPrompt(
                    BrowserEngineWebPromptRequest(
                        kind = BrowserWebPromptKind.Choice,
                        title = prompt.title,
                        message = prompt.message,
                        defaultValue = null,
                        choices = choices.map { choice ->
                            BrowserWebPromptChoice(
                                id = choice.id,
                                label = choice.label,
                                selected = choice.selected,
                                disabled = choice.disabled,
                                separator = choice.separator,
                            )
                        },
                        allowMultiple = prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE,
                        response = webPromptResponse(
                            confirm = { value ->
                                val selected = value.orEmpty().split(CHOICE_VALUE_SEPARATOR)
                                    .filter(String::isNotEmpty)
                                    .mapNotNull { id -> choices.firstOrNull { it.id == id } }
                                    .toTypedArray()
                                if (prompt.type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE) {
                                    prompt.confirm(selected)
                                } else {
                                    selected.firstOrNull()?.let(prompt::confirm) ?: prompt.dismiss()
                                }
                            },
                            dismiss = prompt::dismiss,
                        ),
                    ),
                    fallback = prompt::dismiss,
                )
            }

            override fun onColorPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ColorPrompt,
            ) = dispatchWebPrompt(BrowserEngineWebPromptRequest(
                kind = BrowserWebPromptKind.Color, title = prompt.title, message = null,
                defaultValue = prompt.defaultValue, response = webPromptResponse(
                    confirm = { value -> prompt.confirm(value ?: prompt.defaultValue ?: "") }, dismiss = prompt::dismiss,
                ),
            ), prompt::dismiss)

            override fun onDateTimePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.DateTimePrompt,
            ) = dispatchWebPrompt(BrowserEngineWebPromptRequest(
                kind = BrowserWebPromptKind.DateTime, title = prompt.title, message = null,
                defaultValue = prompt.defaultValue, response = webPromptResponse(
                    confirm = { value -> prompt.confirm(value ?: prompt.defaultValue ?: "") }, dismiss = prompt::dismiss,
                ),
            ), prompt::dismiss)

            override fun onPopupPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.PopupPrompt,
            ) = GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))

            override fun onSharePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.SharePrompt,
            ) = dispatchWebPrompt(BrowserEngineWebPromptRequest(
                kind = BrowserWebPromptKind.Share, title = prompt.title, message = prompt.text,
                defaultValue = null, shareUri = prompt.uri,
                response = webActionPromptResponse(
                    confirm = { prompt.confirm(GeckoSession.PromptDelegate.SharePrompt.Result.SUCCESS) },
                    dismiss = { prompt.confirm(GeckoSession.PromptDelegate.SharePrompt.Result.ABORT) },
                ),
            ), { prompt.confirm(GeckoSession.PromptDelegate.SharePrompt.Result.ABORT) })

            override fun onRequestCertificate(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.CertificateRequest,
            ) = GeckoResult.fromValue(prompt.confirm(null))

            override fun onLoginSave(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.LoginSaveOption>,
            ) = credentialPromptBridge.onLoginSave(request)

            override fun onAddressSave(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<Autocomplete.AddressSaveOption>,
            ) = GeckoResult.fromValue(request.dismiss())

            override fun onCreditCardSave(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<
                    Autocomplete.CreditCardSaveOption,
                    >,
            ) = GeckoResult.fromValue(request.dismiss())

            override fun onLoginSelect(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<
                    Autocomplete.LoginSelectOption,
                    >,
            ) = credentialPromptBridge.onLoginSelect(request)

            override fun onCreditCardSelect(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<
                    Autocomplete.CreditCardSelectOption,
                    >,
            ) = GeckoResult.fromValue(request.dismiss())

            override fun onAddressSelect(
                session: GeckoSession,
                request: GeckoSession.PromptDelegate.AutocompleteRequest<
                    Autocomplete.AddressSelectOption,
                    >,
            ) = GeckoResult.fromValue(request.dismiss())

            override fun onSelectIdentityCredentialProvider(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.ProviderSelectorPrompt,
            ) = credentialPromptBridge.onIdentityProviderSelect(prompt)

            override fun onSelectIdentityCredentialAccount(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.AccountSelectorPrompt,
            ) = credentialPromptBridge.onIdentityAccountSelect(prompt)

            override fun onShowPrivacyPolicyIdentityCredential(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.IdentityCredential.PrivacyPolicyPrompt,
            ) = credentialPromptBridge.onIdentityPrivacyPolicy(prompt)

            override fun onAuthPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AuthPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val requestListener = authPromptListener
                    ?: return GeckoResult.fromValue(prompt.dismiss())
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val flags = prompt.authOptions.flags
                requestListener.onAuthPrompt(
                    BrowserEngineAuthPromptRequest(
                        uri = prompt.authOptions.uri,
                        realm = prompt.message ?: prompt.title,
                        onlyPassword = flags and
                            GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD != 0,
                        isProxy = flags and
                            GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags.PROXY != 0,
                        isCrossOriginSubresource = flags and
                            GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags
                                .CROSS_ORIGIN_SUB_RESOURCE != 0,
                        response = object : BrowserEngineAuthPromptResponse {
                            override fun confirm(username: String, password: String) {
                                result.complete(
                                    if (closed) {
                                        prompt.dismiss()
                                    } else if (flags and
                                        GeckoSession.PromptDelegate.AuthPrompt.AuthOptions.Flags
                                            .ONLY_PASSWORD != 0
                                    ) {
                                        prompt.confirm(password)
                                    } else {
                                        prompt.confirm(username, password)
                                    },
                                )
                            }

                            override fun dismiss() {
                                result.complete(prompt.dismiss())
                            }
                        },
                    ),
                )
                return result
            }
        }
        session.mediaSessionDelegate = object : MediaSession.Delegate {
            override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
                activeMediaSession = mediaSession
                deactivatedMediaSession = null
                mediaSession.muteAudio(audioMuted)
                updateMediaState { GeckoMediaSessionRules.activatedState() }
            }

            override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                if (activeMediaSession !== mediaSession) return
                activeMediaSession = null
                deactivatedMediaSession = mediaSession
                updateMediaState(GeckoMediaSessionRules::deactivatedState)
            }

            override fun onMetadata(
                session: GeckoSession,
                mediaSession: MediaSession,
                meta: MediaSession.Metadata,
            ) {
                if (!ownsMediaSession(mediaSession)) return
                updateMediaState { current ->
                    current.copy(title = meta.title, artist = meta.artist)
                }
            }

            override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
                if (!ownsMediaSession(mediaSession)) return
                activeMediaSession = mediaSession
                deactivatedMediaSession = null
                BrowserPerformanceTrace.event(BrowserPerformanceTrace.Phase.GeckoMediaPlay)
                updateMediaState { current -> current.copy(isActive = true, isPlaying = true) }
            }

            override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
                if (!ownsMediaSession(mediaSession)) return
                BrowserPerformanceTrace.event(BrowserPerformanceTrace.Phase.GeckoMediaPause)
                updateMediaState { current -> current.copy(isPlaying = false) }
            }

            override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
                if (!ownsMediaSession(mediaSession)) return
                activeMediaSession = null
                deactivatedMediaSession = null
                BrowserPerformanceTrace.event(BrowserPerformanceTrace.Phase.GeckoMediaStop)
                updateMediaState { GeckoMediaSessionRules.stoppedState() }
            }

            override fun onPositionState(
                session: GeckoSession,
                mediaSession: MediaSession,
                positionState: MediaSession.PositionState,
            ) {
                if (!ownsMediaSession(mediaSession)) return
                updateMediaState { current ->
                    current.copy(
                        currentPositionMillis = positionState.position.toBoundedMediaMillis() ?: 0,
                        durationMillis = positionState.duration.toBoundedMediaMillis(),
                        playbackRate = positionState.playbackRate
                            .takeIf(Double::isFinite)
                            ?.coerceIn(0.1, 16.0)
                            ?.toFloat()
                            ?: 1f,
                    )
                }
            }

            override fun onFullscreen(
                session: GeckoSession,
                mediaSession: MediaSession,
                enabled: Boolean,
                meta: MediaSession.ElementMetadata?,
            ) {
                if (!ownsMediaSession(mediaSession)) return
                updateMediaState { current ->
                    current.copy(
                        isFullscreen = enabled,
                        sourceUrl = meta?.source.takeIf { enabled },
                        durationMillis = meta?.duration
                            ?.toBoundedMediaMillis()
                            ?.takeIf { enabled }
                            ?: current.durationMillis,
                        videoWidth = meta?.width
                            ?.coerceIn(0, Int.MAX_VALUE.toLong())
                            ?.toInt()
                            ?.takeIf { enabled }
                            ?: 0,
                        videoHeight = meta?.height
                            ?.coerceIn(0, Int.MAX_VALUE.toLong())
                            ?.toInt()
                            ?.takeIf { enabled }
                            ?: 0,
                        audioTrackCount = meta?.audioTrackCount?.coerceAtLeast(0)
                            ?.takeIf { enabled }
                            ?: 0,
                        videoTrackCount = meta?.videoTrackCount?.coerceAtLeast(0)
                            ?.takeIf { enabled }
                            ?: 0,
                    )
                }
            }
        }
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onSessionStateChange(
                session: GeckoSession,
                sessionState: GeckoSession.SessionState,
            ) {
                latestSessionState = GeckoSession.SessionState(sessionState)
            }

            override fun onPageStart(session: GeckoSession, url: String) {
                val isBootstrap = privacyHost.isBootstrapNavigation(session, url)
                latestPageIsBootstrap = isBootstrap
                val returningFromHttpsWarning = httpsOnlyBackGeneration == navigationGeneration
                httpsOnlyBackGeneration = null
                if (returningFromHttpsWarning && GeckoBootstrapRecoveryRules.hasPoisonedAddress(url)) {
                    val generation = navigationGeneration
                    mainHandler.post {
                        if (!closed && navigationGeneration == generation) loadUrl("about:blank")
                    }
                    return
                }
                if (isBootstrap) return
                contentPresentationGate.onNavigationStarted()
                boundView?.onNavigationStarted()
                if (url != "about:blank") replaceBootstrapHistoryOnNextLoad = false
                if (navigationTargetUrl == null) beginNavigation(url)
                markNavigationStarted(url)
                invalidateDomProbe()
                currentPageUrl = url
                httpsOnlyRetryUrl = null
                invalidateCredentialPrompts(recreateHost = true)
                activeMediaSession = null
                deactivatedMediaSession = null
                inlineVideoState = GeckoInlineVideoState(
                    isActive = false,
                    isPlaying = false,
                    isPresented = false,
                    width = 0,
                    height = 0,
                    documentNonce = null,
                    elementNonce = null,
                )
                updateMediaState { GeckoMediaSessionState() }
                updateState { current ->
                    current.copy(
                        url = url,
                        title = null,
                        isLoading = true,
                        progress = 0,
                        lastNavigationSucceeded = null,
                        failureDescription = null,
                        failureKind = null,
                        httpStatusCode = null,
                    )
                }
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) =
                updateState { current -> current.copy(progress = progress.coerceIn(0, 100)) }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                val isBootstrap = latestPageIsBootstrap
                latestPageIsBootstrap = false
                if (isBootstrap) return
                finishStartedNavigation()
                updateState { current ->
                    current.copy(
                        isLoading = false,
                        progress = 100,
                        lastNavigationSucceeded = success,
                    )
                }
                ensureCredentialPromptHost()
            }
        }
        if (isPrivate) {
            GeckoLogging.beforePrivateSession(session) { stopped ->
                mainHandler.post {
                    if (closed) return@post
                    if (!stopped) {
                        failPrivacyGate("Could not pause Gecko diagnostics")
                    } else {
                        if (openSession) session.open(runtime)
                        loggingPrivacyReady = true
                        loadPendingUrlIfReady()
                    }
                }
            }
        } else if (openSession) session.open(runtime)
        session.setActive(false)
        privacyBinding = privacyHost.bind(
            session = session,
            nativeWindow = !openSession,
            policy = initialPrivacyPolicy,
            sink = privacyEventSink,
            onScrollMetrics = { metrics ->
                BrowserPerformanceTrace.section(
                    BrowserPerformanceTrace.Phase.GeckoDocumentMetrics,
                ) {
                    scrollListener?.onScrollChanged(
                        BrowserEngineScrollEvent(
                            scrollYPx = metrics.offsetPx,
                            source = BrowserEngineScrollEventSource.DocumentMetrics,
                        ),
                    )
                }
            },
            onMainFrameResponse = { response ->
                val responseUrl = BrowserUriPolicy.normalizeHttpUrl(response.url)
                val pageUrl = currentPageUrl?.let(BrowserUriPolicy::normalizeHttpUrl)
                if (responseUrl != null && responseUrl == pageUrl) {
                    updateState { current -> current.copy(httpStatusCode = response.statusCode) }
                }
            },
            onInlineVideoState = ::updateInlineVideoState,
            onInlineVideoOpenRequest = { request ->
                inlineVideoOpenRequestListener?.onOpenRequested(request)
            },
            onInlineVideoGestureHaptic = { haptic ->
                inlineVideoGestureHapticListener?.onHapticRequested(haptic)
            },
            onBound = {
                privacyBound = true
                loadPendingUrlIfReady()
            },
            onFailure = { description ->
                if (!retryInitialPrivacyBinding()) failPrivacyGate(description)
            },
            externalVideoPlayerLabel = context.getString(R.string.action_open_external_video_player),
            externalVideoMoreLabel = context.getString(R.string.cd_more_options),
            onExternalVideoPlayer = ::openExternalVideoPlayer,
        )
        if (BuildConfig.ENABLE_PERFORMANCE_DIAGNOSTICS) {
            GeckoDomDiagnostics.bindProbe(session, cancel = privacyBinding::cancelDomProbe) { onResult ->
                val view = boundView
                if (closed || !active || isPrivate || extensionIdentity == null || view == null || state.isLoading || state.crashed) {
                    onResult(null)
                } else {
                    val native = view.domDiagnosticInsets()
                    privacyBinding.probeDom { payload ->
                        val stable = view === boundView && native.toString() == view.domDiagnosticInsets().toString()
                        val result = payload?.takeIf { stable }?.let { raw ->
                            runCatching {
                                JSONObject(raw).put("native", native).toString()
                            }.getOrNull()
                        }
                        onResult(result)
                    }
                }
            }
        }
    }

    private fun invalidateDomProbe() {
        if (privacyBound) privacyBinding.cancelUserInputQuery()
        if (!BuildConfig.ENABLE_PERFORMANCE_DIAGNOSTICS) return
        GeckoDomDiagnostics.navigationChanged(session)
        // Navigation delegates can run during initial host binding; cancel after it exists.
        if (privacyBound) privacyBinding.cancelDomProbe()
    }

    override fun setStateListener(listener: GeckoBrowserSessionStateListener?) {
        this.listener = listener
        listener?.onStateChanged(state)
    }

    override fun setDocumentPresentedListener(listener: ((String?) -> Unit)?) {
        documentPresentedListener = listener
    }

    override fun setHistoryStateListener(listener: GeckoBrowserHistoryStateListener?) {
        historyStateListener = listener
        historyState?.let { state -> listener?.onHistoryStateChanged(state) }
    }

    override fun setContentTargetListener(listener: BrowserContentTargetListener?) {
        contentTargetListener = listener
    }

    @VisibleForTesting
    override fun dispatchContentTargetForTesting(target: WebContentTarget) {
        contentTargetListener?.onLongPress(target)
    }

    override fun setNavigationRequestListener(listener: GeckoNavigationRequestListener?) {
        navigationRequestListener = listener
    }

    override fun setNewSessionListener(listener: GeckoNewSessionListener?) {
        newSessionListener = listener
    }

    override fun setCloseRequestListener(listener: GeckoCloseRequestListener?) {
        closeRequestListener = listener
    }

    override fun setDownloadResponseListener(listener: GeckoDownloadResponseListener?) {
        downloadResponseListener = listener
    }

    override fun hasActiveDownload(): Boolean = downloadTransfers.hasActiveForOwner(session)

    override fun startContextDownload(
        request: GeckoContextDownloadRequest,
        listener: GeckoDownloadTransferListener,
    ): GeckoDownloadCancellation? {
        if (closed) return null
        val webRequest = runCatching {
            WebRequest.Builder(request.url)
                .method("GET")
                .apply { request.referrer?.let(::referrer) }
                .build()
        }.getOrElse {
            listener.onFailed(GeckoDownloadFailure.InvalidRequest)
            return null
        }
        return downloadTransfers.start(
            transfer = GeckoDownloadTransferRequest(
                owner = GeckoDownloadOwner(profileId, isPrivate, session),
                request = webRequest,
                fetchFlags = GeckoWebExecutor.FETCH_FLAGS_NONE,
                suggestedFileName = request.suggestedFileName,
            ),
            listener = listener,
        )
    }

    override fun setFilePromptListener(listener: GeckoFilePromptListener?) {
        filePromptListener = listener
    }

    override fun setAndroidPermissionRequestListener(
        listener: GeckoAndroidPermissionRequestListener?,
    ) {
        androidPermissionRequestListener = listener
    }

    override fun setContentPermissionRequestListener(
        listener: GeckoContentPermissionRequestListener?,
    ) {
        contentPermissionRequestListener = listener
    }

    override fun setNotificationPermission(
        origin: String,
        decision: SitePermissionDecision,
        onComplete: (() -> Unit)?,
    ) {
        if (closed || isPrivate || PermissionOrigin.normalize(origin) != origin) {
            onComplete?.invoke()
            return
        }
        val revision = nextNotificationPermissionRevision(origin)
        storageController.getPermissions(origin, session.settings.contextId, false)
            .withHandler(mainHandler)
            .accept(
                { permissions ->
                    if (closed || notificationPermissionRevisions[origin] != revision) return@accept
                    reconcileNotificationPermission(
                        origin,
                        decision,
                        permissions.orEmpty(),
                        revision,
                        onComplete = onComplete,
                    )
                },
                { },
            )
    }

    private fun nextNotificationPermissionRevision(origin: String): Int =
        ((notificationPermissionRevisions[origin] ?: 0) + 1).also { revision ->
            notificationPermissionRevisions[origin] = revision
        }

    override fun setNotificationPermissionDecisionProvider(
        provider: ((String) -> SitePermissionDecision)?,
    ) {
        notificationPermissionDecisionProvider = provider
    }

    private fun reconcileNotificationPermission(
        origin: String,
        decision: SitePermissionDecision,
        permissions: List<GeckoSession.PermissionDelegate.ContentPermission>,
        revision: Int,
        onComplete: (() -> Unit)? = null,
        onChanged: (() -> Unit)? = null,
    ) {
        val value = when (decision) {
            SitePermissionDecision.Ask ->
                GeckoSession.PermissionDelegate.ContentPermission.VALUE_PROMPT
            SitePermissionDecision.Allow ->
                GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
            SitePermissionDecision.Block ->
                GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
        }
        val notificationPermissions = permissions.filter { permission ->
            permission.permission == GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION &&
                PermissionOrigin.normalize(permission.uri) == origin
        }
        val stalePermissions = notificationPermissions.filter { it.value != value }
        if (stalePermissions.isEmpty()) {
            onComplete?.invoke()
            return
        }
        stalePermissions.forEach { permission -> storageController.setPermission(permission, value) }
        verifyNotificationPermission(origin, value, revision, 0) {
            onComplete?.invoke()
            onChanged?.invoke()
        }
    }

    private fun verifyNotificationPermission(
        origin: String,
        value: Int,
        revision: Int,
        attempt: Int,
        onComplete: () -> Unit,
    ) {
        if (closed || notificationPermissionRevisions[origin] != revision) return
        storageController.getPermissions(origin, session.settings.contextId, false)
            .withHandler(mainHandler)
            .accept(
                { permissions ->
                    if (closed || notificationPermissionRevisions[origin] != revision) return@accept
                    val settled = permissions.orEmpty().filter { permission ->
                        permission.permission ==
                            GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION &&
                            PermissionOrigin.normalize(permission.uri) == origin
                    }.all { it.value == value }
                    when {
                        settled -> onComplete()
                        attempt < 20 -> mainHandler.postDelayed(
                            {
                                verifyNotificationPermission(
                                    origin, value, revision, attempt + 1, onComplete,
                                )
                            },
                            100L,
                        )
                    }
                },
                { },
            )
    }

    override fun setMediaPermissionRequestListener(listener: GeckoMediaPermissionRequestListener?) {
        mediaPermissionRequestListener = listener
    }

    override fun setAuthPromptListener(listener: GeckoAuthPromptListener?) {
        authPromptListener = listener
    }

    override fun setWebPromptListener(listener: GeckoWebPromptListener?) {
        webPromptListener = listener
    }

    private fun dispatchWebPrompt(
        request: BrowserEngineWebPromptRequest,
        fallback: () -> GeckoSession.PromptDelegate.PromptResponse,
    ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
        val response = request.response as GeckoWebPromptResponse
        val requestListener = webPromptListener
            ?: return GeckoResult.fromValue(fallback())
        requestListener.onWebPrompt(request)
        return response.result
    }

    private fun currentCredentialPromptIdentity(): CredentialPromptIdentity? {
        val extension = extensionIdentity ?: return null
        return CredentialPromptRules.identity(
            tabId = extension.tabId,
            profileId = profileId,
            isPrivate = isPrivate,
            isActive = active,
            pageUrl = currentPageUrl,
            sessionGeneration = extension.generation,
            navigationGeneration = credentialNavigationGeneration,
        )
    }

    private fun currentCredentialLoginSelectionIdentity(): CredentialPromptIdentity? {
        val extension = extensionIdentity ?: return null
        return CredentialPromptRules.loginSelectionIdentity(
            tabId = extension.tabId,
            profileId = profileId,
            isPrivate = isPrivate,
            isActive = active,
            pageUrl = currentPageUrl,
            sessionGeneration = extension.generation,
            navigationGeneration = credentialNavigationGeneration,
            allowHttp = httpPasswordManagerSelectionEnabled,
        )
    }

    private fun invalidateCredentialPrompts(recreateHost: Boolean) {
        credentialNavigationGeneration++
        credentialPromptHost?.close()
        credentialPromptHost = if (recreateHost && active && !isPrivate) {
            boundView?.context?.let(AndroidCredentialPromptHost::create)
        } else {
            null
        }
    }

    private fun ensureCredentialPromptHost() {
        if (credentialPromptHost == null && active && !closed && !isPrivate) {
            credentialPromptHost = boundView?.context?.let(AndroidCredentialPromptHost::create)
        }
    }

    private fun webActionPromptResponse(
        confirm: () -> GeckoSession.PromptDelegate.PromptResponse,
        dismiss: () -> GeckoSession.PromptDelegate.PromptResponse,
    ): BrowserEngineWebPromptResponse = GeckoWebPromptResponse(
        isCurrent = { !closed },
        confirmAction = { confirm() },
        dismissAction = dismiss,
    )

    private fun webPromptResponse(
        confirm: (String?) -> GeckoSession.PromptDelegate.PromptResponse,
        dismiss: () -> GeckoSession.PromptDelegate.PromptResponse,
    ): BrowserEngineWebPromptResponse = GeckoWebPromptResponse(
        isCurrent = { !closed },
        confirmAction = confirm,
        dismissAction = dismiss,
    )

    override fun setMediaStateListener(listener: GeckoMediaSessionStateListener?) {
        mediaStateListener = listener
        listener?.onStateChanged(mediaState)
    }

    override fun setInlineVideoOpenRequestListener(
        listener: GeckoInlineVideoOpenRequestListener?,
    ) {
        inlineVideoOpenRequestListener = listener
    }

    override fun setInlineVideoGestureHapticListener(
        listener: GeckoInlineVideoGestureHapticListener?,
    ) {
        inlineVideoGestureHapticListener = listener
    }

    override fun setScrollListener(listener: BrowserEngineScrollListener?) {
        scrollListener = listener
    }

    override fun setVideoAutoplayBlocked(blocked: Boolean) {
        if (videoAutoplayBlocked == blocked) return
        videoAutoplayBlocked = blocked
        autoplayPermissions.values.forEach { permission ->
            reconcileAutoplayPermission(permission)
        }
        // Gecko stores site permission results and the current document caches its decision.
        // Confirm both stored values before reloading: setPermission is asynchronous and has no
        // completion callback in GeckoView 155.
        beginAutoplayPermissionSync(state.url)
    }

    override fun setHttpPasswordManagerSelectionEnabled(enabled: Boolean) {
        if (isPrivate || httpPasswordManagerSelectionEnabled == enabled) return
        httpPasswordManagerSelectionEnabled = enabled
        invalidateCredentialPrompts(recreateHost = true)
    }

    private fun beginAutoplayPermissionSync(url: String?) {
        val currentUrl = url?.let(BrowserUriPolicy::normalizeHttpUrl) ?: return
        val revision = ++autoplayPolicyRevision
        verifyAutoplayPermissions(
            revision = revision,
            blocked = videoAutoplayBlocked,
            currentUrl = currentUrl,
            attempt = 0,
        )
    }

    private fun verifyAutoplayPermissions(
        revision: Int,
        blocked: Boolean,
        currentUrl: String,
        attempt: Int,
    ) {
        val permissionScope = autoplayPermissions.values.firstOrNull()
        if (permissionScope == null) {
            scheduleMissingAutoplayPermissionRetry(
                revision = revision,
                blocked = blocked,
                currentUrl = currentUrl,
                attempt = attempt,
            )
            return
        }
        storageController.getPermissions(
            permissionScope.uri,
            permissionScope.contextId,
            permissionScope.privateMode,
        )
            .withHandler(mainHandler)
            .accept(
                { permissions ->
                    if (!isCurrentAutoplayPolicy(revision, blocked, currentUrl)) return@accept
                    val desiredValue = if (blocked) {
                        GeckoAutoplayDecision.Deny
                    } else {
                        GeckoAutoplayDecision.Allow
                    }
                    val desiredStorageValue = desiredValue.toStorageValue()
                    val autoplayValues = buildMap {
                        permissions.orEmpty()
                            .filter { permission -> isAutoplayPermission(permission) }
                            .forEach { permission ->
                                autoplayPermissions[permission.permission] = permission
                                val permissionKind = permission.toAutoplayPermission()
                                val storedValue = permission.value.toAutoplayDecision()
                                put(permissionKind, storedValue)
                                if (permission.value != desiredStorageValue) {
                                    storageController.setPermission(permission, desiredStorageValue)
                                    appliedAutoplayValues[permission.autoplayKey()] =
                                        desiredStorageValue
                                }
                            }
                    }
                    when (
                        GeckoAutoplayPermissionSyncRules.resolve(
                            storedValues = autoplayValues,
                            desiredValue = desiredValue,
                            attempt = attempt,
                        )
                    ) {
                        GeckoAutoplayPermissionSyncAction.Reload ->
                            scheduleAutoplayPermissionReload(
                                revision = revision,
                                blocked = blocked,
                                currentUrl = currentUrl,
                            )
                        GeckoAutoplayPermissionSyncAction.Retry -> scheduleAutoplayPermissionRetry(
                            revision = revision,
                            blocked = blocked,
                            currentUrl = currentUrl,
                            attempt = attempt + 1,
                        )
                        GeckoAutoplayPermissionSyncAction.KeepCurrentDocument -> Unit
                    }
                },
                {
                    if (!isCurrentAutoplayPolicy(revision, blocked, currentUrl)) return@accept
                    when (
                        GeckoAutoplayPermissionSyncRules.resolve(
                            storedValues = emptyMap(),
                            desiredValue = if (blocked) {
                                GeckoAutoplayDecision.Deny
                            } else {
                                GeckoAutoplayDecision.Allow
                            },
                            attempt = attempt,
                        )
                    ) {
                        GeckoAutoplayPermissionSyncAction.Retry -> scheduleAutoplayPermissionRetry(
                            revision = revision,
                            blocked = blocked,
                            currentUrl = currentUrl,
                            attempt = attempt + 1,
                        )
                        GeckoAutoplayPermissionSyncAction.Reload,
                        GeckoAutoplayPermissionSyncAction.KeepCurrentDocument,
                        -> Unit
                    }
                },
            )
    }

    private fun scheduleMissingAutoplayPermissionRetry(
        revision: Int,
        blocked: Boolean,
        currentUrl: String,
        attempt: Int,
    ) {
        when (
            GeckoAutoplayPermissionSyncRules.resolve(
                storedValues = emptyMap(),
                desiredValue = if (blocked) {
                    GeckoAutoplayDecision.Deny
                } else {
                    GeckoAutoplayDecision.Allow
                },
                attempt = attempt,
            )
        ) {
            GeckoAutoplayPermissionSyncAction.Retry -> scheduleAutoplayPermissionRetry(
                revision = revision,
                blocked = blocked,
                currentUrl = currentUrl,
                attempt = attempt + 1,
            )
            GeckoAutoplayPermissionSyncAction.Reload,
            GeckoAutoplayPermissionSyncAction.KeepCurrentDocument,
            -> Unit
        }
    }

    private fun scheduleAutoplayPermissionRetry(
        revision: Int,
        blocked: Boolean,
        currentUrl: String,
        attempt: Int,
    ) {
        mainHandler.postDelayed(
            {
                if (isCurrentAutoplayPolicy(revision, blocked, currentUrl)) {
                    verifyAutoplayPermissions(
                        revision = revision,
                        blocked = blocked,
                        currentUrl = currentUrl,
                        attempt = attempt,
                    )
                }
            },
            GeckoAutoplayPermissionSyncRules.RETRY_DELAY_MILLIS,
        )
    }

    private fun scheduleAutoplayPermissionReload(
        revision: Int,
        blocked: Boolean,
        currentUrl: String,
    ) {
        // The permission-store read can observe the new values before Gecko's document-side
        // permission observer. Give it one bounded propagation turn before creating a new document.
        mainHandler.postDelayed(
            {
                if (isCurrentAutoplayPolicy(revision, blocked, currentUrl)) reloadCurrentPage()
            },
            GeckoAutoplayPermissionSyncRules.PROPAGATION_DELAY_MILLIS,
        )
    }

    private fun GeckoSession.PermissionDelegate.ContentPermission.toAutoplayPermission() =
        when (permission) {
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ->
                GeckoAutoplayPermission.Audible
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE ->
                GeckoAutoplayPermission.Inaudible
            else -> GeckoAutoplayPermission.Other
        }

    private fun Int.toAutoplayDecision() = when (this) {
        GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW ->
            GeckoAutoplayDecision.Allow
        GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY ->
            GeckoAutoplayDecision.Deny
        else -> GeckoAutoplayDecision.Defer
    }

    private fun GeckoAutoplayDecision.toStorageValue() = when (this) {
        GeckoAutoplayDecision.Allow ->
            GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
        GeckoAutoplayDecision.Deny ->
            GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
        GeckoAutoplayDecision.Defer ->
            GeckoSession.PermissionDelegate.ContentPermission.VALUE_PROMPT
    }

    private fun isCurrentAutoplayPolicy(
        revision: Int,
        blocked: Boolean,
        url: String,
    ): Boolean = !closed &&
        autoplayPolicyRevision == revision &&
        videoAutoplayBlocked == blocked &&
        state.url?.let(BrowserUriPolicy::normalizeHttpUrl) == url

    private fun reconcileAutoplayPermission(
        permission: GeckoSession.PermissionDelegate.ContentPermission,
    ): Boolean {
        if (!isAutoplayPermission(permission)) return false
        val desiredValue = if (videoAutoplayBlocked) {
            GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
        } else {
            GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
        }
        val key = permission.autoplayKey()
        val currentValue = appliedAutoplayValues[key] ?: permission.value
        if (currentValue == desiredValue) return false
        storageController.setPermission(permission, desiredValue)
        appliedAutoplayValues[key] = desiredValue
        return true
    }

    private fun GeckoSession.PermissionDelegate.ContentPermission.autoplayKey() =
        AutoplayPermissionKey(
            uri = uri,
            contextId = contextId,
            privateMode = privateMode,
            permission = permission,
        )

    private fun ownsMediaSession(mediaSession: MediaSession): Boolean =
        activeMediaSession === mediaSession || deactivatedMediaSession === mediaSession

    private fun mediaSessionForCommand(): MediaSession? =
        activeMediaSession?.takeIf(MediaSession::isActive) ?: deactivatedMediaSession

    override fun executeMediaCommand(command: GeckoMediaCommand) {
        val mediaSession = mediaSessionForCommand() ?: return
        when (command) {
            GeckoMediaCommand.Play -> mediaSession.play()
            GeckoMediaCommand.Pause -> mediaSession.pause()
            GeckoMediaCommand.Stop -> mediaSession.stop()
        }
    }

    override fun setAudioMuted(muted: Boolean) {
        audioMuted = muted
        mediaSessionForCommand()?.muteAudio(muted)
    }

    override fun seekMedia(positionMillis: Long) {
        val mediaSession = mediaSessionForCommand() ?: return
        mediaSession.seekTo(positionMillis.coerceAtLeast(0L) / 1_000.0, true)
    }

    @UiThread
    override fun notifyPictureInPictureModeChanged(inPictureInPicture: Boolean) {
        if (closed || this.inPictureInPicture == inPictureInPicture) return
        this.inPictureInPicture = inPictureInPicture
        if (inPictureInPicture) mediaRestorationReadback.cancel()
        session.compositorController.onPipModeChanged(inPictureInPicture)
    }

    @UiThread
    override fun setPictureInPicturePlaybackExpected(expected: Boolean) {
        if (closed) return
        pictureInPicturePlaybackExpected = expected
        if (expected) mediaRestorationReadback.cancel()
        privacyBinding.setPictureInPicturePlaybackExpected(expected)
    }

    @UiThread
    override fun preparePictureInPicturePlayback(
        identity: GeckoInlineVideoIdentity,
        onResult: (GeckoPictureInPicturePreparation?) -> Unit,
    ) {
        if (closed || !pictureInPicturePlaybackExpected) {
            onResult(null)
            return
        }
        privacyBinding.preparePictureInPicturePlayback(
            identity = identity,
            onResult = onResult,
        )
    }

    @UiThread
    override fun restorePictureInPicturePresentation(onResult: (Boolean) -> Unit) {
        if (closed) {
            onResult(false)
            return
        }
        mediaRestorationReadback.cancel()
        pictureInPicturePlaybackExpected = false
        val view = boundView
        val policy = privacyPolicy
        privacyBinding.restorePictureInPicturePresentation restoration@{ restored ->
            if (!restored || view == null) {
                onResult(false)
                return@restoration
            }
            mediaRestorationReadback.start(
                isCurrent = {
                    !closed && boundView === view && view.isAttachedToWindow &&
                        privacyPolicy === policy && !inPictureInPicture &&
                        !pictureInPicturePlaybackExpected
                },
                capture = { complete ->
                    val result = try {
                        view.capturePixels()
                    } catch (_: IllegalStateException) {
                        null
                    }
                    if (result == null) {
                        complete(false)
                    } else {
                        result.withHandler(mainHandler).accept(
                            { bitmap ->
                                val captured = bitmap != null
                                bitmap?.takeUnless(Bitmap::isRecycled)?.recycle()
                                complete(captured)
                            },
                            { complete(false) },
                        )
                    }
                },
                onResult = onResult,
            )
        }
    }

    @UiThread
    override fun setInlineVideoPresentation(
        identity: GeckoInlineVideoIdentity?,
        expected: Boolean,
        onResult: (Boolean) -> Unit,
    ) {
        if (closed) {
            onResult(false)
            return
        }
        privacyBinding.setInlineVideoPresentation(
            identity = identity,
            expected = expected,
            onResult = onResult,
        )
    }

    override fun setFullscreenStateListener(listener: GeckoFullscreenStateListener?) {
        fullscreenStateListener = listener
    }

    override fun exitFullscreen() {
        if (!closed) session.exitFullScreen()
    }

    @UiThread
    override fun setActive(active: Boolean) {
        if (closed) return
        if (!active) boundView?.cancelActiveTouch()
        // GeckoView changes native activity when its Surface is acquired or released. Reassert
        // visibility even when Candy's cached state is unchanged after a view replacement.
        session.setActive(active)
        if (this.active == active) return
        extensionController.setTabActive(session, active)
        this.active = active
        if (BuildConfig.ENABLE_PERFORMANCE_DIAGNOSTICS) {
            GeckoDomDiagnostics.setActive(session, active && extensionIdentity != null)
            if (!active) privacyBinding.cancelDomProbe()
        }
        invalidateCredentialPrompts(recreateHost = active)
        if (active) extensionRuntime.onSelectedChromeSessionChanged()
        // Visibility changes restore the runtime's cookie mode for future requests. The retained
        // document already loaded under its own policy; selecting it must not restart navigation.
        reconcileCookieBehavior()
    }

    @UiThread
    override fun setSelectedPriority(selected: Boolean) {
        if (!closed) sessionPriority.setSelected(selected)
    }

    @UiThread
    override fun trimUiMemory() {
        if (!closed) boundView?.trimUiMemory()
    }

    @UiThread
    override fun containsFormData(onResult: (Boolean?) -> Unit) {
        if (closed) {
            onResult(null)
            return
        }
        session.containsFormData().withHandler(mainHandler).accept(
            { containsData ->
                if (closed) {
                    onResult(null)
                } else if (containsData == false) {
                    // Gecko's saved form data excludes fields such as autocomplete="off".
                    privacyBinding.containsUserInput(onResult)
                } else {
                    onResult(containsData)
                }
            },
            { onResult(null) },
        )
    }

    @UiThread
    override fun containsUserInput(onResult: (Boolean?) -> Unit) {
        if (closed) onResult(null) else privacyBinding.containsUserInput(onResult)
    }

    @UiThread
    override fun bindExtensionTab(tabId: String, generation: Long) {
        check(!closed) { "Cannot bind a closed Gecko session" }
        val identity = GeckoExtensionSessionIdentity(
            tabId = tabId,
            profileId = profileId,
            isPrivate = isPrivate,
            generation = generation,
        )
        extensionIdentity = identity
        if (BuildConfig.ENABLE_PERFORMANCE_DIAGNOSTICS) {
            GeckoDomDiagnostics.navigationChanged(session)
            GeckoDomDiagnostics.setActive(session, active)
        }
        extensionRuntime.attachChromeSession(session, identity)
    }

    @UiThread
    override fun bindToppingSession(tabId: String, contentKind: BrowserEngineContentKind) {
        check(!closed) { "Cannot bind a closed Gecko session" }
        this.contentKind = contentKind
        toppingBinding.close()
        toppingBinding = toppingHost.bindSession(
            session = session,
            tabId = tabId,
            isPrivate = isPrivate,
            contentKind = contentKind,
        )
    }

    @UiThread
    override fun setBackdropBlurRegion(region: BrowserBackdropBlurRegion?) {
        if (backdropBlurRegion == region) return
        backdropBlurRegion = region
        boundView?.setBackdropBlurRegion(region)
    }

    @UiThread
    override fun createOffscreenSurface(widthPx: Int, heightPx: Int): BrowserEngineOffscreenSurface? {
        if (closed || boundView != null || offscreenSurface != null) return null
        return GeckoOffscreenSurface.create(
            session = session,
            widthPx = widthPx,
            heightPx = heightPx,
            onSurfaceCreated = contentPresentationGate::onSurfaceCreated,
            onClosed = {
                contentPresentationGate.onSurfaceDetached()
                offscreenSurface = null
            },
        ).also { offscreenSurface = it }
    }

    @UiThread
    override fun createView(context: Context): View {
        check(!closed) { "Cannot bind a closed Gecko session" }
        check(boundView == null) { "Gecko session already has a bound View" }
        check(offscreenSurface == null) { "Gecko session already has an offscreen surface" }
        return CandyGeckoView(context, retainedViewInsetLayout).also { view ->
            view.setBackdropBlurRegion(backdropBlurRegion)
            view.setAnimationsEnabled(privacyPolicy.animationsEnabled)
            view.configureAutofill(isPrivate)
            AndroidCredentialPromptHost.activityContext(context)?.let { activityContext ->
                view.setActivityContextDelegate { activityContext }
            }
            boundView = view
            view.observePresentation(
                isContentPresented = { boundView === view && contentPresentationGate.isContentPresented },
                onSurfaceCreated = {
                    if (boundView === view) contentPresentationGate.onSurfaceCreated()
                },
                onSurfaceDestroyed = {
                    if (boundView === view) contentPresentationGate.onSurfaceDestroyed()
                },
            )
            view.setSession(session)
            AndroidCredentialPromptHost.activityContext(context)?.let { activity ->
                val selectionDelegate = GeckoWebTextSelectionDelegate(
                    activity = activity,
                    actionsEnabled = { !closed && selectedTextActionListener != null && contentKind == BrowserEngineContentKind.RegularTab },
                    canHighlight = { !isPrivate },
                ) { action, text ->
                    if (!closed) selectedTextActionListener?.invoke(action, text)
                }
                webTextSelectionDelegate = selectionDelegate
                session.selectionActionDelegate = selectionDelegate
            }
            if (active) credentialPromptHost = AndroidCredentialPromptHost.create(context)
        }
    }

    @UiThread
    override fun scrollMetrics(): BrowserEngineScrollMetrics? =
        privacyBinding.documentScrollMetrics()?.deviceMetrics

    @UiThread
    override fun scrollToVerticalOffset(offsetPx: Int) {
        val cssOffset = privacyBinding.documentScrollMetrics()?.cssOffsetForDevicePixels(offsetPx)
            ?: 0.0.takeIf { offsetPx == 0 }
            ?: return
        boundView?.scrollToCssVerticalOffset(cssOffset)
    }

    @UiThread
    override fun scrollToTopSmoothly() {
        boundView?.scrollToCssVerticalOffset(0.0, smooth = true)
    }

    @UiThread
    override fun scrollByVerticalOffset(deltaPx: Int) {
        val documentMetrics = privacyBinding.documentScrollMetrics()
        if (documentMetrics == null) {
            // Preserve the hardware wheel fallback before a document reports its first metrics.
            boundView?.scrollToCssVerticalOffset(deltaPx.coerceAtLeast(0).toDouble())
            return
        }
        val offsetPx = (documentMetrics.deviceMetrics.offsetPx.toLong() + deltaPx)
            .coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        boundView?.scrollToCssVerticalOffset(documentMetrics.cssOffsetForDevicePixels(offsetPx))
    }

    @get:UiThread
    override val contentPresentationGeneration: Long
        get() = contentPresentationGate.presentationGeneration

    @get:UiThread
    override val isContentPresented: Boolean
        get() = !closed && contentPresentationGate.isContentPresented

    @UiThread
    override fun awaitContentPresented(listener: () -> Unit) {
        if (!closed) contentPresentationGate.awaitContentPresented(listener)
    }

    @UiThread
    override fun releaseView(view: View) {
        val geckoView = view as? CandyGeckoView ?: return
        if (geckoView !== boundView) return
        mediaRestorationReadback.cancel()
        invalidateDomProbe()
        // Keep only geometry, never the released Activity host or WindowInsets instance.
        // A retained document must not briefly reflow through a new view's default safe area.
        retainedViewInsetLayout = geckoView.insetLayoutSnapshot()
        // Clear ownership before releaseSession or prompt cancellation can synchronously re-enter
        // Compose and ask the controller to attach this session again.
        boundView = null
        credentialNavigationGeneration++
        val staleCredentialPromptHost = credentialPromptHost
        credentialPromptHost = null
        geckoView.setActivityContextDelegate(null)
        releaseTextSelectionDelegate()
        geckoView.releaseSession()
        contentPresentationGate.onSurfaceDetached()
        staleCredentialPromptHost?.close()
    }

    @UiThread
    override fun capturePreview(
        targetWidthPx: Int,
        visibleViewHeightPx: Int,
        maximumTargetHeightPx: Int,
        onComplete: (Bitmap?) -> Unit,
    ): BrowserEnginePreviewCapture? {
        val view = boundView?.takeIf { bound ->
            !closed &&
                bound.isAttachedToWindow &&
                bound.isShown &&
                bound.width > 0 &&
                bound.height > 0
        } ?: return null
        val viewHeightPx = view.height
        val result = try {
            view.capturePixels()
        } catch (_: IllegalStateException) {
            return null
        }
        var cancelled = false
        result.withHandler(Handler(Looper.getMainLooper())).accept(
            { captured ->
                if (cancelled) {
                    captured?.takeUnless(Bitmap::isRecycled)?.recycle()
                    return@accept
                }
                onComplete(
                    captured?.let { bitmap ->
                        preparePreviewBitmap(
                            captured = bitmap,
                            viewHeightPx = viewHeightPx,
                            visibleViewHeightPx = visibleViewHeightPx,
                            targetWidthPx = targetWidthPx,
                            maximumTargetHeightPx = maximumTargetHeightPx,
                        )
                    },
                )
            },
            {
                if (!cancelled) onComplete(null)
            },
        )
        return BrowserEnginePreviewCapture {
            cancelled = true
            result.cancel()
        }
    }

    override fun findInPage(
        query: String,
        forward: Boolean,
        onComplete: (GeckoFindResult?) -> Unit,
    ) {
        if (closed || query.isEmpty()) {
            if (query.isEmpty()) session.finder.clear()
            onComplete(null)
            return
        }
        val finder = session.finder
        finder.displayFlags = GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL
        val flags = if (forward) {
            GeckoSession.FINDER_FIND_FORWARD
        } else {
            GeckoSession.FINDER_FIND_BACKWARDS
        }
        finder.find(query, flags)
            .withHandler(Handler(Looper.getMainLooper()))
            .accept(
                { result ->
                    onComplete(
                        result?.let { value ->
                            val matchCount = value.total.coerceAtLeast(0)
                            GeckoFindResult(
                                activeMatchOrdinal = (value.current - 1)
                                    .coerceIn(0, (matchCount - 1).coerceAtLeast(0)),
                                matchCount = matchCount,
                                isDoneCounting = value.total >= 0,
                            )
                        },
                    )
                },
                { onComplete(null) },
            )
    }

    override fun clearFindInPage() {
        if (!closed) session.finder.clear()
    }

    @UiThread
    override fun extractPageText(onComplete: (String?) -> Unit) {
        if (closed || isPrivate || !privacyBound || currentPageUrl == null ||
            contentKind != BrowserEngineContentKind.RegularTab
        ) {
            onComplete(null)
            return
        }
        privacyBinding.extractPageText(onComplete)
    }

    @UiThread
    override fun extractPageForReader(onComplete: (String?) -> Unit) {
        if (closed || !privacyBound || currentPageUrl == null) {
            onComplete(null)
            return
        }
        privacyBinding.extractPageForReader(onComplete)
    }

    private var webTextSelectionDelegate: GeckoWebTextSelectionDelegate? = null

    private fun releaseTextSelectionDelegate() {
        val delegate = webTextSelectionDelegate ?: return
        webTextSelectionDelegate = null
        if (session.selectionActionDelegate === delegate) session.selectionActionDelegate = null
        delegate.close()
    }

    private var selectedTextActionListener:
        ((WebTextSelectionAction, String) -> Unit)? = null

    override fun setSelectedTextActionListener(
        listener: ((WebTextSelectionAction, String) -> Unit)?,
    ) {
        selectedTextActionListener = listener
    }

    override fun executeWebTextOperation(payload: String, onComplete: (Boolean) -> Unit) {
        if (closed || payload.length > 2_000_000) {
            onComplete(false)
            return
        }
        val operation = runCatching { JSONObject(payload).optString("operation") }.getOrNull()
        if (operation in setOf("highlights", "scroll-to-annotation") &&
            (session.settings.usePrivateMode || contentKind != BrowserEngineContentKind.RegularTab)) {
            onComplete(false)
        } else privacyBinding.executeWebTextOperation(payload, onComplete)
    }

    override fun setWebAnnotationClickListener(listener: ((String) -> Unit)?) {
        if (!closed) privacyBinding.setWebAnnotationClickListener(listener?.let { next ->
            { id -> if (!closed && !session.settings.usePrivateMode && contentKind == BrowserEngineContentKind.RegularTab) next(id) }
        })
    }

    override fun setFormDraftListener(listener: ((String) -> Unit)?) {
        if (!closed) privacyBinding.setFormDraftListener(listener)
    }

    override fun restoreFormDraft(payload: String, onComplete: (Boolean) -> Unit) {
        if (closed || !privacyBound) onComplete(false)
        else privacyBinding.restoreFormDraft(payload, onComplete)
    }

    override fun probeTextInputOcclusion(
        viewportRect: BrowserViewportRect,
        mode: TextInputOcclusionProbeMode,
        onComplete: (TextInputOcclusionProbeResult) -> Unit,
    ) {
        if (closed) {
            onComplete(TextInputOcclusionProbeResult.NoFocusedTextInput)
            return
        }
        privacyBinding.probeTextInputOcclusion(viewportRect, mode, onComplete)
    }

    override fun printPage(): Boolean {
        if (closed || boundView == null) return false
        session.printPageContent()
        return true
    }

    override fun setDesktopMode(enabled: Boolean) {
        if (closed) return
        session.settings.setUserAgentMode(
            if (enabled) {
                GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            },
        )
        session.settings.setViewportMode(
            if (enabled) {
                GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            },
        )
    }

    override fun sessionStateSnapshot(): String? {
        if (closed || isPrivate) return null
        val snapshot = latestSessionState ?: return null
        if (!GeckoBootstrapHistoryRules.canRestoreHistory(snapshot.toBrowserHistoryState().urls)) {
            return null
        }
        val encoded = snapshot.toString() ?: return null
        val retryUrl = httpsOnlyRetryUrl
            ?.takeIf { state.failureKind == BrowserEngineFailureKind.HttpsOnly }
            ?: return encoded
        // Keep Gecko's opaque history intact and record only Candy's protected retry target.
        return JSONObject(encoded).put(HTTPS_ONLY_RESTORE_URL_KEY, retryUrl).toString()
    }

    override fun restoreSessionState(encodedState: String, expectedUrl: String?): Boolean {
        if (closed || isPrivate || encodedState.length !in 1..GeckoSessionStateSnapshotRules.MAX_ENCODED_STATE_CHARS) {
            return false
        }
        val encoded = runCatching { JSONObject(encodedState) }.getOrNull() ?: return false
        val httpsOnlyUrl = BrowserUriPolicy.normalizeHttpUrl(
            encoded.optString(HTTPS_ONLY_RESTORE_URL_KEY),
        )?.takeIf { it.startsWith("http://") }
        encoded.remove(HTTPS_ONLY_RESTORE_URL_KEY)
        val restored = runCatching { GeckoSession.SessionState.fromString(encoded.toString()) }.getOrNull()
            ?: return false
        val restoredHistory = restored.toBrowserHistoryState()
        if (!GeckoBootstrapHistoryRules.canRestoreHistory(restoredHistory.urls)) {
            return false
        }
        // Tab metadata can be newer than Gecko's asynchronous history snapshot.
        val snapshotUrl = httpsOnlyUrl ?: restoredHistory.currentUrl()
        if (expectedUrl != null && !sameNavigationUrl(snapshotUrl, expectedUrl)) return false
        latestSessionState = GeckoSession.SessionState(restored)
        pendingRestoredSessionState = restored
        pendingRestoredHttpsOnlyUrl = httpsOnlyUrl
        replaceBootstrapHistoryOnNextLoad = false
        pendingRestoredHistoryState = restoredHistory
        pendingRestoredHistoryState?.currentUrl()?.let(::beginNavigation)
        restorePendingStateIfReady()
        return true
    }

    override fun loadUrl(url: String): Boolean {
        if (closed) return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url)
            ?: GeckoInternalPageRules.normalizeUrl(url)
            ?: return false
        return loadValidatedUrl(safeUrl)
    }

    override fun replaceHistoryUrl(url: String): Boolean {
        if (closed) return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return false
        pendingRestoredHttpsOnlyUrl = null
        invalidateCredentialPrompts(recreateHost = false)
        beginNavigation(safeUrl)
        if (
            toppingHost.state != GeckoToppingHostState.Initializing &&
            trackingPermissions.isReady &&
            loggingPrivacyReady &&
            privacyBound
        ) {
            session.load(
                GeckoSession.Loader()
                    .uri(safeUrl)
                    .flags(GeckoSession.LOAD_FLAGS_REPLACE_HISTORY),
            )
            replaceBootstrapHistoryOnNextLoad = false
            return true
        }
        return loadValidatedUrl(safeUrl)
    }

    override fun retryFailedPage(url: String): Boolean {
        if (closed) return false
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return false
        invalidateCredentialPrompts(recreateHost = false)
        retryTimedOutPrivacyBinding()
        privacyFailureDescription?.let { description ->
            failPrivacyGate(description)
            return true
        }
        pendingInitialUrl = null
        pendingRestoredHttpsOnlyUrl = null
        pendingFailedPageRetryUrl = safeUrl
        beginNavigation(safeUrl)
        if (!runPendingFailedPageRetryIfReady()) awaitNavigationReadiness()
        return true
    }

    override fun loadExtensionUrl(url: String): Boolean {
        if (closed) return false
        val parsed = runCatching { URI(url) }.getOrNull() ?: return false
        if (
            parsed.scheme != "moz-extension" ||
            parsed.host.isNullOrBlank() ||
            parsed.rawUserInfo != null ||
            url.length > MAX_EXTENSION_URL_LENGTH ||
            url.any(Char::isISOControl)
        ) return false
        return loadValidatedUrl(parsed.normalize().toASCIIString())
    }

    private fun loadValidatedUrl(safeUrl: String): Boolean {
        pendingRestoredHttpsOnlyUrl = null
        invalidateCredentialPrompts(recreateHost = false)
        pendingFailedPageRetryUrl = null
        retryTimedOutPrivacyBinding()
        privacyFailureDescription?.let { description ->
            failPrivacyGate(description)
            return true
        }
        beginNavigation(safeUrl)
        if (
            toppingHost.state != GeckoToppingHostState.Initializing &&
            trackingPermissions.isReady &&
            loggingPrivacyReady &&
            privacyBound &&
            pendingRestoredSessionState == null &&
            !restoredHistoryPending
        ) {
            loadPageUrl(safeUrl)
            return true
        }
        pendingInitialUrl = safeUrl
        awaitNavigationReadiness()
        return true
    }

    private fun awaitNavigationReadiness() {
        if (!toppingHostWaitRegistered) {
            toppingHostWaitRegistered = true
            toppingHost.runAfterInitialization {
                toppingHostWaitRegistered = false
                loadPendingUrlIfReady()
            }
        }
        if (!trackingPermissionWaitRegistered) {
            trackingPermissionWaitRegistered = true
            trackingPermissions.runAfterInitialization { succeeded ->
                trackingPermissionWaitRegistered = false
                if (succeeded) {
                    loadPendingUrlIfReady()
                } else {
                    failPrivacyGate(TRACKING_PERMISSION_CLEANUP_FAILURE)
                }
            }
        }
    }

    override fun updatePrivacyPolicy(
        policy: GeckoPrivacyPolicy,
        reloadOnCookiePermissionChange: Boolean,
        onReady: () -> Unit,
    ) {
        mediaRestorationReadback.cancel()
        privacyPolicy = policy
        boundView?.setAnimationsEnabled(policy.animationsEnabled)
        val cookieBehaviorChanged = reconcileCookieBehavior()
        trackingPermissions.updateClaim(
            owner = trackingPermissionOwner,
            allow = trackingPermission?.let(policy::allowsThirdPartyCookiesForSite) == true,
            reloadOwnerOnChange = reloadOnCookiePermissionChange && !cookieBehaviorChanged,
        )
        if (cookieBehaviorChanged && reloadOnCookiePermissionChange) reloadCurrentPage()
        if (!retryTimedOutPrivacyBinding(onReady)) privacyBinding.update(policy, onReady)
    }

    override fun goBack() {
        if (!closed && loggingPrivacyReady && privacyBound && state.canGoBack) {
            // Ordinary snapshots can lag native capabilities; override only bootstrap traversal.
            val history = historyState?.takeUnless { current ->
                GeckoBootstrapHistoryRules.canRestoreHistory(current.urls)
            }
            val targetIndex = historyIndexAtOffset(-1)
            if (history != null && targetIndex == null) return
            pendingRestoredHttpsOnlyUrl = null
            invalidateCredentialPrompts(recreateHost = false)
            historyUrlAtOffset(-1)?.let(::beginNavigation)
            if (history != null) {
                session.gotoHistoryIndex(requireNotNull(targetIndex))
            } else {
                session.goBack()
            }
        }
    }

    override fun goForward() {
        if (!closed && loggingPrivacyReady && privacyBound && state.canGoForward) {
            // Ordinary snapshots can lag native capabilities; override only bootstrap traversal.
            val history = historyState?.takeUnless { current ->
                GeckoBootstrapHistoryRules.canRestoreHistory(current.urls)
            }
            val targetIndex = historyIndexAtOffset(1)
            if (history != null && targetIndex == null) return
            pendingRestoredHttpsOnlyUrl = null
            invalidateCredentialPrompts(recreateHost = false)
            historyUrlAtOffset(1)?.let(::beginNavigation)
            if (history != null) {
                session.gotoHistoryIndex(requireNotNull(targetIndex))
            } else {
                session.goForward()
            }
        }
    }

    override fun goToHistoryIndex(index: Int) {
        if (!closed && loggingPrivacyReady && privacyBound && index >= 0) {
            val url = historyState?.urls?.getOrNull(index) ?: return
            if (CandyPrivacyHostContract.isBootstrapDocumentUrl(url)) return
            pendingRestoredHttpsOnlyUrl = null
            invalidateCredentialPrompts(recreateHost = false)
            beginNavigation(url)
            session.gotoHistoryIndex(index)
        }
    }

    override fun historyUrlAtOffset(offset: Int): String? {
        if (closed || !privacyBound) return null
        val current = historyState ?: return null
        val index = historyIndexAtOffset(offset) ?: return null
        return current.urls[index]
    }

    private fun historyIndexAtOffset(offset: Int): Int? {
        val current = historyState ?: return null
        return GeckoBootstrapHistoryRules.historyIndexAtOffset(
            urls = current.urls,
            currentIndex = current.currentIndex,
            offset = offset,
        )
    }

    private fun navigationCapability(offset: Int, nativeCapability: Boolean): Boolean {
        val current = historyState ?: return nativeCapability
        if (GeckoBootstrapHistoryRules.canRestoreHistory(current.urls)) return nativeCapability
        return historyIndexAtOffset(offset) != null
    }

    override fun reload() {
        if (closed) return
        stoppedInitialUrl?.let { url ->
            loadValidatedUrl(url)
            return
        }
        if (privacyFailureDescription != null && currentPageUrl?.let(::retryFailedPage) == true) return
        if (privacyBound) {
            pendingRestoredHttpsOnlyUrl = null
            invalidateCredentialPrompts(recreateHost = false)
            if (state.failureKind == BrowserEngineFailureKind.HttpsOnly && httpsOnlyRetryUrl != null) {
                retryHttpsOnlyNavigation()
            } else {
                reloadCurrentPage()
            }
        }
    }

    override fun stop() {
        if (!closed) {
            stoppedInitialUrl = pendingInitialUrl ?: stoppedInitialUrl
            pendingInitialUrl = null
            pendingFailedPageRetryUrl = null
            pendingRestoredSessionState = null
            pendingRestoredHttpsOnlyUrl = null
            finishRestoredHistoryWait()
            finishNavigation()
            invalidateCredentialPrompts(recreateHost = true)
            // The internal bootstrap must finish binding even when the user's queued load stops.
            if (privacyBound) session.stop()
        }
    }

    @UiThread
    override fun close() {
        if (closed) return
        offscreenSurface?.close()
        closed = true
        sessionPriority.close()
        mediaRestorationReadback.cancel()
        if (BuildConfig.ENABLE_PERFORMANCE_DIAGNOSTICS) GeckoDomDiagnostics.unregisterSession(session)
        if (active) extensionController.setTabActive(session, false)
        downloadTransfers.cancelOwner(session)
        extensionRuntime.detachChromeSession(session)
        extensionIdentity = null
        active = false
        invalidateCredentialPrompts(recreateHost = false)
        selectedTextActionListener = null
        releaseTextSelectionDelegate()
        boundView?.releaseSession()
        boundView = null
        retainedViewInsetLayout = null
        contentPresentationGate.close()
        documentPresentedListener = null
        listener = null
        historyStateListener = null
        contentTargetListener = null
        navigationRequestListener = null
        newSessionListener = null
        closeRequestListener = null
        downloadResponseListener = null
        filePromptListener = null
        androidPermissionRequestListener = null
        contentPermissionRequestListener = null
        mediaPermissionRequestListener = null
        authPromptListener = null
        webPromptListener = null
        mediaStateListener = null
        inlineVideoOpenRequestListener = null
        inlineVideoGestureHapticListener = null
        fullscreenStateListener = null
        scrollListener = null
        notificationPermissionDecisionProvider = null
        activeMediaSession = null
        deactivatedMediaSession = null
        inPictureInPicture = false
        pictureInPicturePlaybackExpected = false
        pendingInitialUrl = null
        stoppedInitialUrl = null
        pendingFailedPageRetryUrl = null
        latestPageIsBootstrap = false
        pendingRestoredSessionState = null
        pendingRestoredHttpsOnlyUrl = null
        finishRestoredHistoryWait()
        navigationTargetUrl = null
        pendingNavigationAttempts.clear()
        startedNavigationAttempts.clear()
        cookieBehavior.remove(cookieBehaviorOwner)
        trackingPermissions.remove(trackingPermissionOwner)
        toppingBinding.close()
        toppingBinding = GeckoToppingSessionBinding.None
        mozillaAccountWebChannel?.close()
        mozillaAccountWebChannel = null
        privacyBinding.close()
        // Native Gecko objects can outlive close; release their Candy ownership here.
        // ContentDelegate also clears Gecko's process-hang handler through the public API.
        session.contentDelegate = null
        session.navigationDelegate = null
        session.historyDelegate = null
        session.scrollDelegate = null
        session.permissionDelegate = null
        session.promptDelegate = null
        session.mediaSessionDelegate = null
        session.progressDelegate = null
        session.close()
        if (isPrivate) GeckoLogging.setPrivateBrowsingActive(false, session)
        if (BuildConfig.ENABLE_PERFORMANCE_DIAGNOSTICS) {
            GeckoPerformanceDiagnostics.unregisterSession(session)
        }
    }

    private fun loadPendingUrlIfReady() {
        if (
            closed ||
            !loggingPrivacyReady ||
            toppingHost.state == GeckoToppingHostState.Initializing ||
            !trackingPermissions.isReady ||
            !privacyBound
        ) return
        if (restorePendingStateIfReady() || restoredHistoryPending) return
        if (runPendingRestoredHttpsOnlyNavigation()) return
        if (runPendingFailedPageRetryIfReady() || pendingFailedPageRetryUrl != null) return
        val pendingUrl = pendingInitialUrl ?: return
        pendingInitialUrl = null
        ensureNavigation(pendingUrl)
        loadPageUrl(pendingUrl)
    }

    private fun loadPageUrl(url: String) {
        val flags = if (replaceBootstrapHistoryOnNextLoad) {
            GeckoSession.LOAD_FLAGS_REPLACE_HISTORY
        } else {
            GeckoSession.LOAD_FLAGS_NONE
        }
        replaceBootstrapHistoryOnNextLoad = false
        session.load(GeckoSession.Loader().uri(url).flags(flags))
    }

    private fun restorePendingStateIfReady(): Boolean {
        if (!loggingPrivacyReady) return false
        if (closed || !privacyBound) return false
        val restored = pendingRestoredSessionState ?: return false
        pendingRestoredSessionState = null
        restoredHistoryPending = true
        scheduleRestoredHistoryTimeout()
        pendingRestoredHistoryState?.currentUrl()?.let(::ensureNavigation)
        session.restoreState(restored)
        return true
    }

    private fun runPendingRestoredHttpsOnlyNavigation(): Boolean {
        val httpUrl = pendingRestoredHttpsOnlyUrl ?: return false
        pendingRestoredHttpsOnlyUrl = null
        val restoredUrl = historyState?.currentUrl()
        val replacesWarning = restoredUrl == httpUrl ||
            restoredUrl == "https:" + httpUrl.substringAfter(':')
        loadHttpsOnlyRetry(httpUrl, replaceHistory = replacesWarning)
        return true
    }

    private fun scheduleRestoredHistoryTimeout() {
        restoredHistoryTimeout?.let(mainHandler::removeCallbacks)
        val timeout = Runnable {
            restoredHistoryTimeout = null
            if (!restoredHistoryPending || closed) return@Runnable
            pendingRestoredHistoryState = null
            restoredHistoryPending = false
            if (pendingInitialUrl != null || pendingFailedPageRetryUrl != null) session.stop()
            loadPendingUrlIfReady()
        }
        restoredHistoryTimeout = timeout
        mainHandler.postDelayed(timeout, RESTORED_HISTORY_TIMEOUT_MILLIS)
    }

    private fun finishRestoredHistoryWait() {
        restoredHistoryTimeout?.let(mainHandler::removeCallbacks)
        restoredHistoryTimeout = null
        pendingRestoredHistoryState = null
        restoredHistoryPending = false
    }

    private fun runPendingFailedPageRetryIfReady(): Boolean {
        if (!loggingPrivacyReady) return false
        if (
            closed ||
            toppingHost.state == GeckoToppingHostState.Initializing ||
            !trackingPermissions.isReady ||
            !privacyBound ||
            restoredHistoryPending ||
            pendingRestoredSessionState != null
        ) return false
        val retryUrl = pendingFailedPageRetryUrl ?: return false
        pendingFailedPageRetryUrl = null
        ensureNavigation(retryUrl)
        val currentIndex = historyState?.currentIndex
        val currentUrl = currentIndex?.let { index -> historyState?.urls?.getOrNull(index) }
        if (BrowserUriPolicy.normalizeHttpUrl(currentUrl) == retryUrl) {
            session.reload()
        } else {
            loadPageUrl(retryUrl)
        }
        return true
    }

    private fun beginNavigation(url: String) {
        stoppedInitialUrl = null
        prepareNavigation(url, forceNewGeneration = true)
    }

    private fun ensureNavigation(url: String) {
        prepareNavigation(url, forceNewGeneration = false)
    }

    private fun prepareNavigation(url: String, forceNewGeneration: Boolean) {
        if (closed) return
        if (forceNewGeneration || !sameNavigationUrl(navigationTargetUrl, url)) {
            navigationGeneration += 1
            navigationTargetUrl = url
            pendingNavigationAttempts.addLast(
                CookieNavigationAttempt(generation = navigationGeneration, url = url),
            )
        }
        reconcileCookieBehavior(url)
    }

    private fun finishNavigation(expectedUrl: String? = null) {
        if (expectedUrl != null && !sameNavigationUrl(navigationTargetUrl, expectedUrl)) return
        navigationTargetUrl = null
        pendingNavigationAttempts.clear()
        startedNavigationAttempts.clear()
        reconcileCookieBehavior()
    }

    private fun markNavigationStarted(url: String) {
        val pendingIndex = pendingNavigationAttempts.indexOfFirst { attempt ->
            sameNavigationUrl(attempt.url, url)
        }
        if (pendingIndex < 0) return
        startedNavigationAttempts.addLast(pendingNavigationAttempts.removeAt(pendingIndex))
    }

    private fun finishStartedNavigation() {
        val finishedAttempt = startedNavigationAttempts.removeFirstOrNull() ?: return
        if (finishedAttempt.generation == navigationGeneration) finishNavigation()
    }

    private fun finishFailedNavigation(url: String) {
        val startedIndex = startedNavigationAttempts.indexOfFirst { attempt ->
            sameNavigationUrl(attempt.url, url)
        }
        val failedAttempt = if (startedIndex >= 0) {
            startedNavigationAttempts.removeAt(startedIndex)
        } else {
            val pendingIndex = pendingNavigationAttempts.indexOfFirst { attempt ->
                sameNavigationUrl(attempt.url, url)
            }
            if (pendingIndex >= 0) pendingNavigationAttempts.removeAt(pendingIndex) else null
        }
        if (failedAttempt?.generation == navigationGeneration) finishNavigation()
    }

    private fun handleHttpsOnlyWarningAction(message: String?): Boolean {
        if (
            state.failureKind != BrowserEngineFailureKind.HttpsOnly ||
            (
                message != GeckoHttpsOnlyErrorPage.BACK_ACTION_MESSAGE &&
                    message != GeckoHttpsOnlyErrorPage.RETRY_ACTION_MESSAGE
                )
        ) return false
        // Error-document navigations bypass onLoadRequest; consume this local prompt instead.
        val generation = navigationGeneration
        mainHandler.post {
            if (
                !closed && navigationGeneration == generation &&
                state.failureKind == BrowserEngineFailureKind.HttpsOnly
            ) {
                if (message == GeckoHttpsOnlyErrorPage.BACK_ACTION_MESSAGE) {
                    if (state.canGoBack) {
                        goBack()
                        httpsOnlyBackGeneration = navigationGeneration
                    } else {
                        loadUrl("about:blank")
                    }
                } else {
                    retryHttpsOnlyNavigation()
                }
            }
        }
        return true
    }

    private fun retryHttpsOnlyNavigation() {
        val httpUrl = httpsOnlyRetryUrl ?: return
        loadHttpsOnlyRetry(httpUrl, replaceHistory = true)
    }

    private fun loadHttpsOnlyRetry(httpUrl: String, replaceHistory: Boolean) {
        if (!loggingPrivacyReady || !privacyBound) return
        val mode = runtime.settings.allowInsecureConnections
        val protectsSession = mode == GeckoRuntimeSettings.HTTPS_ONLY ||
            (mode == GeckoRuntimeSettings.HTTPS_ONLY_PRIVATE && isPrivate)
        // A mode changed while the warning was open must not turn an HTTPS retry into HTTP.
        val retryUrl = if (protectsSession) httpUrl else "https:" + httpUrl.substringAfter(':')
        invalidateCredentialPrompts(recreateHost = false)
        beginNavigation(retryUrl)
        session.load(
            GeckoSession.Loader()
                .uri(retryUrl)
                .flags(
                    GeckoSession.LOAD_FLAGS_BYPASS_CACHE or
                        if (replaceHistory) GeckoSession.LOAD_FLAGS_REPLACE_HISTORY else 0,
                ),
        )
    }

    private fun reloadCurrentPage() {
        currentPageUrl?.let(::beginNavigation)
        session.reload()
    }

    private fun sameNavigationUrl(first: String?, second: String?): Boolean {
        if (first == null || second == null) return first == second
        val normalizedFirst = BrowserUriPolicy.normalizeHttpUrl(first)
        val normalizedSecond = BrowserUriPolicy.normalizeHttpUrl(second)
        return if (normalizedFirst != null && normalizedSecond != null) {
            normalizedFirst == normalizedSecond
        } else {
            first == second
        }
    }

    private fun reconcileCookieBehavior(
        targetUrl: String? = navigationTargetUrl ?: currentPageUrl,
    ): Boolean {
        if (closed) return false
        return cookieBehavior.update(
            owner = cookieBehaviorOwner,
            active = active || navigationTargetUrl != null,
            allow = privacyPolicy.allowsThirdPartyCookiesForPage(targetUrl),
            privateMode = isPrivate,
        )
    }

    private fun GeckoBrowserHistoryState.currentUrl(): String? = urls.getOrNull(currentIndex)

    private fun GeckoSession.HistoryDelegate.HistoryList.toBrowserHistoryState(): GeckoBrowserHistoryState {
        val selectedIndex = currentIndex
        return GeckoBrowserHistoryState(
            urls = map { item -> item.uri.orEmpty() },
            currentIndex = selectedIndex,
            currentTitle = getOrNull(selectedIndex)?.title,
        )
    }

    private fun GeckoBrowserHistoryState.matches(expected: GeckoBrowserHistoryState?): Boolean {
        expected ?: return false
        val currentUrl = urls.getOrNull(currentIndex)
        val expectedUrl = expected.urls.getOrNull(expected.currentIndex)
        val normalizedExpectedUrl = BrowserUriPolicy.normalizeHttpUrl(expectedUrl)
            ?: return currentUrl == expectedUrl
        return BrowserUriPolicy.normalizeHttpUrl(currentUrl) == normalizedExpectedUrl
    }

    private fun updateMediaState(transform: (GeckoMediaSessionState) -> GeckoMediaSessionState) {
        nativeMediaState = transform(nativeMediaState)
        val inline = inlineVideoState
        val updated = nativeMediaState.copy(
            isActive = nativeMediaState.isActive || inline.isActive,
            hasInlineVideo = inline.isActive,
            isInlineVideoPlaying = inline.isPlaying,
            isInlineVideoPresented = inline.isPresented,
            inlineVideoWidth = inline.width,
            inlineVideoHeight = inline.height,
            inlineVideoDocumentNonce = inline.documentNonce,
            inlineVideoElementNonce = inline.elementNonce,
        )
        if (updated == mediaState) return
        mediaState = updated
        mediaStateListener?.onStateChanged(updated)
    }

    private fun openExternalVideoPlayer(identity: GeckoInlineVideoIdentity, source: String) {
        val view = boundView ?: return
        if (closed || !active || isPrivate || !view.isShown || !view.hasWindowFocus() ||
            !inlineVideoState.isPresented ||
            inlineVideoState.documentNonce != identity.documentNonce ||
            inlineVideoState.elementNonce != identity.elementNonce
        ) return
        val activity = AndroidCredentialPromptHost.activityContext(view.context) ?: return
        if (activity.isFinishing || activity.isDestroyed || activity.isInPictureInPictureMode) return
        val media = ExternalVideoPlayerRules.mediaForHandoff(source, currentPageUrl) ?: return
        openInExternalVideoPlayer(activity, media)
    }

    private fun updateInlineVideoState(state: GeckoInlineVideoState) {
        if (inlineVideoState == state) return
        inlineVideoState = state
        updateMediaState { it }
    }

    private fun Double.toBoundedMediaMillis(): Long? = takeIf { value ->
        value.isFinite() && value >= 0
    }?.times(1_000)
        ?.coerceAtMost(MAX_MEDIA_TIME_MILLIS.toDouble())
        ?.toLong()

    private fun retryTimedOutPrivacyBinding(onReady: () -> Unit = {}): Boolean {
        if (privacyFailureDescription == null || !privacyBinding.retryAfterTimeout(privacyPolicy, onReady)) {
            return false
        }
        privacyFailureDescription = null
        // A second timeout can have the same description but belongs to a new attempt.
        updateState { current -> current.copy(failureDescription = null, lastNavigationSucceeded = null) }
        return true
    }

    private fun retryInitialPrivacyBinding(): Boolean {
        if (closed || retriedInitialPrivacyBinding || isPrivate || privacyBound ||
            contentKind != BrowserEngineContentKind.RegularTab || !replaceBootstrapHistoryOnNextLoad ||
            BrowserUriPolicy.normalizeHttpUrl(pendingInitialUrl) == null ||
            (currentPageUrl != null && currentPageUrl != "about:blank")
        ) return false
        // Retry the internal handshake, not the user request: it has not been dispatched.
        // Leave the pending target behind the same acknowledgement and session-binding gates.
        retriedInitialPrivacyBinding = true
        return privacyBinding.retryAfterTimeout(privacyPolicy).also { retried ->
            if (!retried) retriedInitialPrivacyBinding = false
        }
    }

    private fun failPrivacyGate(description: String) {
        if (closed) return
        privacyBound = false
        privacyFailureDescription = description
        // The native snapshot may have been queued before a first document ever loaded.
        // Keep only its validated ordinary web target for a manual reload, never its body/state
        // or a protected HTTPS-only warning's separate retry target.
        val ordinaryRestoreUrl = pendingRestoredHistoryState?.currentUrl()
            ?.takeIf { pendingRestoredHttpsOnlyUrl == null }
            ?.let(BrowserUriPolicy::normalizeHttpUrl)
        stoppedInitialUrl = pendingInitialUrl ?: pendingFailedPageRetryUrl ?: ordinaryRestoreUrl
        pendingInitialUrl = null
        pendingFailedPageRetryUrl = null
        pendingRestoredSessionState = null
        pendingRestoredHttpsOnlyUrl = null
        finishRestoredHistoryWait()
        navigationTargetUrl = null
        pendingNavigationAttempts.clear()
        startedNavigationAttempts.clear()
        cookieBehavior.remove(cookieBehaviorOwner)
        session.stop()
        updateState { current ->
            current.copy(
                isLoading = false,
                progress = 100,
                lastNavigationSucceeded = false,
                failureDescription = description,
            )
        }
    }

    private inline fun updateState(
        transform: (GeckoBrowserSessionState) -> GeckoBrowserSessionState,
    ) {
        state = transform(state)
        listener?.onStateChanged(state)
    }

    private fun onContentProcessTerminated() {
        contentPresentationGate.onNavigationStarted()
        boundView?.onNavigationStarted()
        invalidateDomProbe()
        pendingInitialUrl = null
        stoppedInitialUrl = null
        pendingFailedPageRetryUrl = null
        latestPageIsBootstrap = false
        pendingRestoredSessionState = null
        pendingRestoredHttpsOnlyUrl = null
        finishRestoredHistoryWait()
        navigationTargetUrl = null
        pendingNavigationAttempts.clear()
        startedNavigationAttempts.clear()
        cookieBehavior.remove(cookieBehaviorOwner)
        updateState { current ->
            current.copy(
                isLoading = false,
                lastNavigationSucceeded = false,
                crashed = true,
            )
        }
    }

    private fun preparePreviewBitmap(
        captured: Bitmap,
        viewHeightPx: Int,
        visibleViewHeightPx: Int,
        targetWidthPx: Int,
        maximumTargetHeightPx: Int,
    ): Bitmap? {
        val layout = GeckoPreviewCaptureRules.resolveBitmapLayout(
            viewHeightPx = viewHeightPx,
            visibleViewHeightPx = visibleViewHeightPx,
            capturedWidthPx = captured.width,
            capturedHeightPx = captured.height,
            targetWidthPx = targetWidthPx,
            maximumTargetHeightPx = maximumTargetHeightPx,
        ) ?: run {
            captured.recycle()
            return null
        }
        return try {
            BrowserPreviewBitmapRenderer.render(
                source = captured,
                sourceHeightPx = layout.sourceHeightPx,
                targetWidthPx = layout.targetWidthPx,
                targetHeightPx = layout.targetHeightPx,
            )
        } finally {
            captured.recycle()
        }
    }

    private companion object {
        const val GECKO_NAVIGATION_FAILURE = "Gecko navigation failed"
        const val HTTPS_ONLY_RESTORE_URL_KEY = "candyHttpsOnlyRetryUrl"
        const val CHOICE_VALUE_SEPARATOR = "\u001F"
        const val MAX_EXTENSION_URL_LENGTH = 4_096
        const val MAX_MEDIA_TIME_MILLIS = 604_800_000L
        const val RESTORED_HISTORY_TIMEOUT_MILLIS = 5_000L
        const val TRACKING_PERMISSION_CLEANUP_FAILURE =
            "Gecko tracking permission cleanup failed"

        fun isAutoplayPermission(
            permission: GeckoSession.PermissionDelegate.ContentPermission,
        ): Boolean = permission.permission ==
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ||
            permission.permission ==
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE
    }
}

/**
 * Small GeckoView edge exposing Android's protected scroll metrics to the shared chrome.
 * Gecko still owns all scrolling; Candy only renders and drags the indicator.
 */
internal class CandyGeckoView(
    context: Context,
    initialInsetLayout: GeckoViewInsetLayout? = null,
) : FrameLayout(context), GeckoViewInsetHost {
    private var autofillEnabled = true
    private var animationsEnabled = true
    private var activityContextDelegate: GeckoView.ActivityContextDelegate? = null
    private var insetLayout = initialInsetLayout ?: GeckoViewInsetLayout(
        margins = GeckoViewInsets.Zero,
        rendererSafeAreaOverride = null,
        scrollableTopInsetPx = 0,
    )
    private var windowInsets: WindowInsetsCompat? = null
    private var domDiagnosticGeneration = 0L
    private val engineView = createEngineView()
    private val resumeCover: GeckoResumeCover

    init {
        addEngineView(engineView)
        resumeCover = GeckoResumeCover(
            host = engineView,
            surface = requireNotNull(engineView.findSurfaceView()),
            capture = engineView::captureContentPixels,
        )
    }

    fun observePresentation(
        isContentPresented: () -> Boolean,
        onSurfaceCreated: () -> Unit,
        onSurfaceDestroyed: () -> Unit,
    ) {
        resumeCover.isContentPresented = isContentPresented
        resumeCover.onSurfaceCreated = onSurfaceCreated
        resumeCover.onSurfaceDestroyed = onSurfaceDestroyed
    }

    fun onContentPresented() = resumeCover.onContentPresented()

    fun onPaintStatusReset() = resumeCover.onPaintStatusReset()

    fun onNavigationStarted() {
        engineView.clearNativeLoginAutofill()
        resumeCover.onNavigationStarted()
    }

    fun hasNativeLoginAutofill(): Boolean = autofillEnabled && engineView.hasNativeLoginAutofill()

    fun clearNativeLoginAutofill() = engineView.clearNativeLoginAutofill()

    fun trimUiMemory() = resumeCover.trimMemory()

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (hasWindowFocus) {
            resumeCover.onFocusRestored()
        } else {
            resumeCover.captureBeforeBackground()
        }
        super.onWindowFocusChanged(hasWindowFocus)
    }

    fun configureAutofill(isPrivate: Boolean) {
        importantForAutofill = if (isPrivate) {
            View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        } else {
            View.IMPORTANT_FOR_AUTOFILL_YES
        }
        autofillEnabled = !isPrivate
        if (isPrivate) engineView.clearNativeLoginAutofill()
        configureEngineView(engineView)
    }

    fun setBackdropBlurRegion(region: BrowserBackdropBlurRegion?) {
        engineView.setBackdropBlurRegion(region)
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        animationsEnabled = enabled
    }

    fun setActivityContextDelegate(delegate: GeckoView.ActivityContextDelegate?) {
        activityContextDelegate = delegate
        engineView.setActivityContextDelegate(delegate)
    }

    fun setSession(session: GeckoSession) {
        engineView.clearNativeLoginAutofill()
        engineView.setSession(session)
        engineView.dispatchInsetsAfterSessionAttach()
    }

    fun releaseSession(): GeckoSession? {
        resumeCover.release()
        engineView.clearNativeLoginAutofill()
        engineView.cancelActiveTouch()
        return engineView.releaseSession()
    }

    fun capturePixels(): GeckoResult<Bitmap> = engineView.captureContentPixels()

    fun insetLayoutSnapshot(): GeckoViewInsetLayout = insetLayout

    fun domDiagnosticInsets(): JSONObject = JSONObject().apply {
        put("generation", domDiagnosticGeneration)
        val safeArea = insetLayout.rendererSafeAreaOverride
        put("topPx", safeArea?.top ?: JSONObject.NULL)
        put("bottomPx", safeArea?.bottom ?: JSONObject.NULL)
        put("leftPx", safeArea?.left ?: JSONObject.NULL)
        put("rightPx", safeArea?.right ?: JSONObject.NULL)
        put("marginTopPx", insetLayout.margins.top)
        put("marginBottomPx", insetLayout.margins.bottom)
        put("viewWidthPx", width)
        put("viewHeightPx", height)
        put("density", resources.displayMetrics.density.toDouble())
    }

    fun cancelActiveTouch(): Boolean = engineView.cancelActiveTouch()

    fun hasCancelledTouchStream(): Boolean = engineView.hasCancelledTouchStream()

    fun requestEngineFocus(): Boolean = engineView.requestFocus()

    fun dispatchEngineKeyEvent(event: KeyEvent): Boolean = engineView.dispatchKeyEvent(event)

    fun dispatchEngineGenericMotionEvent(event: MotionEvent): Boolean =
        engineView.dispatchGenericMotionEvent(event)

    fun scrollToCssVerticalOffset(cssOffset: Double, smooth: Boolean = false) {
        engineView.panZoomController.scrollTo(
            ScreenLength.fromPixels(0.0),
            ScreenLength.fromPixels(cssOffset),
            if (smooth) {
                PanZoomController.SCROLL_BEHAVIOR_SMOOTH
            } else {
                PanZoomController.SCROLL_BEHAVIOR_AUTO
            },
        )
    }

    override fun updateInsets(
        layout: GeckoViewInsetLayout,
        windowInsets: WindowInsetsCompat,
    ) {
        if (BuildConfig.ENABLE_PERFORMANCE_DIAGNOSTICS &&
            (insetLayout != layout || this.windowInsets != windowInsets)
        ) domDiagnosticGeneration++
        val animateTopInsetChange = animationsEnabled &&
            WebContentTopInsetTransitionRules.shouldAnimate(
                previousState = insetLayout.topInsetTransitionState,
                nextState = layout.topInsetTransitionState,
            )
        insetLayout = layout
        this.windowInsets = windowInsets
        applyInsets(engineView, animateTopInsetChange)
    }

    override fun updateVerticalClipping(clippingHeightPx: Int) {
        engineView.setVerticalClipping(clippingHeightPx.coerceAtLeast(0))
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        if (BuildConfig.ENABLE_PERFORMANCE_DIAGNOSTICS) domDiagnosticGeneration++
    }

    private fun createEngineView(): CandyGeckoEngineView =
        CandyGeckoEngineView(context).also { view ->
            configureEngineView(view)
        }

    private fun configureEngineView(view: CandyGeckoEngineView) {
        view.importantForAutofill = importantForAutofill
        view.setAutofillEnabled(autofillEnabled)
        view.setActivityContextDelegate(activityContextDelegate)
        view.updateRendererSafeAreaOverride(insetLayout.rendererSafeAreaOverride)
    }

    private fun addEngineView(view: CandyGeckoEngineView) {
        val margins = insetLayout.margins
        addView(
            view,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                setMargins(margins.left, margins.top, margins.right, margins.bottom)
            },
        )
        windowInsets?.let(view::updateWindowInsets)
        view.updateRendererSafeAreaOverride(insetLayout.rendererSafeAreaOverride)
    }

    private fun applyInsets(
        view: CandyGeckoEngineView,
        animateTopInsetChange: Boolean,
    ) {
        BrowserPerformanceTrace.section(BrowserPerformanceTrace.Phase.GeckoInsets) {
            val margins = insetLayout.margins
            (view.layoutParams as? LayoutParams)?.let { layoutParams ->
                val previousTopMargin = layoutParams.topMargin
                if (
                    layoutParams.leftMargin != margins.left ||
                    layoutParams.topMargin != margins.top ||
                    layoutParams.rightMargin != margins.right ||
                    layoutParams.bottomMargin != margins.bottom
                ) {
                    layoutParams.setMargins(margins.left, margins.top, margins.right, margins.bottom)
                    view.layoutParams = layoutParams
                    view.smoothWebContentTopInsetChange(
                        previousTopInsetPx = previousTopMargin,
                        nextTopInsetPx = margins.top,
                        animateChange = animateTopInsetChange,
                    )
                }
            }
            windowInsets?.let(view::updateWindowInsets)
            view.updateRendererSafeAreaOverride(insetLayout.rendererSafeAreaOverride)
        }
    }
}

private class CandyGeckoEngineView(context: Context) : CandyGeckoViewSafeAreaBridge(context) {
    private var nativeLoginAutofillRequested = false

    override fun onProvideAutofillVirtualStructure(structure: ViewStructure, flags: Int) {
        super.onProvideAutofillVirtualStructure(structure, flags)
        val root = session?.autofillSession?.root ?: return
        if (autofillEnabled && containsPassword(root)) nativeLoginAutofillRequested = true
    }

    private fun containsPassword(root: Autofill.Node): Boolean {
        val remaining = ArrayDeque<Autofill.Node>()
        remaining.add(root)
        while (remaining.isNotEmpty()) {
            val node = remaining.removeLast()
            if (node.hint == Autofill.Hint.PASSWORD || node.getAttribute("type") == "password") return true
            remaining.addAll(node.children)
        }
        return false
    }

    // The provider window can move or clear Gecko focus before Activity onStop.
    fun hasNativeLoginAutofill(): Boolean = nativeLoginAutofillRequested && session != null

    fun clearNativeLoginAutofill() {
        nativeLoginAutofillRequested = false
    }

    override fun autofill(values: SparseArray<AutofillValue>) {
        super.autofill(values)
        clearNativeLoginAutofill()
    }

    private var backdropBlurRegion: BrowserBackdropBlurRegion? = null
    private var appliedBackdropSurface: SurfaceView? = null
    private var appliedBackdropRegion: BrowserSurfaceBackdropBlurRegion? = null
    private var hasAppliedBackdropRegion = false
    private var gestureState = GeckoContentGestureState()
    private val pullToRefreshTouchState = GeckoPullToRefreshTouchState()
    private var pullTouchDownX = 0f
    private var pullTouchDownY = 0f
    private val pullTouchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var latestTouchEvent: MotionEvent? = null
    private var rendererSafeAreaOverride: GeckoViewInsets? = null
    private var windowInsets: WindowInsetsCompat? = null

    fun setBackdropBlurRegion(region: BrowserBackdropBlurRegion?) {
        if (backdropBlurRegion == region) return
        backdropBlurRegion = region
        applyBackdropBlurRegion()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        applyBackdropBlurRegion()
    }

    private fun applyBackdropBlurRegion() {
        if (Build.VERSION.SDK_INT < BrowserBackdropBlurRules.NATIVE_SURFACE_BLUR_MIN_SDK) return
        val surfaceView = findSurfaceView() ?: return
        val locationInWindow = IntArray(2)
        surfaceView.getLocationInWindow(locationInWindow)
        val localRegion = backdropBlurRegion?.let { region ->
            BrowserBackdropBlurRules.regionInSurface(
                region = region,
                surfaceLeftInWindowPx = locationInWindow[0],
                surfaceTopInWindowPx = locationInWindow[1],
                surfaceWidthPx = surfaceView.width,
                surfaceHeightPx = surfaceView.height,
            )
        }
        if (
            hasAppliedBackdropRegion &&
            appliedBackdropSurface === surfaceView &&
            appliedBackdropRegion == localRegion
        ) {
            return
        }
        appliedBackdropSurface
            ?.takeIf { previous -> previous !== surfaceView }
            ?.let(GeckoSurfaceBackdropBlurApi37::clear)
        GeckoSurfaceBackdropBlurApi37.apply(surfaceView, localRegion)
        appliedBackdropSurface = surfaceView
        appliedBackdropRegion = localRegion
        hasAppliedBackdropRegion = true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (
            event.actionMasked != MotionEvent.ACTION_DOWN &&
            GeckoContentGestureRules.hasCancelledStream(gestureState)
        ) {
            return true
        }
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            gestureState = GeckoContentGestureRules.onCancel(gestureState)
            if (gestureState.activeTouchDownTime == null) clearTouchEvent()
        }
        val handled = BrowserPerformanceTrace.section(BrowserPerformanceTrace.Phase.GeckoTouch) {
            super.dispatchTouchEvent(event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureState = GeckoContentGestureRules.onDown(
                    state = gestureState,
                    downTime = event.downTime,
                    handled = handled,
                )
                if (handled) rememberTouchEvent(event) else clearTouchEvent()
            }

            MotionEvent.ACTION_UP -> {
                gestureState = GeckoContentGestureRules.onTerminal(
                    state = gestureState,
                    downTime = event.downTime,
                )
                if (gestureState.activeTouchDownTime == null) clearTouchEvent()
            }

            MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_POINTER_UP,
            -> if (gestureState.activeTouchDownTime == event.downTime) {
                rememberTouchEvent(event)
            }

            else -> Unit
        }
        return handled
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && session != null) {
            val requestGeneration = pullToRefreshTouchState.start()
            pullTouchDownX = event.x
            pullTouchDownY = event.y
            // Fail closed until Gecko has hit-tested this DOWN. Dispatch it exactly once;
            // Gecko's detail API also requests focus and forwards the event to APZ.
            parent?.requestDisallowInterceptTouchEvent(true)
            dispatchPullTouchDetail(event, requestGeneration, isDown = true)
            return true
        }
        if (event.actionMasked == MotionEvent.ACTION_MOVE) {
            val deltaX = event.x - pullTouchDownX
            val deltaY = event.y - pullTouchDownY
            if (deltaY > pullTouchSlop && deltaY > abs(deltaX)) {
                pullToRefreshTouchState.requestMove()?.let { requestGeneration ->
                    // The first drag may be consumed by a touchmove listener even when DOWN
                    // was at the top. Forward each probed MOVE exactly once.
                    dispatchPullTouchDetail(event, requestGeneration, isDown = false)
                    return true
                }
            } else if (abs(deltaX) > pullTouchSlop || deltaY < -pullTouchSlop) {
                pullToRefreshTouchState.finish()
            }
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL,
            MotionEvent.ACTION_POINTER_DOWN,
            -> {
                pullToRefreshTouchState.finish()
                if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun dispatchPullTouchDetail(event: MotionEvent, requestGeneration: Long, isDown: Boolean) {
        val touchedSession = session
        onTouchEventForDetailResult(event).accept({ detail ->
            if (
                detail != null && pullToRefreshTouchState.canApply(requestGeneration) &&
                session === touchedSession && isAttachedToWindow
            ) {
                val allowed = if (isDown) {
                    GeckoPullToRefreshRules.canCheckPullOnMove(
                        detail.handledResult(), detail.scrollableDirections(), detail.overscrollDirections(),
                    )
                } else {
                    GeckoPullToRefreshRules.canAllowParentIntercept(
                        detail.handledResult(), detail.scrollableDirections(), detail.overscrollDirections(),
                    )
                }
                val release = if (isDown) {
                    pullToRefreshTouchState.recordDown(requestGeneration, allowed)
                    false
                } else {
                    pullToRefreshTouchState.recordMove(
                        requestGeneration,
                        allowed,
                        ignored = detail.handledResult() == PanZoomController.INPUT_RESULT_IGNORED,
                    )
                }
                parent?.requestDisallowInterceptTouchEvent(!release)
            }
        }, { _ ->
            // Failed or missing details keep the stream with Gecko.
        })
    }

    fun hasCancelledTouchStream(): Boolean =
        GeckoContentGestureRules.hasCancelledStream(gestureState)

    fun cancelActiveTouch(): Boolean {
        val transition = GeckoContentGestureRules.cancel(gestureState)
        gestureState = transition.state
        val downTime = transition.dispatchCancelDownTime ?: return false
        val cancelEvent = latestTouchEvent?.takeIf { event -> event.downTime == downTime }
            ?: return false
        latestTouchEvent = null
        cancelEvent.action = MotionEvent.ACTION_CANCEL
        return try {
            super.dispatchTouchEvent(cancelEvent)
        } finally {
            cancelEvent.recycle()
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (!hasWindowFocus) cancelActiveTouch()
        super.onWindowFocusChanged(hasWindowFocus)
    }

    fun updateRendererSafeAreaOverride(insets: GeckoViewInsets?) {
        rendererSafeAreaOverride = insets
        dispatchRendererSafeAreaOverride()
    }

    fun updateWindowInsets(insets: WindowInsetsCompat) {
        windowInsets = insets
        dispatchCandyWindowInsets(insets)
    }

    fun dispatchInsetsAfterSessionAttach() {
        windowInsets?.let(::dispatchCandyWindowInsets)
        dispatchRendererSafeAreaOverride()
        post {
            windowInsets?.let(::dispatchCandyWindowInsets)
            dispatchRendererSafeAreaOverride()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        windowInsets?.let(::dispatchCandyWindowInsets)
        dispatchRendererSafeAreaOverride()
        post(::applyBackdropBlurRegion)
    }

    override fun onDetachedFromWindow() {
        pullToRefreshTouchState.finish()
        cancelActiveTouch()
        if (Build.VERSION.SDK_INT >= BrowserBackdropBlurRules.NATIVE_SURFACE_BLUR_MIN_SDK) {
            appliedBackdropSurface?.let(GeckoSurfaceBackdropBlurApi37::clear)
        }
        appliedBackdropSurface = null
        appliedBackdropRegion = null
        hasAppliedBackdropRegion = false
        super.onDetachedFromWindow()
    }

    override fun gatherTransparentRegion(region: Region?): Boolean {
        val gathered = super.gatherTransparentRegion(region)
        if (rendererSafeAreaOverride != null) dispatchRendererSafeAreaOverride()
        return gathered
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        post(::dispatchRendererSafeAreaOverride)
    }

    fun captureContentPixels(): GeckoResult<Bitmap> = capturePixels()

    private fun dispatchRendererSafeAreaOverride() {
        val insets = rendererSafeAreaOverride ?: ViewCompat.getRootWindowInsets(this)
            ?.getInsets(SAFE_AREA_INSET_TYPES)
            ?.let { safeArea ->
                GeckoViewInsets(
                    left = safeArea.left,
                    top = safeArea.top,
                    right = safeArea.right,
                    bottom = safeArea.bottom,
                )
            }
            ?: return
        dispatchCandySafeAreaInsets(
            insets.top,
            insets.right,
            insets.bottom,
            insets.left,
        )
    }

    private fun rememberTouchEvent(event: MotionEvent) {
        latestTouchEvent?.recycle()
        latestTouchEvent = MotionEvent.obtainNoHistory(event)
    }

    private fun clearTouchEvent() {
        latestTouchEvent?.recycle()
        latestTouchEvent = null
    }

    private companion object {
        val SAFE_AREA_INSET_TYPES =
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
    }
}

private fun View.findSurfaceView(): SurfaceView? = when (this) {
    is SurfaceView -> this
    is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { index ->
        getChildAt(index).findSurfaceView()
    }
    else -> null
}

@RequiresApi(37)
private object GeckoSurfaceBackdropBlurApi37 {
    fun apply(
        surfaceView: SurfaceView,
        region: BrowserSurfaceBackdropBlurRegion?,
    ) {
        if (region == null) {
            clear(surfaceView)
            return
        }
        surfaceView.setBlurRegions(
            listOf(
                RoundedRectBlurRegion(
                    RectF(region.leftPx, region.topPx, region.rightPx, region.bottomPx),
                    FloatArray(8) { region.cornerRadiusPx },
                    1f,
                    region.blurRadiusPx,
                ),
            ),
        )
    }

    fun clear(surfaceView: SurfaceView) {
        surfaceView.setBlurRegions(emptyList())
    }
}

private class GeckoWebPromptResponse(
    private val isCurrent: () -> Boolean,
    private val confirmAction: (String?) -> GeckoSession.PromptDelegate.PromptResponse,
    private val dismissAction: () -> GeckoSession.PromptDelegate.PromptResponse,
) : BrowserEngineWebPromptResponse {
    val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
    private var completed = false

    override fun confirm(value: String?) {
        if (completed) return
        completed = true
        result.complete(if (isCurrent()) confirmAction(value) else dismissAction())
    }

    override fun dismiss() {
        if (completed) return
        completed = true
        result.complete(dismissAction())
    }
}

private fun Int.toBrowserContentTargetKind(): BrowserContentTargetKind = when (this) {
    GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE -> BrowserContentTargetKind.Image
    GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO -> BrowserContentTargetKind.Video
    GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO -> BrowserContentTargetKind.Audio
    else -> BrowserContentTargetKind.None
}

private fun GeckoPrivacyPolicy.allowsThirdPartyCookiesForSite(
    permission: GeckoSession.PermissionDelegate.ContentPermission,
): Boolean = blockThirdPartyCookies &&
    allowThirdPartyCookiesForSite &&
    pageHost != null &&
    runCatching { URI(permission.uri).host?.lowercase() }.getOrNull() == pageHost

private fun GeckoPrivacyPolicy.allowsThirdPartyCookiesForPage(url: String?): Boolean =
    blockThirdPartyCookies &&
        allowThirdPartyCookiesForSite &&
        pageHost != null &&
        runCatching { URI(url.orEmpty()).host?.lowercase() }.getOrNull() == pageHost

private object GeckoProfileRules {
    fun isValidProfileId(profileId: String): Boolean =
        profileId.isNotBlank() &&
            profileId.length <= MAX_PROFILE_ID_LENGTH &&
            profileId.none(Char::isISOControl)

    private const val MAX_PROFILE_ID_LENGTH = 256
}

private suspend fun WebExtension.toCandyExtension() = GeckoExtension(
    id = id,
    name = metaData.name,
    version = metaData.version,
    enabled = metaData.enabled,
    allowedInPrivateBrowsing = metaData.allowedInPrivateBrowsing,
    isBuiltIn = isBuiltIn,
    temporary = metaData.temporary,
    signedState = metaData.signedState,
    disabledFlags = metaData.disabledFlags,
    location = location,
    baseUrl = metaData.baseUrl,
    optionsPageUrl = metaData.optionsPageUrl,
    opensOptionsPageInTab = metaData.openOptionsPageInTab,
    icon = runCatching { metaData.icon.getBitmap(64).await() }.getOrNull(),
)

private fun WebExtension.InstallException.toCandyInstallException() =
    GeckoExtensionInstallException(
        failure = GeckoExtensionInstallFailureRules.fromGeckoErrorCode(code),
        cause = this,
    )

private fun GeckoExtensionPermissionDecision.toAllowOrDeny(): AllowOrDeny =
    if (grantPermissions) AllowOrDeny.ALLOW else AllowOrDeny.DENY

private suspend fun <T> GeckoResult<T>.await(): T = suspendCancellableCoroutine { continuation ->
    val delivered = withHandler(Handler(Looper.getMainLooper()))
    delivered.accept(
        { value ->
            if (!continuation.isActive) return@accept
            if (value == null) {
                continuation.resumeWithException(
                    IllegalStateException("GeckoResult completed without a value"),
                )
            } else {
                continuation.resume(value)
            }
        },
        { error ->
            if (!continuation.isActive) return@accept
            continuation.resumeWithException(
                error ?: IllegalStateException("GeckoResult failed without an exception"),
            )
        },
    )
    continuation.invokeOnCancellation { cancel() }
}

private suspend fun <T> GeckoResult<T>.awaitNullable(): T? =
    suspendCancellableCoroutine { continuation ->
        val delivered = withHandler(Handler(Looper.getMainLooper()))
        delivered.accept(
            { value -> if (continuation.isActive) continuation.resume(value) },
            { error ->
                if (!continuation.isActive) return@accept
                continuation.resumeWithException(
                    error ?: IllegalStateException("GeckoResult failed without an exception"),
                )
            },
        )
        continuation.invokeOnCancellation { cancel() }
    }

private suspend fun GeckoResult<*>.awaitCompletion(): Unit =
    suspendCancellableCoroutine { continuation ->
        val delivered = withHandler(Handler(Looper.getMainLooper()))
        delivered.accept(
            { _ -> if (continuation.isActive) continuation.resume(Unit) },
            { error ->
                if (!continuation.isActive) return@accept
                continuation.resumeWithException(
                    error ?: IllegalStateException("GeckoResult failed without an exception"),
                )
            },
        )
        continuation.invokeOnCancellation { cancel() }
    }
