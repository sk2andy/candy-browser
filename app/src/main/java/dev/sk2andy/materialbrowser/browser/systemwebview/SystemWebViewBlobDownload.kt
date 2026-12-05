package dev.sk2andy.materialbrowser.browser.systemwebview

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.UiThread
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.Profile
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadCancellation
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadFailure
import dev.sk2andy.materialbrowser.browser.downloads.CandyDownloadNotifier
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadStreamEntry
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadStreamSink
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadTransferListener
import dev.sk2andy.materialbrowser.browser.gecko.GeckoDownloadTransferStart
import dev.sk2andy.materialbrowser.browser.gecko.MediaStoreDownloadStreamSink
import dev.sk2andy.materialbrowser.data.AppLogEvent
import dev.sk2andy.materialbrowser.data.DownloadRuntimeRegistry
import dev.sk2andy.materialbrowser.data.SafeDownloadValues
import java.net.URI
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

/** Resolves renderer-owned `blob:` downloads and streams them into scoped storage. */
internal class SystemWebViewBlobDownloadTransfer(
    private val context: Context,
    private val webView: WebView,
    private val sink: GeckoDownloadStreamSink = MediaStoreDownloadStreamSink(context),
    private val notifier: CandyDownloadNotifier = CandyDownloadNotifier(context),
    private val helperFactory: (Context) -> WebView = ::WebView,
    private val diagnostic: (AppLogEvent, Throwable?) -> Unit = { _, _ -> },
    private val sourceProfileId: String? = null,
    private val isPrivate: Boolean = false,
) : AutoCloseable {
    private data class Operation(
        val id: Int,
        val blobUrl: String,
        val pageUrl: String,
        val contentDisposition: String?,
        val reportedMimeType: String?,
        val referrer: String?,
        val listener: GeckoDownloadTransferListener,
        val opaqueImage: Boolean,
        val terminal: AtomicBoolean = AtomicBoolean(false),
        var entry: GeckoDownloadStreamEntry? = null,
        var start: GeckoDownloadTransferStart? = null,
        var nextSequence: Int = 0,
        var receivedBytes: Long = 0,
        var completed: Boolean = false,
        var timeout: Runnable? = null,
        var helper: WebView? = null,
    )

    private val token = UUID.randomUUID().toString().replace("-", "")
    private val operations = ConcurrentHashMap<Int, Operation>()
    private val helperOperations = mutableMapOf<Int, Operation>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "candy-system-blob-download").apply { isDaemon = true }
    }
    @Volatile
    private var closed = false

    @UiThread
    fun start(
        blobUrl: String,
        pageUrl: String?,
        contentDisposition: String?,
        mimeType: String?,
        referrer: String?,
        listener: GeckoDownloadTransferListener,
    ): GeckoDownloadCancellation? {
        val safePageUrl = pageUrl?.takeIf {
            SystemWebViewBlobDownloadRules.isSupportedBlob(blobUrl, it, mimeType)
        }
        if (
            safePageUrl == null || closed ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        ) {
            dispatch { listener.onFailed(GeckoDownloadFailure.InvalidRequest) }
            return null
        }
        val id = DownloadRuntimeRegistry.nextTransferId()
        val operation = Operation(
            id = id,
            blobUrl = blobUrl,
            pageUrl = safePageUrl,
            contentDisposition = contentDisposition,
            reportedMimeType = mimeType,
            referrer = referrer,
            listener = listener,
            opaqueImage = SystemWebViewBlobDownloadRules.isOpaqueImageBlob(blobUrl, safePageUrl, mimeType),
        )
        operations[id] = operation
        scheduleTimeout(operation)
        runCatching { startHelper(operation) }.onFailure {
            diagnostic(AppLogEvent.SystemDownloadHelperSetupFailed, it)
            cancel(id, GeckoDownloadFailure.InvalidRequest)
        }
        return GeckoDownloadCancellation { cancel(id, GeckoDownloadFailure.Cancelled) }
    }

    fun cancelAll() {
        if (closed) return
        io.execute {
            operations.values.toList().forEach { operation ->
                fail(operation, GeckoDownloadFailure.Cancelled)
            }
        }
    }

    @UiThread
    override fun close() {
        if (closed) return
        closed = true
        // Release even terminal helpers with queued cleanup before the owning session closes.
        helperOperations.values.toList().forEach(::destroyHelper)
        io.execute {
            operations.values.toList().forEach { operation ->
                fail(operation, GeckoDownloadFailure.Cancelled)
            }
        }
        io.shutdown()
    }

    private fun startHelper(operation: Operation) {
        // Same-origin blobs use app HTML; opaque PNG/JPEG blobs use their own passive image document.
        // Both stay in the source profile and never re-fetch the image from the network.
        val helper = helperFactory(context).also { operation.helper = it }
        helperOperations[operation.id] = operation
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            val profileName = WebViewCompat.getProfile(webView).name
            if (profileName != Profile.DEFAULT_PROFILE_NAME) {
                WebViewCompat.setProfile(helper, profileName)
            }
        }
        helper.settings.apply {
            javaScriptEnabled = true
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
        }
        WebViewCompat.addWebMessageListener(helper, BRIDGE_NAME, setOf("*")) {
                view, message, sourceOrigin, isMainFrame, replyProxy,
            ->
            receive(view, message.data, sourceOrigin, isMainFrame, replyProxy)
        }
        helper.webViewClient = object : WebViewClient() {
            private var scriptStarted = false

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean = true

            override fun onPageFinished(view: WebView, url: String?) {
                if (closed || operation.terminal.get() || scriptStarted) return
                if (operation.opaqueImage && (url != operation.blobUrl || view.url != operation.blobUrl)) {
                    return
                }
                scriptStarted = true
                view.evaluateJavascript(
                    SystemWebViewBlobDownloadScript.create(
                        token = token,
                        id = operation.id,
                        blobUrl = operation.blobUrl,
                        reportedMimeType = operation.reportedMimeType,
                        opaqueImage = operation.opaqueImage,
                    ),
                    null,
                )
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail,
            ): Boolean {
                cancel(operation.id, GeckoDownloadFailure.Network)
                return true
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (request.isForMainFrame) {
                    diagnostic(AppLogEvent.SystemDownloadHelperLoadFailed, null)
                    cancel(operation.id, GeckoDownloadFailure.Network)
                }
            }
        }
        helper.setDownloadListener { _, _, _, _, _ ->
            cancel(operation.id, GeckoDownloadFailure.InvalidRequest)
        }
        if (operation.opaqueImage) {
            helper.loadUrl(operation.blobUrl)
        } else {
            helper.loadDataWithBaseURL(operation.pageUrl, "<html></html>", "text/html", "utf-8", null)
        }
    }

    private fun releaseHelper(operation: Operation) {
        mainHandler.post { destroyHelper(operation) }
    }

    private fun destroyHelper(operation: Operation) {
        helperOperations.remove(operation.id)
        val helper = operation.helper ?: return
        operation.helper = null
        runCatching { WebViewCompat.removeWebMessageListener(helper, BRIDGE_NAME) }
        runCatching { helper.stopLoading() }
        runCatching { helper.destroy() }
    }

    private fun receive(
        view: WebView,
        raw: String?,
        sourceOrigin: Uri,
        isMainFrame: Boolean,
        replyProxy: JavaScriptReplyProxy,
    ) {
        if (closed) return
        val message = SystemWebViewBlobDownloadMessage.parse(raw, token) ?: return
        val operation = operations[message.id] ?: return
        if (operation.helper !== view) return
        if (
            !isMainFrame ||
            if (operation.opaqueImage) {
                // `null` is not an origin identity; bind the passive helper to this exact blob instead.
                view.url != operation.blobUrl
            } else {
                !SystemWebViewBlobDownloadRules.isSameOrigin(sourceOrigin.toString(), operation.pageUrl)
            }
        ) {
            io.execute {
                fail(operation, GeckoDownloadFailure.InvalidRequest)
                reply(operation, replyProxy, message, accepted = false)
            }
            return
        }
        io.execute {
            val accepted = synchronized(operation) {
                if (operation.terminal.get() || operation.nextSequence != message.sequence) {
                    fail(operation, GeckoDownloadFailure.InvalidRequest)
                    false
                } else {
                    when (message) {
                        is SystemWebViewBlobDownloadMessage.Start -> start(operation, message)
                        is SystemWebViewBlobDownloadMessage.Chunk -> append(operation, message)
                        is SystemWebViewBlobDownloadMessage.Finish -> finish(operation, message)
                        is SystemWebViewBlobDownloadMessage.Error -> {
                            diagnostic(AppLogEvent.SystemDownloadBridgeError, null)
                            fail(operation, GeckoDownloadFailure.Network)
                        }
                    }
                    if (message is SystemWebViewBlobDownloadMessage.Finish) {
                        operation.completed
                    } else {
                        operations[operation.id] === operation && !operation.terminal.get()
                    }
                }
            }
            reply(operation, replyProxy, message, accepted)
        }
    }

    private fun reply(
        operation: Operation,
        replyProxy: JavaScriptReplyProxy,
        message: SystemWebViewBlobDownloadMessage,
        accepted: Boolean,
    ) {
        if (
            accepted &&
            message !is SystemWebViewBlobDownloadMessage.Finish &&
            message !is SystemWebViewBlobDownloadMessage.Error
        ) {
            operations[message.id]?.let(::scheduleTimeout)
        }
        mainHandler.post {
            if (!closed && !operation.terminal.get()) {
                runCatching {
                    replyProxy.postMessage(SystemWebViewBlobDownloadMessage.reply(message, accepted))
                }.onFailure {
                    diagnostic(AppLogEvent.SystemDownloadBridgeReplyFailed, it)
                    cancel(operation.id, GeckoDownloadFailure.Network)
                }
            }
        }
    }

    private fun scheduleTimeout(operation: Operation) {
        val expectedSequence = operation.nextSequence
        val timeout = Runnable {
            val current = operations[operation.id]
            if (current === operation && current.nextSequence == expectedSequence) {
                diagnostic(AppLogEvent.SystemDownloadTimedOut, null)
                cancel(operation.id, GeckoDownloadFailure.Network)
            }
        }
        synchronized(operation) {
            operation.timeout?.let(mainHandler::removeCallbacks)
            operation.timeout = timeout
        }
        mainHandler.postDelayed(timeout, MESSAGE_TIMEOUT_MILLIS)
    }

    private fun clearTimeout(operation: Operation) {
        synchronized(operation) {
            operation.timeout?.let(mainHandler::removeCallbacks)
            operation.timeout = null
        }
    }

    private fun start(
        operation: Operation,
        message: SystemWebViewBlobDownloadMessage.Start,
    ) {
        if (message.totalBytes !in 0..MAX_DOWNLOAD_BYTES) {
            fail(operation, GeckoDownloadFailure.InvalidRequest)
            return
        }
        val mimeType = SafeDownloadValues.mimeType(
            if (operation.opaqueImage) message.mimeType else message.mimeType.ifBlank { operation.reportedMimeType },
        )
        if (operation.opaqueImage && mimeType != SafeDownloadValues.mimeType(operation.reportedMimeType)) {
            fail(operation, GeckoDownloadFailure.InvalidRequest)
            return
        }
        val fileName = SafeDownloadValues.fileName(
            operation.blobUrl,
            operation.contentDisposition,
            mimeType,
        )
        val entry = runCatching { sink.open(fileName, mimeType) }.getOrElse {
            diagnostic(AppLogEvent.SystemDownloadSinkOpenFailed, it)
            fail(operation, GeckoDownloadFailure.Storage)
            return
        }
        val start = GeckoDownloadTransferStart(
            id = operation.id,
            fileName = fileName,
            mimeType = mimeType,
            sourceUrl = operation.pageUrl,
            referrer = operation.referrer,
            startedAtMillis = System.currentTimeMillis(),
            totalBytes = message.totalBytes,
        )
        operation.entry = entry
        runCatching { android.content.ContentUris.parseId(entry.uri) }.getOrNull()?.let { mediaId ->
            dev.sk2andy.materialbrowser.data.DownloadProvenanceStore(context).record(
                dev.sk2andy.materialbrowser.data.DownloadEntryIds.encodeMediaStoreId(mediaId),
                start.fileName,
                sourceProfileId,
                isPrivate,
            )
        }
        operation.start = start
        operation.nextSequence++
        DownloadRuntimeRegistry.started(
            id = start.id,
            name = start.fileName,
            source = start.sourceUrl,
            mime = start.mimeType,
            total = start.totalBytes,
            startedAt = start.startedAtMillis,
            mediaStoreVolumeName = runCatching { MediaStore.getVolumeName(entry.uri) }.getOrNull(),
            mediaStoreId = runCatching {
                android.content.ContentUris.parseId(entry.uri)
            }.getOrNull(),
            cancel = { cancel(operation.id, GeckoDownloadFailure.Cancelled) },
        )
        dispatch { operation.listener.onStarted(start) }
        notifier.started(start.id)
    }

    private fun append(
        operation: Operation,
        message: SystemWebViewBlobDownloadMessage.Chunk,
    ) {
        val entry = operation.entry ?: return fail(operation, GeckoDownloadFailure.InvalidRequest)
        val start = operation.start ?: return fail(operation, GeckoDownloadFailure.InvalidRequest)
        val bytes = runCatching { Base64.decode(message.encodedBytes, Base64.NO_WRAP) }
            .getOrElse {
                fail(operation, GeckoDownloadFailure.InvalidRequest)
                return
            }
        if (
            bytes.isEmpty() ||
            bytes.size > MAX_CHUNK_BYTES ||
            operation.receivedBytes + bytes.size > start.totalBytes
        ) {
            fail(operation, GeckoDownloadFailure.InvalidRequest)
            return
        }
        runCatching { entry.output.write(bytes) }.getOrElse {
            diagnostic(AppLogEvent.SystemDownloadSinkWriteFailed, it)
            fail(operation, GeckoDownloadFailure.Storage)
            return
        }
        operation.receivedBytes += bytes.size
        operation.nextSequence++
        DownloadRuntimeRegistry.progress(
            id = operation.id,
            bytes = operation.receivedBytes,
            total = start.totalBytes,
            updatedAt = System.currentTimeMillis(),
        )
        dispatch { operation.listener.onProgress(operation.receivedBytes, start.totalBytes) }
        notifier.progress(start.id)
    }

    private fun finish(
        operation: Operation,
        message: SystemWebViewBlobDownloadMessage.Finish,
    ) {
        val entry = operation.entry ?: return fail(operation, GeckoDownloadFailure.InvalidRequest)
        val start = operation.start ?: return fail(operation, GeckoDownloadFailure.InvalidRequest)
        if (operation.receivedBytes != start.totalBytes) {
            fail(operation, GeckoDownloadFailure.Network)
            return
        }
        runCatching(entry::commit).getOrElse {
            diagnostic(AppLogEvent.SystemDownloadSinkCommitFailed, it)
            fail(operation, GeckoDownloadFailure.Storage)
            return
        }
        operation.nextSequence = message.sequence + 1
        operation.completed = true
        operation.terminal.set(true)
        operations.remove(operation.id)
        clearTimeout(operation)
        releaseHelper(operation)
        DownloadRuntimeRegistry.completed(operation.id)
        dispatch { operation.listener.onComplete(operation.receivedBytes) }
        notifier.complete(
            transferId = start.id,
            fileName = start.fileName,
            mimeType = start.mimeType,
            uri = entry.uri,
        )
    }

    private fun cancel(id: Int, reason: GeckoDownloadFailure) {
        if (!closed) {
            io.execute { operations[id]?.let { operation -> fail(operation, reason) } }
        }
    }

    private fun fail(operation: Operation, reason: GeckoDownloadFailure) {
        if (!operation.terminal.compareAndSet(false, true)) return
        operations.remove(operation.id)
        clearTimeout(operation)
        releaseHelper(operation)
        runCatching { operation.entry?.abort() }
        if (operation.start != null) {
            DownloadRuntimeRegistry.failed(
                id = operation.id,
                cancelled = reason == GeckoDownloadFailure.Cancelled,
                updatedAt = System.currentTimeMillis(),
            )
            if (reason == GeckoDownloadFailure.Cancelled) {
                notifier.cancel(operation.id)
            } else {
                notifier.failed(operation.id)
            }
        }
        dispatch { operation.listener.onFailed(reason) }
    }

    private fun dispatch(action: () -> Unit) {
        mainHandler.post {
            if (!closed) action()
        }
    }

    private companion object {
        const val BRIDGE_NAME = "CandySystemBlobDownloadBridge"
        const val MAX_CHUNK_BYTES = 24 * 1_024
        const val MAX_DOWNLOAD_BYTES = 1_073_741_824L
        const val MESSAGE_TIMEOUT_MILLIS = 30_000L
    }
}

internal object SystemWebViewBlobDownloadRules {
    fun isSupportedBlob(blobUrl: String, pageUrl: String, mimeType: String?): Boolean =
        isSameOriginBlob(blobUrl, pageUrl) || isOpaqueImageBlob(blobUrl, pageUrl, mimeType)

    fun isOpaqueImageBlob(blobUrl: String, pageUrl: String, mimeType: String?): Boolean {
        if (origin(pageUrl) == null) return false
        if (SafeDownloadValues.mimeType(mimeType) !in PASSIVE_IMAGE_MIME_TYPES) return false
        if (blobUrl.length != 46 || !blobUrl.startsWith("blob:null/")) return false
        val identifier = blobUrl.removePrefix("blob:null/")
        return runCatching { UUID.fromString(identifier).toString() == identifier }.getOrDefault(false)
    }

    fun isPopupBlobDownload(
        blobUrl: String,
        pageUrl: String,
        hasUserGesture: Boolean,
    ): Boolean = hasUserGesture && isSameOriginBlob(blobUrl, pageUrl)

    fun isSameOriginBlob(blobUrl: String, pageUrl: String): Boolean {
        val nested = runCatching {
            val blob = URI(blobUrl.trim())
            if (!blob.scheme.equals("blob", ignoreCase = true)) return false
            URI(blob.schemeSpecificPart)
        }.getOrNull() ?: return false
        return isSameOrigin(nested.toString(), pageUrl)
    }

    fun isSameOrigin(firstUrl: String, secondUrl: String): Boolean {
        val first = origin(firstUrl) ?: return false
        val second = origin(secondUrl) ?: return false
        return first == second
    }

    private fun origin(value: String): Triple<String, String, Int>? = runCatching {
        val uri = URI(value.trim())
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.userInfo != null) return null
        val host = uri.host?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank) ?: return null
        val port = uri.port.takeUnless { it == -1 } ?: if (scheme == "https") 443 else 80
        Triple(scheme, host, port)
    }.getOrNull()

    private val PASSIVE_IMAGE_MIME_TYPES = setOf("image/png", "image/jpeg")
}

internal sealed interface SystemWebViewBlobDownloadMessage {
    val id: Int
    val sequence: Int

    data class Start(
        override val id: Int,
        override val sequence: Int,
        val mimeType: String,
        val totalBytes: Long,
    ) : SystemWebViewBlobDownloadMessage

    data class Chunk(
        override val id: Int,
        override val sequence: Int,
        val encodedBytes: String,
    ) : SystemWebViewBlobDownloadMessage

    data class Finish(
        override val id: Int,
        override val sequence: Int,
    ) : SystemWebViewBlobDownloadMessage

    data class Error(
        override val id: Int,
        override val sequence: Int,
    ) : SystemWebViewBlobDownloadMessage

    companion object {
        fun parse(raw: String?, expectedToken: String): SystemWebViewBlobDownloadMessage? {
            if (raw == null || raw.length !in 1..MAX_MESSAGE_LENGTH) return null
            return runCatching {
                val json = JSONObject(raw)
                if (json.optInt("v") != 1 || json.optString("token") != expectedToken) return null
                val id = json.optInt("id").takeIf { it > 0 } ?: return null
                val sequence = json.optInt("sequence", -1).takeIf { it >= 0 } ?: return null
                when (json.optString("type")) {
                    "start" -> Start(
                        id = id,
                        sequence = sequence,
                        mimeType = json.optString("mime").take(MAX_MIME_LENGTH),
                        totalBytes = json.optLong("total", -1),
                    )
                    "chunk" -> Chunk(
                        id = id,
                        sequence = sequence,
                        encodedBytes = json.optString("data"),
                    )
                    "finish" -> Finish(id, sequence)
                    "error" -> Error(id, sequence)
                    else -> null
                }
            }.getOrNull()
        }

        fun reply(message: SystemWebViewBlobDownloadMessage, accepted: Boolean): String =
            JSONObject()
                .put("id", message.id)
                .put("sequence", message.sequence)
                .put("ok", accepted)
                .toString()

        private const val MAX_MESSAGE_LENGTH = 40_000
        private const val MAX_MIME_LENGTH = 256
    }
}

internal object SystemWebViewBlobDownloadScript {
    fun create(
        token: String,
        id: Int,
        blobUrl: String,
        reportedMimeType: String?,
        opaqueImage: Boolean = false,
    ): String {
        require(token.matches(Regex("[A-Za-z0-9_-]{32,80}")))
        require(id > 0)
        val mimeExpression = if (opaqueImage) "blob.type" else {
            "blob.type || ${JSONObject.quote(reportedMimeType.orEmpty())}"
        }
        return """
            (async () => {
              const bridge = globalThis.CandySystemBlobDownloadBridge;
              if (!bridge || typeof bridge.postMessage !== 'function') return;
              const token = ${JSONObject.quote(token)};
              const id = $id;
              const runtime = globalThis.__candySystemBlobDownloads ||= { pending: new Map() };
              if (!runtime.listenerInstalled) {
                runtime.listenerInstalled = true;
                bridge.addEventListener('message', event => {
                  try {
                    const reply = JSON.parse(event.data);
                    const key = `${'$'}{reply.id}:${'$'}{reply.sequence}`;
                    const waiter = runtime.pending.get(key);
                    if (!waiter) return;
                    runtime.pending.delete(key);
                    reply.ok ? waiter.resolve() : waiter.reject(new Error('rejected'));
                  } catch (_) {}
                });
              }
              const send = payload => new Promise((resolve, reject) => {
                const key = `${'$'}{payload.id}:${'$'}{payload.sequence}`;
                const timeout = setTimeout(() => {
                  runtime.pending.delete(key);
                  reject(new Error('timeout'));
                }, 15000);
                runtime.pending.set(key, {
                  resolve: () => { clearTimeout(timeout); resolve(); },
                  reject: error => { clearTimeout(timeout); reject(error); }
                });
                bridge.postMessage(JSON.stringify(payload));
              });
              let sequence = 0;
              try {
                const response = await fetch(${JSONObject.quote(blobUrl)});
                if (!response.ok) throw new Error(`HTTP ${'$'}{response.status}`);
                const blob = await response.blob();
                await send({
                  v: 1,
                  token,
                  id,
                  sequence: sequence++,
                  type: 'start',
                  mime: $mimeExpression,
                  total: blob.size
                });
                const chunkSize = 24 * 1024;
                for (let offset = 0; offset < blob.size; offset += chunkSize) {
                  const bytes = new Uint8Array(
                    await blob.slice(offset, Math.min(offset + chunkSize, blob.size)).arrayBuffer()
                  );
                  let binary = '';
                  for (let index = 0; index < bytes.length; index++) {
                    binary += String.fromCharCode(bytes[index]);
                  }
                  await send({
                    v: 1,
                    token,
                    id,
                    sequence: sequence++,
                    type: 'chunk',
                    data: btoa(binary)
                  });
                }
                await send({ v: 1, token, id, sequence, type: 'finish' });
              } catch (_) {
                bridge.postMessage(JSON.stringify({
                  v: 1,
                  token,
                  id,
                  sequence,
                  type: 'error'
                }));
              }
            })();
        """.trimIndent()
    }
}
