package dev.sk2andy.materialbrowser.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.data.AppearanceSettings
import dev.sk2andy.materialbrowser.data.DownloadEntry
import dev.sk2andy.materialbrowser.data.DownloadStatus
import dev.sk2andy.materialbrowser.data.DownloadTimeFilter
import dev.sk2andy.materialbrowser.ui.theme.MaterialBrowserTheme
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadsScreenInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsNewestFirstProgressAndFiltersByTextAndTime() {
        val now = System.currentTimeMillis()
        val old = LocalDate.now(ZoneId.systemDefault()).minusDays(40)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val running = entry(
            id = 1,
            name = "Candy-browser.apk",
            status = DownloadStatus.Running,
            bytes = 40,
            total = 100,
            lastModified = now,
        )
        val completed = entry(
            id = 2,
            name = "Manual.pdf",
            status = DownloadStatus.Successful,
            lastModified = now - 1_000,
        )
        val failed = entry(
            id = 3,
            name = "Old-archive.zip",
            status = DownloadStatus.Failed,
            lastModified = old,
        )
        composeRule.setContent {
            MaterialBrowserTheme(settings = AppearanceSettings()) {
                DownloadsScreen(
                    downloads = listOf(failed, completed, running),
                    onClearFinished = {},
                    onOpenDownload = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag(DownloadsScreenTestTags.progress(running.id))
            .assertIsDisplayed()
        val runningTop = composeRule.onNodeWithTag(DownloadsScreenTestTags.download(running.id))
            .fetchSemanticsNode().boundsInRoot.top
        val completedTop = composeRule.onNodeWithTag(DownloadsScreenTestTags.download(completed.id))
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(runningTop < completedTop)

        composeRule.onNodeWithTag(DownloadsScreenTestTags.SearchField)
            .performTextInput("manual")
        composeRule.onNodeWithTag(DownloadsScreenTestTags.download(completed.id)).assertIsDisplayed()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.download(running.id)).assertDoesNotExist()

        composeRule.onNodeWithTag(DownloadsScreenTestTags.SearchField).performTextReplacement("")
        composeRule.onNodeWithTag(DownloadsScreenTestTags.timeFilter(DownloadTimeFilter.Today))
            .performClick()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.download(failed.id)).assertDoesNotExist()
    }

    @Test
    fun clearConfirmationRemovesTerminalEntriesFromListButKeepsActiveEntry() {
        val cleared = AtomicReference<List<DownloadEntry>>()
        val running = entry(id = 1, name = "active.bin", status = DownloadStatus.Running)
        val completed = entry(id = 2, name = "done.pdf", status = DownloadStatus.Successful)
        val failed = entry(id = 3, name = "failed.zip", status = DownloadStatus.Failed)
        composeRule.setContent {
            MaterialBrowserTheme(settings = AppearanceSettings()) {
                DownloadsScreen(
                    downloads = listOf(running, completed, failed),
                    onClearFinished = cleared::set,
                    onOpenDownload = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithTag(DownloadsScreenTestTags.Clear).performClick()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearDialog).assertIsDisplayed()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearConfirm).performClick()

        assertEquals(listOf(completed, failed), cleared.get())
    }

    @Test
    fun filteredClearKeepsHiddenFilesAndUsesConfirmedEntriesDuringPolling() {
        val cleared = AtomicReference<List<DownloadEntry>>()
        val first = entry(id = 1, name = "alpha.bin", status = DownloadStatus.Successful)
        val second = entry(id = 2, name = "alpha (1).bin", status = DownloadStatus.Successful)
        val hidden = entry(id = 3, name = "hello.txt", status = DownloadStatus.Successful)
        val running = entry(id = 4, name = "slow.bin", status = DownloadStatus.Running)
        val downloads = mutableStateOf(listOf(first, second, hidden, running))
        composeRule.setContent {
            MaterialBrowserTheme {
                DownloadsScreen(
                    downloads = downloads.value,
                    onClearFinished = cleared::set,
                    onOpenDownload = {},
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag(DownloadsScreenTestTags.SearchField).performTextInput("alpha")
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearAll)
            .assertTextEquals(resources.getString(R.string.downloads_clear_all, 3))
        composeRule.onNodeWithTag(DownloadsScreenTestTags.Clear)
            .assertTextEquals(resources.getQuantityString(R.plurals.downloads_clear_matches, 2, 2))
            .performClick()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearDialog).assertIsDisplayed()
        composeRule.runOnIdle {
            downloads.value += entry(id = 5, name = "alpha-new.bin", status = DownloadStatus.Successful)
        }
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearConfirm).performClick()

        assertEquals(setOf(first, second), cleared.get().toSet())
    }

    @Test
    fun narrowLargeTextTimeFilterRequiresExplicitClearAllToIncludeHiddenFiles() {
        val cleared = AtomicReference<List<DownloadEntry>>()
        val yesterday = LocalDate.now().minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val old = entry(id = 1, name = "hello.txt", status = DownloadStatus.Successful, lastModified = yesterday)
        val active = entry(id = 2, name = "running.bin", status = DownloadStatus.Running)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.5f)) {
                MaterialBrowserTheme {
                    Box(Modifier.width(320.dp)) {
                        DownloadsScreen(
                            downloads = listOf(old, active),
                            onClearFinished = cleared::set,
                            onOpenDownload = {},
                            onBack = {},
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag(DownloadsScreenTestTags.timeFilter(DownloadTimeFilter.Today)).performClick()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.Clear).assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearAll).assertIsDisplayed().performClick()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearConfirm).performClick()
        assertEquals(listOf(old), cleared.get())
    }

    @Test
    fun activeRowsOfferOnlySupportedControlsAndDispatchActions() {
        val cancelled = AtomicReference<DownloadEntry>()
        val toggled = AtomicReference<DownloadEntry>()
        val system = entry(id = 1, name = "system.bin", status = DownloadStatus.Running)
        val gecko = entry(id = -2, name = "gecko.bin", status = DownloadStatus.Paused)
            .copy(supportsPause = true, supportsCancel = true)
        val done = entry(id = 3, name = "done.bin", status = DownloadStatus.Successful)
        composeRule.setContent {
            MaterialBrowserTheme(settings = AppearanceSettings()) {
                DownloadsScreen(
                    downloads = listOf(system, gecko, done),
                    onClearFinished = {},
                    onOpenDownload = {},
                    onBack = {},
                    onCancelDownload = cancelled::set,
                    onTogglePauseDownload = toggled::set,
                )
            }
        }

        composeRule.onNodeWithTag(DownloadsScreenTestTags.pause(system.id)).assertDoesNotExist()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.cancel(system.id)).performClick()
        assertEquals(system, cancelled.get())
        composeRule.onNodeWithTag(DownloadsScreenTestTags.pause(gecko.id)).performClick()
        assertEquals(gecko, toggled.get())
        composeRule.onNodeWithTag(DownloadsScreenTestTags.cancel(done.id)).assertDoesNotExist()
    }

    @Test
    fun completedDownloadOpensImmediatelyWhileControlsCollapse() {
        val running = entry(id = 1, name = "active.bin", status = DownloadStatus.Running)
            .copy(supportsPause = true)
        val download = mutableStateOf(running)
        val opened = AtomicReference<DownloadEntry>()
        val cancelled = AtomicReference<DownloadEntry>()
        val toggled = AtomicReference<DownloadEntry>()
        composeRule.setContent {
            MaterialBrowserTheme(settings = AppearanceSettings()) {
                DownloadsScreen(
                    downloads = listOf(download.value),
                    onClearFinished = {},
                    onOpenDownload = opened::set,
                    onBack = {},
                    onCancelDownload = cancelled::set,
                    onTogglePauseDownload = toggled::set,
                )
            }
        }
        composeRule.onNodeWithTag(DownloadsScreenTestTags.pause(running.id)).assertIsEnabled()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.cancel(running.id)).assertIsEnabled()
        val activeHeight = composeRule.onNodeWithTag(DownloadsScreenTestTags.download(running.id))
            .fetchSemanticsNode().boundsInRoot.height
        composeRule.mainClock.autoAdvance = false
        val completed = running.copy(
            status = DownloadStatus.Successful,
            supportsPause = false,
            supportsCancel = false,
        )
        composeRule.runOnIdle { download.value = completed }
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithTag(DownloadsScreenTestTags.pause(running.id)).assertDoesNotExist()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.cancel(running.id)).assertDoesNotExist()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.progress(running.id)).assertDoesNotExist()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.download(running.id))
            .assertIsEnabled()
            .performClick()
        assertEquals(completed, opened.get())
        assertEquals(null, cancelled.get())
        assertEquals(null, toggled.get())

        composeRule.mainClock.advanceTimeBy(1_000)
        val completedHeight = composeRule.onNodeWithTag(DownloadsScreenTestTags.download(running.id))
            .fetchSemanticsNode().boundsInRoot.height
        assertTrue(completedHeight < activeHeight)
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun failedAndCancelledDownloadsRemoveControlsWithoutBecomingOpenable() {
        val running = entry(id = 1, name = "active.bin", status = DownloadStatus.Running)
        val download = mutableStateOf(running)
        val opened = AtomicReference<DownloadEntry>()
        composeRule.setContent {
            MaterialBrowserTheme(settings = AppearanceSettings()) {
                DownloadsScreen(
                    downloads = listOf(download.value),
                    onClearFinished = {},
                    onOpenDownload = opened::set,
                    onBack = {},
                )
            }
        }
        for (terminalStatus in listOf(DownloadStatus.Failed, DownloadStatus.Cancelled)) {
            composeRule.runOnIdle { download.value = running }
            composeRule.onNodeWithTag(DownloadsScreenTestTags.cancel(running.id)).assertIsEnabled()
            composeRule.runOnIdle { download.value = running.copy(status = terminalStatus) }
            composeRule.onNodeWithTag(DownloadsScreenTestTags.cancel(running.id)).assertDoesNotExist()
            composeRule.onNodeWithTag(DownloadsScreenTestTags.progress(running.id)).assertDoesNotExist()
            composeRule.onNodeWithTag(DownloadsScreenTestTags.download(running.id)).performClick()
            assertEquals(null, opened.get())
        }
        assertEquals(null, opened.get())
    }

    @Test
    fun failedDownloadOffersSourceOnlyForSafePublicHttpSource() {
        val failed = entry(id = 8, name = "failed.zip", status = DownloadStatus.Failed)
        val download = mutableStateOf(failed)
        val openedSource = AtomicReference<DownloadEntry>()
        composeRule.setContent {
            MaterialBrowserTheme(settings = AppearanceSettings()) {
                DownloadsScreen(
                    downloads = listOf(download.value),
                    onClearFinished = {},
                    onOpenDownload = {},
                    onOpenSource = openedSource::set,
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag(DownloadsScreenTestTags.openSource(failed.id)).assertIsDisplayed().performClick()
        assertEquals(failed, openedSource.get())

        for (unsafe in listOf(failed.copy(isPrivate = true), failed.copy(source = "blob:https://example.com/id"))) {
            composeRule.runOnIdle { download.value = unsafe }
            composeRule.onNodeWithTag(DownloadsScreenTestTags.openSource(failed.id)).assertDoesNotExist()
        }
    }

    @Test
    fun longPressSelectsTerminalRowsAndRequiresSecondDeleteConfirmation() {
        val now = System.currentTimeMillis()
        val first = entry(1, "one.bin", DownloadStatus.Successful, lastModified = now)
        val second = entry(2, "two.bin", DownloadStatus.Successful, lastModified = now - 1_000)
        val active = entry(3, "active.bin", DownloadStatus.Paused, lastModified = now - 2_000)
        val downloads = mutableStateOf(listOf(first, second, active))
        val opened = AtomicReference<DownloadEntry>()
        val removed = AtomicReference<List<DownloadEntry>>()
        val deleted = AtomicReference<List<DownloadEntry>>()
        composeRule.setContent {
            MaterialBrowserTheme {
                DownloadsScreen(
                    downloads = downloads.value,
                    onClearFinished = removed::set,
                    onDeleteFiles = deleted::set,
                    onOpenDownload = opened::set,
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag(DownloadsScreenTestTags.download(first.id))
            .performTouchInput { longClick() }.assertIsSelected()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.download(second.id))
            .performClick().assertIsSelected()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.download(active.id)).assertIsNotEnabled()
        assertEquals(null, opened.get())
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearSelected).performClick()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.DeleteFiles).performClick()
        assertEquals(null, deleted.get())
        composeRule.runOnIdle {
            downloads.value += entry(4, "new.bin", DownloadStatus.Successful)
        }
        composeRule.onNodeWithTag(DownloadsScreenTestTags.DeleteConfirm).performClick()
        assertEquals(listOf(first, second), deleted.get())
        assertEquals(null, removed.get())
    }

    @Test
    fun listRemovalDoesNotDispatchFileDeletionAndFilterResetsSelection() {
        val first = entry(1, "one.bin", DownloadStatus.Successful)
        val second = entry(2, "two.bin", DownloadStatus.Failed)
        val removed = AtomicReference<List<DownloadEntry>>()
        val deleted = AtomicReference<List<DownloadEntry>>()
        composeRule.setContent {
            MaterialBrowserTheme {
                DownloadsScreen(
                    downloads = listOf(first, second),
                    onClearFinished = removed::set,
                    onDeleteFiles = deleted::set,
                    onOpenDownload = {},
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithTag(DownloadsScreenTestTags.download(second.id)).performTouchInput { longClick() }
            .assertIsSelected()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.SearchField).performTextInput("one")
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearSelected).assertDoesNotExist()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.download(first.id)).assertIsNotSelected()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.Clear).performClick()
        composeRule.onNodeWithTag(DownloadsScreenTestTags.ClearConfirm).performClick()
        assertEquals(listOf(first), removed.get())
        assertEquals(null, deleted.get())
    }

    private fun entry(
        id: Long,
        name: String,
        status: DownloadStatus,
        bytes: Long = 100,
        total: Long = 100,
        lastModified: Long = System.currentTimeMillis(),
    ) = DownloadEntry(
        id = id,
        name = name,
        source = "https://downloads.example/$name",
        status = status,
        bytes = bytes,
        total = total,
        lastModified = lastModified,
        mime = "application/octet-stream",
    )
}
