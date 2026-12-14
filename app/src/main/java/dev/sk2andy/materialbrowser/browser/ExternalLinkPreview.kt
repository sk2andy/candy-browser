package dev.sk2andy.materialbrowser.browser

import dev.sk2andy.materialbrowser.browser.integration.BrowserUriPolicy
import dev.sk2andy.materialbrowser.shared.browser.BrowserEngineFailureKind

data class ExternalLinkPreviewState(
    val sessionId: Long,
    val generation: Int,
    val currentUrl: String,
    val targetProfileId: String,
    val appHandoffExpiresAtElapsedRealtime: Long? = null,
    val isContentReady: Boolean = false,
    val progress: Int = 0,
    val isLoading: Boolean = true,
    val canGoBack: Boolean = false,
    val isFullscreen: Boolean = false,
    val error: String? = null,
    val failureKind: BrowserEngineFailureKind? = null,
)

sealed interface ExternalLinkPreviewCommitResult {
    data class Opened(val tabId: String) : ExternalLinkPreviewCommitResult
    data object MissingPreview : ExternalLinkPreviewCommitResult
    data object TabLimitReached : ExternalLinkPreviewCommitResult
}

internal object ExternalLinkPreviewRules {
    fun isCurrent(
        state: ExternalLinkPreviewState?,
        sessionId: Long,
        generation: Int,
    ): Boolean = state?.sessionId == sessionId && state.generation == generation

    fun targetProfileId(
        profiles: List<BrowserProfile>,
        profilesEnabled: Boolean,
        requestedProfileId: String?,
        activeProfileId: String,
        lockedProfileIds: Set<String> = emptySet(),
    ): String? {
        val firstProfileId = profiles.firstOrNull { it.id !in lockedProfileIds }?.id ?: return null
        if (!profilesEnabled) return firstProfileId
        return requestedProfileId
            ?.takeIf { requested -> profiles.any { it.id == requested } && requested !in lockedProfileIds }
            ?: activeProfileId.takeIf { active -> profiles.any { it.id == active } && active !in lockedProfileIds }
            ?: firstProfileId
    }

    fun safeCurrentUrl(url: String?): String? = BrowserUriPolicy.normalizeHttpUrl(url)
}
