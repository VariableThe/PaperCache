package com.papercache.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papercache.mobile.util.BlockKind
import com.papercache.mobile.util.NoteFiles
import com.papercache.mobile.util.PreviewLine
import com.papercache.mobile.util.previewLines
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorScreen(
    vm: NoteViewModel,
    note: EditorState,
    snackbar: SnackbarHostState,
    onExport: () -> Unit,
    onExportBundle: () -> Unit,
) {
    var preview by rememberSaveable { mutableStateOf(note.startInPreview) }
    val previewScroll = rememberLazyListState()
    // Keep cursor and composition metadata, never another copy of the draft.
    var selection by remember { mutableStateOf(TextRange.Zero) }
    var composition by remember { mutableStateOf<TextRange?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val switchMode = {
        composition = null
        if (!preview) keyboard?.hide()
        preview = !preview
    }
    val forward = if (!preview && !note.busy) SwipeAction("Preview", switchMode) else null
    val backward = when {
        note.busy -> null
        preview -> SwipeAction("Edit", switchMode)
        note.save == SaveState.FAILED || note.save == SaveState.CONFLICT -> null
        else -> SwipeAction("Notes", vm::closeEditor)
    }
    val selecting = !preview && (!selection.collapsed || composition != null)
    val bodySwipeEnabled = !selecting && !notebookKeyboardVisible()
    var rename by rememberSaveable { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showSideMenu by remember { mutableStateOf(false) }
    val folder = note.path.substringBeforeLast('/', "")

    SideMenuHost(
        actions = buildList {
            add(SideAction("mode", if (preview) "Edit" else "Preview", if (preview) Icons.Filled.Edit else Icons.Filled.MenuBook, switchMode))
            if (note.save != SaveState.FAILED && note.save != SaveState.CONFLICT) {
                add(SideAction("notes", "Back to notes", Icons.AutoMirrored.Filled.ArrowBack, vm::closeEditor))
            }
            add(SideAction("actions", "Note actions", Icons.Filled.MoreVert) { showMenu = true })
        },
        showButtons = showSideMenu && !note.busy,
        onDismissButtons = { showSideMenu = false },
        gestureEnabled = !note.busy && !selecting && !showMenu && !rename,
    ) { sideControls ->
        Scaffold(
            modifier = Modifier.imePadding(),
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                        title = {
                            SwipeSurface(
                                modifier = Modifier.fillMaxWidth().testTag("editor-title-swipe"),
                                forward = forward,
                                backward = backward,
                            ) {
                                Text(note.path.substringAfterLast('/').removeSuffix(".md"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = vm::closeEditor, enabled = !note.busy) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to notes")
                            }
                        },
                        actions = {
                            TextButton(onClick = switchMode) { Text(if (preview) "Edit" else "Preview") }
                            IconButton(onClick = { showMenu = true }, enabled = !note.busy) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Note actions")
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Side menu") },
                                    onClick = { showMenu = false; showSideMenu = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Rename") }, enabled = note.save != SaveState.CONFLICT,
                                    onClick = { showMenu = false; rename = true },
                                )
                                DropdownMenuItem(text = { Text("Export Markdown") }, onClick = { showMenu = false; onExport() })
                                DropdownMenuItem(
                                    text = { Text("Export note bundle") },
                                    enabled = note.save == SaveState.SAVED,
                                    onClick = { showMenu = false; onExportBundle() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Move to Trash") }, enabled = note.save != SaveState.CONFLICT,
                                    onClick = { showMenu = false; vm.trashCurrent() },
                                )
                            }
                        },
                    )
                    sideControls()
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val status = when {
                        note.busy -> "Updating…"
                        note.save == SaveState.SAVING -> "Saving on this device…"
                        note.save == SaveState.FAILED -> "Not saved yet"
                        note.save == SaveState.CONFLICT -> "Note changed elsewhere"
                        else -> "Saved on this device"
                    }
                    Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (note.save == SaveState.FAILED) TextButton(onClick = vm::flushEdits) { Text("Retry") }
                    if (folder.isNotEmpty()) Text(
                        folder, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (note.save == SaveState.CONFLICT) {
                    TextButton(
                        onClick = vm::saveDraftAsCopy,
                        enabled = !note.busy,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    ) { Text("Save draft as copy") }
                }
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                SwipeSurface(
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("note-page"),
                    forward = if (bodySwipeEnabled) forward else null,
                    backward = if (bodySwipeEnabled) backward else null,
                ) {
                    if (preview) {
                        PreviewPage(
                            note.content, !note.busy && note.save != SaveState.CONFLICT,
                            previewScroll,
                        ) { index, source ->
                            vm.togglePreviewTask(index, source)?.let { updated ->
                                selection = selection.afterTaskToggle(note.content, updated)
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = TextFieldValue(note.content, selection, composition),
                            onValueChange = { value ->
                                selection = value.selection
                                composition = value.composition
                                vm.onEditorChange(value.text)
                            },
                            readOnly = note.busy || note.save == SaveState.CONFLICT,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 5.dp).semantics { contentDescription = "Markdown editor" },
                            placeholder = { Text("Start writing…") },
                            textStyle = MaterialTheme.typography.bodyLarge,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                            ),
                        )
                    }
                }
            }
        }
    }

    if (rename) {
        var name by rememberSaveable { mutableStateOf(note.path.removeSuffix(".md")) }
        AlertDialog(
            onDismissRequest = { rename = false },
            title = { Text("Rename note") },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text("Name or folder/name") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = NoteFiles.toMarkdownPath(name) != null,
                    onClick = { rename = false; vm.renameNote(name) },
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { rename = false }) { Text("Cancel") } },
        )
    }
}

// Task toggles replace one checkbox character or insert/remove one token suffix.
private fun TextRange.afterTaskToggle(before: String, after: String): TextRange {
    val delta = after.length - before.length
    if (delta == 0) return this
    var marker = 0
    while (marker < minOf(before.length, after.length) && before[marker] == after[marker]) marker++
    fun shift(offset: Int) = if (offset < marker) offset else maxOf(marker, offset + delta)
    return TextRange(shift(start), shift(end))
}

@Composable
private fun PreviewPage(content: String, enabled: Boolean, scroll: LazyListState, onToggle: (Int, String) -> Unit) {
    var lines by remember(content) { mutableStateOf<List<PreviewLine>>(emptyList()) }
    LaunchedEffect(content) {
        lines = withContext(Dispatchers.Default) { previewLines(content) }
    }
    if (content.isBlank()) {
        NotebookMessage("Nothing to preview yet.")
        return
    }
    // Measuring an empty list during a reparse would reset the saved scroll position.
    if (lines.isEmpty()) return
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
            itemsIndexed(lines) { index, line ->
                when (line.kind) {
                    BlockKind.SPACE -> Spacer(Modifier.height(10.dp))
                    BlockKind.DIVIDER -> HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    BlockKind.TASK -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = line.checked,
                            enabled = enabled,
                            modifier = Modifier.semantics { contentDescription = "Task: " + line.text },
                            onCheckedChange = { onToggle(index, line.source) },
                        )
                        Text(line.text, textDecoration = if (line.checked) TextDecoration.LineThrough else null)
                    }
                    else -> Text(
                        text = when (line.kind) {
                            BlockKind.QUOTE -> "│ " + line.text
                            BlockKind.LIST -> "• " + line.text
                            else -> line.text
                        },
                        modifier = if (line.kind == BlockKind.CODE) {
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp)
                        } else Modifier,
                        style = when (line.kind) {
                            BlockKind.HEADING -> MaterialTheme.typography.titleLarge
                            BlockKind.CODE -> MaterialTheme.typography.bodyMedium
                            else -> MaterialTheme.typography.bodyLarge
                        },
                    )
                }
            }
        }
    }
}
