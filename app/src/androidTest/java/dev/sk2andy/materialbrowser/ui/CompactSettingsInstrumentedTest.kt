package dev.sk2andy.materialbrowser.ui

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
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
    fun settingsQueryRemainsAboveLandscapeKeyboardAtDoubleFontScale() {
        showLandscape {
            var query by remember { mutableStateOf("") }
            SettingsHomePage(
                downloadSummary = "",
                onDestinationChanged = {},
                onDismiss = {},
                searchQuery = query,
                searchEntries = settingsSearchEntries(SettingsSearchAvailability(isDnsOverHttpsSupported = true)),
                onSearchQueryChanged = { query = it },
            )
        }

        val field = composeRule.onNodeWithTag(SettingsSearchTestTags.Query)
        field.performClick().performTextInput("dns")
        val root = composeRule.activity.window.decorView
        composeRule.waitUntil(timeoutMillis = 5_000) {
            ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).waitForIdle()
        composeRule.waitForIdle()
        val insets = requireNotNull(ViewCompat.getRootWindowInsets(root))
        val statusBar = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
        val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val bounds = field.assertIsDisplayed().assertTextContains("dns").fetchSemanticsNode().boundsInWindow
        assertTrue("Field $bounds", bounds.height >= 40 * composeRule.density.density)
        val imeTop = root.height - keyboard
        assertTrue(
            "Field $bounds, status bar $statusBar, IME top $imeTop",
            bounds.top >= statusBar && bounds.bottom <= imeTop,
        )
        val results = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .fetchSemanticsNode().boundsInWindow
        assertTrue("Search viewport $results, IME top $imeTop", results.bottom <= imeTop)
    }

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
        composeRule.runOnUiThread {
            composeRule.activity.enableEdgeToEdge()
            // Match MainActivity's manifest instead of letting the system pan the window.
            @Suppress("DEPRECATION")
            composeRule.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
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
