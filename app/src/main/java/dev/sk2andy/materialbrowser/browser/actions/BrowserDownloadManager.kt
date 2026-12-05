package dev.sk2andy.materialbrowser.browser.actions

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.data.BrowserDownloadRequest
import dev.sk2andy.materialbrowser.data.BrowserDownloadRequestFactory
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.DownloadStorage
import dev.sk2andy.materialbrowser.data.DownloadProvenanceStore

class BrowserDownloadManager(context: Context) {
    private val applicationContext = context.applicationContext
    private val settingsStore = BrowserSessionStore(applicationContext)
    private val storage = DownloadStorage(applicationContext)

    fun enqueue(request: BrowserDownloadRequest): DownloadActionResult {
        val safeRequest = BrowserDownloadRequestFactory.create(
            url = request.url,
            contentDisposition = "attachment; filename=\"${request.fileName}\"",
            mimeType = request.mimeType,
            userAgent = request.userAgent,
            cookies = request.cookies,
            referrer = request.referrer,
        ) ?: return DownloadActionResult.Failed(
            applicationContext.getString(R.string.error_download_invalid_address),
        )

        return runCatching {
            val platformRequest = DownloadManager.Request(Uri.parse(safeRequest.url))
                .setMimeType(safeRequest.mimeType)
                .setTitle(safeRequest.fileName)
                .setDescription(
                    Uri.parse(safeRequest.url).host
                        ?: applicationContext.getString(R.string.download_notification_description),
                )
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            storage.configureDownloadManagerDestination(
                platformRequest,
                settingsStore.loadDownloadSettings(),
                safeRequest.fileName,
            )
            safeRequest.userAgent?.let { platformRequest.addRequestHeader("User-Agent", it) }
            safeRequest.cookies?.let { platformRequest.addRequestHeader("Cookie", it) }
            safeRequest.referrer?.let { platformRequest.addRequestHeader("Referer", it) }
            val manager = applicationContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = manager.enqueue(platformRequest)
            DownloadProvenanceStore(applicationContext).record(id, safeRequest.fileName, request.sourceProfileId, request.isPrivate)
            DownloadActionResult.Enqueued(id, safeRequest.fileName)
        }.getOrElse { failure ->
            DownloadActionResult.Failed(
                applicationContext.getString(
                    if (failure is DownloadStorage.Unavailable) R.string.error_download_storage_unavailable
                    else R.string.error_download_start_failed,
                ),
            )
        }
    }
}
