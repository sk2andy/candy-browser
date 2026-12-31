package dev.sk2andy.materialbrowser.data

import android.app.DownloadManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore

/** Reads Candy-owned downloads from both Android backends and applies list-only history exclusions. */
internal class DownloadRepository(
    context: Context,
    private val ownerPackageName: String = context.applicationContext.packageName,
) {
    private val applicationContext = context.applicationContext
    private val manager = applicationContext.getSystemService(DownloadManager::class.java)
    private val resolver = applicationContext.contentResolver

    private val visibility = DownloadHistoryVisibilityStore(applicationContext)

    fun snapshot(includeHistoryIdentity: Boolean = false): List<DownloadEntry> {
        val provenance = DownloadProvenanceStore(applicationContext).snapshot().associateBy(DownloadProvenance::id)
        val indexedMediaIds = mutableSetOf<Long>()
        val systemPaths = mutableSetOf<String>()
        val systemEntries = querySystemDownloads(
            indexedMediaIds = indexedMediaIds,
            systemPaths = systemPaths,
            includeHistoryIdentity = includeHistoryIdentity,
        )
        val mediaEntries = queryMediaStoreDownloads(systemPaths, includeHistoryIdentity).filterNot { it.id in indexedMediaIds }
        return (DownloadRuntimeRegistry.snapshot() + systemEntries + mediaEntries)
            .distinctBy(DownloadEntry::id)
            .map { entry ->
                entry.copy(sourceProfileId = provenance[entry.id]?.takeIf { it.name == entry.name }?.profileId)
            }
            .sortedWith(
                compareByDescending(DownloadEntry::lastModified).thenByDescending(DownloadEntry::id),
            )
    }

    /** Hide only history rows; document picker and duplicate lookup continue using snapshot(). */
    fun historySnapshot(): List<DownloadEntry> {
        val hidden = visibility.hidden()
        return snapshot(includeHistoryIdentity = true).filterNot { entry ->
            entry.status.isTerminal && entry.historyKey in hidden
        }
    }

    fun removeFromHistory(entries: Collection<DownloadEntry>): Boolean = runCatching {
        val current = matchingHistoryEntries(entries)
        if (current.size != entries.size) return false
        val providerKeys = current.mapNotNull(DownloadEntry::historyKey).toSet()
        val runtime = current.filter { it.historyKey == null }
        if (runtime.any { entry -> !isTerminalRuntime(entry) }) return false
        if (!visibility.hide(providerKeys)) return false
        runtime.map { DownloadRuntimeRegistry.clearTerminal(it) }.all { it }
    }.getOrDefault(false)

    /** Explicit file deletion. Reject changed or active rows rather than trusting a stale ID. */
    fun deleteFiles(entries: Collection<DownloadEntry>): Boolean = runCatching {
        val current = matchingHistoryEntries(entries)
        if (current.size != entries.size) return false
        current.map { entry ->
            when {
                entry.historyKey == null -> DownloadRuntimeRegistry.clearTerminal(entry)
                entry.id >= 0L -> {
                    // DownloadManager has no conditional delete API. Recheck the terminal row immediately before removing.
                    val latest = querySystemDownloads(entry.id, includeHistoryIdentity = true).singleOrNull()
                    latest?.matchesHistorySelection(entry) == true && manager.remove(entry.id) == 1
                }
                else -> deleteMediaStoreFile(entry)
            }
        }.all { it }
    }.getOrDefault(false)

    private fun matchingHistoryEntries(entries: Collection<DownloadEntry>): List<DownloadEntry> {
        val currentById = historySnapshot().groupBy { it.id to it.mediaStoreVolumeName }
        return entries.mapNotNull { selected ->
            currentById[selected.id to selected.mediaStoreVolumeName]?.singleOrNull { it.matchesHistorySelection(selected) }
        }.distinct()
    }

    private fun isTerminalRuntime(entry: DownloadEntry): Boolean = DownloadRuntimeRegistry.snapshot()
        .any { it.matchesHistorySelection(entry) }

    private fun deleteMediaStoreFile(entry: DownloadEntry): Boolean {
        val added = entry.mediaStoreGenerationAdded ?: return false
        val modified = entry.mediaStoreGenerationModified ?: return false
        val volume = entry.mediaStoreVolumeName ?: return false
        // The generation check protects against another app modifying/replacing a row after the snapshot.
        val exactUri = mediaStoreUri(entry)
        val latest = queryMediaStoreDownloads(emptySet(), includeHistoryIdentity = true, uri = exactUri)
            .singleOrNull { it.id == entry.id && it.mediaStoreVolumeName == volume }
        if (latest?.matchesHistorySelection(entry) != true) return false
        return resolver.delete(
            exactUri,
            "${MediaStore.Downloads.GENERATION_ADDED} = ? AND ${MediaStore.Downloads.GENERATION_MODIFIED} = ? AND " +
                "${MediaStore.Downloads.OWNER_PACKAGE_NAME} = ? AND ${MediaStore.Downloads.IS_PENDING} = 0",
            arrayOf(added.toString(), modified.toString(), ownerPackageName),
        ) == 1
    }

    fun contentUri(entry: DownloadEntry): Uri? = when {
        entry.status != DownloadStatus.Successful -> null
        entry.id >= 0L -> manager.getUriForDownloadedFile(entry.id)
        else -> mediaStoreUri(entry)
    }

    fun existingDownload(request: BrowserDownloadRequest): ExistingDownload? =
        DownloadDuplicateRules.candidates(snapshot(), request).firstNotNullOfOrNull { entry ->
            runCatching {
                val uri = contentUri(entry) ?: return@runCatching null
                resolver.openFileDescriptor(uri, "r")?.use {
                    ExistingDownload(uri, entry.name, entry.mime)
                }
            }.getOrNull()
        }

    fun cancel(entry: DownloadEntry): Boolean = runCatching {
        val current = snapshot().firstOrNull { it.id == entry.id && it.status.isActive }
            ?: return false
        if (current.id >= 0L) manager.remove(current.id) == 1
        else DownloadRuntimeRegistry.cancel(current.id)
    }.getOrDefault(false)

    fun togglePause(entry: DownloadEntry): Boolean = runCatching {
        DownloadRuntimeRegistry.togglePause(entry.id)
    }.getOrDefault(false)

    fun completedSystemDownload(id: Long): DownloadEntry? = querySystemDownloads(id)
        .firstOrNull { it.status == DownloadStatus.Successful }

    private fun querySystemDownloads(
        id: Long? = null,
        indexedMediaIds: MutableSet<Long>? = null,
        systemPaths: MutableSet<String>? = null,
        includeHistoryIdentity: Boolean = false,
    ): List<DownloadEntry> = runCatching {
        val query = DownloadManager.Query()
        if (id != null) query.setFilterById(id)
        manager.query(query)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    cursor.systemDownload(includeHistoryIdentity)?.let { entry ->
                        add(entry)
                        cursor.string(DownloadManager.COLUMN_LOCAL_URI)?.let(Uri::parse)?.let { uri ->
                            if (uri.scheme == ContentResolver.SCHEME_FILE) uri.path?.let { systemPaths?.add(it) }
                        }
                        cursor.string(DownloadManager.COLUMN_MEDIAPROVIDER_URI)?.let(Uri::parse)?.let { uri ->
                            if (uri.scheme == ContentResolver.SCHEME_CONTENT && uri.authority == MediaStore.AUTHORITY &&
                                uri.pathSegments.size == 3 && uri.pathSegments[0] != MediaStore.VOLUME_INTERNAL &&
                                uri.pathSegments[1] in listOf("file", "downloads")
                            ) {
                                uri.lastPathSegment?.toLongOrNull()?.takeIf { it >= 0L }?.let { mediaId ->
                                    indexedMediaIds?.add(DownloadEntryIds.encodeMediaStoreId(mediaId))
                                }
                            }
                        }
                    }
                }
            }
        }.orEmpty()
    }.getOrDefault(emptyList())

    private fun queryMediaStoreDownloads(
        systemPaths: Set<String>,
        includeHistoryIdentity: Boolean = false,
        uri: Uri = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL),
    ): List<DownloadEntry> = runCatching {
        val versions = mutableMapOf<String, String?>()
        val query: (Array<String>) -> Cursor? = { projection ->
            resolver.query(uri, projection, null, null, "${MediaStore.Downloads.DATE_MODIFIED} DESC")
        }
        val cursor = if (includeHistoryIdentity) {
            // Some providers may not expose generation metadata; keep rows openable but reject unsafe removal.
            runCatching { query(HISTORY_MEDIA_PROJECTION) }.getOrNull() ?: query(MEDIA_PROJECTION)
        } else query(MEDIA_PROJECTION)
        cursor?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    if (cursor.string(MediaStore.Downloads.DATA) !in systemPaths) {
                        val volume = cursor.string(MediaStore.Downloads.VOLUME_NAME)
                        val version = if (includeHistoryIdentity && volume != null) {
                            if (volume !in versions) versions[volume] = runCatching {
                                MediaStore.getVersion(applicationContext, volume)
                            }.getOrNull()
                            versions[volume]
                        } else null
                        cursor.mediaStoreDownload(version)?.let(::add)
                    }
                }
            }
        }.orEmpty()
    }.getOrDefault(emptyList())

    private fun Cursor.systemDownload(includeHistoryIdentity: Boolean): DownloadEntry? {
        val id = long(DownloadManager.COLUMN_ID) ?: return null
        val source = string(DownloadManager.COLUMN_URI).orEmpty().take(MAX_SOURCE_CHARS)
        val name = string(DownloadManager.COLUMN_TITLE)
            ?.takeIf(String::isNotBlank)
            ?.take(MAX_NAME_CHARS)
            ?: Uri.parse(source).lastPathSegment?.take(MAX_NAME_CHARS)
            ?: return null
        val status = when (int(DownloadManager.COLUMN_STATUS)) {
            DownloadManager.STATUS_PENDING -> DownloadStatus.Pending
            DownloadManager.STATUS_RUNNING -> DownloadStatus.Running
            DownloadManager.STATUS_PAUSED -> DownloadStatus.Paused
            DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.Successful
            DownloadManager.STATUS_FAILED -> DownloadStatus.Failed
            else -> DownloadStatus.Cancelled
        }
        return DownloadEntry(
            id = id,
            name = name,
            source = source,
            status = status,
            bytes = long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)?.coerceAtLeast(0L) ?: 0L,
            total = long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES) ?: -1L,
            lastModified = long(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP)?.coerceAtLeast(0L)
                ?: 0L,
            mime = string(DownloadManager.COLUMN_MEDIA_TYPE).orEmpty().take(MAX_MIME_CHARS),
            historyKey = if (includeHistoryIdentity && status.isTerminal) downloadHistoryKey(
                "manager", id.toString(), string(DownloadManager.COLUMN_URI), string(DownloadManager.COLUMN_TITLE),
                string(DownloadManager.COLUMN_LOCAL_URI),
                string(DownloadManager.COLUMN_MEDIA_TYPE), status.name, string(DownloadManager.COLUMN_REASON),
                string(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR), string(DownloadManager.COLUMN_TOTAL_SIZE_BYTES),
                string(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP),
            ) else null,
        )
    }

    private fun Cursor.mediaStoreDownload(version: String?): DownloadEntry? {
        val owner = string(MediaStore.Downloads.OWNER_PACKAGE_NAME)
        if (owner != ownerPackageName) return null
        val mediaId = long(MediaStore.Downloads._ID) ?: return null
        val name = string(MediaStore.Downloads.DISPLAY_NAME)
            ?.takeIf(String::isNotBlank)
            ?.take(MAX_NAME_CHARS)
            ?: return null
        val bytes = long(MediaStore.Downloads.SIZE)?.coerceAtLeast(0L) ?: 0L
        // The runtime registry owns incomplete transfers, including on devices exposing pending rows.
        if (int(MediaStore.Downloads.IS_PENDING) == 1) return null
        val modifiedSeconds = long(MediaStore.Downloads.DATE_MODIFIED)?.coerceAtLeast(0L) ?: 0L
        val volume = string(MediaStore.Downloads.VOLUME_NAME)
        val added = long(MediaStore.Downloads.GENERATION_ADDED)
        val changed = long(MediaStore.Downloads.GENERATION_MODIFIED)
        return DownloadEntry(
            id = DownloadEntryIds.encodeMediaStoreId(mediaId),
            name = name,
            source = "",
            status = DownloadStatus.Successful,
            bytes = bytes,
            total = bytes,
            lastModified = modifiedSeconds * MILLIS_PER_SECOND,
            mime = string(MediaStore.Downloads.MIME_TYPE).orEmpty().take(MAX_MIME_CHARS),
            mediaStoreVolumeName = volume,
            historyKey = if (version != null && volume != null && added != null && changed != null) downloadHistoryKey(
                "media", volume, version, mediaId.toString(), added.toString(), changed.toString(), owner,
            ) else null,
            mediaStoreGenerationAdded = added.takeIf { version != null },
            mediaStoreGenerationModified = changed.takeIf { version != null },
        )
    }

    private fun Cursor.string(column: String): String? = getColumnIndex(column)
        .takeIf { index -> index >= 0 && !isNull(index) }
        ?.let(::getString)

    private fun Cursor.long(column: String): Long? = getColumnIndex(column)
        .takeIf { index -> index >= 0 && !isNull(index) }
        ?.let(::getLong)

    private fun Cursor.int(column: String): Int? = getColumnIndex(column)
        .takeIf { index -> index >= 0 && !isNull(index) }
        ?.let(::getInt)

    private fun mediaStoreUri(entry: DownloadEntry): Uri = ContentUris.withAppendedId(
        entry.mediaStoreVolumeName?.let { MediaStore.Downloads.getContentUri(it) }
            ?: MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        DownloadEntryIds.decodeMediaStoreId(entry.id),
    )

    private companion object {
        const val MAX_NAME_CHARS = 256
        const val MAX_SOURCE_CHARS = 2_048
        const val MAX_MIME_CHARS = 128
        const val MILLIS_PER_SECOND = 1_000L

        val MEDIA_PROJECTION = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.MIME_TYPE,
            MediaStore.Downloads.SIZE,
            MediaStore.Downloads.DATE_MODIFIED,
            MediaStore.Downloads.IS_PENDING,
            MediaStore.Downloads.OWNER_PACKAGE_NAME,
            MediaStore.Downloads.DATA,
            MediaStore.Downloads.VOLUME_NAME,
        )
        val HISTORY_MEDIA_PROJECTION = MEDIA_PROJECTION + arrayOf(
            MediaStore.Downloads.GENERATION_ADDED,
            MediaStore.Downloads.GENERATION_MODIFIED,
        )

    }
}
