package dev.sk2andy.materialbrowser.browser

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.webkit.WebView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebFormKeyboardInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val isEmulator = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish"
    private val preferences = context.getSharedPreferences(
        BrowserSessionStore.PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    @After
    fun tearDown() {
        if (isEmulator) preferences.edit().clear().commit()
    }

    @Test
    fun systemWebViewKeepsShortFormVisibleAboveKeyboardInPortrait() {
        withForm(AndroidBrowserEngineKind.SystemWebView) { scenario ->
            enterText(scenario, landscape = false)
        }
    }

    @Test
    fun systemWebViewKeepsShortFormVisibleAboveKeyboardInLandscape() {
        withForm(AndroidBrowserEngineKind.SystemWebView) { scenario ->
            rotate(landscape = true)
            enterText(scenario, landscape = true)
        }
    }

    @Test
    fun geckoKeepsShortFormPaintedThroughRotationAndKeyboardDismissal() {
        assumeFalse(BuildConfig.SYSTEM_WEBVIEW_ONLY)
        withForm(AndroidBrowserEngineKind.GeckoView) { scenario ->
            enterText(scenario, landscape = false)
            rotate(landscape = true)
            device.waitForIdle()
            awaitField(scenario, landscape = true, keyboard = true)
            instrumentation.sendStringSync("z")
            device.waitForIdle()
            awaitField(scenario, landscape = true, keyboard = true)
            assertTrue(device.pressBack())
            awaitField(scenario, landscape = true, keyboard = false)
        }
    }

    @Test
    fun systemWebViewKeepsDismissedKeyboardClosedWhenReturningToRead() {
        val article = HTML.replace("55vh", "10vh") + "<p style='height:300vh'>Read on</p>"
        withForm(AndroidBrowserEngineKind.SystemWebView, article) { scenario ->
            enterText(scenario, landscape = false)
            assertTrue(device.pressBack())
            awaitField(scenario, landscape = false, keyboard = false)
            scenario.onActivity { activity ->
                val view = activity.browserControllerForTesting().selectedBrowserEngineViewForTesting() as WebView
                view.scrollTo(0, view.height)
                assertTrue(view.scrollY >= view.height)
            }
            leaveAndReturn(scenario)
            scenario.onActivity { activity ->
                val view = activity.browserControllerForTesting().selectedBrowserEngineViewForTesting() as WebView
                val insets = requireNotNull(ViewCompat.getRootWindowInsets(view))
                assertFalse(insets.isVisible(WindowInsetsCompat.Type.ime()))
                assertTrue(view.scrollY >= view.height)
                view.scrollTo(0, 0)
            }
            enterText(scenario, landscape = false)
        }
    }

    @Test
    fun systemWebViewRetainsTheEditorWhenLeavingWithKeyboardOpen() {
        withForm(AndroidBrowserEngineKind.SystemWebView) { scenario ->
            enterText(scenario, landscape = false)
            repeat(3) { round ->
                leaveAndReturn(scenario)
                awaitField(scenario, landscape = false, keyboard = true)
                instrumentation.sendStringSync("z")
                awaitField(scenario, landscape = false, keyboard = true)
                val read = CountDownLatch(1)
                var value: String? = null
                scenario.onActivity { activity ->
                    val view = activity.browserControllerForTesting().selectedBrowserEngineViewForTesting() as WebView
                    view.evaluateJavascript("document.activeElement.value") {
                        value = it
                        read.countDown()
                    }
                }
                assertTrue(read.await(5, TimeUnit.SECONDS))
                assertEquals("\"note${"z".repeat(round + 1)}\"", value)
            }
        }
    }

    private fun leaveAndReturn(scenario: ActivityScenario<MainActivity>) {
        var taskId = 0
        scenario.onActivity { taskId = it.taskId }
        assertTrue(device.pressHome())
        device.waitForIdle()
        instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.REORDER_TASKS)
        try {
            context.getSystemService(ActivityManager::class.java).moveTaskToFront(taskId, 0)
        } finally {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
        scenario.moveToState(Lifecycle.State.RESUMED)
        device.waitForIdle()
    }

    private fun withForm(
        engine: AndroidBrowserEngineKind,
        html: String = HTML,
        block: (ActivityScenario<MainActivity>) -> Unit,
    ) {
        assumeTrue("Rotation tests require an emulator", isEmulator)
        preferences.edit().clear().commit()
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        val store = BrowserSessionStore(context)
        store.saveStartupAnimationEnabled(false)
        store.saveAndroidBrowserEngineKind(engine)
        EdgeToEdgeSiteFixtureServer { html }.use { server ->
            val tab = BrowserTab(
                id = "short-form",
                lastAccessedAt = System.currentTimeMillis(),
                url = server.url,
            )
            assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
            ActivityScenario.launch<MainActivity>(
                Intent(context, MainActivity::class.java).setAction(TEST_ACTIVITY_ACTION),
            ).use { scenario ->
                // The launcher temporarily forces portrait and can restore the previous
                // user rotation when a new Activity takes over. Rotate only in the app.
                val rotation = device.executeShellCommand("wm user-rotation").trim()
                try {
                    rotate(landscape = false)
                    awaitField(scenario, landscape = false, keyboard = false)
                    block(scenario)
                } finally {
                    device.executeShellCommand("wm user-rotation $rotation")
                }
            }
        }
    }

    private fun rotate(landscape: Boolean) {
        device.executeShellCommand("wm user-rotation lock ${if (landscape) 1 else 0}")
    }

    private fun enterText(scenario: ActivityScenario<MainActivity>, landscape: Boolean) {
        val center = awaitField(scenario, landscape, keyboard = false)
        assertTrue(device.click(device.displayWidth / 2, center))
        device.waitForIdle()
        instrumentation.sendStringSync("note")
        device.waitForIdle()
        awaitField(scenario, landscape, keyboard = true)
    }

    // On rotation Gecko can still report the editor's bounds when its bottom pixels are blank.
    // Check enough painted pixels for the 16px line plus padding on the composited display.
    private fun awaitField(
        scenario: ActivityScenario<MainActivity>,
        landscape: Boolean,
        keyboard: Boolean,
    ): Int {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        val minimumHeight = (24 * context.resources.displayMetrics.density).toInt()
        var windowFocused = false
        var imeHeight = 0
        var fieldHeight = 0
        var previousCenter = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity { activity ->
                windowFocused = activity.hasWindowFocus()
                val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)
                imeHeight = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            }
            if (
                windowFocused && (device.displayWidth > device.displayHeight) == landscape &&
                (imeHeight > 0) == keyboard
            ) {
                val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                try {
                    val x = bitmap.width / 2
                    val rows = 0 until bitmap.height - imeHeight
                    val top = rows.firstOrNull { isFieldPixel(bitmap.getPixel(x, it)) }
                    val bottom = rows.lastOrNull { isFieldPixel(bitmap.getPixel(x, it)) }
                    if (top != null && bottom != null) {
                        fieldHeight = bottom - top + 1
                        val center = (top + bottom) / 2
                        if (fieldHeight >= minimumHeight && center == previousCenter) return center
                        previousCenter = center
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            SystemClock.sleep(100)
        }
        throw AssertionError(
            "Expected field in landscape=$landscape with keyboard=$keyboard, " +
                "focused=$windowFocused, IME height=$imeHeight, visible field=$fieldHeight, minimum=$minimumHeight",
        )
    }

    // The IME casts a translucent shadow over the bottom of the field on API 35.
    private fun isFieldPixel(color: Int): Boolean =
        Color.red(color) in 20..35 && Color.green(color) in 170..195 && Color.blue(color) in 95..115

    private companion object {
        const val TEST_ACTIVITY_ACTION = "dev.sk2andy.materialbrowser.test.SHORT_WEB_FORM"
        const val TIMEOUT_MILLIS = 30_000L
        val HTML = """
            <!doctype html>
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <style>
              body { margin: 0 16px; font: 16px sans-serif; }
              label { display: block; padding-top: 55vh; }
              input { display: block; background: #1bbc6d; margin-top: 8px; border: 0;
                      width: 90%; height: 36px; font-size: 16px; }
            </style>
            <label>Note<input type="text"></label>
        """.trimIndent()
    }
}
