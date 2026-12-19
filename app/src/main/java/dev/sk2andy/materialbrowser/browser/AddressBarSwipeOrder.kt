package dev.sk2andy.materialbrowser.browser

internal class AddressBarSwipeOrder(
    tabs: List<BrowserTab>,
    private val lastSwipeElapsedRealtime: Long,
) {
    private val positions = tabs.withIndex().associate { (index, tab) -> tab.id to index }

    fun isExpired(nowElapsedRealtime: Long): Boolean =
        nowElapsedRealtime - lastSwipeElapsedRealtime >= COOLDOWN_MILLIS

    fun orderedTabs(activeTabs: List<BrowserTab>): List<BrowserTab> = activeTabs.sortedWith(
        compareByDescending<BrowserTab>(BrowserTab::isPinned)
            .thenBy { tab -> positions[tab.id] ?: Int.MAX_VALUE },
    )

    private companion object {
        const val COOLDOWN_MILLIS = 10 * 60 * 1_000L
    }
}
