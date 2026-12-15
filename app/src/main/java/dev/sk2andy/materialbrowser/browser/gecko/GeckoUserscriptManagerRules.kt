package dev.sk2andy.materialbrowser.browser.gecko

import java.net.URI

/** Only defer to a manager explicitly installed and enabled by the user. Never fetch for it. */
internal object GeckoUserscriptManagerRules {
    // Official Mozilla Add-ons GUID. Extension names and icons are not identities.
    private const val VIOLENTMONKEY_ID = "{aecec67f-0d10-4fa7-b7c7-609a2db280cf}"

    fun isVerified(extension: GeckoExtension): Boolean =
        extension.id == VIOLENTMONKEY_ID && extension.enabled && !extension.isBuiltIn &&
            !extension.temporary && extension.signedState >= MIN_TRUSTED_SIGNED_STATE

    fun handlesInstall(
        gecko: Boolean,
        tabId: String,
        selectedTabId: String,
        isPrivate: Boolean,
        actions: List<GeckoExtensionActionState>,
    ): Boolean = gecko && !isPrivate && tabId == selectedTabId && actions.any { action ->
        val key = action.key
        action.isSignedUserscriptManager && action.enabled && key.extensionId == VIOLENTMONKEY_ID &&
            key.kind == GeckoExtensionActionKind.Browser && (key.tabId == null || key.tabId == tabId)
    }

    /** Called only for Gecko's already origin-checked tabs.create/tabs.update, never web links. */
    fun managerPageTitle(extension: GeckoExtension, url: String?): String? {
        if (!isVerified(extension) || url == null) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.scheme != "moz-extension" || uri.host.isNullOrBlank() ||
            uri.rawUserInfo != null || uri.port != -1
        ) return null
        return when (uri.rawPath) {
            "/confirm/index.html", "/options/index.html" -> "Violentmonkey"
            else -> null
        }
    }
}
