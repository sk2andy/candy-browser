package dev.sk2andy.materialbrowser.browser

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.InactiveTabLifetime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserControllerLastActiveTabRetentionInstrumentedTest {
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
    fun defaultOffAndColdRestoreKeepSelectedTabEvenAfterOldWallClockTimestamp() {
        withController(listOf(tab("active"))) { browser, store ->
            assertEquals(0, browser.lastActiveTabTimeoutMinutes)
            browser.onAppBackgrounded(nowElapsedRealtime = 1_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 4_000_000L)
            assertEquals("active", browser.selectedTabId)
            browser.updateLastActiveTabTimeoutMinutes(5)
            assertEquals(5, store.loadLastActiveTabTimeoutMinutes())
            browser.onAppForegrounded(nowElapsedRealtime = 8_000_000L)
            assertEquals("active", browser.selectedTabId)
        }
    }

    @Test
    fun restoredControllerDoesNotInferBackgroundFromOldTabTimestamp() {
        activityRule.scenario.onActivity { activity ->
            val store = BrowserSessionStore(activity)
            store.saveInactiveTabLifetime(InactiveTabLifetime.Never)
            store.saveLastActiveTabTimeoutMinutes(1)
            assertTrue(store.saveTabsImmediately(listOf(tab("active")), "active"))
            val browser = BrowserController(activity).also { controller = it }
            assertEquals(1, browser.lastActiveTabTimeoutMinutes)
            browser.onAppForegrounded(nowElapsedRealtime = 1_000_000L)
            assertEquals("active", browser.selectedTabId)
        }
    }

    @Test
    fun quickSwitchResetsAndExactBoundaryClosesSingletonOnlyOnReturn() {
        withController(listOf(tab("active"))) { browser, _ ->
            browser.updateLastActiveTabTimeoutMinutes(1)
            browser.onAppBackgrounded(nowElapsedRealtime = 1_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 60_999L)
            assertEquals("active", browser.selectedTabId)
            browser.onAppBackgrounded(nowElapsedRealtime = 100_000L)
            assertEquals("active", browser.selectedTabId)
            browser.onAppForegrounded(nowElapsedRealtime = 160_000L)
            assertTrue(browser.tabs.single().isFreshBlankTab)
            assertFalse(browser.tabs.any { it.id == "active" })
            val replacement = browser.selectedTabId
            browser.onAppForegrounded(nowElapsedRealtime = 1_000_000L)
            assertEquals(replacement, browser.selectedTabId)
            assertEquals(1, browser.tabs.size)
        }
    }

    @Test
    fun longForegroundReadingAndShortBackgroundDoNotExpireTheSelection() {
        withController(listOf(tab("active"))) { browser, _ ->
            browser.updateLastActiveTabTimeoutMinutes(1)
            browser.tabs[0] = browser.tabs[0].copy(lastAccessedAt = System.currentTimeMillis() - 3_600_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 3_600_000L)
            assertEquals("active", browser.selectedTabId)
            browser.onAppBackgrounded(nowElapsedRealtime = 3_601_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 3_602_000L)
            assertEquals("active", browser.selectedTabId)
        }
    }

    @Test
    fun shorterOrdinaryTimerStillPrunesOthersBeforeLongerSelectedTimer() {
        val now = System.currentTimeMillis()
        withController(listOf(tab("active"), tab("other").copy(lastAccessedAt = now))) { browser, _ ->
            browser.updateInactiveTabLifetime(InactiveTabLifetime.ThirtyMinutes)
            browser.updateLastActiveTabTimeoutMinutes(60)
            assertEquals(2, browser.tabs.size)
            browser.onAppBackgrounded(nowElapsedRealtime = 1_000L)
            val index = browser.tabs.indexOfFirst { it.id == "other" }
            browser.tabs[index] = browser.tabs[index].copy(lastAccessedAt = now - 1_860_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 1_861_000L)
            browser.onResume()
            assertEquals(listOf("active"), browser.tabs.map(BrowserTab::id))
            browser.onAppBackgrounded(nowElapsedRealtime = 2_000_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 5_600_000L)
            assertTrue(browser.tabs.single().isFreshBlankTab)
        }
    }

    @Test
    fun independentTimerLeavesOtherTabsAndPinnedSelectionAlone() {
        withController(
            listOf(tab("active"), tab("pinned").copy(isPinned = true), tab("other")),
        ) { browser, store ->
            browser.updateInactiveTabLifetime(InactiveTabLifetime.SixHours)
            browser.updateLastActiveTabTimeoutMinutes(5)
            browser.onAppBackgrounded(nowElapsedRealtime = 1_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 301_000L)
            assertEquals(setOf("pinned", "other"), browser.tabs.map(BrowserTab::id).toSet())
            browser.selectTab("pinned")
            assertEquals("pinned", browser.selectedTabId)
            browser.onAppBackgrounded(nowElapsedRealtime = 400_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 700_000L)
            assertEquals("pinned", browser.selectedTabId)
            assertEquals(InactiveTabLifetime.SixHours, store.loadInactiveTabLifetime())
        }
    }

    @Test
    fun stopProtectionAndPictureInPictureDoNotArmTheTimer() {
        withController(listOf(tab("active"))) { browser, _ ->
            browser.updateLastActiveTabTimeoutMinutes(1)
            browser.onStart()
            browser.onStop(protectedTabIds = setOf("active"))
            browser.onAppBackgrounded(nowElapsedRealtime = 1_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 61_000L)
            assertEquals("active", browser.selectedTabId)
            browser.onStart()
            browser.onStop(isInPictureInPictureMode = true)
            browser.onAppBackgrounded(nowElapsedRealtime = 100_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 160_000L)
            assertEquals("active", browser.selectedTabId)
        }
    }

    @Test
    fun selectionChangeDuringAbsenceDoesNotCloseNewSelection() {
        withController(listOf(tab("active"), tab("other"))) { browser, _ ->
            browser.updateLastActiveTabTimeoutMinutes(1)
            browser.onAppBackgrounded(nowElapsedRealtime = 1_000L)
            browser.selectTab("other")
            browser.onAppForegrounded(nowElapsedRealtime = 61_000L)
            assertEquals(setOf("active", "other"), browser.tabs.map(BrowserTab::id).toSet())
            assertEquals("other", browser.selectedTabId)
        }
    }

    @Test
    fun protectedProfileAndForeignProfileSelectionRemainUntouched() {
        activityRule.scenario.onActivity { activity ->
            val store = BrowserSessionStore(activity)
            val protected = BrowserProfile(
                id = "work",
                emoji = "W",
                selectedTabId = "active",
                protection = ProfileProtection(
                    lockTrigger = ProfileLockTrigger.Cooldown,
                    cooldownMinutes = 1,
                ),
            )
            val home = BrowserProfile(id = "home", emoji = "H", selectedTabId = "other")
            store.saveProfiles(listOf(home, protected), protected.id)
            assertTrue(store.saveTabsImmediately(
                listOf(tab("active").copy(profileId = "work"), tab("other").copy(profileId = "home")),
                "active",
            ))
            store.saveLastActiveTabTimeoutMinutes(1)
            store.saveInactiveTabLifetime(InactiveTabLifetime.Never)
            val browser = BrowserController(
                activity = activity,
                profileProtectionSupported = { true },
            ).also { controller = it }
            browser.onAppBackgrounded(nowElapsedRealtime = 1_000L)
            browser.onAppForegrounded(nowElapsedRealtime = 61_000L)
            assertEquals(setOf("active", "other"), browser.tabs.map(BrowserTab::id).toSet())
            assertEquals("active", browser.selectedTabId)
        }
    }

    private fun withController(
        tabs: List<BrowserTab>,
        test: (BrowserController, BrowserSessionStore) -> Unit,
    ) {
        activityRule.scenario.onActivity { activity ->
            val store = BrowserSessionStore(activity)
            store.saveInactiveTabLifetime(InactiveTabLifetime.Never)
            store.saveLastActiveTabTimeoutMinutes(0)
            assertTrue(store.saveTabsImmediately(tabs, "active"))
            val browser = BrowserController(activity).also { controller = it }
            test(browser, store)
        }
    }

    private fun tab(id: String) = BrowserTab(
        id = id, url = "https://example.test/$id", lastAccessedAt = System.currentTimeMillis() - 3_600_000L,
    )
}
