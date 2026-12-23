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
        val name = uri.lastPathSegment?.lowercase() ?: ""
        if (name.endsWith(".zip")) startAddBlocking { PendingAdd.zip(context, uri) } else startAdd(PendingAdd.file(uri))
    }

    val pickExe = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) startAdd(PendingAdd.file(uri)) }
    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) startAddBlocking { PendingAdd.zip(context, uri) } }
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
                onPickZip = { pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                onExplorer = { explorerStart = null; nav.navigate(Routes.EXPLORER) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onInstallRuntime = { nav.navigate(Routes.SETUP) },
                onReturnToRunning = { context.startActivity(ProgramLauncher.returnToRunningIntent(context)) },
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
                    if (id in appEntries) AppShortcutInstaller.uninstall(context, id)
                    scope.launch {
                        withContext(Dispatchers.IO) { state.programs.remove(program) }
                        state.refresh()
                        nav.popBackStack(Routes.HOME, false)
                    }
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
