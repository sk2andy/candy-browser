package dev.sk2andy.materialbrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebContentSafeAreaSessionTest {
    private val regular = BrowserTab(id = "regular", lastAccessedAt = 0, profileId = "one")

    @Test
    fun `remembered host applies to other paths and tabs but not other hosts`() {
        val session = WebContentSafeAreaSession()
        session.remember(regular, "https://Example.com/product")

        assertTrue(session.contains(regular.copy(id = "another"), "http://example.com/checkout"))
        assertFalse(session.contains(regular, "https://other.example.com/"))
        assertFalse(session.contains(regular, "https://example.org/"))
        assertFalse(session.contains(regular, "about:blank"))
    }

    @Test
    fun `native color follows the protected host and stays within the profile and private session`() {
        val session = WebContentSafeAreaSession()
        val regularColor = WebContentStatusBarAppearance(0xFF123456.toInt(), useDarkIcons = false)
        val privateColor = WebContentStatusBarAppearance(0xFFEEEEEE.toInt(), useDarkIcons = true)
        val privateTab = regular.copy(id = "private", isIncognito = true)
        val url = "https://example.com/first"
        session.remember(regular, url, regularColor)
        session.remember(regular, url)

        assertEquals(regularColor, session.appearance(regular.copy(id = "other"), "https://EXAMPLE.com/next"))
        assertNull(session.appearance(regular, "https://other.example.com/"))
        assertNull(session.appearance(regular.copy(profileId = "two"), url))
        assertNull(session.appearance(privateTab, url))
        session.remember(privateTab, url, privateColor)
        assertEquals(privateColor, session.appearance(privateTab, url))
        session.clearPrivate()
        assertNull(session.appearance(privateTab, url))
        assertEquals(regularColor, session.appearance(regular, url))
        session.clear()
        assertNull(session.appearance(regular, url))
    }

    @Test
    fun `appearance updates do not grant native protection and can clear stale colors`() {
        val session = WebContentSafeAreaSession()
        val appearance = WebContentStatusBarAppearance(0xFF182028.toInt(), useDarkIcons = false)
        val url = "https://example.com/"
        session.updateAppearance(regular, url, appearance)
        assertFalse(session.contains(regular, url))
        session.remember(regular, url, appearance)
        session.updateAppearance(regular, url, null)
        assertTrue(session.contains(regular, url))
        assertNull(session.appearance(regular, url))
        session.updateAppearance(regular, url, appearance)
        assertEquals(appearance, session.appearance(regular, url))
        assertNull(session.appearance(regular.copy(isIncognito = true), url))
    }

    @Test
    fun `private and other profile hosts remain separate and private state is cleared`() {
        val session = WebContentSafeAreaSession()
        val privateTab = regular.copy(id = "private", isIncognito = true)
        session.remember(privateTab, "https://example.com/")

        assertFalse(session.contains(regular, "https://example.com/"))
        assertFalse(session.contains(privateTab.copy(profileId = "two"), "https://example.com/"))
        session.remember(regular, "https://example.com/")
        session.clearPrivate()
        assertFalse(session.contains(privateTab, "https://example.com/"))
        assertTrue(session.contains(regular, "https://example.com/"))
        session.clear()
        assertFalse(session.contains(regular, "https://example.com/"))
    }
}
