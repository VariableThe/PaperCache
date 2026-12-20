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
import androidx.compose.material3.SnackbarDuration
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelProvider
import com.papercache.mobile.data.AppDatabase
import com.papercache.mobile.data.NoteRepository
import com.papercache.mobile.ui.EditorScreen
import com.papercache.mobile.ui.NoteListScreen
import com.papercache.mobile.ui.NoteViewModel
import com.papercache.mobile.ui.TrashScreen
import com.papercache.mobile.ui.theme.PaperCacheTheme
import com.papercache.mobile.util.NoteFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var notes: NoteViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = NoteRepository(AppDatabase.get(this).noteDao())
        val vm = ViewModelProvider(this, NoteViewModel.factory(repo))[NoteViewModel::class.java]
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
    var showTrash by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val resolver = LocalContext.current.contentResolver

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importNote {
            withContext(Dispatchers.IO) {
                val path = NoteFiles.importedPath(resolver.displayName(uri))
                val text = checkNotNull(resolver.openInputStream(uri)).use(NoteFiles::readMarkdown)
                path to text
            }
        }
    }

    LaunchedEffect(vm) {
        vm.notices.collect { notice ->
            val result = snackbar.showSnackbar(
                message = notice.text,
                actionLabel = notice.undoTrash?.let { "Undo" },
                withDismissAction = notice.undoTrash != null,
                duration = if (notice.undoTrash != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) notice.undoTrash?.let(vm::restore)
        }
    }

    BackHandler(enabled = editor != null || showTrash) {
        if (editor != null) vm.closeEditor() else showTrash = false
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
            EditorScreen(vm, open, snackbar, onExport = { exporter.launch(open.path.substringAfterLast('/')) })
        }
        showTrash -> TrashScreen(vm, snackbar, onBack = { showTrash = false })
        else -> NoteListScreen(
            vm = vm,
            snackbar = snackbar,
            onOpenTrash = { showTrash = true },
            onImport = { importer.launch(arrayOf("text/markdown", "text/plain", "application/octet-stream")) },
        )
    }
}

private fun ContentResolver.displayName(uri: Uri): String? =
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
