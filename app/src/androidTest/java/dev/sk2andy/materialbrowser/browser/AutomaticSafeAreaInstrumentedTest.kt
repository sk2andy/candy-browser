package dev.sk2andy.materialbrowser.browser

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.view.WindowCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.CandyApplication
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AutomaticSafeAreaInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store by lazy { BrowserSessionStore(context) }
    private val preferences by lazy {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    @Before
    fun setUp() {
        (context.applicationContext as CandyApplication).webContentSafeAreaSession.clear()
        preferences.edit().clear().commit()
        GestureOnboardingStore(context).markCompleted()
        store.saveStartupAnimationEnabled(false)
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
    }

    @After
    fun tearDown() {
        (context.applicationContext as CandyApplication).webContentSafeAreaSession.clear()
        preferences.edit().clear().commit()
    }

    @Test
    fun geckoAutomaticallyProtectsUnsafeDomainsForTheSession() {
        assertAutomaticProtection(AndroidBrowserEngineKind.GeckoView)
    }

    @Test
    fun systemWebViewAutomaticallyProtectsUnsafeDomainsForTheSession() {
        assertAutomaticProtection(AndroidBrowserEngineKind.SystemWebView)
    }

    @Test
    fun geckoChecksFixedControlsAfterCssProtection() {
        assertFixedControlsAfterCssProtection(AndroidBrowserEngineKind.GeckoView)
    }

    @Test
    fun systemWebViewChecksFixedControlsAfterCssProtection() {
        assertFixedControlsAfterCssProtection(AndroidBrowserEngineKind.SystemWebView)
    }

    @Test
    fun geckoProtectsUnmarkedDrawer() {
        assertOverlay(AndroidBrowserEngineKind.GeckoView, search = false)
    }

    @Test
    fun systemWebViewProtectsUnmarkedDrawer() {
        assertOverlay(AndroidBrowserEngineKind.SystemWebView, search = false)
    }

    @Test
    fun geckoProtectsFocusedShadowSearch() {
        assertOverlay(AndroidBrowserEngineKind.GeckoView, search = true)
    }

    @Test
    fun systemWebViewProtectsFocusedShadowSearch() {
        assertOverlay(AndroidBrowserEngineKind.SystemWebView, search = true)
    }

    @Test
    fun geckoKeepsDelayedSuggestionsBelowReopenedSearch() {
        assertReopenedSearch(AndroidBrowserEngineKind.GeckoView)
    }

    @Test
    fun systemWebViewKeepsDelayedSuggestionsBelowReopenedSearch() {
        assertReopenedSearch(AndroidBrowserEngineKind.SystemWebView)
    }

    private fun assertReopenedSearch(engine: AndroidBrowserEngineKind) {
        withSafeAreaPage(engine, REOPENED_SEARCH_PAGE) { scenario ->
            val field = tapTrigger(scenario, engine)
            awaitPage(scenario, "Results")
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            assertTrue(device.click(field.getInt("x"), field.getInt("y")))
            val report = JSONObject(awaitPage(scenario, "Reopened").substringAfter('|'))
            val safeTop = safeTopPx(scenario).toDouble()
            for (phase in listOf("opened", "settled")) {
                val sample = report.getJSONObject(phase)
                val message = "$engine $phase $sample"
                assertEquals(message, safeTop, sample.getDouble("topPx"), 2.0)
                assertEquals(message, 0.0, sample.getDouble("gap"), CSS_TOLERANCE)
                assertTrue(message, sample.getBoolean("accessible"))
            }
            val row = report.getJSONObject("settled")
            val x = row.getInt("x")
            val y = row.getInt("y")
            assertTrue(device.click(x, y))
            assertEquals("Chosen|First|First", awaitPage(scenario, "Chosen"))
        }
    }

    @Test
    fun geckoProtectsSlidingDrawer() {
        assertStableInsets(AndroidBrowserEngineKind.GeckoView, drawer = true)
    }

    @Test
    fun systemWebViewProtectsSlidingDrawer() {
        assertStableInsets(AndroidBrowserEngineKind.SystemWebView, drawer = true)
    }

    @Test
    fun geckoAppliesInsetsWithoutTransition() {
        assertStableInsets(AndroidBrowserEngineKind.GeckoView, drawer = false)
    }

    @Test
    fun systemWebViewAppliesInsetsWithoutTransition() {
        assertStableInsets(AndroidBrowserEngineKind.SystemWebView, drawer = false)
    }

    @Test
    fun geckoHidesHeaderAndProtectsOpeningDrawer() {
        assertScrollingHeader(AndroidBrowserEngineKind.GeckoView)
    }

    @Test
    fun systemWebViewHidesHeaderAndProtectsOpeningDrawer() {
        assertScrollingHeader(AndroidBrowserEngineKind.SystemWebView)
    }

    @Test
    fun geckoProtectsTopLevelChatShellOnItsFirstVisibleFrame() {
        val page = SHELL_PAGE.replace("const title = JSON.stringify", "const title = 'Revealed|' + JSON.stringify")
        withSafeAreaPage(AndroidBrowserEngineKind.GeckoView, page) { scenario ->
            val report = JSONObject(awaitPage(scenario, "Revealed").substringAfter('|'))
            val density = report.getDouble("density")
            val safeTop = safeTopPx(scenario).toDouble()
            assertEquals(safeTop, report.getDouble("firstHeaderTop") * density, 2.0)
            assertEquals(safeTop, report.getDouble("top") * density, 2.0)
            assertEquals(0.0, report.getDouble("scroll"), 1.0)
        }
    }

    @Test
    fun systemWebViewChatShellKeepsHeaderAndComposerVisibleWithKeyboard() =
        assertChatShellKeyboard(SHELL_PAGE)

    @Test
    fun systemWebViewChatShellCanLateOptInToContentKeyboardResize() = assertChatShellKeyboard(
        SHELL_PAGE.replace(",interactive-widget=resizes-content", "")
            .replace("document.querySelector('#landing').hidden = true;", """
                const viewport = document.querySelector('meta[name="viewport"]');
                viewport.content += ',interactive-widget=resizes-content';
                document.querySelector('#landing').hidden = true;
            """.trimIndent()),
        checkFollowingDocument = true,
    )

    private fun assertChatShellKeyboard(html: String, checkFollowingDocument: Boolean = false) {
        val engine = AndroidBrowserEngineKind.SystemWebView
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        val optInPath = "/site-matrix/late-layout"
        val unchangedPath = "/site-matrix/default-viewport"
        EdgeToEdgeSiteFixtureServer { path ->
            if (path == unchangedPath) SHELL_PAGE.replace(",interactive-widget=resizes-content", "") else html
        }.use { server ->
            val tab = BrowserTab(
                id = "chat-ime-layout",
                lastAccessedAt = System.currentTimeMillis(),
                url = server.fixtureUrl(optInPath),
            )
            assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
            ActivityScenario.launch<MainActivity>(
                Intent(context, MainActivity::class.java).setAction(TEST_ACTIVITY_ACTION),
            ).use { scenario ->
                fun geometry(
                    expectIme: Boolean,
                    path: String = optInPath,
                    expectedHeight: Double? = null,
                ): ImeGeometry {
                    val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
                    var latest: ImeGeometry? = null
                    while (SystemClock.elapsedRealtime() < deadline) {
                        scenario.onActivity { activity ->
                            val ctl = activity.browserControllerForTesting()
                            val view = ctl.selectedBrowserEngineViewForTesting()?.findWebView() ?: return@onActivity
                            val report = runCatching { JSONObject(ctl.selectedTab.title) }.getOrNull()
                                ?.takeIf { it.optString("path") == path } ?: return@onActivity
                            val insets = ViewCompat.getRootWindowInsets(view) ?: return@onActivity
                            val loc = IntArray(2)
                            view.getLocationOnScreen(loc)
                            val density = report.getDouble("density")
                            val screen = activity.windowManager.currentWindowMetrics.bounds.bottom
                            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                            latest = ImeGeometry(report, loc[0], loc[1], density, screen - ime, ime)
                        }
                        val snapshot = latest
                        if (snapshot != null && snapshot.content.getBoolean("focused") == expectIme &&
                            (if (expectIme) snapshot.imeInset > 100 else snapshot.imeInset == 0) &&
                            (expectedHeight == null ||
                                kotlin.math.abs(snapshot.content.getDouble("height") - expectedHeight) <= 2.0)
                        ) return snapshot
                        SystemClock.sleep(100L)
                    }
                    throw AssertionError("Chat snapshot for IME=$expectIme; latest=$latest")
                }
                val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                geometry(false)
                SystemClock.sleep(650L)
                val before = geometry(false)
                val safeTop = safeTopPx(scenario) - 2
                assertTrue(
                    "The visible chat header overlaps the status bar on the first frame after reveal: $before",
                    before.originY + before.content.getDouble("firstHeaderTop") * before.density >= safeTop,
                )
                assertTrue(
                    "The visible chat header is behind the status bar before any keyboard interaction: $before",
                    before.headerY >= safeTop,
                )
                assertTrue(device.click(before.inputX.toInt(), before.inputY.toInt()))
                geometry(true)
                // Measure after both Android's keyboard and the WebView resize have settled.
                SystemClock.sleep(900L)
                val shown = geometry(true)
                android.util.Log.i("Candy408", "before=$before after=$shown")
                assertTrue("Composer behind keyboard: $shown", shown.inputY < shown.keyboardTop)
                assertTrue("Header panned upwards: $before -> $shown", shown.headerY >= before.headerY - 2)
                val layoutReduction = (before.content.getDouble("height") -
                    shown.content.getDouble("height")) * shown.density
                assertEquals("Keyboard inset counted exactly once: $shown", shown.imeInset.toDouble(),
                    layoutReduction, shown.density * 2)
                assertEquals("Visual viewport is not additionally offset: $shown", 0.0,
                    shown.content.getDouble("viewportTop"), 1.0)
                assertEquals(
                    "Whole page was panned: $shown",
                    before.content.getDouble("scroll"),
                    shown.content.getDouble("scroll"),
                    1.0,
                )
                scenario.onActivity { activity ->
                    WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                        .hide(WindowInsetsCompat.Type.ime())
                    activity.browserControllerForTesting().selectedBrowserEngineViewForTesting()
                        ?.findWebView()?.evaluateJavascript("document.activeElement?.blur()", null)
                }
                val restored = geometry(false, expectedHeight = before.content.getDouble("height"))
                assertTrue("Header under system bar with keyboard: $shown", shown.headerY >= safeTopPx(scenario) - 2)
                assertTrue("Header must not pan offscreen after dismissal: $restored", restored.headerY >= 0)
                assertEquals(0.0, restored.content.getDouble("viewportTop"), 1.0)
                assertEquals(before.content.getDouble("height"), restored.content.getDouble("height"), 2.0)
                if (checkFollowingDocument) {
                    open(scenario, server.fixtureUrl(unchangedPath))
                    geometry(false, unchangedPath)
                    SystemClock.sleep(650L)
                    val next = geometry(false, unchangedPath)
                    assertTrue(device.click(next.inputX.toInt(), next.inputY.toInt()))
                    geometry(true, unchangedPath)
                    SystemClock.sleep(900L)
                    val nextWithKeyboard = geometry(true, unchangedPath)
                    assertEquals(
                        "The previous document's opt-in must not change the new document",
                        next.content.getDouble("height"),
                        nextWithKeyboard.content.getDouble("height"),
                        2.0,
                    )
                }
            }
        }
    }

    private data class ImeGeometry(
        val content: JSONObject,
        val originX: Int,
        val originY: Int,
        val density: Double,
        val keyboardTop: Int,
        val imeInset: Int,
    ) {
        private val viewportTop get() = content.optDouble("viewportTop", 0.0)
        val headerY get() = originY + (content.getDouble("top") - viewportTop) * density
        val inputX get() = originX + content.getDouble("inputX") * density
        val inputY get() = originY + (content.getDouble("inputY") - viewportTop) * density
    }

    private fun assertScrollingHeader(engine: AndroidBrowserEngineKind) {
        withSafeAreaPage(engine, SCROLLING_HEADER_PAGE) { scenario ->
            val header = tapTrigger(scenario, engine)
            assertTrue("$engine $header", header.getDouble("hiddenBottom") <= 1.0)
            val safeTop = safeTopPx(scenario).toDouble()
            assertEquals("$engine $header", safeTop, header.getDouble("searchTop"), 2.0)
            assertEquals("$engine $header", safeTop, header.getDouble("shownTop"), 2.0)
            assertMeasuredInsets(scenario, engine)
        }
    }

    private fun assertStableInsets(engine: AndroidBrowserEngineKind, drawer: Boolean) {
        val page = if (drawer) SLIDING_DRAWER_PAGE else TRANSITION_PAGE
        withSafeAreaPage(engine, page) { scenario ->
            if (drawer) tapTrigger(scenario, engine)
            assertMeasuredInsets(scenario, engine)
        }
    }

    private fun assertMeasuredInsets(scenario: ActivityScenario<MainActivity>, engine: AndroidBrowserEngineKind) {
        val report = JSONObject(awaitPage(scenario, "Measured").substringAfter('|'))
        val safeTop = safeTopPx(scenario)
        val message = "$engine $report"
        assertTrue(message, report.getInt("frames") >= 2)
        for (field in listOf("firstTop", "firstFlow", "min", "max")) {
            assertEquals(message, safeTop.toDouble(), report.getDouble(field), 2.0)
        }
    }

    private fun assertOverlay(engine: AndroidBrowserEngineKind, search: Boolean) {
        withSafeAreaPage(engine, overlayPage(search)) { scenario ->
            tapTrigger(scenario, engine)
            val report = JSONObject(awaitPage(scenario, "Opened").substringAfter('|'))
            val safeTop = safeTopPx(scenario)
            assertTrue(report.getBoolean("trusted"))
            for (phase in listOf("opened", "settled")) {
                val sample = report.getJSONObject(phase)
                val message = "$engine search=$search $phase $sample"
                assertEquals(message, safeTop.toDouble(), sample.getDouble("topPx"), 2.0)
                assertEquals(message, 120.0, sample.getDouble("flow"), CSS_TOLERANCE)
                assertEquals(message, 0.0, sample.getDouble("scroll"), CSS_TOLERANCE)
                if (search) assertTrue(message, sample.getBoolean("focused"))
            }
        }
    }

    private fun tapTrigger(scenario: ActivityScenario<MainActivity>, engine: AndroidBrowserEngineKind): JSONObject {
        val trigger = JSONObject(awaitPage(scenario, "Ready").substringAfter('|'))
        awaitTopMargin(scenario, engine, expectedPresent = false)
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        assertTrue(device.click(trigger.getInt("x"), trigger.getInt("y")))
        return trigger
    }

    private fun withSafeAreaPage(
        engine: AndroidBrowserEngineKind,
        html: String,
        check: (ActivityScenario<MainActivity>) -> Unit,
    ) {
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        EdgeToEdgeSiteFixtureServer { html }.use { server ->
            val tab = BrowserTab(
                id = "safe-area-overlay",
                lastAccessedAt = System.currentTimeMillis(),
                url = server.fixtureUrl("/site-matrix/overlay"),
            )
            assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
            ActivityScenario.launch<MainActivity>(
                Intent(context, MainActivity::class.java).setAction(TEST_ACTIVITY_ACTION),
            ).use { scenario ->
                check(scenario)
                awaitTopMargin(scenario, engine, expectedPresent = false)
            }
        }
    }

    @Test
    fun systemWebViewRefreshesNativeStatusBarAfterWebsiteThemeChanges() {
        assertNativeStatusBarThemeChanges(AndroidBrowserEngineKind.SystemWebView)
    }

    @Test
    fun geckoRefreshesNativeStatusBarAfterWebsiteThemeChanges() {
        assertNativeStatusBarThemeChanges(AndroidBrowserEngineKind.GeckoView)
    }

    private fun assertNativeStatusBarThemeChanges(engine: AndroidBrowserEngineKind) {
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        EdgeToEdgeSiteFixtureServer { path ->
            if (path.contains("standalone")) STANDALONE_THEME_PAGE else NATIVE_THEME_PAGE
        }.use { server ->
            val tab = BrowserTab(
                id = "native-theme-fixture",
                lastAccessedAt = System.currentTimeMillis(),
                url = server.fixtureUrl("/theme"),
            )
            val control = BrowserTab(
                id = "standalone-theme-fixture",
                lastAccessedAt = System.currentTimeMillis(),
                url = server.fixtureUrl("/standalone").replace("127.0.0.1", "localhost"),
            )
            assertTrue(store.saveTabsImmediately(listOf(tab, control), tab.id))
            ActivityScenario.launch<MainActivity>(
                Intent(context, MainActivity::class.java).setAction(TEST_ACTIVITY_ACTION),
            ).use { scenario ->
                awaitPage(scenario, "ThemeLight")
                awaitTopMargin(scenario, engine, expectedPresent = true)
                awaitStatusBarTheme(scenario, engine, Color.WHITE, "initial")
                val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                val safeTop = safeTopPx(scenario)
                val x = 70
                val y = safeTop + 40
                assertTrue(device.click(x, y))
                awaitPage(scenario, "ThemeDark")
                awaitStatusBarTheme(scenario, engine, Color.rgb(0x18, 0x20, 0x28), "dark")
                awaitTopMargin(scenario, engine, expectedPresent = true)

                // Control the other paint route with an independently colored, cover-aware header.
                scenario.onActivity { it.browserControllerForTesting().selectTab(control.id) }
                awaitPage(scenario, "ControlLight")
                awaitTopMargin(scenario, engine, expectedPresent = false)
                awaitStatusBarTheme(scenario, engine, Color.WHITE, "standalone-light")
                assertTrue(device.click(x, y))
                awaitPage(scenario, "ControlDark")
                awaitStatusBarTheme(scenario, engine, Color.rgb(0x30, 0x40, 0x50), "standalone-dark")
                awaitTopMargin(scenario, engine, expectedPresent = false)
                scenario.onActivity { activity ->
                    assertEquals(null, activity.browserControllerForTesting().selectedWebContentTopBarState)
                    activity.browserControllerForTesting().selectTab(tab.id)
                }
                awaitPage(scenario, "ThemeDark")
                awaitTopMargin(scenario, engine, expectedPresent = true)
                awaitStatusBarTheme(scenario, engine, Color.rgb(0x18, 0x20, 0x28), "tab-return")

                assertTrue(device.click(x, y))
                awaitPage(scenario, "ThemeLight")
                awaitStatusBarTheme(scenario, engine, Color.WHITE, "light")
                awaitTopMargin(scenario, engine, expectedPresent = true)
                // The meta tag is now absent: this change is purely CSS, via a root attribute.
                assertTrue(device.click(x, y))
                awaitPage(scenario, "ThemeDark")
                awaitStatusBarTheme(scenario, engine, Color.rgb(0x18, 0x20, 0x28), "css-only-dark")
                awaitTopMargin(scenario, engine, expectedPresent = true)
                scenario.onActivity { it.browserControllerForTesting().reload() }
                awaitPage(scenario, "ThemeLight")
                awaitTopMargin(scenario, engine, expectedPresent = true)
                awaitStatusBarTheme(scenario, engine, Color.WHITE, "reload-light")
            }
        }
    }

    private fun awaitStatusBarTheme(
        scenario: ActivityScenario<MainActivity>,
        engine: AndroidBrowserEngineKind,
        color: Int,
        phase: String,
    ) {
        val expected = WebContentStatusBarAppearance(color, useDarkIcons = color == Color.WHITE)
        val deadline = SystemClock.elapsedRealtime() + 8_000L
        var actual: WebContentStatusBarAppearance? = null
        var darkIcons = false
        var overlayHeight = 0
        var pixel = Color.TRANSPARENT
        var lowerPixel = Color.TRANSPARENT
        var visibleIconPixels = 0
        var matched = false
        val safeTop = safeTopPx(scenario)
        while (SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                actual = controller.selectedWebContentTopBarState?.statusBarAppearance
                    ?: controller.selectedWebContentStatusBarBackdrop
                darkIcons = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .isAppearanceLightStatusBars
                overlayHeight = activity.window.decorView.findViewWithTag<View>(
                    dev.sk2andy.materialbrowser.ui.StatusBarStaticOverlayTestTags.Overlay,
                )?.height ?: 0
            }
            val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            try {
                pixel = screenshot.getPixel(screenshot.width / 4, safeTop / 2)
                lowerPixel = screenshot.getPixel(screenshot.width / 4, safeTop - 2)
                visibleIconPixels = statusBarContrastingIconPixels(screenshot, safeTop, expected.useDarkIcons)
                // Android's appearance flag changes before the compositor finishes animating the icons.
                // Require the rendered right-hand indicators to contrast as well as the native flag.
                matched = actual == expected && darkIcons == expected.useDarkIcons &&
                    pixel == color && lowerPixel == color && overlayHeight == safeTop && visibleIconPixels >= 30
                if (matched || SystemClock.elapsedRealtime() + 300L >= deadline) {
                    val file = java.io.File(context.getExternalFilesDir(null), "theme-${engine.name}-$phase.png")
                    file.outputStream().use { screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                }
            } finally {
                screenshot.recycle()
            }
            if (matched) return
            SystemClock.sleep(150L)
        }
        throw AssertionError("$engine $phase expected $expected; actual=$actual, darkIcons=$darkIcons, overlayHeight=$overlayHeight/$safeTop, pixel=${pixel.toUInt().toString(16)}, lowerPixel=${lowerPixel.toUInt().toString(16)}, contrastingIconPixels=$visibleIconPixels")
    }

    private fun statusBarContrastingIconPixels(
        screenshot: android.graphics.Bitmap,
        safeTop: Int,
        darkIcons: Boolean,
    ): Int {
        val left = screenshot.width * 80 / 100
        val width = screenshot.width * 97 / 100 - left
        val pixels = IntArray(width * safeTop)
        screenshot.getPixels(pixels, 0, width, left, 0, width, safeTop)
        return pixels.count { pixel ->
            val red = Color.red(pixel)
            val green = Color.green(pixel)
            val blue = Color.blue(pixel)
            if (darkIcons) maxOf(red, green, blue) < 120 else minOf(red, green, blue) > 200
        }
    }

    private fun assertFixedControlsAfterCssProtection(engine: AndroidBrowserEngineKind) {
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        EdgeToEdgeSiteFixtureServer { target ->
            if (target.contains("uncorrectable")) fixedButtonPage(UNCORRECTABLE_TITLE, true)
            else fixedButtonPage(CORRECTABLE_TITLE, false)
        }.use { server ->
            val correctableUrl = server.fixtureUrl("/site-matrix/correctable")
            val uncorrectableUrl = server.fixtureUrl("/site-matrix/uncorrectable")
                .replace("127.0.0.1", "localhost")
            val tab = BrowserTab(
                id = "fixed-control-safe-area-fixture",
                lastAccessedAt = System.currentTimeMillis(),
                url = correctableUrl,
            )
            assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
            ActivityScenario.launch<MainActivity>(
                Intent(context, MainActivity::class.java).setAction(TEST_ACTIVITY_ACTION),
            ).use { scenario ->
                awaitPage(scenario, CORRECTABLE_TITLE)
                awaitButtonTop(scenario, CORRECTABLE_TITLE, corrected = true)
                SystemClock.sleep(LAYOUT_STABILITY_MILLIS)
                awaitTopMargin(scenario, engine, expectedPresent = false)

                open(scenario, uncorrectableUrl)
                awaitPage(scenario, UNCORRECTABLE_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = true)
                awaitButtonTop(scenario, UNCORRECTABLE_TITLE, corrected = false)

                val expected = WebContentStatusBarAppearance(0xFF19743E.toInt(), useDarkIcons = false)
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    assertEquals(expected, controller.selectedWebContentTopBarState?.statusBarAppearance)
                    controller.reload()
                }
                awaitPage(scenario, UNCORRECTABLE_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = true)
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    assertEquals(expected, controller.selectedWebContentTopBarState?.statusBarAppearance)
                }
            }
        }
    }

    private fun assertAutomaticProtection(engine: AndroidBrowserEngineKind) {
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        val delayedRequest = CountDownLatch(1)
        val releaseResponse = CountDownLatch(1)
        val resourceRequested = CountDownLatch(1)
        val releaseResource = CountDownLatch(1)
        EdgeToEdgeSiteFixtureServer { target ->
            when {
                target.contains("slow-resource") -> {
                    resourceRequested.countDown()
                    releaseResource.await(TIMEOUT_MILLIS * 2, TimeUnit.MILLISECONDS)
                    ""
                }
                target.contains("early-visible") -> EARLY_VISIBLE_PAGE
                target.contains("slow-safe") -> {
                    delayedRequest.countDown()
                    releaseResponse.await(TIMEOUT_MILLIS * 2, TimeUnit.MILLISECONDS)
                    safePage(SLOW_SAFE_TITLE)
                }
                target.contains("safe-start") -> safePage(SAFE_START_TITLE)
                target.contains("safe-next") -> safePage(SAFE_NEXT_TITLE)
                target.contains("safe-other") -> safePage(SAFE_OTHER_TITLE)
                target.contains("other") -> OTHER_UNSAFE_PAGE
                else -> AQARA_PAGE
            }
        }.use { server ->
            val aqaraUrl = server.fixtureUrl("/site-matrix/aqara")
            val safeStartUrl = server.fixtureUrl("/site-matrix/safe-start")
            val safeSameDomainUrl = server.fixtureUrl("/site-matrix/safe-next")
            val safeOtherDomainUrl = server.fixtureUrl("/site-matrix/safe-other")
                .replace("127.0.0.1", "localhost")
            val delayedOtherDomainUrl = server.fixtureUrl("/site-matrix/slow-safe")
                .replace("127.0.0.1", "localhost")
            val earlyVisibleUrl = server.fixtureUrl("/site-matrix/early-visible")
                .replace("127.0.0.1", "localhost")
            val otherUnsafeUrl = server.fixtureUrl("/site-matrix/other").replace("127.0.0.1", "localhost")
            val tab = BrowserTab(
                id = "automatic-safe-area-fixture",
                lastAccessedAt = System.currentTimeMillis(),
                url = safeStartUrl,
            )
            assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
            ActivityScenario.launch<MainActivity>(
                Intent(context, MainActivity::class.java).setAction(TEST_ACTIVITY_ACTION),
            ).use { scenario ->
                awaitPage(scenario, SAFE_START_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = false)
                SystemClock.sleep(LAYOUT_STABILITY_MILLIS)
                awaitTopMargin(scenario, engine, expectedPresent = false)

                open(scenario, aqaraUrl)
                awaitPage(scenario, AQARA_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = true)
                awaitUnpaddedAqaraBanner(scenario, engine)

                val originalBannerColor = bannerPixel(scenario)
                assertEquals(Color.rgb(0xdd, 0xdd, 0xdd), originalBannerColor)
                try {
                    open(scenario, delayedOtherDomainUrl)
                    assertTrue(
                        "The delayed page was not requested",
                        delayedRequest.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS),
                    )
                    SystemClock.sleep(LAYOUT_STABILITY_MILLIS)
                    awaitTopMargin(scenario, engine, expectedPresent = true)
                    assertEquals(
                        "The outgoing banner moved while the response was pending",
                        originalBannerColor,
                        bannerPixel(scenario),
                    )
                } finally {
                    releaseResponse.countDown()
                }
                awaitPage(scenario, SLOW_SAFE_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = false)

                open(scenario, aqaraUrl)
                awaitPage(scenario, AQARA_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = true)
                awaitUnpaddedAqaraBanner(scenario, engine)

                try {
                    open(scenario, earlyVisibleUrl)
                    assertTrue(
                        "The delayed image was not requested",
                        resourceRequested.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS),
                    )
                    awaitPageColor(scenario, Color.rgb(0x19, 0x67, 0xd2))
                    scenario.onActivity { activity ->
                        assertTrue(
                            "The new page must still be loading its image",
                            activity.browserControllerForTesting().selectedTab.isLoading,
                        )
                    }
                    awaitTopMargin(scenario, engine, expectedPresent = false)
                } finally {
                    releaseResource.countDown()
                }
                awaitPage(scenario, EARLY_VISIBLE_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = false)

                open(scenario, aqaraUrl)
                awaitPage(scenario, AQARA_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = true)
                awaitUnpaddedAqaraBanner(scenario, engine)

                open(scenario, safeSameDomainUrl)
                awaitPage(scenario, SAFE_NEXT_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = true)

                open(scenario, safeOtherDomainUrl)
                awaitPage(scenario, SAFE_OTHER_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = false)
                SystemClock.sleep(LAYOUT_STABILITY_MILLIS)
                awaitTopMargin(scenario, engine, expectedPresent = false)

                open(scenario, otherUnsafeUrl)
                awaitPage(scenario, OTHER_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = true)

                open(scenario, aqaraUrl)
                awaitPage(scenario, AQARA_TITLE)
                awaitTopMargin(scenario, engine, expectedPresent = true)
                awaitUnpaddedAqaraBanner(scenario, engine)
            }
        }
    }

    private fun safeTopPx(scenario: ActivityScenario<MainActivity>): Int {
        var safeTop = 0
        scenario.onActivity { activity ->
            safeTop = requireNotNull(ViewCompat.getRootWindowInsets(activity.window.decorView)).getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout(),
            ).top
        }
        assertTrue(safeTop > 0)
        return safeTop
    }

    private fun bannerPixel(scenario: ActivityScenario<MainActivity>): Int {
        val safeTop = safeTopPx(scenario)
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        return try {
            screenshot.getPixel(screenshot.width - 20, safeTop + 20)
        } finally {
            screenshot.recycle()
        }
    }

    private fun awaitPageColor(scenario: ActivityScenario<MainActivity>, expected: Int) {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (bannerPixel(scenario) == expected) return
            SystemClock.sleep(POLL_MILLIS)
        }
        throw AssertionError("The new page was not visible while its image was loading")
    }

    private fun open(scenario: ActivityScenario<MainActivity>, url: String) {
        scenario.onActivity { activity ->
            assertTrue(activity.browserControllerForTesting().openUrl(url))
        }
    }

    private fun awaitPage(scenario: ActivityScenario<MainActivity>, title: String): String {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            var readyTitle: String? = null
            scenario.onActivity { activity ->
                val tab = activity.browserControllerForTesting().selectedTab
                if (!tab.isLoading && (tab.title == title || tab.title.startsWith("$title|"))) readyTitle = tab.title
            }
            readyTitle?.let { return it }
            SystemClock.sleep(POLL_MILLIS)
        }
        throw AssertionError("Page did not load: $title")
    }

    private fun awaitButtonTop(scenario: ActivityScenario<MainActivity>, title: String, corrected: Boolean) {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        var lastTitle = ""
        while (SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity { activity ->
                lastTitle = activity.browserControllerForTesting().selectedTab.title
            }
            val parts = lastTitle.split('|')
            val top = parts.getOrNull(1)?.toDoubleOrNull()
            if (parts.firstOrNull() == title && top != null &&
                (if (corrected) top > CSS_TOLERANCE else kotlin.math.abs(top) <= CSS_TOLERANCE)
            ) return
            SystemClock.sleep(POLL_MILLIS)
        }
        throw AssertionError("Expected button corrected=$corrected; title=$lastTitle")
    }

    private fun awaitUnpaddedAqaraBanner(
        scenario: ActivityScenario<MainActivity>,
        engine: AndroidBrowserEngineKind,
    ) {
        // Wait until the page has received the native inset change and republished its geometry.
        SystemClock.sleep(LAYOUT_STABILITY_MILLIS)
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        var lastTitle = ""
        while (SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity { activity ->
                lastTitle = activity.browserControllerForTesting().selectedTab.title
            }
            val parts = lastTitle.split('|')
            val padding = parts.getOrNull(1)?.toDoubleOrNull()
            val bannerTop = parts.getOrNull(2)?.toDoubleOrNull()
            if (parts.firstOrNull() == AQARA_TITLE && padding != null && bannerTop != null &&
                kotlin.math.abs(padding) <= CSS_TOLERANCE && kotlin.math.abs(bannerTop) <= CSS_TOLERANCE
            ) return
            SystemClock.sleep(POLL_MILLIS)
        }
        throw AssertionError("$engine: expected zero body padding and banner top; title=$lastTitle")
    }

    private fun awaitTopMargin(
        scenario: ActivityScenario<MainActivity>,
        engine: AndroidBrowserEngineKind,
        expectedPresent: Boolean,
    ) {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            var margin: Int? = null
            var expectedMargin: Int? = null
            var windowTop: Int? = null
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                val view = when (engine) {
                    AndroidBrowserEngineKind.GeckoView ->
                        (controller.selectedGeckoViewForTesting() as? ViewGroup)?.getChildAt(0)
                    AndroidBrowserEngineKind.SystemWebView ->
                        controller.selectedBrowserEngineViewForTesting()?.findWebView()
                }
                margin = (view?.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin
                expectedMargin = if (expectedPresent) {
                    ViewCompat.getRootWindowInsets(activity.window.decorView)?.getInsets(
                        WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout(),
                    )?.top
                } else {
                    0
                }
                if (view != null) {
                    val location = IntArray(2)
                    view.getLocationInWindow(location)
                    windowTop = location[1]
                }
            }
            if (expectedMargin != null && (!expectedPresent || expectedMargin!! > 0) &&
                margin == expectedMargin && windowTop == expectedMargin
            ) return
            SystemClock.sleep(POLL_MILLIS)
        }
        throw AssertionError("$engine: expected native top margin present=$expectedPresent")
    }

    private fun View.findWebView(): WebView? = when (this) {
        is WebView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { index ->
            getChildAt(index).findWebView()
        }
        else -> null
    }

    private companion object {
        const val TEST_ACTIVITY_ACTION = "dev.sk2andy.materialbrowser.test.AUTOMATIC_SAFE_AREA"
        const val TIMEOUT_MILLIS = 30_000L
        const val POLL_MILLIS = 50L
        const val LAYOUT_STABILITY_MILLIS = 600L
        const val CSS_TOLERANCE = 0.5
        const val AQARA_TITLE = "Aqara-style announcement"
        const val SAFE_START_TITLE = "Safe cover before detection"
        const val SAFE_NEXT_TITLE = "Safe cover on remembered domain"
        const val SLOW_SAFE_TITLE = "Delayed safe cover on other domain"
        const val EARLY_VISIBLE_TITLE = "Visible page with delayed image"
        const val SAFE_OTHER_TITLE = "Safe cover on other domain"
        const val OTHER_TITLE = "Unsafe fixed navigation"
        const val CORRECTABLE_TITLE = "Correctable fixed button"
        const val UNCORRECTABLE_TITLE = "Uncorrectable fixed button"

        val REPORT_TRIGGER = """
            function reportTrigger(details = {}) {
              const rect = trigger.getBoundingClientRect();
              document.title = 'Ready|' + JSON.stringify({
                ...details,
                x:Math.round((rect.x + rect.width / 2) * devicePixelRatio),
                y:Math.round((rect.y + rect.height / 2) * devicePixelRatio)
              });
            }
        """.trimIndent()

        val TRIGGER_READY = """
            $REPORT_TRIGGER
            // Open after the initial three-second fallback window has closed.
            window.addEventListener('load', () => setTimeout(reportTrigger, 3200));
        """.trimIndent()

        val MEASURE_INSETS = """
            function measure(control, flowTop) {
              let first, frames = 0, min = Infinity, max = -Infinity;
              function sample(time) {
                const rect = control.getBoundingClientRect();
                if (!first) {
                  const root = getComputedStyle(document.documentElement);
                  const inset = parseFloat(root.getPropertyValue('--candy-safe-area-inset-top'));
                  if (!(inset > 0) || rect.right <= 1 || getComputedStyle(control).visibility !== 'visible') {
                    requestAnimationFrame(sample);
                    return;
                  }
                }
                const top = rect.top * devicePixelRatio;
                const flow = flowTop() * devicePixelRatio;
                if (!first) first = {time, firstTop:top, firstFlow:flow};
                min = Math.min(min, top, flow);
                max = Math.max(max, top, flow);
                frames++;
                if (time - first.time < 750) requestAnimationFrame(sample);
                else document.title = 'Measured|' + JSON.stringify({...first, frames, min, max});
              }
              requestAnimationFrame(sample);
            }
        """.trimIndent()

        val SCROLLING_HEADER_PAGE = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Landing</title>
            <style>
              body{margin:0;height:2500px}
              header{position:fixed;top:0;left:0;right:0;height:94px;background:green;transition:transform .2s}
              header.off{transform:translateY(-100%)}
              .navbar-collapse{display:none;position:fixed;top:0;left:0;box-sizing:border-box;height:100vh;
                width:70%;overflow:hidden;transition:all .2s ease-in-out;transform:translateX(-100%);background:white}
              button,input{display:block;height:47px} input{width:100%;box-sizing:border-box}
            </style>
            <header><button>Menu</button><input type="search"></header>
            <div class="navbar-collapse"><button>Close</button></div>
            <main>${"<span></span>".repeat(520)}</main>
            <div style="position:fixed;top:0;left:0;right:0;display:none;background:purple">
              <form><input type="text"></form>
            </div>
            <script>
              $MEASURE_INSETS
              $REPORT_TRIGGER
              const header = document.querySelector('header');
              const trigger = header.querySelector('button');
              const drawer = document.querySelector('.navbar-collapse');
              const search = document.querySelector('form').parentElement;
              const main = document.querySelector('main');
              let hiddenBottom, searchTop;
              addEventListener('scroll', () => header.classList.toggle('off', scrollY > 0));
              header.ontransitionend = event => {
                if (event.propertyName !== 'transform') return;
                // Sample after the transition's final layout has been painted.
                requestAnimationFrame(() => requestAnimationFrame(() => {
                  const rect = header.getBoundingClientRect();
                  if (header.classList.contains('off')) {
                    hiddenBottom = rect.bottom;
                    search.style.display = 'block';
                    searchTop = search.querySelector('input').getBoundingClientRect().top * devicePixelRatio;
                    requestAnimationFrame(() => {
                      search.style.display = 'none';
                      scrollTo(0, 0);
                    });
                  } else reportTrigger({hiddenBottom, searchTop, shownTop:rect.top * devicePixelRatio});
                }));
              };
              trigger.onclick = () => {
                drawer.style.display = 'block';
                drawer.getBoundingClientRect();
                drawer.style.transform = 'none';
                measure(drawer.firstElementChild, () => main.getBoundingClientRect().top);
              };
              requestAnimationFrame(function start() {
                if (trigger.getBoundingClientRect().top > 0) scrollTo(0, 240);
                else requestAnimationFrame(start);
              });
            </script>
        """.trimIndent()

        val SLIDING_DRAWER_PAGE = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Landing</title>
            <style>
              body{margin:0} input{display:none} label,a{display:block;height:48px}
              div{position:fixed;top:0;bottom:0;left:0;width:65vw;overflow-y:auto;box-sizing:border-box;
                visibility:hidden;transform:translateX(-100%);transition:transform 250ms}
              :checked ~ div{visibility:visible;transform:translateX(0)}
            </style>
            <nav>
              <input id="toggle" type="checkbox" role="button" aria-haspopup="true">
              <label for="toggle">Menu</label>
              <div><a href="#first">First link</a></div>
            </nav>
            <script>
              $MEASURE_INSETS
              const trigger = document.querySelector('label');
              trigger.onclick = () => measure(document.querySelector('a'), () => trigger.getBoundingClientRect().top);
              $TRIGGER_READY
            </script>
        """.trimIndent()

        val TRANSITION_PAGE = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Landing</title>
            <style>
              body{margin:0} header{position:fixed;top:0;width:100%;height:48px}
              body,header{transition:all 0.6s linear}
              header.loaded{transition:inset 0.4s linear}
            </style>
            <header><button>Menu</button></header>
            <script>
              $MEASURE_INSETS
              const header = document.querySelector('header');
              measure(header, () => parseFloat(getComputedStyle(document.body).paddingTop));
              setTimeout(() => header.classList.add('loaded'), 180);
              setTimeout(() => window.dispatchEvent(new Event('resize')), 350);
            </script>
        """.trimIndent()

        val REOPENED_SEARCH_PAGE = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Landing</title>
            <style>
              body{margin:0;min-height:180vh}
              header{position:fixed;top:0;left:0;right:0;height:48px}
              input{display:block;width:90%;height:28px;margin:10px auto;font-size:16px}
            </style>
            <header><form><input type="search" autocomplete="off"></form></header>
            <script>
              const bar = document.querySelector('header');
              const trigger = document.querySelector('input');
              trigger.onfocus = () => {
                if (!trigger.value) {
                  trigger.value = 'query';
                  setTimeout(() => {
                    trigger.blur();
                    document.title = 'Results';
                  }, 450);
                  return;
                }
                // A fixed descendant refers to the viewport, not its shifted toolbar.
                setTimeout(() => {
                  const panel = document.createElement('div');
                  panel.style.cssText = 'position:fixed;top:48px;left:0;right:0;height:60vh;background:white';
                  panel.innerHTML = '<button>First</button><button>Second</button>';
                  for (const row of panel.children) row.style.cssText = 'display:block;width:100%;height:44px';
                  let pressed;
                  panel.onpointerdown = event => {
                    trigger.blur();
                    pressed = document.elementFromPoint(event.clientX, event.clientY)?.textContent;
                  };
                  panel.onclick = event => { document.title = 'Chosen|' + pressed + '|' + event.target.textContent; };
                  bar.append(panel);
                  const sample = () => {
                    const field = trigger.getBoundingClientRect();
                    const rect = bar.getBoundingClientRect();
                    const row = panel.firstElementChild.getBoundingClientRect();
                    return {
                      x:Math.round((row.x + row.width / 2) * devicePixelRatio),
                      y:Math.round((row.y + row.height / 2) * devicePixelRatio),
                      topPx:rect.top * devicePixelRatio,
                      gap:panel.getBoundingClientRect().top - rect.bottom,
                      accessible:document.activeElement === trigger &&
                        document.elementFromPoint(field.left + field.width / 2, field.bottom - 1) === trigger
                    };
                  };
                  requestAnimationFrame(() => requestAnimationFrame(() => {
                    const opened = sample();
                    setTimeout(() => {
                      document.title = 'Reopened|' + JSON.stringify({opened, settled:sample()});
                    }, 650);
                  }));
                }, 400);
              };
              $TRIGGER_READY
            </script>
        """.trimIndent()

        val SHELL_PAGE = """
            <!doctype html>
            <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover,interactive-widget=resizes-content">
            <title>Landing</title>
            <style>
              *{box-sizing:border-box} html{height:100%} body{margin:0;min-height:100dvh}
              #root{min-height:100dvh;display:flex;flex-direction:column}
              #landing{padding-top:96px} [hidden]{display:none!important}
              #shell{height:100dvh;overflow:hidden;display:flex;flex-direction:column}
              header{padding:10px;flex:none} main{flex:1;min-height:0;display:flex;flex-direction:column}
              article{flex:1;overflow-y:auto} section{height:1800px}
              form{flex:none;padding:0 12px calc(124px + env(safe-area-inset-bottom))}
              input{width:100%;height:44px;font-size:16px}
            </style>
            <div id="root">
              <div id="landing">Waiting</div>
              <div id="shell" hidden>
                <header><button>Menu</button></header>
                <main><article><section>Messages</section></article></main>
                <form><input type="text"></form>
              </div>
            </div>
            <script>
              setTimeout(() => {
                document.querySelector('#landing').hidden = true;
                document.querySelector('#shell').hidden = false;
                const header = document.querySelector('header');
                const input = document.querySelector('input');
                let firstHeaderTop;
                const report = () => {
                  const rect = input.getBoundingClientRect();
                  const title = JSON.stringify({top:header.getBoundingClientRect().top, firstHeaderTop,
                    bottom:document.querySelector('form').getBoundingClientRect().bottom, scroll:scrollY,
                    height:innerHeight, viewportTop:visualViewport.offsetTop, density:devicePixelRatio,
                    path:location.pathname, inputX:rect.x+rect.width/2,
                    inputY:rect.y+rect.height/2, focused:document.activeElement===input});
                  if (document.title !== title) document.title = title;
                };
                requestAnimationFrame(() => {
                  firstHeaderTop = header.getBoundingClientRect().top;
                  report();
                  setInterval(report, 100);
                });
              }, 3600);
            </script>
        """.trimIndent()

        fun overlayPage(search: Boolean) = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
            <title>Landing</title>
            <style>
              body{margin:0;padding-top:120px}
              button{display:block;width:100%;height:48px}
              div{position:fixed;left:0;top:0;bottom:0;box-sizing:border-box;background:white}
            </style>
            <button>Open</button>
            <script>
              const search = $search;
              const trigger = document.querySelector('button');
              trigger.onclick = event => {
                const panel = document.createElement('div');
                panel.style.width = search ? '100vw' : '85vw';
                const root = search ? panel.attachShadow({mode:'open'}) : panel;
                const control = document.createElement(search ? 'input' : 'button');
                if (search) {
                  control.type = 'search';
                  control.style.cssText = 'display:block;height:48px;font-size:16px';
                } else control.textContent = 'Close';
                root.append(control);
                document.body.append(panel);
                if (search) control.focus();
                const measure = () => ({
                  topPx:control.getBoundingClientRect().top * devicePixelRatio,
                  flow:trigger.getBoundingClientRect().top,
                  scroll:scrollY,
                  focused:root.activeElement === control
                });
                requestAnimationFrame(() => requestAnimationFrame(() => {
                  const opened = measure();
                  setTimeout(() => {
                    document.title = 'Opened|' + JSON.stringify({trusted:event.isTrusted, opened, settled:measure()});
                  }, 300);
                }));
              };
              $TRIGGER_READY
            </script>
        """.trimIndent()

        fun fixedButtonPage(title: String, uncorrectable: Boolean) = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>$title</title>
            <meta name="theme-color" content="#19743e">
            <style>html,body{margin:0} button{position:fixed;top:0;left:0}</style>
            <button ${if (uncorrectable) "style=\"top:0 !important\"" else ""}>Open menu</button>
            <script>
              setInterval(() => {
                const top = document.querySelector('button').getBoundingClientRect().top;
                const title = '$title|' + top;
                if (document.title !== title) document.title = title;
              }, 100);
            </script>
        """.trimIndent()

        val NATIVE_THEME_PAGE = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>ThemeLight</title><meta name="theme-color" content="#ffffff">
            <style>
              html,body{margin:0;min-height:100vh;background:#fff;color:#182028}
              html.dark,html.dark body{background:#182028;color:#fff}
              header{position:fixed;top:0!important;left:0;right:0;height:64px;background:#fff;color:inherit}
              html.dark header{background:#182028}
              button{position:fixed;top:0!important;left:0;width:100px;height:50px}
              main{margin:78px 12px}
            </style>
            <header><button style="top:0 !important">Theme</button></header><main>Website theme test</main>
            <script>
              document.querySelector('button').onclick = () => {
                const dark = document.documentElement.classList.toggle('dark');
                const theme = document.querySelector('meta[name=theme-color]');
                if (theme) {
                  if (dark) theme.content = '#182028';
                  else theme.remove();
                }
                document.title = dark ? 'ThemeDark' : 'ThemeLight';
              };
            </script>
        """.trimIndent()

        val STANDALONE_THEME_PAGE = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
            <title>ControlLight</title><meta name="theme-color" content="#ffffff">
            <style>
              html,body{margin:0;min-height:100vh;background:#fff;color:#304050}
              html.dark,html.dark body{background:#304050;color:#fff}
              header{position:fixed;top:var(--candy-safe-area-inset-top, env(safe-area-inset-top));left:0;right:0;height:64px;background:#fff;color:inherit}
              html.dark header{background:#304050}
              button{width:100px;height:50px}
              main{margin:96px 12px}
            </style>
            <header><button>Theme</button></header><main>Standalone theme test</main>
            <script>
              document.querySelector('button').onclick = () => {
                const dark = document.documentElement.classList.toggle('dark');
                document.querySelector('meta[name=theme-color]').content = dark ? '#304050' : '#ffffff';
                document.title = dark ? 'ControlDark' : 'ControlLight';
              };
            </script>
        """.trimIndent()

        val AQARA_PAGE = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
            <title>$AQARA_TITLE</title>
            <style>html,body{margin:0} .announcement{height:30px;background:#ddd} header{height:48px}</style>
            <div class="announcement"><div><div><div><div><div><div><div><div><div>
              <p style="margin:0">Free shipping on orders over €99</p>
            </div></div></div></div></div></div></div></div></div></div>
            <header><button>Menu</button> Aqara Shop</header><main>Product</main>
            <script>
              setInterval(() => {
                const padding = parseFloat(getComputedStyle(document.body).paddingTop);
                const bannerTop = document.querySelector('.announcement').getBoundingClientRect().top;
                const title = '$AQARA_TITLE|' + padding + '|' + bannerTop;
                if (document.title !== title) document.title = title;
              }, 100);
            </script>
        """.trimIndent()

        fun safePage(title: String) = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
            <title>$title</title>
            <style>html,body{margin:0} body{padding-top:120px}</style>
            <main>Content safely below the status bar</main>
        """.trimIndent()

        val EARLY_VISIBLE_PAGE = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
            <title>$EARLY_VISIBLE_TITLE</title>
            <style>html,body{margin:0;min-height:100%;background:#1967d2} main{padding-top:120px}</style>
            <main>Visible page while an image loads</main>
            <img src="/site-matrix/slow-resource" width="1" height="1">
        """.trimIndent()

        val OTHER_UNSAFE_PAGE = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
            <title>$OTHER_TITLE</title>
            <style>html,body{margin:0} nav{position:fixed;top:0;height:40px;width:100%}</style>
            <nav style="top:0 !important"><button>Open navigation</button></nav><main>Other website</main>
        """.trimIndent()
    }
}
