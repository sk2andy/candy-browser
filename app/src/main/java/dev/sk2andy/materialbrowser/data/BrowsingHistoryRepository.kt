package dev.sk2andy.materialbrowser.data

import android.content.Context
import dev.sk2andy.materialbrowser.browser.BrowserProfile
import dev.sk2andy.materialbrowser.browser.BrowserTab
import java.util.UUID

internal enum class HistoryRecordingMode(val storedId: String) {
    Enabled("enabled"),
    ClearOnExit("clear_on_exit"),
    Disabled("disabled"),
    ;

    internal companion object {
        fun fromStoredValue(value: String?): HistoryRecordingMode = when (value) {
            null, Enabled.storedId, Enabled.name -> Enabled
            ClearOnExit.storedId, ClearOnExit.name -> ClearOnExit
            Disabled.storedId, Disabled.name -> Disabled
            else -> Disabled
        }
    }
}

internal data class HistoryMutationResult(
    val changed: Boolean,
    val committed: Boolean,
)

internal data class HistoryRecordResult(val recorded: Boolean)

internal class BrowsingHistoryRepository private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val store = BrowserSessionStore(appContext)
    private val visits get() = store.historyVisits
    private val recallRepository = RecallRepository.get(appContext)
    private val constellationRepository = ConstellationRepository.get(appContext)
    private val cleanupExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "history-retention")
    }
    private var nextExpiryCheck = 0L
    private val backupLock = Any()
    private val backupRevision = java.util.concurrent.atomic.AtomicLong()
    private var savedBackupRevision = -1L
    private val retentionListeners = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    fun addRetentionListener(listener: () -> Unit) { retentionListeners += listener }
    fun removeRetentionListener(listener: () -> Unit) { retentionListeners -= listener }

    @Synchronized
    fun snapshot(): List<HistoryEntry> = visits.snapshot()

    private inline fun <T> readOr(fallback: T, operation: () -> T): T = try {
        operation()
    } catch (failure: android.database.sqlite.SQLiteException) {
        android.util.Log.e("BrowsingHistory", "History database read failed: ${failure.javaClass.simpleName}")
        fallback
    }

    fun page(profileIds: Set<String>, query: String, distinct: Boolean, limit: Int, offset: Int) =
        readOr(emptyList<HistoryEntry>()) { visits.page(profileIds, query, distinct, limit, offset) }

    fun suggestions(profileId: String, query: String, limit: Int) =
        readOr(emptyList<HistoryEntry>()) { visits.suggestions(profileId, query, limit) }

    fun domainCandidate(profileId: String, prefix: String) =
        readOr(emptyList<HistoryEntry>()) { visits.domainCandidate(profileId, prefix) }

    fun latestDocument(profileId: String, url: String) =
        readOr<HistoryEntry?>(null) { visits.latestDocument(profileId, url) }

    fun boundaries(profileIds: Set<String>) =
        readOr(emptyList<HistoryEntry>()) { visits.boundaries(profileIds) }

    fun hasRange(request: HistoryClearRequest) = readOr(false) { visits.hasRange(request) }

    @Synchronized
    fun record(entry: HistoryEntry): HistoryRecordResult {
        if (recordingMode() == HistoryRecordingMode.Disabled) return HistoryRecordResult(false)
        val recorded = visits.record(entry)
        if (recorded) backupRevision.incrementAndGet()
        val now = android.os.SystemClock.elapsedRealtime()
        if (recorded && retentionDays() > 0 && now >= nextExpiryCheck) {
            nextExpiryCheck = now + 60 * 60 * 1000L
            cleanupExecutor.execute {
                if (pruneExpired().committed) CandyTrailRepository.get(appContext).processPendingRedactions(acknowledge = false)
            }
        }
        return HistoryRecordResult(recorded)
    }

    @Synchronized
    fun remove(entries: Collection<HistoryEntry>): HistoryMutationResult {
        if (!recallRepository.deleteEntries(entries) || !constellationRepository.deleteEntries(entries)) {
            return HistoryMutationResult(false, false)
        }
        return commitMutation { visits.deleteEntries(entries) }
    }

    @Synchronized
    fun clearProfiles(
        profileIds: Set<String>,
        trailTabIds: Set<String> = emptySet(),
        recallAlreadyDeleted: Boolean = false,
    ): HistoryMutationResult {
        if ((!recallAlreadyDeleted && !recallRepository.deleteProfiles(profileIds)) ||
            !constellationRepository.deleteProfiles(profileIds)) {
            return HistoryMutationResult(false, false)
        }
        val request = HistoryClearRequest(profileIds, Long.MIN_VALUE, Long.MAX_VALUE)
        return commitMutation { visits.deleteRange(request, trailRedaction(trailTabIds, Long.MIN_VALUE, Long.MAX_VALUE)) }
    }

    @Synchronized
    fun clearRange(
        request: HistoryClearRequest,
        trailTabIds: Set<String> = emptySet(),
    ): HistoryMutationResult {
        if (!recallRepository.deleteRange(request) || !constellationRepository.deleteRange(request)) {
            return HistoryMutationResult(false, false)
        }
        return commitMutation {
            visits.deleteRange(
                request,
                trailRedaction(trailTabIds, request.sinceInclusiveMillis, request.untilExclusiveMillis),
            )
        }
    }

    @Synchronized
    fun clear(): HistoryMutationResult {
        if (!recallRepository.clear() || !constellationRepository.clear()) return HistoryMutationResult(false, false)
        return commitMutation { visits.deleteAll() }
    }

    fun retentionDays(): Int = store.loadHistoryRetentionDays()

    @Synchronized
    fun setRetentionDays(days: Int): Boolean = store.saveHistoryRetentionDays(days)

    @Synchronized
    fun pruneExpired(nowMillis: Long = System.currentTimeMillis()): HistoryMutationResult {
        val cutoff = HistoryRetentionRules.cutoff(retentionDays(), nowMillis)
            ?: return HistoryMutationResult(false, true)
        val request = readOr<HistoryClearRequest?>(null) {
            HistoryClearRequest(regularProfileIds(), Long.MIN_VALUE, cutoff)
        } ?: return HistoryMutationResult(false, false)
        val hasExpired = readOr<Boolean?>(null) { visits.hasRange(request) }
            ?: return HistoryMutationResult(false, false)
        if (!hasExpired) return HistoryMutationResult(false, true)
        val result = clearRange(request, persistentRegularTabIds())
        if (result.committed && result.changed) mainHandler.post { retentionListeners.forEach { it() } }
        return result
    }

    fun refreshBackup(): Boolean = synchronized(backupLock) {
        refreshBackupLocked()
    }

    private fun refreshBackupLocked(): Boolean {
        val revision = backupRevision.get()
        if (savedBackupRevision == revision) return true
        val saved = readOr(false) { store.refreshHistoryBackup() }
        if (saved) savedBackupRevision = revision
        return saved
    }

    private fun commitMutation(delete: () -> Int?): HistoryMutationResult = synchronized(backupLock) {
        // A snapshot writer and a destructive mutation must never race. Ordinary inserts
        // do not acquire this lock; a new visit just leaves the bounded projection dirty.
        if (!readOr(false) { visits.profileIds(); true }) return@synchronized HistoryMutationResult(false, false)
        if (!store.invalidateHistoryBackup()) return@synchronized HistoryMutationResult(false, false)
        savedBackupRevision = -1L
        val changed = delete() ?: return@synchronized HistoryMutationResult(false, false)
        backupRevision.incrementAndGet()
        refreshBackupLocked()
        HistoryMutationResult(changed > 0, true)
    }

    @Synchronized
    fun recordingMode(): HistoryRecordingMode = store.loadHistoryRecordingMode()

    @Synchronized
    fun setRecordingMode(mode: HistoryRecordingMode): Boolean =
        store.saveHistoryRecordingMode(
            mode = mode,
            sessionActive = mode == HistoryRecordingMode.ClearOnExit,
        )

    @Synchronized
    fun beginSession() {
        val clearsOnExit = recordingMode() == HistoryRecordingMode.ClearOnExit
        if (clearsOnExit && store.loadHistorySessionActive()) {
            saveClearedHistoryWithTrailRedaction(
                sessionActive = true,
            )
        } else {
            store.saveHistorySessionActive(clearsOnExit)
        }
    }

    @Synchronized
    fun markForegroundSessionActive() {
        store.saveHistorySessionActive(recordingMode() == HistoryRecordingMode.ClearOnExit)
    }

    fun clearOnExit(): Boolean = clearOnExit(
        isSessionCurrent = { true },
        untilExclusiveMillis = Long.MAX_VALUE,
    )

    fun clearOnExit(
        isSessionCurrent: () -> Boolean,
        untilExclusiveMillis: Long,
    ): Boolean {
        val shouldClear = synchronized(this) {
            recordingMode() == HistoryRecordingMode.ClearOnExit && isSessionCurrent()
        }
        if (!shouldClear) return false
        val recallCleared = if (untilExclusiveMillis == Long.MAX_VALUE) {
            recallRepository.clear()
        } else {
            recallRepository.deleteRange(
                HistoryClearRequest(
                    profileIds = regularProfileIds(),
                    sinceInclusiveMillis = Long.MIN_VALUE,
                    untilExclusiveMillis = untilExclusiveMillis,
                ),
            )
        }
        val constellationsCleared = if (untilExclusiveMillis == Long.MAX_VALUE) {
            constellationRepository.clear()
        } else {
            constellationRepository.deleteRange(
                HistoryClearRequest(
                    profileIds = regularProfileIds(),
                    sinceInclusiveMillis = Long.MIN_VALUE,
                    untilExclusiveMillis = untilExclusiveMillis,
                ),
            )
        }
        if (!recallCleared || !constellationsCleared) return false
        return synchronized(this) {
            val sessionStillCurrent = isSessionCurrent()
            val redaction = trailRedaction(persistentRegularTabIds(), Long.MIN_VALUE, untilExclusiveMillis)
            val result = commitMutation {
                if (sessionStillCurrent) visits.deleteAll(redaction) else visits.deleteRange(
                    HistoryClearRequest(regularProfileIds(), Long.MIN_VALUE, untilExclusiveMillis),
                    redaction,
                )
            }
            result.committed && store.saveHistorySessionActive(
                !sessionStillCurrent && recordingMode() == HistoryRecordingMode.ClearOnExit,
            )
        }
    }

    private fun saveClearedHistoryWithTrailRedaction(sessionActive: Boolean): Boolean {
        if (!recallRepository.clear() || !constellationRepository.clear()) return false
        val redaction = trailRedaction(persistentRegularTabIds(), Long.MIN_VALUE, Long.MAX_VALUE)
        val result = commitMutation { visits.deleteAll(redaction) }
        return result.committed && store.saveHistorySessionActive(sessionActive)
    }

    private fun persistentRegularTabIds(): Set<String> = buildSet {
        store.loadTabs().first.asSequence()
            .filterNot { tab -> tab.isIncognito }
            .mapTo(this, BrowserTab::id)
        SnoozedTabStore(appContext).load().asSequence()
            .map { snoozed -> snoozed.tab.id }
            .forEach(::add)
    }

    private fun regularProfileIds(): Set<String> = buildSet {
        store.loadProfiles().first.mapTo(this, BrowserProfile::id)
        addAll(visits.profileIds())
    }

    private fun trailRedaction(
        tabIds: Set<String>,
        sinceInclusiveMillis: Long,
        untilExclusiveMillis: Long,
    ): PendingCandyTrailRedaction? {
        if (tabIds.isEmpty() || sinceInclusiveMillis >= untilExclusiveMillis) return null
        return PendingCandyTrailRedaction(
            id = UUID.randomUUID().toString(),
            tabIds = tabIds,
            sinceInclusiveMillis = sinceInclusiveMillis,
            untilExclusiveMillis = untilExclusiveMillis,
        )
    }

    companion object {
        @Volatile
        private var instance: BrowsingHistoryRepository? = null

        fun get(context: Context): BrowsingHistoryRepository = instance ?: synchronized(this) {
            instance ?: BrowsingHistoryRepository(context.applicationContext).also { instance = it }
        }
    }
}
