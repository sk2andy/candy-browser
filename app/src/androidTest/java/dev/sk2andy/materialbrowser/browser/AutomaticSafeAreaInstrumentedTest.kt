package dev.sk2andy.materialbrowser.browser

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.CandyApplication
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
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
    fun systemWebViewKeepsRevealedFullHeightShellInBoundsWithKeyboard() {
        assertRevealedShell(AndroidBrowserEngineKind.SystemWebView)
    }

    @Test
    fun geckoKeepsRevealedFullHeightShellInBounds() {
        assertRevealedShell(AndroidBrowserEngineKind.GeckoView)
    }

    @Test
    fun systemWebViewProtectsLateMenuWithoutShiftingThePage() {
        assertLateMenu(AndroidBrowserEngineKind.SystemWebView)
    }

    @Test
    fun geckoProtectsLateMenuWithoutShiftingThePage() {
        assertLateMenu(AndroidBrowserEngineKind.GeckoView)
    }

    private fun assertRevealedShell(engine: AndroidBrowserEngineKind) {
        withLateLayout(engine, SHELL_PAGE) { scenario, safeTopPx ->
            awaitTopMargin(scenario, engine, expectedPresent = true)
            var viewportHeightPx = 0
            scenario.onActivity { viewportHeightPx = it.window.decorView.height - safeTopPx }
            val before = awaitGeometry(scenario, "Revealed shell must fit the viewport") {
                abs(it.getDouble("height") * it.getDouble("density") - viewportHeightPx) < 3 &&
                    abs(it.getDouble("top")) <= CSS_TOLERANCE &&
                    abs(it.getDouble("bottom") - it.getDouble("height")) <= 1.0 &&
                    abs(it.getDouble("scroll")) <= CSS_TOLERANCE
            }
            val density = before.getDouble("density").toFloat()
            val x = before.getDouble("inputX").toFloat() * density
            val y = safeTopPx + before.getDouble("inputY").toFloat() * density
            tap(x, y)
            val after = awaitGeometry(scenario, "Opening the keyboard must not pan the header offscreen") {
                it.getBoolean("focused") && it.getDouble("height") < before.getDouble("height") - 50 &&
                    abs(it.getDouble("top")) <= CSS_TOLERANCE &&
                    abs(it.getDouble("bottom") - it.getDouble("height")) <= 1.0 &&
                    abs(it.getDouble("scroll")) <= CSS_TOLERANCE
            }
            awaitTopMargin(scenario, engine, expectedPresent = true)
            scenario.onActivity { activity ->
                WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .hide(WindowInsetsCompat.Type.ime())
            }
            val restored = awaitGeometry(scenario, "Closing the keyboard must restore the viewport") {
                abs(it.getDouble("height") - before.getDouble("height")) <= 1.0 &&
                    abs(it.getDouble("top")) <= CSS_TOLERANCE &&
                    abs(it.getDouble("bottom") - it.getDouble("height")) <= 1.0 &&
                    abs(it.getDouble("scroll")) <= CSS_TOLERANCE
            }
            awaitTopMargin(scenario, engine, expectedPresent = true)
            android.util.Log.i("CandySafeAreaTest", "$engine IME $before -> $after -> $restored")
        }
    }

    private fun tap(x: Float, y: Float) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                assertTrue(automation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
    }

    private fun assertLateMenu(engine: AndroidBrowserEngineKind) {
        withLateLayout(engine, MENU_PAGE) { scenario, safeTopPx ->
            val initial = awaitGeometry(scenario, "Menu trigger not ready") { it.getBoolean("ready") }
            val density = initial.getDouble("density").toFloat()
            val x = initial.getDouble("buttonX").toFloat() * density
            val y = initial.getDouble("buttonY").toFloat() * density
            for (step in 1..4) {
                tap(x, y)
                val report = awaitGeometry(scenario, "Late menu did not reflect tap $step") {
                    it.getInt("step") == step
                }
                android.util.Log.i("CandySafeAreaTest", "$engine menu safeTop=$safeTopPx $report")
                assertTrue(report.getBoolean("trusted"))
                assertEquals(100.0, report.getDouble("flow"), CSS_TOLERANCE)
                assertEquals(100.0, report.getDouble("scroll"), CSS_TOLERANCE)
                if (step % 2 == 1) {
                    for (field in listOf("first", "top")) {
                        val top = report.getDouble(field) * density
                        assertTrue("Unsafe or doubled menu inset: $report", top >= safeTopPx - 1 && top <= safeTopPx + 16)
                    }
                } else {
                    assertEquals(0.0, report.getDouble("top"), CSS_TOLERANCE)
                }
                awaitTopMargin(scenario, engine, expectedPresent = false)
            }
        }
    }

    private fun withLateLayout(
        engine: AndroidBrowserEngineKind,
        html: String,
        action: (ActivityScenario<MainActivity>, Int) -> Unit,
    ) {
        assertTrue(store.saveAndroidBrowserEngineKind(engine))
        EdgeToEdgeSiteFixtureServer { html }.use { server ->
            val tab = BrowserTab(
                id = "late-layout",
                lastAccessedAt = System.currentTimeMillis(),
                url = server.fixtureUrl("/site-matrix/late-layout"),
            )
            assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
            ActivityScenario.launch<MainActivity>(
                Intent(context, MainActivity::class.java).setAction(TEST_ACTIVITY_ACTION),
            ).use { scenario ->
                awaitPage(scenario, "Landing")
                awaitTopMargin(scenario, engine, expectedPresent = false)
                var safeTopPx = 0
                scenario.onActivity { activity ->
                    safeTopPx = requireNotNull(ViewCompat.getRootWindowInsets(activity.window.decorView))
                        .getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()).top
                }
                assertTrue(safeTopPx > 0)
                action(scenario, safeTopPx)
            }
        }
    }

    private fun awaitGeometry(
        scenario: ActivityScenario<MainActivity>,
        message: String,
        predicate: (JSONObject) -> Boolean,
    ): JSONObject {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        var latest = ""
        while (SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity { latest = it.browserControllerForTesting().selectedTab.title }
            val report = runCatching { JSONObject(latest) }.getOrNull()
            if (report != null && predicate(report)) return report
            SystemClock.sleep(POLL_MILLIS)
        }
        throw AssertionError("$message; latest=$latest")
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

    private fun bannerPixel(scenario: ActivityScenario<MainActivity>): Int {
        var safeTop = 0
        scenario.onActivity { activity ->
            safeTop = requireNotNull(ViewCompat.getRootWindowInsets(activity.window.decorView)).getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout(),
            ).top
        }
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

    private fun awaitPage(scenario: ActivityScenario<MainActivity>, title: String) {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            var ready = false
            scenario.onActivity { activity ->
                val tab = activity.browserControllerForTesting().selectedTab
                ready = (tab.title == title || tab.title.startsWith("$title|")) && !tab.isLoading
            }
            if (ready) return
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
        var geometry = ""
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
            geometry = "margin=$margin, expected=$expectedMargin, windowTop=$windowTop"
            SystemClock.sleep(POLL_MILLIS)
        }
        throw AssertionError("$engine: expected native top margin present=$expectedPresent; $geometry")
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

        fun fixedButtonPage(title: String, uncorrectable: Boolean) = """
            <!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>$title</title>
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
                const input = document.querySelector('input');
                const report = () => {
                  const rect = input.getBoundingClientRect();
                  const title = JSON.stringify({top:document.querySelector('header').getBoundingClientRect().top,
                    bottom:document.querySelector('form').getBoundingClientRect().bottom, scroll:scrollY,
                    height:innerHeight, density:devicePixelRatio, inputX:rect.x+rect.width/2,
                    inputY:rect.y+rect.height/2, focused:document.activeElement===input});
                  if (document.title !== title) document.title = title;
                };
                setInterval(report, 100);
              }, 3600);
            </script>
        """.trimIndent()

        val MENU_PAGE = """
            <!doctype html>
            <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
            <title>Landing</title>
            <style>
              body{margin:0;padding-top:100px;height:3000px}
              [role=menu]{position:fixed;top:4px;left:8px;width:160px;background:white}
              [role=menuitem]{display:block;height:44px}
            </style>
            <main style="display:flow-root"><button style="margin:144px 0 0 24px;height:48px">Toggle menu</button></main>
            <script>
              const button = document.querySelector('button');
              const menu = document.createElement('div');
              menu.setAttribute('role','menu');
              menu.innerHTML = '<button role="menuitem">Account</button><button role="menuitem">Settings</button>';
              const topOfMenu = () => menu.firstElementChild.getBoundingClientRect().top;
              let step = 0;
              function report(first, trusted) {
                const rect = button.getBoundingClientRect();
                document.title = JSON.stringify({ready:true, step, trusted, first, top:topOfMenu(),
                  flow:document.querySelector('main').getBoundingClientRect().top + scrollY,
                  scroll:scrollY, density:devicePixelRatio, buttonX:rect.x+rect.width/2, buttonY:rect.y+rect.height/2});
              }
              button.onclick = event => {
                step++;
                if (!menu.isConnected) document.body.appendChild(menu);
                else menu.hidden = !menu.hidden;
                queueMicrotask(() => requestAnimationFrame(() => {
                  const first = topOfMenu();
                  requestAnimationFrame(() => report(first, event.isTrusted));
                }));
              };
              setTimeout(() => {
                scrollTo(0,100);
                requestAnimationFrame(() => report(0,false));
              }, 3600);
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
