package dev.sk2andy.materialbrowser.browser

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.webkit.WebView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.shared.browser.AddressBarLongPressAction
import dev.sk2andy.materialbrowser.ui.AddressBarTestTags
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class CandyTrailQuickVisitInstrumentedTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val store = BrowserSessionStore(context)
    private val prefs = context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)

    @After
    fun clearSession() {
        prefs.edit().clear().commit()
    }

    @Test
    fun completedQuickVisitSurvivesBackAndAReplacementForwardEntry() {
        assertFirstVisitRetained(returnWhileLoading = false)
    }

    @Test
    fun visibleQuickVisitSurvivesBackBeforeASubresourceCompletes() {
        assertFirstVisitRetained(returnWhileLoading = true)
    }

    private fun assertFirstVisitRetained(returnWhileLoading: Boolean) {
        clearSession()
        GestureOnboardingStore(context).markCompleted()
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        assertTrue(store.saveAndroidBrowserEngineKind(AndroidBrowserEngineKind.SystemWebView))
        store.saveStartupAnimationEnabled(false)
        store.saveAddressBarLongPressAction(AddressBarLongPressAction.OpenCandyTrail)
        store.saveOpenHomeOnStartupEnabled(false)
        EdgeToEdgeSiteFixtureServer { path ->
            when (path) {
                "/root" -> """
                    <title>Root</title><style>
                    body{margin:0;padding-top:100px} a{display:block;height:64px;width:180px;background:#888}
                    </style><a href="/first">Go to First</a><a href="/second">Go to Second</a>
                """.trimIndent()
                "/first" -> if (returnWhileLoading) {
                    """<title>First</title><h1 id="ready">First</h1><img src="/slow">"""
                } else {
                    """<title>First</title><h1 id="ready">First</h1>"""
                }
                "/slow" -> {
                    SystemClock.sleep(2_000)
                    "not an image"
                }
                "/second" -> "<title>Second</title><h1>Second</h1>"
                else -> ""
            }.let { "<!doctype html><meta charset=utf-8><meta name=viewport content=width=device-width>$it" }
        }.use { server ->
            val rootUrl = server.fixtureUrl("/root")
            val firstUrl = server.fixtureUrl("/first")
            val secondUrl = server.fixtureUrl("/second")
            val tab = BrowserTab(
                id = "candy-trail-quick-visit",
                url = rootUrl,
                lastAccessedAt = System.currentTimeMillis(),
            )
            assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
            val intent = Intent(context, MainActivity::class.java)
                .setAction("dev.sk2andy.materialbrowser.test.CANDY_TRAIL_QUICK_VISIT")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                awaitTab(scenario) { it.url == rootUrl && it.title == "Root" && !it.isLoading }
                if (!returnWhileLoading) {
                    openTrail()
                    scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                    compose.waitForIdle()
                }
                tapLink(scenario, centerYDp = 132f)
                awaitTab(scenario) {
                    it.url == firstUrl &&
                        it.title == "First" &&
                        it.canGoBack &&
                        it.isLoading == returnWhileLoading
                }
                scenario.onActivity { it.browserControllerForTesting().goBack() }
                awaitTab(scenario) { it.url == rootUrl && it.title == "Root" && !it.isLoading }
                tapLink(scenario, centerYDp = 196f)
                awaitTab(scenario) { it.url == secondUrl && it.title == "Second" && !it.isLoading }

                scenario.onActivity { activity ->
                    val trail = activity.browserControllerForTesting().candyTrail(tab.id)
                    assertEquals(listOf(rootUrl, firstUrl, secondUrl), trail.nodes.map { it.url })
                    val (root, first, second) = trail.nodes
                    assertEquals(root.id, first.parentId)
                    assertEquals(root.id, second.parentId)
                    assertEquals(second.id, trail.currentNodeId)
                }
                if (!returnWhileLoading) {
                    openTrail()
                    compose.onNodeWithText(context.getString(R.string.candy_trail_list_view)).performClick()
                    compose.onNodeWithText("First").assertExists()
                }
            }
        }
    }

    private fun openTrail() {
        compose.onNode(
            matcher = SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and
                hasAnyAncestor(hasTestTag(AddressBarTestTags.PrimaryField)),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.OnLongClick)
        val trailTitle = context.getString(R.string.candy_trail_title)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(hasText(trailTitle)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun tapLink(scenario: ActivityScenario<MainActivity>, centerYDp: Float) {
        var x = 0f
        var y = 0f
        scenario.onActivity { activity ->
            val webView = activity.browserControllerForTesting().selectedBrowserEngineViewForTesting() as WebView
            val location = IntArray(2)
            webView.getLocationOnScreen(location)
            val density = webView.resources.displayMetrics.density
            x = location[0] + 52f * density
            y = location[1] + centerYDp * density
        }
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
    }

    private fun awaitTab(scenario: ActivityScenario<MainActivity>, predicate: (BrowserTab) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        var latest: BrowserTab? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            scenario.onActivity { latest = it.browserControllerForTesting().selectedTab }
            if (latest?.let(predicate) == true) return
            SystemClock.sleep(20)
        }
        throw AssertionError("Browser did not reach expected page state: ${latest?.url}, ${latest?.title}, loading=${latest?.isLoading}, back=${latest?.canGoBack}")
    }
}
