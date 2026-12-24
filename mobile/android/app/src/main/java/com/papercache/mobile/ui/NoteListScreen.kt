package com.papercache.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.papercache.mobile.R
import com.papercache.mobile.data.Note
import com.papercache.mobile.data.stamp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteListScreen(
    vm: NoteViewModel,
    snackbar: SnackbarHostState,
    onOpenTrash: () -> Unit,
    onOpenRecovery: () -> Unit,
    recoveryCount: Int,
    onImport: () -> Unit,
    onImportBundle: () -> Unit,
) {
    val query by vm.searchQuery.collectAsStateWithLifecycle()
    val previewBanner = when (LocalContext.current.packageName) {
        "com.papercache.mobile.sidemenu.inputpreview" -> "INPUT PREVIEW · 03"
        "com.papercache.mobile.sidemenu.preview" -> "SIDE MENU PREVIEW"
        else -> null
    }
    val results by vm.searchResults.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    // Keyed lists anchor to their first visible row. Undo can otherwise put
    // the restored note just above the viewport, looking like a failed save.
    LaunchedEffect(vm, query) {
        vm.restoredByUndo.collectLatest { receipt ->
            // A filter or another write can hide the row before Room emits it.
            val index = withTimeoutOrNull(3_000) {
                snapshotFlow {
                    results.notes.indexOfFirst {
                        it.noteId == receipt.noteId && it.writeEpoch == receipt.epoch + 1
                    }
                }.first { it >= 0 }
            } ?: return@collectLatest
            val viewport = listState.layoutInfo
            val visible = viewport.visibleItemsInfo.any {
                it.key == receipt.noteId && it.offset >= viewport.viewportStartOffset &&
                    it.offset + it.size <= viewport.viewportEndOffset
            }
            if (!visible && !listState.isScrollInProgress) listState.scrollToItem(index)
        }
    }
    var showMenu by remember { mutableStateOf(false) }
    var showSideMenu by remember { mutableStateOf(false) }
    var focusSearch by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val finishSearchInput: () -> Unit = {
        keyboard?.hide()
        focus.clearFocus()
    }
    val leavingSearch: () -> Unit = {
        finishSearchInput()
        vm.setSearchQuery("")
    }
    BackHandler(enabled = query.isNotEmpty() && !notebookKeyboardVisible(), onBack = leavingSearch)
    LaunchedEffect(focusSearch) {
        if (focusSearch) {
            // Wait for the accessible fallback dialog to release window focus.
            withFrameNanos { }
            searchFocus.requestFocus()
            keyboard?.show()
            focusSearch = false
        }
    }
    var showGestures by rememberSaveable { mutableStateOf(false) }
    var openActionsId by rememberSaveable { mutableStateOf<String?>(null) }

    SideMenuHost(
        actions = listOf(
            SideAction("new", "New note", Icons.Filled.Add, vm::createNote),
            if (query.isEmpty()) SideAction("search", "Search notes", Icons.Filled.Search) { focusSearch = true }
            else SideAction("clear-search", "Clear search", Icons.Filled.Clear, leavingSearch),
            SideAction("recovery", "Recovery drafts", Icons.Filled.Restore, onOpenRecovery),
            SideAction("trash", "Open Trash", Icons.Filled.Delete, onOpenTrash),
        ),
        showButtons = showSideMenu,
        onDismissButtons = { showSideMenu = false },
        gestureEnabled = !showMenu && !showGestures,
    ) { sideControls ->
        Scaffold(
            modifier = Modifier.imePadding(),
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Image(
                                    painterResource(R.drawable.papercache_desktop_logo),
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                )
                                Column {
                                    Text("PaperCache", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (previewBanner != null) {
                                        Text(previewBanner, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                        navigationIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = leavingSearch) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back from search")
                                }
                            }
                        },
                        actions = {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Notebook actions")
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(text = { Text("Import Markdown") }, onClick = {
                                    showMenu = false
                                    onImport()
                                })
                                DropdownMenuItem(text = { Text("Preview note bundle") }, onClick = {
                                    showMenu = false
                                    onImportBundle()
                                })
                                DropdownMenuItem(text = { Text("Recovery drafts") }, onClick = {
                                    showMenu = false
                                    onOpenRecovery()
                                })
                                DropdownMenuItem(text = { Text("Trash") }, onClick = {
                                    showMenu = false
                                    onOpenTrash()
                                })
                                DropdownMenuItem(text = { Text("Side menu") }, onClick = {
                                    showMenu = false
                                    showSideMenu = true
                                })
                                DropdownMenuItem(text = { Text("Gestures") }, onClick = {
                                    showMenu = false
                                    showGestures = true
                                })
                            }
                        },
                    )
                    sideControls()
                }
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = vm::createNote,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "New note")
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = vm::setSearchQuery,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).focusRequester(searchFocus),
                    label = { Text("Search notes") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { finishSearchInput() }),
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        { IconButton(onClick = leavingSearch) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                        } }
                    } else null,
                )

                if (recoveryCount > 0) {
                    TextButton(onClick = onOpenRecovery, modifier = Modifier.padding(horizontal = 14.dp)) {
                        Text(if (recoveryCount == 1) "Review 1 recovery draft" else "Review $recoveryCount recovery drafts")
                    }
                }
                Text(
                    when {
                        results.loading -> "Opening notebook…"
                        results.failed -> "Notebook unavailable"
                        query.isBlank() -> "ON THIS DEVICE  /  " + results.notes.size
                        else -> "MATCHES  /  " + results.notes.size
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                when {
                    results.loading -> Unit
                    results.failed -> NotebookMessage("Could not load notes.", "Retry", vm::reloadNotes)
                    results.notes.isEmpty() -> {
                        if (query.isBlank()) NotebookMessage("A blank notebook.", "Write a note", vm::createNote)
                        else NotebookMessage("No matching notes.", "Clear search") { vm.setSearchQuery("") }
                    }
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        items(results.notes, key = Note::noteId) { note ->
                            NoteRow(
                                note,
                                showActions = openActionsId == note.noteId,
                                onShowActions = { openActionsId = note.noteId },
                                onHideActions = { if (openActionsId == note.noteId) openActionsId = null },
                                onOpen = {
                                    openActionsId = null
                                    vm.openNote(note.noteId)
                                },
                                onRead = {
                                    openActionsId = null
                                    vm.openNote(note.noteId, startInPreview = true)
                                },
                                onTrash = {
                                    openActionsId = null
                                    vm.moveToTrash(note.noteId, note.stamp)
                                },
                            )
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }

    if (showGestures) {
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val forward = if (rtl) "right" else "left"
        val back = if (rtl) "left" else "right"
        AlertDialog(
            onDismissRequest = { showGestures = false },
            title = { Text("Gestures") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Swipe a note $back to read it, or tap to edit. Swipe $forward for actions and $back to close them.")
                    Text("On a page or title, swipe $forward for Preview. Swipe $back to edit, then again for the notebook.")
                    Text("Start on either purple arrow under the toolbar and pull inward. Keep your finger down, slide up or down, then lift to choose. Return toward the arrow to cancel. Tap an arrow for buttons.")
                    Text("Back closes the keyboard first. When searching with the keyboard down, Back clears the search.")
                    Text("For buttons, choose Side menu in the toolbar. Trash and Recovery share this menu; it cannot change or remove a note.")
                    Text("Use the title while selecting text or composing a word.")
                    Text("Swipe $back in Trash or Recovery drafts to return. No swipe deletes a note.")
                }
            },
            confirmButton = { TextButton(onClick = { showGestures = false }) { Text("Got it") } },
        )
    }
}

@Composable
private fun NoteRow(
    note: Note,
    showActions: Boolean,
    onShowActions: () -> Unit,
    onHideActions: () -> Unit,
    onOpen: () -> Unit,
    onRead: () -> Unit,
    onTrash: () -> Unit,
) {
    val title = note.path.substringAfterLast('/').removeSuffix(".md")
    SwipeSurface(
        modifier = Modifier.padding(horizontal = 6.dp),
        forward = if (showActions) null else SwipeAction("Actions", onShowActions),
        backward = if (showActions) SwipeAction("Close", onHideActions) else SwipeAction("Read", onRead),
    ) {
        Column {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    Column {
                        val folder = note.path.substringBeforeLast('/', "")
                        if (folder.isNotEmpty()) Text(
                            folder, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            note.content.lineSequence().firstOrNull { it.isNotBlank() }?.take(200) ?: "Empty note",
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        val tags = remember(note.content) { TAG_REGEX.findAll(note.content).map { it.value }.distinct().take(3).toList() }
                        if (tags.isNotEmpty()) Text(
                            tags.joinToString("  "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                trailingContent = {
                    IconButton(onClick = if (showActions) onHideActions else onShowActions) {
                        Icon(Icons.Filled.MoreVert, contentDescription = if (showActions) "Hide actions for $title" else "Show actions for $title")
                    }
                },
                modifier = Modifier.testTag("note-row").clickable(onClick = onOpen),
            )
            AnimatedVisibility(visible = showActions) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onRead) { Text("Read") }
                    TextButton(onClick = onHideActions) { Text("Close") }
                    TextButton(onClick = onTrash) {
                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                        Text("Move to Trash", Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}

private val TAG_REGEX = Regex("(?<!\\S)![\\p{L}\\p{N}_-]+")
