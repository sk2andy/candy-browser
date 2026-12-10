package dev.sk2andy.materialbrowser.data.sync

import mozilla.appservices.places.BookmarkRoot
import mozilla.appservices.places.PlacesReaderConnection
import mozilla.appservices.places.uniffi.BookmarkItem

/** Reads a complete snapshot from the native Places cache without touching its sync state. */
internal object MozillaPlacesBookmarkSnapshot {
    data class Node(val id: String, val parentId: String?, val title: String, val url: String? = null)

    data class Snapshot(
        val nodes: List<Node>,
        val separatorIds: Set<String>,
    )

    fun read(reader: PlacesReaderConnection): Snapshot? =
        (reader.getBookmarksTree(BookmarkRoot.Root.id, true) as? BookmarkItem.Folder)?.let(::decode)

    fun decode(root: BookmarkItem.Folder): Snapshot? {
        if (root.f.guid != BookmarkRoot.Root.id) return null
        val nodes = mutableListOf<Node>()
        val separators = mutableSetOf<String>()
        val seen = hashSetOf(root.f.guid)
        val pending = ArrayDeque<Pair<String, BookmarkItem>>()
        if (!enqueueChildren(root, pending)) return null

        while (pending.isNotEmpty()) {
            val (parent, item) = pending.removeLast()
            when (item) {
                is BookmarkItem.Bookmark -> {
                    val bookmark = item.b
                    if (bookmark.parentGuid != parent || !seen.add(bookmark.guid)) return null
                    nodes.add(Node(bookmark.guid, parent, bookmark.title.orEmpty(), bookmark.url))
                }
                is BookmarkItem.Folder -> {
                    val folder = item.f
                    if (folder.parentGuid != parent || !seen.add(folder.guid)) return null
                    nodes.add(Node(
                        folder.guid,
                        parent.takeUnless { it == BookmarkRoot.Root.id },
                        folder.title.orEmpty(),
                    ))
                    if (!enqueueChildren(item, pending)) return null
                }
                is BookmarkItem.Separator -> {
                    val separator = item.s
                    if (separator.parentGuid != parent || !seen.add(separator.guid)) return null
                    separators.add(separator.guid)
                }
            }
        }
        // Firefox's special roots are required for writes; a root set missing from the snapshot
        // is not equivalent to an empty bookmark library.
        val expectedRoots = BookmarkRoot.entries.filter { it != BookmarkRoot.Root }.map { it.id }.toSet()
        if (nodes.filter { it.parentId == null }.map { it.id }.toSet() != expectedRoots) return null
        return Snapshot(nodes, separators)
    }

    private fun enqueueChildren(
        folder: BookmarkItem.Folder,
        pending: ArrayDeque<Pair<String, BookmarkItem>>,
    ): Boolean {
        val children = folder.f.childNodes ?: return false
        if (children.map(::guid) != folder.f.childGuids) return false
        children.asReversed().forEach { pending.addLast(folder.f.guid to it) }
        return true
    }

    private fun guid(item: BookmarkItem): String = when (item) {
        is BookmarkItem.Bookmark -> item.b.guid
        is BookmarkItem.Folder -> item.f.guid
        is BookmarkItem.Separator -> item.s.guid
    }
}
