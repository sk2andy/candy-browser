package dev.sk2andy.materialbrowser.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.BLANK_URL
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.EdgeToEdgeSiteFixtureServer
import dev.sk2andy.materialbrowser.browser.HomePageSettings
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import dev.sk2andy.materialbrowser.data.TabOverviewMode
import dev.sk2andy.materialbrowser.data.TabPreviewStore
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

    @Test
    fun centeredSwipeShowsBothNeighborsAndLandsAtTheDrawerPosition() {
        withThreeTabs { scenario ->
            val address = composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
            val root = composeRule.onRoot()
            val density = context.resources.displayMetrics.density
            address.performTouchInput {
                down(center)
                moveBy(Offset(0f, -128f * density))
            }
            var heldBounds = DrawerPixels()
            composeRule.waitUntil(timeoutMillis = 8_000L) {
                val state = drawerPixels()
                heldBounds = state
                state.neighborsVisible && !heldBounds.center.isEmpty() && heldBounds.top >= 0
            }
            root.performTouchInput { up() }
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
            val releasedBounds = drawerPixels()
            assertTrue(
                "Held card $heldBounds differs from released card $releasedBounds",
                !releasedBounds.center.isEmpty() && releasedBounds.top >= 0 &&
                    kotlin.math.abs(heldBounds.center.first - releasedBounds.center.first) <= 8 &&
                    kotlin.math.abs(heldBounds.center.last - releasedBounds.center.last) <= 8 &&
                    kotlin.math.abs(heldBounds.top - releasedBounds.top) <= 12,
            )
            scenario.onActivity { assertEquals("00000000-0000-4000-8000-000000000002", it.browserControllerForTesting().selectedTabId) }
        }
    }

    @Test
    fun swipeFromHomeInCurrentTabShowsNeighborsWithoutWaitingForPageCapture() {
        withThreeTabs { scenario ->
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                controller.updateHomePageSettings(HomePageSettings(openHomeInCurrentTab = true))
                assertTrue(controller.openHomePage())
                assertEquals(BLANK_URL, controller.selectedTab.url)
            }
            val density = context.resources.displayMetrics.density
            composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
                .performTouchInput {
                    down(center)
                    moveBy(Offset(0f, -128f * density))
                }
            composeRule.waitUntil(timeoutMillis = 8_000L) { drawerPixels().neighborsVisible }
            composeRule.onRoot().performTouchInput { up() }
        }
    }

    @Test
    fun continuousSwipePastDrawerClosesOnlyTheSelectedTab() {
        withThreeTabs { scenario ->
            val address = composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
            val root = composeRule.onRoot()
            val density = context.resources.displayMetrics.density
            address.performTouchInput {
                down(center)
                moveBy(Offset(0f, -128f * density))
            }
            composeRule.waitUntil(timeoutMillis = 8_000L) { drawerPixels().neighborsVisible }
            root.performTouchInput {
                moveBy(Offset(0f, -110f * density))
                up()
            }
            composeRule.waitUntil(timeoutMillis = 8_000L) {
                var dismissed = false
                scenario.onActivity { activity ->
                    dismissed = activity.browserControllerForTesting().activeTabs.map(BrowserTab::id) ==
                        listOf("00000000-0000-4000-8000-000000000001", "00000000-0000-4000-8000-000000000003")
                }
                dismissed
            }
            scenario.onActivity { assertEquals("00000000-0000-4000-8000-000000000003", it.browserControllerForTesting().selectedTabId) }
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
        }
    }

    @Test
    fun shortOverdragSettlesInTheDrawerWithoutClosing() {
        withThreeTabs { scenario ->
            val address = composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
            val root = composeRule.onRoot()
            val density = context.resources.displayMetrics.density
            address.performTouchInput {
                down(center)
                moveBy(Offset(0f, -138f * density))
            }
            composeRule.waitUntil(timeoutMillis = 8_000L) { drawerPixels().neighborsVisible }
            root.performTouchInput { up() }
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertEquals(3, controller.activeTabs.size)
                assertEquals("00000000-0000-4000-8000-000000000002", controller.selectedTabId)
            }
        }
    }

    @Test
    fun geckoNaturalFirstSwipeAfterLongRelease() = verifyNaturalFirstSwipeAfterRelease(right = false, overdragDp = 62f)

    @Test
    fun geckoNaturalFirstRightSwipeAfterLongRelease() = verifyNaturalFirstSwipeAfterRelease(right = true, overdragDp = 34f)

    @Test
    fun geckoNaturalFirstSwipeAfterSnap() = verifyNaturalFirstSwipeAfterRelease(right = false, overdragDp = 0f)

    @Test
    fun geckoNaturalFirstSwipeAfterShortOpening() = verifyNaturalFirstSwipeAfterRelease(right = false, overdragDp = 0f, openingDp = 90f)

    @Test
    fun geckoTabButtonStillOpensOverviewAndPages() {
        assumeFalse(BuildConfig.SYSTEM_WEBVIEW_ONLY)
        withThreeTabs(resistancePercent = 90, engine = AndroidBrowserEngineKind.GeckoView) { scenario ->
            val ids = drawerFixtureTabIds()
            composeRule.onNodeWithTag(AddressBarTestTags.TabButton).performTouchInput { click() }
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.HeroPager).performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(SnoozeTestTags.overviewTab(ids.last())).performTouchInput { click() }
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                assertEquals(ids.last(), activity.browserControllerForTesting().selectedTabId)
                assertEquals(ids, activity.browserControllerForTesting().activeTabs.map(BrowserTab::id))
            }
        }
    }

    private fun verifyNaturalFirstSwipeAfterRelease(right: Boolean, overdragDp: Float, openingDp: Float = 128f) {
        assumeFalse(BuildConfig.SYSTEM_WEBVIEW_ONLY)
        withThreeTabs(resistancePercent = 90, engine = AndroidBrowserEngineKind.GeckoView) { scenario ->
            val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInWindow
            val ids = drawerFixtureTabIds()
            val nextId = if (right) ids.first() else ids.last()
            val releasedAt = releaseOpeningGesture(scenario, overdragDp, openingDp)
            // No Compose idle or semantics operation between the two distinct gestures.
            SystemClock.sleep(40L)
            val lateral = SystemClock.uptimeMillis()
            val swipeX = rootBounds.left + rootBounds.width * (if (right) 0.21f else 0.79f)
            val swipeDistance = rootBounds.width * (if (right) 0.58f else -0.58f)
            val swipeY = rootBounds.center.y
            injectTouch(lateral, MotionEvent.ACTION_DOWN, swipeX, swipeY)
            android.util.Log.i("Candy463Evidence", "Fresh down ${lateral - releasedAt} ms after release")
            repeat(14) { step ->
                SystemClock.sleep(8L)
                injectTouch(lateral, MotionEvent.ACTION_MOVE, swipeX + swipeDistance * (step + 1) / 14f, swipeY)
            }
            injectTouch(lateral, MotionEvent.ACTION_UP, swipeX + swipeDistance, swipeY)
            SystemClock.sleep(550L)
            composeRule.waitForIdle()
            val neighbor = composeRule.onNodeWithTag(SnoozeTestTags.overviewTab(nextId))
            val neighborCenter = neighbor.fetchSemanticsNode().boundsInWindow.center.x
            assertTrue("First real-time swipe must center the next card: $neighborCenter",
                kotlin.math.abs(neighborCenter - rootBounds.center.x) < rootBounds.width * 0.12f)
            neighbor.performTouchInput { click() }
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                assertEquals(nextId, activity.browserControllerForTesting().selectedTabId)
                assertEquals(ids, activity.browserControllerForTesting().activeTabs.map(BrowserTab::id))
            }
        }
    }

    @Test
    fun geckoNaturalContinuousOpeningSwipeStillDismissesOnlyItsSelectedTab() {
        assumeFalse(BuildConfig.SYSTEM_WEBVIEW_ONLY)
        withThreeTabs(resistancePercent = 90, engine = AndroidBrowserEngineKind.GeckoView) { scenario ->
            val ids = drawerFixtureTabIds()
            releaseOpeningGesture(scenario, overdragDp = 220f)
            composeRule.waitUntil(timeoutMillis = 8_000L) {
                var dismissed = false
                scenario.onActivity { activity ->
                    dismissed = activity.browserControllerForTesting().activeTabs.map(BrowserTab::id) == listOf(ids[0], ids[2])
                }
                dismissed
            }
            scenario.onActivity { assertEquals(ids[2], it.browserControllerForTesting().selectedTabId) }
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
        }
    }

    @Test
    fun geckoLowResistanceOpeningOvershootKeepsTabButSeparateDismissWorks() {
        assumeFalse(BuildConfig.SYSTEM_WEBVIEW_ONLY)
        withThreeTabs(resistancePercent = 10, engine = AndroidBrowserEngineKind.GeckoView) { scenario ->
            val ids = drawerFixtureTabIds()
            val root = composeRule.onRoot().fetchSemanticsNode().boundsInWindow
            val travel = 60f * context.resources.displayMetrics.density
            releaseOpeningGesture(scenario, overdragDp = 30f)
            SystemClock.sleep(650L)
            composeRule.waitForIdle()
            scenario.onActivity { assertEquals(ids, it.browserControllerForTesting().activeTabs.map(BrowserTab::id)) }
            val downTime = SystemClock.uptimeMillis()
            injectTouch(downTime, MotionEvent.ACTION_DOWN, root.center.x, root.center.y)
            repeat(10) { step ->
                SystemClock.sleep(15L)
                injectTouch(downTime, MotionEvent.ACTION_MOVE, root.center.x, root.center.y - travel * (step + 1) / 10f)
            }
            injectTouch(downTime, MotionEvent.ACTION_UP, root.center.x, root.center.y - travel)
            composeRule.waitUntil(timeoutMillis = 8_000L) {
                var dismissed = false
                scenario.onActivity { activity ->
                    dismissed = activity.browserControllerForTesting().activeTabs.map(BrowserTab::id) == listOf(ids[0], ids[2])
                }
                dismissed
            }
        }
    }

    @Test
    fun geckoFreshVerticalSwipeDuringOverdragReboundDoesNotDismiss() {
        assumeFalse(BuildConfig.SYSTEM_WEBVIEW_ONLY)
        withThreeTabs(resistancePercent = 90, engine = AndroidBrowserEngineKind.GeckoView) { scenario ->
            val root = composeRule.onRoot().fetchSemanticsNode().boundsInWindow
            val travel = 220f * context.resources.displayMetrics.density
            releaseOpeningGesture(scenario, overdragDp = 62f)
            SystemClock.sleep(40L)
            val downTime = SystemClock.uptimeMillis()
            injectTouch(downTime, MotionEvent.ACTION_DOWN, root.center.x, root.center.y)
            repeat(16) { step ->
                SystemClock.sleep(14L)
                injectTouch(downTime, MotionEvent.ACTION_MOVE, root.center.x, root.center.y - travel * (step + 1) / 16f)
            }
            injectTouch(downTime, MotionEvent.ACTION_UP, root.center.x, root.center.y - travel)
            SystemClock.sleep(550L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
            scenario.onActivity { activity ->
                assertEquals(drawerFixtureTabIds(), activity.browserControllerForTesting().activeTabs.map(BrowserTab::id))
            }
        }
    }

    @Test
    fun geckoFreshTapDuringOverdragReboundDoesNotOpenTab() {
        assumeFalse(BuildConfig.SYSTEM_WEBVIEW_ONLY)
        withThreeTabs(resistancePercent = 90, engine = AndroidBrowserEngineKind.GeckoView) { scenario ->
            val center = composeRule.onRoot().fetchSemanticsNode().boundsInWindow.center
            releaseOpeningGesture(scenario, overdragDp = 62f)
            SystemClock.sleep(40L)
            val downTime = SystemClock.uptimeMillis()
            injectTouch(downTime, MotionEvent.ACTION_DOWN, center.x, center.y)
            SystemClock.sleep(30L)
            injectTouch(downTime, MotionEvent.ACTION_UP, center.x, center.y)
            SystemClock.sleep(550L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
            scenario.onActivity { activity ->
                assertEquals(drawerFixtureTabIds(), activity.browserControllerForTesting().activeTabs.map(BrowserTab::id))
                assertEquals(drawerFixtureTabIds()[1], activity.browserControllerForTesting().selectedTabId)
            }
        }
    }

    private fun drawerFixtureTabIds() = (1..3).map { "00000000-0000-4000-8000-00000000000$it" }

    private fun releaseOpeningGesture(scenario: ActivityScenario<MainActivity>, overdragDp: Float, openingDp: Float = 128f): Long {
        val density = context.resources.displayMetrics.density
        val address = composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInWindow
        val x = address.center.x
        val y = address.center.y
        val opening = SystemClock.uptimeMillis()
        injectTouch(opening, MotionEvent.ACTION_DOWN, x, y)
        repeat(16) { step ->
            SystemClock.sleep(10L)
            injectTouch(opening, MotionEvent.ACTION_MOVE, x, y - openingDp * density * (step + 1) / 16f)
        }
        // Supply a new fixture preview after the actual address gesture begins. This keeps
        // the motion regression independent of asynchronous Gecko pixel-copy availability.
        scenario.onActivity { activity ->
            val controller = activity.browserControllerForTesting()
            assertTrue(controller.usesGeckoEngine)
            controller.previews[controller.selectedTabId] = Bitmap.createBitmap(320, 620, Bitmap.Config.ARGB_8888).apply {
                eraseColor(0xff175b45.toInt())
            }
        }
        // Wait only before releasing the first finger, for cached previews and the snap.
        composeRule.waitUntil(timeoutMillis = 8_000L) {
            val pixels = drawerPixels()
            if (openingDp >= 128f) pixels.neighborsVisible else pixels.top > 80f * density
        }
        val snappedTop = drawerPixels().top
        if (overdragDp > 0f) {
            repeat(8) { step ->
                SystemClock.sleep(10L)
                injectTouch(opening, MotionEvent.ACTION_MOVE, x, y - (openingDp + overdragDp * (step + 1) / 8f) * density)
            }
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                val top = drawerPixels().top
                top >= 0 && top < snappedTop - 8f * density
            }
        }
        injectTouch(opening, MotionEvent.ACTION_UP, x, y - (openingDp + overdragDp) * density)
        return SystemClock.uptimeMillis()
    }

    private fun injectTouch(downTime: Long, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            assertTrue("Failed to inject pointer event $action", instrumentation.uiAutomation.injectInputEvent(event, true))
        } finally {
            event.recycle()
        }
    }

    @Test
    fun openingOvershootAtLowResistanceKeepsCardAndSeparateSwipeCanStillCloseIt() {
        withThreeTabs(resistancePercent = 10) { scenario ->
            val selectedId = "00000000-0000-4000-8000-000000000002"
            val cardTag = SnoozeTestTags.overviewTab(selectedId)
            val density = context.resources.displayMetrics.density
            val address = composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
            address.performTouchInput {
                down(center)
                moveBy(Offset(0f, -128f * density))
            }
            composeRule.waitUntil(timeoutMillis = 8_000L) { drawerPixels().neighborsVisible }
            composeRule.onRoot().performTouchInput {
                moveBy(Offset(0f, -30f * density))
                up()
            }
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val ids = activity.browserControllerForTesting().activeTabs.map(BrowserTab::id)
                assertEquals("Opening the drawer must not close the selected tab", 3, ids.size)
                assertTrue(selectedId in ids)
            }

            // The identical 30 dp travel, performed separately on the card, is still enough
            // under the user's existing low-resistance setting.
            composeRule.onNodeWithTag(cardTag).performTouchInput {
                down(center)
                moveBy(Offset(0f, -30f * density))
                up()
            }
            composeRule.waitUntil(timeoutMillis = 8_000L) {
                var dismissed = false
                scenario.onActivity { activity ->
                    dismissed = selectedId !in activity.browserControllerForTesting().activeTabs.map(BrowserTab::id)
                }
                dismissed
            }
        }
    }

    @Test
    fun reversingAfterBreakingThroughKeepsTheTab() {
        withThreeTabs { scenario ->
            val density = context.resources.displayMetrics.density
            composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
                .performTouchInput {
                    down(center)
                    moveBy(Offset(0f, -128f * density))
                }
            composeRule.waitUntil(timeoutMillis = 8_000L) { drawerPixels().neighborsVisible }
            composeRule.onRoot().performTouchInput {
                moveBy(Offset(0f, -140f * density))
                moveBy(Offset(0f, 130f * density))
                up()
            }
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                assertEquals(3, activity.browserControllerForTesting().activeTabs.size)
            }
        }
    }

    @Test
    fun pinnedTabSurvivesLongOverdrag() {
        withThreeTabs(pinned = true) { scenario ->
            val address = composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
            val root = composeRule.onRoot()
            val density = context.resources.displayMetrics.density
            address.performTouchInput {
                down(center)
                moveBy(Offset(0f, -238f * density))
            }
            root.performTouchInput { up() }
            composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root).assertExists()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertEquals(3, controller.activeTabs.size)
                assertEquals("00000000-0000-4000-8000-000000000002", controller.selectedTabId)
                assertTrue(controller.selectedTab.isPinned)
            }
        }
    }

    @Test
    fun pullDownOnPinnedCardClosesOverviewWithoutChangingTabs() {
        withThreeTabs(pinned = true) { scenario ->
            val selectedId = "00000000-0000-4000-8000-000000000002"
            val overview = composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root)
            val density = context.resources.displayMetrics.density
            composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
                .performTouchInput {
                    down(center)
                    moveBy(Offset(0f, -128f * density))
                    up()
                }
            val cardTag = SnoozeTestTags.overviewTab(selectedId)
            val card = composeRule.onNodeWithTag(cardTag)
            composeRule.waitUntil(timeoutMillis = 8_000L) {
                composeRule.onAllNodes(hasTestTag(cardTag)).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()

            card.performTouchInput {
                down(center)
                moveBy(Offset(0f, 35f * density))
                up()
            }
            overview.assertExists()

            card.performTouchInput {
                down(center)
                moveBy(Offset(0f, 110f * density))
                moveBy(Offset(0f, -80f * density))
                up()
            }
            overview.assertExists()

            card.performTouchInput {
                down(center)
                moveBy(Offset(0f, 75f * density))
                up()
            }
            overview.assertDoesNotExist()
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertEquals(3, controller.activeTabs.size)
                assertEquals(selectedId, controller.selectedTabId)
                assertTrue(controller.selectedTab.isPinned)
            }
        }
    }

    @Test
    fun pullDownExpandsCardBeforeReleaseAndOpensFocusedNeighbor() {
        withThreeTabs { scenario ->
            val density = context.resources.displayMetrics.density
            val overview = composeRule.onNodeWithTag(TabOverviewChromeTestTags.Root)
            composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
                .performTouchInput {
                    down(center)
                    moveBy(Offset(0f, -128f * density))
                    up()
                }
            overview.assertExists()
            composeRule.waitForIdle()
            val selectedCard = composeRule.onNodeWithTag(
                SnoozeTestTags.overviewTab("00000000-0000-4000-8000-000000000002"),
            )
            val initialWidth = visibleFixtureWidth()
            selectedCard.performTouchInput {
                down(center)
                moveBy(Offset(0f, 25f * density))
            }
            val firstWidth = awaitFixtureWidth((initialWidth + 4)..Int.MAX_VALUE)
            composeRule.onRoot().performTouchInput { moveBy(Offset(0f, 30f * density)) }
            awaitFixtureWidth((firstWidth + 4)..Int.MAX_VALUE)
            composeRule.onRoot().performTouchInput { up() }
            composeRule.waitForIdle()
            overview.assertExists()

            composeRule.onNodeWithTag(TabOverviewChromeTestTags.HeroPager)
                .performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
            val neighborId = "00000000-0000-4000-8000-000000000003"
            composeRule.onNodeWithTag(SnoozeTestTags.overviewTab(neighborId))
                .performTouchInput {
                    down(center)
                    moveBy(Offset(0f, 110f * density))
                    up()
                }
            composeRule.waitForIdle()
            overview.assertDoesNotExist()
            scenario.onActivity { activity ->
                assertEquals(neighborId, activity.browserControllerForTesting().selectedTabId)
            }
        }
    }

    private fun withThreeTabs(
        pinned: Boolean = false,
        resistancePercent: Int = 40,
        engine: AndroidBrowserEngineKind = AndroidBrowserEngineKind.SystemWebView,
        block: (ActivityScenario<MainActivity>) -> Unit,
    ) {
        clearSession()
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        store.saveStartupAnimationEnabled(false)
        store.saveOpenHomeOnStartupEnabled(false)
        store.saveTabOverviewMode(TabOverviewMode.Hero)
        store.saveAutomaticTabSortingEnabled(false)
        store.saveDismissResistancePercent(resistancePercent)

        EdgeToEdgeSiteFixtureServer {
            """
                <!doctype html><meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Drawer gesture fixture</title><body style="margin:0;background:#175b45"></body>
            """.trimIndent()
        }.use { server ->
            val tabIds = listOf("00000000-0000-4000-8000-000000000001", "00000000-0000-4000-8000-000000000002", "00000000-0000-4000-8000-000000000003")
            val previews = TabPreviewStore(context)
            val tabs = tabIds.mapIndexed { index, id ->
                val bitmap = Bitmap.createBitmap(320, 620, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(listOf(0xffde1946, 0xff175b45, 0xff244de8)[index].toInt())
                assertTrue(previews.save(id, bitmap))
                bitmap.recycle()
                BrowserTab(
                    id = id,
                    lastAccessedAt = System.currentTimeMillis(),
                    url = server.fixtureUrl("/$id"),
                    isPinned = pinned && index == 1,
                )
            }
            assertTrue(store.saveTabsImmediately(tabs, "00000000-0000-4000-8000-000000000002"))
            val intent = Intent(context, MainActivity::class.java)
                .setAction("dev.sk2andy.materialbrowser.test.TAB_OVERVIEW_SWIPE")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            try {
                ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                    composeRule.waitUntil(timeoutMillis = 20_000L) {
                        var ready = false
                        scenario.onActivity { activity ->
                            val controller = activity.browserControllerForTesting()
                            ready = controller.selectedTab.title == "Drawer gesture fixture" &&
                                tabIds.all { controller.previews[it] != null }
                        }
                        ready
                    }
                    if (engine == AndroidBrowserEngineKind.GeckoView) {
                        composeRule.waitUntil(timeoutMillis = 10_000L) { visibleFixtureWidth() > 0 }
                    }
                    block(scenario)
                }
            } finally {
                tabIds.forEach { previews.delete(it) }
            }
        }
    }

    private data class DrawerPixels(
        val center: IntRange = IntRange.EMPTY,
        val neighborsVisible: Boolean = false,
        val top: Int = -1,
    )

    private fun drawerPixels(): DrawerPixels {
        val screenshot = instrumentation.uiAutomation.takeScreenshot()
            ?: return DrawerPixels()
        return try {
            val row = IntArray(screenshot.width)
            screenshot.getPixels(row, 0, row.size, 0, screenshot.height / 2, row.size, 1)
            val green = row.indices.filter { x -> isFixtureGreen(row[x]) }
            val left = row.take(row.size / 2).count { Color.red(it) > 176 && Color.green(it) < 70 }
            val right = row.drop(row.size / 2).count { Color.blue(it) > 175 && Color.red(it) < 85 }
            val column = IntArray(screenshot.height)
            screenshot.getPixels(column, 0, 1, screenshot.width / 2, 0, 1, column.size)
            DrawerPixels(
                center = (green.firstOrNull() ?: 0)..(green.lastOrNull() ?: -1),
                neighborsVisible = left > 8 && right > 8,
                top = column.indexOfFirst(::isFixtureGreen),
            )
        } finally {
            screenshot.recycle()
        }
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
                scenario.onActivity { activity ->
                    val cached = Bitmap.createBitmap(320, 620, Bitmap.Config.ARGB_8888)
                    cached.eraseColor(Color.RED)
                    activity.browserControllerForTesting().previews[tab.id] = cached
                }
                val distanceDp = if (parked) 12f else 20f
                val density = context.resources.displayMetrics.density
                val delta = Offset(0f, -distanceDp * density)

                address.performTouchInput {
                    down(center)
                    moveBy(delta)
                }
                val shortPixels = awaitFixtureWidth(1 until (initialPixels - 4))
                composeRule.waitUntil(timeoutMillis = 3_000L) {
                    var refreshed = false
                    scenario.onActivity { activity ->
                        val preview = activity.browserControllerForTesting().previews[tab.id]
                        refreshed = preview != null &&
                            isFixtureGreen(preview.getPixel(preview.width / 2, preview.height / 2))
                    }
                    refreshed
                }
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
            row.count(::isFixtureGreen)
        } finally {
            screenshot.recycle()
        }
    }
    private fun isFixtureGreen(color: Int): Boolean =
        Color.red(color) in 13..32 && Color.green(color) in 80..102 && Color.blue(color) in 58..80
}
