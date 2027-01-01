package dev.sk2andy.materialbrowser

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import dev.sk2andy.materialbrowser.browser.guest.GuestBubbleGate
import dev.sk2andy.materialbrowser.browser.integration.HistoryActivityContract
import dev.sk2andy.materialbrowser.browser.ProfileProtectionSession
import dev.sk2andy.materialbrowser.data.AppDataTransferLock
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.BrowsingHistoryRepository
import dev.sk2andy.materialbrowser.data.CandyTrailRepository
import dev.sk2andy.materialbrowser.data.HistoryClearRequest
import dev.sk2andy.materialbrowser.data.HistoryEntry
import dev.sk2andy.materialbrowser.data.RecallRepository
import dev.sk2andy.materialbrowser.data.SnoozedTabStore
import dev.sk2andy.materialbrowser.ui.HistoryScreen
import dev.sk2andy.materialbrowser.ui.theme.CandyTheme
import dev.sk2andy.materialbrowser.ui.theme.setCandyContent
import dev.sk2andy.materialbrowser.recall.RecallMatch
import dev.sk2andy.materialbrowser.recall.RecallRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HistoryActivity : ComponentActivity() {
    private val historyRepository by lazy { BrowsingHistoryRepository.get(this) }
    private val candyTrailRepository by lazy { CandyTrailRepository.get(this) }
    private val recallRepository by lazy { RecallRepository.get(this) }
    private var history by mutableStateOf<List<HistoryEntry>>(emptyList())
    private var historyBoundaries by mutableStateOf<List<HistoryEntry>>(emptyList())
    private var extraRecallEntries by mutableStateOf<List<HistoryEntry>>(emptyList())
    private var hasMoreHistory by mutableStateOf(false)
    private var loadingHistory = false
    private var historyRequestId = 0
    private val retentionListener: () -> Unit = { if (!isFinishing) reloadHistoryPage() }
    private var queryText = ""
    private var queryProfiles = emptySet<String>()
    private var distinctHistory = false
    private var nextOffset = 0
    private var recallMatches by mutableStateOf<List<RecallMatch>>(emptyList())
    private var recallRequestId = 0
    private val clearRequests = mutableListOf<HistoryClearRequest>()
    private val mutationBackBlocker = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = Unit
    }
    private var isMutationInProgress = false
        set(value) {
            field = value
            mutationBackBlocker.isEnabled = value
        }
    private var hasHistoryMutations = false
    private var isFullImmersiveModeEnabled = false
    private var accessibleProfileIds: Set<String> = emptySet()

    override fun onCreate(savedInstanceState: Bundle?) {
        BrowsingHistoryLifecycle.install(application)
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, mutationBackBlocker)
        if (GuestBubbleGate.redirectIfLocked(this)) return
        if (AppDataTransferLock.isActive(this)) {
            finish()
            return
        }
        enableEdgeToEdge()
        val store = BrowserSessionStore(this)
        isFullImmersiveModeEnabled = store.loadFullImmersiveModeEnabled()
        applyFullImmersiveMode(isFullImmersiveModeEnabled)
        val (storedProfiles, storedActiveProfileId) = store.loadProfiles()
        val configuredProfiles = if (store.loadProfilesEnabled()) {
            storedProfiles
        } else {
            storedProfiles.take(1)
        }
        val profiles = configuredProfiles.filter { profile ->
            profile.protection == null || ProfileProtectionSession.isUnlocked(profile.id)
        }
        if (profiles.isEmpty()) {
            finish()
            return
        }
        historyRepository.addRetentionListener(retentionListener)
        setCandyRecentsScreenshotEnabled(profiles.none { profile -> profile.protection != null })
        accessibleProfileIds = profiles.mapTo(hashSetOf()) { profile -> profile.id }
        val activeProfileId = storedActiveProfileId.takeIf { candidate ->
            profiles.any { profile -> profile.id == candidate }
        } ?: profiles.first().id
        clearRequests += HistoryActivityContract.clearRequestsFrom(savedInstanceState)
        publishHistoryResult()
        queryProfiles = setOf(activeProfileId)
        reloadHistoryPage()
        val appearanceSettings = store.loadAppearanceSettings()
        val recallEnabled = store.loadRecallEnabled()

        setCandyContent(animationsEnabled = appearanceSettings.animationsEnabled) {
            val appearanceDark = appearanceSettings.usesDarkColors(isSystemInDarkTheme())
            SideEffect { applyAppearanceSystemBars(appearanceDark) }
            CandyTheme(settings = appearanceSettings) {
                HistoryScreen(
                    profiles = profiles,
                    activeProfileId = activeProfileId,
                    history = (history + extraRecallEntries).distinctBy(dev.sk2andy.materialbrowser.data.BrowsingHistoryRules::entryKey),
                    historyBoundaries = historyBoundaries,
                    hasMoreHistory = hasMoreHistory,
                    onLoadMoreHistory = { loadHistoryPage(reset = false) },
                    onHistoryCriteriaChanged = { query, profileIds, distinct ->
                        if (query != queryText || profileIds != queryProfiles || distinct != distinctHistory) {
                            queryText = query
                            queryProfiles = profileIds.intersect(accessibleProfileIds)
                            distinctHistory = distinct
                            extraRecallEntries = emptyList()
                            reloadHistoryPage()
                        }
                    },
                    hasMatchingRange = historyRepository::hasRange,
                    recallMatches = recallMatches,
                    onRecallCriteriaChanged = { query, profileIds ->
                        val requestId = ++recallRequestId
                        val recallQuery = RecallRules.historyQuery(query)
                        if (!recallEnabled || recallQuery == null) {
                            recallMatches = emptyList()
                            extraRecallEntries = emptyList()
                        } else {
                            recallMatches = emptyList()
                            recallRepository.search(
                                profileIds = profileIds,
                                query = recallQuery,
                                limit = RecallRules.MAX_HISTORY_RESULTS,
                            ) { matches ->
                                if (requestId == recallRequestId && !isFinishing) {
                                    recallMatches = matches
                                    lifecycleScope.launch {
                                        val related = withContext(Dispatchers.IO) {
                                            matches.mapNotNull { match ->
                                                historyRepository.latestDocument(match.profileId, match.url)
                                            }
                                        }
                                        if (requestId == recallRequestId && !isFinishing) extraRecallEntries = related
                                    }
                                }
                            }
                        }
                    },
                    onDeleteEntries = deleteEntries@{ entries ->
                        if (isMutationInProgress) return@deleteEntries
                        isMutationInProgress = true
                        lifecycleScope.launch {
                            try {
                                val mutation = withContext(Dispatchers.IO) {
                                    historyRepository.remove(entries)
                                }
                                reloadHistoryPage()
                                if (!mutation.committed) {
                                    Toast.makeText(
                                        this@HistoryActivity,
                                        R.string.history_clear_failed,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } else {
                                    hasHistoryMutations = hasHistoryMutations || mutation.changed
                                    publishHistoryResult()
                                    val deletedKeys = entries.mapNotNullTo(hashSetOf()) { entry ->
                                        RecallRules.canonicalUrl(entry.url)?.let { url ->
                                            "${entry.profileId}\u0000$url"
                                        }
                                    }
                                    extraRecallEntries = emptyList()
                                    recallMatches = recallMatches.filterNot { match ->
                                        "${match.profileId}\u0000${match.url}" in deletedKeys
                                    }
                                }
                            } finally {
                                isMutationInProgress = false
                            }
                        }
                    },
                    onClearHistory = clearHistory@{ request ->
                        if (isMutationInProgress) return@clearHistory
                        isMutationInProgress = true
                        val trailTabIds = persistentTrailTabs().asSequence()
                            .filterNot { tab -> tab.isIncognito }
                            .filter { tab -> tab.profileId in request.profileIds }
                            .mapTo(linkedSetOf()) { tab -> tab.id }
                        lifecycleScope.launch {
                            try {
                                val mutation = withContext(Dispatchers.IO) {
                                    historyRepository.clearRange(request, trailTabIds)
                                }
                                reloadHistoryPage()
                                if (!mutation.committed) {
                                    Toast.makeText(
                                        this@HistoryActivity,
                                        R.string.history_clear_failed,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } else if (mutation.changed) {
                                    hasHistoryMutations = true
                                    clearRequests += request
                                    candyTrailRepository.processPendingRedactions()
                                    setResult(
                                        Activity.RESULT_OK,
                                        HistoryActivityContract.resultIntent(
                                            clearRequests = clearRequests,
                                        ),
                                    )
                                }
                                if (mutation.committed) {
                                    extraRecallEntries = emptyList()
                                    recallMatches = recallMatches.filterNot { match ->
                                        match.profileId in request.profileIds &&
                                            match.visitedAt >= request.sinceInclusiveMillis &&
                                            match.visitedAt < request.untilExclusiveMillis
                                    }
                                }
                            } finally {
                                isMutationInProgress = false
                            }
                        }
                    },
                    onOpenEntry = { entry ->
                        if (!isMutationInProgress) {
                            setResult(
                                Activity.RESULT_OK,
                                HistoryActivityContract.resultIntent(entry, clearRequests),
                            )
                            finish()
                        }
                    },
                    onBack = {
                        if (!isMutationInProgress) finishWithResult()
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        historyRepository.removeRetentionListener(retentionListener)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullImmersiveMode(isFullImmersiveModeEnabled)
    }

    override fun onResume() {
        super.onResume()
        val currentAccessibleProfileIds = BrowserSessionStore(this).let { store ->
            val (storedProfiles) = store.loadProfiles()
            val configuredProfiles = if (store.loadProfilesEnabled()) {
                storedProfiles
            } else {
                storedProfiles.take(1)
            }
            configuredProfiles.asSequence()
                .filter { profile ->
                    profile.protection == null || ProfileProtectionSession.isUnlocked(profile.id)
                }
                .mapTo(hashSetOf()) { profile -> profile.id }
        }
        if (currentAccessibleProfileIds != accessibleProfileIds) {
            recreate()
            return
        }
        reloadHistoryPage()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        HistoryActivityContract.saveClearRequests(outState, clearRequests)
        super.onSaveInstanceState(outState)
    }

    private fun persistentTrailTabs() = buildList {
        addAll(BrowserSessionStore(this@HistoryActivity).loadTabs().first)
        addAll(SnoozedTabStore(this@HistoryActivity).load().map { snoozed -> snoozed.tab })
    }.distinctBy { tab -> tab.id }

    private fun reloadHistoryPage() = loadHistoryPage(reset = true)

    private fun loadHistoryPage(reset: Boolean) {
        if (queryProfiles.isEmpty() || (!reset && (loadingHistory || !hasMoreHistory))) return
        val requestId = if (reset) ++historyRequestId else historyRequestId
        val selected = queryProfiles
        val query = queryText
        val accessible = accessibleProfileIds
        val distinct = distinctHistory
        val offset = if (reset) 0 else nextOffset
        if (reset) {
            history = emptyList()
            nextOffset = 0
            hasMoreHistory = false
        }
        loadingHistory = true
        lifecycleScope.launch {
            val (page, boundaries) = withContext(Dispatchers.IO) {
                historyRepository.page(selected, query, distinct, HISTORY_PAGE_SIZE + 1, offset) to
                    if (reset) historyRepository.boundaries(accessible) else emptyList()
            }
            if (requestId != historyRequestId || isFinishing) return@launch
            val rows = page.take(HISTORY_PAGE_SIZE)
            history = if (reset) rows else (history + rows).distinctBy(dev.sk2andy.materialbrowser.data.BrowsingHistoryRules::entryKey)
            if (reset) historyBoundaries = boundaries
            nextOffset = offset + rows.size
            hasMoreHistory = page.size > HISTORY_PAGE_SIZE
            loadingHistory = false
        }
    }

    private companion object {
        const val HISTORY_PAGE_SIZE = 100
    }

    private fun finishWithResult() {
        publishHistoryResult()
        finish()
    }

    private fun publishHistoryResult() {
        if (hasHistoryMutations || clearRequests.isNotEmpty()) {
            setResult(
                Activity.RESULT_OK,
                HistoryActivityContract.resultIntent(clearRequests = clearRequests),
            )
        }
    }
}
