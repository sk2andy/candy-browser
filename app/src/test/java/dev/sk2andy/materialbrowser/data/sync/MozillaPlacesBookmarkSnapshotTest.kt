package dev.sk2andy.materialbrowser.data.sync

import mozilla.appservices.places.BookmarkRoot
import mozilla.appservices.places.uniffi.BookmarkData
import mozilla.appservices.places.uniffi.BookmarkFolder
import mozilla.appservices.places.uniffi.BookmarkItem
import mozilla.appservices.places.uniffi.BookmarkSeparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MozillaPlacesBookmarkSnapshotTest {
    @Test
    fun keepsNativeRootsAndSeparatorsOutsideTheManagedBookmarks() {
        val menu = BookmarkRoot.Menu.id
        val snapshot = MozillaPlacesBookmarkSnapshot.decode(root(listOf(
            BookmarkItem.Bookmark(BookmarkData("bookmark____", menu, 0u, 1, 1, "https://example.com/", "Example")),
            BookmarkItem.Separator(BookmarkSeparator("separator___", 1, 1, menu, 1u)),
        )))
        assertEquals(5, snapshot?.nodes?.size)
        assertEquals(menu, snapshot?.nodes?.single { it.id == "bookmark____" }?.parentId)
        assertEquals(setOf("separator___"), snapshot?.separatorIds)
    }

    @Test
    fun rejectsMissingNativeRootAndPartialChildrenRatherThanInferringDeletes() {
        val valid = root(emptyList())
        val cut = BookmarkItem.Folder(valid.f.copy(childNodes = valid.f.childNodes?.dropLast(1)))
        assertNull(MozillaPlacesBookmarkSnapshot.decode(cut))
        assertNull(MozillaPlacesBookmarkSnapshot.decode(BookmarkItem.Folder(valid.f.copy(
            childNodes = emptyList(),
            childGuids = emptyList(),
        ))))
    }

    private fun root(menuChildren: List<BookmarkItem>): BookmarkItem.Folder {
        val id = BookmarkRoot.Root.id
        val roots = BookmarkRoot.entries.filter { it != BookmarkRoot.Root }
        return folder(id, null, roots.map { it.id }, roots.map { root ->
            val children = if (root == BookmarkRoot.Menu) menuChildren else emptyList()
            folder(root.id, id, children.map {
                when (it) {
                    is BookmarkItem.Bookmark -> it.b.guid
                    is BookmarkItem.Separator -> it.s.guid
                    is BookmarkItem.Folder -> it.f.guid
                }
            }, children)
        })
    }

    private fun folder(
        id: String,
        parent: String?,
        ids: List<String>,
        children: List<BookmarkItem>,
    ) = BookmarkItem.Folder(BookmarkFolder(id, 1, 1, parent, 0u, id, ids, children))
}
