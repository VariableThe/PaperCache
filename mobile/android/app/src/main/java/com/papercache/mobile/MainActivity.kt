package com.papercache.mobile

import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelProvider
import com.papercache.mobile.data.AppDatabase
import com.papercache.mobile.data.NoteRepository
import com.papercache.mobile.data.RoomDraftRecoveryStore
import com.papercache.mobile.sync.BundleCodec
import com.papercache.mobile.sync.ExchangeDecision
import com.papercache.mobile.sync.NoteBundleRepository
import com.papercache.mobile.ui.EditorScreen
import com.papercache.mobile.ui.NoteListScreen
import com.papercache.mobile.ui.NoteViewModel
import com.papercache.mobile.ui.RecoveryDraftsScreen
import com.papercache.mobile.ui.TrashScreen
import com.papercache.mobile.ui.notebookKeyboardVisible
import com.papercache.mobile.ui.theme.PaperCacheTheme
import com.papercache.mobile.util.NoteFiles
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var notes: NoteViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val db = AppDatabase.get(this)
        val repo = NoteRepository(db.noteDao())
        val prefs = getSharedPreferences("note_exchange", MODE_PRIVATE)
        val id = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }
        val vm = ViewModelProvider(
            this, NoteViewModel.factory(repo, NoteBundleRepository(db, id), RoomDraftRecoveryStore(db)),
        )[NoteViewModel::class.java]
        notes = vm
        setContent { PaperCacheTheme { Notebook(vm) } }
    }

    override fun onStop() {
        notes?.flushEdits()
        super.onStop()
    }
}

@Composable
private fun Notebook(vm: NoteViewModel) {
    val editor by vm.editor.collectAsStateWithLifecycle()
    val bundle by vm.exchangePreview.collectAsStateWithLifecycle()
    val recoveries by vm.recoveries.collectAsStateWithLifecycle()
    val savingRecoveries by vm.savingRecoveries.collectAsStateWithLifecycle()
    var showTrash by rememberSaveable { mutableStateOf(false) }
    var showRecovery by rememberSaveable { mutableStateOf(false) }
    var bundleExportNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val resolver = LocalContext.current.contentResolver
    val returnToNotebook: () -> Unit = { showTrash = false; showRecovery = false }
    val openTrash: () -> Unit = { showRecovery = false; showTrash = true }
    val openRecovery: () -> Unit = { showTrash = false; showRecovery = true }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importNote {
            withContext(Dispatchers.IO) {
                val path = NoteFiles.importedPath(resolver.displayName(uri))
                val text = checkNotNull(resolver.openInputStream(uri)).use(NoteFiles::readMarkdown)
                path to text
            }
        }
    }

    val bundleImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.previewBundle {
            withContext(Dispatchers.IO) {
                checkNotNull(resolver.openInputStream(uri)).use(BundleCodec::read)
            }
        }
    }

    val bundleExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val noteId = bundleExportNoteId
        bundleExportNoteId = null
        if (uri != null && noteId != null) vm.exportBundle(noteId) { text ->
            withContext(Dispatchers.IO) {
                checkNotNull(resolver.openOutputStream(uri)).use { it.write(text.toByteArray()) }
            }
        }
    }

    LaunchedEffect(vm) {
        vm.notices.collect { notice ->
            val hasAction = notice.undoTrash != null || notice.recoverDraft != null
            val result = snackbar.showSnackbar(
                message = notice.text,
                actionLabel = when {
                    notice.undoTrash != null -> "Undo"
                    notice.recoverDraft != null -> "Recover draft"
                    else -> null
                },
                duration = if (hasAction) SnackbarDuration.Long else SnackbarDuration.Short,
                withDismissAction = hasAction,
            )
            if (result == SnackbarResult.ActionPerformed) {
                notice.undoTrash?.let { vm.restore(it.noteId, it.epoch, fromUndo = true) }
                if (notice.recoverDraft != null) {
                    vm.closeEditor()
                    openRecovery()
                }
            }
        }
    }

    BackHandler(enabled = !notebookKeyboardVisible() && (editor != null || showTrash || showRecovery)) {
        if (editor != null) vm.closeEditor() else returnToNotebook()
    }

    val open = editor
    when {
        open != null -> key(open.noteId) {
            val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
                if (uri != null) vm.exportNote(open.content) { snapshot ->
                    withContext(Dispatchers.IO) {
                        checkNotNull(resolver.openOutputStream(uri)).use { it.write(snapshot.toByteArray()) }
                    }
                }
            }
            EditorScreen(
                vm, open, snackbar,
                onExport = { exporter.launch(open.path.substringAfterLast('/')) },
                onExportBundle = {
                    bundleExportNoteId = open.noteId
                    bundleExporter.launch(open.path.substringAfterLast('/').removeSuffix(".md") + ".pc-note.json")
                },
            )
        }
        showTrash -> TrashScreen(vm, snackbar, onBack = returnToNotebook, onOpenRecovery = openRecovery)
        showRecovery -> RecoveryDraftsScreen(
            recoveries, savingRecoveries, snackbar,
            onBack = returnToNotebook,
            onOpenTrash = openTrash,
            onRetry = vm::reloadNotes,
            onSaveCopy = vm::saveRecoveryCopy,
        )
        else -> NoteListScreen(
            vm = vm,
            snackbar = snackbar,
            onOpenTrash = openTrash,
            onOpenRecovery = openRecovery,
            recoveryCount = recoveries.drafts.size,
            onImport = { importer.launch(arrayOf("text/markdown", "text/plain", "application/octet-stream")) },
            onImportBundle = { bundleImporter.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
        )
    }
    bundle?.let { item ->
        val head = item.bundle.trace.head
        val label = when (item.decision) {
            ExchangeDecision.ADD -> "Add this note?"
            ExchangeDecision.FAST_FORWARD -> "Apply this verified note update?"
            ExchangeDecision.SAME -> "Already up to date"
            ExchangeDecision.OLDER -> "This bundle is an older revision"
            ExchangeDecision.CONFLICT -> "Review needed"
        }
        val canApply = item.decision in setOf(ExchangeDecision.ADD, ExchangeDecision.FAST_FORWARD)
        val detail = when (item.decision) {
            ExchangeDecision.ADD -> "Adds a new local note. No other notes are changed."
            ExchangeDecision.FAST_FORWARD -> "Your local copy is unchanged since the shared baseline."
            ExchangeDecision.CONFLICT -> "The path, local edits, or history does not match safely. Nothing was changed."
            else -> "Nothing was changed."
        }
        AlertDialog(
            onDismissRequest = vm::dismissBundle,
            title = { Text(label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(head.path + "\nRevision " + head.revId.take(12), style = MaterialTheme.typography.labelMedium)
                    Text(detail)
                    if (canApply) {
                        Text("Incoming text excerpt", style = MaterialTheme.typography.labelMedium)
                        val excerpt = item.bundle.body.take(360).ifBlank { "(empty note)" }
                        Text(excerpt, maxLines = 6, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = if (canApply) vm::acceptBundle else vm::dismissBundle) {
                    Text(if (canApply) "Apply this revision" else "Close")
                }
            },
            dismissButton = if (canApply) {
                { TextButton(onClick = vm::dismissBundle) { Text("Cancel") } }
            } else null,
        )
    }
}

private fun ContentResolver.displayName(uri: Uri): String? =
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
