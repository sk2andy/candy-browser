package dev.sk2andy.materialbrowser.ui

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.data.BrowserDownloadSettings
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompactSettingsInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun downloadDirectoryFieldAndSaveStayReachableInLandscape() {
        showLandscape {
            DownloadsSettingsPage(
                settings = BrowserDownloadSettings(downloadSubdirectory = "CandyTest"),
                externalManagers = emptyList(),
                onSettingsChanged = {},
                onBack = {},
            )
        }
        composeRule.onNodeWithTag(DownloadSettingsTestTags.Directory).performScrollTo().performClick()
        assertFieldVisible(DownloadSettingsTestTags.DirectoryInput)
        composeRule.onNodeWithTag(DownloadSettingsTestTags.DirectoryInput).assertTextContains("CandyTest")
        composeRule.onNodeWithTag(DownloadSettingsTestTags.DirectoryConfirm).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun bothFavoriteFieldsStayReachableInLandscape() {
        showLandscape { AddFavoriteDialog(onDismiss = {}, onAdd = { _, _, _ -> }) }
        assertFieldVisible("add_favorite_title")
        assertFieldVisible("add_favorite_url")
        composeRule.onNodeWithTag("add_favorite_confirm").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun bothShortcutFieldsStayReachableInLandscape() {
        showLandscape {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SearchShortcutsSettings(shortcuts = emptyList(), onShortcutsChanged = {})
            }
        }
        composeRule.onNodeWithTag(SearchShortcutsSettingsTestTags.Add).performScrollTo().performClick()
        assertFieldVisible(SearchShortcutsSettingsTestTags.Keyword)
        assertFieldVisible(SearchShortcutsSettingsTestTags.Template)
        composeRule.onNodeWithTag(SearchShortcutsSettingsTestTags.Save).performScrollTo().assertIsDisplayed()
    }

    private fun assertFieldVisible(tag: String) {
        val bounds = composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue("$tag: $bounds", bounds.height >= 48 * composeRule.density.density)
    }

    private fun showLandscape(content: @Composable () -> Unit) {
        composeRule.activityRule.scenario.onActivity {
            it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
        composeRule.runOnUiThread { composeRule.activity.enableEdgeToEdge() }
        composeRule.setContent {
            MaterialBrowserTheme {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                    content()
                }
            }
        }
    }
}
