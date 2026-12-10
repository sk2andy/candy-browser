package dev.sk2andy.materialbrowser.data.sync

import android.content.Context
import android.util.AtomicFile
import dev.sk2andy.materialbrowser.data.FavoriteLibrary
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mozilla.appservices.syncmanager.SyncAuthInfo
import mozilla.components.concept.sync.OAuthAccount

/**
 * Owns consent and serialization for the optional, separately stored bookmark collection. Tabs
 * retain their existing account/worker configuration. Turning off bookmarks never calls the SDK's
 * account-wide engine toggle and waits for any already-started exchange.
 */
internal class MozillaBookmarksRepository(
    context: Context,
    private val currentBinding: () -> Binding?,
) {
    class Binding(
        val account: OAuthAccount,
        val accountUid: String,
        val profileId: String,
        val deviceName: String,
    ) {
        fun matches(other: Binding?): Boolean =
            other != null && account === other.account &&
                accountUid == other.accountUid && profileId == other.profileId
    }

    data class State(
        val available: Boolean,
        val enabled: Boolean,
        val snapshot: MozillaPlacesBookmarkSnapshot.Snapshot? = null,
    )

    private val directory = File(context.noBackupFilesDir, "mozilla-bookmark-collections")
    private val consent = AtomicFile(directory.resolve("authorized-binding"))
    private val installation = AtomicFile(directory.resolve("local-copy-identity"))
    private val mutex = Mutex()

    suspend fun state(profileId: String): State = locked {
        val binding = currentBinding()?.takeIf { it.profileId == profileId } ?: return@locked State(available = false, enabled = false)
        val enabled = allows(binding)
        val snapshot = if (enabled) collection(binding).use { it.read() } else null
        if (!binding.matches(currentBinding())) return@locked State(available = false, enabled = false)
        State(available = true, enabled = enabled, snapshot = snapshot)
    }

    suspend fun setEnabled(profileId: String, enabled: Boolean): Boolean = locked {
        val binding = currentBinding()?.takeIf { it.profileId == profileId } ?: return@locked false
        if (!enabled) {
            consent.delete()
            return@locked !consent.baseFile.exists()
        }
        // Initialize and verify the collection before persisting consent. Do not start a sync here.
        if (collection(binding).use { it.read() } == null || !binding.matches(currentBinding())) {
            return@locked false
        }
        consent.writeText(binding.key())
        allows(binding)
    }

    suspend fun copyLocalFavorites(profileId: String, source: FavoriteLibrary, folderTitle: String): Boolean =
        edit(profileId) { it.copyFavoritesOnce(source, installationId(), folderTitle) } ?: false

    suspend fun <T> edit(profileId: String, action: (MozillaBookmarkCollection) -> T): T? = locked {
        val binding = currentBinding()?.takeIf { it.profileId == profileId } ?: return@locked null
        if (!allows(binding)) return@locked null
        collection(binding).use {
            if (!binding.matches(currentBinding())) return@locked null
            action(it)
        }
    }

    suspend fun sync(profileId: String): MozillaBookmarkSyncTransport.Outcome = locked {
        val unauthorized = MozillaBookmarkSyncTransport.Outcome.Unauthorized
        val binding = currentBinding()?.takeIf { it.profileId == profileId } ?: return@locked unauthorized
        if (!allows(binding)) return@locked unauthorized
        val account = binding.account
        val deviceId = account.getCurrentDeviceId() ?: return@locked unauthorized
        val token = account.getAccessToken(SYNC_SCOPE) ?: return@locked unauthorized
        val key = token.key ?: return@locked unauthorized
        val endpoint = account.getTokenServerEndpointURL() ?: return@locked unauthorized
        if (!binding.matches(currentBinding()) || !allows(binding)) return@locked unauthorized
        collection(binding).use {
            MozillaBookmarkSyncTransport.exchange(
                it,
                SyncAuthInfo(key.kid, token.token, key.k, endpoint),
                deviceId,
                binding.deviceName,
            )
        }
    }

    suspend fun clearLocalOptIn() = locked {
        consent.delete()
    }

    private suspend fun <T> locked(action: suspend () -> T): T =
        withContext(Dispatchers.IO) { mutex.withLock { action() } }

    private fun allows(binding: Binding): Boolean = consent.readTextOrNull() == binding.key()

    private fun collection(binding: Binding) = MozillaBookmarkCollection(directory, binding.accountUid, binding.profileId)

    private fun installationId(): String = installation.readTextOrNull()
        ?: UUID.randomUUID().toString().also { installation.writeText(it) }

    private fun AtomicFile.readTextOrNull(): String? =
        try {
            readFully().toString(Charsets.UTF_8)
        } catch (_: java.io.FileNotFoundException) {
            null
        }

    private fun AtomicFile.writeText(value: String) {
        check(directory.isDirectory || directory.mkdirs()) { "Unable to initialize the bookmark store" }
        val stream = startWrite()
        try {
            stream.write(value.toByteArray(Charsets.UTF_8))
            finishWrite(stream)
        } catch (error: Exception) {
            failWrite(stream)
            throw error
        }
    }

    private fun Binding.key(): String =
        MessageDigest.getInstance("SHA-256").digest("$accountUid\u0000$profileId".toByteArray())
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val SYNC_SCOPE = "https://identity.mozilla.com/apps/oldsync"
    }
}
