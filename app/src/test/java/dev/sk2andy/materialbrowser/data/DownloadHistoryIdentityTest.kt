package dev.sk2andy.materialbrowser.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadHistoryIdentityTest {
    @Test
    fun identityIsOpaqueAndLengthPrefixed() {
        val first = downloadHistoryKey("volume", "id-1", "version", "1", "2")
        assertEquals(first, downloadHistoryKey("volume", "id-1", "version", "1", "2"))
        assertTrue(first.matches(Regex("[0-9a-f]{64}")))
        assertNotEquals(first, downloadHistoryKey("volume2", "id-1", "version", "1", "2"))
        assertNotEquals(first, downloadHistoryKey("volume", "id-1", "new-version", "1", "2"))
        assertNotEquals(first, downloadHistoryKey("volume", "id-1", "version", "1", "3"))
        assertNotEquals(downloadHistoryKey("ab", "c"), downloadHistoryKey("a", "bc"))
        assertNotEquals(downloadHistoryKey(null), downloadHistoryKey(""))
    }

    @Test
    fun onlySameTerminalIdentityCanBeSelected() {
        val entry = DownloadEntry(1L, "same", "", DownloadStatus.Successful, 1, 1, 1, "text/plain",
            historyKey = downloadHistoryKey("first"))
        assertTrue(entry.matchesHistorySelection(entry.copy()))
        assertFalse(entry.matchesHistorySelection(entry.copy(status = DownloadStatus.Running)))
        assertFalse(entry.matchesHistorySelection(entry.copy(historyKey = downloadHistoryKey("second"))))
        assertFalse(entry.matchesHistorySelection(entry.copy(historyKey = null)))
        assertFalse(entry.matchesHistorySelection(entry.copy(mediaStoreVolumeName = "another")))
    }
}
