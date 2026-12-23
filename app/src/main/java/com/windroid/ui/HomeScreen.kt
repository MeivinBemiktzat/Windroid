package com.windroid.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.windroid.core.DeviceInfo
import com.windroid.core.formatBytes
import com.windroid.engine.EngineSession
import com.windroid.engine.RuntimeInstaller
import com.windroid.programs.Library
import com.windroid.programs.LibraryPrefs
import com.windroid.programs.Program
import com.winlator.R

/** Everything the library can do from the home screen; defaults do nothing (previews, tests). */
class LibraryActions(
    val onSort: (Library.SortOrder) -> Unit = {},
    val onView: (Library.ViewMode) -> Unit = {},
    val onFavorite: (Program) -> Unit = {},
    val onRename: (Program, String) -> Unit = { _, _ -> },
    val onNote: (Program, String) -> Unit = { _, _ -> },
    val onCategory: (Program, Library.Category?) -> Unit = { _, _ -> },
    val onDuplicate: (Program) -> Unit = {},
    val onDelete: (Program) -> Unit = {},
    val onUndoDelete: () -> Unit = {},
    val onCommitDelete: () -> Unit = {},
    val onPin: (Program) -> Unit = {},
    val onAddToAppList: (Program) -> Unit = {},
    val onExport: (Program) -> Unit = {},
    val onFixMissing: (Program) -> Unit = {},
    val onImportPackage: () -> Unit = {},
    val onBackup: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onStorage: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onDismissHint: (String) -> Unit = {},
)

private const val FILTER_FAVORITES = "favorites"
private const val HINT_LONG_PRESS = "long_press"
private const val HINT_WIDGET = "widget"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    programs: List<Program>,
    runtime: RuntimeInstaller.State,
    running: EngineSession.Running?,
    device: DeviceInfo,
    iconFile: (Program) -> java.io.File,
    onRun: (Program) -> Unit,
    onDetails: (Program) -> Unit,
    onPickExe: () -> Unit,
    onPickFolder: () -> Unit,
    onPickZip: () -> Unit,
    onExplorer: () -> Unit,
    onSettings: () -> Unit,
    onInstallRuntime: () -> Unit,
    onReturnToRunning: () -> Unit,
    library: LibraryPrefs.Snapshot = LibraryPrefs.Snapshot(),
    missing: Set<String> = emptySet(),
    sizes: Map<String, Long> = emptyMap(),
    appEntries: Set<String> = emptySet(),
    deleting: Program? = null,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    actions: LibraryActions = LibraryActions(),
    now: Long = System.currentTimeMillis(),
) {
    var addMenu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var renameFor by remember { mutableStateOf<Program?>(null) }
    var noteFor by remember { mutableStateOf<Program?>(null) }
    var categoryFor by remember { mutableStateOf<Program?>(null) }
    var deleteFor by remember { mutableStateOf<Program?>(null) }
    var duplicateFor by remember { mutableStateOf<Program?>(null) }
    var cannotDelete by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val gridState = rememberLazyGridState()

    // "Deleted – Undo": the program is removed for real when the snackbar goes away.
    val deletedText = deleting?.let { stringResource(R.string.wd_lib_deleted, it.name) }
    val undoText = stringResource(R.string.wd_lib_undo)
    LaunchedEffect(deleting?.id) {
        if (deleting == null || deletedText == null) return@LaunchedEffect
        val result = snackbar.showSnackbar(deletedText, actionLabel = undoText, withDismissAction = true, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) actions.onUndoDelete() else actions.onCommitDelete()
    }

    val grid = library.view == Library.ViewMode.GRID
    val searching = query.isNotBlank() || filter != null
    val visible = programs.filter { p ->
        Library.matches(p, query, library.entry(p.id).note) && when (filter) {
            null -> true
            FILTER_FAVORITES -> library.entry(p.id).favorite
            else -> library.category(p).name == filter
        }
    }
    val sorted = Library.sort(visible, library.sort, sizes)
    val favorites = if (searching) emptyList() else sorted.filter { library.entry(it.id).favorite }
    val rest = if (searching) sorted else sorted.filterNot { library.entry(it.id).favorite }
    val recent = if (searching || programs.size < 4) emptyList() else Library.recent(programs, 6)
    val categories = programs.groupingBy { library.category(it) }.eachCount()
    val anyFavorite = programs.any { library.entry(it.id).favorite }
    val showChips = programs.size >= 4 && (categories.size >= 2 || anyFavorite)

    val callbacks = CardCallbacks(
        onRun = { p -> if (p.id in missing) actions.onFixMissing(p) else onRun(p) },
        onMenu = { menuFor = it.id },
        onFavorite = actions.onFavorite,
        onMenuDismiss = { menuFor = null },
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.wd_app_name), fontWeight = FontWeight.SemiBold) },
                actions = {
                    if (programs.size >= 2) Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, stringResource(R.string.wd_lib_sort)) }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            Library.SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(sortLabel(order)) },
                                    leadingIcon = { if (order == library.sort) Icon(Icons.Outlined.Check, null) else Spacer(Modifier.size(24.dp)) },
                                    onClick = { sortMenu = false; actions.onSort(order) },
                                )
                            }
                        }
                    }
                    IconButton(onClick = onExplorer) { Icon(Icons.Outlined.FolderOpen, stringResource(R.string.wd_file_explorer)) }
                    IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, stringResource(R.string.wd_settings)) }
                    Box {
                        IconButton(onClick = { moreMenu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.wd_lib_more)) }
                        DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                            MenuItem(if (grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView, stringResource(if (grid) R.string.wd_lib_view_list else R.string.wd_lib_view_grid)) {
                                moreMenu = false; actions.onView(if (grid) Library.ViewMode.LIST else Library.ViewMode.GRID)
                            }
                            MenuItem(Icons.Outlined.Refresh, stringResource(R.string.wd_lib_refresh)) { moreMenu = false; actions.onRefresh() }
                            MenuItem(Icons.Outlined.Storage, stringResource(R.string.wd_lib_storage_title)) { moreMenu = false; actions.onStorage() }
                            HorizontalDivider()
                            MenuItem(Icons.Outlined.Unarchive, stringResource(R.string.wd_lib_pick_package)) { moreMenu = false; actions.onImportPackage() }
                            MenuItem(Icons.Outlined.Backup, stringResource(R.string.wd_lib_backup)) { moreMenu = false; actions.onBackup() }
                            MenuItem(Icons.Outlined.Restore, stringResource(R.string.wd_lib_restore)) { moreMenu = false; actions.onRestore() }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End) {
                DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                    MenuItem(Icons.Outlined.InsertDriveFile, stringResource(R.string.wd_pick_exe)) { addMenu = false; onPickExe() }
                    MenuItem(Icons.Outlined.CreateNewFolder, stringResource(R.string.wd_pick_folder)) { addMenu = false; onPickFolder() }
                    MenuItem(Icons.Outlined.FolderZip, stringResource(R.string.wd_lib_pick_archive)) { addMenu = false; onPickZip() }
                    MenuItem(Icons.Outlined.Unarchive, stringResource(R.string.wd_lib_pick_package)) { addMenu = false; actions.onImportPackage() }
                    MenuItem(Icons.Outlined.FolderOpen, stringResource(R.string.wd_from_explorer)) { addMenu = false; onExplorer() }
                }
                ExtendedFloatingActionButton(
                    onClick = { addMenu = true },
                    icon = { Icon(Icons.Outlined.Add, null) },
                    text = { Text(stringResource(R.string.wd_add_program)) },
                    expanded = !gridState.canScrollBackward || programs.size < 6,
                )
            }
        },
    ) { padding ->
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = if (grid) 104.dp else 300.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(if (grid) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (grid) 8.dp else 10.dp),
        ) {
            val full: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope) -> GridItemSpan = { GridItemSpan(it.maxLineSpan) }
            item(span = full) { StatusCard(runtime, running, device, onInstallRuntime, onReturnToRunning) }
            if (programs.size >= Library.SEARCH_THRESHOLD || query.isNotEmpty()) {
                item(span = full) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it.take(80) },
                        placeholder = { Text(stringResource(R.string.wd_lib_search_hint)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = ""; focus.clearFocus() }) { Icon(Icons.Outlined.Close, stringResource(R.string.wd_lib_search_clear)) }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
            if (showChips) {
                item(span = full) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text(stringResource(R.string.wd_lib_cat_all)) }) }
                        if (anyFavorite) item {
                            FilterChip(
                                selected = filter == FILTER_FAVORITES,
                                onClick = { filter = if (filter == FILTER_FAVORITES) null else FILTER_FAVORITES },
                                label = { Text(stringResource(R.string.wd_lib_favorites)) },
                                leadingIcon = { Icon(Icons.Outlined.Star, null, Modifier.size(18.dp)) },
                            )
                        }
                        items(Library.Category.entries.filter { it in categories }) { c ->
                            FilterChip(
                                selected = filter == c.name,
                                onClick = { filter = if (filter == c.name) null else c.name },
                                label = { Text("${categoryLabel(c)} (${categories[c]})") },
                            )
                        }
                    }
                }
            }
            if (!searching) hint(programs, library)?.let { key ->
                item(span = full, key = "hint-$key") {
                    HintCard(stringResource(if (key == HINT_LONG_PRESS) R.string.wd_lib_hint_long_press else R.string.wd_lib_hint_widget)) { actions.onDismissHint(key) }
                }
            }
            if (recent.isNotEmpty()) {
                item(span = full) { Heading(stringResource(R.string.wd_recent)) }
                item(span = full) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recent, key = { it.id }) { p -> RecentTile(p, iconFile(p), now, callbacks) }
                    }
                }
            }
            if (favorites.isNotEmpty()) {
                item(span = full) { Heading(stringResource(R.string.wd_lib_favorites)) }
                items(favorites, key = { "fav-" + it.id }) { p ->
                    ProgramEntry(p, grid, iconFile(p), library.entry(p.id), p.id in missing, running?.programId == p.id, sizes[p.id], now, menuFor == p.id, callbacks) {
                        ProgramMenu(p, library.entry(p.id), p.id in missing, p.id in appEntries, actions, onRun, onDetails,
                            onDismiss = { menuFor = null }, onRename = { renameFor = p }, onNote = { noteFor = p }, onCategory = { categoryFor = p },
                            onDuplicate = { duplicateFor = p }, onDelete = { if (running?.programId == p.id) cannotDelete = true else deleteFor = p })
                    }
                }
            }
            item(span = full) {
                Heading(when {
                    searching -> stringResource(R.string.wd_lib_results, rest.size)
                    favorites.isNotEmpty() -> stringResource(R.string.wd_lib_other_programs, rest.size)
                    programs.isEmpty() -> stringResource(R.string.wd_all_programs)
                    else -> stringResource(R.string.wd_lib_all_count, programs.size)
                })
            }
            if (programs.isEmpty()) {
                item(span = full) { EmptyLibrary(onPickExe) }
            } else if (searching && rest.isEmpty()) {
                item(span = full) { NoResults { query = ""; filter = null; focus.clearFocus() } }
            }
            items(rest, key = { it.id }) { p ->
                ProgramEntry(p, grid, iconFile(p), library.entry(p.id), p.id in missing, running?.programId == p.id, sizes[p.id], now, menuFor == p.id, callbacks) {
                    ProgramMenu(p, library.entry(p.id), p.id in missing, p.id in appEntries, actions, onRun, onDetails,
                        onDismiss = { menuFor = null }, onRename = { renameFor = p }, onNote = { noteFor = p }, onCategory = { categoryFor = p },
                        onDuplicate = { duplicateFor = p }, onDelete = { if (running?.programId == p.id) cannotDelete = true else deleteFor = p })
                }
            }
        }
    }

    renameFor?.let { p -> RenameDialog(p, programs, onDismiss = { renameFor = null }) { actions.onRename(p, it) } }
    noteFor?.let { p -> NoteDialog(p, library.entry(p.id).note, onDismiss = { noteFor = null }) { actions.onNote(p, it) } }
    categoryFor?.let { p ->
        val e = library.entry(p.id)
        CategoryDialog(p, e.category, library.copy(entries = library.entries + (p.id to e.copy(category = null))).category(p), onDismiss = { categoryFor = null }) { actions.onCategory(p, it) }
    }
    duplicateFor?.let { p ->
        ConfirmDialog(
            title = stringResource(R.string.wd_lib_duplicate_title, p.name), body = stringResource(R.string.wd_lib_duplicate_body),
            confirm = stringResource(R.string.wd_lib_menu_duplicate), onDismiss = { duplicateFor = null },
        ) { actions.onDuplicate(p) }
    }
    deleteFor?.let { p ->
        val sharer = programs.firstOrNull { it.id != p.id && it.containerId == p.containerId }
        ConfirmDialog(
            title = stringResource(R.string.wd_lib_delete_title, p.name),
            body = if (sharer != null) stringResource(R.string.wd_lib_delete_shared, sharer.name) else stringResource(R.string.wd_lib_delete_body),
            confirm = stringResource(R.string.wd_lib_menu_delete), danger = true, onDismiss = { deleteFor = null },
        ) { actions.onDelete(p) }
    }
    if (cannotDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { cannotDelete = false },
            text = { Text(stringResource(R.string.wd_lib_delete_running)) },
            confirmButton = { TextButton(onClick = { cannotDelete = false }) { Text(stringResource(R.string.wd_ok)) } },
        )
    }
}

/** The hint to show now, one at a time, until dismissed. */
private fun hint(programs: List<Program>, library: LibraryPrefs.Snapshot): String? = when {
    programs.isEmpty() -> null
    HINT_LONG_PRESS !in library.dismissedHints -> HINT_LONG_PRESS
    HINT_WIDGET !in library.dismissedHints && programs.any { it.launchCount > 0 } -> HINT_WIDGET
    else -> null
}

private class CardCallbacks(val onRun: (Program) -> Unit, val onMenu: (Program) -> Unit, val onFavorite: (Program) -> Unit, val onMenuDismiss: () -> Unit)

@Composable
private fun MenuItem(icon: ImageVector, text: String, color: Color = Color.Unspecified, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, color = color) },
        leadingIcon = { Icon(icon, null, tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else color) },
        onClick = onClick,
    )
}

@Composable
private fun Heading(text: String) {
    SectionTitle(text, Modifier.semantics { heading() })
}

@Composable
private fun ProgramMenu(
    p: Program, entry: LibraryPrefs.Entry, missing: Boolean, inAppList: Boolean, actions: LibraryActions,
    onRun: (Program) -> Unit, onDetails: (Program) -> Unit, onDismiss: () -> Unit,
    onRename: () -> Unit, onNote: () -> Unit, onCategory: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit,
) {
    fun go(action: () -> Unit) { onDismiss(); action() }
    if (missing) MenuItem(Icons.Outlined.WarningAmber, stringResource(R.string.wd_lib_menu_fix), MaterialTheme.colorScheme.error) { go { actions.onFixMissing(p) } }
    else MenuItem(Icons.Outlined.PlayArrow, stringResource(R.string.wd_lib_menu_run)) { go { onRun(p) } }
    MenuItem(Icons.Outlined.Info, stringResource(R.string.wd_lib_menu_details)) { go { onDetails(p) } }
    MenuItem(if (entry.favorite) Icons.Outlined.Star else Icons.Outlined.StarOutline, stringResource(if (entry.favorite) R.string.wd_lib_favorite_remove else R.string.wd_lib_favorite_add)) { go { actions.onFavorite(p) } }
    MenuItem(Icons.Outlined.Edit, stringResource(R.string.wd_lib_menu_rename)) { go(onRename) }
    MenuItem(Icons.Outlined.StickyNote2, stringResource(R.string.wd_lib_menu_note)) { go(onNote) }
    MenuItem(Icons.Outlined.Category, stringResource(R.string.wd_lib_category)) { go(onCategory) }
    MenuItem(Icons.Outlined.ContentCopy, stringResource(R.string.wd_lib_menu_duplicate)) { go(onDuplicate) }
    MenuItem(Icons.Outlined.AddToHomeScreen, stringResource(R.string.wd_lib_menu_pin)) { go { actions.onPin(p) } }
    if (!inAppList) MenuItem(Icons.Outlined.Apps, stringResource(R.string.wd_lib_menu_app_list)) { go { actions.onAddToAppList(p) } }
    if (!missing) MenuItem(Icons.Outlined.Archive, stringResource(R.string.wd_lib_menu_export)) { go { actions.onExport(p) } }
    HorizontalDivider()
    MenuItem(Icons.Outlined.DeleteOutline, stringResource(R.string.wd_lib_menu_delete), MaterialTheme.colorScheme.error) { go(onDelete) }
}

@Composable
private fun ProgramEntry(
    p: Program, grid: Boolean, icon: java.io.File, entry: LibraryPrefs.Entry, missing: Boolean, isRunning: Boolean, size: Long?, now: Long,
    menuOpen: Boolean, callbacks: CardCallbacks, menu: @Composable () -> Unit,
) {
    Box {
        if (grid) ProgramTile(p, icon, entry, missing, isRunning, now, callbacks)
        else ProgramCard(p, icon, entry, missing, isRunning, size, now, callbacks)
        DropdownMenu(expanded = menuOpen, onDismissRequest = callbacks.onMenuDismiss) { menu() }
    }
}

@Composable
private fun StatusCard(runtime: RuntimeInstaller.State, running: EngineSession.Running?, device: DeviceInfo, onInstall: () -> Unit, onReturn: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.wd_engine_status), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(6.dp))
            when (runtime) {
                RuntimeInstaller.State.READY -> StatusLine(Icons.Outlined.CheckCircle, stringResource(R.string.wd_engine_ready), MaterialTheme.colorScheme.secondary)
                RuntimeInstaller.State.NOT_INSTALLED -> StatusLine(Icons.Outlined.WarningAmber, stringResource(R.string.wd_engine_not_installed), MaterialTheme.colorScheme.error)
                RuntimeInstaller.State.NEEDS_UPDATE -> StatusLine(Icons.Outlined.WarningAmber, stringResource(R.string.wd_engine_needs_update), MaterialTheme.colorScheme.error)
            }
            if (device.supportsEngine) StatusLine(Icons.Outlined.PhoneAndroid, stringResource(R.string.wd_device_supported))
            else StatusLine(Icons.Outlined.ErrorOutline, stringResource(R.string.wd_device_unsupported, device.primaryAbi), MaterialTheme.colorScheme.error)
            StatusLine(Icons.Outlined.Memory, stringResource(R.string.wd_ram, formatBytes(device.availRamBytes), formatBytes(device.totalRamBytes)))
            StatusLine(Icons.Outlined.ViewInAr, stringResource(if (device.hasVulkan) R.string.wd_vulkan_yes else R.string.wd_vulkan_no))
            if (device.tier == DeviceInfo.Tier.LOW) StatusLine(Icons.Outlined.WarningAmber, stringResource(R.string.wd_low_ram_hint))
            AnimatedVisibility(visible = running != null, enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.DesktopWindows, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.wd_engine_running, running?.name ?: ""), modifier = Modifier.weight(1f))
                    FilledTonalButton(onClick = onReturn) { Text(stringResource(R.string.wd_return_to_program)) }
                }
            }
            if (runtime != RuntimeInstaller.State.READY && device.supportsEngine) {
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = onInstall) { Text(stringResource(R.string.wd_install_engine)) }
            }
        }
    }
}

/** A small colored label on a card ("New", "File missing"...). */
@Composable
private fun Badge(text: String, container: Color, content: Color) {
    Surface(color = container, contentColor = content, shape = RoundedCornerShape(6.dp)) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Badges(p: Program, missing: Boolean, isRunning: Boolean, now: Long) {
    val scheme = MaterialTheme.colorScheme
    val any = missing || isRunning || p.setupPending || Library.isNew(p, now)
    if (!any) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
        if (missing) Badge(stringResource(R.string.wd_lib_missing_file), scheme.errorContainer, scheme.onErrorContainer)
        if (isRunning) Badge(stringResource(R.string.wd_lib_running), scheme.primary, scheme.onPrimary)
        if (p.setupPending && !missing) Badge(stringResource(R.string.wd_lib_setup_pending), scheme.tertiaryContainer, scheme.onTertiaryContainer)
        if (Library.isNew(p, now)) Badge(stringResource(R.string.wd_lib_new), scheme.secondaryContainer, scheme.onSecondaryContainer)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProgramCard(p: Program, icon: java.io.File, entry: LibraryPrefs.Entry, missing: Boolean, isRunning: Boolean, size: Long?, now: Long, cb: CardCallbacks) {
    val runLabel = stringResource(R.string.wd_lib_run_named, p.name)
    val menuLabel = stringResource(R.string.wd_lib_actions_for, p.name)
    Card(
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClickLabel = runLabel, onLongClickLabel = menuLabel,
            onClick = { cb.onRun(p) }, onLongClick = { cb.onMenu(p) },
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ProgramIcon(icon, 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val details = listOfNotNull(
                    p.publisher?.takeIf { it.isNotBlank() },
                    agoText(Library.ago(p.lastLaunchedAt, now)),
                    size?.takeIf { it > 0 }?.let { formatBytes(it) },
                ).joinToString("  ·  ")
                Text(details, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (entry.note.isNotEmpty()) {
                    Text(entry.note, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Badges(p, missing, isRunning, now)
            }
            IconButton(onClick = { cb.onFavorite(p) }) {
                Icon(
                    if (entry.favorite) Icons.Outlined.Star else Icons.Outlined.StarOutline,
                    stringResource(if (entry.favorite) R.string.wd_lib_favorite_remove else R.string.wd_lib_favorite_add),
                    tint = if (entry.favorite) Color(0xFFE8A200) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (missing) IconButton(onClick = { cb.onRun(p) }) { Icon(Icons.Outlined.WarningAmber, stringResource(R.string.wd_lib_menu_fix), tint = MaterialTheme.colorScheme.error) }
            else IconButton(onClick = { cb.onRun(p) }) { Icon(Icons.Outlined.PlayArrow, runLabel, tint = MaterialTheme.colorScheme.primary) }
            IconButton(onClick = { cb.onMenu(p) }) { Icon(Icons.Outlined.MoreVert, menuLabel) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProgramTile(p: Program, icon: java.io.File, entry: LibraryPrefs.Entry, missing: Boolean, isRunning: Boolean, now: Long, cb: CardCallbacks) {
    val runLabel = stringResource(R.string.wd_lib_run_named, p.name)
    Card(
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClickLabel = runLabel, onLongClickLabel = stringResource(R.string.wd_lib_actions_for, p.name),
            onClick = { cb.onRun(p) }, onLongClick = { cb.onMenu(p) },
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Column(Modifier.fillMaxWidth().padding(8.dp).heightIn(min = 112.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box {
                ProgramIcon(icon, 56.dp)
                if (entry.favorite) Icon(Icons.Outlined.Star, stringResource(R.string.wd_lib_favorites), tint = Color(0xFFE8A200), modifier = Modifier.size(18.dp).align(Alignment.TopEnd))
                if (missing) Icon(Icons.Outlined.WarningAmber, stringResource(R.string.wd_lib_missing_file), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp).align(Alignment.BottomEnd))
                else if (isRunning) Icon(Icons.Outlined.PlayArrow, stringResource(R.string.wd_lib_running), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp).align(Alignment.BottomEnd))
            }
            Spacer(Modifier.height(6.dp))
            Text(p.name, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (Library.isNew(p, now)) Badge(stringResource(R.string.wd_lib_new), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentTile(p: Program, icon: java.io.File, now: Long, cb: CardCallbacks) {
    val ago = agoText(Library.ago(p.lastLaunchedAt, now))
    Column(
        Modifier.width(88.dp)
            .combinedClickable(onClickLabel = stringResource(R.string.wd_lib_run_named, p.name), onClick = { cb.onRun(p) }, onLongClick = { cb.onMenu(p) })
            .semantics { contentDescription = "${p.name}, $ago" }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProgramIcon(icon, 56.dp)
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(ago, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun HintCard(text: String, onDismiss: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 4.dp, end = 8.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.Lightbulb, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.wd_lib_hint_dismiss)) }
            }
        }
    }
}

@Composable
private fun NoResults(onClear: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.Search, null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.wd_lib_no_results), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        TextButton(onClick = onClear) { Text(stringResource(R.string.wd_lib_clear_filters)) }
    }
}

@Composable
private fun EmptyLibrary(onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.DesktopWindows, null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.wd_no_programs_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.wd_no_programs_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp))
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = onAdd) { Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_add_program)) }
        Spacer(Modifier.height(20.dp))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.wd_lib_tips_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(6.dp))
                Tip(Icons.Outlined.CreateNewFolder, stringResource(R.string.wd_lib_tip_portable))
                Tip(Icons.Outlined.InsertDriveFile, stringResource(R.string.wd_lib_tip_installer))
                Tip(Icons.Outlined.FolderZip, stringResource(R.string.wd_lib_tip_archive))
                Tip(Icons.Outlined.Unarchive, stringResource(R.string.wd_lib_tip_package))
            }
        }
    }
}

@Composable
private fun Tip(icon: ImageVector, text: String) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
