package dev.sk2andy.materialbrowser.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.TabStackColor
import dev.sk2andy.materialbrowser.data.AddressBarAction
import dev.sk2andy.materialbrowser.data.AddressBarActionLayout
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.shared.ui.TabOverviewChromeTestTags
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddressBarStackSwipeInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var controller: BrowserController? = null

    @After
    fun tearDown() {
        composeRule.runOnIdle {
            controller?.destroy()
            clearSession()
        }
    }

    @Test
    fun horizontalAddressBarSwipeStaysInCurrentStackAndStopsAtBothEnds() {
        val browser = showBrowser(selectedId = "source")
        val bar = composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField)
        bar.performTouchInput { swipeLeft() }
        composeRule.runOnIdle { assertEquals("linked", browser.selectedTabId) }
        bar.performTouchInput { swipeLeft() }
        composeRule.runOnIdle { assertEquals("linked", browser.selectedTabId) }
        bar.performTouchInput { swipeRight() }
        composeRule.runOnIdle { assertEquals("source", browser.selectedTabId) }
        bar.performTouchInput { swipeRight() }
        composeRule.runOnIdle { assertEquals("source", browser.selectedTabId) }
    }

    @Test
    fun horizontalAddressBarSwipeFromUngroupedTabKeepsOrdinaryNavigation() {
        val browser = showBrowser(selectedId = "between")
        composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField)
            .performTouchInput { swipeLeft() }
        composeRule.runOnIdle { assertEquals("linked", browser.selectedTabId) }
    }

    @Test
    fun recentSortingKeepsSwipeNeighborsUntilOverviewOpens() {
        val browser = showBrowser(selectedId = "after", createStack = false)
        composeRule.runOnIdle { browser.updateAutomaticTabSortingEnabled(true) }
        val bar = composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField)

        bar.performTouchInput { swipeRight() }
        composeRule.runOnIdle {
            assertEquals("linked", browser.selectedTabId)
            assertEquals("linked", browser.activeTabs.last().id)
        }
        bar.performTouchInput { swipeRight() }
        composeRule.runOnIdle { assertEquals("between", browser.selectedTabId) }
        bar.performTouchInput { swipeLeft() }
        composeRule.runOnIdle { assertEquals("linked", browser.selectedTabId) }

        val density = composeRule.activity.resources.displayMetrics.density
        bar.performTouchInput { swipe(start = center, end = center - Offset(0f, 90f * density)) }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
        composeRule.runOnIdle {
            assertEquals("linked", browser.stackAwareOverviewTabs.last().id)
            assertNull(browser.addressBarSwipeTargets.next)
        }
    }

    @Test
    fun horizontalSwipeFromNewTabButtonSwitchesWithoutClickingButton() {
        val browser = showBrowser(selectedId = "source")
        val button = composeRule.onNodeWithTag(AddressBarActionTestTags.action(AddressBarAction.NewTab))
        val density = composeRule.activity.resources.displayMetrics.density
        button.performTouchInput {
            swipe(start = center, end = center - Offset(110f * density, 0f))
        }
        composeRule.runOnIdle {
            assertEquals("linked", browser.selectedTabId)
            assertEquals(5, browser.activeTabs.size)
        }
        button.performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(6, browser.activeTabs.size) }
    }

    @Test
    fun upwardSwipeFromNewTabButtonOpensOverviewWithoutClickingButton() {
        val browser = showBrowser(selectedId = "source")
        val density = composeRule.activity.resources.displayMetrics.density
        composeRule.onNodeWithTag(AddressBarActionTestTags.action(AddressBarAction.NewTab))
            .performTouchInput {
                swipe(start = center, end = center - Offset(0f, 90f * density))
            }
        composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
        composeRule.runOnIdle {
            assertEquals("source", browser.selectedTabId)
            assertEquals(5, browser.activeTabs.size)
        }
    }

    @Test
    fun holdingNewTabButtonStillOpensPinnedTabs() {
        val browser = showBrowser(selectedId = "source")
        composeRule.onNodeWithTag(AddressBarActionTestTags.action(AddressBarAction.NewTab))
            .performTouchInput { longClick() }
        val emptyLabel = composeRule.activity.getString(R.string.pinned_tabs_empty)
        composeRule.onNodeWithText(emptyLabel).assertExists()
        composeRule.runOnIdle {
            assertEquals("source", browser.selectedTabId)
            assertEquals(5, browser.activeTabs.size)
        }
    }

    private fun showBrowser(selectedId: String, createStack: Boolean = true): BrowserController {
        lateinit var browser: BrowserController
        composeRule.runOnIdle {
            clearSession()
            val tabs = listOf("before", "source", "between", "linked", "after")
                .mapIndexed { index, id ->
                    BrowserTab(
                        id = id,
                        lastAccessedAt = index.toLong() + 1L,
                        title = id,
                        url = "data:text/html,$id",
                    )
                }
            BrowserSessionStore(composeRule.activity).saveTabsImmediately(tabs, selectedId)
            browser = BrowserController(composeRule.activity)
            controller = browser
            browser.updateAddressBarActionLayout(AddressBarActionLayout.Default)
            if (createStack) {
                assertNotNull(browser.createTabStack(listOf("source", "linked"), "Test", TabStackColor.Grape))
            }
        }
        composeRule.setContent {
            MaterialBrowserTheme { BrowserScreen(browser) }
        }
        return browser
    }

    private fun clearSession() {
        composeRule.activity.getSharedPreferences(
            BrowserSessionStore.PREFERENCES_NAME,
            Context.MODE_PRIVATE,
        ).edit().clear().commit()
    }
}
