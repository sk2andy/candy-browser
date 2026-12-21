package dev.sk2andy.materialbrowser.browser.gecko

import android.os.SystemClock
import android.view.View
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.browser.EdgeToEdgeSiteFixtureServer
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GeckoBottomBarCardsInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun policyStylesFixedWebsiteNavigationAsCardAndRestoresItWhenDisabled() {
        val latestTitle = AtomicReference<String?>()
        EdgeToEdgeSiteFixtureServer { target ->
            if (target.startsWith(FIXTURE_PATH)) HTML else "<!doctype html><title>Fixture resource</title>"
        }.use { server ->
            ActivityScenario.launch(GeckoScrollTestActivity::class.java).use { scenario ->
                lateinit var session: GeckoBrowserSession
                lateinit var view: View
                scenario.onActivity { activity ->
                    WindowCompat.setDecorFitsSystemWindows(activity.window, false)
                    session = GeckoRuntimeOwner.getOrCreate(activity).createSession(
                        profileId = "bottom-bar-cards-${UUID.randomUUID()}",
                        isPrivate = false,
                        privacyPolicy = GeckoPrivacyPolicy.Disabled,
                    )
                    session.bindExtensionTab("bottom-bar-cards-tab", 1)
                    session.setStateListener { state -> latestTitle.set(state.title) }
                    view = session.createView(activity)
                    activity.setContentView(view)
                    session.setActive(true)
                    assertTrue(session.loadUrl(server.fixtureUrl(FIXTURE_PATH)))
                }
                try {
                    val original = awaitReport(latestTitle, "Fixture page did not load") {
                        !it.getBoolean("marked") && it.getString("left") == "0px" &&
                            it.getString("right") == "0px" &&
                            it.getString("borderRadius") == "0px"
                    }
                    assertTrue(original.getBoolean("fixed"))

                    scenario.onActivity {
                        (view as GeckoViewInsetHost).updateVerticalClipping(CLIPPING_PX)
                    }
                    val clipped = awaitReport(
                        latestTitle,
                        "Gecko did not move fixed controls above the clipped bottom space",
                    ) {
                        val deltaScreenPx = (original.getDouble("bottom") - it.getDouble("bottom")) *
                            original.getDouble("devicePixelRatio")
                        abs(deltaScreenPx - CLIPPING_PX) <= 1.0
                    }
                    assertEquals(
                        original.getDouble("bottom") - CLIPPING_PX /
                            original.getDouble("devicePixelRatio"),
                        clipped.getDouble("bottom"),
                        1.0,
                    )

                    scenario.onActivity { (view as GeckoViewInsetHost).updateVerticalClipping(0) }
                    awaitReport(latestTitle, "Clearing Gecko clipping did not restore the bottom toolbar") {
                        abs(it.getDouble("bottom") - original.getDouble("bottom")) <= 0.5
                    }

                    updatePolicy(scenario, session, enabled = true)
                    val styled = awaitReport(latestTitle, "Website toolbar was not converted to a card") {
                        it.getBoolean("marked") && it.getString("left") == "8px" &&
                            it.getString("right") == "8px" &&
                            it.getString("borderRadius") == "18px"
                    }
                    assertTrue(styled.getBoolean("fixed"))

                    updatePolicy(scenario, session, enabled = false)
                    val restored = awaitReport(latestTitle, "Disabling the setting did not restore website styles") {
                        !it.getBoolean("marked") && it.getString("left") == "0px" &&
                            it.getString("right") == "0px" &&
                            it.getString("borderRadius") == "0px"
                    }
                    assertFalse(restored.getBoolean("marked"))
                } finally {
                    scenario.onActivity {
                        session.releaseView(view)
                        session.setActive(false)
                        session.close()
                    }
                }
            }
        }
    }

    private fun updatePolicy(
        scenario: ActivityScenario<GeckoScrollTestActivity>,
        session: GeckoBrowserSession,
        enabled: Boolean,
    ) {
        val acknowledged = CountDownLatch(1)
        scenario.onActivity {
            session.updatePrivacyPolicy(
                GeckoPrivacyPolicy.Disabled.copy(bottomBarCardsEnabled = enabled),
                onReady = acknowledged::countDown,
            )
        }
        assertTrue(
            "Gecko did not acknowledge the bottom-controls policy",
            acknowledged.await(30, TimeUnit.SECONDS),
        )
    }

    private fun awaitReport(
        title: AtomicReference<String?>,
        message: String,
        predicate: (JSONObject) -> Boolean = { true },
    ): JSONObject {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            instrumentation.waitForIdleSync()
            val current = title.get().orEmpty()
            val report = if (
                current.startsWith(REPORT_PREFIX) && current.length < MAX_REPORT_CHARACTERS
            ) {
                runCatching { JSONObject(current.removePrefix(REPORT_PREFIX)) }.getOrNull()
            } else {
                null
            }
            if (report != null && predicate(report)) return report
            SystemClock.sleep(POLL_MILLIS)
        }
        throw AssertionError("$message; last title=${title.get()}")
    }

    private companion object {
        const val FIXTURE_PATH = "/site-matrix/bottom-bar-cards"
        const val REPORT_PREFIX = "Candy bottom bar cards: "
        const val MAX_REPORT_CHARACTERS = 2_048
        const val CLIPPING_PX = 96
        const val TIMEOUT_MILLIS = 30_000L
        const val POLL_MILLIS = 50L
        val HTML = """
            <!doctype html>
            <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
            <title>Preparing bottom toolbar fixture</title>
            <style>
              html, body { margin: 0; min-height: 100%; }
              #site-bottom-navigation {
                position: fixed; left: 0; right: 0; bottom: 0;
                height: 64px; background: #dce9ef; z-index: 9999;
              }
            </style>
            <body>
              <main style="height:2400px">Scrollable page</main>
              <nav id="site-bottom-navigation"><button>Home</button><button>Search</button></nav>
              <script>
                const bar = document.querySelector('#site-bottom-navigation');
                let previous = '';
                function sample() {
                  const style = getComputedStyle(bar);
                  const report = {
                    fixed: style.position === 'fixed',
                    marked: bar.getAttribute('data-candy-browser-bottom-bar-card') === 'true',
                    left: style.left,
                    right: style.right,
                    borderRadius: style.borderTopLeftRadius,
                    bottom: bar.getBoundingClientRect().bottom,
                    devicePixelRatio: window.devicePixelRatio
                  };
                  const encoded = JSON.stringify(report);
                  if (encoded !== previous) {
                    previous = encoded;
                    document.title = 'Candy bottom bar cards: ' + encoded;
                  }
                  requestAnimationFrame(sample);
                }
                requestAnimationFrame(sample);
              </script>
            </body>
        """.trimIndent()
    }
}
