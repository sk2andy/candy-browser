package dev.sk2andy.materialbrowser.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import dev.sk2andy.materialbrowser.DownloadsActivity
import dev.sk2andy.materialbrowser.data.DownloadRepository
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Actual DownloadsActivity, synthetic files only. Stock and final use the same test APK/fixture. */
@RunWith(AndroidJUnit4::class)
class DownloadHistoryActivityInstrumentedTest {
    @get:Rule val composeRule = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val resolver = context.contentResolver
    private val evidenceDir = File(context.getExternalFilesDir(null), "download-history-evidence").apply { mkdirs() }

    @Test
    fun stockClearRemovesFile() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("stockHistory") == "true")
        val a = fixture("Candy-Manual.txt")
        try {
            ActivityScenario.launch(DownloadsActivity::class.java).use {
                val id = -android.content.ContentUris.parseId(a) - 1
                waitForRow(id)
                composeRule.onNodeWithTag(DownloadsScreenTestTags.Clear).performClick()
                composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearDialog).assertIsDisplayed()
                screenshot("stock-clear.png")
                composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearConfirm).performClick()
                composeRule.waitUntil(10_000) { resolver.query(a, arrayOf(MediaStore.Downloads._ID), null, null, null)?.use { !it.moveToFirst() } == true }
                assertFalse(canRead(a))
            }
        } finally { resolver.delete(a, null, null) }
    }

    @Test
    fun listOnlyAndExplicitDeleteThroughActualActivity() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("stockHistory") != "true")
        val a = fixture("Candy-Manual.txt")
        val b = fixture("Candy-Report.txt")
        val c = fixture("Candy-Archive.txt")
        val idA = -android.content.ContentUris.parseId(a) - 1
        val idB = -android.content.ContentUris.parseId(b) - 1
        val idC = -android.content.ContentUris.parseId(c) - 1
        try {
            ActivityScenario.launch(DownloadsActivity::class.java).use {
                waitForRow(idA)
                waitForRow(idB)
                waitForRow(idC)
                longPressRow(idA)
                composeRule.onNodeWithTag(DownloadsScreenTestTags.download(idB)).performClick()
                screenshot("selection.png")
                composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearSelected).performClick()
                screenshot("list-only.png")
                composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearConfirm).performClick()
                composeRule.waitUntil(10_000) { DownloadRepository(context).historySnapshot().none { it.id == idA || it.id == idB } }
                composeRule.waitUntil(10_000) { composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag(DownloadsScreenTestTags.download(idA))).fetchSemanticsNodes().isEmpty() }
                assertEquals("Candy synthetic fixture", read(a))
                assertEquals("Candy synthetic fixture", read(b))
                assertEquals("Candy synthetic fixture", read(c))
                screenshot("list-only-result.png")
                longPressRow(idC)
                composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearSelected).performClick()
                composeRule.onNodeWithTag(DownloadsScreenTestTags.DeleteFiles).performClick()
                screenshot("delete-confirm.png")
                assertTrue(canRead(c))
                composeRule.onNodeWithTag(DownloadsScreenTestTags.DeleteConfirm).performClick()
                composeRule.waitUntil(10_000) { !canRead(c) }
                assertEquals("Candy synthetic fixture", read(a))
                assertEquals("Candy synthetic fixture", read(b))
            }
        } finally { listOf(a,b,c).forEach { resolver.delete(it, null, null) } }
    }

    @Test
    fun seedRestartFixture() {
        val uri = fixture("Candy-Restart.txt")
        val row = DownloadRepository(context).historySnapshot().single { it.id == -android.content.ContentUris.parseId(uri) - 1 }
        assertTrue(DownloadRepository(context).removeFromHistory(listOf(row)))
        assertTrue(canRead(uri))
        File(context.noBackupFilesDir, "download-history-restart-test").writeText(uri.toString())
    }

    @Test
    fun verifyRestartFixture() {
        val marker = File(context.noBackupFilesDir, "download-history-restart-test")
        assumeTrue(marker.exists())
        val uri = Uri.parse(marker.readText())
        val id = -android.content.ContentUris.parseId(uri) - 1
        try {
            ActivityScenario.launch(DownloadsActivity::class.java).use {
                composeRule.waitUntil(10_000) { DownloadRepository(context).snapshot().any { it.id == id } }
                assertFalse(DownloadRepository(context).historySnapshot().any { it.id == id })
                composeRule.waitForIdle()
                composeRule.onNodeWithTag(DownloadsScreenTestTags.download(id)).assertDoesNotExist()
                assertEquals("Candy synthetic fixture", read(uri))
            }
        } finally { resolver.delete(uri, null, null); marker.delete() }
    }

    private fun fixture(name: String): Uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/CandyHistoryTest")
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.IS_PENDING, 1)
        })).also { uri ->
        resolver.openOutputStream(uri, "w")!!.use { it.write("Candy synthetic fixture".encodeToByteArray()) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
    }

    private fun read(uri: Uri): String = resolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
    private fun canRead(uri: Uri): Boolean = runCatching { read(uri) }.isSuccess
    private fun screenshot(name: String) {
        composeRule.waitForIdle()
        // Window/dialog and passive checkbox visuals finish on the real Android frame clock.
        android.os.SystemClock.sleep(750)
        composeRule.waitForIdle()
        requireNotNull(instrumentation.uiAutomation.takeScreenshot()).let { bitmap ->
            try {
                File(evidenceDir, name).outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally { bitmap.recycle() }
        }
    }
    private fun longPressRow(id: Long) {
        val center = composeRule.onNodeWithTag(DownloadsScreenTestTags.download(id)).fetchSemanticsNode().boundsInWindow.center
        val device = UiDevice.getInstance(instrumentation)
        // Real-duration input, not a virtual Compose-clock hold, because this is the actual activity.
        assertTrue(device.swipe(center.x.toInt(), center.y.toInt(), center.x.toInt(), center.y.toInt(), 170))
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearSelected).assertIsDisplayed()
    }
    private fun waitForRow(id: Long) {
        composeRule.waitUntil(10_000) { composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag(DownloadsScreenTestTags.download(id))).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag(DownloadsScreenTestTags.download(id)).assertIsDisplayed()
    }
}
