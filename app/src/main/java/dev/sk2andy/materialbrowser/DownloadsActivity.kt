package dev.sk2andy.materialbrowser

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.sk2andy.materialbrowser.browser.guest.GuestBubbleGate
import dev.sk2andy.materialbrowser.browser.downloads.DownloadFileOpener
import dev.sk2andy.materialbrowser.data.AppDataTransferLock
import dev.sk2andy.materialbrowser.data.BrowserSessionStore
import dev.sk2andy.materialbrowser.data.DownloadEntry
import dev.sk2andy.materialbrowser.data.DownloadRepository
import dev.sk2andy.materialbrowser.data.DownloadSourceRules
import dev.sk2andy.materialbrowser.ui.DownloadsScreen
import dev.sk2andy.materialbrowser.ui.theme.CandyTheme
import dev.sk2andy.materialbrowser.ui.theme.setCandyContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DownloadsActivity : ComponentActivity() {
    private val repository by lazy { DownloadRepository(this) }
    private var downloads by mutableStateOf<List<DownloadEntry>>(emptyList())
    private var isClearing by mutableStateOf(false)
    private var isFullImmersiveModeEnabled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (GuestBubbleGate.redirectIfLocked(this)) return
        if (AppDataTransferLock.isActive(this)) {
            finish()
            return
        }
        enableEdgeToEdge()
        val store = BrowserSessionStore(this)
        isFullImmersiveModeEnabled = store.loadFullImmersiveModeEnabled()
        applyFullImmersiveMode(isFullImmersiveModeEnabled)
        val appearanceSettings = store.loadAppearanceSettings()

        setCandyContent(animationsEnabled = appearanceSettings.animationsEnabled) {
            val appearanceDark = appearanceSettings.usesDarkColors(isSystemInDarkTheme())
            SideEffect { applyAppearanceSystemBars(appearanceDark) }
            CandyTheme(settings = appearanceSettings) {
                DownloadsScreen(
                    downloads = downloads,
                    isClearing = isClearing,
                    onClearFinished = { entries -> clearFinished(entries, deleteFiles = false) },
                    onDeleteFiles = { entries -> clearFinished(entries, deleteFiles = true) },
                    onOpenDownload = ::openDownload,
                    onBack = ::finish,
                    onCancelDownload = { entry -> updateDownload { repository.cancel(entry) } },
                    onTogglePauseDownload = { entry -> updateDownload { repository.togglePause(entry) } },
                    onOpenSource = ::openSource,
                )
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    reload()
                    delay(if (downloads.any { entry -> entry.status.isActive }) 750L else 3_000L)
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullImmersiveMode(isFullImmersiveModeEnabled)
    }

    private suspend fun reload() {
        downloads = withContext(Dispatchers.IO) { repository.historySnapshot() }
    }

    private fun clearFinished(entries: List<DownloadEntry>, deleteFiles: Boolean) {
        if (isClearing) return
        isClearing = true
        lifecycleScope.launch {
            try {
                val cleared = withContext(Dispatchers.IO) {
                    if (deleteFiles) repository.deleteFiles(entries) else repository.removeFromHistory(entries)
                }
                reload()
                if (!cleared) {
                    Toast.makeText(
                        this@DownloadsActivity,
                        R.string.downloads_clear_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            } finally {
                isClearing = false
            }
        }
    }

    private fun openDownload(entry: DownloadEntry) {
        val uri = runCatching { repository.contentUri(entry) }.getOrNull() ?: run {
            Toast.makeText(this, R.string.downloads_open_failed, Toast.LENGTH_SHORT).show()
            return
        }
        DownloadFileOpener.open(this, uri, entry.mime)
    }

    private fun openSource(entry: DownloadEntry) {
        if (!DownloadSourceRules.canOpenSource(entry)) return
        startActivity(
            Intent(this, MainActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse(entry.source)),
        )
    }

    private fun updateDownload(action: () -> Boolean) {
        lifecycleScope.launch {
            val updated = withContext(Dispatchers.IO) { action() }
            reload()
            if (!updated) {
                Toast.makeText(this@DownloadsActivity, R.string.downloads_control_failed, Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }
}
