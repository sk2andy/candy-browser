package dev.sk2andy.materialbrowser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.integration.BrowserUriPolicy
import dev.sk2andy.materialbrowser.data.FavoriteLibrary
import dev.sk2andy.materialbrowser.data.sync.MozillaPlacesBookmarkSnapshot.Node
import dev.sk2andy.materialbrowser.data.sync.MozillaBookmarkSyncTransport
import dev.sk2andy.materialbrowser.data.sync.MozillaBookmarksRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import mozilla.appservices.places.BookmarkRoot

private data class BookmarkEditor(val target: Node? = null, val folder: Boolean = false)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MozillaBookmarksScreen(
    repository: MozillaBookmarksRepository,
    profileId: String,
    favoriteLibrary: FavoriteLibrary,
    onOpen: (Node) -> Unit,
    onBack: () -> Unit,
) {
    var state by remember { mutableStateOf<MozillaBookmarksRepository.State?>(null) }
    var folderId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Int?>(null) }
    var editor by remember { mutableStateOf<BookmarkEditor?>(null) }
    var delete by remember { mutableStateOf<Node?>(null) }
    var move by remember { mutableStateOf<Node?>(null) }
    val scope = rememberCoroutineScope()
    val copiedFolderTitle = stringResource(R.string.mozilla_bookmark_copied_folder)

    suspend fun run(operation: suspend () -> Int?) {
        if (busy) return
        busy = true
        try {
            feedback = try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                R.string.mozilla_bookmark_failed
            }
            try {
                state = repository.state(profileId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state = null
                feedback = R.string.mozilla_bookmark_failed
            }
        } finally {
            busy = false
        }
    }

    fun perform(operation: suspend () -> Int?) {
        scope.launch { run(operation) }
    }

    suspend fun syncResult(): Int = when (repository.sync(profileId)) {
        MozillaBookmarkSyncTransport.Outcome.Updated -> R.string.mozilla_bookmark_synced
        MozillaBookmarkSyncTransport.Outcome.DisabledByAccount -> R.string.mozilla_bookmark_declined
        else -> R.string.mozilla_bookmark_failed
    }

    LaunchedEffect(repository, profileId) {
        run {
            if (repository.state(profileId).enabled) syncResult() else null
        }
    }

    val nodes = state?.snapshot?.nodes.orEmpty()
    val current = nodes.firstOrNull { it.id == folderId && it.url == null }
    val currentParent = current?.id
    val isEnabled = state?.enabled == true
    val roots = remember { BookmarkRoot.entries.mapTo(hashSetOf()) { it.id } }
    val back = { if (current != null) folderId = current.parentId else onBack() }
    BackHandler(onBack = back)

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(current?.title?.takeIf(String::isNotBlank) ?: stringResource(R.string.mozilla_bookmark_title)) },
            navigationIcon = {
                IconButton(onClick = back) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                }
            },
        )
    }) { insets ->
        LazyColumn(Modifier.padding(insets)) {
            if (current == null) {
                item {
                    SettingsSwitch(
                        title = stringResource(R.string.mozilla_bookmark_toggle),
                        subtitle = stringResource(R.string.mozilla_bookmark_summary),
                        checked = isEnabled,
                        modifier = Modifier.testTag("mozilla_bookmark_toggle"),
                        enabled = !busy && state?.available == true,
                        onCheckedChange = { enabled ->
                            perform { if (repository.setEnabled(profileId, enabled)) null else R.string.mozilla_bookmark_failed }
                        },
                    )
                }
            }
            if (isEnabled) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        TextButton(enabled = !busy, onClick = { perform { syncResult() } }) {
                            Text(stringResource(R.string.mozilla_bookmark_sync))
                        }
                        if (current == null) {
                            TextButton(enabled = !busy && favoriteLibrary.entries.isNotEmpty(), onClick = {
                                perform {
                                    if (repository.copyLocalFavorites(profileId, favoriteLibrary, copiedFolderTitle)) syncResult()
                                    else R.string.mozilla_bookmark_copy_unchanged
                                }
                            }) {
                                Text(stringResource(R.string.mozilla_bookmark_copy))
                            }
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(enabled = !busy, onClick = { editor = BookmarkEditor() }) {
                            Text(stringResource(R.string.mozilla_bookmark_add))
                        }
                        TextButton(enabled = !busy, onClick = { editor = BookmarkEditor(folder = true) }) {
                            Text(stringResource(R.string.mozilla_bookmark_add_folder))
                        }
                    }
                }
                val children = nodes.filter { it.parentId == currentParent }
                if (children.isEmpty()) item {
                    Text(stringResource(R.string.mozilla_bookmark_empty), Modifier.padding(16.dp))
                }
                items(children, key = Node::id) { node ->
                    MozillaBookmarkRow(
                        node = node,
                        canChange = node.id !in roots && !busy,
                        canDelete = node.url != null || nodes.none { it.parentId == node.id },
                        onOpen = {
                            if (node.url == null) folderId = node.id
                            else if (BrowserUriPolicy.normalizeHttpUrl(node.url) != null) onOpen(node)
                        },
                        onEdit = { editor = BookmarkEditor(node, folder = node.url == null) },
                        onMove = { move = node },
                        onDelete = { delete = node },
                    )
                }
            }
            feedback?.let { label -> item { Text(stringResource(label), Modifier.padding(16.dp)) } }
        }
    }

    editor?.let { dialog ->
        MozillaBookmarkEditorDialog(dialog, onDismiss = { editor = null }) { title, url ->
            editor = null
            val parent = currentParent ?: BookmarkRoot.Mobile.id
            perform {
                val changed = repository.edit(profileId) { collection ->
                    val target = dialog.target
                    when {
                        target != null && dialog.folder -> collection.rename(target.id, title)
                        target != null -> collection.editBookmark(target.id, title, url)
                        dialog.folder -> collection.addFolder(parent, title) != null
                        else -> collection.addBookmark(parent, title, url) != null
                    }
                } == true
                if (changed) syncResult() else R.string.mozilla_bookmark_failed
            }
        }
    }

    delete?.let { target ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text(stringResource(R.string.mozilla_bookmark_confirm_delete)) },
            text = { Text(target.title) },
            confirmButton = {
                TextButton(onClick = {
                    delete = null
                    perform {
                        if (repository.edit(profileId) { it.deleteEntry(target.id) } == true) syncResult()
                        else R.string.mozilla_bookmark_failed
                    }
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { delete = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    move?.let { target ->
        val byId = nodes.associateBy(Node::id)
        val candidates = nodes.filter { it.url == null && canMoveInto(target, it, byId) }
        AlertDialog(
            onDismissRequest = { move = null },
            title = { Text(stringResource(R.string.mozilla_bookmark_move)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(candidates, key = Node::id) { parent ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                move = null
                                perform {
                                    if (repository.edit(profileId) { it.move(target.id, parent.id) } == true) syncResult()
                                    else R.string.mozilla_bookmark_failed
                                }
                            },
                        ) { Text(folderPath(parent, byId)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { move = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun MozillaBookmarkRow(
    node: Node,
    canChange: Boolean,
    canDelete: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(node.title.ifBlank { node.url ?: node.id }) },
        supportingContent = node.url?.let { url -> { Text(url, maxLines = 1) } },
        modifier = Modifier.clickable(onClick = onOpen),
        trailingContent = if (canChange) ({
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.mozilla_bookmark_options))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.mozilla_bookmark_edit)) }, onClick = { menu = false; onEdit() })
                DropdownMenuItem(text = { Text(stringResource(R.string.mozilla_bookmark_move)) }, onClick = { menu = false; onMove() })
                if (canDelete) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; onDelete() })
                }
            }
        }) else null,
    )
}

@Composable
private fun MozillaBookmarkEditorDialog(
    editor: BookmarkEditor,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var title by remember(editor) { mutableStateOf(editor.target?.title.orEmpty()) }
    var url by remember(editor) { mutableStateOf(editor.target?.url.orEmpty()) }
    val canSave = if (editor.folder) title.isNotBlank() else BrowserUriPolicy.normalizeHttpUrl(url) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(when {
            editor.target != null -> R.string.mozilla_bookmark_edit
            editor.folder -> R.string.mozilla_bookmark_add_folder
            else -> R.string.mozilla_bookmark_add
        })) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.mozilla_bookmark_name)) }, singleLine = true)
                if (!editor.folder) {
                    OutlinedTextField(url, { url = it }, label = { Text(stringResource(R.string.mozilla_bookmark_url)) }, singleLine = true)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = canSave, onClick = { onConfirm(title, url) }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private fun canMoveInto(target: Node, parent: Node, byId: Map<String, Node>): Boolean {
    val visited = hashSetOf(target.id)
    var next: Node? = parent
    while (next != null) {
        if (!visited.add(next.id)) return false
        next = byId[next.parentId]
    }
    return true
}

private fun folderPath(folder: Node, byId: Map<String, Node>): String {
    val path = mutableListOf<String>()
    val visited = hashSetOf<String>()
    var node: Node? = folder
    while (node != null && visited.add(node.id)) {
        path.add(node.title.ifBlank { node.id })
        node = byId[node.parentId]
    }
    return path.asReversed().joinToString(" / ")
}
