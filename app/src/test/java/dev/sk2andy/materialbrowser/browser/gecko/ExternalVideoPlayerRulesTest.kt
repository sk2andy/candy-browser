package dev.sk2andy.materialbrowser.browser.gecko

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalVideoPlayerRulesTest {
    private val page = "https://watch.example.com/show?private=ignored"

    @Test
    fun acceptsOnlyRecognizedDirectAnonymousTransportShapes() {
        val mp4 = "https://media.example.com/videos/clip-01.mp4"
        val webm = "https://media.example.com/videos/clip-01.WebM"
        assertEquals(ExternalVideoMedia(mp4, "video/mp4"), ExternalVideoPlayerRules.mediaForHandoff(mp4, page))
        assertEquals(ExternalVideoMedia(webm, "video/webm"), ExternalVideoPlayerRules.mediaForHandoff(webm, page))
    }

    @Test
    fun rejectsSignedEncodedLocalOpaqueSameOriginAndNavigationTargets() {
        listOf(
            "http://media.example.com/clip.mp4",
            "https://media.example.com/clip.mp4?token=short",
            "https://media.example.com/clip.mp4#t=2",
            "https://login:password@media.example.com/clip.mp4",
            "https://media.example.com:8443/clip.mp4",
            "https://media.example.com/session%2Fsecret/clip.mp4",
            "https://media.example.com/video/../clip.mp4",
            "https://media.local/clip.mp4",
            "https://localhost/clip.mp4",
            "https://127.0.0.1/clip.mp4",
            "https://[::1]/clip.mp4",
            "https://watch.example.com/clip.mp4",
            "https://media.example.com/watch",
            "https://media.example.com/manifest.m3u8",
            "blob:https://media.example.com/clip.mp4",
            "data:video/mp4,abc",
            "content://media.example.com/clip.mp4",
        ).forEach { url -> assertNull(url, ExternalVideoPlayerRules.mediaForHandoff(url, page)) }
        assertNull(ExternalVideoPlayerRules.mediaForHandoff("https://media.example.com/clip.mp4", null))
    }
}
