package dev.sk2andy.materialbrowser.browser.gecko

import java.net.URI
import java.util.Locale

internal data class ExternalVideoMedia(val url: String, val mimeType: String)

internal object ExternalVideoPlayerRules {
    private val nonce = Regex("[a-f0-9]{32}")
    private val dnsName = Regex("(?:[a-z][a-z0-9-]*\\.)+[a-z][a-z0-9-]*", RegexOption.IGNORE_CASE)
    private val directPath = Regex("/[a-z0-9._/-]+\\.(mp4|m4v|webm|ogv)", RegexOption.IGNORE_CASE)
    private val localSuffixes = setOf("localhost", "local", "internal", "test", "invalid", "lan", "home", "corp")

    fun isPresentationNonce(value: String): Boolean = nonce.matches(value)

    fun mediaForHandoff(source: String, currentPageUrl: String?): ExternalVideoMedia? {
        if (source.length > 1024) return null
        val uri = parse(source) ?: return null
        val host = uri.host ?: return null
        val page = currentPageUrl?.let(::parse) ?: return null
        if (page.scheme !in setOf("http", "https") || page.host.isNullOrEmpty() ||
            uri.scheme != "https" || uri.port != -1 || uri.rawUserInfo != null ||
            uri.rawQuery != null || uri.rawFragment != null || !dnsName.matches(host) ||
            host.substringAfterLast('.').lowercase(Locale.ROOT) in localSuffixes ||
            !directPath.matches(uri.rawPath.orEmpty()) || uri.normalize() != uri ||
            (page.scheme == "https" && host.equals(page.host, ignoreCase = true) && page.port in setOf(-1, 443))
        ) return null
        val mimeType = when (uri.rawPath.substringAfterLast('.').lowercase(Locale.ROOT)) {
            "webm" -> "video/webm"
            "ogv" -> "video/ogg"
            else -> "video/mp4"
        }
        return ExternalVideoMedia(uri.toASCIIString(), mimeType)
    }

    private fun parse(value: String): URI? = runCatching { URI(value) }.getOrNull()
}
