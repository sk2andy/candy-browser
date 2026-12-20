package dev.sk2andy.materialbrowser

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.EdgeToEdgeSiteFixtureServer
import dev.sk2andy.materialbrowser.browser.StartupAddressFocusMode
import dev.sk2andy.materialbrowser.browser.isFreshBlankTab
import dev.sk2andy.materialbrowser.browser.engine.BrowserEngineContentKind
import dev.sk2andy.materialbrowser.browser.gecko.AndroidBrowserEngineSessionPort
import dev.sk2andy.materialbrowser.browser.gecko.GeckoBrowserEngineSessionFactory
import dev.sk2andy.materialbrowser.browser.gecko.GeckoSessionStateSnapshot
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GeckoSessionStateStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineCommands
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class MainActivityRestoredTabInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    fun setUp() {
        clearPreferences()
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        BrowserSessionStore(context).apply {
            assertTrue(saveAndroidBrowserEngineKind(AndroidBrowserEngineKind.GeckoView))
            saveStartupAnimationEnabled(false)
            saveStartupAddressFocusMode(StartupAddressFocusMode.Never)
            saveOpenHomeOnStartupEnabled(false)
        }
    }

    @After
    fun tearDown() = clearPreferences()

    @Test
    fun launcherShowsLastTabWithoutKeyboardInputAndKeepsItAfterBackgrounding() {
        verifyRestoredLauncherTab()
    }

    @Test
    fun launcherLoadsSelectedUrlInsteadOfAnOlderNativeSessionSnapshot() {
        val currentRequests = AtomicInteger()
        EdgeToEdgeSiteFixtureServer { path ->
            when (path) {
                "/warm", "/old" -> FIXTURE_HTML
                "/current" -> {
                    currentRequests.incrementAndGet()
                    FIXTURE_HTML
                }
                else -> ""
            }
        }.use { server ->
            val tab = BrowserTab(
                id = UUID.randomUUID().toString(),
                url = server.fixtureUrl("/old"),
                lastAccessedAt = System.currentTimeMillis(),
            )
            val store = BrowserSessionStore(context)
            val nativeStore = GeckoSessionStateStore(context)
            val intent = Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
            try {
                val oldSnapshot = captureNativeHistory(tab, server.fixtureUrl("/warm"))
                assertTrue(nativeStore.save(oldSnapshot))
                // The selected address was persisted ahead of Gecko's batched history.
                val selected = tab.copy(url = server.fixtureUrl("/current"), title = "")
                assertTrue(store.saveTabsImmediately(listOf(selected), selected.id))
                assertEquals(oldSnapshot, nativeStore.load(tab.id))
                ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                    awaitPage(scenario, selected)
                    assertEquals(1, currentRequests.get())
                }
            } finally {
                nativeStore.delete(tab.id)
            }
        }
    }

    private fun captureNativeHistory(tab: BrowserTab, previousUrl: String): GeckoSessionStateSnapshot {
        lateinit var engineSession: AndroidBrowserEngineSessionPort
        lateinit var view: View
        instrumentation.runOnMainSync {
            engineSession = GeckoBrowserEngineSessionFactory(context).create(
                tabId = tab.id,
                profileId = tab.profileId,
                isPrivate = false,
                contentKind = BrowserEngineContentKind.RegularTab,
                eventSink = {},
            )
            view = engineSession.createView(context)
            engineSession.execute(BrowserEngineCommands.load(previousUrl))
        }
        try {
            assertTrue("Initial native history did not settle", awaitNativeHistory {
                engineSession.historyUrlAtOffset(0) == previousUrl
            })
            instrumentation.runOnMainSync { engineSession.execute(BrowserEngineCommands.load(tab.url)) }
            var encoded: String? = null
            assertTrue("Native history did not capture the older tab address", awaitNativeHistory {
                if (engineSession.historyUrlAtOffset(0) == tab.url &&
                    engineSession.historyUrlAtOffset(-1) == previousUrl
                ) {
                    encoded = engineSession.sessionStateSnapshot()
                }
                encoded != null
            })
            return GeckoSessionStateSnapshot(tab.id, tab.profileId, requireNotNull(encoded))
        } finally {
            instrumentation.runOnMainSync {
                engineSession.releaseView(view)
                engineSession.execute(BrowserEngineCommands.close())
            }
        }
    }

    private fun awaitNativeHistory(predicate: () -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + 30_000L
        var complete = false
        while (!complete && SystemClock.uptimeMillis() < deadline) {
            instrumentation.runOnMainSync { complete = predicate() }
            if (!complete) SystemClock.sleep(50L)
        }
        return complete
    }

    @Test
    fun startupHomeOpensWithoutKeyboardOnSystemWebView() {
        verifyStartupHomeWithoutKeyboard(AndroidBrowserEngineKind.SystemWebView)
    }

    @Test
    fun startupHomeOpensWithoutKeyboardAfterStartupAnimation() {
        BrowserSessionStore(context).saveStartupAnimationEnabled(true)
        verifyStartupHomeWithoutKeyboard(AndroidBrowserEngineKind.GeckoView)
    }

    private fun verifyStartupHomeWithoutKeyboard(engine: AndroidBrowserEngineKind) {
        val tab = BrowserTab(
            id = "last-open-tab-${UUID.randomUUID()}",
            url = "https://example.com/",
            title = "Previous title",
            lastAccessedAt = System.currentTimeMillis(),
        )
        BrowserSessionStore(context).apply {
            assertTrue(saveAndroidBrowserEngineKind(engine))
            saveOpenHomeOnStartupEnabled(true)
            assertTrue(saveTabsImmediately(listOf(tab), tab.id))
        }
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            SystemClock.sleep(2_000L)
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertTrue(controller.selectedTab.isFreshBlankTab)
                assertTrue(controller.activeTabs.any { it.id == tab.id })
                assertFalse(
                    ViewCompat.getRootWindowInsets(activity.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true,
                )
                controller.selectTab(tab.id)
                instrumentation.callActivityOnNewIntent(activity, intent)
            }
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertTrue(controller.selectedTab.isFreshBlankTab)
                assertTrue(controller.activeTabs.any { it.id == tab.id })
                assertFalse(
                    ViewCompat.getRootWindowInsets(activity.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true,
                )
            }
        }
    }

    private fun verifyRestoredLauncherTab() {
        EdgeToEdgeSiteFixtureServer { FIXTURE_HTML }.use { server ->
            val tab = BrowserTab(
                id = "last-open-tab-${UUID.randomUUID()}",
                url = server.fixtureUrl("/site-matrix/restored-tab"),
                title = "Previous title",
                lastAccessedAt = System.currentTimeMillis(),
            )
            assertTrue(BrowserSessionStore(context).saveTabsImmediately(listOf(tab), tab.id))
            val intent = Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                awaitPage(scenario, tab)
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                awaitPage(scenario, tab)
            }
        }
    }

    private fun awaitPage(scenario: ActivityScenario<MainActivity>, expectedTab: BrowserTab) {
        val deadline = SystemClock.uptimeMillis() + 30_000L
        var loaded = false
        var observedUrl = ""
        while (!loaded && SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity { activity ->
                val controller = activity.browserControllerForTesting()
                assertEquals(expectedTab.id, controller.selectedTabId)
                observedUrl = controller.selectedTab.url
                loaded = observedUrl == expectedTab.url &&
                    controller.selectedTab.title == FIXTURE_TITLE &&
                    controller.selectedBrowserEngineViewForTesting()?.isShown == true
                assertFalse(
                    ViewCompat.getRootWindowInsets(activity.window.decorView)
                        ?.isVisible(WindowInsetsCompat.Type.ime()) == true,
                )
            }
            if (!loaded) SystemClock.sleep(50)
        }
        assertTrue("Expected ${expectedTab.url} without typing or resizing, saw $observedUrl", loaded)
        var painted = false
        while (!painted && SystemClock.uptimeMillis() < deadline) {
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            if (screenshot != null) {
                val pixel = screenshot.getPixel(screenshot.width / 2, screenshot.height / 2)
                painted = Color.green(pixel) > 140 && Color.red(pixel) < 50 &&
                    Color.blue(pixel) < 50
                screenshot.recycle()
            }
            if (!painted) SystemClock.sleep(50)
        }
        assertTrue("Restored document must be visible before keyboard interaction", painted)
    }

    private fun clearPreferences() {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private companion object {
        const val FIXTURE_TITLE = "Restored Candy page"
        const val FIXTURE_HTML = """
            <!doctype html>
            <html>
            <head><meta name="viewport" content="width=device-width, initial-scale=1">
            <title>Restored Candy page</title>
            <style>html, body { margin: 0; min-height: 100vh; background: rgb(0, 180, 0); }</style>
            </head><body></body>
            </html>
        """
    }
}
