package dev.sk2andy.materialbrowser.data

import android.app.DownloadManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore

/** Reads Candy-owned downloads from both Android download backends without storing browser data. */
internal class DownloadRepository(
    context: Context,
    private val ownerPackageName: String = context.applicationContext.packageName,
) {
    private val applicationContext = context.applicationContext
    private val manager = applicationContext.getSystemService(DownloadManager::class.java)
    private val resolver = applicationContext.contentResolver

    fun snapshot(): List<DownloadEntry> {
        val provenance = DownloadProvenanceStore(applicationContext).snapshot().associateBy(DownloadProvenance::id)
        val indexedMediaIds = mutableSetOf<Long>()
        val systemPaths = mutableSetOf<String>()
        val systemEntries = querySystemDownloads(indexedMediaIds = indexedMediaIds, systemPaths = systemPaths)
        val mediaEntries = queryMediaStoreDownloads(systemPaths).filterNot { it.id in indexedMediaIds }
        return (DownloadRuntimeRegistry.snapshot() + systemEntries + mediaEntries)
            .distinctBy(DownloadEntry::id)
            .map { entry ->
                entry.copy(sourceProfileId = provenance[entry.id]?.takeIf { it.name == entry.name }?.profileId)
            }
            .sortedWith(
                compareByDescending(DownloadEntry::lastModified).thenByDescending(DownloadEntry::id),
            )
    }

    fun clear(entries: Collection<DownloadEntry>): Boolean = runCatching {
        val ids = DownloadHistoryRules.clearableTerminalIds(entries.toList())
        val systemIds = ids.filter { id -> id >= 0L }
        var removedAll = systemIds.isEmpty() ||
            manager.remove(*systemIds.toLongArray()) == systemIds.size
        entries.filter { it.id in ids && it.id < 0L && !DownloadRuntimeRegistry.isRuntimeId(it.id) }
            .distinctBy { it.id to it.mediaStoreVolumeName }
            .forEach { entry ->
                val runtimeEntryExists = DownloadRuntimeRegistry.containsEntryId(entry.id)
                val removed = runCatching { resolver.delete(mediaStoreUri(entry), null, null) }.getOrDefault(0)
                removedAll = removedAll && (removed > 0 || runtimeEntryExists)
            }
        DownloadRuntimeRegistry.clear(ids)
        removedAll
    }.getOrDefault(false)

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
    ): List<DownloadEntry> = runCatching {
        val query = DownloadManager.Query()
        if (id != null) query.setFilterById(id)
        manager.query(query)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    cursor.systemDownload()?.let { entry ->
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

    private fun queryMediaStoreDownloads(systemPaths: Set<String>): List<DownloadEntry> = runCatching {
        resolver.query(
            MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL),
            MEDIA_PROJECTION,
            null,
            null,
            "${MediaStore.Downloads.DATE_MODIFIED} DESC",
        )?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    if (cursor.string(MediaStore.Downloads.DATA) !in systemPaths) {
                        cursor.mediaStoreDownload()?.let(::add)
                    }
                }
            }
        }.orEmpty()
    }.getOrDefault(emptyList())

    private fun Cursor.systemDownload(): DownloadEntry? {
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
        )
    }

    private fun Cursor.mediaStoreDownload(): DownloadEntry? {
        val owner = string(MediaStore.Downloads.OWNER_PACKAGE_NAME)
        if (owner != ownerPackageName) return null
        val mediaId = long(MediaStore.Downloads._ID) ?: return null
        val name = string(MediaStore.Downloads.DISPLAY_NAME)
            ?.takeIf(String::isNotBlank)
            ?.take(MAX_NAME_CHARS)
            ?: return null
        val bytes = long(MediaStore.Downloads.SIZE)?.coerceAtLeast(0L) ?: 0L
        val pending = int(MediaStore.Downloads.IS_PENDING) == 1
        val modifiedSeconds = long(MediaStore.Downloads.DATE_MODIFIED)?.coerceAtLeast(0L) ?: 0L
        return DownloadEntry(
            id = DownloadEntryIds.encodeMediaStoreId(mediaId),
            name = name,
            source = "",
            status = if (pending) DownloadStatus.Cancelled else DownloadStatus.Successful,
            bytes = bytes,
            total = if (pending) -1L else bytes,
            lastModified = modifiedSeconds * MILLIS_PER_SECOND,
            mime = string(MediaStore.Downloads.MIME_TYPE).orEmpty().take(MAX_MIME_CHARS),
            mediaStoreVolumeName = string(MediaStore.Downloads.VOLUME_NAME),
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

    }
}
