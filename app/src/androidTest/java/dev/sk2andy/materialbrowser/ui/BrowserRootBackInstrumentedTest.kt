package dev.sk2andy.materialbrowser.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.data.AppearanceSettings
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.BrowserSurfaceStyle
import dev.sk2andy.materialbrowser.feeds.FeedRepository
import dev.sk2andy.materialbrowser.feeds.FeedRules
import dev.sk2andy.materialbrowser.reader.ReaderBlock
import dev.sk2andy.materialbrowser.reader.ReaderBlockKind
import dev.sk2andy.materialbrowser.reader.ReaderDocument
import dev.sk2andy.materialbrowser.shared.ui.TabOverviewChromeTestTags
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserRootBackInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var controller: BrowserController? = null
    private val incomingBrowserNavigationRequestId = mutableIntStateOf(0)

    @After
    fun tearDown() {
        composeRule.runOnIdle {
            controller?.destroy()
            controller = null
            incomingBrowserNavigationRequestId.intValue = 0
            clearSession()
        }
    }

    @Test
    fun systemBackOnRootTabWithSiblingClosesTabAndOpensOverview() {
        val browserController = createController()
        val closingTabId = browserController.createTab()
        setBrowserContent(browserController)

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            browserController.tabs.none { it.id == closingTabId }
        }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
    }

    @Test
    fun singleRootTabLeavesSystemBackUnclaimed() {
        val browserController = createController()
        val tabId = browserController.selectedTabId
        setBrowserContent(browserController)

        composeRule.activityRule.scenario.onActivity { activity ->
            assertFalse(activity.onBackPressedDispatcher.hasEnabledCallbacks())
        }
        composeRule.runOnIdle {
            assertEquals(tabId, browserController.selectedTabId)
            assertTrue(browserController.tabs.any { it.id == tabId })
        }
    }

    @Test
    fun systemBackOnExternallyOpenedRootTabReturnsWithoutClosingTab() {
        val browserController = createController()
        val externalTabId = browserController.selectedTabId
        val returnCalls = AtomicInteger(0)
        setBrowserContent(
            browserController = browserController,
            externalLaunchTabId = externalTabId,
            onReturnToExternalApp = { returnCalls.incrementAndGet() },
        )

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(1, returnCalls.get())
            assertTrue(browserController.tabs.any { it.id == externalTabId })
        }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertDoesNotExist()
    }

    @Test
    fun tabOverviewRequestsPortraitUntilClosed() {
        val browserController = createController()
        browserController.createTab()
        val portraitLocked = AtomicBoolean(false)
        setBrowserContent(
            browserController = browserController,
            onTabOverviewPortraitLockChanged = portraitLocked::set,
        )

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) { portraitLocked.get() }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
        composeRule.runOnIdle { assertTrue(portraitLocked.get()) }

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertFalse(portraitLocked.get())
        }
    }

    @Test
    fun readerEdgeActionOpensHomeOverTabOverviewAndBackReturnsToOverview() {
        val browserController = createController()
        browserController.createTab()
        setBrowserContent(browserController)

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.ReaderStudio)
            .assertIsDisplayed()
            .performClick()

        composeRule.onNodeWithText(
            composeRule.activity.getString(R.string.reader_home_title),
        ).assertIsDisplayed()
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithText(
            composeRule.activity.getString(R.string.reader_home_title),
        ).assertDoesNotExist()
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
    }

    @Test
    fun readerDiscoveryClosesOverviewAndReturnsToTheSameReaderTab() {
        val browserController = createController()
        browserController.createTab()
        setBrowserContent(browserController)
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.ReaderStudio).performClick()
        composeRule.onNodeWithTag("reader-home-feeds-tab").performClick()
        val discover = composeRule.activity.getString(R.string.browser_menu_discover_feeds)
        repeat(2) { attempt ->
            composeRule.onNodeWithContentDescription(discover).performClick()
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertDoesNotExist()
            composeRule.onNodeWithTag("feed_catalog_screen").assertIsDisplayed()
            if (attempt == 0) {
                composeRule.onNodeWithTag("feed_catalog_back").performClick()
            } else {
                composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
            }
            composeRule.onNodeWithTag("feed_catalog_screen").assertDoesNotExist()
            composeRule.onNodeWithTag("reader-home-source-button").assertIsDisplayed()
        }
    }

    @Test
    fun readerHomeOpensProfileLibraryAndKeepsEarlierSavesSeparate() {
        val browserController = createController()
        val repository = FeedRepository.get(composeRule.activity, browserController.activeProfileId)
        val document = ReaderDocument(
            "Kayak routes",
            "https://example.org/profile-reader",
            "Travel",
            listOf(ReaderBlock(ReaderBlockKind.Paragraph, "A day on the water.")),
        )
        val id = FeedRules.identity(document.sourceUrl)
        try {
            runBlocking {
                repository.saveWebsiteArticle(document, starred = true).getOrThrow()
                repository.updateProgress(id, 0.85f).getOrThrow()
            }
            browserController.createTab()
            setBrowserContent(browserController)
            composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.ReaderStudio).performClick()
            composeRule.onNodeWithText(composeRule.activity.getString(R.string.feeds_legacy))
                .assertIsDisplayed()
            composeRule.onNodeWithTag("reader-home-profile-library").performClick()
            composeRule.onNodeWithText(document.title).assertIsDisplayed()
            assertEquals(0.85f, repository.state.value.articles.single { it.id == id }.readingProgress, 0f)
            composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
            composeRule.onNodeWithTag("reader-home-library-tab").assertIsDisplayed()
            composeRule.onNodeWithTag("reader-home-profile-feeds").performClick()
            composeRule.onNodeWithTag("feeds_destination_inbox").assertIsDisplayed()
        } finally {
            runBlocking { repository.removeWebsiteArticle(id).getOrThrow() }
        }
    }

    @Test
    fun frostedTabOverviewKeepsClearSystemBarSpacing() {
        val browserController = createController()
        browserController.createTab()
        val surfaceStyle = mutableStateOf(BrowserSurfaceStyle.Clear)
        val safeInsets = AtomicReference<Insets?>()
        val windowHeight = AtomicInteger()
        val windowWidth = AtomicInteger()
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.enableEdgeToEdge()
        }
        composeRule.setContent {
            MaterialBrowserTheme(
                settings = AppearanceSettings(
                    surfaceStyle = surfaceStyle.value,
                    frostedTransparencyPercent = 50,
                    frostedAddressBarTransparencyPercent = 40,
                    frostedBlurPercent = 70,
                ),
            ) {
                BrowserScreen(controller = browserController)
            }
        }
        composeRule.waitForIdle()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
        composeRule.activityRule.scenario.onActivity { activity ->
            windowHeight.set(activity.window.decorView.height)
            windowWidth.set(activity.window.decorView.width)
            safeInsets.set(
                ViewCompat.getRootWindowInsets(activity.window.decorView)?.getInsets(
                    WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout(),
                ),
            )
        }
        val clearProfileBounds = composeRule
            .onNodeWithTag(ProfileSwitcherTestTags.Switcher)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInWindow
        val clearBarBounds = composeRule
            .onNodeWithTag(TabOverviewChromeTestTags.Bar)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInWindow
        val insets = requireNotNull(safeInsets.get())
        assertTrue(windowHeight.get() > windowWidth.get())
        assertTrue(insets.top > 0)
        assertTrue(insets.bottom > 0)
        assertTrue(clearProfileBounds.top >= insets.top)
        assertTrue(clearBarBounds.bottom <= windowHeight.get() - insets.bottom)

        composeRule.runOnIdle { surfaceStyle.value = BrowserSurfaceStyle.Frosted }
        composeRule.waitForIdle()

        val frostedProfileBounds = composeRule
            .onNodeWithTag(ProfileSwitcherTestTags.Switcher)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInWindow
        val frostedBarBounds = composeRule
            .onNodeWithTag(TabOverviewChromeTestTags.Bar)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInWindow
        assertEquals(clearProfileBounds.top, frostedProfileBounds.top, 1f)
        assertEquals(clearBarBounds.bottom, frostedBarBounds.bottom, 1f)
        assertTrue(frostedProfileBounds.top >= insets.top)
        assertTrue(frostedBarBounds.bottom <= windowHeight.get() - insets.bottom)
    }

    @Test
    fun settingsFeedDiscoveryReturnsToRssSettingsForToolbarAndSystemBack() {
        val browserController = createController()
        browserController.createTab()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val restoration = StateRestorationTester(composeRule)
        setBrowserContent(browserController, restoration = restoration)
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Settings).performClick()
        composeRule
            .onNode(hasText(context.getString(R.string.rss_settings_title)) and hasClickAction())
            .performScrollTo()
            .performClick()
        repeat(2) { attempt ->
            composeRule.onNodeWithTag("rss_settings_discover").performScrollTo().performClick()
            composeRule.onNodeWithTag("feed_catalog_screen").assertIsDisplayed()
            if (attempt == 0) {
                composeRule.onNodeWithTag("feed_catalog_back").performClick()
            } else {
                restoration.emulateSavedInstanceStateRestore()
                composeRule.onNodeWithTag("feed_catalog_screen").assertIsDisplayed()
                composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
            }
            composeRule.onNodeWithTag("feed_catalog_screen").assertDoesNotExist()
            composeRule.onNodeWithTag("rss_settings_discover").assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.rss_refresh_interval)).assertExists()
        }
    }

    @Test
    fun settingsFromOverviewReturnsToOverviewOnBack() {
        val browserController = createController()
        browserController.createTab()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        setBrowserContent(browserController)

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        val settingsBounds = composeRule
            .onNodeWithTag(TabOverviewChromeTestTags.Settings)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        composeRule.onRoot().performTouchInput { click(settingsBounds.center) }
        composeRule.onNodeWithText(context.getString(R.string.settings_title)).assertIsDisplayed()
        composeRule
            .onNode(hasText(context.getString(R.string.settings_home_tabs_title)) and hasClickAction())
            .performScrollTo()
            .performTouchInput { click(center) }
        composeRule.onNodeWithTag(TabSettingsTestTags.StackFolderMode).assertExists()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.settings_title)).assertIsDisplayed()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.settings_title)).assertDoesNotExist()
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
    }

    @Test
    fun incomingBrowserNavigationOpensNewTabAndClosesOverview() {
        val browserController = createController()
        browserController.createTab()
        setBrowserContent(browserController)

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()

        val existingTab = browserController.selectedTab
        val existingTabCount = browserController.tabs.size
        composeRule.runOnIdle {
            browserController.openUrl(TARGET_URL, inNewTab = true)
            incomingBrowserNavigationRequestId.intValue++
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            browserController.tabs.size == existingTabCount + 1 &&
                browserController.selectedTab.url == TARGET_URL
        }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(
                existingTab.url,
                browserController.tabs.single { it.id == existingTab.id }.url,
            )
            assertNotEquals(existingTab.id, browserController.selectedTabId)
        }
    }

    private fun createController(): BrowserController {
        lateinit var browserController: BrowserController
        composeRule.runOnIdle {
            clearSession()
            browserController = BrowserController(composeRule.activity)
            controller = browserController
        }
        return browserController
    }

    private fun setBrowserContent(
        browserController: BrowserController,
        externalLaunchTabId: String? = null,
        onReturnToExternalApp: () -> Unit = {},
        onTabOverviewPortraitLockChanged: (Boolean) -> Unit = {},
        restoration: StateRestorationTester? = null,
    ) {
        val content: @Composable () -> Unit = {
            MaterialBrowserTheme {
                BrowserScreen(
                    controller = browserController,
                    incomingBrowserNavigationRequestId =
                        incomingBrowserNavigationRequestId.intValue,
                    externalLaunchTabId = externalLaunchTabId,
                    onReturnToExternalApp = onReturnToExternalApp,
                    onTabOverviewPortraitLockChanged = onTabOverviewPortraitLockChanged,
                )
            }
        }
        if (restoration != null) restoration.setContent(content) else composeRule.setContent(content)
        composeRule.waitForIdle()
    }

    private fun clearSession() {
        InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences(
            BrowserSessionStore.PREFERENCES_NAME,
            Context.MODE_PRIVATE,
        ).edit().clear().commit()
    }

    private companion object {
        const val TARGET_URL = "https://incoming.example.test/path"
    }
}
