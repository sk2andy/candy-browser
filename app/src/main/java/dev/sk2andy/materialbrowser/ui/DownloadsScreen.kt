package dev.sk2andy.materialbrowser.ui

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.data.DownloadEntry
import dev.sk2andy.materialbrowser.data.DownloadHistoryRules
import dev.sk2andy.materialbrowser.data.DownloadStatus
import dev.sk2andy.materialbrowser.data.DownloadSourceRules
import dev.sk2andy.materialbrowser.data.DownloadTimeFilter
import dev.sk2andy.materialbrowser.data.matchesHistorySelection
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private data class DownloadClearSelection(
    val entries: List<DownloadEntry>,
    val matchesOnly: Boolean = false,
    val hiddenCount: Int = 0,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadsScreen(
    downloads: List<DownloadEntry>,
    isClearing: Boolean = false,
    onClearFinished: (List<DownloadEntry>) -> Unit,
    onOpenDownload: (DownloadEntry) -> Unit,
    onBack: () -> Unit,
    onDeleteFiles: (List<DownloadEntry>) -> Unit = {},
    onCancelDownload: (DownloadEntry) -> Unit = {},
    onTogglePauseDownload: (DownloadEntry) -> Unit = {},
    onOpenSource: (DownloadEntry) -> Unit = {},
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    DownloadCompletionSnackbarEffect(snackbarHostState)
    val locale = LocalConfiguration.current.locales[0]
    val zoneId = remember { ZoneId.systemDefault() }
    val dateTimeFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
    }
    var query by rememberSaveable { mutableStateOf("") }
    var timeFilterName by rememberSaveable { mutableStateOf(DownloadTimeFilter.All.name) }
    var clearSelection by remember { mutableStateOf<DownloadClearSelection?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var selectedEntries by remember { mutableStateOf<List<DownloadEntry>>(emptyList()) }
    val timeFilter = DownloadTimeFilter.valueOf(timeFilterName)
    val visibleDownloads = remember(downloads, query, timeFilter, zoneId) {
        DownloadHistoryRules.visibleEntries(
            entries = downloads,
            query = query,
            timeFilter = timeFilter,
            nowMillis = System.currentTimeMillis(),
            zoneId = zoneId,
        )
    }
    val filtered = query.isNotBlank() || timeFilter != DownloadTimeFilter.All
    val clearableDownloads = remember(downloads) { downloads.filter { it.status.isTerminal } }
    val clearableMatches = remember(visibleDownloads) { visibleDownloads.filter { it.status.isTerminal } }

    val selecting = selectedEntries.isNotEmpty()
    LaunchedEffect(downloads) {
        selectedEntries = selectedEntries.filter { selected -> downloads.any { it.matchesHistorySelection(selected) } }
    }
    val toggleSelection: (DownloadEntry) -> Unit = { entry ->
        if (!isClearing && entry.status.isTerminal) {
            selectedEntries = if (selectedEntries.any { it.matchesHistorySelection(entry) }) {
                selectedEntries.filterNot { it.matchesHistorySelection(entry) }
            } else selectedEntries + entry
        }
    }
    val dismissClear: () -> Unit = {
        clearSelection = null
        deleting = false
    }
    BackHandler(enabled = selecting && clearSelection == null) { selectedEntries = emptyList() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selecting) stringResource(R.string.downloads_selected, selectedEntries.size)
                        else stringResource(R.string.downloads_title),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { if (selecting) selectedEntries = emptyList() else onBack() }) {
                        Icon(
                            if (selecting) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(if (selecting) R.string.action_cancel else R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (selecting) {
                        TextButton(
                            onClick = { clearSelection = DownloadClearSelection(selectedEntries.toList()) },
                            enabled = !isClearing,
                            modifier = Modifier.testTag(DownloadsScreenTestTags.ClearSelected),
                        ) { Text(stringResource(R.string.downloads_clear)) }
                    } else if (!filtered) {
                        TextButton(
                            onClick = { clearSelection = DownloadClearSelection(clearableDownloads) },
                            enabled = clearableDownloads.isNotEmpty() && !isClearing,
                            modifier = Modifier.testTag(DownloadsScreenTestTags.Clear),
                        ) {
                            Text(stringResource(R.string.downloads_clear))
                        }
                    }
                },
            )
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .navigationBarsPadding()
                .testTag(DownloadsScreenTestTags.List),
        ) {
            item(key = "search") {
                LibrarySearchBar(
                    query = query,
                    placeholder = stringResource(R.string.downloads_search),
                    clearContentDescription = stringResource(R.string.downloads_clear_search),
                    testTag = DownloadsScreenTestTags.SearchField,
                    onQueryChange = {
                        selectedEntries = emptyList()
                        query = it.take(DownloadHistoryRules.MAX_QUERY_CHARS)
                    },
                )
            }

            item(key = "time-filter") {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DownloadTimeFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = timeFilter == filter,
                            onClick = {
                                selectedEntries = emptyList()
                                timeFilterName = filter.name
                            },
                            label = { Text(downloadTimeFilterLabel(filter)) },
                            modifier = Modifier.testTag(DownloadsScreenTestTags.timeFilter(filter)),
                        )
                    }
                }
            }

            if (filtered && !selecting) {
                item(key = "filtered-clear") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(
                            onClick = {
                                clearSelection = DownloadClearSelection(clearableMatches, matchesOnly = true)
                            },
                            enabled = clearableMatches.isNotEmpty() && !isClearing,
                            modifier = Modifier.weight(1f).testTag(DownloadsScreenTestTags.Clear),
                        ) {
                            Text(clearMatchesLabel(clearableMatches.size))
                        }
                        TextButton(
                            onClick = {
                                clearSelection = DownloadClearSelection(
                                    entries = clearableDownloads,
                                    hiddenCount = clearableDownloads.size - clearableMatches.size,
                                )
                            },
                            enabled = clearableDownloads.isNotEmpty() && !isClearing,
                            modifier = Modifier.weight(1f).testTag(DownloadsScreenTestTags.ClearAll),
                        ) {
                            Text(stringResource(R.string.downloads_clear_all, clearableDownloads.size))
                        }
                    }
                }
            }

            if (visibleDownloads.isEmpty()) {
                item(key = "empty") {
                    DownloadsEmptyState(
                        searching = filtered,
                        modifier = Modifier.fillParentMaxHeight(0.65f),
                    )
                }
            } else {
                items(items = visibleDownloads, key = { entry -> "${entry.mediaStoreVolumeName}:${entry.id}" }) { entry ->
                    DownloadRow(
                        entry = entry,
                        modifier = Modifier.animateItem(),
                        dateTime = dateTimeFormatter.format(
                            Instant.ofEpochMilli(entry.lastModified).atZone(zoneId),
                        ),
                        bytes = Formatter.formatShortFileSize(context, entry.bytes),
                        total = entry.total.takeIf { value -> value > 0L }?.let { total ->
                            Formatter.formatShortFileSize(context, total)
                        },
                        selected = selectedEntries.any { it.matchesHistorySelection(entry) },
                        selecting = selecting,
                        isClearing = isClearing,
                        onSelect = { toggleSelection(entry) },
                        onOpen = { onOpenDownload(entry) },
                        onCancel = { onCancelDownload(entry) },
                        onTogglePause = { onTogglePauseDownload(entry) },
                        onOpenSource = { onOpenSource(entry) },
                    )
                }
            }
        }
    }

    clearSelection?.let { selection ->
        AlertDialog(
            onDismissRequest = dismissClear,
            modifier = Modifier.testTag(DownloadsScreenTestTags.ClearDialog),
            title = {
                Text(stringResource(if (deleting) R.string.downloads_delete_title else R.string.downloads_clear_title))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            if (deleting) R.string.downloads_delete_message
                            else if (selection.matchesOnly) R.string.downloads_clear_matches_message
                            else R.string.downloads_clear_message,
                        ),
                    )
                    Text(stringResource(R.string.downloads_selected, selection.entries.size))
                    if (selection.hiddenCount > 0) {
                        Text(
                            pluralStringResource(R.plurals.downloads_clear_hidden, selection.hiddenCount, selection.hiddenCount),
                        )
                    }
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(
                        onClick = {
                            val deleteFiles = deleting
                            dismissClear()
                            selectedEntries = emptyList()
                            if (deleteFiles) onDeleteFiles(selection.entries) else onClearFinished(selection.entries)
                        },
                        enabled = !isClearing,
                        modifier = Modifier.testTag(if (deleting) DownloadsScreenTestTags.DeleteConfirm else DownloadsScreenTestTags.ClearConfirm),
                    ) {
                        Text(
                            stringResource(if (deleting) R.string.downloads_delete_files else R.string.downloads_remove_from_list),
                            color = if (deleting) MaterialTheme.colorScheme.error else Color.Unspecified,
                        )
                    }
                    if (!deleting) {
                        TextButton(
                            onClick = { deleting = true },
                            enabled = !isClearing,
                            modifier = Modifier.testTag(DownloadsScreenTestTags.DeleteFiles),
                        ) { Text(stringResource(R.string.downloads_delete_files), color = MaterialTheme.colorScheme.error) }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = dismissClear) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

}

@Composable
private fun clearMatchesLabel(count: Int): String =
    pluralStringResource(R.plurals.downloads_clear_matches, count, count)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadRow(
    entry: DownloadEntry,
    dateTime: String,
    bytes: String,
    total: String?,
    selected: Boolean,
    selecting: Boolean,
    isClearing: Boolean,
    onSelect: () -> Unit,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
    onTogglePause: () -> Unit,
    onOpenSource: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Keep outgoing controls and progress stable until the active area finishes collapsing.
    var lastActiveEntry by remember(entry.id) { mutableStateOf(entry) }
    SideEffect {
        if (entry.status.isActive) lastActiveEntry = entry
    }
    val activeEntry = if (entry.status.isActive) entry else lastActiveEntry
    val progress = DownloadHistoryRules.progress(activeEntry)
    val statusColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else downloadStatusColor(entry.status)
    val selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
    val motionScheme = MaterialTheme.motionScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(
                enabled = entry.status.isTerminal && !isClearing,
                role = if (selecting) Role.Checkbox else Role.Button,
                onLongClickLabel = stringResource(R.string.downloads_select),
                onLongClick = onSelect,
                onClick = {
                    if (selecting) onSelect() else if (entry.status == DownloadStatus.Successful) onOpen()
                },
            )
            .semantics { if (entry.status.isTerminal) this.selected = selected }
            .testTag(DownloadsScreenTestTags.download(entry.id)),
    ) {
        ListItem(
            headlineContent = {
                Text(
                    text = entry.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Medium,
                )
            },
            supportingContent = {
                Column {
                    entry.sourceHost()?.let { host ->
                        Text(host, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        text = stringResource(downloadStatusLabel(entry.status), dateTime),
                        color = statusColor,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            colors = ListItemDefaults.colors(
                containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                headlineColor = if (selected) selectedContentColor else MaterialTheme.colorScheme.onSurface,
                supportingColor = if (selected) selectedContentColor else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            leadingContent = {
                if (selecting && entry.status.isTerminal) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = null,
                        modifier = Modifier.size(24.dp),
                        colors = CheckboxDefaults.colors(
                            checkedColor = selectedContentColor,
                            checkmarkColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    )
                } else Crossfade(
                    targetState = entry.status == DownloadStatus.Successful,
                    animationSpec = motionScheme.fastEffectsSpec(),
                    label = "downloadCompletion",
                ) { completed ->
                    if (completed) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = statusColor,
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_reader_download),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = statusColor,
                        )
                    }
                }
            },
            trailingContent = {
                Text(
                    text = if (total == null) bytes else "$bytes / $total",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) selectedContentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
        AnimatedVisibility(
            visible = entry.status.isActive,
            enter = fadeIn(motionScheme.fastEffectsSpec()) +
                expandVertically(motionScheme.fastSpatialSpec()),
            exit = fadeOut(motionScheme.fastEffectsSpec()) +
                shrinkVertically(motionScheme.fastSpatialSpec()),
        ) {
            Column(
                modifier = if (entry.status.isActive) Modifier else Modifier.clearAndSetSemantics {},
            ) {
                if (activeEntry.supportsPause || activeEntry.supportsCancel) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        if (activeEntry.supportsPause) {
                            TextButton(
                                onClick = onTogglePause,
                                enabled = entry.status.isActive,
                                modifier = Modifier.testTag(DownloadsScreenTestTags.pause(entry.id)),
                            ) {
                                Text(
                                    stringResource(
                                        if (activeEntry.status == DownloadStatus.Paused) {
                                            R.string.downloads_resume
                                        } else {
                                            R.string.downloads_pause
                                        },
                                    ),
                                )
                            }
                        }
                        if (activeEntry.supportsCancel) {
                            TextButton(
                                onClick = onCancel,
                                enabled = entry.status.isActive,
                                modifier = Modifier.testTag(DownloadsScreenTestTags.cancel(entry.id)),
                            ) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    }
                }
                if (progress == null) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag(DownloadsScreenTestTags.progress(entry.id)),
                    )
                } else {
                    LinearWavyProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag(DownloadsScreenTestTags.progress(entry.id)),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        if (!selecting && DownloadSourceRules.canOpenSource(entry)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onOpenSource,
                    modifier = Modifier.testTag(DownloadsScreenTestTags.openSource(entry.id)),
                ) {
                    Text(stringResource(R.string.downloads_open_source))
                }
            }
        }
    }
}

@Composable
private fun DownloadsEmptyState(searching: Boolean, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                painter = painterResource(R.drawable.ic_reader_download),
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(
                    if (searching) R.string.downloads_no_results else R.string.downloads_empty,
                ),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun DownloadEntry.sourceHost(): String? = source.takeIf(String::isNotBlank)
    ?.let(Uri::parse)
    ?.host
    ?.takeIf(String::isNotBlank)

@Composable
private fun downloadTimeFilterLabel(filter: DownloadTimeFilter): String = stringResource(
    when (filter) {
        DownloadTimeFilter.All -> R.string.downloads_time_all
        DownloadTimeFilter.Today -> R.string.downloads_time_today
        DownloadTimeFilter.Last7Days -> R.string.downloads_time_seven_days
        DownloadTimeFilter.Last30Days -> R.string.downloads_time_thirty_days
    },
)

private fun downloadStatusLabel(status: DownloadStatus): Int = when (status) {
    DownloadStatus.Pending -> R.string.downloads_status_pending
    DownloadStatus.Running -> R.string.downloads_status_running
    DownloadStatus.Paused -> R.string.downloads_status_paused
    DownloadStatus.Successful -> R.string.downloads_status_successful
    DownloadStatus.Failed -> R.string.downloads_status_failed
    DownloadStatus.Cancelled -> R.string.downloads_status_cancelled
}

@Composable
private fun downloadStatusColor(status: DownloadStatus): Color = when (status) {
    DownloadStatus.Successful -> MaterialTheme.colorScheme.primary
    DownloadStatus.Failed,
    DownloadStatus.Cancelled,
    -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.tertiary
}

internal object DownloadsScreenTestTags {
    const val List = "downloads_list"
    const val SearchField = "downloads_search_field"
    const val Clear = "downloads_clear"
    const val ClearAll = "downloads_clear_all"
    const val ClearDialog = "downloads_clear_dialog"
    const val ClearSelected = "downloads_clear_selected"
    const val DeleteFiles = "downloads_delete_files"
    const val DeleteConfirm = "downloads_delete_confirm"
    const val ClearConfirm = "downloads_clear_confirm"

    fun timeFilter(filter: DownloadTimeFilter): String = "downloads_time_filter:${filter.name}"

    fun download(id: Long): String = "downloads_entry:$id"

    fun progress(id: Long): String = "downloads_progress:$id"

    fun cancel(id: Long): String = "downloads_cancel:$id"

    fun pause(id: Long): String = "downloads_pause:$id"

    fun openSource(id: Long): String = "downloads_open_source:$id"
}
