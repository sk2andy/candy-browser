package dev.sk2andy.materialbrowser.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class FilterStudioNavigationInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun geckoOpensStudioAboveProtectionAndBackReturnsToProtection() {
        verifyProtectionRoute(AndroidBrowserEngineKind.GeckoView)
    }

    @Test
    fun systemWebViewOpensStudioFromProtectionAndPrivacyXRay() {
        verifyProtectionRoute(AndroidBrowserEngineKind.SystemWebView)
    }

    private fun verifyProtectionRoute(engine: AndroidBrowserEngineKind) {
        val store = BrowserSessionStore(context)
        val previousEngine = store.loadAndroidBrowserEngineKind()
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        store.saveStartupAnimationEnabled(false)
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { assertEquals(engine, it.browserControllerForTesting().browserEngineKind) }
                val closeAddress = context.getString(R.string.cd_close_address_input)
                if (composeRule.onAllNodesWithContentDescription(closeAddress).fetchSemanticsNodes().isNotEmpty()) {
                    composeRule.onNodeWithContentDescription(closeAddress).performClick()
                }
                composeRule.onNodeWithContentDescription(context.getString(R.string.cd_more_options)).performClick()
                composeRule.mainClock.autoAdvance = false
                composeRule.onNodeWithTag(BrowserMainMenuTestTags.Settings).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.OnClick) { it() }
                advanceRoute()
                clickableText(R.string.settings_protection_data_title)
                    .performSemanticsAction(SemanticsActions.OnClick) { it() }
                advanceRoute()
                clickableText(R.string.filter_studio_title).performTouchInput { click() }
                advanceRoute()
                assertStudioReceivesTouch()
                assertProtectionReturns()

                composeRule.onNodeWithTag(PrivacyXRayTestTags.SettingsCounter)
                    .performSemanticsAction(SemanticsActions.OnClick) { it() }
                advanceRoute()
                composeRule.onNodeWithTag(PrivacyXRayTestTags.Sheet).assertIsDisplayed()
                if (engine == AndroidBrowserEngineKind.SystemWebView) {
                    clickableText(R.string.filter_studio_open).performClick()
                    advanceRoute()
                    assertStudioReceivesTouch()
                    assertProtectionReturns()
                }
            }
        } finally {
            store.saveAndroidBrowserEngineKind(previousEngine)
        }
    }

    private fun advanceRoute() {
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1_000L)
        composeRule.waitForIdle()
    }

    private fun assertStudioReceivesTouch() {
        // A semantics click bypasses stacking and would pass even with Settings in front.
        composeRule.onNodeWithTag(FilterStudioTestTags.Add).assertIsDisplayed().performTouchInput { click() }
        advanceRoute()
        composeRule.onNodeWithText(context.getString(R.string.action_cancel)).assertIsDisplayed().performClick()
    }

    private fun assertProtectionReturns() {
        UiDevice.getInstance(instrumentation).pressBack()
        advanceRoute()
        composeRule.onNodeWithTag(FilterStudioTestTags.Screen).assertDoesNotExist()
        clickableText(R.string.filter_studio_title).assertIsDisplayed()
    }

    private fun clickableText(id: Int) = composeRule.onNode(hasText(context.getString(id)) and hasClickAction())
}
