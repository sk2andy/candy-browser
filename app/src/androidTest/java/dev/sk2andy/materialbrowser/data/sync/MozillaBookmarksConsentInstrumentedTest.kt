package dev.sk2andy.materialbrowser.data.sync

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import mozilla.appservices.places.BookmarkRoot
import mozilla.components.concept.sync.OAuthAccount
import mozilla.components.support.AppServicesInitializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MozillaBookmarksConsentInstrumentedTest {
    @Test
    fun optInIsLocalToOneAccountAndProfileAndDoesNotDeleteLocalData() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val temp = Files.createTempDirectory(app.cacheDir.toPath(), "bookmarks-consent-").toFile()
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = temp
        }
        try {
            AppServicesInitializer.init(AppServicesInitializer.Config(null))
            val account = Proxy.newProxyInstance(
                OAuthAccount::class.java.classLoader,
                arrayOf(OAuthAccount::class.java),
            ) { _, method, _ -> error("The local operation must not invoke OAuth: ${method.name}") } as OAuthAccount
            val original = MozillaBookmarksRepository.Binding(account, "fixture-account", "fixture-profile", "Candy")
            var binding: MozillaBookmarksRepository.Binding? = original
            val repository = MozillaBookmarksRepository(context) { binding }
            assertFalse(repository.state("fixture-profile").enabled)
            assertNull(repository.edit("fixture-profile") { error("Disabled collection cannot be edited") })
            assertEquals(MozillaBookmarkSyncTransport.Outcome.Unauthorized, repository.sync("fixture-profile"))
            assertTrue(repository.setEnabled("fixture-profile", true))
            val bookmark = repository.edit("fixture-profile") {
                it.addBookmark(BookmarkRoot.Mobile.id, "Fixture", "https://example.test/")
            }
            assertTrue(requireNotNull(repository.state("fixture-profile").snapshot).nodes.any { it.id == bookmark })

            binding = MozillaBookmarksRepository.Binding(account, "different-account", "fixture-profile", "Candy")
            assertFalse(repository.state("fixture-profile").enabled)
            assertNull(repository.edit("fixture-profile") { error("Different account cannot edit previous data") })
            assertFalse(repository.setEnabled("other-profile", true))

            binding = original
            assertTrue(repository.setEnabled("fixture-profile", false))
            assertNull(repository.state("fixture-profile").snapshot)
            assertEquals(MozillaBookmarkSyncTransport.Outcome.Unauthorized, repository.sync("fixture-profile"))
            assertTrue(repository.setEnabled("fixture-profile", true))
            assertTrue(requireNotNull(repository.state("fixture-profile").snapshot).nodes.any { it.id == bookmark })
            repository.clearLocalOptIn()
            assertFalse(repository.state("fixture-profile").enabled)
        } finally {
            temp.deleteRecursively()
        }
        Unit
    }
}
