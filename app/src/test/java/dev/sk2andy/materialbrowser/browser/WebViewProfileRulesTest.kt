package dev.sk2andy.materialbrowser.browser.systemwebview

import dev.sk2andy.materialbrowser.browser.BrowserProfile
import dev.sk2andy.materialbrowser.browser.BrowserTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewProfileRulesTest {
    private val privateProfiles = WebViewPrivateProfiles()
    private val shared = BrowserProfile(id = "shared", emoji = "🍬")
    private val isolated = BrowserProfile(
        id = "arbeit/é",
        emoji = "💼",
        isolationEnabled = true,
    )

    @Test
    fun `profile creation enables isolation only with provider support`() {
        assertTrue(WebViewProfileRules.effectiveIsolationEnabled(true, true))
        assertFalse(WebViewProfileRules.effectiveIsolationEnabled(true, false))
        assertFalse(WebViewProfileRules.effectiveIsolationEnabled(false, true))
    }

    @Test
    fun `stable isolated name is injective and independent of emoji`() {
        val first = WebViewProfileRules.isolatedProfileName(isolated.id)
        val sameIdDifferentEmoji = WebViewProfileRules.isolatedProfileName(
            isolated.copy(emoji = "🧪").id,
        )
        val different = WebViewProfileRules.isolatedProfileName("arbeit/e")

        assertEquals("candy_profile_v1_6172626569742fc3a9", first)
        assertEquals(first, sameIdDifferentEmoji)
        assertNotEquals(first, different)
        assertTrue(WebViewProfileRules.isManagedIsolatedProfileName(first))
        assertFalse(WebViewProfileRules.isManagedIsolatedProfileName(DEFAULT_STORAGE_KEY))
    }

    @Test
    fun `assignment gates isolation on provider support`() {
        val tab = BrowserTab(id = "tab", lastAccessedAt = 1L, profileId = isolated.id)

        assertEquals(
            WebViewProfileAssignment.Isolated(
                WebViewProfileRules.isolatedProfileName(isolated.id),
            ),
            WebViewProfileRules.assignment(tab, listOf(shared, isolated), true, privateProfiles),
        )
        assertEquals(
            WebViewProfileAssignment.Default,
            WebViewProfileRules.assignment(tab, listOf(shared, isolated), false, privateProfiles),
        )
        assertEquals(
            WebViewProfileAssignment.Default,
            WebViewProfileRules.assignment(
                tab.copy(profileId = shared.id),
                listOf(shared, isolated),
                true,
                privateProfiles,
            ),
        )
    }

    @Test
    fun `incognito wins over browser profile isolation and uses session name`() {
        val incognito = BrowserTab(
            id = "private",
            lastAccessedAt = 1L,
            profileId = isolated.id,
            isIncognito = true,
        )

        assertEquals(
            WebViewProfileAssignment.Incognito(privateProfiles.nameFor(isolated.id)),
            WebViewProfileRules.assignment(
                tab = incognito,
                profiles = listOf(isolated),
                multiProfileSupported = true,
                privateProfiles = privateProfiles,
            ),
        )
    }

    @Test
    fun `closing the final private tab only retires the matching profile`() {
        val first = privateProfiles.nameFor(shared.id)
        val second = privateProfiles.nameFor(isolated.id)
        assertNotEquals(first, second)
        assertEquals(first, privateProfiles.nameFor(shared.id))
        assertEquals(listOf(first), privateProfiles.releaseExcept(setOf(isolated.id)))
        assertEquals(second, privateProfiles.nameFor(isolated.id))
        val next = privateProfiles.nameFor(shared.id)
        assertNotEquals(first, next)
        assertEquals(setOf(second, next), privateProfiles.releaseExcept(emptySet()).toSet())
        assertTrue(privateProfiles.releaseExcept(emptySet()).isEmpty())
    }

    @Test
    fun `unsupported providers never register the default profile for private cleanup`() {
        val tab = BrowserTab(id = "private", lastAccessedAt = 1L, profileId = shared.id, isIncognito = true)
        assertEquals(
            WebViewProfileAssignment.Default,
            WebViewProfileRules.assignment(tab, listOf(shared), false, privateProfiles),
        )
        assertTrue(privateProfiles.releaseExcept(emptySet()).isEmpty())
    }

    @Test
    fun `storage switch recreates regular tabs only`() {
        val tabs = listOf(
            BrowserTab(id = "regular", lastAccessedAt = 1L, profileId = isolated.id),
            BrowserTab(
                id = "private",
                lastAccessedAt = 2L,
                profileId = isolated.id,
                isIncognito = true,
            ),
            BrowserTab(id = "other", lastAccessedAt = 3L, profileId = shared.id),
        )

        assertEquals(
            setOf("regular"),
            WebViewProfileRules.regularTabIdsForStorageChange(tabs, isolated.id),
        )
        assertEquals(
            setOf("regular", "private"),
            WebViewProfileRules.tabIdsForProfileDeletion(tabs, isolated.id),
        )
    }

    @Test
    fun `profile deletion move preserves tab state while changing owner`() {
        val source = BrowserTab(
            id = "tab",
            lastAccessedAt = 42L,
            profileId = isolated.id,
            isPinned = true,
            title = "Example",
            url = "https://example.com/path",
        )
        val untouched = BrowserTab(id = "other", lastAccessedAt = 3L, profileId = shared.id)

        val moved = WebViewProfileRules.moveTabs(
            tabs = listOf(source, untouched),
            sourceProfileId = isolated.id,
            targetProfileId = shared.id,
        )

        assertEquals(source.copy(profileId = shared.id), moved.first())
        assertEquals(untouched, moved.last())
    }

    @Test
    fun `profile deletion recreates only tabs whose storage assignment changes`() {
        val sharedTarget = BrowserProfile(id = "shared-target", emoji = "🧪")
        val isolatedTabs = listOf(
            BrowserTab(id = "regular", lastAccessedAt = 1L, profileId = isolated.id),
            BrowserTab(
                id = "private",
                lastAccessedAt = 2L,
                profileId = isolated.id,
                isIncognito = true,
            ),
        )
        val movedFromIsolation = WebViewProfileRules.moveTabs(
            isolatedTabs,
            sourceProfileId = isolated.id,
            targetProfileId = shared.id,
        )
        val sharedTabs = listOf(
            BrowserTab(id = "shared", lastAccessedAt = 3L, profileId = shared.id),
        )
        val movedBetweenSharedProfiles = WebViewProfileRules.moveTabs(
            sharedTabs,
            sourceProfileId = shared.id,
            targetProfileId = sharedTarget.id,
        )

        assertEquals(
            setOf("regular", "private"),
            WebViewProfileRules.tabIdsRequiringWebViewRecreation(
                before = isolatedTabs,
                after = movedFromIsolation,
                profiles = listOf(shared, sharedTarget, isolated),
                multiProfileSupported = true,
                privateProfiles = privateProfiles,
            ),
        )
        assertEquals(
            emptySet<String>(),
            WebViewProfileRules.tabIdsRequiringWebViewRecreation(
                before = sharedTabs,
                after = movedBetweenSharedProfiles,
                profiles = listOf(shared, sharedTarget),
                multiProfileSupported = true,
                privateProfiles = privateProfiles,
            ),
        )
    }

    @Test
    fun `visible history URL preserves state for storage recreation`() {
        val tab = BrowserTab(
            id = "spa",
            lastAccessedAt = 7L,
            profileId = isolated.id,
            isPinned = true,
            title = "Single page app",
            url = "https://example.com/start",
        )

        val updated = WebViewProfileRules.withVisibleUrl(
            tab,
            "https://example.com/account#security",
        )

        assertEquals("https://example.com/account#security", updated.url)
        assertEquals(tab.copy(url = updated.url), updated)
        assertEquals(updated, WebViewProfileRules.withVisibleUrl(updated, null))
    }

    @Test
    fun `last WebView removal releases only unused non-default contexts`() {
        val assignments = linkedMapOf(
            "shared" to DEFAULT_STORAGE_KEY,
            "isolated-a" to "profile-a",
            "isolated-b" to "profile-a",
            "private" to "incognito-session",
        )

        assertEquals(
            emptySet<String>(),
            WebViewProfileRules.storageKeysLosingLastWebView(assignments, setOf("isolated-a")),
        )
        assertEquals(
            setOf("profile-a", "incognito-session"),
            WebViewProfileRules.storageKeysLosingLastWebView(
                assignments,
                setOf("isolated-a", "isolated-b", "private", "shared"),
            ),
        )
    }
}
