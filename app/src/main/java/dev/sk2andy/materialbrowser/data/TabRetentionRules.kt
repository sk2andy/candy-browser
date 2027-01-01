package dev.sk2andy.materialbrowser.data

import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.isFreshBlankTab

internal object TabRetentionRules {
    // Zero disables this independent, process-background-only timer.
    val lastActiveTabTimeoutChoices = listOf(0, 1, 5, 15, 30, 60, 120, 360, 1_440, 4_320, 10_080, 43_200)

    fun normalizeLastActiveTabTimeout(minutes: Int): Int =
        minutes.takeIf(lastActiveTabTimeoutChoices::contains) ?: 0

    data class BackgroundSelection(
        val tabId: String,
        val profileId: String,
        val startedAtElapsedRealtime: Long,
    )

    fun lastActiveTabToClose(
        background: BackgroundSelection?,
        selected: BrowserTab,
        timeoutMinutes: Int,
        nowElapsedRealtime: Long,
        isProtected: Boolean,
    ): Set<String> {
        val timeout = normalizeLastActiveTabTimeout(timeoutMinutes)
        if (background == null || timeout == 0 || isProtected || !TabDeletionRules.canDelete(selected) ||
            selected.isFreshBlankTab || background.tabId != selected.id ||
            background.profileId != selected.profileId || background.startedAtElapsedRealtime < 0 ||
            nowElapsedRealtime < background.startedAtElapsedRealtime ||
            nowElapsedRealtime - background.startedAtElapsedRealtime < timeout * 60_000L
        ) return emptySet()
        return setOf(selected.id)
    }

    fun tabIdsToCloseOnBackground(
        tabs: List<BrowserTab>,
        lifetime: InactiveTabLifetime,
    ): Set<String> {
        if (lifetime != InactiveTabLifetime.Immediately) return emptySet()
        return tabs.asSequence()
            .mapTo(linkedSetOf(), BrowserTab::id)
    }

    fun tabIdsToCloseOnTaskRemoval(
        tabs: List<BrowserTab>,
        lifetime: InactiveTabLifetime,
    ): Set<String> {
        if (
            lifetime != InactiveTabLifetime.Immediately &&
            lifetime != InactiveTabLifetime.WhenAppCloses
        ) {
            return emptySet()
        }
        return tabs.asSequence()
            .mapTo(linkedSetOf(), BrowserTab::id)
    }

    fun expiredTabIds(
        tabs: List<BrowserTab>,
        selectedTabId: String?,
        lifetime: InactiveTabLifetime,
        nowMillis: Long,
    ): Set<String> {
        val maxAgeMillis = lifetime.maxAgeMillis ?: return emptySet()
        if (tabs.size <= 1) return emptySet()
        val protectedTabId = selectedTabId
            ?.takeIf { selected -> tabs.any { it.id == selected } }
            ?: tabs.maxByOrNull(BrowserTab::lastAccessedAt)?.id
        val cutoff = nowMillis - maxAgeMillis
        return tabs.asSequence()
            .filter { it.id != protectedTabId }
            .filter(TabDeletionRules::canDelete)
            .filter { it.lastAccessedAt > 0L && it.lastAccessedAt < cutoff }
            .map(BrowserTab::id)
            .toSet()
    }
}
