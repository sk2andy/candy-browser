package dev.sk2andy.materialbrowser.browser.systemwebview

import android.content.Context
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.BrowserController
import dev.sk2andy.materialbrowser.browser.EdgeToEdgeSiteFixtureServer
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class SystemWebViewPrivateSessionInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val server = EdgeToEdgeSiteFixtureServer { "<html><title>Storage</title></html>" }
    private lateinit var controller: BrowserController
    private lateinit var host: FrameLayout

    @Before
    fun setUp() {
        assumeTrue(SystemWebViewBrowserEngineFactory.supportsMultiProfile())
        composeRule.runOnIdle {
            val activity = composeRule.activity
            clearSession()
            BrowserSessionStore(activity).apply {
                saveAndroidBrowserEngineKind(AndroidBrowserEngineKind.SystemWebView)
                saveProfilesEnabled(true)
            }
            controller = BrowserController(activity)
            host = FrameLayout(activity)
            activity.addContentView(host, ViewGroup.LayoutParams(400, 400))
            requireNotNull(controller.createProfile("🍬", isolationEnabled = true))
        }
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) composeRule.runOnIdle {
            controller.destroy()
            clearSession()
        }
        server.close()
    }

    @Test
    fun privateTabsShareCookiesAndLocalStorageOnlyWithinTheirProfile() {
        open()
        assertEquals("scope=alpha/alpha", storage("alpha"))
        open()
        assertEquals("scope=alpha/alpha", storage())
        composeRule.runOnIdle { requireNotNull(controller.createProfile("💼", isolationEnabled = true)) }
        open()
        assertEquals("/null", storage())
    }

    @Test
    fun closingLastPrivateTabInOneProfileKeepsOtherProfileSignedIn() {
        val first = composeRule.runOnIdle { controller.activeProfileId }
        val privateTab = open()
        assertEquals("scope=ink91/ink91", storage("ink91"))
        val second = composeRule.runOnIdle {
            requireNotNull(controller.createProfile("💼", isolationEnabled = true))
        }
        open()
        assertEquals("scope=blue/blue", storage("blue"))
        composeRule.runOnIdle {
            assertTrue(controller.selectProfile(first))
            controller.closeTabFromUser(privateTab)
        }
        open()
        assertEquals("/null", storage())
        composeRule.runOnIdle { assertTrue(controller.selectProfile(second)) }
        assertEquals("scope=blue/blue", storage())
    }

    @Test
    fun closingAllPrivateTabsImmediatelyStartsCleanAndKeepsRegularData() {
        val regular = open(isPrivate = false)
        assertEquals("scope=normal/normal", storage("normal"))
        open()
        assertEquals("scope=ink91/ink91", storage("ink91"))
        composeRule.runOnIdle { assertEquals(1, controller.closeAllPrivateTabs()) }

        open()
        assertEquals("/null", storage())
        composeRule.runOnIdle { controller.selectTab(regular) }
        assertEquals("scope=normal/normal", storage())
    }

    private fun clearSession() {
        composeRule.activity.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun open(isPrivate: Boolean = true): String = composeRule.runOnIdle {
        controller.createTab(initialUrl = server.fixtureUrl("/storage"), isIncognito = isPrivate)
    }

    private fun storage(seed: String? = null): String {
        val view = composeRule.runOnIdle { controller.attachSelectedBrowserEngineView(host) as WebView }
        composeRule.waitUntil(timeoutMillis = 20_000) {
            composeRule.runOnUiThread { view.title == "Storage" }
        }
        val script = buildString {
            if (seed != null) {
                append("document.cookie='scope=$seed; path=/'; localStorage.setItem('scope', '$seed');")
            }
            append("document.cookie + '/' + localStorage.getItem('scope')")
        }
        val result = AtomicReference<String>()
        val done = CountDownLatch(1)
        composeRule.runOnIdle {
            view.evaluateJavascript(script) {
                result.set(it.trim('"'))
                done.countDown()
            }
        }
        assertTrue("Storage probe timed out", done.await(10, TimeUnit.SECONDS))
        return result.get()
    }
}
