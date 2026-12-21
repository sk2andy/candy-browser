package dev.sk2andy.materialbrowser.browser.gecko

import android.content.Context
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.browser.engine.BrowserEngineContentKind
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineCommands
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineEvent
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineEventType
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

@RunWith(AndroidJUnit4::class)
class GeckoSessionRestoreInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun regularGeckoSessionRestoresHistoryInSameProfileWhilePrivateStateStaysMemoryOnly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val server = FixtureServer()
        val profileId = "restore-${UUID.randomUUID()}"
        lateinit var regular: AndroidBrowserEngineSessionPort
        lateinit var regularView: View
        lateinit var privateSession: AndroidBrowserEngineSessionPort
        lateinit var privateView: View

        instrumentation.runOnMainSync {
            regular = session(context, tabId = REGULAR_TAB_ID, profileId = profileId, isPrivate = false)
            regularView = regular.createView(context)
            privateSession = session(
                context,
                tabId = PRIVATE_TAB_ID,
                profileId = profileId,
                isPrivate = true,
            )
            privateView = privateSession.createView(context)
        }
        try {
            execute(regular, BrowserEngineCommands.load(server.url("root")))
            assertTrue(await { regular.historyUrlAtOffset(0) == server.url("root") })
            execute(regular, BrowserEngineCommands.load(server.url("second")))
            assertTrue(await { regular.historyUrlAtOffset(-1) == server.url("root") })
            val snapshot = requireNotNull(regular.sessionStateSnapshot())

            execute(privateSession, BrowserEngineCommands.load(server.url("private")))
            assertTrue(await { privateSession.historyUrlAtOffset(0) == server.url("private") })
            assertEquals(null, privateSession.sessionStateSnapshot())

            instrumentation.runOnMainSync {
                regular.releaseView(regularView)
                regular.execute(BrowserEngineCommands.close())
            }

            lateinit var restored: AndroidBrowserEngineSessionPort
            lateinit var restoredView: View
            instrumentation.runOnMainSync {
                restored = session(
                    context,
                    tabId = REGULAR_TAB_ID,
                    profileId = profileId,
                    isPrivate = false,
                )
                restoredView = restored.createView(context)
                assertFalse(restored.restoreSessionState(snapshot, expectedUrl = server.url("elsewhere")))
                assertTrue(restored.restoreSessionState(snapshot, expectedUrl = server.url("second")))
            }
            try {
                assertTrue(await { restored.historyUrlAtOffset(-1) == server.url("root") })
                execute(restored, BrowserEngineCommands.back())
                assertTrue(await { restored.historyUrlAtOffset(0) == server.url("root") })
                assertFalse(restored.sessionStateSnapshot().isNullOrBlank())
            } finally {
                instrumentation.runOnMainSync {
                    restored.releaseView(restoredView)
                    restored.execute(BrowserEngineCommands.close())
                }
            }
        } finally {
            instrumentation.runOnMainSync {
                privateSession.releaseView(privateView)
                privateSession.execute(BrowserEngineCommands.close())
            }
            server.close()
        }
    }

    @Test
    fun failedPageRetryQueuedDuringSessionRestoreLoadsTargetAndPreservesHistory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val server = FixtureServer()
        val profileId = "restore-load-${UUID.randomUUID()}"
        lateinit var original: AndroidBrowserEngineSessionPort
        lateinit var originalView: View

        instrumentation.runOnMainSync {
            original = session(context, tabId = REGULAR_TAB_ID, profileId = profileId, isPrivate = false)
            originalView = original.createView(context)
        }
        try {
            val snapshot = try {
                execute(original, BrowserEngineCommands.load(server.url("root")))
                assertTrue(await { original.historyUrlAtOffset(0) == server.url("root") })
                execute(original, BrowserEngineCommands.load(server.url("second")))
                assertTrue(await { original.historyUrlAtOffset(-1) == server.url("root") })
                requireNotNull(original.sessionStateSnapshot())
            } finally {
                instrumentation.runOnMainSync {
                    original.releaseView(originalView)
                    original.execute(BrowserEngineCommands.close())
                }
            }

            lateinit var restored: AndroidBrowserEngineSessionPort
            lateinit var restoredView: View
            instrumentation.runOnMainSync {
                restored = session(
                    context,
                    tabId = REGULAR_TAB_ID,
                    profileId = profileId,
                    isPrivate = false,
                )
                restoredView = restored.createView(context)
                assertTrue(restored.restoreSessionState(snapshot))
                restored.execute(BrowserEngineCommands.retryFailedPage(server.url("retry")))
            }
            try {
                val loaded = await { restored.historyUrlAtOffset(0) == server.url("retry") }
                assertTrue(
                    "current=${restored.historyUrlAtOffset(0)}, previous=${restored.historyUrlAtOffset(-1)}",
                    loaded,
                )
                assertEquals(server.url("second"), restored.historyUrlAtOffset(-1))
            } finally {
                instrumentation.runOnMainSync {
                    restored.releaseView(restoredView)
                    restored.execute(BrowserEngineCommands.close())
                }
            }
        } finally {
            server.close()
        }
    }

    @Test
    fun reloadAfterInterruptedBootstrapRetainsTheSavedGeckoTarget() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val profileId = "restore-reload-after-bootstrap-${UUID.randomUUID()}"
        val events = CopyOnWriteArrayList<BrowserEngineEvent>()
        FixtureServer().use { server ->
            val target = server.url("saved")
            val snapshot = captureSnapshot(context, profileId, server.url("root"), target)
            val previousRequests = server.requestCount("/saved")
            lateinit var restored: AndroidBrowserEngineSessionPort
            lateinit var view: View
            instrumentation.runOnMainSync {
                restored = session(context, REGULAR_TAB_ID, profileId, isPrivate = false, eventSink = events::add)
                view = restored.createView(context)
                val native = requireNotNull(view.findGeckoView().session)
                val delegate = requireNotNull(native.navigationDelegate)
                native.navigationDelegate = object : GeckoSession.NavigationDelegate by delegate {
                    override fun onLoadRequest(
                        session: GeckoSession,
                        request: GeckoSession.NavigationDelegate.LoadRequest,
                    ): GeckoResult<AllowOrDeny>? {
                        if (!CandyPrivacyHostContract.isBootstrapDocumentUrl(request.uri)) {
                            return delegate.onLoadRequest(session, request)
                        }
                        // Interrupt exactly one real binding attempt; do not authorize any page.
                        session.navigationDelegate = delegate
                        return GeckoResult.deny()
                    }
                }
                assertTrue(restored.restoreSessionState(snapshot, expectedUrl = target))
            }
            try {
                assertTrue("Expected the real bootstrap timeout", await {
                    events.any { it.type == BrowserEngineEventType.NavigationFailed &&
                        it.failureDescription?.contains("session bootstrap binding") == true }
                })
                assertEquals("The page must not be sent before binding", previousRequests, server.requestCount("/saved"))
                assertFalse(events.any { it.type == BrowserEngineEventType.NavigationCommitted && it.address == target })

                execute(restored, BrowserEngineCommands.reload())

                assertTrue("Reload did not recover the saved address: $events", await {
                    events.any { it.type == BrowserEngineEventType.NavigationCommitted && it.address == target }
                })
                assertEquals(previousRequests + 1, server.requestCount("/saved"))
            } finally {
                instrumentation.runOnMainSync {
                    restored.releaseView(view)
                    restored.execute(BrowserEngineCommands.close())
                }
            }
        }
    }

    @Test
    fun firstWebNavigationRecoversAfterOneInterruptedBootstrap() {
        exerciseInterruptedFirstLoad(denyCount = 1, expectSuccess = true)
    }

    @Test
    fun firstWebNavigationStopsAfterTwoInterruptedBootstraps() {
        exerciseInterruptedFirstLoad(denyCount = 2, expectSuccess = false)
    }

    private fun exerciseInterruptedFirstLoad(denyCount: Int, expectSuccess: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val events = CopyOnWriteArrayList<BrowserEngineEvent>()
        val bootstrapRequests = CopyOnWriteArrayList<String>()
        FixtureServer().use { server ->
            val target = server.url("first-after-bootstrap")
            lateinit var tab: AndroidBrowserEngineSessionPort
            lateinit var view: View
            instrumentation.runOnMainSync {
                tab = session(context, REGULAR_TAB_ID, "bootstrap-retry-${UUID.randomUUID()}", false, events::add)
                view = tab.createView(context)
                val native = requireNotNull(view.findGeckoView().session)
                val delegate = requireNotNull(native.navigationDelegate)
                native.navigationDelegate = object : GeckoSession.NavigationDelegate by delegate {
                    override fun onLoadRequest(
                        session: GeckoSession,
                        request: GeckoSession.NavigationDelegate.LoadRequest,
                    ): GeckoResult<AllowOrDeny>? {
                        if (!CandyPrivacyHostContract.isBootstrapDocumentUrl(request.uri)) {
                            return delegate.onLoadRequest(session, request)
                        }
                        assertEquals("No request may precede authenticated binding", 0, server.requestCount("/first-after-bootstrap"))
                        bootstrapRequests += request.uri
                        if (bootstrapRequests.size <= denyCount) return GeckoResult.deny()
                        return delegate.onLoadRequest(session, request)
                    }
                }
                tab.execute(BrowserEngineCommands.load(target))
            }
            try {
                assertTrue("No terminal outcome: $events", await(timeoutMillis = 45_000L) {
                    events.any { it.type == BrowserEngineEventType.NavigationFailed ||
                        it.type == BrowserEngineEventType.NavigationCommitted && it.address == target }
                })
                val committedTarget = events.any {
                    it.type == BrowserEngineEventType.NavigationCommitted && it.address == target
                }
                assertEquals("Unexpected navigation outcome: $events", expectSuccess, committedTarget)
                assertEquals(2, bootstrapRequests.size)
                assertEquals(2, bootstrapRequests.distinct().size)
                assertEquals(if (expectSuccess) 1 else 0, server.requestCount("/first-after-bootstrap"))
                if (!expectSuccess) {
                    assertTrue(events.any {
                        it.type == BrowserEngineEventType.NavigationFailed &&
                            it.failureDescription?.contains("session bootstrap binding") == true
                    })
                }
            } finally {
                instrumentation.runOnMainSync {
                    tab.releaseView(view)
                    tab.execute(BrowserEngineCommands.close())
                }
            }
        }
    }

    private fun captureSnapshot(context: Context, profileId: String, root: String, leaf: String): String {
        lateinit var source: AndroidBrowserEngineSessionPort
        lateinit var view: View
        instrumentation.runOnMainSync {
            source = session(context, REGULAR_TAB_ID, profileId, isPrivate = false)
            view = source.createView(context)
        }
        try {
            execute(source, BrowserEngineCommands.load(root))
            assertTrue("Native fixture root did not load", await { source.historyUrlAtOffset(0) == root })
            execute(source, BrowserEngineCommands.load(leaf))
            assertTrue("Native fixture leaf did not enter history", await { source.historyUrlAtOffset(-1) == root })
            return requireNotNull(source.sessionStateSnapshot())
        } finally {
            instrumentation.runOnMainSync {
                source.releaseView(view)
                source.execute(BrowserEngineCommands.close())
            }
        }
    }

    @Test
    fun newerNavigationQueuedDuringSessionRestoreRemainsCurrent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val server = FixtureServer()
        val profileId = "restore-newer-navigation-${UUID.randomUUID()}"
        lateinit var original: AndroidBrowserEngineSessionPort
        lateinit var originalView: View

        instrumentation.runOnMainSync {
            original = session(
                context,
                tabId = REGULAR_TAB_ID,
                profileId = profileId,
                isPrivate = false,
            )
            originalView = original.createView(context)
        }
        try {
            val snapshot = try {
                execute(original, BrowserEngineCommands.load(server.url("first")))
                assertTrue(await { original.historyUrlAtOffset(0) == server.url("first") })
                execute(original, BrowserEngineCommands.load(server.url("restored")))
                assertTrue(await { original.historyUrlAtOffset(-1) == server.url("first") })
                requireNotNull(original.sessionStateSnapshot())
            } finally {
                instrumentation.runOnMainSync {
                    original.releaseView(originalView)
                    original.execute(BrowserEngineCommands.close())
                }
            }

            lateinit var restored: AndroidBrowserEngineSessionPort
            lateinit var restoredView: View
            instrumentation.runOnMainSync {
                restored = session(
                    context,
                    tabId = REGULAR_TAB_ID,
                    profileId = profileId,
                    isPrivate = false,
                )
                restoredView = restored.createView(context)
                assertTrue(restored.restoreSessionState(snapshot))
                restored.execute(BrowserEngineCommands.load(server.url("newer")))
            }
            try {
                assertTrue(await { restored.historyUrlAtOffset(0) == server.url("newer") })
                assertEquals(server.url("restored"), restored.historyUrlAtOffset(-1))
                SystemClock.sleep(STALE_RESTORE_OBSERVATION_MILLIS)
                assertEquals(server.url("newer"), restored.historyUrlAtOffset(0))
            } finally {
                instrumentation.runOnMainSync {
                    restored.releaseView(restoredView)
                    restored.execute(BrowserEngineCommands.close())
                }
            }
        } finally {
            server.close()
        }
    }

    @Test
    fun failedPageRetryReloadsMatchingRestoredEntryWithoutDuplicatingHistory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val server = FixtureServer()
        val profileId = "restore-reload-${UUID.randomUUID()}"
        lateinit var original: AndroidBrowserEngineSessionPort
        lateinit var originalView: View

        instrumentation.runOnMainSync {
            original = session(context, tabId = REGULAR_TAB_ID, profileId = profileId, isPrivate = false)
            originalView = original.createView(context)
        }
        try {
            val snapshot = try {
                execute(original, BrowserEngineCommands.load(server.url("root")))
                assertTrue(await { original.historyUrlAtOffset(0) == server.url("root") })
                execute(original, BrowserEngineCommands.load(server.url("second")))
                assertTrue(await { original.historyUrlAtOffset(-1) == server.url("root") })
                requireNotNull(original.sessionStateSnapshot())
            } finally {
                instrumentation.runOnMainSync {
                    original.releaseView(originalView)
                    original.execute(BrowserEngineCommands.close())
                }
            }

            lateinit var restored: AndroidBrowserEngineSessionPort
            lateinit var restoredView: View
            instrumentation.runOnMainSync {
                restored = session(
                    context,
                    tabId = REGULAR_TAB_ID,
                    profileId = profileId,
                    isPrivate = false,
                )
                restoredView = restored.createView(context)
                assertTrue(restored.restoreSessionState(snapshot))
                restored.execute(BrowserEngineCommands.retryFailedPage(server.url("second")))
            }
            try {
                assertTrue(await { restored.historyUrlAtOffset(0) == server.url("second") })
                assertEquals(server.url("root"), restored.historyUrlAtOffset(-1))
            } finally {
                instrumentation.runOnMainSync {
                    restored.releaseView(restoredView)
                    restored.execute(BrowserEngineCommands.close())
                }
            }
        } finally {
            server.close()
        }
    }

    @Test
    fun killedContentProcessPublishesRecoveryEventAndDetachesDeadSession() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val events = mutableListOf<BrowserEngineEvent>()
        lateinit var engineSession: AndroidBrowserEngineSessionPort
        lateinit var geckoView: GeckoView

        instrumentation.runOnMainSync {
            engineSession = GeckoBrowserEngineSessionFactory(context).create(
                tabId = REGULAR_TAB_ID,
                profileId = "kill-${UUID.randomUUID()}",
                isPrivate = false,
                contentKind = BrowserEngineContentKind.RegularTab,
                eventSink = events::add,
            )
            geckoView = engineSession.createView(context).findGeckoView()
            val nativeSession = requireNotNull(geckoView.session)

            requireNotNull(nativeSession.contentDelegate).onKill(nativeSession)
            engineSession.execute(BrowserEngineCommands.reload())
        }

        assertEquals(listOf(BrowserEngineEventType.Crashed), events.map(BrowserEngineEvent::type))
        assertEquals("Gecko content process terminated", events.single().failureDescription)
        assertEquals(null, geckoView.session)
    }

    private fun session(
        context: Context,
        tabId: String,
        profileId: String,
        isPrivate: Boolean,
        eventSink: BrowserEngineEventSink = BrowserEngineEventSink { },
    ): AndroidBrowserEngineSessionPort = GeckoBrowserEngineSessionFactory(context).create(
        tabId = tabId,
        profileId = profileId,
        isPrivate = isPrivate,
        contentKind = BrowserEngineContentKind.RegularTab,
        eventSink = eventSink,
    )

    private fun execute(
        session: AndroidBrowserEngineSessionPort,
        command: dev.sk2andy.materialbrowser.shared.browser.BrowserEngineCommand,
    ) = instrumentation.runOnMainSync { session.execute(command) }

    private fun View.findGeckoView(): GeckoView {
        if (this is GeckoView) return this
        if (this !is ViewGroup) error("GeckoView descendant is missing")
        for (index in 0 until childCount) {
            runCatching { getChildAt(index).findGeckoView() }.getOrNull()?.let { return it }
        }
        error("GeckoView descendant is missing")
    }

    private fun await(timeoutMillis: Long = TIMEOUT_MILLIS, predicate: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (predicate()) return true
            SystemClock.sleep(POLL_MILLIS)
        }
        return predicate()
    }

    private class FixtureServer : AutoCloseable {
        private val requests = ConcurrentHashMap<String, Int>()
        private val socket = ServerSocket(0, REQUEST_BACKLOG, InetAddress.getByName("127.0.0.1"))
        private val baseUrl = "http://127.0.0.1:${socket.localPort}/"
        private val thread = Thread({ serve() }, "gecko-session-restore-fixture").apply {
            isDaemon = true
            start()
        }

        fun url(path: String): String = "$baseUrl$path"

        fun requestCount(path: String): Int = requests[path] ?: 0

        private fun serve() {
            while (!socket.isClosed) {
                runCatching {
                    socket.accept().use { connection ->
                        val reader = connection.getInputStream().bufferedReader()
                        val path = reader.readLine()?.split(' ')?.getOrNull(1).orEmpty()
                        requests.merge(path, 1, Int::plus)
                        while (true) {
                            val header = reader.readLine() ?: break
                            if (header.isEmpty()) break
                        }
                        val body = "<title>${path.trim('/')}</title>".toByteArray()
                        connection.getOutputStream().apply {
                            write("HTTP/1.1 200 OK\r\n".toByteArray())
                            write("Content-Type: text/html; charset=utf-8\r\n".toByteArray())
                            write("Cache-Control: no-store\r\n".toByteArray())
                            write("Content-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            write(body)
                            flush()
                        }
                    }
                }
            }
        }

        override fun close() {
            socket.close()
            thread.join(2_000)
        }
    }

    private companion object {
        const val REGULAR_TAB_ID = "00000000-0000-0000-0000-000000000981"
        const val PRIVATE_TAB_ID = "00000000-0000-0000-0000-000000000982"
        const val POLL_MILLIS = 25L
        const val REQUEST_BACKLOG = 4
        const val STALE_RESTORE_OBSERVATION_MILLIS = 1_000L
        const val TIMEOUT_MILLIS = 30_000L
    }
}
