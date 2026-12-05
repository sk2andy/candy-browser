package dev.sk2andy.materialbrowser.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserDownloadSettingsTest {
    @Test
    fun `defaults to built in without session sharing`() {
        val settings = BrowserDownloadSettings()

        assertEquals(DownloadManagerMode.BuiltIn, settings.managerMode)
        assertNull(settings.externalManagerId)
        assertFalse(settings.shareSessionDataWithOneDm)
        assertFalse(settings.shareSessionDataWithFluxDown)
        assertNull(settings.downloadSubdirectory)
        assertNull(settings.removableVolumeName)
    }

    @Test
    fun `external mode without valid target falls back to built in`() {
        val settings = BrowserDownloadSettings(
            managerMode = DownloadManagerMode.External,
            externalManagerId = "\n",
            shareSessionDataWithOneDm = true,
            shareSessionDataWithFluxDown = true,
        ).normalized()

        assertEquals(DownloadManagerMode.BuiltIn, settings.managerMode)
        assertNull(settings.externalManagerId)
        assertTrue(settings.shareSessionDataWithOneDm)
        assertTrue(settings.shareSessionDataWithFluxDown)
    }

    @Test
    fun `session sharing preferences remain independent during normalization`() {
        val fluxDownSettings = BrowserDownloadSettings(
            shareSessionDataWithFluxDown = true,
        ).normalized()
        val oneDmSettings = BrowserDownloadSettings(
            shareSessionDataWithOneDm = true,
        ).normalized()

        assertTrue(fluxDownSettings.shareSessionDataWithFluxDown)
        assertFalse(fluxDownSettings.shareSessionDataWithOneDm)
        assertTrue(oneDmSettings.shareSessionDataWithOneDm)
        assertFalse(oneDmSettings.shareSessionDataWithFluxDown)
    }

    @Test
    fun `unknown mode wire value falls back to built in`() {
        assertEquals(DownloadManagerMode.BuiltIn, DownloadManagerMode.fromStableId("future"))
    }

    @Test
    fun `download subdirectory is normalized and unsafe paths fall back to root`() {
        assertEquals(
            "Candy/Images",
            BrowserDownloadSettings(downloadSubdirectory = " /Candy/Images/ ")
                .normalized()
                .downloadSubdirectory,
        )
        assertNull(
            BrowserDownloadSettings(downloadSubdirectory = "Candy/ .. /Secrets")
                .normalized()
                .downloadSubdirectory,
        )
    }

    @Test
    fun `only specific removable volume names are persisted`() {
        val settings = BrowserDownloadSettings(downloadSubdirectory = "Candy", removableVolumeName = " A123-F456 ")
            .normalized()

        assertEquals("a123-f456", settings.removableVolumeName)
        assertEquals("Candy", settings.downloadSubdirectory)
        listOf("", "external", "EXTERNAL_PRIMARY", "internal", "/storage/a123-f456", "../a123", "a".repeat(65))
            .forEach { value ->
                assertNull(value, BrowserDownloadSettings(removableVolumeName = value).normalized().removableVolumeName)
            }
    }

    @Test
    fun `destination paths stay inside downloads`() {
        assertEquals("Download", DownloadDirectoryRules.mediaStoreRelativePath(null))
        assertEquals(
            "Download/Candy/Images",
            DownloadDirectoryRules.mediaStoreRelativePath("Candy/Images"),
        )
        assertEquals(
            "Candy/Images/file.pdf",
            DownloadDirectoryRules.downloadManagerFilePath("Candy/Images", "file.pdf"),
        )
    }
}
