package dev.sk2andy.materialbrowser.data

import dev.sk2andy.materialbrowser.browser.BrowserTab
import dev.sk2andy.materialbrowser.browser.DEFAULT_PROFILE_ID
import dev.sk2andy.materialbrowser.browser.TabStack
import dev.sk2andy.materialbrowser.browser.TabStackColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TabStackRulesTest {
    private val tabs = listOf(
        BrowserTab(id = "one", lastAccessedAt = 1L),
        BrowserTab(id = "two", lastAccessedAt = 2L),
        BrowserTab(id = "work", lastAccessedAt = 3L, profileId = "work"),
        BrowserTab(id = "private", lastAccessedAt = 4L, isIncognito = true),
        BrowserTab(id = "three", lastAccessedAt = 5L),
        BrowserTab(id = "four", lastAccessedAt = 6L),
    )

    @Test
    fun `horizontal swipe follows stack order without leaking to adjacent tabs`() {
        val active = tabs.filter { it.profileId == DEFAULT_PROFILE_ID && !it.isIncognito }
        val stacks = listOf(stack(tabIds = listOf("three", "one", "four")))
        val middle = TabStackRules.swipeTargets(active, stacks, "one")

        assertEquals("three", middle.forDragDirection(1)?.id)
        assertEquals("four", middle.forDragDirection(-1)?.id)
        assertNull(middle.forDragDirection(0))
        assertNull(TabStackRules.swipeTargets(active, stacks, "three").forDragDirection(1))
        assertNull(TabStackRules.swipeTargets(active, stacks, "four").forDragDirection(-1))
    }

    @Test
    fun `horizontal swipe from ungrouped tab keeps active tab order`() {
        val active = tabs.filter { it.profileId == DEFAULT_PROFILE_ID && !it.isIncognito }
        val stacks = listOf(stack(tabIds = listOf("one", "four")))
        val targets = TabStackRules.swipeTargets(active, stacks, "two")

        assertEquals("one", targets.forDragDirection(1)?.id)
        assertEquals("three", targets.forDragDirection(-1)?.id)
        assertEquals(TabStackRules.SwipeTargets(), TabStackRules.swipeTargets(active, stacks, "missing"))
    }

    @Test
    fun `new tabs inherit only when enabled and source belongs to a stack`() {
        val existing = listOf(stack(tabIds = listOf("one", "two")))
        assertEquals(existing, TabStackRules.inheritForNewTab(existing, tabs, "one", "three", false))
        assertEquals(existing, TabStackRules.inheritForNewTab(existing, tabs, "four", "three", true))
        assertEquals(existing, TabStackRules.inheritForNewTab(existing, tabs, "missing", "three", true))
        val result = TabStackRules.inheritForNewTab(existing, tabs, "one", "three", true)
        assertEquals(listOf("one", "two", "three"), result.single().tabIds)
        assertEquals(result, TabStackRules.inheritForNewTab(result, tabs, "one", "three", true))
    }

    @Test
    fun `adjacent inheritance changes only the successful member insertion order`() {
        val original = stack(tabIds = listOf("two", "one", "four"), previewTabId = "four", collapsedAnchorTabId = "two")
        val existing = listOf(original)
        val inherited = TabStackRules.inheritForNewTab(
            existing, tabs, "one", "three", enabled = true, placeNextToSource = true,
        )
        assertEquals(original.copy(tabIds = listOf("two", "one", "three", "four")), inherited.single())
        assertEquals(existing, TabStackRules.inheritForNewTab(
            existing, tabs, "one", "three", enabled = false, placeNextToSource = true,
        ))
        assertEquals(existing, TabStackRules.inheritForNewTab(
            existing, tabs, "one", "private", enabled = true, placeNextToSource = true,
        ))
    }

    @Test
    fun `automatic inheritance preserves profile privacy and pin boundaries`() {
        val existing = listOf(stack(tabIds = listOf("one", "two")))
        for (id in listOf("work", "private", "missing")) {
            assertEquals(existing, TabStackRules.inheritForNewTab(existing, tabs, "one", id, true))
        }
        val pinnedTabs = tabs.map { if (it.id == "three") it.copy(isPinned = true) else it }
        assertEquals(existing, TabStackRules.inheritForNewTab(existing, pinnedTabs, "one", "three", true))
        val privateTabs = tabs.map { it.copy(isIncognito = true) }
        assertEquals(listOf("one", "two", "three"),
            TabStackRules.inheritForNewTab(existing, privateTabs, "one", "three", true).single().tabIds)
    }

    @Test
    fun `automatic stack groups only an ungrouped opener and linked tab`() {
        val existing = listOf(stack(tabIds = listOf("one", "two"), previewTabId = "one", collapsedAnchorTabId = "one"))
        val result = TabStackRules.createForNewLinkedTab(existing, tabs, "three", "four", "linked", "site.example")

        assertEquals(existing.single(), result.first())
        assertEquals(listOf("three", "four"), result.last().tabIds)
        assertEquals("three", result.last().previewTabId)
        assertEquals("site.example", result.last().name)
        assertEquals(result, TabStackRules.createForNewLinkedTab(result, tabs, "three", "four", "again", "site"))
        assertEquals(existing, TabStackRules.createForNewLinkedTab(existing, tabs, "one", "three", "new", "site"))
        assertEquals(existing, TabStackRules.createForNewLinkedTab(existing, tabs, "three", "two", "new", "site"))
    }

    @Test
    fun `automatic linked stacks ignore stale tabs and preserve privacy profile and pin boundaries`() {
        fun create(source: String, child: String, candidates: List<BrowserTab> = tabs): List<TabStack> =
            TabStackRules.createForNewLinkedTab(emptyList(), candidates, source, child, "new", "site")

        for (id in listOf("one", "missing", "work", "private")) assertEquals(emptyList<TabStack>(), create("one", id))
        assertEquals(emptyList<TabStack>(), create("missing", "two"))
        val pinned = tabs.map { if (it.id == "one") it.copy(isPinned = true) else it }
        assertEquals(emptyList<TabStack>(), create("one", "two", pinned))
        val matchedPrivate = tabs.map { it.copy(isIncognito = true) }
        assertEquals(listOf("one", "two"), create("one", "two", matchedPrivate).single().tabIds)
        assertEquals(emptyList<TabStack>(), TabStackRules.persistent(create("one", "two", matchedPrivate), matchedPrivate))
    }

    @Test
    fun `automatic linked stack leaves both tabs alone at the stack limit`() {
        val members = List(TabStackRules.MAX_STACKS * 2) { index -> BrowserTab(id = "member-$index", lastAccessedAt = 0L) }
        val existing = members.chunked(2).mapIndexed { index, pair ->
            stack(id = "stack-$index", tabIds = pair.map(BrowserTab::id))
        }
        assertEquals(existing, TabStackRules.createForNewLinkedTab(existing, tabs + members, "one", "two", "new", "site"))
    }

    @Test
    fun `create normalizes name and moves tab out of previous stack`() {
        val existing = stack(id = "old", tabIds = listOf("one", "two"))

        val result = TabStackRules.create(
            stacks = listOf(existing),
            tabs = tabs,
            tabIds = listOf("one", "two"),
            stackId = "new",
            name = "  Shopping   ideas  ",
            color = TabStackColor.Cherry,
        )!!

        assertEquals(1, result.size)
        assertEquals("Shopping ideas", result.single().name)
    }

    @Test
    fun `add rejects profile and privacy boundary crossings`() {
        val regularStack = stack(tabIds = listOf("one", "two"))

        assertNull(TabStackRules.addTab(listOf(regularStack), tabs, "work", regularStack.id))
        assertNull(TabStackRules.addTab(listOf(regularStack), tabs, "private", regularStack.id))
    }

    @Test
    fun `sanitizing drops missing duplicate and mixed privacy members`() {
        val result = TabStackRules.sanitized(
            stacks = listOf(
                stack(id = "first", tabIds = listOf("one", "two", "private", "missing")),
                stack(id = "second", tabIds = listOf("one", "two")),
            ),
            tabs = tabs,
        )

        assertEquals(listOf("one", "two"), result.single().tabIds)
    }

    @Test
    fun `collapsed stack keeps trigger identity while cover remains configured`() {
        val stack = stack(
            tabIds = listOf("one", "two"),
            previewTabId = "one",
            collapsedAnchorTabId = "two",
            isCollapsed = true,
        )

        val visible = TabStackRules.visibleTabs(tabs.take(2), listOf(stack))

        assertEquals(listOf("two"), visible.map(BrowserTab::id))
        assertEquals("one", stack.previewTabId)
        assertEquals(
            "two",
            TabStackRules.visibleTabId("one", tabs.take(2), listOf(stack)),
        )
    }

    @Test
    fun `collapse stores trigger as anchor and expand retains it`() {
        val stack = stack(tabIds = listOf("one", "two"))

        val collapsed = TabStackRules.toggleCollapsed(
            stacks = listOf(stack),
            stackId = stack.id,
            triggerTabId = "two",
        )!!.single()
        val expanded = TabStackRules.toggleCollapsed(
            stacks = listOf(collapsed),
            stackId = stack.id,
            triggerTabId = "one",
        )!!.single()

        assertEquals(true, collapsed.isCollapsed)
        assertEquals("two", collapsed.collapsedAnchorTabId)
        assertEquals(false, expanded.isCollapsed)
        assertEquals("two", expanded.collapsedAnchorTabId)
        assertNull(
            TabStackRules.toggleCollapsed(
                stacks = listOf(stack),
                stackId = stack.id,
                triggerTabId = "three",
            ),
        )
    }

    @Test
    fun `expanded stack keeps flat tab order`() {
        val stack = stack(tabIds = listOf("two", "one"))

        val visible = TabStackRules.visibleTabs(tabs.take(3), listOf(stack))

        assertEquals(listOf("one", "two", "work"), visible.map(BrowserTab::id))
    }

    @Test
    fun `persistent stacks reject private membership without leaking metadata`() {
        val mixed = stack(tabIds = listOf("one", "private"))

        assertEquals(emptyList<TabStack>(), TabStackRules.persistent(listOf(mixed), tabs))
    }

    @Test
    fun `update keeps identity and collapse while deselected members become unstacked`() {
        val original = stack(
            id = "research",
            tabIds = listOf("one", "two", "three", "four"),
            isCollapsed = true,
        )

        val result = TabStackRules.update(
            stacks = listOf(original),
            tabs = tabs,
            stackId = original.id,
            tabIds = listOf("one", "two"),
            name = "Edited",
            color = TabStackColor.Blueberry,
        )!!

        assertEquals("research", result.single().id)
        assertEquals(listOf("one", "two"), result.single().tabIds)
        assertEquals("Edited", result.single().name)
        assertEquals(TabStackColor.Blueberry, result.single().color)
        assertEquals(true, result.single().isCollapsed)
    }

    @Test
    fun `create rejects a new stack at the stack limit`() {
        val existing = List(TabStackRules.MAX_STACKS) { index ->
            stack(
                id = "stack-$index",
                tabIds = listOf("stack-$index-one", "stack-$index-two"),
            )
        }
        val allTabs = tabs + existing.flatMap { stack ->
            stack.tabIds.map { tabId -> BrowserTab(id = tabId, lastAccessedAt = 1L) }
        }

        val result = TabStackRules.create(
            stacks = existing,
            tabs = allTabs,
            tabIds = listOf("one", "two"),
            stackId = "one-too-many",
            name = "Overflow",
            color = TabStackColor.Grape,
        )

        assertNull(result)
    }

    @Test
    fun `create rejects preview outside selected members`() {
        assertNull(
            TabStackRules.create(
                stacks = emptyList(),
                tabs = tabs,
                tabIds = listOf("one", "two"),
                stackId = "research",
                name = "Research",
                color = TabStackColor.Grape,
                previewTabId = "three",
            ),
        )
    }

    @Test
    fun `sanitize and removal keep a valid deterministic preview`() {
        val sanitized = TabStackRules.sanitized(
            stacks = listOf(
                stack(
                    tabIds = listOf("one", "two", "three"),
                    previewTabId = "missing",
                    collapsedAnchorTabId = "missing",
                ),
            ),
            tabs = tabs,
        ).single()

        assertEquals("one", sanitized.previewTabId)
        assertEquals("one", sanitized.collapsedAnchorTabId)
        assertEquals(
            "two",
            TabStackRules.removeTab(listOf(sanitized), "one").single().previewTabId,
        )
        assertEquals(
            "two",
            TabStackRules.removeTab(listOf(sanitized), "one")
                .single()
                .collapsedAnchorTabId,
        )
    }

    @Test
    fun `preview mutation accepts members and rejects outsiders`() {
        val stack = stack(tabIds = listOf("one", "two"), previewTabId = "one")

        assertEquals(
            "two",
            TabStackRules.setPreviewTab(listOf(stack), stack.id, "two")
                ?.single()
                ?.previewTabId,
        )
        assertNull(TabStackRules.setPreviewTab(listOf(stack), stack.id, "three"))
    }

    @Test
    fun `snooze undo preserves newer metadata and only restores membership`() {
        val original = stack(
            tabIds = listOf("one", "two", "three"),
            previewTabId = "two",
        )
        val afterSnooze = original.copy(
            tabIds = listOf("one", "three"),
            previewTabId = "one",
        )
        val edited = afterSnooze.copy(
            name = "Edited",
            color = TabStackColor.Cherry,
            previewTabId = "three",
            isCollapsed = true,
        )

        val result = TabStackRules.restoreSnoozedMember(
            stacks = listOf(edited),
            tabs = tabs,
            restoredTabId = "two",
            originalStack = original,
            stackAfterSnooze = afterSnooze,
        ).single()

        assertEquals(listOf("one", "two", "three"), result.tabIds)
        assertEquals("Edited", result.name)
        assertEquals(TabStackColor.Cherry, result.color)
        assertEquals("three", result.previewTabId)
        assertEquals(true, result.isCollapsed)
    }

    private fun stack(
        id: String = "stack",
        profileId: String = "candy",
        tabIds: List<String>,
        previewTabId: String? = null,
        collapsedAnchorTabId: String? = null,
        isCollapsed: Boolean = false,
    ) = TabStack(
        id = id,
        profileId = profileId,
        name = "Ideas",
        color = TabStackColor.Grape,
        tabIds = tabIds,
        previewTabId = previewTabId,
        collapsedAnchorTabId = collapsedAnchorTabId,
        isCollapsed = isCollapsed,
    )
}
