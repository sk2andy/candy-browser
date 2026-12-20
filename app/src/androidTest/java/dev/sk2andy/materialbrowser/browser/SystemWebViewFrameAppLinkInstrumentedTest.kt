package dev.sk2andy.materialbrowser.browser

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.sk2andy.materialbrowser.BuildConfig
import dev.sk2andy.materialbrowser.MainActivity
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.GestureOnboardingStore
import dev.sk2andy.materialbrowser.data.ReleaseNotesStore
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SystemWebViewFrameAppLinkInstrumentedTest {
    @Test
    fun appOnlyRedirectDoesNotReplaceNestedFrameOrLaunchApp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val preferences = context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
        val store = BrowserSessionStore(context)
        preferences.edit().clear().commit()
        GestureOnboardingStore(context).markCompleted()
        store.saveStartupAnimationEnabled(false)
        ReleaseNotesStore(context).markHandled(BuildConfig.VERSION_CODE.toLong())
        assertTrue(store.saveAndroidBrowserEngineKind(AndroidBrowserEngineKind.SystemWebView))
        try {
            ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { socket ->
                val redirected = CountDownLatch(1)
                val fixture = Thread { serve(socket, redirected) }.apply { isDaemon = true; start() }
                val address = "http://127.0.0.1:${socket.localPort}/"
                val tab = BrowserTab(id = "frame-app-link", url = address, lastAccessedAt = System.currentTimeMillis())
                assertTrue(store.saveTabsImmediately(listOf(tab), tab.id))
                ActivityScenario.launch<MainActivity>(
                    Intent(context, MainActivity::class.java).setAction("candy.test.FRAME_APP_LINK"),
                ).use { scenario ->
                    val before = awaitFrame(scenario)
                    assertEquals("Visible frame", before.getString("frame"))
                    assertEquals("srcdoc control", before.getString("inline"))
                    assertEquals("blob control", before.getString("blob"))
                    val point = IntArray(2)
                    scenario.onActivity { activity ->
                        val view = requireNotNull(activity.browserControllerForTesting()
                            .selectedBrowserEngineViewForTesting()?.findWebView())
                        view.getLocationOnScreen(point)
                        val scale = view.resources.displayMetrics.density
                        point[0] += (before.getDouble("x") * scale).toInt()
                        point[1] += (before.getDouble("y") * scale).toInt()
                    }
                    val device = UiDevice.getInstance(instrumentation)
                    assertTrue(device.click(point[0], point[1]))
                    assertTrue("Tapped Frame did not request the redirect", redirected.await(10, TimeUnit.SECONDS))
                    SystemClock.sleep(900)
                    val after = readFrame(scenario)
                    assertEquals("The HTTP frame was replaced by the unsupported link", "Visible frame",
                        after.getString("frame"))
                    assertEquals("srcdoc control", after.getString("inline"))
                    assertEquals("blob control", after.getString("blob"))
                    assertEquals(context.packageName, device.currentPackageName)
                    scenario.onActivity { activity ->
                        val selected = activity.browserControllerForTesting().selectedTab
                        assertEquals(address, selected.url)
                        assertNull(selected.error)
                        assertFalse(selected.isLoading)
                    }
                }
                socket.close()
                fixture.join(1_000)
            }
        } finally {
            preferences.edit().clear().commit()
        }
    }

    private fun awaitFrame(scenario: ActivityScenario<MainActivity>): JSONObject {
        val deadline = SystemClock.elapsedRealtime() + 30_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val result = readFrame(scenario)
            if (result.optString("frame") == "Visible frame" && result.optString("blob") == "blob control") return result
            SystemClock.sleep(100)
        }
        throw AssertionError("The fixture frames did not load")
    }

    private fun readFrame(scenario: ActivityScenario<MainActivity>): JSONObject {
        val result = AtomicReference<String>()
        val delivered = CountDownLatch(1)
        scenario.onActivity { activity ->
            val view = activity.browserControllerForTesting().selectedBrowserEngineViewForTesting()?.findWebView()
            if (view == null) {
                delivered.countDown()
            } else {
                view.evaluateJavascript("""
                    (() => {
                      const frame = document.querySelector('#product');
                      const anchor = frame?.contentDocument?.querySelector('a');
                      const rect = anchor?.getBoundingClientRect();
                      const origin = frame?.getBoundingClientRect();
                      return {
                        frame: anchor?.innerText || '',
                        inline: document.querySelector('#inline')?.contentDocument?.body?.innerText || '',
                        blob: document.querySelector('#blob')?.contentDocument?.body?.innerText || '',
                        x: (origin?.left || 0) + (rect?.left || 0) + (rect?.width || 0)/2,
                        y: (origin?.top || 0) + (rect?.top || 0) + (rect?.height || 0)/2
                      };
                    })()
                """.trimIndent()) { value -> result.set(value); delivered.countDown() }
            }
        }
        assertTrue(delivered.await(5, TimeUnit.SECONDS))
        return result.get()?.takeUnless { it == "null" }?.let(::JSONObject) ?: JSONObject()
    }

    private fun View.findWebView(): WebView? = when (this) {
        is WebView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findWebView() }
        else -> null
    }

    private fun serve(socket: ServerSocket, redirected: CountDownLatch) {
        while (!socket.isClosed) {
            val client = runCatching { socket.accept() }.getOrNull() ?: return
            client.use {
                val reader = client.getInputStream().bufferedReader()
                val path = reader.readLine().orEmpty().split(' ').getOrElse(1) { "/" }
                while (!reader.readLine().isNullOrEmpty()) { }
                val output = client.getOutputStream()
                if (path == "/out") {
                    output.write(("HTTP/1.1 302 Found\r\n" +
                        "Location: candy-fixture-app-only://item/123\r\nContent-Length: 0\r\n" +
                        "Connection: close\r\n\r\n").toByteArray())
                    output.flush()
                    redirected.countDown()
                } else {
                    val html = when (path) {
                        "/child" -> """<!doctype html><body style="margin:0;padding:20px">
                            <a href="/out" style="display:block;padding:28px">Visible frame</a>"""
                        "/" -> """<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">
                            <body style="margin:0;padding-top:100px">
                            <iframe id="product" src="/child" style="width:95%;height:220px;border:0"></iframe>
                            <iframe id="inline" srcdoc="srcdoc control"></iframe><iframe id="blob"></iframe>
                            <script>
                              document.querySelector('#blob').src = URL.createObjectURL(
                                new Blob(['blob control'], {type:'text/html'}));
                            </script>"""
                        else -> ""
                    }.trimIndent().toByteArray()
                    output.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                        "Content-Length: ${html.size}\r\nConnection: close\r\n\r\n").toByteArray())
                    output.write(html)
                    output.flush()
                }
            }
        }
    }
}
