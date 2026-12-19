package dev.sk2andy.materialbrowser.ui.feeds

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.BrowserProfile
import dev.sk2andy.materialbrowser.data.AppearanceSettings
import dev.sk2andy.materialbrowser.data.BrowserAppearanceMode
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.feeds.FeedRepository
import dev.sk2andy.materialbrowser.feeds.FeedSettings
import dev.sk2andy.materialbrowser.reader.ReaderBlock
import dev.sk2andy.materialbrowser.reader.ReaderBlockKind
import dev.sk2andy.materialbrowser.reader.ReaderDocument
import dev.sk2andy.materialbrowser.reader.ReaderLibraryStore
import dev.sk2andy.materialbrowser.ui.ReaderStudioTestTags
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeedReaderThemeInstrumentedTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun nightReaderListeningActionStaysLegibleInLightAndDarkAppThemes() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val profileId = "reader-theme-${UUID.randomUUID()}"
        val profiles = BrowserSessionStore(context)
        val saved = profiles.loadProfiles()
        profiles.saveProfiles(saved.first + BrowserProfile(profileId, "🍬"), saved.second)
        val repository = FeedRepository.get(context, profileId)
        val library = ReaderLibraryStore(context)
        val savedSettings = library.load(isPrivate = false).settings
        try {
            val document =
                ReaderDocument(
                    "Kayak routes",
                    "https://example.org/kayak",
                    "Travel",
                    listOf(ReaderBlock(ReaderBlockKind.Paragraph, "A day on the water.")),
                )
            runBlocking {
                repository.updateSettings(FeedSettings(refreshOnOpen = false)).getOrThrow()
                repository.saveWebsiteArticle(document, starred = true).getOrThrow()
            }
            val mode = mutableStateOf(BrowserAppearanceMode.Light)
            val entry = FeedsEntry(libraryOnly = true)
            composeRule.setContent {
                MaterialBrowserTheme(AppearanceSettings(appearanceMode = mode.value)) {
                    FeedsHost(
                        repository = repository,
                        entry = entry,
                        progressScope = rememberCoroutineScope(),
                        onOpenOriginal = {},
                        onDismiss = {},
                    )
                }
            }
            composeRule.onNodeWithText(document.title).performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithTag(ReaderStudioTestTags.Settings)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag(ReaderStudioTestTags.Settings).performClick()
            composeRule.onNodeWithText(context.getString(R.string.reader_theme_night))
                .performScrollTo().performClick()
            val background = Color(0xFF191B20).luminance()
            for (appearance in listOf(BrowserAppearanceMode.Light, BrowserAppearanceMode.Dark)) {
                composeRule.runOnIdle { mode.value = appearance }
                val results = mutableListOf<TextLayoutResult>()
                composeRule.onNodeWithTag("feed_reader_open_queue")
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                val foreground = results.single().layoutInput.style.color.luminance()
                val contrast = (foreground + 0.05f) / (background + 0.05f)
                assertTrue("Queue contrast in $appearance was $contrast", contrast >= 4.5f)
            }
        } finally {
            runBlocking { FeedRepository.deleteProfile(context, profileId).getOrThrow() }
            profiles.saveProfiles(saved.first, saved.second)
            library.updateSettings(savedSettings, isPrivate = false)
        }
    }
}
