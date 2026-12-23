package dev.sk2andy.materialbrowser.data

import android.content.Context
import dev.sk2andy.materialbrowser.blocking.PrivacyRequestSanitizer
import dev.sk2andy.materialbrowser.browser.SiteDomainRules

/** Only notification state; this store never changes cookie permissions. */
internal class ThirdPartyCookieNoticeStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        BrowserSessionStore.PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )
    private val privateDomains = mutableMapOf<String, MutableSet<String>>()

    fun claim(profileId: String, host: String, isPrivate: Boolean): Boolean {
        val domain = SiteDomainRules.normalizedDomain(host)
            ?: PrivacyRequestSanitizer.normalizeHost(host)
            ?: return false
        if (isPrivate) {
            val domains = privateDomains.getOrPut(profileId) { mutableSetOf() }
            return domains.size < MAX_DOMAINS && domains.add(domain)
        }
        // Shared by normal and capsule windows; merge against the current preferences.
        return synchronized(preferences) {
            val key = KEY_PREFIX + profileId
            val domains = preferences.getStringSet(key, emptySet()).orEmpty()
            if (domain in domains || domains.size >= MAX_DOMAINS) return@synchronized false
            preferences.edit().putStringSet(key, domains + domain).apply()
            true
        }
    }

    fun clearPrivate() = privateDomains.clear()

    fun retainPrivateProfiles(profileIds: Set<String>) {
        privateDomains.keys.retainAll(profileIds)
    }

    fun clearProfiles(profileIds: Set<String>) {
        synchronized(preferences) {
            val editor = preferences.edit()
            profileIds.forEach { editor.remove(KEY_PREFIX + it) }
            editor.apply()
        }
        profileIds.forEach(privateDomains::remove)
    }

    fun clearAll() {
        synchronized(preferences) {
            val editor = preferences.edit()
            preferences.all.keys.filter { it.startsWith(KEY_PREFIX) }.forEach(editor::remove)
            editor.apply()
        }
        clearPrivate()
    }

    private companion object {
        const val KEY_PREFIX = "third_party_cookie_notice_domains:"
        const val MAX_DOMAINS = 8192
    }
}
