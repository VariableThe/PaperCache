package com.papercache.mobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.papercache.mobile.data.Note

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrashScreen(
    vm: NoteViewModel,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onOpenRecovery: () -> Unit,
) {
    val trash by vm.trashedNotes.collectAsStateWithLifecycle()
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteEpoch by rememberSaveable { mutableStateOf<Long?>(null) }
    val dialogItem = trash.notes.firstOrNull { it.noteId == deleteId && it.writeEpoch == deleteEpoch }
    var showSideMenu by remember { mutableStateOf(false) }
    SideMenuHost(
        actions = listOf(
            SideAction("notes", "Back to notes", Icons.AutoMirrored.Filled.ArrowBack, onBack),
            SideAction("recovery", "Recovery drafts", Icons.Filled.Restore, onOpenRecovery),
        ),
        showButtons = showSideMenu && dialogItem == null,
        onDismissButtons = { showSideMenu = false },
        gestureEnabled = dialogItem == null,
    ) { sideControls ->
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = { Text("Trash") },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                        actions = { SideMenuToolbarButton(dialogItem == null) { showSideMenu = true } },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to notes")
                            }
                        },
                    )
                    sideControls()
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            SwipeSurface(
                modifier = Modifier.padding(padding).fillMaxSize().testTag("trash-page"),
                backward = if (dialogItem == null) SwipeAction("Notes", onBack) else null,
            ) {
                Column(Modifier.fillMaxSize()) {
                    when {
                        trash.loading -> NotebookMessage("Opening Trash…")
                        trash.failed -> NotebookMessage("Could not open Trash.", "Retry", vm::reloadNotes)
                        trash.notes.isEmpty() -> NotebookMessage("Trash is empty.")
                        else -> LazyColumn {
                            items(trash.notes, key = Note::noteId) { note ->
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                                    headlineContent = { Text(note.path, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    trailingContent = {
                                        Row {
                                            IconButton(onClick = { vm.restore(note.noteId, note.writeEpoch) }) {
                                                Icon(Icons.Filled.Restore, contentDescription = "Restore note")
                                            }
                                            IconButton(onClick = { deleteId = note.noteId; deleteEpoch = note.writeEpoch }) {
                                                Icon(Icons.Filled.DeleteForever, contentDescription = "Delete note forever")
                                            }
                                        }
                                    },
                                )
                                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    dialogItem?.let { note ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("Delete this note forever?") },
            text = { Text(note.path + " cannot be recovered after deletion.") },
            confirmButton = {
                TextButton(onClick = { deleteId = null; vm.hardDelete(note.noteId, note.writeEpoch) }) {
                    Text("Delete forever", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Cancel") } },
        )
    }
}
