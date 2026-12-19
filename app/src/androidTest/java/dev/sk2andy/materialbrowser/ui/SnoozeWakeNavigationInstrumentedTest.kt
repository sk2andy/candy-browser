package dev.sk2andy.materialbrowser.ui

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import dev.sk2andy.materialbrowser.data.SnoozeWakeNotifier
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuEntry
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuLayout
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuLocation
import dev.sk2andy.materialbrowser.shared.browser.BrowserMenuPresentation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SnoozeWakeNavigationInstrumentedTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    fun setUp() {
        clearSession()
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        BrowserSessionStore(context).apply {
            saveStartupAnimationEnabled(false)
            saveAndroidBrowserEngineKind(AndroidBrowserEngineKind.SystemWebView)
            val destinations = setOf(BrowserMenuEntry.OpenSnoozedTabs, BrowserMenuEntry.OpenSettings)
            saveBrowserMenuLayout(
                BrowserMenuLayout(
                    presentation = BrowserMenuPresentation.Floating,
                    locations = BrowserMenuEntry.entries.associateWith { entry ->
                        if (entry in destinations) BrowserMenuLocation.Tab else BrowserMenuLocation.Nowhere
                    },
                ),
            )
        }
    }

    @After
    fun clearSession() {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun wakeIntentShowsRestoredTabAboveSnoozedTabs() {
        verifyWake(BrowserMainMenuTestTags.SnoozedTabs)
    }

    @Test
    fun wakeIntentShowsRestoredTabAboveSettings() {
        verifyWake(BrowserMainMenuTestTags.Settings)
    }

    private fun verifyWake(menuEntry: String) {
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        ) as MainActivity
        try {
            lateinit var tabId: String
            instrumentation.runOnMainSync {
                val browser = activity.browserControllerForTesting()
                tabId = browser.selectedTabId
                browser.createTab()
            }
            val closeAddress = context.getString(R.string.cd_close_address_input)
            if (composeRule.onAllNodesWithContentDescription(closeAddress).fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithContentDescription(closeAddress).performClick()
            }
            composeRule.onNodeWithContentDescription(context.getString(R.string.cd_more_options)).performClick()
            val entry = composeRule.onNodeWithTag(menuEntry)
            composeRule.waitUntil(timeoutMillis = 10_000L) { entry.isDisplayed() }
            entry.assertIsDisplayed().performClick()

            val settings = menuEntry == BrowserMainMenuTestTags.Settings
            val overlay = if (settings) {
                hasText(context.getString(R.string.settings_title)) and !hasClickAction()
            } else {
                hasTestTag(SnoozeTestTags.Management)
            }
            composeRule.waitUntil(timeoutMillis = 10_000L) { composeRule.onNode(overlay).isDisplayed() }
            composeRule.onNode(overlay).assertIsDisplayed()
            // The protection row can be below the fold even when the settings title is visible.
            val content = if (settings) {
                hasText(context.getString(R.string.settings_protection_data_title))
            } else {
                overlay
            }
            composeRule.onNode(content).assertExists()

            val wake = Intent(context, MainActivity::class.java)
                .setAction(SnoozeWakeNotifier.ACTION_OPEN_RESTORED_TAB)
                .putExtra(SnoozeWakeNotifier.EXTRA_TAB_ID, tabId)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            instrumentation.runOnMainSync {
                instrumentation.callActivityOnNewIntent(activity, wake)
                assertEquals(tabId, activity.browserControllerForTesting().selectedTabId)
            }
            val overlayNodes = overlay or content
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodes(overlayNodes).fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNode(overlayNodes).assertDoesNotExist()
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            instrumentation.waitForIdleSync()
        }
    }
}
