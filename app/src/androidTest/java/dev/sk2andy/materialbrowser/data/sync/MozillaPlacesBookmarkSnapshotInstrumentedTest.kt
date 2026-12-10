package dev.sk2andy.materialbrowser.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.nio.file.Files
import mozilla.appservices.places.BookmarkRoot
import mozilla.appservices.places.PlacesApi
import mozilla.components.support.AppServicesInitializer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MozillaPlacesBookmarkSnapshotInstrumentedTest {
    @Test
    fun readsActualPlacesHierarchyFromAnIsolatedDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fixture = Files.createTempDirectory(context.cacheDir.toPath(), "places-fixture-").toFile()
        try {
            AppServicesInitializer.init(AppServicesInitializer.Config(null))
            PlacesApi(fixture.resolve("places.sqlite").canonicalPath).use { api ->
                val writer = api.getWriter()
                val folder = writer.createFolder(BookmarkRoot.Mobile.id, "Fixture", null)
                val entry = writer.createBookmarkItem(folder, "https://example.com/", "Example", null)
                api.openReader().use { reader ->
                    val snapshot = requireNotNull(MozillaPlacesBookmarkSnapshot.read(reader))
                    assertEquals(6, snapshot.nodes.size)
                    assertEquals(BookmarkRoot.Mobile.id, snapshot.nodes.single { it.id == folder }.parentId)
                    assertEquals(folder, snapshot.nodes.single { it.id == entry }.parentId)
                    assertEquals("https://example.com/", snapshot.nodes.single { it.id == entry }.url)
                }
            }
        } finally {
            fixture.deleteRecursively()
        }
    }
}
