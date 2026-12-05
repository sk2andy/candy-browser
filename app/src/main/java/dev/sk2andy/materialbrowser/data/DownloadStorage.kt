package dev.sk2andy.materialbrowser.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.MediaStore
import java.io.File

internal data class RemovableDownloadVolume(val name: String, val label: String)

/** Resolves a selected writable volume afresh for every new built-in transfer. */
internal class DownloadStorage(context: Context) {
    private val appContext = context.applicationContext

    fun availableRemovableVolumes(): List<RemovableDownloadVolume> = removableVolumes()
        .map { (name, volume) -> RemovableDownloadVolume(name, volume.getDescription(appContext)) }

    fun observeRemovableVolumes(onChanged: (List<RemovableDownloadVolume>) -> Unit): () -> Unit {
        val manager = appContext.getSystemService(StorageManager::class.java)
        val callback = object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: StorageVolume) {
                onChanged(availableRemovableVolumes())
            }
        }
        manager.registerStorageVolumeCallback(appContext.mainExecutor, callback)
        onChanged(availableRemovableVolumes())
        return { manager.unregisterStorageVolumeCallback(callback) }
    }

    fun isAvailable(settings: BrowserDownloadSettings): Boolean =
        settings.removableVolumeName?.let { it in removableVolumes() } ?: true

    fun mediaStoreCollection(settings: BrowserDownloadSettings): Uri {
        val name = settings.removableVolumeName
            ?: return MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        requireAvailableVolume(name)
        return MediaStore.Downloads.getContentUri(name)
    }

    fun configureDownloadManagerDestination(
        request: DownloadManager.Request,
        settings: BrowserDownloadSettings,
        fileName: String,
    ): DownloadManager.Request {
        val relativePath = DownloadDirectoryRules.downloadManagerFilePath(settings.downloadSubdirectory, fileName)
        val name = settings.removableVolumeName
            ?: return request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, relativePath)
        val volumeRoot = requireAvailableVolume(name).directory?.canonicalFile ?: throw Unavailable()
        val downloads = File(volumeRoot, Environment.DIRECTORY_DOWNLOADS)
        val target = File(downloads, relativePath).canonicalFile
        check(downloads.canonicalFile == downloads && target.toPath().startsWith(downloads.toPath()) && target != downloads)
        return request.setDestinationUri(Uri.fromFile(target))
    }

    private fun requireAvailableVolume(name: String): StorageVolume = removableVolumes()[name] ?: throw Unavailable()

    private fun removableVolumes(): Map<String, StorageVolume> {
        val mediaVolumes = MediaStore.getExternalVolumeNames(appContext)
        val manager = appContext.getSystemService(StorageManager::class.java)
        return buildMap {
            manager.storageVolumes.forEach { volume ->
                if (volume.isPrimary || volume.isEmulated || !volume.isRemovable ||
                    volume.state != Environment.MEDIA_MOUNTED
                ) return@forEach
                val name = DownloadDirectoryRules.normalizedRemovableVolumeName(volume.mediaStoreVolumeName)
                if (name != null && name in mediaVolumes) put(name, volume)
            }
        }
    }

    internal class Unavailable : IllegalStateException()
}
