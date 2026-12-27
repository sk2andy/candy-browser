package dev.sk2andy.materialbrowser.browser

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.browser.actions.WebContentTarget
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserControllerTabStackInstrumentedTest {
    @get:Rule
    val activityRule = ActivityScenarioRule(ComponentActivity::class.java)

    private var controller: BrowserController? = null

    @After
    fun tearDown() {
        activityRule.scenario.onActivity { activity ->
            controller?.destroy()
            controller = null
            activity.getSharedPreferences(
                BrowserSessionStore.PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            ).edit().clear().commit()
        }
    }

    @Test
    fun candyTrailNewAndReopenedForksInheritOriginStack() {
        val originId = java.util.UUID.randomUUID().toString()
        activityRule.scenario.onActivity { activity ->
            seedTabs(activity)
            BrowserSessionStore(activity).saveTabs(
                listOf(
                    BrowserTab(id = originId, lastAccessedAt = 1L),
                    BrowserTab(id = "two", lastAccessedAt = 2L),
                    BrowserTab(id = "three", lastAccessedAt = 3L),
                ),
                selectedTabId = originId,
            )
            val trail = CandyTrailRules.recordNavigation(
                null, originId, "https://example.com/research", "Research", System.currentTimeMillis(),
            )
            assertTrue(dev.sk2andy.materialbrowser.data.CandyTrailStore(activity).save(originId, trail))
            controller = BrowserController(activity)
        }
        val deadline = android.os.SystemClock.uptimeMillis() + 10_000
        var restored = false
        while (!restored && android.os.SystemClock.uptimeMillis() < deadline) {
            activityRule.scenario.onActivity {
                restored = requireNotNull(controller).candyTrail(originId).nodes.isNotEmpty()
            }
            if (!restored) android.os.SystemClock.sleep(50)
        }
        assertTrue("Persisted trail must restore before forking", restored)
        activityRule.scenario.onActivity {
            val browser = requireNotNull(controller)
            browser.createTabStack(listOf(originId, "two"), "Research", TabStackColor.Blueberry)
            browser.updateNewTabsInCurrentStackEnabled(true)
            browser.selectTab("three")
            val forkTabId = requireNotNull(browser.forkCandyTrailNode(originId, browser.candyTrail(originId).nodes.first().id))
            assertTrue(forkTabId in browser.activeTabStacks.single().tabIds)
            val forkId = browser.candyTrail(originId).forks.single().id
            browser.closeTab(forkTabId)
            browser.selectTab("three")
            val reopenedTabId = requireNotNull(browser.activateCandyTrailFork(originId, forkId))
            assertTrue(reopenedTabId in browser.activeTabStacks.single().tabIds)
        }
    }

    @Test
    fun newTabsInheritStackOnlyAfterOptInAndPreferenceSurvivesRestore() {
        activityRule.scenario.onActivity { activity ->
            seedTabs(activity)
            val browser = BrowserController(activity).also { controller = it }
            browser.createTabStack(listOf("one", "two"), "Research", TabStackColor.Blueberry)
            browser.selectTab("one")
            assertEquals(false, browser.newTabsInCurrentStackEnabled)
            val ungrouped = browser.createTab()
            assertTrue(ungrouped !in browser.activeTabStacks.single().tabIds)
            browser.updateNewTabsInCurrentStackEnabled(true)
            browser.selectTab("one")
            val foreground = browser.createTab()
            assertTrue(foreground in browser.activeTabStacks.single().tabIds)
            browser.selectTab("three")
            val background = browser.createBackgroundTab(BLANK_URL, openerTabId = "one")
            assertTrue(background in browser.activeTabStacks.single().tabIds)
            val outside = browser.createTab()
            assertTrue(outside !in browser.activeTabStacks.single().tabIds)
            browser.destroy()
            val restored = BrowserController(activity).also { controller = it }
            assertTrue(restored.newTabsInCurrentStackEnabled)
            assertTrue(foreground in restored.activeTabStacks.single().tabIds)
        }
    }

    @Test
    fun automaticStackCreationOnlyGroupsLinkedTabsAndDoesNotEnableJoining() {
        activityRule.scenario.onActivity { activity ->
            seedTabs(activity)
            val browser = BrowserController(activity).also { controller = it }
            val sourceId = browser.createTab(initialUrl = "https://example.invalid/source")
            val targetUrl = "https://example.invalid/target"
            fun showLink(sourceTabId: String, url: String) {
                browser.selectTab(sourceTabId)
                browser.contentActions.show(WebContentTarget(linkUrl = url), sourceTabId)
            }

            assertEquals(false, browser.autoCreateLinkStacksEnabled)
            showLink(sourceId, targetUrl)
            assertTrue(browser.openContextLinkInBackground(targetUrl))
            assertTrue(browser.activeTabStacks.isEmpty())

            browser.updateAutoCreateLinkStacksEnabled(true)
            browser.updateLinkPeekTabsNextToCurrentEnabled(true)
            val otherSourceId = browser.createTab(initialUrl = "https://example.invalid/other-source")
            assertTrue(browser.activeTabStacks.isEmpty())

            showLink(sourceId, targetUrl)
            assertTrue(browser.openContextLinkInForeground(targetUrl))
            val firstStack = browser.activeTabStacks.single()
            assertEquals(setOf(sourceId, browser.selectedTabId), firstStack.tabIds.toSet())
            assertEquals(sourceId, browser.activeTabs[browser.activeTabs.indexOfFirst { it.id == browser.selectedTabId } - 1].id)

            showLink(sourceId, "https://example.invalid/outside-stack")
            assertTrue(browser.openContextLinkInBackground("https://example.invalid/outside-stack"))
            assertEquals(firstStack.tabIds, browser.activeTabStacks.single().tabIds)

            showLink(otherSourceId, "https://example.invalid/new-stack")
            val precedingIds = browser.tabs.map(BrowserTab::id).toSet()
            assertTrue(browser.openContextLinkInBackground("https://example.invalid/new-stack"))
            val backgroundId = browser.tabs.single { it.id !in precedingIds }.id
            val secondStack = browser.activeTabStacks.single { otherSourceId in it.tabIds }
            assertEquals(setOf(otherSourceId, backgroundId), secondStack.tabIds.toSet())
            assertEquals(otherSourceId, browser.selectedTabId)
        }
    }

    @Test
    fun linkPeekAdjacentOrderIsOptInAndPreservesSourceAndSelection() {
        activityRule.scenario.onActivity { activity ->
            seedTabs(activity)
            val browser = BrowserController(activity).also { controller = it }
            fun open(background: Boolean, url: String): String {
                val source = browser.selectedTabId
                val oldIds = browser.tabs.map(BrowserTab::id).toSet()
                browser.contentActions.show(WebContentTarget(linkUrl = url), source)
                val success = if (background) browser.openContextLinkInBackground(url)
                else browser.openContextLinkInForeground(url)
                assertTrue(success)
                val child = browser.tabs.single { it.id !in oldIds }
                assertEquals(source, child.openerTabId)
                assertEquals(if (background) source else child.id, browser.selectedTabId)
                return child.id
            }
            browser.selectTab("two")
            assertEquals(false, browser.linkPeekTabsNextToCurrentEnabled)
            val appended = open(true, "https://example.invalid/appended")
            val appendedForeground = open(false, "https://example.invalid/appended-foreground")
            assertEquals(listOf("one", "two", "three", appended, appendedForeground), browser.activeTabs.map(BrowserTab::id))
            browser.selectTab("two")
            browser.updateLinkPeekTabsNextToCurrentEnabled(true)
            val first = open(true, "https://example.invalid/first")
            val second = open(true, "https://example.invalid/second")
            val foreground = open(false, "https://example.invalid/foreground")
            assertEquals(listOf("one", "two", foreground, second, first, "three", appended, appendedForeground), browser.activeTabs.map(BrowserTab::id))
            assertTrue(browser.activeTabStacks.isEmpty())
            browser.destroy()
            val restored = BrowserController(activity).also { controller = it }
            assertTrue(restored.linkPeekTabsNextToCurrentEnabled)
            assertEquals(listOf("one", "two", foreground, second, first, "three", appended, appendedForeground), restored.activeTabs.map(BrowserTab::id))
        }
    }

    @Test
    fun linkPeekAdjacentOrderPreservesStackAndAutomaticSortingPolicy() {
        activityRule.scenario.onActivity { activity ->
            seedTabs(activity)
            val browser = BrowserController(activity).also { controller = it }
            browser.updateLinkPeekTabsNextToCurrentEnabled(true)
            browser.createTabStack(listOf("one", "two"), "Group", TabStackColor.Grape)
            browser.selectTab("one")
            browser.updateNewTabsInCurrentStackEnabled(true)
            val url = "https://example.invalid/inside"
            browser.contentActions.show(WebContentTarget(linkUrl = url), "one")
            assertTrue(browser.openContextLinkInBackground(url))
            val child = browser.activeTabs.single { it.url == url }
            assertEquals(listOf("one", child.id, "two"), browser.activeTabStacks.single().tabIds)
            assertEquals(listOf("one", child.id, "two", "three"), browser.activeTabs.map(BrowserTab::id))
            browser.updateNewTabsInCurrentStackEnabled(false)
            browser.updateAutomaticTabSortingEnabled(true)
            val otherUrl = "https://example.invalid/sorted"
            browser.contentActions.show(WebContentTarget(linkUrl = otherUrl), "one")
            assertTrue(browser.openContextLinkInBackground(otherUrl))
            val other = browser.tabs.single { it.url == otherUrl }
            assertEquals(other.id, browser.tabs.last().id)
            assertEquals(listOf("one", child.id, "two"), browser.activeTabStacks.single().tabIds)
        }
    }

    @Test
    fun linkPeekAdjacentOrderDoesNotBreakPinOrPrivateBoundaries() {
        activityRule.scenario.onActivity { activity ->
            seedTabs(activity)
            val browser = BrowserController(activity).also { controller = it }
            browser.updateLinkPeekTabsNextToCurrentEnabled(true)
            assertTrue(browser.setTabPinned("one", true))
            assertTrue(browser.setTabPinned("two", true))
            // The most recently pinned tab is first; opening from it must not split the pinned section.
            assertEquals(listOf("two", "one", "three"), browser.activeTabs.map(BrowserTab::id))
            browser.selectTab("two")
            val url = "https://example.invalid/unpinned"
            browser.contentActions.show(WebContentTarget(linkUrl = url), "two")
            assertTrue(browser.openContextLinkInBackground(url))
            val child = browser.activeTabs.single { it.url == url }
            assertEquals(listOf("two", "one", child.id, "three"), browser.activeTabs.map(BrowserTab::id))
            assertEquals(false, child.isPinned)
            assertTrue(browser.canOpenLinkInPrivate)
            run {
                val privateSource = browser.createTab(isIncognito = true)
                val privateTail = requireNotNull(browser.createBackgroundTab("https://example.invalid/private-tail"))
                val privateUrl = "https://example.invalid/private-child"
                browser.contentActions.show(WebContentTarget(linkUrl = privateUrl), privateSource)
                assertTrue(browser.openContextLinkInForeground(privateUrl))
                val privateChild = browser.selectedTab
                assertTrue(privateChild.isIncognito)
                assertEquals(privateSource, privateChild.openerTabId)
                assertEquals(listOf(privateSource, privateChild.id, privateTail), browser.activeTabs.filter(BrowserTab::isIncognito).map(BrowserTab::id))
                assertTrue(BrowserSessionStore(activity).loadTabs().first.none(BrowserTab::isIncognito))
            }
        }
    }

    @Test
    fun collapsedStackUsesChosenPreviewAndSelectedIdentityAfterRestore() {
        activityRule.scenario.onActivity { activity ->
            seedTabs(activity)
            val firstController = BrowserController(activity).also { controller = it }
            firstController.selectTab("two")
            val stackId = firstController.createTabStack(
                tabIds = listOf("one", "two"),
                name = "Research",
                color = TabStackColor.Blueberry,
                previewTabId = "one",
            )
            assertNotNull(stackId)
            assertTrue(
                firstController.toggleTabStackCollapsed(
                    stackId = requireNotNull(stackId),
                    triggerTabId = "two",
                ),
            )
            assertEquals(
                listOf("two", "three"),
                firstController.gridOverviewTabs.map(BrowserTab::id),
            )

            firstController.destroy()
            val restoredController = BrowserController(activity).also { controller = it }

            assertEquals("Research", restoredController.activeTabStacks.single().name)
            assertEquals("one", restoredController.activeTabStacks.single().previewTabId)
            assertEquals("two", restoredController.activeTabStacks.single().collapsedAnchorTabId)
            assertTrue(restoredController.activeTabStacks.single().isCollapsed)
            assertEquals(
                listOf("two", "three"),
                restoredController.gridOverviewTabs.map(BrowserTab::id),
            )
        }
    }

    @Test
    fun closingMemberDissolvesTwoTabStack() {
        activityRule.scenario.onActivity { activity ->
            seedTabs(activity)
            val browserController = BrowserController(activity).also { controller = it }
            assertNotNull(
                browserController.createTabStack(
                    tabIds = listOf("one", "two"),
                    name = "Research",
                    color = TabStackColor.Grape,
                ),
            )

            browserController.closeTab("two")

            assertTrue(browserController.activeTabStacks.isEmpty())
            assertTrue(BrowserSessionStore(activity).loadTabStacks(browserController.tabs).isEmpty())
        }
    }

    @Test
    fun undoSnoozeRestoresStackMembershipAndCover() {
        activityRule.scenario.onActivity { activity ->
            seedTabs(activity)
            val browserController = BrowserController(activity).also { controller = it }
            val stackId = requireNotNull(
                browserController.createTabStack(
                    tabIds = listOf("one", "two"),
                    name = "Research",
                    color = TabStackColor.Blueberry,
                    previewTabId = "two",
                ),
            )
            val nowMillis = System.currentTimeMillis()

            val token = requireNotNull(
                browserController.snoozeTab(
                    tabId = "two",
                    wakeAtMillis = nowMillis + 60_000L,
                    nowMillis = nowMillis,
                ),
            )
            assertTrue(browserController.activeTabStacks.isEmpty())

            assertTrue(browserController.undoSnooze(token, nowMillis + 1L))

            val restoredStack = browserController.activeTabStacks.single()
            assertEquals(stackId, restoredStack.id)
            assertEquals(listOf("one", "two"), restoredStack.tabIds)
            assertEquals("two", restoredStack.previewTabId)
        }
    }

    @Test
    fun creatingStackPreservesOtherProfileStacks() {
        activityRule.scenario.onActivity { activity ->
            val store = BrowserSessionStore(activity)
            activity.getSharedPreferences(
                BrowserSessionStore.PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            ).edit().clear().commit()
            val tabs = listOf(
                BrowserTab(id = "home-one", lastAccessedAt = 1L, profileId = "home"),
                BrowserTab(id = "home-two", lastAccessedAt = 2L, profileId = "home"),
                BrowserTab(id = "work-one", lastAccessedAt = 3L, profileId = "work"),
                BrowserTab(id = "work-two", lastAccessedAt = 4L, profileId = "work"),
            )
            store.saveProfiles(
                profiles = listOf(
                    BrowserProfile(id = "home", emoji = "🏠", selectedTabId = "home-one"),
                    BrowserProfile(id = "work", emoji = "💼", selectedTabId = "work-one"),
                ),
                activeProfileId = "home",
            )
            store.saveTabs(tabs, selectedTabId = "home-one")
            store.saveTabStacks(
                stacks = listOf(
                    TabStack(
                        id = "work-stack",
                        profileId = "work",
                        name = "Work",
                        color = TabStackColor.Cherry,
                        tabIds = listOf("work-one", "work-two"),
                    ),
                ),
                tabs = tabs,
            )
            val browserController = BrowserController(activity).also { controller = it }

            assertNotNull(
                browserController.createTabStack(
                    tabIds = listOf("home-one", "home-two"),
                    name = "Home",
                    color = TabStackColor.Lime,
                ),
            )

            assertEquals(setOf("Home", "Work"), browserController.tabStacks.map { it.name }.toSet())
        }
    }

    private fun seedTabs(activity: ComponentActivity) {
        activity.getSharedPreferences(
            BrowserSessionStore.PREFERENCES_NAME,
            Context.MODE_PRIVATE,
        ).edit().clear().commit()
        BrowserSessionStore(activity).saveTabs(
            tabs = listOf(
                BrowserTab(id = "one", lastAccessedAt = 1L),
                BrowserTab(id = "two", lastAccessedAt = 2L),
                BrowserTab(id = "three", lastAccessedAt = 3L),
            ),
            selectedTabId = "one",
        )
    }
}
