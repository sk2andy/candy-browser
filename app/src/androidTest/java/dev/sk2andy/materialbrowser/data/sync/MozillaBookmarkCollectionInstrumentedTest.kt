package dev.sk2andy.materialbrowser.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.data.FavoriteEntry
import dev.sk2andy.materialbrowser.data.FavoriteFolder
import dev.sk2andy.materialbrowser.data.FavoriteLibrary
import java.nio.file.Files
import mozilla.appservices.places.BookmarkRoot
import mozilla.components.support.AppServicesInitializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MozillaBookmarkCollectionInstrumentedTest {
    @Test
    fun nativeTreeKeepsMoreThan100EntriesAndDuplicatesAcrossFolders() = withFixture { directory ->
        MozillaBookmarkCollection(directory, "account", "profile").use { collection ->
            val left = requireNotNull(collection.addFolder(BookmarkRoot.Mobile.id, "Left"))
            val right = requireNotNull(collection.addFolder(BookmarkRoot.Mobile.id, "Right"))
            repeat(101) { i ->
                requireNotNull(collection.addBookmark(left, "Bookmark $i", "https://example.com/$i"))
            }
            val duplicate = requireNotNull(collection.addBookmark(right, "Bookmark 100", "https://example.com/100"))
            val all = requireNotNull(collection.read()).nodes
            val leftSentinel = all.single { it.parentId == left && it.url == "https://example.com/100" }
            assertNotEquals(leftSentinel.id, duplicate)
            assertEquals(102, all.count { it.url != null })
            assertTrue(collection.move(leftSentinel.id, right, 0u))
            assertTrue(collection.editBookmark(duplicate, "Renamed", "https://example.com/new"))
            assertTrue(collection.deleteEntry(leftSentinel.id))
            assertFalse(collection.deleteEntry(right))
            assertFalse(collection.deleteEntry(BookmarkRoot.Mobile.id))
            val empty = requireNotNull(collection.addFolder(right, "Empty"))
            assertTrue(collection.deleteEntry(empty))
            assertFalse(collection.move(right, right))
            assertNull(collection.addBookmark(right, "Unsafe", "javascript:void(0)"))
            val updated = requireNotNull(collection.read()).nodes
            assertEquals(right, updated.single { it.id == duplicate }.parentId)
            assertEquals("https://example.com/new", updated.single { it.id == duplicate }.url)
            assertFalse(updated.any { it.id == leftSentinel.id })
        }
        MozillaBookmarkCollection(directory, "account", "profile").use { reopened ->
            val nodes = requireNotNull(reopened.read()).nodes
            assertEquals(101, nodes.count { it.url != null })
            assertEquals(1, nodes.count { it.title == "Renamed" })
            assertFalse(nodes.any { it.url == "https://example.com/100" })
        }
    }

    @Test
    fun firstCopyIsAdditiveIdempotentAndScopedToTheBinding() = withFixture { directory ->
        val folder = FavoriteFolder("local-folder", "Candy folder")
        val item = FavoriteEntry("https://example.com/candy", "Candy example", 10, "local-item", folder.id)
        val local = FavoriteLibrary(listOf(folder, item))
        MozillaBookmarkCollection(directory, "account", "profile").use { collection ->
            val remote = requireNotNull(collection.addBookmark(BookmarkRoot.Toolbar.id, "Firefox example", "https://example.org/"))
            assertTrue(collection.copyFavoritesOnce(local, "install", "From Candy"))
            val after = requireNotNull(collection.read()).nodes
            assertEquals(2, after.count { it.url != null })
            assertTrue(after.any { it.id == remote })
            assertEquals(1, after.count { it.title == "From Candy" })
            assertEquals("Candy folder", after.single { it.id == after.single { it.url == item.url }.parentId }.title)
            assertFalse(collection.copyFavoritesOnce(local, "install", "From Candy"))
        }
        MozillaBookmarkCollection(directory, "account", "profile").use { reopened ->
            val original = requireNotNull(reopened.read())
            assertFalse(reopened.copyFavoritesOnce(local, "install", "From Candy"))
            assertEquals(original, reopened.read())
        }
        MozillaBookmarkCollection(directory, "another-account", "profile").use { other ->
            assertFalse(requireNotNull(other.read()).nodes.any { it.url != null })
        }
        MozillaBookmarkCollection(directory, "account", "another-profile").use { other ->
            assertFalse(requireNotNull(other.read()).nodes.any { it.url != null })
        }
    }

    private fun withFixture(block: (java.io.File) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fixture = Files.createTempDirectory(context.cacheDir.toPath(), "places-collection-").toFile()
        try {
            AppServicesInitializer.init(AppServicesInitializer.Config(null))
            block(fixture)
        } finally {
            fixture.deleteRecursively()
        }
    }
}
