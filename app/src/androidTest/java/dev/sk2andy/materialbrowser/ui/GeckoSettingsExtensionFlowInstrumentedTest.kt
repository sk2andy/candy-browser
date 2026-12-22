package dev.sk2andy.materialbrowser.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.browser.EdgeToEdgeSiteFixtureServer
import dev.sk2andy.materialbrowser.browser.gecko.GeckoRuntimeOwner
import dev.sk2andy.materialbrowser.browser.gecko.GeckoViewRuntimeHandle
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class GeckoSettingsExtensionFlowInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixtureServer = EdgeToEdgeSiteFixtureServer {
        """
            <!doctype html><meta name="viewport" content="width=device-width, initial-scale=1">
            <title>Navigation fixture</title>
            <select style="position:absolute;left:24px;top:86px;width:215px;height:56px"><option>Fixture Andika</option><option>Fixture Lexend</option></select>
        """.trimIndent()
    }
    private val originalPageUrl = fixtureServer.fixtureUrl("/original-page")
    private val incomingPageUrl = fixtureServer.fixtureUrl("/from-another-app")

    init {
        clearPreferences()
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        BrowserSessionStore(context).saveStartupAnimationEnabled(false)
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @After
    fun tearDown() {
        composeRule.activityRule.scenario.close()
        fixtureServer.close()
        clearPreferences()
    }

    @Test
    fun extensionPopupNativeChoiceUsesSamePickerAsNormalTab() {
        ensureBuiltInExtensionFixture()
        sendIncomingLink(previewEnabled = false, url = fixtureServer.fixtureUrl("/extension-choice-fixture"))
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val dialog = composeRule.onNodeWithTag(BrowserWebPromptTestTags.Dialog)
        fun tapFont(inPopup: Boolean = false) {
            val location = IntArray(2)
            composeRule.activityRule.scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                val view = if (inPopup) controller.firefoxExtensionPopupView else controller.selectedGeckoViewForTesting()
                checkNotNull(view).getLocationOnScreen(location)
            }
            val scale = context.resources.displayMetrics.density
            assertTrue(device.click(location[0] + (90 * scale).toInt(), location[1] + (110 * scale).toInt()))
        }
        fun openChoice(inPopup: Boolean = false) {
            // Gecko's input surface can still be settling after a window transition.
            repeat(3) {
                if (dialog.isDisplayed()) return
                tapFont(inPopup)
                if (runCatching {
                        composeRule.waitUntil(timeoutMillis = 1_500) { dialog.isDisplayed() }
                    }.isSuccess
                ) return
            }
            dialog.assertIsDisplayed()
        }

        waitForCondition {
            var loaded = false
            composeRule.activityRule.scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                loaded = controller.selectedTab.title == "Navigation fixture" && !controller.selectedTab.isLoading
            }
            loaded
        }
        openChoice()
        assertTrue(device.pressBack())
        waitForCondition { !dialog.isDisplayed() }

        runBlocking {
            withContext(Dispatchers.Main) {
                GeckoRuntimeOwner.getOrCreate(context).extensions.listInstalled()
            }
        }
        waitForCondition {
            var available = false
            composeRule.activityRule.scenario.onActivity {
                available = it.browserControllerForTesting().firefoxExtensionActions.any { action ->
                    action.key.extensionId == FIXTURE_EXTENSION_ID
                }
            }
            available
        }
        composeRule.activityRule.scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            val action = controller.firefoxExtensionActions.first { it.key.extensionId == FIXTURE_EXTENSION_ID }
            assertTrue(controller.clickFirefoxExtensionAction(action.key))
        }
        val popup = composeRule.onNodeWithTag(FirefoxExtensionChromeTestTags.Popup)
        waitForCondition { popup.isDisplayed() }
        SystemClock.sleep(500)
        openChoice(inPopup = true)
        assertTrue(device.pressBack())
        waitForCondition { !dialog.isDisplayed() }
        popup.assertIsDisplayed()
        openChoice(inPopup = true)
        composeRule.onNodeWithText("Fixture Lexend").performClick()
        composeRule.onNodeWithTag(BrowserWebPromptTestTags.Confirm).performClick()
        waitForCondition { !dialog.isDisplayed() }
        openChoice(inPopup = true)
        composeRule.activityRule.scenario.onActivity { activity ->
            val prompt = checkNotNull(activity.browserControllerForTesting().firefoxExtensionChoice)
            assertEquals("Fixture Lexend", prompt.choices.single { it.selected }.label)
        }
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.browserControllerForTesting().createTab(initialUrl = originalPageUrl, isIncognito = false)
        }
        waitForCondition { !dialog.isDisplayed() && !popup.isDisplayed() }
    }

    @Test
    fun syncDestinationRendersThroughRealMainMenuWithoutFlowRowLinkageCrash() {
        openSettings()

        composeRule.onNodeWithText(context.getString(R.string.sync_settings_title))
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.mainClock.advanceTimeBy(1_000L)

        composeRule.onNodeWithTag(SyncSettingsTestTags.Endpoint)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag(SyncSettingsTestTags.AccentColors)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun settingsExtensionBackReturnsToSettingsHome() {
        openFirefoxExtensionSettings()

        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        assertTrue(
            device.swipe(
                1,
                device.displayHeight / 2,
                device.displayWidth * 3 / 4,
                device.displayHeight / 2,
                EDGE_BACK_SWIPE_STEPS,
            ),
        )
        waitForCondition {
            composeRule.onAllNodesWithTag(FirefoxExtensionManagerTestTags.Overlay)
                .fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithTag(FirefoxExtensionManagerTestTags.Overlay).assertDoesNotExist()
        waitForCondition {
            composeRule.onNodeWithText(context.getString(R.string.settings_title)).isDisplayed()
        }
        composeRule.onNodeWithText(context.getString(R.string.settings_title)).assertIsDisplayed()
    }

    @Test
    fun incomingLinkWithoutPreviewClosesSettingsAndShowsBrowser() {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.browserControllerForTesting().updateExternalLinkPreviewEnabled(false)
        }
        openSettings()

        sendIncomingLink(previewEnabled = false)

        composeRule.onNodeWithText(context.getString(R.string.settings_title)).assertDoesNotExist()
        composeRule.activityRule.scenario.onActivity { activity ->
            assertEquals(incomingPageUrl, activity.browserControllerForTesting().selectedTab.url)
        }
        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_more_options))
            .assertIsDisplayed()
    }

    @Test
    fun incomingPreviewClosesExtensionManagerAndShowsPreview() {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.browserControllerForTesting().updateExternalLinkPreviewEnabled(true)
        }
        openFirefoxExtensionSettings()
        composeRule.onNodeWithTag(FirefoxExtensionManagerTestTags.Overlay).assertIsDisplayed()

        sendIncomingLink()

        composeRule.onNodeWithTag(FirefoxExtensionManagerTestTags.Overlay).assertDoesNotExist()
        composeRule.onNodeWithTag(ExternalLinkPreviewTestTags.Bar).assertIsDisplayed()
        composeRule.activityRule.scenario.onActivity { activity ->
            assertEquals(
                incomingPageUrl,
                activity.browserControllerForTesting().externalLinkPreviewState?.currentUrl,
            )
        }
    }

    @Test
    fun incomingPreviewClosesExtensionPopupAndShowsPreview() {
        composeRule.activityRule.scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            val popupSetter = BrowserController::class.java.getDeclaredMethod(
                "setFirefoxExtensionPopupView",
                View::class.java,
            ).apply { isAccessible = true }
            popupSetter.invoke(controller, View(activity))
        }
        waitForCondition {
            composeRule.onNodeWithTag(FirefoxExtensionChromeTestTags.Popup).isDisplayed()
        }
        composeRule.onNodeWithTag(FirefoxExtensionChromeTestTags.Popup).assertIsDisplayed()

        sendIncomingLink()

        composeRule.onNodeWithTag(FirefoxExtensionChromeTestTags.Popup).assertDoesNotExist()
        composeRule.onNodeWithTag(ExternalLinkPreviewTestTags.Bar).assertIsDisplayed()
        composeRule.activityRule.scenario.onActivity { activity ->
            assertEquals(
                incomingPageUrl,
                activity.browserControllerForTesting().externalLinkPreviewState?.currentUrl,
            )
        }
    }

    @Test
    fun extensionOptionsUseDedicatedChromeAndSystemBackReturnsToOpener() {
        val fixtureOriginHost = ensureBuiltInExtensionFixture()
        var originalTabId = ""
        var originalTabCount = 0
        composeRule.activityRule.scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            controller.submitAddress(originalPageUrl)
            originalTabId = controller.selectedTabId
            originalTabCount = controller.tabs.size
        }

        openFirefoxExtensionSettings()
        waitForCondition {
            composeRule.onAllNodesWithTag(
                FirefoxExtensionManagerTestTags.optionsPage(FIXTURE_EXTENSION_ID),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.gecko_extension_install),
        ).assertIsDisplayed()
        composeRule.onNodeWithTag(
            FirefoxExtensionManagerTestTags.optionsPage(FIXTURE_EXTENSION_ID),
        ).assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick) { it() }

        var optionsTabId = ""
        waitForCondition {
            var optionsReady = false
            composeRule.activityRule.scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                optionsTabId = controller.selectedTabId
                optionsReady = controller.selectedTab.url.startsWith("moz-extension://") &&
                    controller.selectedTab.canGoBack &&
                    controller.selectedGeckoViewForTesting() != null
            }
            optionsReady
        }
        composeRule.onNodeWithTag(FirefoxExtensionChromeTestTags.OptionsTopBar)
            .assertIsDisplayed()
        composeRule.onNodeWithTag(FirefoxExtensionManagerTestTags.Overlay).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.settings_title)).assertDoesNotExist()
        composeRule.onNodeWithText(FIXTURE_EXTENSION_NAME).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.action_back))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_more_options))
            .assertDoesNotExist()
        composeRule.activityRule.scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            val optionsUri = Uri.parse(controller.selectedTab.url)
            assertNotEquals(originalTabId, controller.selectedTabId)
            assertEquals(originalTabCount + 1, controller.tabs.size)
            assertFalse(controller.selectedTab.isIncognito)
            assertEquals("moz-extension", optionsUri.scheme)
            assertEquals(fixtureOriginHost, optionsUri.host)
            assertEquals("/options.html", optionsUri.path)
            controller.onWindowInsetsChanged(
                WindowInsetsCompat.Builder()
                    .setInsets(
                        WindowInsetsCompat.Type.statusBars(),
                        Insets.of(LEFT_INSET_PX, TOP_INSET_PX, RIGHT_INSET_PX, 0),
                    )
                    .setInsets(
                        WindowInsetsCompat.Type.navigationBars(),
                        Insets.of(0, 0, 0, BOTTOM_INSET_PX),
                    )
                    .build(),
            )
            val engineView = (requireNotNull(controller.selectedGeckoViewForTesting()) as ViewGroup)
                .getChildAt(0)
            val margins = engineView.layoutParams as ViewGroup.MarginLayoutParams
            assertEquals(LEFT_INSET_PX, margins.leftMargin)
            assertEquals(0, margins.topMargin)
            assertEquals(RIGHT_INSET_PX, margins.rightMargin)
            assertEquals(BOTTOM_INSET_PX, margins.bottomMargin)
        }

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        waitForCondition {
            var returnedToOpener = false
            composeRule.activityRule.scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                returnedToOpener = controller.selectedTabId == originalTabId &&
                    controller.tabs.none { tab -> tab.id == optionsTabId }
            }
            returnedToOpener
        }
        composeRule.activityRule.scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            assertEquals(originalTabId, controller.selectedTabId)
            assertEquals(originalTabCount, controller.tabs.size)
            assertEquals(originalPageUrl, controller.selectedTab.url)
        }
    }

    @Test
    fun externalNavigationFromExtensionOptionsRestoresNormalBrowserChrome() {
        ensureBuiltInExtensionFixture()
        openFirefoxExtensionSettings()
        waitForCondition {
            composeRule.onAllNodesWithTag(
                FirefoxExtensionManagerTestTags.optionsPage(FIXTURE_EXTENSION_ID),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(
            FirefoxExtensionManagerTestTags.optionsPage(FIXTURE_EXTENSION_ID),
        ).assertIsDisplayed().performClick()
        waitForCondition {
            composeRule.onAllNodesWithTag(FirefoxExtensionChromeTestTags.OptionsTopBar)
                .fetchSemanticsNodes().isNotEmpty()
        }

        var optionsTabId = ""
        composeRule.activityRule.scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            optionsTabId = controller.selectedTabId
            controller.submitAddress(EXTERNAL_PAGE_URL)
        }
        waitForCondition {
            var externalPageSelected = false
            composeRule.activityRule.scenario.onActivity { activity ->
                externalPageSelected =
                    activity.browserControllerForTesting().selectedTab.url == EXTERNAL_PAGE_URL
            }
            externalPageSelected
        }
        composeRule.onNodeWithTag(FirefoxExtensionChromeTestTags.OptionsTopBar)
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_more_options))
            .assertIsDisplayed()

        composeRule.activityRule.scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            activity.onBackPressedDispatcher.onBackPressed()
            assertEquals(optionsTabId, controller.selectedTabId)
            controller.closeTab(optionsTabId)
        }
    }

    @Test
    fun privateMainMenuDoesNotExposeFirefoxExtensionActions() {
        composeRule.activityRule.scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            controller.createTab(isIncognito = true)
            assertTrue(controller.selectedTab.isIncognito)
        }
        composeRule.waitForIdle()

        openBrowserMenu()

        composeRule.onNodeWithTag(FirefoxExtensionChromeTestTags.Actions)
            .assertDoesNotExist()
    }

    private fun openFirefoxExtensionSettings() {
        openSettings()
        composeRule.onNodeWithText(context.getString(R.string.gecko_extensions_title))
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.mainClock.advanceTimeBy(1_000L)
        waitForCondition {
            composeRule.onNodeWithTag(FirefoxExtensionManagerTestTags.Overlay).isDisplayed()
        }
        composeRule.onNodeWithTag(FirefoxExtensionManagerTestTags.Overlay).assertIsDisplayed()
    }

    private fun waitForCondition(condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
            if (!composeRule.mainClock.autoAdvance) composeRule.mainClock.advanceTimeByFrame()
            condition()
        }
    }

    private fun openSettings() {
        openBrowserMenu()
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag(BrowserMainMenuTestTags.Settings)
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        composeRule.mainClock.advanceTimeBy(1_000L)
        val settingsTitle = hasText(context.getString(R.string.settings_title)) and !hasClickAction()
        waitForCondition {
            composeRule.onNode(settingsTitle).isDisplayed()
        }
        composeRule.onNode(settingsTitle).assertIsDisplayed()
    }

    private fun sendIncomingLink(previewEnabled: Boolean = true, url: String = incomingPageUrl) {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.browserControllerForTesting().updateExternalLinkPreviewEnabled(previewEnabled)
            val originalIntent = activity.intent
            try {
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(
                    activity,
                    Intent(activity, MainActivity::class.java)
                        .setAction(Intent.ACTION_VIEW)
                        .setData(Uri.parse(url)),
                )
            } finally {
                activity.intent = originalIntent
            }
        }
        composeRule.mainClock.advanceTimeBy(1_000L)
        composeRule.waitForIdle()
        waitForCondition {
            var opened = false
            composeRule.activityRule.scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                opened = if (previewEnabled) {
                    controller.externalLinkPreviewState?.currentUrl == url
                } else {
                    controller.selectedTab.url == url
                }
            }
            opened
        }
    }

    private fun openBrowserMenu() {
        val closeAddressDescription = context.getString(R.string.cd_close_address_input)
        if (
            composeRule.onAllNodesWithContentDescription(closeAddressDescription)
                .fetchSemanticsNodes().isNotEmpty()
        ) {
            composeRule.onNodeWithContentDescription(closeAddressDescription).performClick()
        }
        composeRule.onNodeWithContentDescription(
            context.getString(R.string.cd_more_options),
        ).performClick()
        composeRule.onNodeWithTag(BrowserMainMenuTestTags.Menu).assertIsDisplayed()
    }

    private fun ensureBuiltInExtensionFixture(): String {
        val installed = CountDownLatch(1)
        val error = arrayOfNulls<Throwable>(1)
        var baseUrl: String? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val runtime = GeckoRuntimeOwner.getOrCreate(context) as GeckoViewRuntimeHandle
            runtime.ensureBuiltInExtensionFixture()
                .withHandler(Handler(Looper.getMainLooper()))
                .accept(
                    { extension ->
                        if (extension?.id == FIXTURE_EXTENSION_ID) {
                            baseUrl = extension.metaData.baseUrl
                            installed.countDown()
                        }
                    },
                    { failure ->
                        error[0] = failure
                        installed.countDown()
                    },
                )
        }
        assertTrue(
            "Firefox extension fixture failed: ${error[0]}",
            installed.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS) && error[0] == null,
        )
        return requireNotNull(Uri.parse(requireNotNull(baseUrl)).host)
    }

    private fun clearPreferences() {
        listOf(
            BrowserSessionStore.PREFERENCES_NAME,
            GestureOnboardingStore.PREFERENCES_NAME,
            ReleaseNotesStore.PREFERENCES_NAME,
        ).forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private companion object {
        const val FIXTURE_EXTENSION_ID = "candy-firefox-fixture@sk2andy.dev"
        const val FIXTURE_EXTENSION_NAME = "Candy Firefox Conformance Fixture"
        const val EXTERNAL_PAGE_URL = "https://example.invalid/from-extension-options"
        const val LEFT_INSET_PX = 8
        const val TOP_INSET_PX = 96
        const val RIGHT_INSET_PX = 12
        const val BOTTOM_INSET_PX = 48
        const val EDGE_BACK_SWIPE_STEPS = 30
        const val TIMEOUT_MILLIS = 30_000L
    }
}
