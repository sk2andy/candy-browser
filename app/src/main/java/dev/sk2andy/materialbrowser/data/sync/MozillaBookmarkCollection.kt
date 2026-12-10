package dev.sk2andy.materialbrowser.data.sync

import android.util.AtomicFile
import dev.sk2andy.materialbrowser.browser.integration.BrowserUriPolicy
import dev.sk2andy.materialbrowser.data.BrowsingFavoritesRules
import dev.sk2andy.materialbrowser.data.FavoriteEntry
import dev.sk2andy.materialbrowser.data.FavoriteFolder
import dev.sk2andy.materialbrowser.data.FavoriteLibrary
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import mozilla.appservices.places.BookmarkRoot
import mozilla.appservices.places.uniffi.PlacesApi
import mozilla.appservices.places.uniffi.PlacesConnection
import mozilla.appservices.places.uniffi.ConnectionType
import mozilla.appservices.places.uniffi.BookmarkUpdateInfo
import mozilla.appservices.places.uniffi.placesApiNew
import mozilla.appservices.places.uniffi.BookmarkItem
import mozilla.appservices.places.uniffi.BookmarkPosition
import mozilla.appservices.places.uniffi.InsertableBookmark
import mozilla.appservices.places.uniffi.InsertableBookmarkFolder
import mozilla.appservices.places.uniffi.InsertableBookmarkItem

/** Native Firefox collection, isolated from Candy's bounded and URL-deduplicated Favorites. */
internal class MozillaBookmarkCollection(
    baseDirectory: File,
    accountUid: String,
    profileId: String,
) : AutoCloseable {
    private val profileKey = sha256(profileId)
    private val directory = File(baseDirectory, sha256(accountUid) + "-" + profileKey)
    private val importReceipt = AtomicFile(directory.resolve("candy-favorites-copied"))
    private val syncState = AtomicFile(directory.resolve("mozilla-bookmark-sync-state"))
    private val api: PlacesApi
    private val writer: PlacesConnection
    private var closed = false

    init {
        require(accountUid.isNotBlank() && profileId.isNotBlank())
        check(directory.isDirectory || directory.mkdirs()) { "Unable to initialize the bookmark store" }
        api = placesApiNew(directory.resolve("places.sqlite").canonicalPath)
        writer = try {
            api.newConnection(ConnectionType.READ_WRITE)
        } catch (error: Exception) {
            api.close()
            throw error
        }
    }

    internal fun registerWithSyncManager() = api.registerWithSyncManager()

    internal fun readSyncState(): String = syncState.takeIf { it.baseFile.exists() }?.readFully()
        ?.toString(Charsets.UTF_8).orEmpty()

    internal fun saveSyncState(value: String) {
        syncState.write { it.write(value.toByteArray(Charsets.UTF_8)) }
    }

    @Synchronized
    fun read(): MozillaPlacesBookmarkSnapshot.Snapshot? =
        (writer.bookmarksGetTree(BookmarkRoot.Root.id) as? BookmarkItem.Folder)
            ?.let(MozillaPlacesBookmarkSnapshot::decode)

    /**
     * Copies the local Favorites tree at most once without modifying that tree, unrelated Firefox
     * entries, or a previous copy. The native insert is transactional; a retry checks its stable GUID.
     */
    @Synchronized
    fun copyFavoritesOnce(source: FavoriteLibrary, installationId: String, folderTitle: String): Boolean {
        require(installationId.isNotBlank() && folderTitle.isNotBlank())
        if (importReceipt.baseFile.isFile || source.entries.isEmpty()) return false
        if (BrowsingFavoritesRules.normalizeLibrary(source) != source) return false
        val copyKey = "$installationId:$profileKey"
        val rootGuid = bookmarkGuid(copyKey, "root")
        when (getBookmark(rootGuid)) {
            null -> {
                val tree = copyTree(source, copyKey, rootGuid, folderTitle)
                check(writer.bookmarksInsert(InsertableBookmarkItem.Folder(tree)) == rootGuid) { "Unexpected root bookmark identity" }
                check(getBookmark(rootGuid) is BookmarkItem.Folder) { "Bookmark copy could not be verified" }
            }
            is BookmarkItem.Folder -> Unit
            else -> error("Candy bookmark root collides with a different item")
        }
        importReceipt.write { it.write(1) }
        return true
    }

    @Synchronized
    fun addBookmark(parentId: String, title: String, url: String): String? {
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return null
        val safeTitle = title.trim().ifEmpty { safeUrl }
        if (!canContainBookmarks(getBookmark(parentId))) return null
        return writer.bookmarksInsert(InsertableBookmarkItem.Bookmark(InsertableBookmark(
            parentGuid = parentId,
            position = BookmarkPosition.Append,
            url = safeUrl,
            title = safeTitle,
        )))
    }

    @Synchronized
    fun addFolder(parentId: String, title: String): String? {
        if (title.isBlank()) return null
        if (!canContainBookmarks(getBookmark(parentId))) return null
        return writer.bookmarksInsert(InsertableBookmarkItem.Folder(InsertableBookmarkFolder(
            parentGuid = parentId,
            position = BookmarkPosition.Append,
            title = title.trim(),
            children = emptyList(),
        )))
    }

    @Synchronized
    fun rename(id: String, title: String): Boolean {
        if (title.isBlank() || id in immutableRoots) return false
        when (getBookmark(id)) {
            is BookmarkItem.Bookmark, is BookmarkItem.Folder -> Unit
            else -> return false
        }
        writer.bookmarksUpdate(BookmarkUpdateInfo(guid = id, title = title.trim(), url = null, parentGuid = null, position = null))
        return true
    }

    @Synchronized
    fun move(id: String, parentId: String, position: UInt? = null): Boolean {
        if (id in immutableRoots || id == parentId) return false
        if (!canContainBookmarks(getBookmark(parentId))) return false
        when (getBookmark(id)) {
            is BookmarkItem.Bookmark, is BookmarkItem.Folder -> Unit
            else -> return false
        }
        val seen = hashSetOf(id)
        var ancestor: String? = parentId
        while (ancestor != null) {
            if (!seen.add(ancestor)) return false
            val folder = getBookmark(ancestor) as? BookmarkItem.Folder ?: return false
            ancestor = folder.f.parentGuid
        }
        writer.bookmarksUpdate(BookmarkUpdateInfo(guid = id, parentGuid = parentId, position = position, title = null, url = null))
        return true
    }

    @Synchronized
    fun editBookmark(id: String, title: String, url: String): Boolean {
        val safeUrl = BrowserUriPolicy.normalizeHttpUrl(url) ?: return false
        if (getBookmark(id) !is BookmarkItem.Bookmark) return false
        writer.bookmarksUpdate(BookmarkUpdateInfo(guid = id, title = title.trim().ifEmpty { safeUrl }, url = safeUrl, parentGuid = null, position = null))
        return true
    }

    /** Never implicitly delete descendants, including separators not displayed by Candy. */
    @Synchronized
    fun deleteEntry(id: String): Boolean {
        if (id in immutableRoots) return false
        when (val item = writer.bookmarksGetTree(id)) {
            is BookmarkItem.Bookmark -> Unit
            is BookmarkItem.Folder -> if (item.f.childNodes?.isEmpty() != true) return false
            else -> return false
        }
        return writer.bookmarksDelete(id)
    }

    private fun getBookmark(id: String): BookmarkItem? = writer.bookmarksGetByGuid(id, false)

    private fun canContainBookmarks(item: BookmarkItem?): Boolean =
        item is BookmarkItem.Folder && item.f.guid != BookmarkRoot.Root.id

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        // Close both native handles before a subsequent operation can reopen the same binding.
        try {
            writer.close()
        } finally {
            api.close()
        }
    }

    private fun copyTree(
        source: FavoriteLibrary,
        installationId: String,
        rootGuid: String,
        rootTitle: String,
    ): InsertableBookmarkFolder {
        val byParent = source.entries.groupBy { it.parentFolderId }
        fun children(parentId: String?, parentGuid: String, depth: Int): List<InsertableBookmarkItem> {
            check(depth <= 256) { "The Favorites tree is too deeply nested" }
            return byParent[parentId].orEmpty().map { entry ->
                val guid = bookmarkGuid(installationId, "entry:${entry.id}")
                when (entry) {
                    is FavoriteFolder -> InsertableBookmarkItem.Folder(InsertableBookmarkFolder(
                        guid = guid,
                        parentGuid = parentGuid,
                        position = BookmarkPosition.Append,
                        title = entry.title,
                        children = children(entry.id, guid, depth + 1),
                    ))
                    is FavoriteEntry -> InsertableBookmarkItem.Bookmark(InsertableBookmark(
                        guid = guid,
                        parentGuid = parentGuid,
                        position = BookmarkPosition.Append,
                        title = entry.title,
                        url = entry.url,
                        dateAdded = entry.addedAt.takeIf { it > 0 },
                    ))
                }
            }
        }
        return InsertableBookmarkFolder(
            guid = rootGuid,
            parentGuid = BookmarkRoot.Mobile.id,
            position = BookmarkPosition.Append,
            title = rootTitle,
            children = children(null, rootGuid, 0),
        )
    }

    private fun AtomicFile.write(writeBytes: (java.io.FileOutputStream) -> Unit) {
        val stream = startWrite()
        try {
            writeBytes(stream)
            finishWrite(stream)
        } catch (error: Exception) {
            failWrite(stream)
            throw error
        }
    }

    private companion object {
        val immutableRoots = BookmarkRoot.entries.mapTo(hashSetOf()) { it.id }

        fun sha256(value: String): String = digest(value).joinToString("") { "%02x".format(it) }

        fun bookmarkGuid(installationId: String, id: String): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(digest("$installationId\u0000$id").copyOf(9))

        fun digest(value: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
    }
}
