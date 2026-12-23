package com.windroid.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.windroid.engine.RuntimeInstaller
import com.windroid.launcher.AppShortcutInstaller
import com.windroid.programs.Program
import com.windroid.ui.explorer.ExplorerAction
import com.windroid.ui.explorer.FileExplorerScreen
import com.winlator.R
import com.winlator.core.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Windroid's main screen (launcher activity): library, add flow, explorer, details, settings. */
class MainActivity : ComponentActivity() {
    private val state: AppState by viewModels()
    /** A file opened from another app ("Open with Windroid" / share). */
    private val incoming = MutableStateFlow<Uri?>(null)
    /** A program whose last run had problems: its details page (with the problems) is opened. */
    private val showProblems = MutableStateFlow<String?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(Languages.ensureDefault(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            val theme by state.theme.collectAsState()
            WindroidTheme(theme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { AppLockGate { WindroidApp(state, incoming, showProblems) } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        if (uri != null) incoming.value = uri
        intent?.getStringExtra(com.windroid.engine.RunReport.EXTRA_SHOW_PROBLEMS)?.let { showProblems.value = it }
    }
}

private object Routes {
    const val HOME = "home"
    const val SETUP = "setup"
    const val ADD = "add"
    const val DETAILS = "details/{id}"
    const val EXPLORER = "explorer"
    const val SETTINGS = "settings"
    const val STORAGE = "storage"
    // settings: help center and about screen
    const val HELP = "help?topic={topic}"
    const val ABOUT = "about"
    fun help(topic: String? = null) = if (topic == null) "help" else "help?topic=$topic"
    fun details(id: String) = "details/$id"
}

@Composable
private fun WindroidApp(state: AppState, incoming: MutableStateFlow<Uri?>, showProblems: MutableStateFlow<String?>) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val programs by state.list.collectAsState()
    val runtime by state.runtime.collectAsState()
    val running by state.running.collectAsState()
    val appEntries by state.appEntries.collectAsState()
    val theme by state.theme.collectAsState()
    var pending by remember { mutableStateOf<PendingAdd?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var askInstallPermission by remember { mutableStateOf(false) }
    var explorerStart by remember { mutableStateOf<File?>(null) }
    var grantedTrees by remember { mutableStateOf(persistedTrees(context)) }
    val library by state.library.collectAsState()
    val missing by state.missing.collectAsState()
    val storage by state.storage.collectAsState()
    val deleting by state.deleting.collectAsState()
    val homeSnackbar = remember { androidx.compose.material3.SnackbarHostState() }
    /** A long task with a visible progress text (extracting, exporting, importing). */
    var progressText by remember { mutableStateOf<String?>(null) }
    var exportFor by remember { mutableStateOf<Program?>(null) }
    var fixFor by remember { mutableStateOf<Pair<Program, List<com.windroid.programs.InstalledPrograms.Candidate>>?>(null) }
    fun snack(text: String) { scope.launch { homeSnackbar.showSnackbar(text, withDismissAction = true) } }
    // settings: a locked program waiting for the PIN / a program whose time today is used up
    var pinToRun by remember { mutableStateOf<Pair<Program, String?>?>(null) }
    var timeUp by remember { mutableStateOf<Pair<Program, Int>?>(null) }

    // Refresh whenever the screen comes back (a program may have exited, an APK been installed).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { state.refresh(); grantedTrees = persistedTrees(context) } }

    fun startAdd(p: PendingAdd) { pending = p; nav.navigate(Routes.ADD) { launchSingleTop = true } }
    fun startAddBlocking(make: () -> PendingAdd) {
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching(make) }
            busy = false
            result.onSuccess(::startAdd).onFailure { message = context.getString(R.string.wd_operation_failed) }
        }
    }
    fun startArchive(uri: Uri) {
        progressText = context.getString(R.string.wd_lib_extracting, 0)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { PendingAdd.archive(context, uri) { p -> progressText = context.getString(R.string.wd_lib_extracting, p) } }
            }
            progressText = null
            result.onSuccess(::startAdd).onFailure { message = archiveError(context, it) }
        }
    }
    fun importPackage(uri: Uri) {
        progressText = context.getString(R.string.wd_lib_importing, 0)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { state.programs.importPackage(uri) { p -> progressText = context.getString(R.string.wd_lib_importing, p) } }
            }
            progressText = null
            state.refresh()
            result.onSuccess { p ->
                snack(context.getString(R.string.wd_lib_import_done, p.name))
                nav.navigate(Routes.details(p.id)) { popUpTo(Routes.HOME) }
            }.onFailure { message = context.getString(R.string.wd_lib_import_failed, packageError(context, it)) }
        }
    }
    /** Opens a picked or shared file the right way: archive, Windroid package or program. */
    fun openIncoming(uri: Uri) {
        busy = true
        scope.launch {
            val kind = withContext(Dispatchers.IO) { IncomingKind.detect(context, state.programs, uri) }
            busy = false
            when (kind) {
                IncomingKind.PACKAGE -> importPackage(uri)
                IncomingKind.ARCHIVE -> startArchive(uri)
                IncomingKind.RAR -> message = context.getString(R.string.wd_lib_archive_rar)
                IncomingKind.PROGRAM -> startAdd(PendingAdd.file(uri))
            }
        }
    }

    val incomingUri by incoming.collectAsState()
    val problemsFor by showProblems.collectAsState()
    LaunchedEffect(problemsFor, programs) {
        val id = problemsFor ?: return@LaunchedEffect
        if (programs.any { it.id == id }) {
            showProblems.value = null
            nav.navigate(Routes.details(id)) { launchSingleTop = true }
        }
    }
    LaunchedEffect(incomingUri, runtime) {
        val uri = incomingUri ?: return@LaunchedEffect
        if (runtime != RuntimeInstaller.State.READY) return@LaunchedEffect
        incoming.value = null
        openIncoming(uri)
    }

    val pickExe = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) startAdd(PendingAdd.file(uri)) }
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) openIncoming(uri) }
    val pickPackage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importPackage(uri) }
    val exportDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val p = exportFor
        exportFor = null
        if (uri != null && p != null) {
            progressText = context.getString(R.string.wd_lib_exporting, p.name, 0)
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { state.programs.exportPackage(p, uri) { pct -> progressText = context.getString(R.string.wd_lib_exporting, p.name, pct) } }
                }
                progressText = null
                result.onSuccess { message = context.getString(R.string.wd_lib_export_done, it) + "\n\n" + context.getString(R.string.wd_lib_export_note) }
                    .onFailure {
                        withContext(Dispatchers.IO) { runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) } }
                        message = context.getString(R.string.wd_lib_export_failed, packageError(context, it))
                    }
            }
        }
    }
    val backupDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val all = state.programs.repository.all()
                    val json = com.windroid.programs.ProgramPackage.backup(all, state.programs.library.load())
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toString(2).toByteArray()) }
                    all.size
                }
            }
            message = result.fold({ context.getString(R.string.wd_lib_backup_done, it) }, { context.getString(R.string.wd_lib_backup_failed) })
        }
    }
    val restoreDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    com.windroid.programs.ProgramPackage.restore(org.json.JSONObject(text), state.programs.repository.all(), state.programs.library.load())
                }
            }
            result.onSuccess { r ->
                state.applyLibrary(r.restored, r.library)
                message = context.getString(R.string.wd_lib_restore_done, r.restored.size) +
                    (if (r.notFound > 0) "\n\n" + context.getString(R.string.wd_lib_restore_missing, r.notFound) else "")
            }.onFailure { message = context.getString(R.string.wd_lib_restore_failed) }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            startAddBlocking { PendingAdd.tree(state.programs, uri) }
        }
    }
    val grantFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            grantedTrees = persistedTrees(context)
        }
    }

    fun run(p: Program, presetId: String? = null) {
        scope.launch {
            val (result, intent) = withContext(Dispatchers.IO) { ProgramLauncher.prepare(context, state.programs, state.programs.repository.get(p.id), presetId) }
            when (result) {
                ProgramLauncher.Result.Started -> intent?.let { context.startActivity(it) }
                is ProgramLauncher.Result.OtherRunning -> message = context.getString(R.string.wd_another_running_body, result.name)
                ProgramLauncher.Result.EngineNotReady -> nav.navigate(Routes.SETUP)
                ProgramLauncher.Result.Missing -> message = context.getString(R.string.wd_program_missing)
                ProgramLauncher.Result.DeviceUnsupported -> message = context.getString(R.string.wd_device_unsupported, state.device.primaryAbi)
                ProgramLauncher.Result.NeedsPin -> pinToRun = p to presetId
                is ProgramLauncher.Result.TimeUp -> timeUp = p to result.limitMinutes
            }
        }
    }

    fun addToAppList(p: Program, icon: android.graphics.Bitmap? = null) {
        if (!AppShortcutInstaller.canRequestInstall(context)) { askInstallPermission = true; return }
        scope.launch {
            val bmp = icon ?: withContext(Dispatchers.IO) { android.graphics.BitmapFactory.decodeFile(state.programs.repository.iconFile(p.id).path) }
            val result = AppShortcutInstaller.install(context, p.id, p.name, bmp)
            if (result.success) Toast.makeText(context, R.string.wd_app_entry_installed, Toast.LENGTH_SHORT).show()
            else message = context.getString(R.string.wd_app_entry_failed, result.message ?: "")
            state.refresh()
        }
    }

    val start = if (runtime == RuntimeInstaller.State.NOT_INSTALLED) Routes.SETUP else Routes.HOME
    NavHost(nav, startDestination = start, enterTransition = { fadeIn() }, exitTransition = { fadeOut() }) {
        composable(Routes.SETUP) {
            SetupScreen(state.device, onHelp = { nav.navigate(Routes.help(HelpTopics.ENGINE)) }) {
                state.refresh()
                nav.navigate(Routes.HOME) { popUpTo(0) }
            }
        }
        composable(Routes.HOME) {
            HomeScreen(
                programs = programs, runtime = runtime, running = running, device = state.device,
                iconFile = { state.programs.repository.iconFile(it.id) },
                // An installer that already ran: open its page to choose the installed program.
                onRun = { if (it.setupPending && it.launchCount > 0) nav.navigate(Routes.details(it.id)) else run(it) },
                onDetails = { nav.navigate(Routes.details(it.id)) },
                onPickExe = { pickExe.launch(arrayOf("*/*")) },
                onPickFolder = { pickFolder.launch(null) },
                onPickZip = { pickZip.launch(arrayOf("*/*")) },
                onExplorer = { explorerStart = null; nav.navigate(Routes.EXPLORER) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onInstallRuntime = { nav.navigate(Routes.SETUP) },
                onReturnToRunning = { context.startActivity(ProgramLauncher.returnToRunningIntent(context)) },
                library = library, missing = missing, sizes = storage.mapValues { it.value.total },
                appEntries = appEntries, deleting = deleting, snackbar = homeSnackbar,
                actions = LibraryActions(
                    onSort = state::setSort,
                    onView = state::setView,
                    onFavorite = state::toggleFavorite,
                    onRename = state::rename,
                    onNote = state::setNote,
                    onCategory = state::setCategory,
                    onDuplicate = { p ->
                        state.duplicate(p) { copy ->
                            snack(if (copy != null) context.getString(R.string.wd_lib_duplicate_done, copy.name) else context.getString(R.string.wd_lib_duplicate_failed))
                        }
                    },
                    onDelete = state::requestDelete,
                    onUndoDelete = state::undoDelete,
                    onCommitDelete = state::commitDelete,
                    onPin = { p ->
                        if (ProgramLauncher.pinShortcut(context, state.programs, p)) snack(context.getString(R.string.wd_lib_pinned))
                        else message = context.getString(R.string.pin_shortcut_not_supported)
                    },
                    onAddToAppList = { addToAppList(it) },
                    onExport = { p ->
                        exportFor = p
                        exportDoc.launch(p.name.replace(Regex("[\\\\/:*?\"<>|]"), "_") + "." + com.windroid.programs.ProgramPackage.EXTENSION)
                    },
                    onFixMissing = { p ->
                        scope.launch {
                            val candidates = withContext(Dispatchers.IO) { runCatching { state.programs.installedCandidates(p) }.getOrDefault(emptyList()) }
                            fixFor = p to candidates
                        }
                    },
                    onImportPackage = { pickPackage.launch(arrayOf("*/*")) },
                    onBackup = { backupDoc.launch("windroid-library.json") },
                    onRestore = { restoreDoc.launch(arrayOf("application/json", "text/*", "*/*")) },
                    onStorage = { nav.navigate(Routes.STORAGE) { launchSingleTop = true } },
                    onRefresh = {
                        state.refresh()
                        scope.launch {
                            val count = withContext(Dispatchers.IO) { state.programs.repository.all().count { !File(it.unixPath).isFile } }
                            snack(if (count == 0) context.getString(R.string.wd_lib_refresh_ok) else context.getString(R.string.wd_lib_refresh_missing, count))
                        }
                    },
                    onDismissHint = state::dismissHint,
                ),
            )
        }
        composable(Routes.ADD) {
            val p = pending
            if (p == null) { LaunchedEffect(Unit) { nav.popBackStack() }; return@composable }
            AddProgramScreen(
                pending = p, manager = state.programs,
                onChoose = { pending = p.choose(it) },
                onBack = { pending = null; nav.popBackStack() },
                onAdded = { program, addEntry, icon ->
                    pending = null
                    state.refresh()
                    nav.navigate(Routes.details(program.id)) { popUpTo(Routes.HOME) }
                    if (addEntry) addToAppList(program, icon)
                },
            )
        }
        composable(Routes.DETAILS) { entry ->
            val id = entry.arguments?.getString("id") ?: return@composable
            val program = programs.firstOrNull { it.id == id }
            if (program == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@composable }
            ProgramDetailsScreen(
                program = program, manager = state.programs, inAppList = id in appEntries,
                onBack = { nav.popBackStack() },
                onRun = { run(program) },
                onRunPreset = { presetId -> run(program, presetId) },
                onHelp = { topic -> nav.navigate(Routes.help(topic)) },
                onSave = { updated -> scope.launch { withContext(Dispatchers.IO) { state.programs.repository.put(updated) }; state.refresh() } },
                onAddToAppList = { addToAppList(program) },
                onRemoveFromAppList = { AppShortcutInstaller.uninstall(context, program.id) },
                onPinShortcut = {
                    if (!ProgramLauncher.pinShortcut(context, state.programs, program)) message = context.getString(R.string.pin_shortcut_not_supported)
                },
                onOpenFiles = { explorerStart = File(program.unixPath).parentFile; nav.navigate(Routes.EXPLORER) },
                onSetupCompleted = { updated ->
                    state.refresh()
                    message = context.getString(R.string.wd_installer_done, updated.name)
                    // A launcher entry made for the installer now opens the installed program; refresh its name and icon.
                    if (id in appEntries) addToAppList(updated)
                },
                onDelete = {
                    // Deleted after the "undo" snackbar on the home screen (AppState.requestDelete).
                    state.requestDelete(program)
                    nav.popBackStack(Routes.HOME, false)
                },
            )
        }
        composable(Routes.EXPLORER) {
            FileExplorerScreen(
                programs = programs,
                environmentDrive = { p -> state.programs.container(p)?.rootDir?.let { File(it, ".wine/drive_c") } },
                grantedTrees = grantedTrees,
                startAt = explorerStart,
                onGrantFolder = { grantFolder.launch(null) },
                onRevoke = { uri ->
                    runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                    grantedTrees = persistedTrees(context)
                },
                onAction = { action ->
                    when (action) {
                        is ExplorerAction.AddLocalFile -> startAdd(PendingAdd.localFile(action.file))
                        is ExplorerAction.AddLocalFolder -> startAdd(PendingAdd.localFolder(action.dir).choose(action.exe))
                        is ExplorerAction.AddDocFile -> startAdd(PendingAdd.file(action.uri))
                        is ExplorerAction.AddDocFolder -> startAdd(
                            PendingAdd(emptyList(), { com.windroid.programs.ProgramManager.Source.Folder(action.treeUri, it, action.folderDocumentId) }).choose(action.exe),
                        )
                        is ExplorerAction.AddZip -> startAddBlocking { PendingAdd.zip(context, action.uri) }
                    }
                },
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.STORAGE) {
            StorageScreen(
                programs = programs, storage = storage, running = running,
                iconFile = { state.programs.repository.iconFile(it.id) },
                appCacheSize = { withContext(Dispatchers.IO) { state.appCacheItems().sumOf { com.windroid.programs.StorageCleaner.sizeOf(it) } } },
                onMeasure = { done -> state.computeStorage(done) },
                onClean = { ids, appCache -> state.clean(ids, appCache) },
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                theme = theme, hebrew = Languages.isHebrew(context), device = state.device,
                onTheme = state::setTheme,
                onLanguage = { hebrew -> Languages.set(context, hebrew); activity.recreate() },
                onReinstallRuntime = {
                    scope.launch {
                        withContext(Dispatchers.IO) { File(com.winlator.xenvironment.RootFS.find(context).rootDir, ".windroid-overlay").delete() }
                        com.winlator.xenvironment.RootFS.find(context).createRFSVersionFile(0)
                        nav.navigate(Routes.SETUP)
                    }
                },
                onAdvanced = { context.startActivity(Intent(context, com.winlator.MainActivity::class.java)) },
                onBack = { nav.popBackStack() },
                onHelp = { nav.navigate(Routes.help()) },
                onAbout = { nav.navigate(Routes.ABOUT) },
            )
        }
        composable(Routes.HELP, arguments = listOf(androidx.navigation.navArgument("topic") { nullable = true; defaultValue = null })) { entry ->
            HelpScreen(entry.arguments?.getString("topic"), onBack = { nav.popBackStack() })
        }
        composable(Routes.ABOUT) { AboutScreen(state.device, onBack = { nav.popBackStack() }) }
    }

    if (busy) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    progressText?.let { text ->
        AlertDialog(
            onDismissRequest = {},
            properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            text = {
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp))
                    Text(text)
                }
            },
            confirmButton = {},
        )
    }
    fixFor?.let { (p, candidates) ->
        if (candidates.isEmpty()) {
            AlertDialog(
                onDismissRequest = { fixFor = null },
                title = { Text(stringResource(R.string.wd_lib_fix_title, p.name)) },
                text = { Text(stringResource(R.string.wd_lib_fix_none)) },
                confirmButton = { TextButton(onClick = { fixFor = null; state.requestDelete(p) }) { Text(stringResource(R.string.wd_lib_menu_delete), color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(onClick = { fixFor = null }) { Text(stringResource(R.string.wd_lib_close)) } },
            )
        } else {
            ChoiceDialog(
                title = stringResource(R.string.wd_lib_fix_title, p.name), body = stringResource(R.string.wd_lib_fix_body),
                items = candidates, label = { it.label }, detail = { it.windowsPath },
                onDismiss = { fixFor = null },
                onChoose = { c ->
                    scope.launch {
                        val updated = withContext(Dispatchers.IO) { runCatching { state.programs.completeSetup(p, c) }.getOrNull() }
                        state.refresh()
                        if (updated != null) snack(context.getString(R.string.wd_lib_fix_done, c.windowsPath))
                        else message = context.getString(R.string.wd_operation_failed)
                    }
                },
                extra = { TextButton(onClick = { fixFor = null; state.requestDelete(p) }) { Text(stringResource(R.string.wd_lib_menu_delete), color = MaterialTheme.colorScheme.error) } },
            )
        }
    }
    LaunchGateDialogs(pinToRun, timeUp, onDismiss = { pinToRun = null; timeUp = null }) { p, preset -> pinToRun = null; timeUp = null; run(p, preset) }
    message?.let { text ->
        AlertDialog(
            onDismissRequest = { message = null },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { message = null }) { Text(stringResource(R.string.wd_ok)) } },
        )
    }
    if (askInstallPermission) {
        AlertDialog(
            onDismissRequest = { askInstallPermission = false },
            title = { Text(stringResource(R.string.wd_allow_install_title)) },
            text = { Text(stringResource(R.string.wd_allow_install_body)) },
            confirmButton = {
                TextButton(onClick = { askInstallPermission = false; context.startActivity(AppShortcutInstaller.installPermissionIntent(context)) }) {
                    Text(stringResource(R.string.wd_open_settings))
                }
            },
            dismissButton = { TextButton(onClick = { askInstallPermission = false }) { Text(stringResource(R.string.wd_cancel)) } },
        )
    }
}

private fun persistedTrees(context: Context): List<Uri> =
    context.contentResolver.persistedUriPermissions.filter { it.isWritePermission && android.provider.DocumentsContract.isTreeUri(it.uri) }.map { it.uri }

/** Text for an archive that could not be extracted. */
internal fun archiveError(context: Context, e: Throwable): String {
    val reason = (e as? com.windroid.programs.ArchiveImport.ArchiveException)?.reason
    return when (reason) {
        com.windroid.programs.ArchiveImport.Reason.RAR -> context.getString(R.string.wd_lib_archive_rar)
        com.windroid.programs.ArchiveImport.Reason.UNSUPPORTED -> context.getString(R.string.wd_lib_archive_unsupported)
        com.windroid.programs.ArchiveImport.Reason.ENCRYPTED -> context.getString(R.string.wd_lib_archive_encrypted)
        com.windroid.programs.ArchiveImport.Reason.NO_SPACE -> context.getString(R.string.wd_lib_archive_no_space)
        com.windroid.programs.ArchiveImport.Reason.EMPTY -> context.getString(R.string.wd_lib_archive_empty)
        else -> context.getString(R.string.wd_lib_archive_corrupt)
    }.let { context.getString(R.string.wd_lib_archive_failed, it) }
}

/** Text for a package that could not be exported or imported. */
internal fun packageError(context: Context, e: Throwable): String {
    val reason = (e as? com.windroid.programs.ProgramPackage.PackageException)?.reason
    return context.getString(when (reason) {
        com.windroid.programs.ProgramPackage.PackageException.Reason.NOT_A_PACKAGE -> R.string.wd_lib_pkg_not_package
        com.windroid.programs.ProgramPackage.PackageException.Reason.NEWER_FORMAT -> R.string.wd_lib_pkg_newer
        com.windroid.programs.ProgramPackage.PackageException.Reason.NO_FOLDER -> R.string.wd_lib_pkg_no_folder
        com.windroid.programs.ProgramPackage.PackageException.Reason.NO_SPACE -> R.string.wd_lib_pkg_no_space
        else -> R.string.wd_lib_pkg_failed
    })
}

/** What a file opened from another app (or picked as an archive) is. */
internal enum class IncomingKind {
    PROGRAM, ARCHIVE, PACKAGE, RAR;

    companion object {
        /** Blocking: looks at the file's first bytes, then its name. */
        fun detect(context: Context, manager: com.windroid.programs.ProgramManager, uri: Uri): IncomingKind {
            val name = manager.documentName(uri) ?: uri.lastPathSegment ?: ""
            val header = runCatching { context.contentResolver.openInputStream(uri)?.use { com.windroid.programs.ArchiveImport.readHeader(it) } }.getOrNull() ?: ByteArray(0)
            if (com.windroid.programs.ArchiveImport.isPackageHeader(header)) return PACKAGE
            // A program file is never treated as an archive, even if its name says so.
            if (header.size >= 2 && header[0] == 'M'.code.toByte() && header[1] == 'Z'.code.toByte()) return PROGRAM
            return when (com.windroid.programs.ArchiveImport.detect(header, name)) {
                com.windroid.programs.ArchiveImport.Format.RAR -> RAR
                com.windroid.programs.ArchiveImport.Format.UNKNOWN -> PROGRAM
                com.windroid.programs.ArchiveImport.Format.ZIP -> if (name.endsWith(".windroid", true)) PACKAGE else ARCHIVE
                else -> ARCHIVE
            }
        }
    }
}
