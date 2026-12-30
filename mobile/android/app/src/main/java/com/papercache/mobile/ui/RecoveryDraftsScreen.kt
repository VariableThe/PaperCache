package com.papercache.mobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papercache.mobile.data.RecoveryDraft

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecoveryDraftsScreen(
    state: RecoveryList,
    saving: Set<String>,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onOpenTrash: () -> Unit,
    onRetry: () -> Unit,
    onSaveCopy: (String) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val dialogItem = state.drafts.firstOrNull { it.draftId == selected }
    var showSideMenu by remember { mutableStateOf(false) }
    SideMenuHost(
        actions = listOf(
            SideAction("notes", "Back to notes", Icons.AutoMirrored.Filled.ArrowBack, onBack),
            SideAction("trash", "Open Trash", Icons.Filled.Delete, onOpenTrash),
        ),
        showButtons = showSideMenu && dialogItem == null,
        onDismissButtons = { showSideMenu = false },
        gestureEnabled = dialogItem == null,
    ) { sideControls ->
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = { Text("Recovery drafts") },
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
                modifier = Modifier.padding(padding).fillMaxSize().testTag("recovery-page"),
                backward = if (dialogItem == null) SwipeAction("Notes", onBack) else null,
            ) {
                Column(Modifier.fillMaxSize()) {
                    if (state.drafts.isEmpty()) {
                        if (state.unavailable) {
                            NotebookMessage("Could not load saved recovery drafts.", "Retry", onRetry)
                        } else {
                            NotebookMessage("No drafts to recover.")
                        }
                    } else {
                        if (state.unavailable) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Could not load saved recovery drafts.",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                TextButton(onClick = onRetry) { Text("Retry") }
                            }
                        }
                        LazyColumn(Modifier.weight(1f)) {
                            items(state.drafts, key = RecoveryDraft::draftId) { draft ->
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                                    headlineContent = { Text(draft.path, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = {
                                        Text(draft.excerpt(160), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    },
                                    trailingContent = {
                                        TextButton(
                                            onClick = { selected = draft.draftId },
                                            enabled = draft.draftId !in saving,
                                        ) { Text("Review") }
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

    dialogItem?.let { draft ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("Save draft as a copy?") },
            text = {
                Column {
                    Text(draft.path, style = MaterialTheme.typography.labelMedium)
                    Text(draft.excerpt(500), maxLines = 6, overflow = TextOverflow.Ellipsis)
                    Text("Creates a separate note. The original stays unchanged.")
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(
                    onClick = { selected = null; onSaveCopy(draft.draftId) },
                    enabled = draft.draftId !in saving,
                ) { Text("Save copy") }
            },
        )
    }
}

private fun RecoveryDraft.excerpt(limit: Int): String = content.orEmpty().take(limit).ifBlank { "(empty draft)" }
