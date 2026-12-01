package dev.sk2andy.materialbrowser.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.EdgeToEdgeSiteFixtureServer
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import dev.sk2andy.materialbrowser.shared.ui.TabOverviewChromeTestTags
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class TabOverviewSwipeInstrumentedTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val store = BrowserSessionStore(context)
    private val preferences =
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)

    @After
    fun clearSession() {
        preferences.edit().clear().commit()
    }

    @Test
    fun geckoCenteredSwipeMovesPageBeforeReleaseAndReturnsForShortPull() {
        assumeFalse(BuildConfig.SYSTEM_WEBVIEW_ONLY)
        assertInteractivePage(AndroidBrowserEngineKind.GeckoView, parked = false)
    }

    @Test
    fun systemWebViewParkedSwipeMovesPageBeforeReleaseAndReturnsForShortPull() {
        assertInteractivePage(AndroidBrowserEngineKind.SystemWebView, parked = true)
    }

    private fun assertInteractivePage(engine: AndroidBrowserEngineKind, parked: Boolean) {
        clearSession()
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        store.saveStartupAnimationEnabled(false)
        store.saveOpenHomeOnStartupEnabled(false)
        store.saveAddressBarDockingEnabled(true)
        store.saveAddressBarDocked(false)

        EdgeToEdgeSiteFixtureServer {
            """
                <!doctype html><meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Interactive swipe fixture</title>
                <body style="margin:0;background:#175b45;color:white"><h1>Live page</h1></body>
            """.trimIndent()
        }.use { server ->
            val tab = BrowserTab(
                id = "interactive-swipe",
                lastAccessedAt = System.currentTimeMillis(),
                url = server.fixtureUrl("/tab-swipe"),
            )
            assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
            val intent = Intent(context, MainActivity::class.java)
                .setAction("dev.sk2andy.materialbrowser.test.TAB_OVERVIEW_SWIPE")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                composeRule.waitUntil(timeoutMillis = 20_000L) {
                    var ready = false
                    scenario.onActivity { activity ->
                        val controller = activity.browserControllerForTesting()
                        ready = controller.selectedTab.title == "Interactive swipe fixture" &&
                            !controller.selectedTab.isLoading
                    }
                    ready
                }

                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    assertEquals(engine == AndroidBrowserEngineKind.GeckoView, controller.usesGeckoEngine)
                    if (parked) controller.parkAddressBarOnRight()
                }
                val addressTag = if (parked) AddressBarDockTestTags.EdgeTab else AddressBarTestTags.PrimaryField
                composeRule.waitUntil(timeoutMillis = 5_000L) {
                    composeRule.onAllNodes(hasTestTag(addressTag), useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
                val address = composeRule.onNodeWithTag(addressTag, useUnmergedTree = true)
                val root = composeRule.onRoot()
                val overview = composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root)
                composeRule.waitUntil(timeoutMillis = 10_000L) { visibleFixtureWidth() > 0 }
                val initialPixels = visibleFixtureWidth()
                val distanceDp = if (parked) 12f else 20f
                val density = context.resources.displayMetrics.density
                val delta = Offset(0f, -distanceDp * density)

                address.performTouchInput {
                    down(center)
                    moveBy(delta)
                }
                val shortPixels = awaitFixtureWidth(1 until (initialPixels - 4))
                overview.assertDoesNotExist()
                root.performTouchInput { up() }
                awaitFixtureWidth((initialPixels - 3)..(initialPixels + 3))
                overview.assertDoesNotExist()

                address.performTouchInput {
                    down(center)
                    moveBy(delta)
                    moveBy(Offset(0f, -112f * density))
                }
                awaitFixtureWidth(1 until (shortPixels - 10))
                overview.assertDoesNotExist()
                root.performTouchInput { up() }
                composeRule.waitUntil(timeoutMillis = 10_000L) {
                    composeRule.onAllNodes(
                        hasTestTag(TabOverviewChromeTestTags.Root),
                    ).fetchSemanticsNodes().isNotEmpty()
                }
                scenario.onActivity { activity ->
                    assertEquals(tab.id, activity.browserControllerForTesting().selectedTabId)
                }
            }
        }
    }

    private fun awaitFixtureWidth(expected: IntRange): Int {
        var actual = 0
        try {
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                actual = visibleFixtureWidth()
                actual in expected
            }
        } catch (failure: ComposeTimeoutException) {
            throw AssertionError("Expected fixture width in $expected pixels, got $actual", failure)
        }
        return actual
    }

    private fun visibleFixtureWidth(): Int {
        val screenshot = instrumentation.uiAutomation.takeScreenshot() ?: return 0
        return try {
            val row = IntArray(screenshot.width)
            screenshot.getPixels(row, 0, row.size, 0, screenshot.height / 2, row.size, 1)
            row.count { color ->
                Color.red(color) in 13..32 &&
                    Color.green(color) in 80..102 &&
                    Color.blue(color) in 58..80
            }
        } finally {
            screenshot.recycle()
        }
    }
}
