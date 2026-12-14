package dev.sk2andy.materialbrowser.browser.gecko

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.HttpsOnlyMode
import dev.sk2andy.materialbrowser.browser.InlineMediaPlayerMode
import dev.sk2andy.materialbrowser.browser.InlineMediaPlayerSeekSettings
import dev.sk2andy.materialbrowser.browser.StartupAddressFocusMode
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Activity + GeckoView automatic-mode journey with a trusted site tap. */
@RunWith(AndroidJUnit4::class)
class GeckoAutomaticInlinePlayerE2eInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    fun setUp() {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        GestureOnboardingStore(context).markCompleted()
        // Match GeckoPictureInPictureInstrumentedTest: release-note chrome must not cover
        // the first real Gecko frame or steal the trusted fixture tap.
        assertTrue(ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong()))
        BrowserSessionStore(context).apply {
            // The local page can report its first tap target while startup chrome still covers it.
            saveStartupAnimationEnabled(false)
            saveStartupAddressFocusMode(StartupAddressFocusMode.Never)
            saveHttpsOnlyMode(HttpsOnlyMode.Off)
            saveInlineMediaPlayerMode(InlineMediaPlayerMode.Automatic)
        }
    }

    @After
    fun tearDown() {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun automaticPlayerWaitsForLoadedDataBeforeOpeningCandyControls() {
        FixtureServer().use { server ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var host: View
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    assertTrue("Persisted Automatic setting was not loaded", controller.inlineMediaPlayerMode == InlineMediaPlayerMode.Automatic)
                    assertTrue(controller.openUrl(server.url))
                }
                await("paused thumbnail telemetry") {
                    server.samples.any { it.getString("phase") == "thumbnail" }
                }
                await("decoded paused thumbnail remains without Candy controls") {
                    server.samples.any { it.getString("phase") == "paused-ready-stable" }
                }
                scenario.onActivity { activity ->
                    host = requireNotNull(activity.browserControllerForTesting().selectedGeckoViewForTesting())
                    assertNotNull((host as ViewGroup).singleChild().findDescendant(SurfaceView::class.java))
                    val pausedReady = server.samples.last { it.getString("phase") == "paused-ready-stable" }
                    assertTrue("Fixture did not preload a paused decoded video: $pausedReady", pausedReady.getInt("readyState") >= 2)
                    assertTrue("Fixture video has no intrinsic size: $pausedReady", pausedReady.getInt("videoWidth") > 0 && pausedReady.getInt("videoHeight") > 0)
                    assertTrue("Fixture video unexpectedly played before the trusted tap: $pausedReady", pausedReady.getBoolean("paused"))
                    assertFalse("Automatic opened Candy controls for a paused decoded thumbnail: ${server.samples}", pausedReady.getBoolean("controls"))
                }

                // Trusted site play: no JavaScript dispatch or controller test hook.
                val point = IntArray(2)
                val thumbnail = server.samples.first { it.getString("phase") == "paused-ready-stable" }
                scenario.onActivity {
                    host.getLocationOnScreen(point)
                    val button = thumbnail.getJSONArray("button")
                    val scale = host.width / thumbnail.getDouble("viewportWidth")
                    point[0] += ((button.getDouble(0) + button.getDouble(2) / 2) * scale).toInt()
                    point[1] += ((button.getDouble(1) + button.getDouble(3) / 2) * scale).toInt()
                }
                assertTrue(UiDevice.getInstance(instrumentation).click(point[0], point[1]))
                await("trusted site play; samples=${server.samples}; requests=${server.requests}") {
                    server.samples.any { it.getString("phase") == "play-resolved" && !it.getBoolean("paused") }
                }
                await("loaded data and automatic Candy controls") {
                    server.samples.any { it.getString("phase") == "automatic-open" &&
                        it.getInt("readyState") >= 2 &&
                        it.getInt("videoWidth") > 0 &&
                        it.getInt("videoHeight") > 0 &&
                        it.getBoolean("controls") }
                }
            }
        }
    }

    @Test
    fun nativeCaptionPickerSwitchesCuesAndRestoresSiteModeOnRelease() {
        FixtureServer(seekJourney = true, captionsJourney = true).use { server ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var host: View
                scenario.onActivity { activity ->
                    assertTrue(activity.browserControllerForTesting().openUrl(server.url))
                }
                await("decoded caption fixture") {
                    server.samples.any { it.getString("phase") == "paused-ready-stable" }
                }
                scenario.onActivity { activity ->
                    host = requireNotNull(activity.browserControllerForTesting().selectedGeckoViewForTesting())
                }
                clickSitePlayer(scenario, server.samples.last())
                await("paused Candy Player and original English cue") {
                    server.samples.last().optString("captionCues") == "Original English|" &&
                        server.samples.last().optString("phase") == "seek-sample"
                }
                val device = UiDevice.getInstance(instrumentation)
                fun selectCaption(label: String) {
                    val captionLabel = context.getString(R.string.action_candy_player_captions)
                    val control = device.findObject(By.descContains(captionLabel))
                    if (control != null) {
                        control.click()
                    } else {
                        // With the centered Candy Player pill, the CC selector in this fixture
                        // sits immediately to the right of the play/time group.
                        val sample = server.samples.last()
                        val bounds = sample.getJSONArray("video")
                        val point = fixturePoint(
                            scenario, host, sample, "video",
                            0.5 + 32.0 / bounds.getDouble(2),
                            1.0 - 36.0 / bounds.getDouble(3),
                        )
                        tapPoint(point)
                    }
                    val option = device.wait(Until.findObject(By.text(label)), 7_000)
                    assertNotNull("Native captions picker did not expose $label: ${server.samples.takeLast(3)}", option)
                    requireNotNull(option).click()
                    val confirm = device.wait(Until.findObject(By.text(context.getString(R.string.web_prompt_ok))), 3_000)
                    assertNotNull("Candy's native choice dialog did not offer confirmation", confirm)
                    requireNotNull(confirm).click()
                }
                selectCaption("German fixture")
                await("German cue active at the same playback time", { server.samples.takeLast(3).toString() }) {
                    val sample = server.samples.last()
                    sample.optString("captionModes") == "disabled|showing" &&
                        sample.optString("captionCues") == "|German replacement" &&
                        sample.getBoolean("paused") && kotlin.math.abs(sample.getDouble("currentTime") - 6) < 0.3
                }
                selectCaption(context.getString(R.string.privacy_policy_off))
                await("both captions turned off") {
                    server.samples.last().optString("captionModes") == "disabled|disabled"
                }
                scenario.onActivity {
                    it.browserControllerForTesting().updateInlineMediaPlayerMode(InlineMediaPlayerMode.Disabled)
                }
                await("site's original track and cue restored after release") {
                    val sample = server.samples.last()
                    sample.optString("captionModes") == "showing|disabled" &&
                        sample.optString("captionCues") == "Original English|" && !sample.getBoolean("controls")
                }
            }
        }
    }

    @Test
    fun disabledPlayerPreservesNativePlaybackFullscreenAndPersistedChoice() {
        verifyDisabledPlayerJourney(startAutomatic = false)
    }

    @Test
    fun activeCandyPlayerCanBeDisabledWithoutPausingNativeVideo() {
        verifyDisabledPlayerJourney(startAutomatic = true)
    }

    private fun verifyDisabledPlayerJourney(startAutomatic: Boolean) {
        val initialMode = if (startAutomatic) InlineMediaPlayerMode.Automatic else InlineMediaPlayerMode.Disabled
        BrowserSessionStore(context).saveInlineMediaPlayerMode(initialMode)
        FixtureServer(nativeControls = true).use { server ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    assertTrue(controller.inlineMediaPlayerMode == initialMode)
                    assertTrue(controller.openUrl(server.url))
                }
                await("native video metadata and controls", diagnostics = {
                    "requests=${server.requests.takeLast(10).map { it.substringBefore('?') }}; samples=${server.samples.takeLast(5)}"
                }) {
                    server.samples.any { it.getInt("readyState") >= 1 &&
                        it.getBoolean("nativeControls") }
                }
                clickSitePlayer(scenario, server.samples.last())
                if (startAutomatic) {
                    await("automatic Candy controls before disable") {
                        server.samples.any { it.getString("phase") == "automatic-open" }
                    }
                    pauseForEvidence()
                    scenario.onActivity { activity ->
                        val controller = activity.browserControllerForTesting()
                        controller.updateInlineMediaPlayerMode(InlineMediaPlayerMode.Disabled)
                        assertFalse("Disabled controller still accepts Candy opens", controller.canOpenInlineMediaPlayer)
                    }
                }
                await("native playback continues without Candy controls") {
                    server.samples.any { it.getString("phase") == "playback-tick" &&
                        it.getDouble("currentTime") > 0.5 && !it.getBoolean("paused") &&
                        !it.getBoolean("controls") && it.getBoolean("nativeControls") }
                }
                val playing = server.samples.last { it.getString("phase") == "playback-tick" }
                assertTrue("Native controls removed: $playing", playing.getBoolean("nativeControls"))
                assertFalse("Candy overlay survived Off: $playing", playing.getBoolean("controls"))
                assertFalse("Candy launcher survived Off: $playing", playing.has("action"))
                pauseForEvidence()
                clickSitePlayer(scenario, playing)
                await("trusted website fullscreen") {
                    server.samples.any { it.getString("phase") == "site-fullscreen" }
                }
                val fullscreen = server.samples.last { it.getString("phase") == "site-fullscreen" }
                assertTrue(fullscreen.getBoolean("fullscreen"))
                assertTrue(fullscreen.getBoolean("nativeControls"))
                assertFalse(fullscreen.getBoolean("controls"))
                if (!startAutomatic) {
                    val device = UiDevice.getInstance(instrumentation)
                    device.wait(Until.findObject(By.text("Got it")), 2_000)?.click()
                    lateinit var host: View
                    scenario.onActivity { activity ->
                        host = requireNotNull(activity.browserControllerForTesting().selectedGeckoViewForTesting())
                    }
                    val brightness = windowBrightness(scenario)
                    val audio = requireNotNull(context.getSystemService(AudioManager::class.java))
                    val volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                    try {
                        swipeFullscreen(scenario, host, server, 0.18, down = true)
                        swipeFullscreen(scenario, host, server, 0.82, down = true)
                        assertEquals(brightness, windowBrightness(scenario), 0.01f)
                        assertEquals(volume, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
                    } finally {
                        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != volume) {
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
                        }
                    }
                }
                pauseForEvidence()
                scenario.onActivity { activity ->
                    assertTrue(activity.browserControllerForTesting().exitSelectedWebContentFullscreen())
                }
                await("website returns inline") { !server.samples.last().getBoolean("fullscreen") }
                pauseForEvidence()
                scenario.recreate()
                scenario.onActivity { activity ->
                    assertTrue("Off lost after Activity recreation", activity.browserControllerForTesting().inlineMediaPlayerMode == InlineMediaPlayerMode.Disabled)
                }
            }
        }
    }

    private fun pauseForEvidence() {
        val pauseMillis = InstrumentationRegistry.getArguments()
            .getString("evidencePauseMillis")?.toLongOrNull()?.coerceIn(0L, 5_000L) ?: 0L
        if (pauseMillis > 0) SystemClock.sleep(pauseMillis)
    }

    private fun clickSitePlayer(scenario: ActivityScenario<MainActivity>, sample: JSONObject) {
        val point = IntArray(2)
        scenario.onActivity { activity ->
            val host = requireNotNull(activity.browserControllerForTesting().selectedGeckoViewForTesting())
            host.getLocationOnScreen(point)
            val button = sample.getJSONArray("button")
            val scale = host.width / sample.getDouble("viewportWidth")
            point[0] += ((button.getDouble(0) + button.getDouble(2) / 2) * scale).toInt()
            point[1] += ((button.getDouble(1) + button.getDouble(3) / 2) * scale).toInt()
        }
        assertTrue(UiDevice.getInstance(instrumentation).click(point[0], point[1]))
    }

    @Test
    fun fullscreenSideSwipesAdjustBrightnessAndVolumeWithoutSeekingOrExiting() {
        val audio = requireNotNull(context.getSystemService(AudioManager::class.java))
        val initialVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        FixtureServer(seekJourney = true).use { server ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var host: View
                var initialBrightness = 0f
                scenario.onActivity { activity ->
                    initialBrightness = activity.window.attributes.screenBrightness
                    assertTrue(activity.browserControllerForTesting().openUrl(server.url))
                }
                await("decoded thumbnail") {
                    server.samples.any { it.getString("phase") == "paused-ready-stable" }
                }
                scenario.onActivity { activity ->
                    host = requireNotNull(activity.browserControllerForTesting().selectedGeckoViewForTesting())
                }
                clickSitePlayer(scenario, server.samples.last())
                await("paused Candy Player", { server.samples.takeLast(3).toString() }) {
                    val sample = server.samples.last()
                    sample.optString("phase") == "seek-sample" && sample.getBoolean("paused") &&
                        kotlin.math.abs(sample.getDouble("currentTime") - 6.0) < 0.3
                }
                val initialFit = server.samples.last().getString("fit")
                swipeToFullscreen(scenario, host, server)
                await("fullscreen Candy controls and fitted video") {
                    with(server.samples.last()) {
                        getBoolean("controls") && getBoolean("fullscreen") && getString("fit") == "contain"
                    }
                }
                // DOM fullscreen is visible before Android has enabled the gesture modifier
                // and regained focus from the immersive-mode confirmation.
                await("focused Android fullscreen gesture host") {
                    var ready = false
                    scenario.onActivity { activity ->
                        val controller = activity.browserControllerForTesting()
                        ready = controller.isSelectedWebContentFullscreen &&
                            controller.isInlineMediaPlayerPresented &&
                            !activity.isInPictureInPictureMode && activity.hasWindowFocus() &&
                            host.isAttachedToWindow && host === controller.selectedGeckoViewForTesting()
                    }
                    ready
                }
                instrumentation.waitForIdleSync()
                fun drag(x: Double, down: Boolean) = swipeFullscreen(scenario, host, server, x, down)
                fun brightness(): Float = windowBrightness(scenario)
                drag(0.18, down = true)
                await("brightness override after one left drag", { brightness().toString() }) {
                    brightness() in 0f..1f
                }
                val dimmed = brightness()
                drag(0.18, down = false)
                await("brightness rises after one left drag", { "$dimmed -> ${brightness()}" }) {
                    brightness() > dimmed
                }
                val brighter = brightness()
                assertEquals(initialVolume, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
                try {
                    val lower = initialVolume > audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 2
                    drag(0.82, down = lower)
                    val volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                    assertTrue(
                        "Expected volume change: $initialVolume -> $volume",
                        if (lower) volume < initialVolume else volume > initialVolume,
                    )
                    assertEquals(brighter, brightness(), 0.01f)
                } finally {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, initialVolume, 0)
                }
                val sample = server.samples.last()
                assertTrue(sample.getBoolean("fullscreen"))
                assertTrue(sample.getBoolean("paused"))
                assertEquals(6.0, sample.getDouble("currentTime"), 0.3)
                val box = sample.getJSONArray("video")
                val zoom = fixturePoint(
                    scenario, host, sample, "video",
                    1.0 - 32.0 / box.getDouble(2),
                    32.0 / box.getDouble(3),
                )
                for (target in listOf("cover", "contain", "cover")) {
                    tapPoint(zoom)
                    await("video scaling: $target", { server.samples.last().toString() }) {
                        server.samples.last().getString("fit") == target
                    }
                    val scaled = server.samples.last()
                    assertEquals(box.toString(), scaled.getJSONArray("video").toString())
                    for (i in 0..3) {
                        assertEquals(box.getDouble(i), scaled.getJSONArray("overlay").getDouble(i), 1.0)
                    }
                    assertTrue(scaled.getBoolean("paused"))
                    assertEquals(6.0, scaled.getDouble("currentTime"), 0.3)
                    pauseForEvidence()
                }
                drag(0.5, down = true)
                await("dismissed fullscreen and restored original window brightness") {
                    !server.samples.last().getBoolean("fullscreen") &&
                        server.samples.last().getString("fit") == initialFit && brightness() == initialBrightness
                }
            }
        }
    }

    @Test
    fun trustedDoubleTapsSeekInlineAndFullscreenWithClampedBounds() {
        FixtureServer(seekJourney = true).use { server ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var host: View
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    assertTrue(controller.openUrl(server.url))
                }
                await("decoded thumbnail") {
                    server.samples.any { it.getString("phase") == "paused-ready-stable" }
                }
                scenario.onActivity { activity ->
                    host = requireNotNull(activity.browserControllerForTesting().selectedGeckoViewForTesting())
                }
                val sitePlay = fixturePoint(scenario, host, server.samples.last(), "button", 0.5, 0.5)
                assertTrue(UiDevice.getInstance(instrumentation).click(sitePlay[0], sitePlay[1]))
                await("paused Candy Player at six seconds; ${server.samples}") {
                    server.samples.any { it.getString("phase") == "seek-ready" }
                }
                SystemClock.sleep(500)
                pauseForEvidence()
                fun doubleTap(fractionX: Double) {
                    val sample = server.samples.last()
                    val point = fixturePoint(scenario, host, sample, "video", fractionX, 0.3)
                    tapPoint(point)
                    SystemClock.sleep(60)
                    tapPoint(point)
                }
                fun awaitTime(expected: Double) = await("video time $expected", { server.samples.last().toString() }) {
                    server.samples.last().getDouble("currentTime").let { kotlin.math.abs(it - expected) < 0.3 }
                }
                var initialLongPressNonce = 0
                scenario.onActivity { activity ->
                    initialLongPressNonce = activity.browserControllerForTesting().contentActions.longPressActionHapticNonce
                }
                fun assertNoContentMenu() {
                    val sample = server.samples.last()
                    assertEquals("Website gesture handler saw Candy input", "", sample.getString("leaked"))
                    assertEquals("Double tap unexpectedly reloaded the page", 1, server.requests.count { it == "/" })
                    scenario.onActivity { activity ->
                        val actions = activity.browserControllerForTesting().contentActions
                        assertFalse("Double tap to seek opened the browser context menu", actions.isVisible)
                        assertEquals(
                            "Double tap to seek was dispatched as a browser long press",
                            initialLongPressNonce,
                            actions.longPressActionHapticNonce,
                        )
                    }
                }
                doubleTap(0.18)
                awaitTime(0.0)
                pauseForEvidence()
                SystemClock.sleep(1_100)
                assertNoContentMenu()
                doubleTap(0.82)
                awaitTime(10.0)
                pauseForEvidence()
                SystemClock.sleep(1_100)
                assertNoContentMenu()
                tapPoint(fixturePoint(scenario, host, server.samples.last(), "header", 0.5, 0.75))
                await("website click outside Candy Player") { server.samples.last().getInt("headerClicks") == 1 }
                swipeToFullscreen(scenario, host, server)
                SystemClock.sleep(700)
                doubleTap(0.18)
                awaitTime(0.0)
                pauseForEvidence()
                SystemClock.sleep(1_100)
                assertNoContentMenu()
                doubleTap(0.82)
                awaitTime(10.0)
                pauseForEvidence()
                SystemClock.sleep(1_100)
                assertNoContentMenu()
                assertTrue("Double tap unexpectedly resumed playback", server.samples.last().getBoolean("paused"))
                assertTrue("Candy controls disappeared", server.samples.last().getBoolean("controls"))
                doubleTap(0.82)
                awaitTime(12.0)
                pauseForEvidence()
                SystemClock.sleep(1_100)
                assertNoContentMenu()
                assertTrue("Seeking to the end unexpectedly resumed playback", server.samples.last().getBoolean("paused"))
            }
        }
    }

    @Test
    fun configuredDoubleTapsApplyIndependentDurationsToActiveInlineAndFullscreenPlayer() {
        FixtureServer(seekJourney = true, seekStartSeconds = 20, video = LONG_VIDEO).use { server ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var host: View
                scenario.onActivity { activity ->
                    assertTrue(activity.browserControllerForTesting().openUrl(server.url))
                }
                await("decoded long thumbnail") {
                    server.samples.any { it.getString("phase") == "paused-ready-stable" }
                }
                scenario.onActivity { activity ->
                    host = requireNotNull(activity.browserControllerForTesting().selectedGeckoViewForTesting())
                }
                val sitePlay = fixturePoint(scenario, host, server.samples.last(), "button", 0.5, 0.5)
                val device = UiDevice.getInstance(instrumentation)
                assertTrue(device.click(sitePlay[0], sitePlay[1]))
                await("paused Candy Player at twenty seconds") {
                    server.samples.any { it.getString("phase") == "seek-ready" }
                }
                assertTrue(server.samples.last().getDouble("duration") == 45.0)
                val seekable = server.samples.last().getJSONArray("seekable")
                assertTrue(seekable.length() > 0 && seekable.getJSONArray(0).getDouble(1) == 45.0)
                val controlsIdentity = server.samples.last().getInt("controlsIdentity")
                assertTrue(controlsIdentity > 0)
                fun updateSettings(backward: Int, forward: Int) {
                    scenario.onActivity { activity ->
                        val settings = InlineMediaPlayerSeekSettings(backward, forward)
                        val controller = activity.browserControllerForTesting()
                        controller.updateInlineMediaPlayerSeekSettings(settings)
                        assertTrue(controller.inlineMediaPlayerSeekSettings == settings)
                    }
                    // Wait for the asynchronous native policy publication before trusted input.
                    SystemClock.sleep(700)
                    assertTrue(server.samples.last().getBoolean("controls"))
                    assertTrue(server.samples.last().getInt("controlsIdentity") == controlsIdentity)
                }
                fun doubleTap(fractionX: Double, expected: Double) {
                    val point = fixturePoint(scenario, host, server.samples.last(), "video", fractionX, 0.3)
                    tapPoint(point)
                    SystemClock.sleep(60)
                    tapPoint(point)
                    await("configured seek to $expected") {
                        kotlin.math.abs(server.samples.last().getDouble("currentTime") - expected) < 0.3
                    }
                    assertTrue(server.samples.last().getBoolean("paused"))
                    assertTrue(server.samples.last().getInt("controlsIdentity") == controlsIdentity)
                    pauseForEvidence()
                    SystemClock.sleep(1_100)
                }
                updateSettings(5, 15)
                pauseForEvidence()
                doubleTap(0.18, 15.0)
                doubleTap(0.82, 30.0)
                updateSettings(15, 5)
                doubleTap(0.18, 15.0)
                doubleTap(0.82, 20.0)
                swipeToFullscreen(scenario, host, server)
                SystemClock.sleep(700)
                doubleTap(0.18, 5.0)
                doubleTap(0.82, 10.0)
            }
        }
    }

    @Test
    fun manualCandyPlayerOpensInExternalPreviewWithoutCreatingATab() {
        BrowserSessionStore(context).saveInlineMediaPlayerMode(InlineMediaPlayerMode.ButtonInlineAndFullscreen)
        FixtureServer(nativeControls = true).use { server ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                var tabCount = 0
                lateinit var host: View
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    tabCount = controller.tabs.size
                    assertTrue(controller.openExternalLinkPreview(server.url))
                }
                await("preview video ready") {
                    server.samples.any { it.getString("phase") == "paused-ready-stable" }
                }
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    host = requireNotNull(controller.externalLinkPreviewEngineViewForTesting())
                }
                tapPoint(fixturePoint(scenario, host, server.samples.last(), "button", 0.5, 0.5))
                await("Candy launcher on playing preview video") {
                    server.samples.lastOrNull()?.let { it.has("action") && !it.getBoolean("paused") } == true
                }
                tapPoint(fixturePoint(scenario, host, server.samples.last(), "action", 0.5, 0.5))
                await("Candy controls replace native controls in the preview", { server.samples.lastOrNull().toString() }) {
                    server.samples.lastOrNull()?.let {
                        it.getBoolean("controls") && !it.getBoolean("nativeControls") &&
                            !it.getBoolean("paused") && it.getDouble("currentTime") > 0
                    } == true
                }
                swipeToFullscreen(scenario, host, server)
                scenario.onActivity { activity ->
                    assertTrue(activity.browserControllerForTesting().externalLinkPreviewState?.isFullscreen == true)
                }
                assertTrue(UiDevice.getInstance(instrumentation).pressBack())
                await("Back returns to inline Candy controls") {
                    val sample = server.samples.last()
                    !sample.getBoolean("fullscreen") && sample.getBoolean("controls")
                }
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    assertFalse(requireNotNull(controller.externalLinkPreviewState).isFullscreen)
                    assertSame(host, controller.externalLinkPreviewEngineViewForTesting())
                    assertEquals(tabCount, controller.tabs.size)
                }
            }
        }
    }

    @Test
    fun manualCandyPlayerInDirectSameOriginFrameStaysLocalAndReleasesWhenClipped() {
        BrowserSessionStore(context).saveInlineMediaPlayerMode(InlineMediaPlayerMode.ButtonInlineAndFullscreen)
        FixtureServer(embeddedJourney = true).use { server ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var host: View
                scenario.onActivity { activity ->
                    val controller = activity.browserControllerForTesting()
                    assertTrue(controller.openUrl(server.url))
                }
                await("launcher on the embedded video", { "requests=${server.requests.takeLast(8)}" }) {
                    server.samples.lastOrNull()?.optBoolean("launcher") == true
                }
                scenario.onActivity { activity ->
                    host = requireNotNull(activity.browserControllerForTesting().selectedGeckoViewForTesting())
                }
                tapPoint(fixturePoint(scenario, host, server.samples.last(), "action", 0.5, 0.5))
                await("trusted tap opens the real child overlay and playback", {
                    server.samples.lastOrNull().toString()
                }) {
                    server.samples.lastOrNull()?.let { sample ->
                        sample.optBoolean("overlay") && !sample.optBoolean("nativeControls") &&
                            !sample.optBoolean("paused") && sample.optDouble("time", 0.0) > 0
                    } == true
                }
                scenario.onActivity { activity ->
                    assertFalse(activity.browserControllerForTesting().canOpenInlineMediaPlayer)
                }
                tapPoint(fixturePoint(scenario, host, server.samples.last(), "clipButton", 0.5, 0.5))
                await("clipping releases local overlay and restores native controls", {
                    "samples=${server.samples.takeLast(4)}; requests=${server.requests.takeLast(4)}"
                }) {
                    server.samples.lastOrNull()?.let { sample ->
                        sample.optBoolean("clipped") && sample.optBoolean("nativeControls") &&
                            !sample.optBoolean("launcher") && !sample.optBoolean("overlay")
                    } == true
                }
            }
        }
    }

    private fun windowBrightness(scenario: ActivityScenario<MainActivity>): Float {
        var value = 0f
        scenario.onActivity { value = it.window.attributes.screenBrightness }
        return value
    }

    private fun swipeFullscreen(
        scenario: ActivityScenario<MainActivity>,
        host: View,
        server: FixtureServer,
        x: Double,
        down: Boolean,
    ) {
        val sample = server.samples.last()
        val high = fixturePoint(scenario, host, sample, "video", x, 0.18)
        val low = fixturePoint(scenario, host, sample, "video", x, 0.63)
        val start = if (down) high else low
        val end = if (down) low else high
        val device = UiDevice.getInstance(instrumentation)
        assertTrue(device.swipe(start[0], start[1], end[0], end[1], 28))
    }

    private fun swipeToFullscreen(scenario: ActivityScenario<MainActivity>, host: View, server: FixtureServer) {
        val sample = server.samples.last()
        val start = fixturePoint(scenario, host, sample, "video", 0.18, 0.52)
        val end = fixturePoint(scenario, host, sample, "video", 0.18, 0.05)
        val device = UiDevice.getInstance(instrumentation)
        assertTrue(device.swipe(start[0], start[1], end[0], end[1], 20))
        await("Candy fullscreen") { server.samples.last().getBoolean("fullscreen") }
        device.wait(Until.findObject(By.text("Got it")), 2_000)?.click()
    }

    private fun fixturePoint(
        scenario: ActivityScenario<MainActivity>,
        host: View,
        sample: JSONObject,
        element: String,
        fractionX: Double,
        fractionY: Double,
    ): IntArray = IntArray(2).also { point ->
        scenario.onActivity {
            host.getLocationOnScreen(point)
            val bounds = sample.getJSONArray(element)
            val scale = host.width / sample.getDouble("viewportWidth")
            point[0] += ((bounds.getDouble(0) + bounds.getDouble(2) * fractionX) * scale).toInt()
            point[1] += ((bounds.getDouble(1) + bounds.getDouble(3) * fractionY) * scale).toInt()
        }
    }

    private fun tapPoint(point: IntArray) {
        val downTime = SystemClock.uptimeMillis()
        val pointer = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_FINGER
        }
        val coordinates = MotionEvent.PointerCoords().apply {
            x = point[0].toFloat()
            y = point[1].toFloat()
            pressure = 1f
            size = 1f
        }
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), action, 1,
                arrayOf(pointer), arrayOf(coordinates), 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            try {
                assertTrue(instrumentation.uiAutomation.injectInputEvent(event, false))
            } finally {
                event.recycle()
            }
            if (action == MotionEvent.ACTION_DOWN) SystemClock.sleep(35)
        }
    }

    private fun await(
        description: String,
        diagnostics: () -> String = { "" },
        condition: () -> Boolean,
    ) {
        val deadline = SystemClock.uptimeMillis() + 30_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(50)
        }
        assertTrue("Timed out: $description; ${diagnostics()}", condition())
    }

    private fun ViewGroup.singleChild(): View = checkNotNull(takeIf { childCount == 1 }?.getChildAt(0))
    private fun <T : View> View.findDescendant(type: Class<T>): T? {
        if (type.isInstance(this)) return type.cast(this)
        if (this !is ViewGroup) return null
        repeat(childCount) { getChildAt(it).findDescendant(type)?.let { child -> return child } }
        return null
    }

    private class FixtureServer(
        nativeControls: Boolean = false,
        seekJourney: Boolean = false,
        seekStartSeconds: Int = 6,
        private val video: ByteArray = VIDEO,
        captionsJourney: Boolean = false,
        private val embeddedJourney: Boolean = false,
    ) : Closeable {
        private val socket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${socket.localPort}/"
        private val recorded = mutableListOf<JSONObject>()
        private val requested = mutableListOf<String>()
        val samples: List<JSONObject> get() = synchronized(recorded) { recorded.toList() }
        val requests: List<String> get() = synchronized(requested) { requested.toList() }
        private val clients = Executors.newFixedThreadPool(4)
        private val thread = Thread(::serve).apply { isDaemon = true; start() }
        private val html = HTML.replace(
            "watch();send('thumbnail');requestAnimationFrame(()=>requestAnimationFrame(()=>setTimeout(()=>send('thumbnail-stable'),400)));b.onpointerdown=()=>send('site-pointerdown');b.onclick=()=>{send('site-click');v.src='/video.webm';v.load();v.play().then(()=>send('play-resolved')).catch(e=>{playError=String(e);send('play-error')})};v.addEventListener('loadeddata',()=>send('loadeddata'));",
            "watch();v.src='/video.webm';v.load();send('thumbnail');v.addEventListener('loadeddata',()=>{send('paused-ready');requestAnimationFrame(()=>requestAnimationFrame(()=>setTimeout(()=>send('paused-ready-stable'),400)))},{once:true});b.onpointerdown=()=>send('site-pointerdown');b.onclick=()=>{send('site-click');v.play().then(()=>send('play-resolved')).catch(e=>{playError=String(e);send('play-error')})};",
        ).let { page ->
            if (!seekJourney) page else page.replace(
                "video:r(v),",
                "video:r(v),fit:getComputedStyle(v).objectFit," +
                    "overlay:Array.from(document.querySelectorAll('[data-candy-inline-video-controls]'),r)[0],",
            ).replace(
                "if(c&&!opened){opened=true;send('automatic-open')}",
                "if(c&&!opened){opened=true;send('automatic-open');setTimeout(()=>{v.pause();v.currentTime=$seekStartSeconds;send('seek-ready');setInterval(()=>send('seek-sample'),100)},1000)}",
            )
        }
        private val gestureHtml = if (!seekJourney || seekStartSeconds != 6) html else html.replace(
            "let opened=false;",
            """
                let headerClicks = 0, leaked = "";
                const touches = [];
                for (const type of ["pointerdown", "pointerup", "pointercancel"]) {
                    document.addEventListener(type, event => {
                        touches.push([type, event.timeStamp, event.clientX, event.clientY,
                            event.target.matches("[data-candy-inline-video-controls]")]);
                    }, true);
                }
                document.addEventListener("click", event => { if (event.target === h) headerClicks++; });
                for (const type of [
                    "pointerdown", "pointerup", "touchstart", "touchend", "mousedown", "mouseup", "click", "dblclick", "contextmenu",
                ]) {
                    document.addEventListener(type, event => {
                        if (event.target.matches("[data-candy-inline-video-controls]")) leaked += type + " ";
                    });
                }
                let opened=false;
            """.trimIndent(),
        ).replace("phase,at:Date.now(),", "phase,at:Date.now(),headerClicks,leaked,touches,")
        private val identityHtml = if (seekStartSeconds == 6) gestureHtml else html.replace(
            "let opened=false;",
            "let opened=false;const controlIds=new WeakMap();let nextControlId=0;const controlId=()=>{const c=document.querySelector('[data-candy-inline-video-controls]');if(!c)return 0;if(!controlIds.has(c))controlIds.set(c,++nextControlId);return controlIds.get(c)};",
        ).replace("phase,at:Date.now(),", "phase,at:Date.now(),duration:v.duration,seekable:Array.from({length:v.seekable.length},(_,i)=>[v.seekable.start(i),v.seekable.end(i)]),controlsIdentity:controlId(),")
        private val servedHtml = (if (nativeControls) {
            identityHtml.replace("<video playsinline muted>", "<video playsinline muted controls loop>")
                .replace(
                    "controls:!!document.querySelector",
                    "nativeControls:v.controls," +
                        "action:Array.from(document.querySelectorAll('[data-candy-inline-video-action]'),r)[0]," +
                        "controls:!!document.querySelector",
                )
                .replace("b.onclick=()=>{send('site-click');v.play()", "b.onclick=()=>{if(!v.paused){v.requestFullscreen().then(()=>send('site-fullscreen'));return}send('site-click');v.play()")
                .replace("v.addEventListener('error'", "const status=document.createElement('p');status.style='color:white;font:18px sans-serif;padding:16px';document.body.append(status);setInterval(()=>{status.textContent='Website player: '+v.currentTime.toFixed(1)+'s';send('playback-tick')},200);v.addEventListener('error'")
        } else {
            identityHtml
        }).let { page ->
            if (!captionsJourney) page else page
                .replace(
                    "<video playsinline muted></video>",
                    "<video playsinline muted>" +
                        "<track kind='subtitles' src='/en.vtt' srclang='en' label='English fixture' default>" +
                        "<track kind='captions' src='/de.vtt' srclang='de' label='German fixture'></video>",
                )
                .replace(
                    "phase,at:Date.now(),",
                    "phase,at:Date.now(),captionModes:Array.from(v.textTracks,t=>t.mode).join('|')," +
                        "captionCues:Array.from(v.textTracks,t=>Array.from(t.activeCues||[]," +
                        "c=>c.text).join('')).join('|'),",
                )
        }

        private fun serve() {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: return
                clients.execute {
                    client.use { connection ->
                        connection.soTimeout = 2_000
                        val reader = connection.getInputStream().bufferedReader()
                        val request = reader.readLine().orEmpty().split(' ').getOrNull(1).orEmpty()
                        synchronized(requested) { requested += request }
                        while (!reader.readLine().isNullOrEmpty()) {
                            // Drain request headers before responding; Gecko keeps fetches alive.
                        }
                        if (request.startsWith("/geometry?")) {
                            val sample = JSONObject(URLDecoder.decode(request.substringAfter('?'), "UTF-8"))
                            sample.put("nativeReceivedAtEpochMillis", System.currentTimeMillis())
                            synchronized(recorded) { recorded += sample }
                        }
                        val body = when {
                            request.startsWith("/geometry?") -> ByteArray(0)
                            request == "/video.webm" -> video
                            embeddedJourney && request == "/" -> EMBEDDED_PLAYER_PARENT.toByteArray()
                            embeddedJourney && request == "/player-frame" -> EMBEDDED_PLAYER_CHILD.toByteArray()
                            request == "/en.vtt" -> "WEBVTT\n\n00:00.000 --> 00:11.000\nOriginal English\n".toByteArray()
                            request == "/de.vtt" -> "WEBVTT\n\n00:00.000 --> 00:11.000\nGerman replacement\n".toByteArray()
                            else -> servedHtml.toByteArray()
                        }
                        val type = when {
                            request == "/video.webm" -> "video/webm"
                            request.endsWith(".vtt") -> "text/vtt"
                            else -> "text/html"
                        }
                        connection.getOutputStream().use { output ->
                            output.write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            output.write(body)
                        }
                    }
                }
            }
        }
        override fun close() { socket.close(); thread.join(1_000); clients.shutdownNow(); clients.awaitTermination(2, TimeUnit.SECONDS) }
    }

    private companion object {
        val EMBEDDED_PLAYER_PARENT = """
            <!doctype html>
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <style>
              body { margin: 0; padding: 48px 0 0; }
              #wrapper { margin: 12px; transform: translateX(4px); }
              #wrapper.clipped { height: 40px; overflow: hidden; }
              iframe { display: block; width: 100%; height: 228px; border: 0; }
            </style>
            <button type="button" id="clip">Clip video frame</button>
            <div id="wrapper"><iframe src="/player-frame"></iframe></div>
            <script>
              const frame = document.querySelector("iframe"), wrapper = document.querySelector("#wrapper");
              const clip = document.querySelector("#clip");
              clip.onclick = () => { wrapper.classList.add("clipped"); probe(); };
              const bounds = (el, offset = null) => {
                const r = el.getBoundingClientRect();
                return [r.left + (offset?.left || 0), r.top + (offset?.top || 0), r.width, r.height];
              };
              let latest = "";
              const probe = () => {
                const doc = frame.contentDocument, v = doc?.querySelector("video");
                if (!v) return;
                const a = doc.querySelector("[data-candy-inline-video-action]");
                const json = JSON.stringify({
                  launcher: !!a, overlay: !!doc.querySelector("[data-candy-inline-video-controls]"),
                  nativeControls: v.controls, paused: v.paused, time: v.currentTime > 0 ? 1 : 0,
                  viewportWidth: innerWidth, clipButton: bounds(clip), clipped: wrapper.classList.contains("clipped"),
                  action: a ? bounds(a, frame.getBoundingClientRect()) : null,
                });
                if (latest !== json) {
                  latest = json;
                  fetch("/geometry?" + encodeURIComponent(json)).catch(() => {});
                }
              };
              setInterval(probe, 150);
            </script>
        """.trimIndent()
        val EMBEDDED_PLAYER_CHILD = """
            <!doctype html>
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <style>body { margin: 0; } video { display: block; width: 100%; height: 205px; }</style>
            <video muted controls playsinline loop src="/video.webm"></video>
        """.trimIndent()

        // Genuine 45-second VP8 media for independently configured 5/15-second seeks.
        val LONG_VIDEO = android.util.Base64.decode("GkXfo59ChoEBQveBAULygQRC84EIQoKEd2VibUKHgQJChYECGFOAZwEAAAAAAAt6EU2bdLpNu4tTq4QVSalmU6yBoU27i1OrhBZUrmtTrIHWTbuMU6uEElTDZ1OsggEyTbuMU6uEHFO7a1Osggtk7AEAAAAAAABZAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAVSalmsCrXsYMPQkBNgIxMYXZmNjMuMS4xMDFXQYxMYXZmNjMuMS4xMDFEiYhA5fkAAAAAABZUrmvXrgEAAAAAAABO14EBc8WIVMFNQO5ccnCcgQAitZyDdW5kiIEAhoVWX1ZQOIOBASPjg4QdzWUA4JCwgaC6gVqagQJVsIRVuYEBVe6BAOwBAAAAAAAAAgAAElTDZ/pzc59jwIBnyJlFo4dFTkNPREVSRIeMTGF2ZjYzLjEuMTAxc3PVY8CLY8WIVMFNQO5ccnBnyKBFo4dFTkNPREVSRIeTTGF2YzYzLjEuMTAxIGxpYnZweGfIoUWjiERVUkFUSU9ORIeTMDA6MDA6NDUuMDAwMDAwMDAwAB9DtnVBX+eBAKPXgQAAgPAFAJ0BKqAAWgAARwiFhYiFhIgCAgJ1qgP4AgaaE+CGqpNdxDqqTXcQ6qk13EOqpNdxDqqTXcQYAP7ujn/+7J/tk/2yf+8Z//W6363W/W63/rWYo5iBAfQAEQIAARAQABgAGFgv9AAIgIEAAACjmIED6AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQXcABECAAEQEAAYABhYL/QACICBAAAAo5iBB9AAEQIAARAQABgAGFgv9AAIgIEAAACjmIEJxAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQu4ABECAAEQEAAYABhYL/QACICBAAAAo5eBDawA8QEAARAQFGAAYWC/0AAiAgQAAKOYgQ+gABECAAEQEAAYABhYL/QACICBAAAAo5iBEZQAEQIAARAQABgAGFgv9AAIgIEAAACjmIETiAARAgABEBAAGAAYWC/0AAiAgQAAAB9DtnVBIeeCFXyjmIEAAAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQH0ABECAAEQEAAYABhYL/QACICBAAAAo5iBA+gAEQIAARAQABgAGFgv9AAIgIEAAACjmIEF3AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQfQABECAAEQEAAYABhYL/QACICBAAAAo5iBCcQAEQIAARAQABgAGFgv9AAIgIEAAACjmIELuAARAgABEBAAGAAYWC/0AAiAgQAAAKOXgQ2sAPEBAAEQEBRgAGFgv9AAIgIEAACjmIEPoAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgRGUABECAAEQEAAYABhYL/QACICBAAAAo5iBE4gAEQIAARAQABgAGFgv9AAIgIEAAAAfQ7Z1QSHngir4o5iBAAAAEQIAARAQABgAGFgv9AAIgIEAAACjmIEB9AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQPoABECAAEQEAAYABhYL/QACICBAAAAo5iBBdwAEQIAARAQABgAGFgv9AAIgIEAAACjmIEH0AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQnEABECAAEQEAAYABhYL/QACICBAAAAo5iBC7gAEQIAARAQABgAGFgv9AAIgIEAAACjl4ENrADxAQABEBAUYABhYL/QACICBAAAo5iBD6AAEQIAARAQABgAGFgv9AAIgIEAAACjmIERlAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgROIABECAAEQEAAYABhYL/QACICBAAAAH0O2dUEh54JAdKOYgQAAABECAAEQEAAYABhYL/QACICBAAAAo5iBAfQAEQIAARAQABgAGFgv9AAIgIEAAACjmIED6AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQXcABECAAEQEAAYABhYL/QACICBAAAAo5iBB9AAEQIAARAQABgAGFgv9AAIgIEAAACjmIEJxAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQu4ABECAAEQEAAYABhYL/QACICBAAAAo5eBDawA8QEAARAQFGAAYWC/0AAiAgQAAKOYgQ+gABECAAEQEAAYABhYL/QACICBAAAAo5iBEZQAEQIAARAQABgAGFgv9AAIgIEAAACjmIETiAARAgABEBAAGAAYWC/0AAiAgQAAAB9DtnVBIeeCVfCjmIEAAAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQH0ABECAAEQEAAYABhYL/QACICBAAAAo5iBA+gAEQIAARAQABgAGFgv9AAIgIEAAACjmIEF3AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQfQABECAAEQEAAYABhYL/QACICBAAAAo5iBCcQAEQIAARAQABgAGFgv9AAIgIEAAACjmIELuAARAgABEBAAGAAYWC/0AAiAgQAAAKOXgQ2sAPEBAAEQEBRgAGFgv9AAIgIEAACjmIEPoAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgRGUABECAAEQEAAYABhYL/QACICBAAAAo5iBE4gAEQIAARAQABgAGFgv9AAIgIEAAAAfQ7Z1QSHngmtso5iBAAAAEQIAARAQABgAGFgv9AAIgIEAAACjmIEB9AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQPoABECAAEQEAAYABhYL/QACICBAAAAo5iBBdwAEQIAARAQABgAGFgv9AAIgIEAAACjmIEH0AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQnEABECAAEQEAAYABhYL/QACICBAAAAo5iBC7gAEQIAARAQABgAGFgv9AAIgIEAAACjl4ENrADxAQABEBAUYABhYL/QACICBAAAo5iBD6AAEQIAARAQABgAGFgv9AAIgIEAAACjmIERlAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgROIABECAAEQEAAYABhYL/QACICBAAAAH0O2dUEh54KA6KOYgQAAABECAAEQEAAYABhYL/QACICBAAAAo5iBAfQAEQIAARAQABgAGFgv9AAIgIEAAACjmIED6AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQXcABECAAEQEAAYABhYL/QACICBAAAAo5iBB9AAEQIAARAQABgAGFgv9AAIgIEAAACjmIEJxAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQu4ABECAAEQEAAYABhYL/QACICBAAAAo5eBDawA8QEAARAQFGAAYWC/0AAiAgQAAKOYgQ+gABECAAEQEAAYABhYL/QACICBAAAAo5iBEZQAEQIAARAQABgAGFgv9AAIgIEAAACjmIETiAARAgABEBAAGAAYWC/0AAiAgQAAAB9DtnVBIeeClmSjmIEAAAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQH0ABECAAEQEAAYABhYL/QACICBAAAAo5iBA+gAEQIAARAQABgAGFgv9AAIgIEAAACjmIEF3AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQfQABECAAEQEAAYABhYL/QACICBAAAAo5iBCcQAEQIAARAQABgAGFgv9AAIgIEAAACjmIELuAARAgABEBAAGAAYWC/0AAiAgQAAAKOXgQ2sAPEBAAEQEBRgAGFgv9AAIgIEAACjmIEPoAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgRGUABECAAEQEAAYABhYL/QACICBAAAAo5iBE4gAEQIAARAQABgAGFgv9AAIgIEAAAAfQ7Z1uOeCq+CjmIEAAAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQH0ABECAAEQEAAYABhYL/QACICBAAAAHFO7a5G7j7OBALeK94EB8YIBsfCBAw==", android.util.Base64.DEFAULT)
        val VIDEO = android.util.Base64.decode("GkXfo59ChoEBQveBAULygQRC84EIQoKEd2VibUKHgQJChYECGFOAZwEAAAAAAASQEU2bdLpNu4tTq4QVSalmU6yBoU27i1OrhBZUrmtTrIHWTbuMU6uEElTDZ1OsggEyTbuMU6uEHFO7a1OsggR67AEAAAAAAABZAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAVSalmsCrXsYMPQkBNgIxMYXZmNjMuMS4xMDFXQYxMYXZmNjMuMS4xMDFEiYhAx3AAAAAAABZUrmvXrgEAAAAAAABO14EBc8WIuEiFyor52QWcgQAitZyDdW5kiIEAhoVWX1ZQOIOBASPjg4QdzWUA4JCwgaC6gVqagQJVsIRVuYEBVe6BAOwBAAAAAAAAAgAAElTDZ/pzc59jwIBnyJlFo4dFTkNPREVSRIeMTGF2ZjYzLjEuMTAxc3PVY8CLY8WIuEiFyor52QVnyKBFo4dFTkNPREVSRIeTTGF2YzYzLjEuMTAxIGxpYnZweGfIoUWjiERVUkFUSU9ORIeTMDA6MDA6MTIuMDAwMDAwMDAwAB9DtnVBX+eBAKPXgQAAgPAFAJ0BKqAAWgAARwiFhYiFhIgCAgJ1qgP4AgaaE+CGqpNdxDqqTXcQ6qk13EOqpNdxDqqTXcQYAP7ujn/+7J/tk/2yf+8Z//W6363W/W63/rWYo5iBAfQAEQIAARAQABgAGFgv9AAIgIEAAACjmIED6AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQXcABECAAEQEAAYABhYL/QACICBAAAAo5iBB9AAEQIAARAQABgAGFgv9AAIgIEAAACjmIEJxAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQu4ABECAAEQEAAYABhYL/QACICBAAAAo5eBDawA8QEAARAQFGAAYWC/0AAiAgQAAKOYgQ+gABECAAEQEAAYABhYL/QACICBAAAAo5iBEZQAEQIAARAQABgAGFgv9AAIgIEAAACjmIETiAARAgABEBAAGAAYWC/0AAiAgQAAAB9DtnVBIeeCFXyjmIEAAAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQH0ABECAAEQEAAYABhYL/QACICBAAAAo5iBA+gAEQIAARAQABgAGFgv9AAIgIEAAACjmIEF3AARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQfQABECAAEQEAAYABhYL/QACICBAAAAo5iBCcQAEQIAARAQABgAGFgv9AAIgIEAAACjmIELuAARAgABEBAAGAAYWC/0AAiAgQAAAKOXgQ2sAPEBAAEQEBRgAGFgv9AAIgIEAACjmIEPoAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgRGUABECAAEQEAAYABhYL/QACICBAAAAo5iBE4gAEQIAARAQABgAGFgv9AAIgIEAAAAfQ7Z1uOeCKvijmIEAAAARAgABEBAAGAAYWC/0AAiAgQAAAKOYgQH0ABECAAEQEAAYABhYL/QACICBAAAAHFO7a5G7j7OBALeK94EB8YIBsfCBAw==", android.util.Base64.DEFAULT)
        val HTML = """<!doctype html><meta name=viewport content='width=device-width,initial-scale=1'><style>html,body{margin:0;background:#111}header{height:56px;background:#b00}#player-parent{position:relative;overflow:hidden;transform:translateZ(0)}#movie_player{position:relative;width:100%;aspect-ratio:16/9;overflow:hidden;transform:translateZ(0)}video{display:block;width:100%;height:100%;background:#000}button{position:absolute;inset:56px 0 auto;width:100%;height:56.25vw;background:transparent;border:0}</style><header></header><div id=player-parent><div id=movie_player class=html5-video-player><video playsinline muted></video><button aria-label=Play></button></div></div><script>const v=document.querySelector('video'),p=document.querySelector('#movie_player'),h=document.querySelector('header'),b=document.querySelector('button');let playError='';const r=e=>{let b=e.getBoundingClientRect();return[b.left,b.top,b.width,b.height]};let opened=false;const send=phase=>fetch('/geometry?'+encodeURIComponent(JSON.stringify({phase,at:Date.now(),video:r(v),player:r(p),header:r(h),button:r(b),viewportWidth:innerWidth,viewportHeight:innerHeight,readyState:v.readyState,videoWidth:v.videoWidth,videoHeight:v.videoHeight,paused:v.paused,currentTime:v.currentTime,playError,controls:!!document.querySelector('[data-candy-inline-video-controls]'),fullscreen:!!document.fullscreenElement})));const watch=()=>{let c=!!document.querySelector('[data-candy-inline-video-controls]');if(c&&!opened){opened=true;send('automatic-open')}requestAnimationFrame(watch)};watch();send('thumbnail');requestAnimationFrame(()=>requestAnimationFrame(()=>setTimeout(()=>send('thumbnail-stable'),400)));b.onpointerdown=()=>send('site-pointerdown');b.onclick=()=>{send('site-click');v.src='/video.webm';v.load();v.play().then(()=>send('play-resolved')).catch(e=>{playError=String(e);send('play-error')})};v.addEventListener('loadeddata',()=>send('loadeddata'));v.addEventListener('error',()=>send('media-error'));</script>"""
    }
}
