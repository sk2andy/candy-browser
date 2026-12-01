package dev.sk2andy.materialbrowser.browser.gecko

import dev.sk2andy.materialbrowser.browser.CandyTrailHistorySnapshot

internal data class GeckoCandyTrailHistoryEvent(
    val tabId: String,
    val snapshot: CandyTrailHistorySnapshot,
    val title: String,
)

internal fun interface GeckoCandyTrailHistoryEventSink {
    fun onHistoryEvent(
        session: AndroidBrowserEngineSessionPort,
        event: GeckoCandyTrailHistoryEvent,
    )
}

internal class GeckoCandyTrailHistoryTracker(
    private val tabId: String,
    private val eventSink: (GeckoCandyTrailHistoryEvent) -> Unit,
) {
    private var previous: GeckoBrowserHistoryState? = null

    fun onHistoryStateChanged(state: GeckoBrowserHistoryState) {
        publish(state, skipUnchanged = false)
    }

    /** A fallback observation must not turn the same visit into a second history event. */
    fun onHistoryCheckpoint(state: GeckoBrowserHistoryState) {
        publish(state, skipUnchanged = true)
    }

    private fun publish(state: GeckoBrowserHistoryState, skipUnchanged: Boolean) {
        if (state.currentIndex !in state.urls.indices) return
        val earlier = previous
        val unchanged = earlier != null &&
            earlier.urls == state.urls && earlier.currentIndex == state.currentIndex
        if (skipUnchanged && unchanged) return
        val stableState = state.copy(urls = state.urls.toList())
        previous = stableState
        eventSink(
            GeckoCandyTrailHistoryEvent(
                tabId = tabId,
                snapshot = CandyTrailHistorySnapshot(
                    urls = stableState.urls,
                    currentIndex = stableState.currentIndex,
                    isReload = unchanged,
                ),
                title = stableState.currentTitle.orEmpty(),
            ),
        )
    }
}
