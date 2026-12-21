package dev.sk2andy.materialbrowser.browser.gecko

import dev.sk2andy.materialbrowser.data.AppLogEvent
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineFailureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mozilla.geckoview.WebRequestError

class GeckoNavigationFailureRulesTest {
    @Test
    fun `offline error stays distinct from unknown host`() {
        assertEquals(
            BrowserEngineFailureKind.Offline,
            GeckoNavigationFailureRules.kindForErrorCode(WebRequestError.ERROR_OFFLINE),
        )
        assertEquals(
            BrowserEngineFailureKind.UnknownHost,
            GeckoNavigationFailureRules.kindForErrorCode(WebRequestError.ERROR_UNKNOWN_HOST),
        )
    }

    @Test
    fun `other transport errors remain generic`() {
        assertEquals(
            BrowserEngineFailureKind.Other,
            GeckoNavigationFailureRules.kindForErrorCode(WebRequestError.ERROR_NET_TIMEOUT),
        )
    }

    @Test
    fun `only HTTPS upgrade failure exposes HTTP exception`() {
        assertEquals(
            BrowserEngineFailureKind.HttpsOnly,
            GeckoNavigationFailureRules.kindForErrorCode(WebRequestError.ERROR_HTTPS_ONLY),
        )
        listOf(
            WebRequestError.ERROR_SECURITY_BAD_CERT,
            WebRequestError.ERROR_SECURITY_SSL,
            WebRequestError.ERROR_BAD_HSTS_CERT,
        ).forEach { errorCode ->
            assertEquals(
                BrowserEngineFailureKind.Other,
                GeckoNavigationFailureRules.kindForErrorCode(errorCode),
            )
        }
    }

    @Test
    fun `app logs distinguish transport failures without changing navigation policy`() {
        val expected = mapOf(
            WebRequestError.ERROR_UNKNOWN_HOST to AppLogEvent.GeckoNavigationDnsFailed,
            WebRequestError.ERROR_SECURITY_BAD_CERT to AppLogEvent.GeckoNavigationTlsFailed,
            WebRequestError.ERROR_SECURITY_SSL to AppLogEvent.GeckoNavigationTlsFailed,
            WebRequestError.ERROR_BAD_HSTS_CERT to AppLogEvent.GeckoNavigationTlsFailed,
            WebRequestError.ERROR_NET_TIMEOUT to AppLogEvent.GeckoNavigationTimedOut,
            WebRequestError.ERROR_CONNECTION_REFUSED to AppLogEvent.GeckoNavigationConnectionFailed,
            WebRequestError.ERROR_NET_RESET to AppLogEvent.GeckoNavigationConnectionFailed,
            WebRequestError.ERROR_NET_INTERRUPT to AppLogEvent.GeckoNavigationConnectionFailed,
            WebRequestError.ERROR_OFFLINE to AppLogEvent.GeckoNavigationOffline,
        )
        expected.forEach { (code, event) ->
            assertEquals(event, GeckoNavigationFailureRules.appLogEvent(code))
        }
        assertNull(GeckoNavigationFailureRules.appLogEvent(WebRequestError.ERROR_HTTPS_ONLY))
        assertNull(GeckoNavigationFailureRules.appLogEvent(WebRequestError.ERROR_UNKNOWN))
    }
}
