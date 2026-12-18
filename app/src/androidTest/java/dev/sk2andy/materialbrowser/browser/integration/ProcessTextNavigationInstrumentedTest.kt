package dev.sk2andy.materialbrowser.browser.integration

import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.ResearchSelectedTextActivity
import dev.sk2andy.materialbrowser.browser.AndroidBrowserEngineKind
import dev.sk2andy.materialbrowser.browser.SearchEngine
import dev.sk2andy.materialbrowser.browser.SearxngSettings
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 34)
class ProcessTextNavigationInstrumentedTest {
    @Test
    fun externalSelectionOpensOnlyStandaloneWebAddressesDirectly() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = BrowserSessionStore(context)
        val oldProfilesEnabled = store.loadProfilesEnabled()
        val oldSearchEngine = store.loadSearchEngine()
        val oldSearxngSettings = store.loadSearxngSettings()
        val oldEngine = store.loadAndroidBrowserEngineKind()
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = MockResponse()
                    .setHeader("Content-Type", "text/html")
                    .setBody("<title>Process text fixture</title>")
            }
            server.start()
            try {
                store.saveProfilesEnabled(false)
                store.saveAndroidBrowserEngineKind(AndroidBrowserEngineKind.GeckoView)
                store.saveSearchEngine(SearchEngine.SearXNG)
                store.saveSearxngSettings(SearxngSettings(instanceUrl = server.url("/").toString()))

                val address = server.url("/article?marker=selected").toString()
                sendSelection(context, address)
                assertEquals("/article?marker=selected", nextNavigation(server).path)

                sendSelection(context, "plain words")
                assertSearch(server, "plain words")

                sendSelection(context, "read $address")
                assertSearch(server, "read $address")
            } finally {
                store.saveProfilesEnabled(oldProfilesEnabled)
                store.saveAndroidBrowserEngineKind(oldEngine)
                store.saveSearchEngine(oldSearchEngine)
                store.saveSearxngSettings(oldSearxngSettings)
            }
        }
    }

    private fun sendSelection(context: Context, text: String) {
        context.startActivity(
            Intent(context, ResearchSelectedTextActivity::class.java)
                .setAction(Intent.ACTION_PROCESS_TEXT)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                // Emulate separate external launches instead of reusing the first synthetic task.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK),
        )
    }

    private fun assertSearch(server: MockWebServer, query: String) {
        val url = nextNavigation(server).requestUrl
        assertEquals("/search", url?.encodedPath)
        assertEquals(query, url?.queryParameter("q"))
    }

    private fun nextNavigation(server: MockWebServer): RecordedRequest {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25)
        while (true) {
            val request = server.takeRequest(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)
                ?: throw AssertionError("No direct or search navigation reached the fixture")
            if (request.requestUrl?.encodedPath in setOf("/article", "/search")) return request
        }
    }
}
