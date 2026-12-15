package dev.sk2andy.materialbrowser.browser.gecko

import dev.sk2andy.materialbrowser.browser.BrowserEngineNavigationTarget
import java.net.URI

internal object AmoExtensionInstallRules {
    fun mightBePackageUrl(url: String): Boolean =
        url.startsWith("https://$AMO_HOST", ignoreCase = true)

    fun offerUrl(
        request: GeckoMainFrameNavigationRequest,
        currentPageUrl: String?,
    ): String? {
        if (
            !request.hasUserGesture || request.isDirectNavigation || request.isRedirect ||
            request.target == BrowserEngineNavigationTarget.None
        ) return null
        val packageUri = amoUri(request.url) ?: return null
        val packagePath = packageUri.rawPath ?: return null
        if (!packagePathPattern.matches(packagePath) || packageUri.rawFragment != null) return null
        val page = amoUri(currentPageUrl) ?: return null
        if (!addonPagePattern.matches(page.rawPath.orEmpty())) return null
        // Gecko identifies the initiating principal separately from the visible page.
        // An unrelated embedded frame must not acquire the visible page's trust.
        if (amoUri(request.triggerUri) == null) return null

        // AMO appends attribution queries to the file link. The package path is sufficient.
        return "https://$AMO_HOST$packagePath"
    }

    private fun amoUri(rawUrl: String?): URI? =
        rawUrl?.takeIf { it.length <= 4_096 && it.none(Char::isISOControl) }
            ?.let { runCatching { URI(it) }.getOrNull() }
            ?.takeIf { uri ->
                uri.scheme.equals("https", ignoreCase = true) &&
                    uri.host.equals(AMO_HOST, ignoreCase = true) &&
                    uri.rawUserInfo == null &&
                    (uri.port == -1 || uri.port == 443)
            }

    private const val AMO_HOST = "addons.mozilla.org"
    private val addonPagePattern =
        Regex("/(?:[A-Za-z0-9-]+/)?(?:android|firefox)/addon/[A-Za-z0-9][A-Za-z0-9_-]*(?:/versions)?/?")
    private val packagePathPattern =
        Regex("/firefox/downloads/file/[0-9]+/[A-Za-z0-9][A-Za-z0-9._-]*\\.xpi")
}
