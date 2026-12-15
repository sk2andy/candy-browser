package dev.sk2andy.materialbrowser.browser.gecko

import dev.sk2andy.materialbrowser.browser.BrowserEngineNavigationTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmoExtensionInstallRulesTest {
    @Test
    fun `clicked official package is offered without the attribution query`() {
        val request = click.copy(url = "$packageUrl?src=dp-btn-primary")
        assertEquals(packageUrl, AmoExtensionInstallRules.offerUrl(request, addonPage))
        assertEquals(
            packageUrl,
            AmoExtensionInstallRules.offerUrl(request.copy(target = BrowserEngineNavigationTarget.New), addonPage),
        )
    }

    @Test
    fun `only real initial link navigations from the official document qualify`() {
        for (request in listOf(
            click.copy(hasUserGesture = false),
            click.copy(isRedirect = true),
            click.copy(isDirectNavigation = true),
            click.copy(target = BrowserEngineNavigationTarget.None),
            click.copy(triggerUri = null),
            click.copy(triggerUri = "https://example.com/iframe"),
            click.copy(triggerUri = "http://addons.mozilla.org"),
        )) {
            assertNull(AmoExtensionInstallRules.offerUrl(request, addonPage))
        }
        for (page in listOf(
            null,
            "https://example.com/android/addon/darkreader/",
            "https://addons.mozilla.org.example.com/en-US/android/addon/darkreader/",
            "https://addons.mozilla.org/en-US/android/search/",
        )) {
            assertNull(AmoExtensionInstallRules.offerUrl(click, page))
        }
    }

    @Test
    fun `only the official numeric file endpoint is eligible`() {
        for (url in listOf(
            "https://example.com/firefox/downloads/file/123/sample.xpi",
            "https://addons.mozilla.org.example.com/firefox/downloads/file/123/sample.xpi",
            "https://addons.mozilla.org@example.com/firefox/downloads/file/123/sample.xpi",
            "https://user@addons.mozilla.org/firefox/downloads/file/123/sample.xpi",
            "https://addons.mozilla.org:8443/firefox/downloads/file/123/sample.xpi",
            "https://addons.mozilla.org/firefox/downloads/file/test/sample.xpi",
            "https://addons.mozilla.org/firefox/downloads/file/123/sub/sample.xpi",
            "https://addons.mozilla.org/firefox/downloads/file/123/sample%2Fxpi.xpi",
            "https://addons.mozilla.org/firefox/downloads/file/123/sample.zip",
            "$packageUrl#ignored",
        )) {
            assertNull(AmoExtensionInstallRules.offerUrl(click.copy(url = url), addonPage))
        }
    }

    private val addonPage = "https://addons.mozilla.org/en-US/android/addon/darkreader/"
    private val packageUrl = "https://addons.mozilla.org/firefox/downloads/file/123/sample.xpi"
    private val click = GeckoMainFrameNavigationRequest(
        url = packageUrl,
        isRedirect = false,
        hasUserGesture = true,
        isDirectNavigation = false,
        triggerUri = "https://addons.mozilla.org",
    )
}
