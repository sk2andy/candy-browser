package dev.sk2andy.materialbrowser.ui

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.BLANK_URL
import dev.sk2andy.materialbrowser.browser.StartupAddressFocusMode
import dev.sk2andy.materialbrowser.data.AddressBarAction
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import dev.sk2andy.materialbrowser.data.TabOverviewMode
import dev.sk2andy.materialbrowser.shared.ui.TabOverviewChromeTestTags
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NewTabAddressFocusInstrumentedTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val store = BrowserSessionStore(context)
    private val preferences =
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)

    @Before
    fun configureBrowser() {
        preferences.edit().clear().commit()
        assertTrue(store.saveAndroidBrowserEngineKind(AndroidBrowserEngineKind.SystemWebView))
        store.saveTabOverviewMode(TabOverviewMode.Grid)
        store.saveStartupAnimationEnabled(false)
        store.saveStartupAddressFocusMode(StartupAddressFocusMode.Never)
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
    }

    @After
    fun clearSession() {
        preferences.edit().clear().commit()
    }

    @Test
    fun settingPersistsAndOnlyDisablesAutomaticNewTabFocus() {
        assertTrue(store.loadNewTabAddressFocusEnabled())

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            addBlankTab(scenario)
            waitForKeyboard(scenario, visible = true)
            compose.onNodeWithTag(AddressBarTestTags.Editor, useUnmergedTree = true).assertIsDisplayed()
            captureEvidence("01-default-keyboard-open.png")

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForKeyboard(scenario, visible = false)
            openTabOverview()
            val settings = compose.onNodeWithTag(TabOverviewChromeTestTags.Settings, useUnmergedTree = true)
            compose.waitUntil(10_000) { runCatching { settings.fetchSemanticsNode() }.isSuccess }
            settings.assertIsDisplayed().performClick()
            val tabs = compose.onNode(hasText(context.getString(R.string.settings_home_tabs_title)) and hasClickAction())
            compose.waitUntil(10_000) { runCatching { tabs.fetchSemanticsNode() }.isSuccess }
            tabs.performScrollTo().performClick()

            compose.onNodeWithTag(TabSettingsTestTags.NewTabAddressFocus)
                .performScrollTo().assertIsOn().performClick().assertIsOff()
            assertFalse(store.loadNewTabAddressFocusEnabled())
            captureEvidence("02-tabs-setting-off.png")
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            addBlankTab(scenario)
            compose.waitForIdle()
            compose.onNodeWithTag(AddressBarTestTags.Editor, useUnmergedTree = true).assertDoesNotExist()
            waitForKeyboard(scenario, visible = false)
            captureEvidence("03-new-tab-without-keyboard.png")

            compose.onNodeWithTag(AddressBarTestTags.PrimaryField).performClick()
            waitForKeyboard(scenario, visible = true)
            compose.onNodeWithTag(AddressBarTestTags.Editor, useUnmergedTree = true).assertIsDisplayed()
            captureEvidence("04-manual-focus-keyboard-open.png")
        }
    }

    private fun captureEvidence(filename: String) {
        if (InstrumentationRegistry.getArguments().getString("capture_new_tab_focus_evidence") != "true") return
        val directory = File(requireNotNull(context.getExternalFilesDir(null)), "new-tab-focus-evidence")
        directory.mkdirs()
        // The visibility assertion can succeed before Android finishes animating the IME.
        SystemClock.sleep(500)
        val device = UiDevice.getInstance(instrumentation)
        assertTrue(device.takeScreenshot(File(directory, filename)))
    }

    private fun openTabOverview() {
        compose.onNodeWithTag(AddressBarTestTags.TabButton).assertIsDisplayed().performClick()
    }

    private fun addBlankTab(scenario: ActivityScenario<MainActivity>) {
        var previousTabId = ""
        scenario.onActivity { previousTabId = it.browserControllerForTesting().selectedTabId }
        val newTab = compose.onNodeWithTag(AddressBarActionTestTags.action(AddressBarAction.NewTab))
        newTab.assertIsDisplayed().performClick()
        compose.waitForIdle()
        scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            assertNotEquals(previousTabId, controller.selectedTabId)
            assertEquals(BLANK_URL, controller.selectedTab.url)
        }
    }

    private fun waitForKeyboard(scenario: ActivityScenario<MainActivity>, visible: Boolean) {
        compose.waitUntil(10_000) {
            var isVisible = false
            scenario.onActivity { activity ->
                isVisible = ViewCompat.getRootWindowInsets(activity.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
            isVisible == visible
        }
    }
}
