package dev.sk2andy.materialbrowser

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.EdgeToEdgeSiteFixtureServer
import dev.sk2andy.materialbrowser.browser.StartupAddressFocusMode
import dev.sk2andy.materialbrowser.browser.isFreshBlankTab
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.InactiveTabLifetime
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityLastActiveTabRetentionInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val store = BrowserSessionStore(context)

    @Before
    fun setUp() {
        clearPreferences()
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        store.saveStartupAnimationEnabled(false)
        store.saveStartupAddressFocusMode(StartupAddressFocusMode.Never)
        store.saveOpenHomeOnStartupEnabled(false)
        store.saveInactiveTabLifetime(InactiveTabLifetime.ThirtyMinutes)
        store.saveLastActiveTabTimeoutMinutes(1)
        assertTrue(store.saveAndroidBrowserEngineKind(AndroidBrowserEngineKind.GeckoView))
    }

    @After
    fun tearDown() = clearPreferences()

    @Test
    fun realProcessLifecycleShortReturnKeepsPageThenLongAbsenceClearsAllExpiredTabs() {
        EdgeToEdgeSiteFixtureServer {
            """
                <!doctype html>
                <html><head><meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Active tab fixture</title>
                <style>
                    body { font: 18px sans-serif; background: #e8f0fa; padding: 72px 16px 16px; }
                    main { background: white; border-radius: 20px; padding: 24px; }
                </style></head>
                <body><main><h1>Active tab fixture</h1><p>Three tabs open.</p></main></body></html>
            """.trimIndent()
        }
            .use { server ->
                val now = System.currentTimeMillis()
                val tabs = listOf(
                    BrowserTab(id = "a", lastAccessedAt = now - 1_760_000L, url = server.fixtureUrl("/a")),
                    BrowserTab(id = "b", lastAccessedAt = now - 1_760_000L, url = server.fixtureUrl("/b")),
                    BrowserTab(id = "c", lastAccessedAt = now, url = server.fixtureUrl("/c")),
                )
                assertTrue(store.saveTabsImmediately(tabs, "c"))
                val intent = Intent(context, MainActivity::class.java)
                    .setAction("dev.sk2andy.materialbrowser.test.LAST_ACTIVE_TAB_RETURN")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val activity = instrumentation.startActivitySync(intent) as MainActivity
                try {
                    val originalController = activity.browserControllerForTesting()
                    instrumentation.runOnMainSync {
                        assertEquals("c", originalController.selectedTabId)
                        assertEquals(3, originalController.tabs.size)
                    }
                    enterBackground()
                    SystemClock.sleep(2_000L)
                    returnToCandy()
                    instrumentation.runOnMainSync {
                        assertSame(originalController, activity.browserControllerForTesting())
                        assertEquals("c", originalController.selectedTabId)
                    }
                    SystemClock.sleep(1_500L)
                    capture("short-return.png")
                    enterBackground()
                    SystemClock.sleep(62_000L)
                    returnToCandy()
                    instrumentation.runOnMainSync {
                        assertSame(originalController, activity.browserControllerForTesting())
                        assertTrue(originalController.tabs.single().isFreshBlankTab)
                        assertTrue(originalController.tabs.none { tab -> tabs.any { it.id == tab.id } })
                    }
                    SystemClock.sleep(1_500L)
                    capture("long-return.png")
                } finally {
                    instrumentation.runOnMainSync { activity.finish() }
                    instrumentation.waitForIdleSync()
                }
            }
    }

    @Test
    fun activityRecreationWithoutBackgroundKeepsTheSelectedTab() {
        val tab = BrowserTab(
            id = "selection",
            lastAccessedAt = System.currentTimeMillis() - 3_600_000L,
            url = "https://example.test/selection",
        )
        assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(tab.id, activity.browserControllerForTesting().selectedTabId)
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                assertEquals(tab.id, activity.browserControllerForTesting().selectedTabId)
            }
        }
    }

    private fun enterBackground() {
        assertTrue(UiDevice.getInstance(instrumentation).pressHome())
        awaitProcessState(started = false)
    }

    private fun returnToCandy() {
        context.startActivity(
            Intent(context, MainActivity::class.java)
                .setAction("dev.sk2andy.materialbrowser.test.LAST_ACTIVE_TAB_RETURN")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
        )
        awaitProcessState(started = true)
    }

    private fun awaitProcessState(started: Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            var isStarted = false
            instrumentation.runOnMainSync {
                isStarted = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }
            if (isStarted == started) return
            SystemClock.sleep(50L)
        }
        throw AssertionError("Process lifecycle did not reach started=$started")
    }

    private fun capture(name: String) {
        val dir = File(context.getExternalFilesDir(null), "issue465").apply { mkdirs() }
        assertTrue(UiDevice.getInstance(instrumentation).takeScreenshot(File(dir, name)))
    }

    private fun clearPreferences() {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }
}
