package com.windroid.ui.explorer

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.windroid.core.formatBytes
import com.windroid.programs.Program
import com.windroid.ui.InfoRow
import com.winlator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

enum class Filter(val extensions: Set<String>?) {
    ALL(null), EXE(setOf("exe", "msi", "bat", "cmd", "lnk")), DLL(setOf("dll", "ocx", "sys")), ZIP(setOf("zip"))
}

/** What the explorer asks the app to do with a picked file. */
sealed class ExplorerAction {
    data class AddLocalFile(val file: File) : ExplorerAction()
    data class AddLocalFolder(val dir: File, val exe: String) : ExplorerAction()
    data class AddDocFile(val uri: Uri) : ExplorerAction()
    data class AddDocFolder(val treeUri: Uri, val folderDocumentId: String, val exe: String) : ExplorerAction()
    data class AddZip(val uri: Uri) : ExplorerAction()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FileExplorerScreen(
    programs: List<Program>,
    environmentDrive: (Program) -> File?,
    grantedTrees: List<Uri>,
    startAt: File?,
    onGrantFolder: () -> Unit,
    onRevoke: (Uri) -> Unit,
    onAction: (ExplorerAction) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val fs = remember { Fs(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    // Navigation stack: empty = the roots page.
    val stack = remember { mutableStateListOf<FsNode>() }
    var entries by remember { mutableStateOf<List<FsNode>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf(Filter.ALL) }
    var query by remember { mutableStateOf<String?>(null) }
    val selection = remember { mutableStateListOf<FsNode>() }
    var clipboard by remember { mutableStateOf<Pair<List<FsNode>, Boolean>?>(null) } // nodes, isMove
    var dialog by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<FsNode?>(null) }
    var textInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val doneMsg = stringResource(R.string.wd_done)
    val failMsg = stringResource(R.string.wd_operation_failed)

    LaunchedEffect(startAt) { if (startAt != null && stack.isEmpty()) stack += FsNode.Local(startAt) }
    val current = stack.lastOrNull()
    LaunchedEffect(current, reload) {
        selection.clear()
        if (current == null) { entries = emptyList(); return@LaunchedEffect }
        loading = true
        entries = withContext(Dispatchers.IO) { runCatching { fs.list(current) }.getOrDefault(emptyList()) }
        loading = false
    }

    fun runOp(op: suspend () -> Boolean) {
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { op() }.getOrDefault(false) }
            busy = false; reload++
            snackbar.showSnackbar(if (ok) doneMsg else failMsg)
        }
    }

    BackHandler(enabled = stack.isNotEmpty() || selection.isNotEmpty()) {
        if (selection.isNotEmpty()) selection.clear() else stack.removeAt(stack.lastIndex)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    if (selection.isNotEmpty()) Text(stringResource(R.string.wd_selected_count, selection.size))
                    else if (query != null) OutlinedTextField(value = query!!, onValueChange = { query = it }, singleLine = true, placeholder = { Text(stringResource(R.string.wd_search)) }, modifier = Modifier.fillMaxWidth())
                    else Column {
                        Text(current?.name ?: stringResource(R.string.wd_file_explorer), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        current?.let { Text(it.displayPath, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        when {
                            selection.isNotEmpty() -> selection.clear()
                            query != null -> query = null
                            stack.isNotEmpty() -> stack.removeAt(stack.lastIndex)
                            else -> onBack()
                        }
                    }) { Icon(if (selection.isNotEmpty() || query != null) Icons.Outlined.Close else Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.wd_back)) }
                },
                actions = {
                    if (current != null && selection.isEmpty()) {
                        if (query == null) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Search, stringResource(R.string.wd_search)) }
                        IconButton(onClick = { textInput = ""; dialog = "mkdir" }) { Icon(Icons.Outlined.CreateNewFolder, stringResource(R.string.wd_new_folder)) }
                        clipboard?.let { (nodes, isMove) ->
                            IconButton(onClick = {
                                val dest = current
                                clipboard = null
                                runOp { nodes.all { if (isMove) fs.move(it, dest) else fs.copy(it, dest) } }
                            }) { Icon(Icons.Outlined.ContentPaste, stringResource(R.string.wd_paste_here)) }
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (selection.isNotEmpty()) BottomAppBar {
                IconButton(onClick = { clipboard = selection.toList() to false; selection.clear() }) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.wd_copy)) }
                IconButton(onClick = { clipboard = selection.toList() to true; selection.clear() }) { Icon(Icons.Outlined.DriveFileMove, stringResource(R.string.wd_move)) }
                if (selection.size == 1) {
                    IconButton(onClick = { target = selection[0]; textInput = selection[0].name; dialog = "rename" }) { Icon(Icons.Outlined.DriveFileRenameOutline, stringResource(R.string.wd_rename)) }
                    IconButton(onClick = { target = selection[0]; dialog = "details" }) { Icon(Icons.Outlined.Info, stringResource(R.string.wd_details)) }
                }
                IconButton(onClick = { dialog = "delete" }) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.wd_delete)) }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            clipboard?.let { (nodes, isMove) ->
                Text(
                    stringResource(if (isMove) R.string.wd_clipboard_move else R.string.wd_clipboard_copy, nodes.size),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (current == null) {
                RootsList(programs, environmentDrive, grantedTrees, onOpen = { stack += it }, onGrantFolder = onGrantFolder, onRevoke = onRevoke)
                return@Column
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Filter.entries.forEach { f ->
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = {
                        Text(stringResource(when (f) { Filter.ALL -> R.string.wd_filter_all; Filter.EXE -> R.string.wd_filter_exe; Filter.DLL -> R.string.wd_filter_dll; Filter.ZIP -> R.string.wd_filter_zip }))
                    })
                }
            }
            if (loading || busy) {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
            }
            val shown = entries.filter { n ->
                (n.isDirectory || filter.extensions?.contains(n.extension) != false) &&
                    (query.isNullOrBlank() || n.name.contains(query!!, ignoreCase = true))
            }
            if (!loading && shown.isEmpty()) Text(stringResource(R.string.wd_empty_folder), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.displayPath }) { node ->
                    val selected = node in selection
                    ListItem(
                        headlineContent = { Text(node.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Text(
                                if (node.isDirectory) stringResource(R.string.wd_folder)
                                else formatBytes(node.size) + (if (node.modified > 0) "  ·  " + DateFormat.getDateInstance(DateFormat.SHORT).format(Date(node.modified)) else ""),
                            )
                        },
                        leadingContent = {
                            Icon(
                                if (selected) Icons.Outlined.CheckCircle else iconFor(node), null,
                                tint = if (selected || node.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                when {
                                    selection.isNotEmpty() -> if (selected) selection.remove(node) else selection.add(node)
                                    node.isDirectory -> { stack += node; query = null }
                                    else -> { target = node; dialog = "file" }
                                }
                            },
                            onLongClick = { if (selected) selection.remove(node) else selection.add(node) },
                        ),
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    val t = target
    when (dialog) {
        "mkdir", "rename" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(if (dialog == "mkdir") R.string.wd_new_folder else R.string.wd_rename)) },
            text = { OutlinedTextField(value = textInput, onValueChange = { textInput = it }, singleLine = true, label = { Text(stringResource(R.string.wd_name)) }) },
            confirmButton = {
                TextButton(enabled = textInput.isNotBlank(), onClick = {
                    val name = textInput; val isMkdir = dialog == "mkdir"; val dir = current
                    dialog = null
                    if (isMkdir && dir != null) runOp { fs.mkdir(dir, name) } else if (t != null) runOp { fs.rename(t, name) }
                }) { Text(stringResource(R.string.wd_ok)) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.wd_cancel)) } },
        )
        "delete" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.wd_delete)) },
            text = { Text(stringResource(R.string.wd_confirm_delete_items, selection.size)) },
            confirmButton = {
                TextButton(onClick = { val nodes = selection.toList(); dialog = null; runOp { nodes.all { fs.delete(it) } } }) {
                    Text(stringResource(R.string.wd_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.wd_cancel)) } },
        )
        "details" -> if (t != null) AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(t.name) },
            text = {
                Column {
                    InfoRow(stringResource(R.string.wd_type), if (t.isDirectory) stringResource(R.string.wd_folder) else t.extension.uppercase().ifEmpty { stringResource(R.string.wd_file) })
                    if (!t.isDirectory) InfoRow(stringResource(R.string.wd_size), formatBytes(t.size))
                    if (t.modified > 0) InfoRow(stringResource(R.string.wd_modified), DateFormat.getDateTimeInstance().format(Date(t.modified)))
                    Text(t.displayPath, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.wd_close)) } },
        )
        "file" -> if (t != null) FileActionsDialog(t, current, onDismiss = { dialog = null }, onAction = { dialog = null; onAction(it) }, onExtract = { node, dest ->
            dialog = null
            runOp { extractZip(context, fs, node, dest) }
        }, fs = fs)
    }
}

@Composable
private fun FileActionsDialog(node: FsNode, dir: FsNode?, fs: Fs, onDismiss: () -> Unit, onAction: (ExplorerAction) -> Unit, onExtract: (FsNode, FsNode) -> Unit) {
    val ext = node.extension
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(node.name) },
        text = {
            Column {
                if (ext == "exe" || ext == "msi") {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.wd_add_as_program)) },
                        supportingContent = { Text(stringResource(R.string.wd_pick_folder)) },
                        leadingContent = { Icon(Icons.Outlined.AddCircleOutline, null) },
                        modifier = Modifier.combinedClickableCompat {
                            onAction(when {
                                node is FsNode.Local -> ExplorerAction.AddLocalFolder(node.file.parentFile!!, node.file.name)
                                node is FsNode.Doc && dir is FsNode.Doc -> ExplorerAction.AddDocFolder(node.treeUri, dir.documentId, node.name)
                                else -> ExplorerAction.AddDocFile((node as FsNode.Doc).uri)
                            })
                        },
                    )
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.wd_add_as_program)) },
                        supportingContent = { Text(stringResource(R.string.wd_pick_exe)) },
                        leadingContent = { Icon(Icons.Outlined.InsertDriveFile, null) },
                        modifier = Modifier.combinedClickableCompat {
                            onAction(if (node is FsNode.Local) ExplorerAction.AddLocalFile(node.file) else ExplorerAction.AddDocFile((node as FsNode.Doc).uri))
                        },
                    )
                }
                if (ext == "zip") {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.wd_add_as_program)) },
                        leadingContent = { Icon(Icons.Outlined.AddCircleOutline, null) },
                        modifier = Modifier.combinedClickableCompat { onAction(ExplorerAction.AddZip(fs.uriOf(node))) },
                    )
                    if (dir != null) ListItem(
                        headlineContent = { Text(stringResource(R.string.wd_extract_zip)) },
                        leadingContent = { Icon(Icons.Outlined.Unarchive, null) },
                        modifier = Modifier.combinedClickableCompat { onExtract(node, dir) },
                    )
                }
                InfoRow(stringResource(R.string.wd_size), formatBytes(node.size))
                Text(node.displayPath, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.wd_close)) } },
    )
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit) = this.then(Modifier.combinedClickable(onClick = onClick))

/** Extracts a ZIP into [dest] (zip-slip safe): to a temp folder first, then copied with [Fs]. */
private fun extractZip(context: android.content.Context, fs: Fs, zip: FsNode, dest: FsNode): Boolean {
    val tmp = File(context.cacheDir, "extract-" + System.currentTimeMillis())
    tmp.mkdirs()
    try {
        val root = tmp.canonicalPath + File.separator
        java.util.zip.ZipInputStream(fs.openIn(zip).buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val out = File(tmp, e.name)
                if (!out.canonicalPath.startsWith(root)) continue
                if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { z.copyTo(it) } }
            }
        }
        return tmp.listFiles()?.all { fs.copy(FsNode.Local(it), dest) } ?: false
    } finally {
        tmp.deleteRecursively()
    }
}

private fun iconFor(node: FsNode) = when {
    node.isDirectory -> Icons.Outlined.Folder
    node.extension in setOf("exe", "msi", "bat", "cmd", "lnk") -> Icons.Outlined.Apps
    node.extension in setOf("dll", "ocx", "sys") -> Icons.Outlined.Extension
    node.extension in setOf("zip", "7z", "rar") -> Icons.Outlined.FolderZip
    else -> Icons.Outlined.InsertDriveFile
}

@Composable
private fun RootsList(
    programs: List<Program>,
    environmentDrive: (Program) -> File?,
    grantedTrees: List<Uri>,
    onOpen: (FsNode) -> Unit,
    onGrantFolder: () -> Unit,
    onRevoke: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val roots = remember(grantedTrees) { grantedTrees.mapNotNull { runCatching { Fs.treeRoot(context, it) }.getOrNull() } }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.wd_grant_folder)) },
                supportingContent = { Text(stringResource(R.string.wd_grant_folder_desc)) },
                leadingContent = { Icon(Icons.Outlined.CreateNewFolder, null, tint = MaterialTheme.colorScheme.primary) },
                modifier = Modifier.combinedClickableCompat(onGrantFolder),
            )
            HorizontalDivider()
        }
        items(roots, key = { it.treeUri.toString() }) { root ->
            ListItem(
                headlineContent = { Text(root.name) },
                supportingContent = { Text(root.treeUri.authority ?: "") },
                leadingContent = { Icon(Icons.Outlined.FolderSpecial, null, tint = MaterialTheme.colorScheme.primary) },
                trailingContent = { IconButton(onClick = { onRevoke(root.treeUri) }) { Icon(Icons.Outlined.LinkOff, stringResource(R.string.wd_remove_access)) } },
                modifier = Modifier.combinedClickableCompat { onOpen(root) },
            )
        }
        if (programs.isNotEmpty()) item {
            Text(stringResource(R.string.wd_root_environments), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp))
        }
        items(programs, key = { it.id }) { p ->
            val drive = environmentDrive(p) ?: return@items
            ListItem(
                headlineContent = { Text(p.name) },
                supportingContent = { Text("C:\\") },
                leadingContent = { Icon(Icons.Outlined.DesktopWindows, null) },
                modifier = Modifier.combinedClickableCompat { onOpen(FsNode.Local(drive, label = "${p.name} (C:)", displayRoot = "${p.name}/C:")) },
            )
        }
        item { Spacer(Modifier.width(1.dp)) }
    }
}
