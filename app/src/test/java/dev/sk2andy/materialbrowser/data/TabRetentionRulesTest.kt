package dev.sk2andy.materialbrowser.data

import dev.sk2andy.materialbrowser.browser.BrowserTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabRetentionRulesTest {
    private val now = 3_000_000_000L

    @Test
    fun neverExpiresNothing() {
        assertTrue(expired(InactiveTabLifetime.Never, oldTab()).isEmpty())
    }

    @Test
    fun immediateClosesEveryTabOnBackground() {
        val selected = tab("selected", now)
        val private = oldTab("private").copy(isIncognito = true)
        val pinned = oldTab("pinned").copy(isPinned = true)

        assertEquals(
            setOf(selected.id, private.id, pinned.id),
            TabRetentionRules.tabIdsToCloseOnBackground(
                tabs = listOf(selected, private, pinned),
                lifetime = InactiveTabLifetime.Immediately,
            ),
        )
    }

    @Test
    fun whenAppClosesKeepsTabsOnBackgroundAndClosesThemOnTaskRemoval() {
        val tabs = listOf(tab("selected", now), oldTab("old"))

        assertTrue(
            TabRetentionRules.tabIdsToCloseOnBackground(
                tabs = tabs,
                lifetime = InactiveTabLifetime.WhenAppCloses,
            ).isEmpty(),
        )
        assertEquals(
            tabs.mapTo(linkedSetOf(), BrowserTab::id),
            TabRetentionRules.tabIdsToCloseOnTaskRemoval(
                tabs = tabs,
                lifetime = InactiveTabLifetime.WhenAppCloses,
            ),
        )
    }

    @Test
    fun timedLifetimeDoesNotCloseTabsOnBackgroundOrTaskRemoval() {
        assertTrue(
            TabRetentionRules.tabIdsToCloseOnBackground(
                tabs = listOf(oldTab()),
                lifetime = InactiveTabLifetime.SixHours,
            ).isEmpty(),
        )
        assertTrue(
            TabRetentionRules.tabIdsToCloseOnTaskRemoval(
                tabs = listOf(oldTab()),
                lifetime = InactiveTabLifetime.SixHours,
            ).isEmpty(),
        )
    }

    @Test
    fun exactBoundaryRemainsAndOneMillisecondOlderExpires() {
        val boundary = tab("boundary", now - InactiveTabLifetime.SixHours.maxAgeMillis!!)
        val expired = tab("expired", boundary.lastAccessedAt - 1)

        assertEquals(setOf("expired"), expired(InactiveTabLifetime.SixHours, boundary, expired))
    }

    @Test
    fun selectedTabNeverExpires() {
        val selected = oldTab("selected")
        val other = oldTab("other")

        assertEquals(
            setOf("other"),
            TabRetentionRules.expiredTabIds(
                tabs = listOf(selected, other),
                selectedTabId = selected.id,
                lifetime = InactiveTabLifetime.SixHours,
                nowMillis = now,
            ),
        )
    }

    @Test
    fun invalidSelectionProtectsFreshestTab() {
        val older = oldTab("older")
        val fresher = tab("fresher", older.lastAccessedAt + 1)

        assertEquals(
            setOf("older"),
            TabRetentionRules.expiredTabIds(
                tabs = listOf(older, fresher),
                selectedTabId = "missing",
                lifetime = InactiveTabLifetime.SixHours,
                nowMillis = now,
            ),
        )
    }

    @Test
    fun pinnedInactiveTabNeverExpires() {
        val pinned = oldTab("pinned").copy(isPinned = true)
        val regular = oldTab("regular")

        assertEquals(
            setOf("regular"),
            expired(InactiveTabLifetime.SixHours, pinned, regular),
        )
    }

    @Test
    fun `short lifetimes preserve expiry boundaries and protected tabs`() {
        mapOf(
            "30_minutes" to 1_800_000L,
            "1_hour" to 3_600_000L,
            "2_hours" to 7_200_000L,
        ).forEach { (wireValue, duration) ->
            val lifetime = InactiveTabLifetime.fromWireValue(wireValue)
            val cutoff = now - duration
            val tabs = listOf(
                tab("selected", cutoff - 1),
                tab("expired", cutoff - 1),
                tab("private", cutoff - 1).copy(isIncognito = true),
                tab("boundary", cutoff),
                tab("recent", cutoff + 1),
                tab("pinned", cutoff - 1).copy(isPinned = true),
                tab("unknown", 0L),
            )
            assertEquals(
                wireValue,
                setOf("expired", "private"),
                TabRetentionRules.expiredTabIds(tabs, "selected", lifetime, now),
            )
            assertTrue(TabRetentionRules.expiredTabIds(tabs.take(1), "selected", lifetime, now).isEmpty())
            assertTrue(TabRetentionRules.tabIdsToCloseOnBackground(tabs, lifetime).isEmpty())
            assertTrue(TabRetentionRules.tabIdsToCloseOnTaskRemoval(tabs, lifetime).isEmpty())
            assertEquals(
                setOf("older"),
                TabRetentionRules.expiredTabIds(
                    listOf(tab("older", cutoff - 2), tab("freshest", cutoff - 1)),
                    "missing",
                    lifetime,
                    now,
                ),
            )
        }
    }

    @Test
    fun `last active tab expires only after explicit background interval`() {
        val selected = oldTab("active").copy(url = "https://example.test/active")
        val background = TabRetentionRules.BackgroundSelection(selected.id, selected.profileId, 5_000L)
        fun close(
            elapsed: Long,
            timeout: Int = 1,
            tab: BrowserTab = selected,
            isProtected: Boolean = false,
            snapshot: TabRetentionRules.BackgroundSelection? = background,
        ) = TabRetentionRules.lastActiveTabToClose(snapshot, tab, timeout, elapsed, isProtected)

        assertTrue(close(64_999L).isEmpty())
        assertEquals(setOf(selected.id), close(65_000L))
        assertTrue(close(65_000L, timeout = 5).isEmpty())
        assertEquals(setOf(selected.id), close(305_000L, timeout = 5))
        assertTrue(close(65_000L, timeout = 0).isEmpty())
        assertTrue(close(65_000L, timeout = 2).isEmpty())
        assertTrue(close(65_000L, snapshot = null).isEmpty())
        assertTrue(close(65_000L, isProtected = true).isEmpty())
        assertTrue(close(65_000L, tab = selected.copy(isPinned = true)).isEmpty())
        assertTrue(close(65_000L, tab = selected.copy(id = "changed")).isEmpty())
        assertTrue(close(65_000L, tab = selected.copy(profileId = "changed")).isEmpty())
        assertTrue(close(65_000L, tab = tab("active", now)).isEmpty())
        assertTrue(close(4_999L).isEmpty())
        assertTrue(close(65_000L, snapshot = background.copy(startedAtElapsedRealtime = -1)).isEmpty())
        assertEquals(setOf(selected.id), close(65_000L, tab = selected.copy(isIncognito = true)))
    }

    private fun expired(lifetime: InactiveTabLifetime, vararg tabs: BrowserTab): Set<String> =
        TabRetentionRules.expiredTabIds(
            tabs = listOf(tab("selected", now)) + tabs,
            selectedTabId = "selected",
            lifetime = lifetime,
            nowMillis = now,
        )

    private fun oldTab(id: String = "old") = tab(id, now - 100_000_000L)

    private fun tab(id: String, lastAccessedAt: Long) = BrowserTab(
        id = id,
        lastAccessedAt = lastAccessedAt,
    )
}
