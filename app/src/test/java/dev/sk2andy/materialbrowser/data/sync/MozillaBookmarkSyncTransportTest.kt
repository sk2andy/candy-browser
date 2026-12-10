package dev.sk2andy.materialbrowser.data.sync

import mozilla.appservices.syncmanager.ServiceStatus
import mozilla.appservices.syncmanager.SyncAuthInfo
import mozilla.appservices.syncmanager.SyncEngineSelection
import mozilla.appservices.syncmanager.SyncReason
import mozilla.appservices.syncmanager.SyncResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MozillaBookmarkSyncTransportTest {
    @Test
    fun onlyRequestsBookmarksAndDoesNotChangeAccountWideEngineSettings() {
        val auth = SyncAuthInfo("fixture-key", "fixture-token", "fixture-key-data", "https://example.test/")
        val request = MozillaBookmarkSyncTransport.parameters(auth, "fixture-device", "Candy", "fixture-state")
        assertEquals(SyncReason.USER, request.reason)
        assertEquals(SyncEngineSelection.Some(listOf("bookmarks")), request.engines)
        assertTrue(request.enabledChanges.isEmpty())
        assertTrue(request.localEncryptionKeys.isEmpty())
        assertEquals("fixture-state", request.persistedState)
    }

    @Test
    fun serverDeclinePerEngineFailureAndOfflineAreNotSuccess() {
        val result = SyncResult(ServiceStatus.OK, listOf("bookmarks"), emptyMap(), "state", emptyList(), null, null)
        assertEquals(MozillaBookmarkSyncTransport.Outcome.Updated, MozillaBookmarkSyncTransport.outcome(result))
        assertEquals(MozillaBookmarkSyncTransport.Outcome.DisabledByAccount, MozillaBookmarkSyncTransport.outcome(
            result.copy(declined = listOf("bookmarks")),
        ))
        assertEquals(MozillaBookmarkSyncTransport.Outcome.Failed, MozillaBookmarkSyncTransport.outcome(
            result.copy(successful = emptyList(), failures = mapOf("bookmarks" to "fixture")),
        ))
        assertEquals(MozillaBookmarkSyncTransport.Outcome.TemporarilyUnavailable, MozillaBookmarkSyncTransport.outcome(
            result.copy(status = ServiceStatus.NETWORK_ERROR),
        ))
    }
}
