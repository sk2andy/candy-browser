package dev.sk2andy.materialbrowser.browser.systemwebview

import dev.sk2andy.materialbrowser.browser.BrowserProfile
import dev.sk2andy.materialbrowser.browser.BrowserTab
import java.util.UUID

sealed interface WebViewProfileAssignment {
    val storageKey: String

    data object Default : WebViewProfileAssignment {
        override val storageKey = DEFAULT_STORAGE_KEY
    }

    data class Incognito(val profileName: String) : WebViewProfileAssignment {
        override val storageKey = profileName
    }

    data class Isolated(val profileName: String) : WebViewProfileAssignment {
        override val storageKey = profileName
    }
}

/** Keep the same native profile across renderer recreation, never across private sessions. */
internal class WebViewPrivateProfiles {
    private val names = mutableMapOf<String, String>()

    fun nameFor(profileId: String): String = names.getOrPut(profileId) {
        INCOGNITO_WEBVIEW_PROFILE_PREFIX + UUID.randomUUID()
    }

    fun releaseExcept(activeProfileIds: Set<String>): List<String> =
        (names.keys - activeProfileIds).mapNotNull(names::remove)
}

object WebViewProfileRules {
    fun effectiveIsolationEnabled(requested: Boolean, multiProfileSupported: Boolean): Boolean =
        requested && multiProfileSupported

    internal fun assignment(
        tab: BrowserTab,
        profiles: List<BrowserProfile>,
        multiProfileSupported: Boolean,
        privateProfiles: WebViewPrivateProfiles,
    ): WebViewProfileAssignment = assignment(
        profileId = tab.profileId,
        isolationEnabled = profiles.firstOrNull { it.id == tab.profileId }?.isolationEnabled == true,
        isPrivate = tab.isIncognito,
        multiProfileSupported = multiProfileSupported,
        privateProfiles = privateProfiles,
    )

    internal fun assignment(
        profileId: String,
        isolationEnabled: Boolean,
        isPrivate: Boolean,
        multiProfileSupported: Boolean,
        privateProfiles: WebViewPrivateProfiles,
    ): WebViewProfileAssignment = when {
        !multiProfileSupported -> WebViewProfileAssignment.Default
        isPrivate -> WebViewProfileAssignment.Incognito(privateProfiles.nameFor(profileId))
        isolationEnabled -> WebViewProfileAssignment.Isolated(isolatedProfileName(profileId))
        else -> WebViewProfileAssignment.Default
    }

    fun isolatedProfileName(profileId: String): String {
        require(profileId.isNotBlank())
        return buildString(ISOLATED_PROFILE_PREFIX.length + profileId.length * 2) {
            append(ISOLATED_PROFILE_PREFIX)
            profileId.encodeToByteArray().forEach { byte ->
                val value = byte.toInt() and 0xff
                append(HEX_DIGITS[value ushr 4])
                append(HEX_DIGITS[value and 0x0f])
            }
        }
    }

    fun isManagedIsolatedProfileName(profileName: String): Boolean =
        profileName.startsWith(ISOLATED_PROFILE_PREFIX)

    fun regularTabIdsForStorageChange(tabs: List<BrowserTab>, profileId: String): Set<String> =
        tabs.asSequence()
            .filter { it.profileId == profileId && !it.isIncognito }
            .mapTo(linkedSetOf(), BrowserTab::id)

    fun tabIdsForProfileDeletion(tabs: List<BrowserTab>, profileId: String): Set<String> =
        tabs.asSequence()
            .filter { it.profileId == profileId }
            .mapTo(linkedSetOf(), BrowserTab::id)

    fun moveTabs(
        tabs: List<BrowserTab>,
        sourceProfileId: String,
        targetProfileId: String,
    ): List<BrowserTab> = tabs.map { tab ->
        if (tab.profileId == sourceProfileId) tab.copy(profileId = targetProfileId) else tab
    }

    internal fun tabIdsRequiringWebViewRecreation(
        before: List<BrowserTab>,
        after: List<BrowserTab>,
        profiles: List<BrowserProfile>,
        multiProfileSupported: Boolean,
        privateProfiles: WebViewPrivateProfiles,
    ): Set<String> {
        val afterById = after.associateBy(BrowserTab::id)
        return before.asSequence()
            .filter { beforeTab ->
                val afterTab = afterById[beforeTab.id] ?: return@filter false
                assignment(
                    beforeTab,
                    profiles,
                    multiProfileSupported,
                    privateProfiles,
                ) != assignment(
                    afterTab,
                    profiles,
                    multiProfileSupported,
                    privateProfiles,
                )
            }
            .mapTo(linkedSetOf(), BrowserTab::id)
    }

    fun withVisibleUrl(tab: BrowserTab, url: String?): BrowserTab {
        val visibleUrl = url?.takeIf(String::isNotBlank) ?: return tab
        return if (tab.url == visibleUrl) tab else tab.copy(url = visibleUrl)
    }

    fun storageKeysLosingLastWebView(
        assignments: Map<String, String>,
        removedTabIds: Set<String>,
    ): Set<String> {
        if (removedTabIds.isEmpty()) return emptySet()
        val remainingKeys = assignments.asSequence()
            .filter { (tabId, _) -> tabId !in removedTabIds }
            .mapTo(hashSetOf()) { (_, storageKey) -> storageKey }
        return removedTabIds.asSequence()
            .mapNotNull(assignments::get)
            .filter { it != DEFAULT_STORAGE_KEY && it !in remainingKeys }
            .toCollection(linkedSetOf())
    }

    private const val HEX_DIGITS = "0123456789abcdef"
}

internal const val DEFAULT_STORAGE_KEY = "Default"
internal const val INCOGNITO_WEBVIEW_PROFILE_PREFIX = "candy_incognito_v2_"
internal const val ISOLATED_PROFILE_PREFIX = "candy_profile_v1_"
