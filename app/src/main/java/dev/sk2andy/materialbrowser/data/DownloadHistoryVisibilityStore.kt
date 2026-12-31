package dev.sk2andy.materialbrowser.data

import android.content.Context
import android.util.AtomicFile
import dev.sk2andy.materialbrowser.readAtMost
import java.io.File
import java.security.MessageDigest

/** Device-local list-only exclusions; no URL, filename or download content is persisted. */
internal class DownloadHistoryVisibilityStore(context: Context) {
    private val file = AtomicFile(File(context.applicationContext.noBackupFilesDir, FILE_NAME))

    fun hidden(): Set<String> = synchronized(lock) { read().orEmpty() }

    fun hide(keys: Set<String>): Boolean = synchronized(lock) {
        if (keys.isEmpty()) return@synchronized true
        val before = read() ?: return@synchronized false
        val after = before + keys
        if (after.size > MAX_RECORDS || after.any { !KEY_PATTERN.matches(it) }) return@synchronized false
        if (after == before) return@synchronized true
        file.writeSafely { it.write(after.joinToString("\n").encodeToByteArray()) }
    }

    private fun read(): Set<String>? {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return emptySet()
        return runCatching {
            val bytes = file.openRead().use { it.readAtMost(MAX_BYTES + 1) }
            if (bytes.size > MAX_BYTES) return null
            if (bytes.isEmpty()) return emptySet()
            val lines = bytes.toString(Charsets.UTF_8).split('\n')
            lines.takeIf { it.size <= MAX_RECORDS && it.all(KEY_PATTERN::matches) }?.toSet()
        }.getOrNull()
    }

    internal companion object {
        private val lock = Any()
        const val FILE_NAME = "download_history_hidden_v1"
        const val MAX_RECORDS = 16_384
        private const val MAX_BYTES = MAX_RECORDS * 65
        private val KEY_PATTERN = Regex("[0-9a-f]{64}")
    }
}

/** Length-prefixed fields avoid delimiter collisions; only the digest ever reaches storage. */
internal fun downloadHistoryKey(vararg fields: String?): String {
    val digest = MessageDigest.getInstance("SHA-256")
    fields.forEach { field ->
        val bytes = field?.encodeToByteArray()
        val length = bytes?.size ?: -1
        digest.update(byteArrayOf(
            (length ushr 24).toByte(), (length ushr 16).toByte(), (length ushr 8).toByte(), length.toByte(),
        ))
        if (bytes != null) digest.update(bytes)
    }
    return buildString(64) {
        val hex = "0123456789abcdef"
        digest.digest().forEach { byte ->
            val value = byte.toInt() and 0xff
            append(hex[value ushr 4])
            append(hex[value and 0x0f])
        }
    }
}
