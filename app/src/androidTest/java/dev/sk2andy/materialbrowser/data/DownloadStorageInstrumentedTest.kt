package dev.sk2andy.materialbrowser.data

import android.app.DownloadManager
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.actions.BrowserDownloadManager
import dev.sk2andy.materialbrowser.browser.actions.DownloadActionResult
import dev.sk2andy.materialbrowser.browser.gecko.MediaStoreDownloadStreamSink
import java.net.ServerSocket
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadStorageInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = BrowserSessionStore(context)
    private val storage = DownloadStorage(context)

    @Test
    fun unavailableCardIsNotSubstitutedWithInternalStorage() {
        val name = "candy-missing-${UUID.randomUUID()}.bin"
        val url = "https://downloads.example.invalid/$name"
        val originalSettings = store.loadDownloadSettings()
        val settings = BrowserDownloadSettings(removableVolumeName = "missing-${UUID.randomUUID()}")
        try {
            store.saveDownloadSettings(settings)
            assertFalse(storage.isAvailable(settings))
            val failure = runCatching { MediaStoreDownloadStreamSink(context).open(name, "application/octet-stream") }
            failure.getOrNull()?.abort()
            assertTrue(failure.exceptionOrNull() is DownloadStorage.Unavailable)
            val request = requireNotNull(BrowserDownloadRequestFactory.create(url = url))
            assertEquals(
                DownloadActionResult.Failed(context.getString(R.string.error_download_storage_unavailable)),
                BrowserDownloadManager(context).enqueue(request),
            )
            assertFalse(DownloadRepository(context).snapshot().any { it.name == name })
        } finally {
            store.saveDownloadSettings(originalSettings)
        }
    }

    @Test
    fun committedStreamCanBeReopenedAndDeletedFromTheSelectedCard() {
        val volume = removableVolume()
        val originalSettings = store.loadDownloadSettings()
        val name = "candy-stream-${UUID.randomUUID()}.txt"
        val content = "Candy removable storage fixture".encodeToByteArray()
        var writtenUri: Uri? = null
        try {
            store.saveDownloadSettings(BrowserDownloadSettings(removableVolumeName = volume.name))
            MediaStoreDownloadStreamSink(context).open(name, "text/plain").use { entry ->
                writtenUri = entry.uri
                assertEquals(volume.name, MediaStore.getVolumeName(entry.uri))
                entry.output.write(content)
                entry.commit()
            }

            val repository = DownloadRepository(context)
            val completed = repository.historySnapshot().single { it.name == name }
            val reopened = requireNotNull(repository.contentUri(completed))
            assertEquals(volume.name, MediaStore.getVolumeName(reopened))
            assertArrayEquals(content, context.contentResolver.openInputStream(reopened)!!.use { it.readBytes() })
            assertTrue(repository.deleteFiles(listOf(completed)))
            assertFalse(DownloadRepository(context).snapshot().any { it.name == name })
            assertFalse(runCatching { context.contentResolver.openInputStream(reopened)!!.use { it.read() } }.isSuccess)
        } finally {
            writtenUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            store.saveDownloadSettings(originalSettings)
        }
    }

    @Test
    fun abortRemovesPendingStreamOnTheSelectedCard() {
        val volume = removableVolume()
        val originalSettings = store.loadDownloadSettings()
        val name = "candy-abort-${UUID.randomUUID()}.bin"
        try {
            store.saveDownloadSettings(BrowserDownloadSettings(removableVolumeName = volume.name))
            MediaStoreDownloadStreamSink(context).open(name, "application/octet-stream").use { entry ->
                assertEquals(volume.name, MediaStore.getVolumeName(entry.uri))
                entry.output.write(byteArrayOf(1, 2, 3))
                entry.abort()
                context.contentResolver.query(entry.uri, arrayOf(MediaStore.Downloads._ID), null, null, null)
                    ?.use { cursor -> assertFalse(cursor.moveToFirst()) }
            }
            assertFalse(DownloadRepository(context).snapshot().any { it.name == name })
        } finally {
            store.saveDownloadSettings(originalSettings)
        }
    }

    @Test
    fun platformHttpDownloadUsesTheSelectedCard() {
        val volume = removableVolume()
        val originalSettings = store.loadDownloadSettings()
        val name = "candy-http-${UUID.randomUUID()}.bin"
        val manager = context.getSystemService(DownloadManager::class.java)
        var downloadId: Long? = null
        try {
            store.saveDownloadSettings(BrowserDownloadSettings(removableVolumeName = volume.name))
            ServerSocket(0).use { server ->
                val fixture = Thread {
                    runCatching {
                        server.accept().use { client ->
                            client.getOutputStream().write(
                                "HTTP/1.1 200 OK\r\nContent-Length: 4\r\nConnection: close\r\n\r\ndata"
                                    .encodeToByteArray(),
                            )
                        }
                    }
                }.apply {
                    isDaemon = true
                    start()
                }
                val repository = DownloadRepository(context)
                val request = requireNotNull(
                    BrowserDownloadRequestFactory.create(url = "http://127.0.0.1:${server.localPort}/$name"),
                )
                val result = BrowserDownloadManager(context).enqueue(request)
                assertTrue(result.toString(), result is DownloadActionResult.Enqueued)
                val id = (result as DownloadActionResult.Enqueued).id
                downloadId = id
                val deadline = SystemClock.elapsedRealtime() + 20_000
                var observed = repository.snapshot().firstOrNull { it.id == id }
                while (observed?.status?.isTerminal != true && SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(100)
                    observed = repository.snapshot().firstOrNull { it.id == id }
                }
                assertEquals(DownloadStatus.Successful, observed?.status)
                val destination = manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
                    check(cursor.moveToFirst())
                    Uri.parse(cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)))
                }
                assertEquals(volume.name, storageVolumeNameFor(destination))
                val completed = repository.historySnapshot().single { it.id == id }
                val uri = requireNotNull(repository.contentUri(completed))
                assertArrayEquals("data".encodeToByteArray(), context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
                assertTrue(repository.deleteFiles(listOf(completed)))
                assertFalse(repository.snapshot().any { it.id == id })
                assertFalse(runCatching { context.contentResolver.openInputStream(uri)!!.use { it.read() } }.isSuccess)
                fixture.join(1_000)
            }
        } finally {
            downloadId?.let { manager.remove(it) }
            store.saveDownloadSettings(originalSettings)
        }
    }

    @Test
    fun historyRemovalKeepsBytesOnRemovableVolume() {
        val volume = removableVolume()
        val originalSettings = store.loadDownloadSettings()
        val name = "candy-hide-${UUID.randomUUID()}.bin"
        var uri: Uri? = null
        try {
            store.saveDownloadSettings(BrowserDownloadSettings(removableVolumeName = volume.name))
            MediaStoreDownloadStreamSink(context).open(name, "application/octet-stream").use { entry ->
                uri = entry.uri
                entry.output.write(byteArrayOf(7, 8, 9))
                entry.commit()
            }
            val repository = DownloadRepository(context)
            val row = repository.historySnapshot().single { it.name == name }
            assertEquals(volume.name, row.mediaStoreVolumeName)
            val exact = requireNotNull(repository.contentUri(row))
            assertTrue(repository.removeFromHistory(listOf(row)))
            assertFalse(DownloadRepository(context).historySnapshot().any { it.name == name })
            assertTrue(repository.snapshot().any { it.name == name })
            assertArrayEquals(byteArrayOf(7, 8, 9), context.contentResolver.openInputStream(exact)!!.use { it.readBytes() })
        } finally {
            uri?.let { context.contentResolver.delete(it, null, null) }
            store.saveDownloadSettings(originalSettings)
        }
    }

    private fun removableVolume(): RemovableDownloadVolume {
        val volume = storage.availableRemovableVolumes().firstOrNull()
        if (InstrumentationRegistry.getArguments().getString("requireRemovableDownloadVolume") == "true") {
            return checkNotNull(volume) { "A writable removable MediaStore volume is required" }
        }
        assumeNotNull(volume)
        return checkNotNull(volume)
    }

    private fun storageVolumeNameFor(uri: Uri): String? {
        val file = java.io.File(requireNotNull(uri.path))
        val manager = context.getSystemService(android.os.storage.StorageManager::class.java)
        return manager.getStorageVolume(file)?.mediaStoreVolumeName
    }
}
