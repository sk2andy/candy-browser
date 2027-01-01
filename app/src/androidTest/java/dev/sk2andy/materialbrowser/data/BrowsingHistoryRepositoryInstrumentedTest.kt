package dev.sk2andy.materialbrowser.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.recall.RecallDocument
import dev.sk2andy.materialbrowser.recall.RecallMatch
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowsingHistoryRepositoryInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences by lazy {
        context.getSharedPreferences(BrowserSessionStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
    }
    private val repository by lazy { BrowsingHistoryRepository.get(context) }

    @Before
    fun setUp() {
        preferences.edit().clear().commit()
        HistoryVisitStore.resetForTesting(context)
        RecallRepository.get(context).clearForTesting()
    }

    @After
    fun tearDown() {
        RecallRepository.get(context).clearForTesting()
        preferences.edit().clear().commit()
        HistoryVisitStore.resetForTesting(context)
    }

    @Test
    fun disabledModeRejectsNewHistoryWithoutDeletingExistingEntries() {
        val existing = HistoryEntry("https://existing.example/", "Existing", 1L, "personal")
        BrowserSessionStore(context).saveHistory(listOf(existing))
        repository.setRecordingMode(HistoryRecordingMode.Disabled)

        val result = repository.record(
            HistoryEntry("https://new.example/", "New", 2L, "personal"),
        )

        assertEquals(listOf(existing), repository.snapshot())
        assertTrue(!result.recorded)
        assertEquals(listOf(existing), repository.snapshot())
    }

    @Test
    fun mutationsReadLatestStoreSnapshotBeforeWriting() {
        val personal = HistoryEntry("https://personal.example/", "Personal", 1L, "personal")
        val work = HistoryEntry("https://work.example/", "Work", 2L, "work")
        BrowserSessionStore(context).saveHistory(listOf(personal))
        repository.setRecordingMode(HistoryRecordingMode.Enabled)
        repository.record(work)

        val retained = repository.remove(listOf(personal))

        assertTrue(retained.committed)
        assertEquals(listOf(work), repository.snapshot())
    }

    @Test
    fun rangeClearUsesLatestPersistedSnapshot() {
        val older = HistoryEntry("https://older.example/", "Older", 10L, "personal")
        val latest = HistoryEntry("https://latest.example/", "Latest", 20L, "personal")
        BrowserSessionStore(context).saveHistory(listOf(older))
        BrowserSessionStore(context).saveHistory(listOf(older, latest))

        val retained = repository.clearRange(
            HistoryClearRequest(
                profileIds = setOf("personal"),
                sinceInclusiveMillis = 15L,
                untilExclusiveMillis = 25L,
            ),
        )

        assertTrue(retained.committed)
        assertEquals(listOf(older), repository.snapshot())
        assertEquals(listOf(older), repository.snapshot())
    }

    @Test
    fun clearOnExitOnlyClearsConfiguredHistory() {
        val entry = HistoryEntry("https://example.com/", "Example", 1L)
        BrowserSessionStore(context).saveHistory(listOf(entry))

        repository.setRecordingMode(HistoryRecordingMode.Enabled)
        assertTrue(!repository.clearOnExit())
        assertEquals(listOf(entry), repository.snapshot())

        repository.setRecordingMode(HistoryRecordingMode.ClearOnExit)
        assertTrue(repository.clearOnExit())
        assertTrue(repository.snapshot().isEmpty())
    }

    @Test
    fun clearOnExitRetainsNewSessionHistoryWhenForegroundChangesMidCleanup() {
        val store = BrowserSessionStore(context)
        val previousSession = HistoryEntry("https://old.example/", "Old", 10L)
        val newSession = HistoryEntry("https://new.example/", "New", 20L)
        val tabId = UUID.randomUUID().toString()
        store.saveTabs(
            tabs = listOf(BrowserTab(id = tabId, lastAccessedAt = 1L)),
            selectedTabId = tabId,
        )
        store.saveHistory(listOf(previousSession))
        RecallRepository.get(context).index(
            RecallDocument(
                previousSession.profileId,
                previousSession.url,
                previousSession.title,
                "old session phrase",
                previousSession.lastVisitedAt,
            ),
        )
        RecallRepository.get(context).index(
            RecallDocument(
                newSession.profileId,
                newSession.url,
                newSession.title,
                "new session phrase",
                newSession.lastVisitedAt,
            ),
        )
        assertTrue(RecallRepository.get(context).awaitIdleForTesting())
        repository.setRecordingMode(HistoryRecordingMode.ClearOnExit)
        var sessionChecks = 0

        assertTrue(
            repository.clearOnExit(
                isSessionCurrent = {
                    if (sessionChecks++ == 0) {
                        true
                    } else {
                        store.saveHistory(listOf(previousSession, newSession))
                        false
                    }
                },
                untilExclusiveMillis = 15L,
            ),
        )

        assertEquals(listOf(newSession), repository.snapshot())
        assertTrue(searchRecall(previousSession.profileId, "old session").isEmpty())
        assertEquals(1, searchRecall(newSession.profileId, "new session").size)
        assertTrue(store.loadHistorySessionActive())
        assertEquals(
            15L,
            store.loadPendingCandyTrailRedactions().single().untilExclusiveMillis,
        )
    }

    @Test
    fun clearOnExitCommitsTrailRedactionForPersistedTabs() {
        val tabId = UUID.randomUUID().toString()
        val store = BrowserSessionStore(context)
        store.saveTabs(
            tabs = listOf(BrowserTab(id = tabId, lastAccessedAt = 1L)),
            selectedTabId = tabId,
        )
        store.saveHistory(listOf(HistoryEntry("https://example.com/", "Example", 1L)))
        repository.setRecordingMode(HistoryRecordingMode.ClearOnExit)

        assertTrue(repository.clearOnExit())

        assertEquals(
            setOf(tabId),
            store.loadPendingCandyTrailRedactions().single().tabIds,
        )
    }

    @Test
    fun unfinishedClearOnExitSessionIsClearedOnNextStart() {
        val entry = HistoryEntry("https://crash.example/", "Crash", 1L)
        BrowserSessionStore(context).saveHistory(listOf(entry))
        RecallRepository.get(context).index(
            RecallDocument(entry.profileId, entry.url, entry.title, "crash session phrase", 1L),
        )
        assertTrue(RecallRepository.get(context).awaitIdleForTesting())
        repository.setRecordingMode(HistoryRecordingMode.ClearOnExit)

        repository.beginSession()

        assertTrue(repository.snapshot().isEmpty())
        assertTrue(searchRecall(entry.profileId, "crash session").isEmpty())
    }

    @Test
    fun resumedForegroundRearmsInterruptedSessionRecovery() {
        repository.setRecordingMode(HistoryRecordingMode.ClearOnExit)
        repository.clearOnExit()
        repository.markForegroundSessionActive()
        repository.record(HistoryEntry("https://resumed.example/", "Resumed", 2L))

        repository.beginSession()

        assertTrue(repository.snapshot().isEmpty())
    }

    @Test
    fun individualHistoryDeletionAlsoDeletesRecallContent() {
        val entry = HistoryEntry("https://example.com/", "Example", 1L, "personal")
        BrowserSessionStore(context).saveHistory(listOf(entry))
        RecallRepository.get(context).index(
            RecallDocument("personal", entry.url, entry.title, "sensitive page phrase", 1L),
        )
        assertTrue(RecallRepository.get(context).awaitIdleForTesting())

        repository.remove(listOf(entry))

        assertTrue(searchRecall("personal", "sensitive page").isEmpty())
    }

    @Test
    fun unlimitedHistoryRetainsVisit251AndRecallContent() {
        val history = (0 until BrowsingLibraryRules.MAX_HISTORY_ENTRIES).map { index ->
            HistoryEntry(
                url = "https://example.com/$index",
                title = "Page $index",
                lastVisitedAt = index.toLong(),
                profileId = "personal",
            )
        }
        val evicted = history.first()
        BrowserSessionStore(context).saveHistory(history)
        RecallRepository.get(context).index(
            RecallDocument(
                evicted.profileId,
                evicted.url,
                evicted.title,
                "evicted sensitive phrase",
                evicted.lastVisitedAt,
            ),
        )
        assertTrue(RecallRepository.get(context).awaitIdleForTesting())

        val result = repository.record(
            HistoryEntry(
                url = "https://example.com/new",
                title = "New",
                lastVisitedAt = 1_000L,
                profileId = "personal",
            ),
        )

        assertTrue(result.recorded)
        assertTrue(repository.snapshot().any { entry -> entry.url == evicted.url })
        assertEquals(1, searchRecall("personal", "evicted sensitive").size)
    }

    @Test
    fun legacyImportIsReplaySafeAndPreservesVisitsAcrossProfiles() {
        val store = BrowserSessionStore(context)
        val raw = """[
            {"url":"https://same.example/","title":"Old","lastVisitedAt":10,"profileId":"personal","visitId":"first"},
            {"url":"https://same.example/","title":"New","lastVisitedAt":20,"profileId":"personal","visitId":"second"},
            {"url":"https://same.example/","title":"Work","lastVisitedAt":30,"profileId":"work","visitId":"third"},
            {"url":"https://legacy.example/","title":"Legacy","lastVisitedAt":1}
        ]""".trimIndent()
        preferences.edit().putString("history", raw).commit()
        assertEquals(listOf("third", "second", "first", ""), repository.snapshot().map(HistoryEntry::visitId))
        val selected = repository.page(setOf("personal"), "", false, 1, 0).single()
        assertEquals("second", selected.visitId)
        assertEquals("first", repository.page(setOf("personal"), "", false, 1, 1).single().visitId)
        assertTrue(repository.remove(listOf(selected)).committed)
        // Simulate stale preferences surviving a killed migration/backup update.
        preferences.edit().putString("history", raw).commit()
        HistoryVisitStore.closeForTesting()
        assertEquals(listOf("third", "first", ""), store.loadHistory().map(HistoryEntry::visitId))
    }

    @Test
    fun expirationIsOptInAndPreservesCutoffAndNewerVisitToSameUrl() {
        val now = 100L * 86_400_000L
        val cutoff = now - 7L * 86_400_000L
        val old = HistoryEntry("https://same.example/", "Old", cutoff - 1, "personal", "old")
        val boundary = old.copy(title = "Boundary", lastVisitedAt = cutoff, visitId = "boundary")
        val newer = old.copy(title = "New", lastVisitedAt = cutoff + 1, visitId = "new")
        val work = old.copy(title = "Work", profileId = "work", lastVisitedAt = cutoff + 2, visitId = "work")
        val oldWork = old.copy(profileId = "work", url = "https://expired.example/", visitId = "old-work")
        val store = BrowserSessionStore(context)
        assertTrue(store.commitHistory(listOf(old, boundary, newer, work, oldWork)))
        assertEquals(0, repository.retentionDays())
        assertTrue(!repository.pruneExpired(now).changed)
        RecallRepository.get(context).index(RecallDocument("personal", newer.url, newer.title, "retained phrase", newer.lastVisitedAt))
        RecallRepository.get(context).index(RecallDocument("work", oldWork.url, oldWork.title, "expired phrase", oldWork.lastVisitedAt))
        assertTrue(RecallRepository.get(context).awaitIdleForTesting())
        assertTrue(repository.setRetentionDays(7))
        assertTrue(repository.pruneExpired(now).committed)
        assertEquals(listOf("work", "new", "boundary"), repository.snapshot().map(HistoryEntry::visitId))
        assertEquals(1, searchRecall("personal", "retained phrase").size)
        assertTrue(searchRecall("work", "expired phrase").isEmpty())
        assertTrue(repository.setRetentionDays(0))
        assertTrue(!repository.pruneExpired(now + 365L * 86_400_000L).changed)
        assertEquals(3, repository.snapshot().size)
    }

    @Test
    fun largeHistoryIsPagedAndOlderVisitsRemainSearchable() {
        val store = BrowserSessionStore(context)
        val size = 100_000
        val rows = (0 until size).map { index ->
            HistoryEntry("https://example$index.test/page", "Page $index", index.toLong(), if (index % 2 == 0) "personal" else "work", "v$index")
        }
        val seedStarted = android.os.SystemClock.elapsedRealtime()
        assertTrue(store.commitHistory(rows))
        val seedMillis = android.os.SystemClock.elapsedRealtime() - seedStarted
        HistoryVisitStore.closeForTesting()
        val openStarted = android.os.SystemClock.elapsedRealtime()
        val firstPage = repository.page(setOf("personal"), "", false, 100, 0)
        val firstPageMillis = android.os.SystemClock.elapsedRealtime() - openStarted
        assertEquals(100, firstPage.size)
        assertEquals("v99998", firstPage[0].visitId)
        assertEquals("v99798", repository.page(setOf("personal"), "", false, 100, 100).first().visitId)
        val queryStarted = android.os.SystemClock.elapsedRealtime()
        val earliest = repository.suggestions("personal", "example0.test", 10)
        val searchMillis = android.os.SystemClock.elapsedRealtime() - queryStarted
        assertEquals("v0", earliest.single().visitId)
        assertTrue(repository.suggestions("work", "example0.test", 10).isEmpty())
        val broadStarted = android.os.SystemClock.elapsedRealtime()
        assertEquals(10, repository.suggestions("personal", "Page", 10).size)
        val broadMillis = android.os.SystemClock.elapsedRealtime() - broadStarted
        val domainStarted = android.os.SystemClock.elapsedRealtime()
        val domain = repository.domainCandidate("personal", "example0")
        val domainMillis = android.os.SystemClock.elapsedRealtime() - domainStarted
        assertEquals("v0", domain.single().visitId)
        val recordStarted = android.os.SystemClock.elapsedRealtime()
        repeat(30) { i ->
            assertTrue(repository.record(HistoryEntry("https://new.test/$i", "New $i", (size + i).toLong(), "personal", "new$i")).recorded)
        }
        val recordMillis = android.os.SystemClock.elapsedRealtime() - recordStarted
        assertEquals(size + 30, repository.snapshot().size)
        val backupStarted = android.os.SystemClock.elapsedRealtime()
        assertTrue(repository.refreshBackup())
        val backupMillis = android.os.SystemClock.elapsedRealtime() - backupStarted
        assertEquals(250, org.json.JSONArray(preferences.getString("history", "[]")).length())
        // Lower-bound baseline of the old persistence path: parse the entire 250-row JSON,
        // sort/trim, encode and synchronously commit. Derived Recall cleanup is excluded.
        val oldPrefs = context.getSharedPreferences("history_benchmark_old", Context.MODE_PRIVATE)
        assertTrue(oldPrefs.edit().putString("history", encodeLegacyHistory(rows.takeLast(250).asReversed())).commit())
        val legacyStarted = android.os.SystemClock.elapsedRealtime()
        repeat(30) { i ->
            val json = org.json.JSONArray(oldPrefs.getString("history", "[]"))
            val current = (0 until json.length()).map { index ->
                val row = json.getJSONObject(index)
                HistoryEntry(row.getString("url"), row.getString("title"), row.getLong("lastVisitedAt"), row.getString("profileId"), row.getString("visitId"))
            }
            val updated = BrowsingLibraryRules.addHistory(current, HistoryEntry("https://new.test/$i", "New $i", (size + i).toLong(), "personal", "new$i"))
            assertTrue(oldPrefs.edit().putString("history", encodeLegacyHistory(updated)).commit())
        }
        val legacyMillis = android.os.SystemClock.elapsedRealtime() - legacyStarted
        oldPrefs.edit().clear().commit()
        android.util.Log.i("HistoryBenchmark", "rows=$size seedMs=$seedMillis firstPageMs=$firstPageMillis searchMs=$searchMillis broadSearchMs=$broadMillis domainMs=$domainMillis 30InsertMs=$recordMillis legacy250_30InsertMs=$legacyMillis backupMs=$backupMillis")
    }

    @Test
    fun boundedBackupAndDeletionCannotRestoreADeletedVisit() {
        val old = HistoryEntry("https://old.example/", "Old", 1L, visitId = "old")
        val kept = HistoryEntry("https://kept.example/", "Kept", 2L, visitId = "kept")
        assertTrue(repository.record(old).recorded)
        assertTrue(repository.record(kept).recorded)
        val worker = Thread {
            repeat(8) { repository.refreshBackup() }
        }
        worker.start()
        assertTrue(repository.remove(listOf(old)).committed)
        worker.join(5_000)
        assertTrue(!worker.isAlive)
        val backup = org.json.JSONArray(preferences.getString("history", "[]"))
        assertEquals(1, backup.length())
        assertEquals("kept", backup.getJSONObject(0).getString("visitId"))
        assertEquals(listOf(kept), repository.snapshot())
    }

    private fun encodeLegacyHistory(entries: List<HistoryEntry>): String {
        val array = org.json.JSONArray()
        for (entry in entries) {
            array.put(org.json.JSONObject().put("url", entry.url).put("title", entry.title)
                .put("lastVisitedAt", entry.lastVisitedAt).put("profileId", entry.profileId)
                .put("visitId", entry.visitId))
        }
        return array.toString()
    }

    private fun searchRecall(profileId: String, query: String): List<RecallMatch> {
        val latch = CountDownLatch(1)
        var matches = emptyList<RecallMatch>()
        RecallRepository.get(context).search(setOf(profileId), query, 10) { result ->
            matches = result
            latch.countDown()
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        return matches
    }
}
