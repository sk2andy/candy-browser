package dev.sk2andy.materialbrowser.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.data.FavoriteLibrary
import dev.sk2andy.materialbrowser.data.sync.MozillaBookmarksRepository
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import mozilla.components.concept.sync.OAuthAccount
import mozilla.components.support.AppServicesInitializer
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MozillaBookmarksScreenInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun defaultOffAndLocalOptOutDoNotStartOAuthOrSync() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val temp = Files.createTempDirectory(app.cacheDir.toPath(), "places-screen-").toFile()
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = temp
        }
        try {
            AppServicesInitializer.init(AppServicesInitializer.Config(null))
            val account = Proxy.newProxyInstance(
                OAuthAccount::class.java.classLoader,
                arrayOf(OAuthAccount::class.java),
            ) { _, method, _ -> error("Unexpected OAuth call: ${method.name}") } as OAuthAccount
            val repository = MozillaBookmarksRepository(context) {
                MozillaBookmarksRepository.Binding(account, "fixture-account", "fixture-profile", "Candy")
            }
            composeRule.setContent {
                MaterialBrowserTheme {
                    MozillaBookmarksScreen(repository, "fixture-profile", FavoriteLibrary(), onOpen = {}, onBack = {})
                }
            }
            val syncNow = app.getString(R.string.mozilla_bookmark_sync)
            composeRule.onNodeWithTag("mozilla_bookmark_toggle").assertIsOff()
            composeRule.onNodeWithText(syncNow).assertDoesNotExist()
            composeRule.onNodeWithTag("mozilla_bookmark_toggle").performClick()
            composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText(syncNow).fetchSemanticsNodes().isNotEmpty() }
            composeRule.onNodeWithTag("mozilla_bookmark_toggle").assertIsOn().performClick()
            composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText(syncNow).fetchSemanticsNodes().isEmpty() }
            composeRule.onNodeWithTag("mozilla_bookmark_toggle").assertIsOff()
        } finally {
            temp.deleteRecursively()
        }
    }
}
