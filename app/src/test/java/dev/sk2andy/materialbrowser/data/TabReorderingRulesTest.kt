package dev.sk2andy.materialbrowser.data

import dev.sk2andy.materialbrowser.browser.BrowserTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabReorderingRulesTest {
    @Test
    fun `tab needs a sibling in its pin group to move`() {
        assertFalse(TabReorderingRules.canMove(listOf(tab("pin", true), tab("regular")), "pin"))
        assertFalse(TabReorderingRules.canMove(listOf(tab("pin", true), tab("regular")), "regular"))
        assertTrue(
            TabReorderingRules.canMove(
                listOf(tab("pin", true), tab("regular-a"), tab("regular-b")),
                "regular-a",
            ),
        )
    }

    @Test
    fun `pinned tab can move within pinned group`() {
        val tabs = listOf(tab("pin-a", true), tab("pin-b", true), tab("regular"))

        val reordered = TabReorderingRules.move(tabs, "pin-b", 0)

        assertEquals(listOf("pin-b", "pin-a", "regular"), reordered.map(BrowserTab::id))
    }

    @Test
    fun `pinned tab cannot move into regular group`() {
        val tabs = listOf(tab("pin-a", true), tab("pin-b", true), tab("regular"))

        val reordered = TabReorderingRules.move(tabs, "pin-a", 2)

        assertEquals(listOf("pin-b", "pin-a", "regular"), reordered.map(BrowserTab::id))
    }

    @Test
    fun `regular tab cannot move into pinned group`() {
        val tabs = listOf(tab("pin", true), tab("regular-a"), tab("regular-b"))

        val reordered = TabReorderingRules.move(tabs, "regular-b", 0)

        assertEquals(listOf("pin", "regular-b", "regular-a"), reordered.map(BrowserTab::id))
    }

    @Test
    fun `regular tab can move to end of regular group`() {
        val tabs = listOf(tab("pin", true), tab("regular-a"), tab("regular-b"))

        val reordered = TabReorderingRules.move(tabs, "regular-a", Int.MAX_VALUE)

        assertEquals(listOf("pin", "regular-b", "regular-a"), reordered.map(BrowserTab::id))
    }

    @Test
    fun `unknown tab leaves order unchanged`() {
        val tabs = listOf(tab("one"), tab("two"))

        assertEquals(tabs, TabReorderingRules.move(tabs, "missing", 0))
    }

    @Test
    fun `new tab is inserted immediately after a valid opener`() {
        val tabs = listOf(tab("a"), tab("source"), tab("b"))
        assertEquals(2, TabReorderingRules.insertionIndexAfterOpener(tabs, tab("new"), "source"))
        assertEquals(1, TabReorderingRules.insertionIndexAfterOpener(tabs, tab("new"), "a"))
        assertEquals(3, TabReorderingRules.insertionIndexAfterOpener(tabs, tab("new"), "b"))
    }

    @Test
    fun `pinned opener keeps new unpinned tab outside pinned section`() {
        val tabs = listOf(tab("pin-a", true), tab("pin-b", true), tab("regular"))
        assertEquals(2, TabReorderingRules.insertionIndexAfterOpener(tabs, tab("new"), "pin-a"))
    }

    @Test
    fun `missing or incompatible opener falls back to append`() {
        val tabs = listOf(tab("source"), tab("other"))
        assertEquals(2, TabReorderingRules.insertionIndexAfterOpener(tabs, tab("new"), "missing"))
        assertEquals(2, TabReorderingRules.insertionIndexAfterOpener(tabs, tab("new").copy(profileId = "work"), "source"))
        assertEquals(2, TabReorderingRules.insertionIndexAfterOpener(tabs, tab("new").copy(isIncognito = true), "source"))
    }

    private fun tab(id: String, pinned: Boolean = false) = BrowserTab(
        id = id,
        lastAccessedAt = 1L,
        isPinned = pinned,
    )
}
