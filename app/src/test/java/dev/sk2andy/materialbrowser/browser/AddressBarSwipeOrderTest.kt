package dev.sk2andy.materialbrowser.browser

import dev.sk2andy.materialbrowser.data.TabAutoSortingRules
import dev.sk2andy.materialbrowser.data.TabStackRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressBarSwipeOrderTest {
    @Test
    fun `recent tabs keep both swipe neighbors while the selected tab moves to the newest end`() {
        val oldest = BrowserTab("oldest", lastAccessedAt = 1L)
        val middle = BrowserTab("middle", lastAccessedAt = 2L)
        val newest = BrowserTab("newest", lastAccessedAt = 3L)
        val order = AddressBarSwipeOrder(listOf(oldest, middle, newest), lastSwipeElapsedRealtime = 0L)

        val selected = middle.copy(lastAccessedAt = 4L)
        val previous = newest.copy(lastAccessedAt = 4L, title = "Updated")
        val active = TabAutoSortingRules.orderedTabs(listOf(oldest, selected, previous), selected.id)
        val targets = TabStackRules.swipeTargets(order.orderedTabs(active), emptyList(), selected.id)

        assertEquals(selected, active.last())
        assertEquals(oldest, targets.previous)
        assertEquals(previous, targets.next)
    }

    @Test
    fun `closed tabs drop out and new tabs follow existing tabs with pins first`() {
        val first = BrowserTab("first", lastAccessedAt = 1L)
        val closed = BrowserTab("closed", lastAccessedAt = 2L)
        val last = BrowserTab("last", lastAccessedAt = 3L)
        val order = AddressBarSwipeOrder(listOf(first, closed, last), lastSwipeElapsedRealtime = 0L)
        val added = BrowserTab("added", lastAccessedAt = 4L)
        val pin = last.copy(isPinned = true)

        assertEquals(listOf(pin, first, added), order.orderedTabs(listOf(pin, added, first)))
    }

    @Test
    fun `order expires exactly ten minutes after the last swipe`() {
        val order = AddressBarSwipeOrder(emptyList(), lastSwipeElapsedRealtime = 12_000L)

        assertFalse(order.isExpired(nowElapsedRealtime = 611_999L))
        assertTrue(order.isExpired(nowElapsedRealtime = 612_000L))
    }
}
