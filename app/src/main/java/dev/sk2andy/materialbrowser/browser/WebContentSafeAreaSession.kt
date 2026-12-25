package dev.sk2andy.materialbrowser.browser

import dev.sk2andy.materialbrowser.blocking.PrivacyRequestSanitizer

internal class WebContentSafeAreaSession {
    private val protectedHosts = mutableMapOf<Host, WebContentStatusBarAppearance?>()

    fun remember(tab: BrowserTab, url: String?, appearance: WebContentStatusBarAppearance? = null) {
        val host = key(tab, url) ?: return
        protectedHosts[host] = appearance ?: protectedHosts[host]
    }

    fun updateAppearance(tab: BrowserTab, url: String?, appearance: WebContentStatusBarAppearance?) {
        val host = key(tab, url) ?: return
        if (protectedHosts.containsKey(host)) protectedHosts[host] = appearance
    }

    fun contains(tab: BrowserTab, url: String?): Boolean =
        key(tab, url)?.let(protectedHosts::containsKey) == true

    fun appearance(tab: BrowserTab, url: String?): WebContentStatusBarAppearance? {
        if (protectedHosts.isEmpty()) return null
        return key(tab, url)?.let(protectedHosts::get)
    }

    fun clearPrivate() {
        protectedHosts.keys.removeAll { host -> host.isPrivate }
    }

    fun clear() = protectedHosts.clear()

    private fun key(tab: BrowserTab, url: String?): Host? =
        url?.let(PrivacyRequestSanitizer::webHost)?.let { host ->
            Host(profileId = tab.profileId, isPrivate = tab.isIncognito, name = host)
        }

    private data class Host(val profileId: String, val isPrivate: Boolean, val name: String)
}
