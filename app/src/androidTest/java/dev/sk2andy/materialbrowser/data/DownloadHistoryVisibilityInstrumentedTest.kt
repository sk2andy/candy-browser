package dev.sk2andy.materialbrowser.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadHistoryVisibilityInstrumentedTest {
    @Test
    fun invalidOrOversizedMarkersRejectWritesWithoutDroppingBytes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.noBackupFilesDir, DownloadHistoryVisibilityStore.FILE_NAME)
        val original = if (file.exists()) file.readBytes() else null
        try {
            val store = DownloadHistoryVisibilityStore(context)
            file.writeText("invalid")
            assertEquals(emptySet<String>(), store.hidden())
            assertFalse(store.hide(setOf(downloadHistoryKey("new"))))
            assertEquals("invalid", file.readText())
            val full = (1..DownloadHistoryVisibilityStore.MAX_RECORDS).joinToString("\n") { downloadHistoryKey(it.toString()) }
            file.writeText(full)
            assertEquals(DownloadHistoryVisibilityStore.MAX_RECORDS, store.hidden().size)
            assertFalse(store.hide(setOf(downloadHistoryKey("new"))))
            assertEquals(full, file.readText())
            assertTrue(store.hide(setOf(downloadHistoryKey("1"))))
            file.writeBytes(ByteArray(full.length + 100))
            assertEquals(emptySet<String>(), store.hidden())
            assertFalse(store.hide(setOf(downloadHistoryKey("new"))))
        } finally {
            if (original == null) file.delete() else file.writeBytes(original)
        }
    }
}
