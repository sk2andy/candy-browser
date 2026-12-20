package dev.sk2andy.materialbrowser.browser.gecko

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeckoDownloadResponseRulesTest {
    @Test
    fun `resume recognizes the byte range unit irrespective of ASCII case`() {
        assertTrue(GeckoDownloadResponseRules.matchesResumeContentRange("bYtEs 50-99/100", 50L, 100L))
    }

    @Test
    fun `resume rejects a wrong unit offset end or total`() {
        listOf("items 50-99/100", "byteſ 50-99/100", "bytes 49-99/100", "bytes 50-98/100", "bytes 50-99/101", null)
            .forEach { range ->
                assertFalse(GeckoDownloadResponseRules.matchesResumeContentRange(range, 50L, 100L))
            }
    }

    @Test
    fun `an initial range must cover the entire known representation`() {
        assertEquals(10L, GeckoDownloadResponseRules.completeInitialContentRangeSize("Bytes 0-9/10"))
        listOf(
            "bytes 5-9/10", "bytes 0-4/10", "bytes 0-9/*", "bytes 0-9/+10",
            "bytes 0-0/0", "bytes 0-9/9223372036854775808", "items 0-9/10", null,
        ).forEach { range ->
            assertNull(range, GeckoDownloadResponseRules.completeInitialContentRangeSize(range))
        }
    }

    @Test
    fun `blob response without HTTP status is accepted`() {
        assertFalse(
            GeckoDownloadResponseRules.shouldRejectStatus(
                uri = "blob:https://example.com/generated-image",
                statusCode = 0,
                allowHttpErrors = false,
            ),
        )
    }

    @Test
    fun `network response without successful HTTP status is rejected`() {
        assertTrue(
            GeckoDownloadResponseRules.shouldRejectStatus(
                uri = "https://example.com/download",
                statusCode = 0,
                allowHttpErrors = false,
            ),
        )
    }

    @Test
    fun `non blob response without successful status is rejected`() {
        assertTrue(
            GeckoDownloadResponseRules.shouldRejectStatus(
                uri = "data:application/octet-stream;base64,AA==",
                statusCode = 0,
                allowHttpErrors = false,
            ),
        )
    }

    @Test
    fun `blob HTTP error is rejected`() {
        assertTrue(
            GeckoDownloadResponseRules.shouldRejectStatus(
                uri = "blob:https://example.com/generated-image",
                statusCode = 404,
                allowHttpErrors = false,
            ),
        )
    }

    @Test
    fun `allowed HTTP errors bypass status validation`() {
        assertFalse(
            GeckoDownloadResponseRules.shouldRejectStatus(
                uri = "https://example.com/download",
                statusCode = 404,
                allowHttpErrors = true,
            ),
        )
    }
}
