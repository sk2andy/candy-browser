package dev.sk2andy.materialbrowser.browser.gecko

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExternalVideoPlayerLauncherInstrumentedTest {
    private val media = ExternalVideoMedia("https://media.example.com/video/clip.mp4", "video/mp4")

    @Test
    @Suppress("DEPRECATION")
    fun packagesOnlyUriAndVideoTypeInNoDefaultChooser() {
        var launched: Intent? = null
        val opened = launchExternalVideoChooser(media, { view ->
            assertEquals(Intent.ACTION_VIEW, view.action)
            assertEquals(media.url, view.dataString)
            assertEquals(media.mimeType, view.type)
            assertNull(view.extras)
            assertNull(view.clipData)
            assertEquals(0, view.flags)
            assertNull(view.component)
            assertNull(view.getPackage())
            true
        }) { launched = it }
        assertTrue(opened)
        assertEquals(Intent.ACTION_CHOOSER, launched?.action)
        assertFalse(requireNotNull(launched).getBooleanExtra(Intent.EXTRA_AUTO_LAUNCH_SINGLE_CHOICE, true))
        assertNotNull(launched?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
    }

    @Test
    fun doesNotStartChooserWithoutMatchingHandlerAndToleratesDisappearingHandler() {
        assertFalse(launchExternalVideoChooser(media, { false }) {
            error("Must not start an empty chooser")
        })
        assertFalse(launchExternalVideoChooser(media, { true }) {
            throw ActivityNotFoundException()
        })
    }
}
