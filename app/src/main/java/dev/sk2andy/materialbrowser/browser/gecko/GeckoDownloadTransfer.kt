package dev.sk2andy.materialbrowser.browser.gecko

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import dev.sk2andy.materialbrowser.browser.downloads.CandyDownloadNotifier
import dev.sk2andy.materialbrowser.data.BrowserDownloadRequestFactory
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.DownloadDirectoryRules
import dev.sk2andy.materialbrowser.data.DownloadStorage
import dev.sk2andy.materialbrowser.data.DownloadRuntimeRegistry
import dev.sk2andy.materialbrowser.data.DownloadStatus
import dev.sk2andy.materialbrowser.data.DownloadEntryIds
import dev.sk2andy.materialbrowser.data.DownloadProvenanceStore
import dev.sk2andy.materialbrowser.data.SafeDownloadValues
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse

internal data class GeckoDownloadOwner(
    val profileId: String,
    val isPrivate: Boolean,
    val sessionKey: Any,
)

internal data class GeckoDownloadTransferRequest(
    val owner: GeckoDownloadOwner,
    val request: WebRequest,
    val fetchFlags: Int,
    val suggestedFileName: String? = null,
    val allowHttpErrors: Boolean = false,
)

internal data class GeckoDownloadTransferStart(
    val id: Int,
    val fileName: String,
    val mimeType: String,
    val sourceUrl: String,
    val referrer: String?,
    val startedAtMillis: Long,
    val totalBytes: Long,
)

internal interface GeckoDownloadTransferListener {
    fun onStarted(start: GeckoDownloadTransferStart)

    fun onProgress(bytesReceived: Long, totalBytes: Long) = Unit

    fun onComplete(bytesReceived: Long) = Unit

    fun onFailed(reason: GeckoDownloadFailure) = Unit
}

internal enum class GeckoDownloadFailure {
    InvalidRequest,
    Network,
    Http,
    Storage,
    Cancelled,
}

internal object GeckoDownloadResponseRules {
    fun shouldRejectStatus(
        uri: String,
        statusCode: Int,
        allowHttpErrors: Boolean,
    ): Boolean {
        if (allowHttpErrors || statusCode in 200..299) return false
        return statusCode != 0 || !uri.startsWith("blob:", ignoreCase = true)
    }

    fun completeInitialContentRangeSize(value: String?): Long? {
        val total = value?.substringAfterLast('/', missingDelimiterValue = "")
            ?.takeIf { it.isNotEmpty() && it.all { digit -> digit in '0'..'9' } }
            ?.toLongOrNull()
            ?: return null
        return total.takeIf { matchesResumeContentRange(value, offset = 0L, total = it) }
    }

    fun matchesResumeContentRange(value: String?, offset: Long, total: Long): Boolean {
        if (value == null || offset < 0L || offset >= total) return false
        val unit = value.substringBefore(' ')
        return unit.all { it in 'a'..'z' || it in 'A'..'Z' } &&
            unit.equals("bytes", ignoreCase = true) &&
            value.substringAfter(' ', missingDelimiterValue = "") == "$offset-${total - 1}/$total"
    }
}

internal fun interface GeckoDownloadCancellation {
    fun cancel()
}

internal interface GeckoDownloadStreamSink {
    fun open(fileName: String, mimeType: String): GeckoDownloadStreamEntry
}

internal interface GeckoDownloadStreamEntry : Closeable {
    val uri: Uri
    val output: OutputStream

    fun commit()

    fun abort()
}

/** Scoped-storage writer. Incomplete and cancelled transfers never become visible downloads. */
internal class MediaStoreDownloadStreamSink(context: Context) : GeckoDownloadStreamSink {
    private val resolver = context.applicationContext.contentResolver
    private val settingsStore = BrowserSessionStore(context.applicationContext)
    private val storage = DownloadStorage(context)

    override fun open(fileName: String, mimeType: String): GeckoDownloadStreamEntry {
        val settings = settingsStore.loadDownloadSettings()
        val collection = storage.mediaStoreCollection(settings)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(
                MediaStore.Downloads.RELATIVE_PATH,
                DownloadDirectoryRules.mediaStoreRelativePath(
                    settings.downloadSubdirectory,
                ),
            )
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = checkNotNull(
            resolver.insert(collection, values),
        ) { "MediaStore rejected download" }
        val output = runCatching {
            checkNotNull(resolver.openOutputStream(uri, "w")) { "MediaStore could not open download" }
        }.getOrElse { failure ->
            runCatching { resolver.delete(uri, null, null) }
            throw failure
        }
        return MediaStoreDownloadStreamEntry(resolver, uri, output)
    }
}

private class MediaStoreDownloadStreamEntry(
    private val resolver: ContentResolver,
    override val uri: Uri,
    override val output: OutputStream,
) : GeckoDownloadStreamEntry {
    private val finished = AtomicBoolean(false)

    @Synchronized
    override fun commit() {
        if (finished.get()) return
        output.close()
        val updated = resolver.update(
            uri,
            ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
            null,
            null,
        )
        check(updated == 1) { "MediaStore could not publish download" }
        finished.set(true)
    }

    @Synchronized
    override fun abort() {
        if (!finished.compareAndSet(false, true)) return
        runCatching(output::close)
        resolver.delete(uri, null, null)
    }

    override fun close() = abort()
}

/**
 * Fetches downloads inside Gecko, retaining its authenticated/private request context, then streams
 * into scoped storage. No cookie material crosses the engine boundary.
 */
internal class GeckoDownloadTransferManager(
    context: Context,
    private val executor: GeckoWebExecutor,
    private val sink: GeckoDownloadStreamSink = MediaStoreDownloadStreamSink(context),
    private val notifier: CandyDownloadNotifier = CandyDownloadNotifier(context, groupWithForegroundService = true),
) : AutoCloseable {
    private class Operation(
        val ownerKey: Any,
        val sourceProfileId: String,
        val isPrivate: Boolean,
        val transfer: GeckoDownloadTransferRequest? = null,
        val cancelled: AtomicBoolean = AtomicBoolean(false),
        val terminal: AtomicBoolean = AtomicBoolean(false),
    ) {
        @Volatile var response: WebResponse? = null
        @Volatile var entry: GeckoDownloadStreamEntry? = null
        var etag: String? = null
        var expectedBytes: Long? = null
        var received = 0L
        @Volatile var paused = false
        var restartRequired = false
        var copying = false
        var fetching = false
        var fetchGeneration = 0L
        var networkRetries = 0
        var lastProgressUpdate = 0L
        var progressUpdateScheduled = false
    }

    private val io = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "candy-gecko-download").apply { isDaemon = true }
    }
    private val operations = ConcurrentHashMap<Int, Operation>()
    private val closed = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val appContext = context.applicationContext
    private val provenance = DownloadProvenanceStore(context.applicationContext)

    @SuppressLint("WrongConstant") // Gecko combines these @IntDef bit flags at runtime.
    fun start(
        transfer: GeckoDownloadTransferRequest,
        listener: GeckoDownloadTransferListener,
    ): GeckoDownloadCancellation? {
        val pendingRequest = BrowserDownloadRequestFactory.create(transfer.request.uri)
        if (closed.get() || transfer.owner.profileId.isBlank() || pendingRequest == null) {
            dispatch { listener.onFailed(GeckoDownloadFailure.InvalidRequest) }
            return null
        }
        val id = DownloadRuntimeRegistry.nextTransferId()
        val operation = Operation(transfer.owner.sessionKey, transfer.owner.profileId, transfer.owner.isPrivate, transfer)
        synchronized(operation) {
            operations[id] = operation
            DownloadRuntimeRegistry.started(
                id = id,
                name = pendingRequest.fileName,
                source = "",
                mime = pendingRequest.mimeType,
                total = -1L,
                startedAt = System.currentTimeMillis(),
                cancel = { cancel(id, operation, listener) },
                isPrivate = operation.isPrivate,
                status = DownloadStatus.Pending,
            )
            notifier.started(id)
            if (!keepForeground(id, operation, listener)) {
                fail(id, operation, listener, GeckoDownloadFailure.Network)
                return null
            }
        }
        val flags = transfer.fetchFlags or if (transfer.owner.isPrivate) {
            GeckoWebExecutor.FETCH_FLAGS_PRIVATE
        } else {
            GeckoWebExecutor.FETCH_FLAGS_NONE
        }
        fun fetch(retried: Boolean) {
            if (operation.terminal.get()) return
            fun onNetworkFailure() {
                if (!retried && transfer.request.method.equals("GET", ignoreCase = true) &&
                    transfer.request.body == null
                ) {
                    fetch(retried = true)
                } else {
                    fail(id, operation, listener, GeckoDownloadFailure.Network)
                }
            }
            runCatching {
                executor.fetch(transfer.request, flags).accept(
                    { response ->
                        if (response == null) {
                            onNetworkFailure()
                        } else {
                            receiveResponse(
                                id = id,
                                operation = operation,
                                response = response,
                                suggestedFileName = transfer.suggestedFileName,
                                referrer = transfer.request.referrer,
                                allowHttpErrors = transfer.allowHttpErrors,
                                listener = listener,
                            )
                        }
                    },
                    { onNetworkFailure() },
                )
            }.onFailure { onNetworkFailure() }
        }
        fetch(retried = false)
        return GeckoDownloadCancellation {
            cancel(id, operation, listener)
        }
    }

    /** Consumes Gecko's original response body without a second, context-losing network request. */
    fun startResponse(
        owner: GeckoDownloadOwner,
        response: WebResponse,
        referrer: String?,
        listener: GeckoDownloadTransferListener,
    ): GeckoDownloadCancellation? {
        if (closed.get() || owner.profileId.isBlank() || response.body == null) {
            runCatching { response.body?.close() }
            dispatch { listener.onFailed(GeckoDownloadFailure.InvalidRequest) }
            return null
        }
        val id = DownloadRuntimeRegistry.nextTransferId()
        val operation = Operation(owner.sessionKey, owner.profileId, owner.isPrivate)
        operations[id] = operation
        if (!keepForeground(id, operation, listener)) {
            runCatching { response.body?.close() }
            fail(id, operation, listener, GeckoDownloadFailure.Network)
            return null
        }
        receiveResponse(
            id = id,
            operation = operation,
            response = response,
            suggestedFileName = null,
            referrer = referrer,
            allowHttpErrors = false,
            listener = listener,
        )
        return GeckoDownloadCancellation { cancel(id, operation, listener) }
    }

    fun hasActiveForOwner(ownerKey: Any): Boolean =
        operations.values.any { operation -> operation.ownerKey === ownerKey && !operation.terminal.get() }

    fun cancelOwner(ownerKey: Any) {
        operations.entries
            .filter { (_, operation) -> operation.ownerKey === ownerKey }
            .forEach { (id, operation) -> cancel(id, operation, null) }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        operations.entries.toList().forEach { (id, operation) -> cancel(id, operation, null) }
        io.shutdownNow()
    }

    private fun keepForeground(
        id: Int,
        operation: Operation,
        listener: GeckoDownloadTransferListener,
    ): Boolean = GeckoDownloadForegroundService.begin(appContext, id) {
        cancel(id, operation, listener, GeckoDownloadFailure.Network)
    }

    private fun receiveResponse(
        id: Int,
        operation: Operation,
        response: WebResponse,
        suggestedFileName: String?,
        referrer: String?,
        allowHttpErrors: Boolean,
        listener: GeckoDownloadTransferListener,
    ) {
        operation.response = response
        val body = response.body
        if (body == null) {
            fail(id, operation, listener, GeckoDownloadFailure.Network)
            return
        }
        if (operation.cancelled.get()) {
            runCatching(body::close)
            operations.remove(id, operation)
            return
        }
        if (
            GeckoDownloadResponseRules.shouldRejectStatus(
                uri = response.uri,
                statusCode = response.statusCode,
                allowHttpErrors = allowHttpErrors,
            )
        ) {
            runCatching(body::close)
            fail(id, operation, listener, GeckoDownloadFailure.Http)
            return
        }
        val contentType = response.header("content-type")
        val contentDisposition = response.header("content-disposition")
            ?: suggestedFileName?.let { name -> "attachment; filename=\"$name\"" }
        val safeMimeType = SafeDownloadValues.mimeType(contentType, response.uri)
        val safeFileName = SafeDownloadValues.fileName(
            response.uri,
            contentDisposition,
            safeMimeType,
        )
        // Gecko delivers a decoded stream; the encoded HTTP length is not its byte total.
        val contentEncoding = response.header("content-encoding")
        val hasIdentityEncoding = contentEncoding == null || contentEncoding.equals("identity", ignoreCase = true)
        val contentLength = response.header("content-length")
        val transfer = operation.transfer
        val explicitlyRequestedRange = transfer?.request?.headers?.keys?.any { name ->
            name.equals("range", ignoreCase = true)
        } == true
        // A 206 response may contain fewer bytes than the complete file even if its own body
        // matches Content-Length. Do not publish that fragment as a completed whole download.
        val completeRangeSize = if (response.statusCode == 206 && !explicitlyRequestedRange) {
            val size = GeckoDownloadResponseRules.completeInitialContentRangeSize(response.header("content-range"))
            val multipart = contentType?.substringBefore(';')?.trim()?.equals("multipart/byteranges", ignoreCase = true)
            if (size == null || !hasIdentityEncoding || multipart == true ||
                (contentLength != null && contentLength.toLongOrNull() != size)
            ) {
                runCatching(body::close)
                fail(id, operation, listener, GeckoDownloadFailure.Network)
                return
            }
            size
        } else {
            null
        }
        val totalBytes = completeRangeSize ?: if (hasIdentityEncoding) {
            contentLength?.toLongOrNull()?.coerceAtLeast(-1L) ?: -1L
        } else {
            -1L
        }
        val etag = response.header("etag")
        val canResume = transfer != null && transfer.request.method.equals("GET", ignoreCase = true) &&
            transfer.request.body == null && transfer.request.uri == response.uri && !response.redirected &&
            response.statusCode == 200 && totalBytes > 0 &&
            etag != null && etag.startsWith('"') && etag.endsWith('"') &&
            response.header("accept-ranges")?.equals("bytes", ignoreCase = true) == true &&
            transfer.request.headers.keys.none { name ->
                name.equals("range", ignoreCase = true) || name.startsWith("if-", ignoreCase = true) ||
                    name.equals("accept-encoding", ignoreCase = true)
            }
        val entry = runCatching { sink.open(safeFileName, safeMimeType) }.getOrElse {
            runCatching(body::close)
            fail(id, operation, listener, GeckoDownloadFailure.Storage)
            return
        }
        val started = GeckoDownloadTransferStart(
            id = id,
            fileName = safeFileName,
            mimeType = safeMimeType,
            sourceUrl = response.uri,
            referrer = referrer,
            startedAtMillis = System.currentTimeMillis(),
            totalBytes = totalBytes,
        )
        synchronized(operation) {
            if (operation.cancelled.get() || operation.terminal.get()) {
                runCatching(body::close)
                runCatching(entry::abort)
                operations.remove(id, operation)
                return
            }
            operation.entry = entry
            operation.etag = etag.takeIf { canResume }
            operation.expectedBytes = totalBytes.takeIf { it >= 0L }
            operation.copying = true
            runCatching { ContentUris.parseId(entry.uri) }.getOrNull()?.let { mediaId ->
                provenance.record(
                    DownloadEntryIds.encodeMediaStoreId(mediaId),
                    started.fileName,
                    operation.sourceProfileId,
                    operation.isPrivate,
                )
            }
            DownloadRuntimeRegistry.started(
                id = started.id,
                name = started.fileName,
                source = started.sourceUrl,
                mime = started.mimeType,
                total = started.totalBytes,
                startedAt = started.startedAtMillis,
                mediaStoreId = runCatching { ContentUris.parseId(entry.uri) }.getOrNull(),
                mediaStoreVolumeName = runCatching { MediaStore.getVolumeName(entry.uri) }.getOrNull(),
                cancel = { cancel(id, operation, listener) },
                pause = if (canResume) ({ setPaused(id, operation, started, listener, true) }) else null,
                resume = if (canResume) ({ setPaused(id, operation, started, listener, false) }) else null,
                isPrivate = operation.isPrivate,
            )
            dispatch { listener.onStarted(started) }
            notifier.started(started.id)
            io.execute { copy(id, operation, body, started, listener) }
        }
    }

    private fun copy(
        id: Int,
        operation: Operation,
        body: java.io.InputStream,
        started: GeckoDownloadTransferStart,
        listener: GeckoDownloadTransferListener,
    ) {
        var readFailed = false
        var writeFailed = false
        val result = runCatching {
            body.use { input ->
                val entry = checkNotNull(operation.entry)
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    if (operation.cancelled.get()) throw DownloadCancelledException()
                    val count = try {
                        input.read(buffer)
                    } catch (error: IOException) {
                        readFailed = true
                        throw error
                    }
                    if (count < 0) break
                    try {
                        entry.output.write(buffer, 0, count)
                    } catch (error: Exception) {
                        writeFailed = true
                        throw error
                    }
                    synchronized(operation) {
                        if (operation.cancelled.get() || operation.terminal.get()) {
                            throw DownloadCancelledException()
                        }
                        operation.received += count
                        val progress = operation.received
                        DownloadRuntimeRegistry.progress(
                            id = id,
                            bytes = progress,
                            total = started.totalBytes,
                            updatedAt = System.currentTimeMillis(),
                        )
                        scheduleProgressUpdate(operation, started, listener)
                    }
                }
            }
        }
        if (writeFailed) {
            finishFailure(id, operation, listener, GeckoDownloadFailure.Storage)
            return
        }
        synchronized(operation) {
            operation.copying = false
            if (!operation.terminal.get() && operation.restartRequired && operation.received < started.totalBytes) {
                if (!operation.paused) resumeTransfer(id, operation, started, listener)
                return
            }
            if (
                !operation.terminal.get() && operation.etag != null &&
                operation.received < started.totalBytes && (readFailed || result.isSuccess)
            ) {
                if (operation.networkRetries++ == 0) {
                    resumeTransfer(id, operation, started, listener)
                } else {
                    pauseAfterNetworkError(id, operation)
                }
                return
            }
        }
        if (operation.cancelled.get() || result.exceptionOrNull() is DownloadCancelledException) {
            finishFailure(id, operation, listener, GeckoDownloadFailure.Cancelled)
        } else if (
            (result.isFailure && !(operation.restartRequired && operation.received == started.totalBytes)) ||
            (operation.expectedBytes?.let { operation.received != it } == true)
        ) {
            finishFailure(id, operation, listener, GeckoDownloadFailure.Network)
        } else {
            synchronized(operation) {
                if (operation.terminal.get()) return
                runCatching { operation.entry?.commit() }.fold(
                    onSuccess = {
                        if (!operation.terminal.compareAndSet(false, true)) return@fold
                        operations.remove(id, operation)
                        GeckoDownloadForegroundService.end(id)
                        DownloadRuntimeRegistry.completed(id)
                        dispatch { listener.onComplete(operation.received) }
                        operation.entry?.uri?.let { uri ->
                            notifier.complete(
                                transferId = started.id,
                                fileName = started.fileName,
                                mimeType = started.mimeType,
                                uri = uri,
                            )
                        }
                    },
                    onFailure = {
                        finishFailure(id, operation, listener, GeckoDownloadFailure.Storage)
                    },
                )
            }
        }
    }

    private fun scheduleProgressUpdate(
        operation: Operation,
        started: GeckoDownloadTransferStart,
        listener: GeckoDownloadTransferListener,
    ) {
        // Called with the operation lock held, so at most one trailing update exists.
        if (operation.paused || operation.progressUpdateScheduled) return
        val now = SystemClock.elapsedRealtime()
        val delay = operation.lastProgressUpdate + PROGRESS_UPDATE_INTERVAL_MS - now
        if (operation.lastProgressUpdate == 0L || delay <= 0L) {
            publishProgressUpdate(operation, started, listener)
            return
        }
        // The stream may stall after this chunk. Publish its latest real byte count
        // without waiting for another read or bypassing the notification queue.
        operation.progressUpdateScheduled = true
        mainHandler.postDelayed({
            if (operation.terminal.get()) return@postDelayed
            try {
                // Publication can hold the operation lock while committing to storage.
                // Keep the delayed progress update off the main thread as well.
                io.execute {
                    synchronized(operation) {
                        operation.progressUpdateScheduled = false
                        if (!operation.terminal.get() && !operation.paused) {
                            publishProgressUpdate(operation, started, listener, trailing = true)
                        }
                    }
                }
            } catch (_: RejectedExecutionException) {
                // The manager closed while this update was waiting.
            }
        }, delay)
    }

    private fun publishProgressUpdate(
        operation: Operation,
        started: GeckoDownloadTransferStart,
        listener: GeckoDownloadTransferListener,
        trailing: Boolean = false,
    ) {
        operation.lastProgressUpdate = SystemClock.elapsedRealtime()
        val received = operation.received
        mainHandler.post {
            val stillRunning = !trailing || (!operation.terminal.get() && !operation.paused)
            if (stillRunning) listener.onProgress(received, started.totalBytes)
        }
        notifier.progress(started.id)
    }

    private fun pauseAfterNetworkError(id: Int, operation: Operation) {
        operation.paused = true
        operation.restartRequired = true
        GeckoDownloadForegroundService.end(id)
        DownloadRuntimeRegistry.paused(id, true, System.currentTimeMillis())
        notifier.paused(id)
    }

    private fun setPaused(
        id: Int,
        operation: Operation,
        started: GeckoDownloadTransferStart,
        listener: GeckoDownloadTransferListener,
        paused: Boolean,
    ): Boolean = synchronized(operation) {
        if (operation.terminal.get() || operation.paused == paused) return false
        if (!paused && !keepForeground(id, operation, listener)) return false
        operation.paused = paused
        DownloadRuntimeRegistry.paused(id, paused, System.currentTimeMillis())
        notifier.paused(id)
        if (paused) {
            operation.restartRequired = true
            operation.fetchGeneration++
            operation.fetching = false
            runCatching { operation.response?.body?.close() }
            GeckoDownloadForegroundService.end(id)
        } else if (!operation.copying && !operation.fetching) {
            resumeTransfer(id, operation, started, listener)
        }
        true
    }

    @SuppressLint("WrongConstant")
    private fun resumeTransfer(
        id: Int,
        operation: Operation,
        started: GeckoDownloadTransferStart,
        listener: GeckoDownloadTransferListener,
    ) {
        val transfer = checkNotNull(operation.transfer)
        val etag = checkNotNull(operation.etag)
        val offset = operation.received
        operation.fetching = true
        val fetchGeneration = ++operation.fetchGeneration
        val request = WebRequest.Builder(transfer.request.uri)
            .method("GET")
            .cacheMode(transfer.request.cacheMode)
            .beConservative(transfer.request.beConservative)
            .apply {
                transfer.request.referrer?.let(::referrer)
                transfer.request.headers.forEach { (name, value) -> header(name, value) }
                header("Accept-Encoding", "identity")
                header("Range", "bytes=$offset-")
                header("If-Range", etag)
            }.build()
        val flags = transfer.fetchFlags or if (operation.isPrivate) {
            GeckoWebExecutor.FETCH_FLAGS_PRIVATE
        } else {
            GeckoWebExecutor.FETCH_FLAGS_NONE
        }
        dispatch {
            synchronized(operation) {
                if (operation.terminal.get() || operation.paused || operation.fetchGeneration != fetchGeneration) {
                    return@dispatch
                }
            }
            val onFailure = {
                synchronized(operation) {
                    if (!operation.terminal.get() && !operation.paused && operation.fetchGeneration == fetchGeneration) {
                        operation.fetching = false
                        pauseAfterNetworkError(id, operation)
                    }
                }
            }
            runCatching {
                executor.fetch(request, flags).accept(
                    { response ->
                        synchronized(operation) {
                            if (operation.terminal.get() || operation.paused || operation.fetchGeneration != fetchGeneration) {
                                runCatching { response?.body?.close() }
                                return@synchronized
                            }
                            operation.fetching = false
                            if (response == null || response.statusCode in 500..599) {
                                runCatching { response?.body?.close() }
                                pauseAfterNetworkError(id, operation)
                            } else if (
                                response.body == null || response.statusCode != 206 ||
                                response.redirected || response.uri != started.sourceUrl ||
                                response.header("etag") != etag ||
                                !GeckoDownloadResponseRules.matchesResumeContentRange(
                                    response.header("content-range"),
                                    offset = offset,
                                    total = started.totalBytes,
                                ) ||
                                response.header("content-length")?.toLongOrNull() != started.totalBytes - offset ||
                                response.header("content-encoding").let { it != null && !it.equals("identity", ignoreCase = true) }
                            ) {
                                runCatching { response.body?.close() }
                                finishFailure(id, operation, listener, GeckoDownloadFailure.Network)
                            } else {
                                operation.response = response
                                operation.restartRequired = false
                                operation.copying = true
                                io.execute { copy(id, operation, response.body!!, started, listener) }
                            }
                        }
                    },
                    { onFailure() },
                )
            }.onFailure { onFailure() }
        }
    }

    private fun cancel(
        id: Int,
        operation: Operation,
        listener: GeckoDownloadTransferListener?,
        failure: GeckoDownloadFailure = GeckoDownloadFailure.Cancelled,
    ) {
        synchronized(operation) {
            if (!operation.terminal.compareAndSet(false, true)) return
            operation.cancelled.set(true)
            runCatching { operation.response?.body?.close() }
            runCatching { operation.entry?.abort() }
            operations.remove(id, operation)
            GeckoDownloadForegroundService.end(id)
            DownloadRuntimeRegistry.failed(
                id = id,
                cancelled = failure == GeckoDownloadFailure.Cancelled,
                updatedAt = System.currentTimeMillis(),
            )
            if (failure == GeckoDownloadFailure.Cancelled) notifier.cancel(id) else notifier.failed(id)
            listener?.let { target -> dispatch { target.onFailed(failure) } }
        }
    }

    private fun fail(
        id: Int,
        operation: Operation,
        listener: GeckoDownloadTransferListener,
        failure: GeckoDownloadFailure,
    ) {
        synchronized(operation) {
            if (!operation.terminal.compareAndSet(false, true)) return
            operations.remove(id, operation)
            GeckoDownloadForegroundService.end(id)
            DownloadRuntimeRegistry.failed(
                id = id,
                cancelled = failure == GeckoDownloadFailure.Cancelled,
                updatedAt = System.currentTimeMillis(),
            )
            dispatch { listener.onFailed(failure) }
            if (failure == GeckoDownloadFailure.Cancelled) notifier.cancel(id) else notifier.failed(id)
        }
    }

    private fun finishFailure(
        id: Int,
        operation: Operation,
        listener: GeckoDownloadTransferListener,
        failure: GeckoDownloadFailure,
    ) {
        synchronized(operation) {
            if (!operation.terminal.compareAndSet(false, true)) return
            operation.cancelled.set(true)
            runCatching { operation.entry?.abort() }
            operations.remove(id, operation)
            GeckoDownloadForegroundService.end(id)
            DownloadRuntimeRegistry.failed(
                id = id,
                cancelled = failure == GeckoDownloadFailure.Cancelled,
                updatedAt = System.currentTimeMillis(),
            )
            dispatch { listener.onFailed(failure) }
            if (failure == GeckoDownloadFailure.Cancelled) notifier.cancel(id) else notifier.failed(id)
        }
    }

    private fun dispatch(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else mainHandler.post(action)
    }

    private fun WebResponse.header(name: String): String? = headers.entries.firstOrNull {
        (headerName, _) -> headerName.equals(name, ignoreCase = true)
    }?.value

    private class DownloadCancelledException : Exception()

    private companion object {
        const val COPY_BUFFER_BYTES = 32 * 1024
        const val PROGRESS_UPDATE_INTERVAL_MS = 250L
    }
}
