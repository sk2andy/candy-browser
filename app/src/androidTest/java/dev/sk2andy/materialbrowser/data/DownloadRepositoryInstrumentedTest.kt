package dev.sk2andy.materialbrowser.data

import android.app.DownloadManager
import android.content.ContentValues
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.ServerSocket
import java.util.UUID
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadRepositoryInstrumentedTest {
    private lateinit var context: Context
    private lateinit var resolver: android.content.ContentResolver
    private lateinit var repository: DownloadRepository
    private val mediaUris = mutableListOf<Uri>()
    private val managerIds = mutableListOf<Long>()

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        resolver = context.contentResolver
        repository = DownloadRepository(context)
    }

    @After
    fun cleanFixtures() {
        DownloadRuntimeRegistry.completed(42)
        mediaUris.forEach { uri -> runCatching { resolver.delete(uri, null, null) } }
        if (managerIds.isNotEmpty()) {
            context.getSystemService(DownloadManager::class.java)
                .remove(*managerIds.toLongArray())
        }
    }

    @Test
    fun readsAndClearsCompletedGeckoMediaStoreDownload() {
        val name = "candy-gecko-${UUID.randomUUID()}.txt"
        val uri = requireNotNull(
            resolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                },
            ),
        )
        mediaUris += uri
        resolver.openOutputStream(uri, "w")!!.use { output ->
            output.write("Candy download".encodeToByteArray())
        }

        resolver.update(
            uri,
            ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
            null,
            null,
        )
        repository = DownloadRepository(context, ownerPackageName = ownerPackage(uri))
        val completed = repository.historySnapshot().single { entry -> entry.name == name }
        assertEquals(DownloadStatus.Successful, completed.status)
        assertNotNull(repository.contentUri(completed))
        assertTrue(repository.deleteFiles(listOf(completed)))
        assertFalse(repository.snapshot().any { entry -> entry.name == name })
        mediaUris.remove(uri)
    }

    @Test
    fun readsAndroidDownloadManagerEntryWithSourceAndNamespacedId() {
        val name = "candy-system-${UUID.randomUUID()}.bin"
        val source = "https://downloads.example.invalid/$name"
        val manager = context.getSystemService(DownloadManager::class.java)
        val id = manager.enqueue(
            DownloadManager.Request(Uri.parse(source))
                .setTitle(name)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name),
        )
        managerIds += id

        val entry = repository.snapshot().single { candidate -> candidate.id == id }
        assertEquals(name, entry.name)
        assertEquals(source, entry.source)
        assertTrue(entry.id >= 0L)
    }

    @Test
    fun keepsDifferentFilesWithMatchingNameAndSize() {
        val name = "candy-same-${UUID.randomUUID()}.bin"
        val manager = context.getSystemService(DownloadManager::class.java)
        val server = ServerSocket(0)
        val serverThread = Thread {
            server.use { socket ->
                socket.accept().use { client ->
                    client.getOutputStream().write(
                        "HTTP/1.1 200 OK\r\nContent-Length: 4\r\nConnection: close\r\n\r\ndata".encodeToByteArray(),
                    )
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        val id = manager.enqueue(
            DownloadManager.Request(Uri.parse("http://127.0.0.1:${server.localPort}/$name"))
                .setTitle(name)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "CandySystem/$name"),
        )
        managerIds += id
        val deadline = android.os.SystemClock.elapsedRealtime() + 20_000
        while (repository.snapshot().none { it.id == id && it.status == DownloadStatus.Successful } &&
            android.os.SystemClock.elapsedRealtime() < deadline
        ) {
            android.os.SystemClock.sleep(100)
        }
        assertEquals(DownloadStatus.Successful, repository.snapshot().single { it.id == id }.status)
        serverThread.join(5_000)
        val uri = requireNotNull(
            resolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/CandyTest")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                },
            ),
        )
        mediaUris += uri
        resolver.openOutputStream(uri, "w")!!.use { it.write("data".encodeToByteArray()) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        repository = DownloadRepository(context, ownerPackageName = ownerPackage(uri))

        val matches = repository.snapshot().filter { it.name == name }
        val systemUris = manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
            check(cursor.moveToFirst())
            listOf(DownloadManager.COLUMN_LOCAL_URI, DownloadManager.COLUMN_MEDIAPROVIDER_URI).map { column ->
                cursor.getString(cursor.getColumnIndexOrThrow(column))
            }
        }
        assertEquals(
            "System URIs: $systemUris",
            setOf(id, DownloadEntryIds.encodeMediaStoreId(ContentUris.parseId(uri))),
            matches.map { it.id }.toSet(),
        )
    }

    @Test
    fun cancelsPendingSystemDownloadButRejectsTerminalSnapshot() {
        val manager = context.getSystemService(DownloadManager::class.java)
        val name = "candy-cancel-${UUID.randomUUID()}.bin"
        val id = manager.enqueue(
            DownloadManager.Request(Uri.parse("https://downloads.example.invalid/$name"))
                .setTitle(name)
                .setAllowedNetworkTypes(0),
        )
        managerIds += id
        val entry = repository.snapshot().single { it.id == id }

        assertTrue(repository.cancel(entry))
        assertFalse(repository.snapshot().any { it.id == id })
        assertFalse(repository.cancel(entry))
        managerIds.remove(id)
    }

    @Test
    fun readsLiveGeckoProgressFromProcessRegistry() {
        DownloadRuntimeRegistry.started(
            id = 42,
            name = "active-gecko.bin",
            source = "https://downloads.example/active-gecko.bin",
            mime = "application/octet-stream",
            total = 1_000L,
            startedAt = 100L,
        )
        DownloadRuntimeRegistry.progress(id = 42, bytes = 400L, total = 1_000L, updatedAt = 200L)

        val active = repository.snapshot().single { entry -> entry.name == "active-gecko.bin" }
        assertEquals(DownloadStatus.Running, active.status)
        assertEquals(400L, active.bytes)
        assertEquals(1_000L, active.total)

        DownloadRuntimeRegistry.completed(42)
    }

    @Test
    fun mergesLiveRegistryProgressWithItsPendingMediaStoreRow() {
        val name = "active-gecko-${UUID.randomUUID()}.bin"
        val uri = requireNotNull(
            resolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                },
            ),
        )
        mediaUris += uri
        val mediaStoreId = ContentUris.parseId(uri)
        repository = DownloadRepository(context, ownerPackageName = ownerPackage(uri))
        DownloadRuntimeRegistry.started(
            id = 42,
            name = name,
            source = "https://downloads.example/$name",
            mime = "application/octet-stream",
            total = 1_000L,
            startedAt = System.currentTimeMillis(),
            mediaStoreId = mediaStoreId,
        )
        DownloadRuntimeRegistry.progress(
            id = 42,
            bytes = 400L,
            total = 1_000L,
            updatedAt = System.currentTimeMillis(),
        )

        val matches = repository.snapshot().filter { entry -> entry.name == name }
        assertEquals(1, matches.size)
        assertEquals(DownloadStatus.Running, matches.single().status)
        assertEquals(400L, matches.single().bytes)

        DownloadRuntimeRegistry.failed(42, cancelled = true, updatedAt = System.currentTimeMillis())
        assertTrue(repository.deleteFiles(DownloadRuntimeRegistry.snapshot()))
        assertFalse(repository.snapshot().any { entry -> entry.name == name })
        mediaUris.remove(uri)
    }

    @Test
    fun orphanedPendingRowAfterProcessLossIsNotExposedAsCompletedOrRetryable() {
        val name = "orphaned-gecko-${UUID.randomUUID()}.bin"
        val uri = requireNotNull(
            resolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                },
            ),
        )
        mediaUris += uri
        repository = DownloadRepository(context, ownerPackageName = ownerPackage(uri))

        assertFalse(repository.snapshot().any { entry -> entry.name == name })
    }

    @Test
    fun removingMediaStoreHistoryLeavesBytesAndDuplicateLookupUntouched() {
        val name = "keep-${UUID.randomUUID()}.bin"
        val kept = createMediaFile(name, "CandyFirst", byteArrayOf(1, 2, 3))
        val other = createMediaFile(name, "CandySecond", byteArrayOf(1, 2, 3))
        val entries = repository.historySnapshot().filter { it.name == name }
        val row = entries.single { it.id == DownloadEntryIds.encodeMediaStoreId(ContentUris.parseId(kept)) }
        val control = entries.single { it.id == DownloadEntryIds.encodeMediaStoreId(ContentUris.parseId(other)) }
        assertNotNull(row.historyKey)
        assertTrue(repository.removeFromHistory(listOf(row)))
        assertEquals(listOf(control), DownloadRepository(context).historySnapshot().filter { it.name == name })
        assertTrue(repository.snapshot().any { it.id == row.id })
        assertTrue(repository.existingDownload(BrowserDownloadRequest("https://example.com/$name", name, "application/octet-stream")) != null)
        assertEquals(listOf<Byte>(1, 2, 3), resolver.openInputStream(kept)!!.use { it.readBytes().toList() })
        assertEquals(listOf<Byte>(1, 2, 3), resolver.openInputStream(other)!!.use { it.readBytes().toList() })
        assertTrue(repository.deleteFiles(listOf(control)))
        assertFalse(repository.snapshot().any { it.id == control.id })
        assertEquals(listOf<Byte>(1, 2, 3), resolver.openInputStream(kept)!!.use { it.readBytes().toList() })
    }

    @Test
    fun changedMediaStoreGenerationRejectsStaleDeletionAndRevealsModifiedFile() {
        val name = "stale-${UUID.randomUUID()}.bin"
        val uri = createMediaFile(name, "CandyStale", byteArrayOf(4, 5, 6))
        val original = repository.historySnapshot().single { it.name == name }
        assertTrue(repository.removeFromHistory(listOf(original)))
        val renamed = "renamed-$name"
        assertEquals(1, resolver.update(uri, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, renamed)
        }, null, null))
        val current = repository.historySnapshot().single { it.name == renamed }
        assertTrue(current.historyKey != original.historyKey)
        assertFalse(repository.deleteFiles(listOf(original)))
        assertEquals(listOf<Byte>(4, 5, 6), resolver.openInputStream(uri)!!.use { it.readBytes().toList() })
        assertTrue(repository.deleteFiles(listOf(current)))
    }

    @Test
    fun activeRuntimeCannotBeClearedEvenWithStaleTerminalSnapshot() {
        DownloadRuntimeRegistry.started(42, "active.bin", "", "application/octet-stream", 10, 100)
        val current = DownloadRuntimeRegistry.snapshot().single { it.name == "active.bin" }
        val stale = current.copy(status = DownloadStatus.Failed)
        assertFalse(repository.removeFromHistory(listOf(stale)))
        assertFalse(repository.deleteFiles(listOf(stale)))
        assertEquals(current, DownloadRuntimeRegistry.snapshot().single { it.id == current.id })
    }

    @Test
    fun removingSystemDownloadHistoryKeepsFileAndProviderRow() {
        val name = "keep-system-${UUID.randomUUID()}.bin"
        val manager = context.getSystemService(DownloadManager::class.java)
        ServerSocket(0).use { server ->
            val worker = Thread {
                server.accept().use { client ->
                    client.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 4\r\nConnection: close\r\n\r\ndata".encodeToByteArray())
                }
            }.apply { isDaemon = true; start() }
            val id = manager.enqueue(DownloadManager.Request(Uri.parse("http://127.0.0.1:${server.localPort}/$name"))
                .setTitle(name).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name))
            managerIds += id
            val deadline = android.os.SystemClock.elapsedRealtime() + 20_000
            while (repository.historySnapshot().none { it.id == id && it.status == DownloadStatus.Successful } &&
                android.os.SystemClock.elapsedRealtime() < deadline) android.os.SystemClock.sleep(100)
            val row = repository.historySnapshot().single { it.id == id }
            assertEquals(DownloadStatus.Successful, row.status)
            val file = requireNotNull(repository.contentUri(row))
            assertTrue(repository.removeFromHistory(listOf(row)))
            assertFalse(DownloadRepository(context).historySnapshot().any { it.id == id })
            assertTrue(repository.snapshot().any { it.id == id })
            assertEquals("data", resolver.openInputStream(file)!!.bufferedReader().use { it.readText() })
            worker.join(1_000)
        }
    }

    private fun createMediaFile(name: String, folder: String, bytes: ByteArray): Uri {
        val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$folder")
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }))
        mediaUris += uri
        resolver.openOutputStream(uri, "w")!!.use { it.write(bytes) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        repository = DownloadRepository(context, ownerPackageName = ownerPackage(uri))
        return uri
    }

    private fun ownerPackage(uri: Uri): String = requireNotNull(
        resolver.query(
            uri,
            arrayOf(MediaStore.Downloads.OWNER_PACKAGE_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            cursor.moveToFirst()
            cursor.getString(0)
        },
    )
}
