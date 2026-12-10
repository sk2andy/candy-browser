package dev.sk2andy.materialbrowser.data.sync

import mozilla.appservices.sync15.DeviceType
import mozilla.appservices.syncmanager.DeviceSettings
import mozilla.appservices.syncmanager.ServiceStatus
import mozilla.appservices.syncmanager.SyncAuthInfo
import mozilla.appservices.syncmanager.SyncEngineSelection
import mozilla.appservices.syncmanager.SyncManager
import mozilla.appservices.syncmanager.SyncParams
import mozilla.appservices.syncmanager.SyncReason
import mozilla.appservices.syncmanager.SyncResult

/** Keep account-wide engine preferences untouched; Candy opts into only a local bookmark exchange. */
internal object MozillaBookmarkSyncTransport {
    enum class Outcome { Updated, DisabledByAccount, TemporarilyUnavailable, Unauthorized, Failed }

    private const val BOOKMARKS = "bookmarks"

    fun parameters(auth: SyncAuthInfo, deviceId: String, deviceName: String, state: String) = SyncParams(
        reason = SyncReason.USER,
        engines = SyncEngineSelection.Some(listOf(BOOKMARKS)),
        enabledChanges = emptyMap(),
        localEncryptionKeys = emptyMap(),
        authInfo = auth,
        persistedState = state,
        deviceSettings = DeviceSettings(deviceId, deviceName, DeviceType.MOBILE),
    )

    fun outcome(result: SyncResult): Outcome = when (result.status) {
        ServiceStatus.AUTH_ERROR -> Outcome.Unauthorized
        ServiceStatus.NETWORK_ERROR, ServiceStatus.BACKED_OFF -> Outcome.TemporarilyUnavailable
        ServiceStatus.OK -> when {
            BOOKMARKS in result.declined.orEmpty() -> Outcome.DisabledByAccount
            BOOKMARKS in result.successful && BOOKMARKS !in result.failures -> Outcome.Updated
            else -> Outcome.Failed
        }
        else -> Outcome.Failed
    }

    /**
     * Call off the main thread while holding the binding's lifecycle lock. The owner must first
     * verify that this store matches the still-connected account and its local opt-in.
     */
    @Synchronized
    fun exchange(
        collection: MozillaBookmarkCollection,
        auth: SyncAuthInfo,
        deviceId: String,
        deviceName: String,
    ): Outcome {
        collection.registerWithSyncManager()
        return SyncManager().use { manager ->
            val result = manager.sync(parameters(auth, deviceId, deviceName, collection.readSyncState()))
            collection.saveSyncState(result.persistedState)
            outcome(result)
        }
    }
}
