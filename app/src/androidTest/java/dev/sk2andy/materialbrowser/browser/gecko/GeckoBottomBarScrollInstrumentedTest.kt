package dev.sk2andy.materialbrowser.browser.gecko

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.down
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.BrowserChromeScrollRules
import dev.sk2andy.materialbrowser.browser.BrowserChromeScrollState
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollEvent
import dev.sk2andy.materialbrowser.browser.BrowserEngineScrollListener
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.StartupAddressFocusMode
import dev.sk2andy.materialbrowser.browser.actions.BrowserContentTargetListener
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import dev.sk2andy.materialbrowser.data.sync.AndroidSyncCacheStore
import dev.sk2andy.materialbrowser.data.sync.AndroidSyncVaultStore
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineCommand
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineCommandType
import dev.sk2andy.materialbrowser.ui.AddressBarDockTestTags
import dev.sk2andy.materialbrowser.ui.AddressBarTestTags
import dev.sk2andy.materialbrowser.ui.StatusBarStaticOverlayHost
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.PanZoomController
import org.mozilla.geckoview.ScreenLength

@RunWith(AndroidJUnit4::class)
class GeckoBottomBarScrollInstrumentedTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val store by lazy { BrowserSessionStore(context) }
    private val preferences by lazy {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    @Before
    fun setUp() {
        clearState()
        GestureOnboardingStore(context).markCompleted()
        store.saveAndroidBrowserEngineKind(AndroidBrowserEngineKind.GeckoView)
        store.saveStartupAnimationEnabled(false)
        store.saveOpenHomeOnStartupEnabled(false)
        store.saveExternalLinkPreviewEnabled(false)
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
    }

    @After
    fun tearDown() = clearState()

    @Test
    fun realGeckoScrollDelegateAndControllerKeepPillStateInSyncPerTab() {
        LongPageFixtureServer().use { server ->
            assertRealGeckoScrollDelegate(server)
        }
        assertControllerTabIsolation()
    }

    @Test
    fun fullHideSettingKeepsGeckoPageSizeAndRevealsPillOnReverseScroll() {
        assertFullHideOnScroll(AndroidBrowserEngineKind.GeckoView)
    }

    @Test
    fun fullHideSettingKeepsWebViewPageSizeAndRevealsPillOnReverseScroll() {
        assertFullHideOnScroll(AndroidBrowserEngineKind.SystemWebView)
    }

    private fun assertFullHideOnScroll(engine: AndroidBrowserEngineKind) {
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        assertFalse(store.loadHideAddressBarOnScrollEnabled())
        store.saveStartupAddressFocusMode(StartupAddressFocusMode.Never)
        LongPageFixtureServer().use { server ->
            prepareVisibleLongPage(server.url)
            ActivityScenario.launch<MainActivity>(mainActivityIntent()).use { scenario ->
                awaitController(scenario) {
                    it.selectedTab.title == READY_TITLE && !it.selectedTab.isLoading &&
                        it.selectedBrowserEngineViewForTesting()?.isAttachedToWindow == true
                }
                val device = UiDevice.getInstance(instrumentation)
                val width = device.displayWidth
                val height = device.displayHeight
                val field = composeRule.onNodeWithTag(
                    AddressBarTestTags.PrimaryField,
                    useUnmergedTree = true,
                )
                val compact = composeRule.onNodeWithTag(
                    AddressBarDockTestTags.CompactContent,
                    useUnmergedTree = true,
                )
                fun swipe(up: Boolean) {
                    val upper = height / 3
                    val lower = height * 2 / 3
                    assertTrue(device.swipe(width / 2, if (up) lower else upper,
                        width / 2, if (up) upper else lower, 40))
                }
                fun viewHeight(): Int {
                    var value = 0
                    scenario.onActivity { activity ->
                        value = requireNotNull(
                            activity.browserControllerForTesting().selectedBrowserEngineViewForTesting(),
                        ).height
                    }
                    assertTrue(value > 0)
                    return value
                }
                fun awaitChrome() {
                    composeRule.waitUntil(TIMEOUT_MILLIS) {
                        composeRule.onAllNodesWithTag(
                            AddressBarTestTags.PrimaryField,
                            useUnmergedTree = true,
                        ).fetchSemanticsNodes().isNotEmpty()
                    }
                    field.assertIsDisplayed()
                }
                fun capture(name: String) {
                    if (engine != AndroidBrowserEngineKind.GeckoView ||
                        InstrumentationRegistry.getArguments().getString("capture_full_hide_evidence") != "true"
                    ) return
                    val directory = File(requireNotNull(context.getExternalFilesDir(null)), "full-hide-evidence")
                    directory.mkdirs()
                    SystemClock.sleep(400)
                    assertTrue(device.takeScreenshot(File(directory, name)))
                }

                awaitChrome()
                val originalHeight = viewHeight()
                swipe(up = true)
                awaitController(scenario) { it.isBottomBarCompact }
                compact.assertIsDisplayed()
                capture("01-default-compact.png")

                // Use a fresh tab for the second gesture so the first renderer's fling
                // cannot compact the address bar while changing the setting.
                val secondUrl = "${server.url}?second"
                scenario.onActivity {
                    assertTrue(it.browserControllerForTesting().openUrl(secondUrl, inNewTab = true))
                }
                awaitController(scenario) {
                    it.selectedTab.url == secondUrl && it.selectedTab.title == READY_TITLE &&
                        !it.selectedTab.isLoading && !it.isBottomBarCompact &&
                        it.selectedBrowserEngineViewForTesting()?.isAttachedToWindow == true
                }
                scenario.onActivity {
                    it.browserControllerForTesting().updateHideAddressBarOnScrollEnabled(true)
                }
                assertTrue(store.loadHideAddressBarOnScrollEnabled())
                awaitChrome()
                swipe(up = true)
                awaitController(scenario) { it.isBottomBarCompact }
                composeRule.waitForIdle()
                compact.assertDoesNotExist()
                field.assertDoesNotExist()
                assertEquals(originalHeight, viewHeight())
                capture("02-option-on-hidden.png")

                swipe(up = false)
                awaitController(scenario) { !it.isBottomBarCompact }
                awaitChrome()
                assertEquals(originalHeight, viewHeight())
                capture("03-reverse-scroll-revealed.png")
            }
        }
    }

    @Test
    fun geckoCompletedLoadCanCompactWithoutHidingEvenWithScrollHideEnabled() {
        assertCompactAfterLoad(AndroidBrowserEngineKind.GeckoView)
    }

    @Test
    fun webViewCompletedLoadCanCompactWithoutHidingEvenWithScrollHideEnabled() {
        assertCompactAfterLoad(AndroidBrowserEngineKind.SystemWebView)
    }

    private fun assertCompactAfterLoad(engine: AndroidBrowserEngineKind) {
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        assertFalse(store.loadCompactAddressBarAfterLoadEnabled())
        store.saveStartupAddressFocusMode(StartupAddressFocusMode.Never)
        LongPageFixtureServer().use { server ->
            prepareVisibleLongPage(server.url)
            ActivityScenario.launch<MainActivity>(mainActivityIntent()).use { scenario ->
                val field = composeRule.onNodeWithTag(AddressBarTestTags.PrimaryField, useUnmergedTree = true)
                val compact = composeRule.onNodeWithTag(AddressBarDockTestTags.CompactContent, useUnmergedTree = true)
                fun awaitPage(url: String) {
                    awaitController(scenario) {
                        it.selectedTab.url == url && it.selectedTab.title == READY_TITLE &&
                            !it.selectedTab.isLoading &&
                            it.selectedBrowserEngineViewForTesting()?.isAttachedToWindow == true
                    }
                }
                fun capture(name: String) {
                    if (engine != AndroidBrowserEngineKind.GeckoView ||
                        InstrumentationRegistry.getArguments().getString("capture_compact_load_evidence") != "true"
                    ) return
                    val directory = File(requireNotNull(context.getExternalFilesDir(null)), "compact-load-evidence")
                    directory.mkdirs()
                    SystemClock.sleep(400)
                    assertTrue(UiDevice.getInstance(instrumentation).takeScreenshot(File(directory, name)))
                }

                awaitPage(server.url)
                field.assertIsDisplayed()
                compact.assertDoesNotExist()
                capture("01-default-expanded-after-load.png")

                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    controller.updateHideAddressBarOnScrollEnabled(true)
                    controller.updateCompactAddressBarAfterLoadEnabled(true)
                    assertTrue(controller.openUrl("${server.url}?compact"))
                }
                assertTrue(store.loadCompactAddressBarAfterLoadEnabled())
                awaitPage("${server.url}?compact")
                awaitController(scenario) { it.isBottomBarCompactFromLoad }
                compact.assertIsDisplayed()
                field.assertDoesNotExist()
                capture("02-option-on-compact-after-load.png")

                compact.performTouchInput { down(center); up() }
                awaitController(scenario) { !it.isBottomBarCompactFromLoad }
                composeRule.waitUntil(timeoutMillis = TIMEOUT_MILLIS) { field.isDisplayed() }
                field.assertIsDisplayed()
                compact.assertDoesNotExist()

                // A manual dock stays docked across the next successful navigation.
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    controller.updateAddressBarDockingEnabled(true)
                    controller.updateAddressBarDocked(true)
                    assertTrue(controller.openUrl("${server.url}?docked"))
                }
                awaitPage("${server.url}?docked")
                awaitController(scenario) { it.isAddressBarDocked && !it.isBottomBarCompactFromLoad }
                composeRule.onNodeWithTag(AddressBarDockTestTags.EdgeTab, useUnmergedTree = true)
                    .assertIsDisplayed()
            }
        }
    }

    @Test
    fun viewportSwipesTogglePillOnNonScrollingGeckoPage() {
        LongPageFixtureServer(
            html = """
                <!doctype html>
                <meta name="viewport" content="width=device-width,initial-scale=1">
                <title>$READY_TITLE</title>
                <style>html,body{margin:0;height:100%;overflow:hidden}</style>
                <canvas style="width:100%;height:100%"></canvas>
            """.trimIndent(),
        ).use { server ->
            store.saveAddressBarSwipeModeEnabled(true)
            prepareVisibleLongPage(server.url)
            ActivityScenario.launch<MainActivity>(mainActivityIntent()).use { scenario ->
                awaitController(scenario) { controller ->
                    controller.selectedTab.title == READY_TITLE &&
                        !controller.selectedTab.isLoading &&
                        controller.selectedGeckoViewForTesting()?.isAttachedToWindow == true &&
                        controller.selectedBrowserEngineScrollMetrics()?.offsetPx == 0
                }
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    val view = requireNotNull(controller.selectedGeckoViewForTesting())
                    val host = generateSequence(view.parent) { it.parent }
                        .filterIsInstance<StatusBarStaticOverlayHost>()
                        .first()
                    assertTrue(controller.isAddressBarSwipeModeEnabled)
                    assertFalse(controller.isBottomBarCompact)
                    dispatchViewportSwipe(host, distanceDp = -40f)
                }
                awaitController(scenario) { it.isBottomBarCompact }
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    val view = requireNotNull(controller.selectedGeckoViewForTesting())
                    val host = generateSequence(view.parent) { it.parent }
                        .filterIsInstance<StatusBarStaticOverlayHost>()
                        .first()
                    assertTrue(controller.selectedBrowserEngineScrollMetrics()?.offsetPx == 0)
                    dispatchViewportSwipe(host, distanceDp = 32f)
                }
                awaitController(scenario) { !it.isBottomBarCompact }
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    assertTrue(controller.selectedBrowserEngineScrollMetrics()?.offsetPx == 0)
                    assertFalse(controller.selectedTab.isLoading)
                }
            }
        }
    }

    @Test
    fun swipeModeIgnoresRendererScrollAndRejectsDepartingTabGestures() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var session: FakeEngineSession
            lateinit var firstTabId: String
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                firstTabId = controller.selectedTabId
                session = FakeEngineSession(firstTabId)
                controller.installGeckoEngineSessionForTesting(session)
                controller.updateAddressBarSwipeModeEnabled(true)
                session.emitScroll(0)
                session.emitScroll(500)
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertFalse(controller.isBottomBarCompact)
                controller.onAddressBarSwipe(
                    firstTabId,
                    controller.engineViewRevision - 1,
                    compact = true,
                )
                assertFalse(controller.isBottomBarCompact)
                controller.onAddressBarSwipe(firstTabId, controller.engineViewRevision, compact = true)
                assertTrue(controller.isBottomBarCompact)
                session.emitScroll(0)
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertTrue(controller.isBottomBarCompact)
                controller.createTab()
                controller.onAddressBarSwipe(firstTabId, controller.engineViewRevision, compact = true)
                assertFalse(controller.isBottomBarCompact)
                controller.selectTab(firstTabId)
                controller.updateAddressBarSwipeModeEnabled(false)
                controller.onAddressBarSwipe(firstTabId, controller.engineViewRevision, compact = false)
                assertTrue(controller.isBottomBarCompact)
                session.emitScroll(0)
            }
            awaitController(scenario) { !it.isBottomBarCompact }
        }
    }

    private fun dispatchViewportSwipe(host: View, distanceDp: Float) {
        val downTime = SystemClock.uptimeMillis()
        val x = host.width / 2f
        val startY = host.height / 2f
        val distancePx = distanceDp * host.resources.displayMetrics.density
        listOf(
            MotionEvent.ACTION_DOWN to startY,
            MotionEvent.ACTION_MOVE to startY + distancePx / 2f,
            MotionEvent.ACTION_MOVE to startY + distancePx,
            MotionEvent.ACTION_UP to startY + distancePx,
        ).forEachIndexed { index, (action, y) ->
            val event = MotionEvent.obtain(downTime, downTime + index * 16L, action, x, y, 0)
            try {
                host.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
    }

    @Test
    fun realGeckoScrollbarPortReadsAndMovesLongDocument() {
        LongPageFixtureServer().use { server ->
            prepareVisibleLongPage(server.url)
            ActivityScenario.launch<MainActivity>(mainActivityIntent()).use { scenario ->
                awaitController(scenario) { controller ->
                    val view = controller.selectedGeckoViewForTesting()
                    view?.let { candidate ->
                        candidate.isAttachedToWindow && candidate.width > 0 && candidate.height > 0
                    } == true &&
                        (controller.selectedBrowserEngineScrollMetrics()
                            ?.let { metrics -> metrics.scrollRangePx > 0 } ?: false)
                }

                var targetOffsetPx = 0
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    val metrics = requireNotNull(controller.selectedBrowserEngineScrollMetrics())
                    targetOffsetPx = metrics.scrollRangePx / 2
                    assertTrue(targetOffsetPx > 0)
                    assertTrue(controller.scrollSelectedBrowserEngineToVerticalOffset(targetOffsetPx))
                }
                awaitController(scenario) { controller ->
                    controller.selectedBrowserEngineScrollMetrics()
                        ?.offsetPx
                        ?.let { offsetPx -> offsetPx >= targetOffsetPx / 2 }
                        ?: false
                }
            }
        }
    }

    @Test
    fun customScrollbarReplacesGeckoRootIndicatorWithoutChangingNestedScrollbars() {
        LongPageFixtureServer(
            html = """
                <!doctype html>
                <meta name="viewport" content="width=device-width,initial-scale=1">
                <title>$READY_TITLE</title>
                <style>
                  html { overflow-y: scroll; scrollbar-width: thin !important; scrollbar-gutter: stable; }
                  body { margin: 0; min-height: 6000px; }
                  #nested { height: 100px; overflow-y: scroll; scrollbar-width: thin; }
                </style>
                <div id="nested"><div style="height:300px">Nested scrolling</div></div>
                <script>
                  const nested = document.getElementById("nested");
                  const baseline = document.documentElement.clientWidth;
                  setInterval(() => {
                    const root = getComputedStyle(document.documentElement);
                    const widthStatus = document.documentElement.clientWidth === baseline ? "original" : "changed";
                    document.title = root.scrollbarWidth + "/" + getComputedStyle(nested).scrollbarWidth +
                        "/" + root.scrollbarGutter + "/" + widthStatus;
                  }, 100);
                </script>
            """.trimIndent(),
        ).use { server ->
            prepareVisibleLongPage(server.url)
            store.saveScrollBarEnabled(false)
            ActivityScenario.launch<MainActivity>(mainActivityIntent()).use { scenario ->
                awaitController(scenario) { it.selectedTab.title == "thin/thin/stable/original" }
                scenario.onActivity { it.browserControllerForTesting().updateScrollBarEnabled(true) }
                awaitController(scenario) {
                    it.selectedTab.title.startsWith("none/thin/stable/") &&
                        (it.selectedBrowserEngineScrollMetrics()?.scrollRangePx ?: 0) > 0
                }
                scenario.onActivity { it.browserControllerForTesting().updateScrollBarEnabled(false) }
                awaitController(scenario) { it.selectedTab.title == "thin/thin/stable/original" }
            }
        }
    }

    @Test
    fun mainActivityScrollbarThumbDragMovesRealGeckoDocumentAndKeepsSemantics() {
        LongPageFixtureServer().use { server ->
            prepareVisibleLongPage(server.url)
            ActivityScenario.launch<MainActivity>(mainActivityIntent()).use { scenario ->
                awaitController(scenario) { controller ->
                    val view = controller.selectedGeckoViewForTesting()
                    controller.selectedTab.title == READY_TITLE &&
                        view?.let { candidate ->
                            candidate.isAttachedToWindow &&
                                candidate.width > 0 &&
                                candidate.height > 0
                        } == true &&
                        (controller.selectedBrowserEngineScrollMetrics()
                            ?.let { metrics -> metrics.scrollRangePx > MINIMUM_SCROLL_RANGE_PX }
                            ?: false)
                }

                val description = context.getString(R.string.scroll_bar_content_description)
                composeRule.waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
                    composeRule.onAllNodesWithContentDescription(description)
                        .fetchSemanticsNodes().isNotEmpty()
                }
                val scrollBar = composeRule.onNodeWithContentDescription(description)
                    .assertIsDisplayed()

                var expectedOffsetPx = 0
                scenario.onActivity { activity ->
                    val range = requireNotNull(
                        activity.browserControllerForTesting().selectedBrowserEngineScrollMetrics(),
                    ).scrollRangePx
                    expectedOffsetPx = (range * SEMANTICS_REVEAL_FRACTION).toInt()
                }
                scrollBar.performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                    assertTrue(setProgress(SEMANTICS_REVEAL_FRACTION))
                }
                awaitController(scenario) { controller ->
                    controller.selectedBrowserEngineScrollMetrics()
                        ?.offsetPx
                        ?.let { offsetPx -> offsetPx in expectedOffsetPx - 8..expectedOffsetPx + 8 }
                        ?: false
                }
                val relativeWheelDeltaPx = 200
                scenario.onActivity { activity ->
                    assertTrue(
                        activity.browserControllerForTesting()
                            .scrollSelectedBrowserEngineByVerticalOffset(relativeWheelDeltaPx),
                    )
                }
                awaitController(scenario) {
                    val relativeTarget = expectedOffsetPx + relativeWheelDeltaPx
                    it.selectedBrowserEngineScrollMetrics()
                        ?.offsetPx
                        ?.let { offsetPx -> offsetPx in relativeTarget - 8..relativeTarget + 8 }
                        ?: false
                }
                scrollBar.performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                    assertTrue(setProgress(0f))
                }
                awaitController(scenario) { controller ->
                    controller.selectedBrowserEngineScrollMetrics()
                        ?.offsetPx
                        ?.let { offsetPx -> offsetPx <= TOP_OFFSET_TOLERANCE_PX }
                        ?: false
                }

                val initialOffsetPx = scenario.selectedScrollOffsetPx()
                scrollBar.performTouchInput {
                    down(center)
                    moveBy(Offset(x = 0f, y = THUMB_DRAG_DISTANCE_PX))
                    up()
                }
                awaitController(scenario) { controller ->
                    controller.selectedBrowserEngineScrollMetrics()
                        ?.offsetPx
                        ?.let { offsetPx -> offsetPx > initialOffsetPx + MINIMUM_DRAG_SCROLL_PX }
                        ?: false
                }

                val semantics = scrollBar.assertIsDisplayed().fetchSemanticsNode().config
                val progress = semantics[SemanticsProperties.ProgressBarRangeInfo]
                assertTrue("Scrollbar progress did not advance", progress.current > 0f)
                assertTrue(
                    "Scrollbar progress action disappeared after drag",
                    semantics.contains(SemanticsActions.SetProgress),
                )
            }
        }
    }

    @Test
    fun firstDocumentScrollbarRevealsAndDragsFromPhysicalTouches() {
        val device = UiDevice.getInstance(instrumentation)
        val width = device.displayWidth
        val height = device.displayHeight
        val description = context.getString(R.string.scroll_bar_content_description)
        LongPageFixtureServer().use { server ->
            prepareVisibleLongPage(server.url)
            ActivityScenario.launch<MainActivity>(mainActivityIntent()).use { scenario ->
                awaitController(scenario) {
                    it.selectedTab.title == READY_TITLE &&
                        it.selectedGeckoViewForTesting()?.isAttachedToWindow == true &&
                        (it.selectedBrowserEngineScrollMetrics()?.scrollRangePx ?: 0) > MINIMUM_SCROLL_RANGE_PX
                }
                val first = runCatching {
                    checkThumbAfterPhysicalPageSwipe(scenario, width, height, description)
                }
                scenario.onActivity { it.browserControllerForTesting().reload() }
                awaitController(scenario) {
                    it.selectedTab.title == READY_TITLE && !it.selectedTab.isLoading &&
                        (it.selectedBrowserEngineScrollMetrics()?.scrollRangePx ?: 0) > MINIMUM_SCROLL_RANGE_PX
                }
                val reloaded = runCatching {
                    checkThumbAfterPhysicalPageSwipe(scenario, width, height, description)
                }
                println("Scrollbar physical audit result: first=$first reloaded=$reloaded")
                first.getOrThrow()
                reloaded.getOrThrow()
            }
        }
    }

    @Test
    fun physicalScrollbarDragKeepsHeldGripAndDoesNotBlockPageAfterFading() {
        val page = """
            <!doctype html>
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>$READY_TITLE</title>
            <style>html,body{margin:0;background:#211911;color:white}main{height:9000px}</style>
            <main>Long scrollbar fixture</main>
            <script>
                addEventListener("pointerdown", () => fetch("/pointer-sample"), { passive: true });
            </script>
        """.trimIndent()
        val documentTouches = AtomicInteger()
        LongPageFixtureServer(page, onFixtureRequest = { request ->
            if (request.startsWith("GET /pointer-sample ")) documentTouches.incrementAndGet()
        }).use { server ->
            prepareVisibleLongPage(server.url)
            ActivityScenario.launch<MainActivity>(mainActivityIntent()).use { scenario ->
                awaitController(scenario) {
                    it.selectedTab.title == READY_TITLE && !it.selectedTab.isLoading &&
                        (it.selectedBrowserEngineScrollMetrics()?.scrollRangePx ?: 0) > 16000
                }
                val scrollBar = composeRule.onNodeWithContentDescription(
                    context.getString(R.string.scroll_bar_content_description),
                )
                val startOffset = 4_300
                fun revealGrip(): Offset {
                    scenario.onActivity { activity ->
                        assertTrue(activity.browserControllerForTesting()
                            .scrollSelectedBrowserEngineToVerticalOffset(startOffset))
                    }
                    awaitController(scenario) {
                        val offset = it.selectedBrowserEngineScrollMetrics()?.offsetPx
                        offset != null && kotlin.math.abs(offset - startOffset) <= 8
                    }
                    return scrollBar.fetchSemanticsNode().let { node ->
                        node.positionOnScreen + Offset(node.size.width * 0.5f, node.size.height * 0.5f)
                    }
                }
                fun screenColor(x: Int, y: Int): Int =
                    requireNotNull(instrumentation.uiAutomation.takeScreenshot()).run {
                        try { getPixel(x, y) } finally { recycle() }
                    }

                val grip = revealGrip()
                val x = grip.x.toInt()
                val y = grip.y.toInt()
                val paintedColor = screenColor(x, y)
                assertTrue("The grip must be painted before touch-down", paintedColor != screenColor(x - 29, y))

                val longerThanFadeMillis = 1_600L
                var heldColor = 0
                injectAuditSwipe(x, y, y - 120, settle = true, initialHoldMillis = longerThanFadeMillis) {
                    heldColor = screenColor(x, y)
                }
                assertEquals("The grip faded under a held finger", paintedColor, heldColor)
                awaitValue("Dragging the held grip did not move the document up") {
                    scenario.selectedScrollOffsetPx() < startOffset - 450
                }
                assertEquals("The held grip dispatched to the website", 0, documentTouches.get())

                val fadedGrip = revealGrip()
                SystemClock.sleep(longerThanFadeMillis)
                val fadedX = fadedGrip.x.toInt()
                val fadedY = fadedGrip.y.toInt()
                injectAuditSwipe(fadedX, fadedY, fadedY - 120, settle = true)
                awaitValue("An unpainted grip swallowed the webpage gesture") {
                    scenario.selectedScrollOffsetPx() > startOffset + 55 && documentTouches.get() == 1
                }

                SystemClock.sleep(longerThanFadeMillis)
                scrollBar.performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                    assertTrue(setProgress(0f))
                }
                awaitValue("The faded scrollbar lost its accessibility action") {
                    scenario.selectedScrollOffsetPx() <= TOP_OFFSET_TOLERANCE_PX
                }
            }
        }
    }

    private fun checkThumbAfterPhysicalPageSwipe(
        scenario: ActivityScenario<MainActivity>,
        width: Int,
        height: Int,
        description: String,
    ) {
        val initialOffset = scenario.selectedScrollOffsetPx()
        injectAuditSwipe(width / 2, height * 3 / 4, height / 3, settle = true)
        composeRule.waitUntil(timeoutMillis = 2_000) {
            scenario.selectedScrollOffsetPx() > initialOffset + MINIMUM_DRAG_SCROLL_PX
        }
        val swipedOffset = scenario.selectedScrollOffsetPx()
        val handle = composeRule.onNodeWithContentDescription(description).fetchSemanticsNode()
        val position = handle.positionOnScreen
        val x = (position.x + handle.size.width * 0.2f).toInt()
        val y = (position.y + handle.size.height * 0.5f).toInt()
        injectAuditSwipe(x, y, (y - height / 22).coerceAtLeast(height / 30), settle = false)
        var finalOffset = scenario.selectedScrollOffsetPx()
        try {
            composeRule.waitUntil(timeoutMillis = 2_000) {
                finalOffset = scenario.selectedScrollOffsetPx()
                finalOffset < swipedOffset - MINIMUM_DRAG_SCROLL_PX
            }
        } finally {
            println("Scrollbar physical audit: ${initialOffset} -> ${swipedOffset} -> ${finalOffset}; x=$x y=$y")
        }
    }

    private fun injectAuditSwipe(
        x: Int,
        y0: Int,
        y1: Int,
        settle: Boolean,
        initialHoldMillis: Long = 0,
        afterInitialHold: () -> Unit = {},
    ) {
        val down = SystemClock.uptimeMillis()
        fun inject(action: Int, y: Float) {
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, x.toFloat(), y, 0,
            ).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try {
                assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
        inject(MotionEvent.ACTION_DOWN, y0.toFloat())
        if (initialHoldMillis > 0) SystemClock.sleep(initialHoldMillis)
        afterInitialHold()
        for (frame in 1..16) {
            val p = frame / 16f
            val progress = if (settle) 1f - (1f - p) * (1f - p) else p
            SystemClock.sleep(12)
            inject(MotionEvent.ACTION_MOVE, y0 + (y1 - y0) * progress)
        }
        if (settle) {
            SystemClock.sleep(140)
            inject(MotionEvent.ACTION_MOVE, y1 - 0.5f)
        }
        inject(MotionEvent.ACTION_UP, y1.toFloat())
    }

    private fun ActivityScenario<MainActivity>.selectedScrollOffsetPx(): Int {
        var offsetPx = -1
        onActivity { activity ->
            offsetPx = requireNotNull(
                activity.browserControllerForTesting().selectedBrowserEngineScrollMetrics(),
            ).offsetPx
        }
        return offsetPx
    }

    private fun prepareVisibleLongPage(url: String) {
        store.saveScrollBarEnabled(true)
        val tab = BrowserTab(
            id = VISIBLE_LONG_PAGE_TAB_ID,
            lastAccessedAt = System.currentTimeMillis(),
            url = url,
        )
        assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
    }

    private fun mainActivityIntent(): Intent = Intent(context, MainActivity::class.java)
        .setAction(TEST_ACTIVITY_ACTION)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    private fun assertRealGeckoScrollDelegate(server: LongPageFixtureServer) {
        val pageStopped = CountDownLatch(1)
        val firstComposite = CountDownLatch(1)
        val localPageStarted = AtomicBoolean(false)
        val scrollY = AtomicInteger(Int.MIN_VALUE)
        val compact = AtomicBoolean(false)
        val scrollState = AtomicReference(BrowserChromeScrollState())
        val engineScrollListener = BrowserEngineScrollListener { event ->
            val update = BrowserChromeScrollRules.update(
                state = scrollState.get(),
                event = event,
                collapseThresholdPx = 24f,
                expandThresholdPx = 16f,
            )
            scrollState.set(update.state)
            update.compact?.let(compact::set)
            scrollY.set(event.scrollYPx)
        }
        lateinit var runtime: GeckoRuntime
        lateinit var session: GeckoSession
        lateinit var view: GeckoView
        ActivityScenario.launch(GeckoScrollTestActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val runtimeHandle = GeckoRuntimeOwner.getOrCreate(activity)
                runtime = runtimeHandle
                    .javaClass
                    .getDeclaredField("runtime")
                    .apply { isAccessible = true }
                    .get(runtimeHandle) as GeckoRuntime
                session = GeckoSession()
                session.scrollDelegate = object : GeckoSession.ScrollDelegate {
                    override fun onScrollChanged(
                        session: GeckoSession,
                        scrollX: Int,
                        scrollY: Int,
                    ) = engineScrollListener.onScrollChanged(BrowserEngineScrollEvent(scrollY))
                }
                session.progressDelegate = object : GeckoSession.ProgressDelegate {
                    override fun onPageStart(session: GeckoSession, url: String) {
                        localPageStarted.set(url == server.url)
                    }

                    override fun onPageStop(session: GeckoSession, success: Boolean) {
                        if (success && localPageStarted.get()) pageStopped.countDown()
                    }
                }
                session.contentDelegate = object : GeckoSession.ContentDelegate {
                    override fun onFirstComposite(session: GeckoSession) {
                        if (localPageStarted.get()) firstComposite.countDown()
                    }
                }
                session.open(runtime)
                view = GeckoView(activity)
                view.setSession(session)
                activity.setContentView(view)
                session.loadUri(server.url)
            }
            try {
                assertTrue(
                    "Raw Gecko long page did not load",
                    pageStopped.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS),
                )
                assertTrue(
                    "Raw Gecko long page did not present content",
                    firstComposite.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS),
                )
                scenario.onActivity { view.scrollTo(yPx = 1.0) }
                awaitValue("Gecko did not report initial scroll") { scrollY.get() >= 1 }
                scenario.onActivity { view.scrollTo(yPx = 320.0) }
                awaitValue("Gecko downward scroll did not compact") { compact.get() }
                scenario.onActivity { view.scrollTo(yPx = 260.0) }
                awaitValue("Gecko upward scroll did not expand") { !compact.get() }
                scenario.onActivity { view.scrollTo(yPx = 360.0) }
                awaitValue("Gecko second downward scroll did not compact") { compact.get() }
                scenario.onActivity { view.scrollTo(yPx = 0.0) }
                awaitValue("Gecko document top did not expand") {
                    scrollY.get() == 0 && !compact.get()
                }
            } finally {
                scenario.onActivity {
                    view.releaseSession()
                    session.close()
                }
            }
        }
    }

    private fun assertControllerTabIsolation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var firstTabId: String
            lateinit var firstSession: FakeEngineSession
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertTrue(controller.usesGeckoEngine)
                firstTabId = controller.selectedTabId
                firstSession = FakeEngineSession(firstTabId)
                controller.installGeckoEngineSessionForTesting(firstSession)
                val density = activity.resources.displayMetrics.density
                firstSession.emitScroll(0)
                firstSession.emitScroll((30f * density).toInt())
            }
            awaitController(scenario) { controller -> controller.isBottomBarCompact }

            lateinit var secondTabId: String
            lateinit var secondSession: FakeEngineSession
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                secondTabId = controller.createTab()
                secondSession = FakeEngineSession(secondTabId)
                controller.installGeckoEngineSessionForTesting(secondSession)
                assertFalse(controller.isBottomBarCompact)
                firstSession.emitScroll(0)
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertFalse(controller.isBottomBarCompact)
                controller.selectTab(firstTabId)
                assertTrue(controller.isBottomBarCompact)
            }

            lateinit var replacement: FakeEngineSession
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                replacement = FakeEngineSession(firstTabId)
                controller.installGeckoEngineSessionForTesting(replacement)
                firstSession.emitRetiredScroll(0)
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertTrue(controller.isBottomBarCompact)
                replacement.emitScroll(0)
            }
            awaitController(scenario) { controller -> !controller.isBottomBarCompact }
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                controller.closeTab(firstTabId)
                assertTrue(controller.selectedTabId == secondTabId)
                assertFalse(controller.isBottomBarCompact)
                replacement.emitRetiredScroll(500)
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                assertFalse(activity.browserControllerForTesting().isBottomBarCompact)
            }
        }
    }

    private fun GeckoView.scrollTo(yPx: Double) {
        panZoomController.scrollTo(
            ScreenLength.zero(),
            ScreenLength.fromPixels(yPx),
            PanZoomController.SCROLL_BEHAVIOR_AUTO,
        )
    }

    private fun awaitController(
        scenario: ActivityScenario<MainActivity>,
        condition: (BrowserController) -> Boolean,
    ) = awaitValue("Controller pill state did not settle") {
        instrumentation.waitForIdleSync()
        var result = false
        scenario.onActivity { activity ->
            result = condition(activity.browserControllerForTesting())
        }
        result
    }

    private fun awaitValue(message: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(POLL_MILLIS)
        }
        assertTrue(message, condition())
    }

    private fun clearState() {
        preferences.edit().clear().commit()
        context.getSharedPreferences(ReleaseNotesStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        context.getSharedPreferences("candy_sync_settings", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        AndroidSyncVaultStore(context).clear()
        AndroidSyncCacheStore(context).clear()
    }

    private class FakeEngineSession(
        override val tabId: String,
    ) : AndroidBrowserEngineSessionPort {
        private var scrollListener: BrowserEngineScrollListener? = null
        private var retiredScrollListener: BrowserEngineScrollListener? = null

        override fun execute(command: BrowserEngineCommand) {
            if (command.type == BrowserEngineCommandType.Close) {
                retiredScrollListener = scrollListener
                scrollListener = null
            }
        }

        override fun setAudioMuted(muted: Boolean) = Unit

        override fun setScrollListener(listener: BrowserEngineScrollListener?) {
            scrollListener = listener
        }

        fun emitScroll(scrollYPx: Int) {
            scrollListener?.onScrollChanged(BrowserEngineScrollEvent(scrollYPx))
        }

        fun emitRetiredScroll(scrollYPx: Int) {
            retiredScrollListener?.onScrollChanged(BrowserEngineScrollEvent(scrollYPx))
        }

        override fun createView(context: Context): View = View(context)
        override fun awaitContentPresented(listener: () -> Unit) = listener()
        override fun releaseView(view: View) = Unit
        override fun setActive(active: Boolean) = Unit
        override fun setMediaStateListener(listener: GeckoMediaSessionStateListener?) = Unit
        override fun setContentTargetListener(listener: BrowserContentTargetListener?) = Unit
        override fun setNavigationRequestListener(listener: GeckoNavigationRequestListener?) = Unit
        override fun setVideoAutoplayBlocked(blocked: Boolean) = Unit
        override fun executeMediaCommand(command: GeckoMediaCommand) = Unit
        override fun seekMedia(positionMillis: Long) = Unit
        override fun goToHistoryIndex(index: Int) = Unit
        override fun historyUrlAtOffset(offset: Int): String? = null
        override fun clearFindInPage() = Unit
        override fun printPage(): Boolean = false
        override fun setDesktopMode(enabled: Boolean) = Unit
        override fun extractPageForReader(onComplete: (String?) -> Unit) = onComplete(null)

        override fun capturePreview(
            targetWidthPx: Int,
            visibleViewHeightPx: Int,
            maximumTargetHeightPx: Int,
            onComplete: (Bitmap?) -> Unit,
        ): BrowserEnginePreviewCapture? = null

        override fun findInPage(
            query: String,
            forward: Boolean,
            onComplete: (GeckoFindResult?) -> Unit,
        ) = onComplete(null)

        override fun updatePrivacyPolicy(
            policy: GeckoPrivacyPolicy,
            reloadOnCookiePermissionChange: Boolean,
            onReady: () -> Unit,
        ) = onReady()
    }

    private class LongPageFixtureServer(
        private val html: String = HTML,
        private val onFixtureRequest: (String) -> Unit = {},
    ) : Closeable {
        private val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        private val thread = Thread(::serve, "gecko-bottom-bar-scroll-fixture").apply {
            isDaemon = true
            start()
        }
        val url = "http://127.0.0.1:${server.localPort}/scroll"

        private fun serve() {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: return
                socket.use { connection ->
                    runCatching {
                        connection.getInputStream().bufferedReader().apply {
                            onFixtureRequest(readLine().orEmpty())
                            while (!readLine().isNullOrEmpty()) {
                                // Drain headers before serving the deterministic local page.
                            }
                        }
                        val body = html.toByteArray()
                        connection.getOutputStream().buffered().use { output ->
                            output.write(
                                "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n"
                                    .toByteArray(),
                            )
                            output.write(
                                "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                                    .toByteArray(),
                            )
                            output.write(body)
                        }
                    }
                }
            }
        }

        override fun close() {
            server.close()
            thread.join(1_000L)
        }
    }

    private companion object {
        val HTML =
            """
            <!doctype html>
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>$READY_TITLE</title>
            <style>html,body{margin:0}main{height:6000px;background:linear-gradient(#f06,#09f)}</style>
            <main>Scrollable Candy Gecko fixture</main>
            """.trimIndent()
        const val TIMEOUT_MILLIS = 20_000L
        const val POLL_MILLIS = 50L
        const val READY_TITLE = "Candy scroll fixture"
        const val MINIMUM_SCROLL_RANGE_PX = 1_000
        const val TOP_OFFSET_TOLERANCE_PX = 4
        const val MINIMUM_DRAG_SCROLL_PX = 100
        const val SEMANTICS_REVEAL_FRACTION = 0.1f
        const val THUMB_DRAG_DISTANCE_PX = 160f
        const val VISIBLE_LONG_PAGE_TAB_ID = "gecko-scrollbar-visible-long-page"
        const val TEST_ACTIVITY_ACTION = "dev.sk2andy.materialbrowser.test.GECKO_SCROLLBAR"
    }
}
