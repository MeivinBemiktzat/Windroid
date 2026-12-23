package com.windroid.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.windroid.programs.Program
import com.windroid.programs.ProgramManager
import com.winlator.R
import com.winlator.core.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Open with Windroid": opens a document from any Android app in a Windows program. Programs that
 * registered the file's type come first. The file is copied into the program's environment
 * (Documents\Windroid) and the program starts with it.
 */
class OpenWithActivity : ComponentActivity() {
    private val choices = mutableStateOf<Pair<List<Program>, List<Program>>?>(null)
    private val message = mutableStateOf<String?>(null)
    /** settings: a locked program asks for the PIN before it opens the file. */
    private val pinFor = mutableStateOf<Program?>(null)
    private var fileName = ""

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(Languages.ensureDefault(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        if (uri == null) { finish(); return }
        fileName = queryName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: ""
        val manager = ProgramManager(applicationContext)
        lifecycleScope.launch {
            val programs = withContext(Dispatchers.IO) { manager.repository.all().filter { !it.setupPending } }
            if (programs.isEmpty()) { message.value = getString(R.string.wd_open_with_none); return@launch }
            val ext = fileName.substringAfterLast('.', "").lowercase()
            val (matching, others) = programs.partition { ext.isNotEmpty() && ext in it.fileTypes.map(String::lowercase) }
            choices.value = matching to others
        }
        setContent {
            WindroidTheme(AppState.loadTheme(this)) {
                pinFor.value?.let { p ->
                    PinPromptDialog(stringResource(R.string.wd_set_program_locked), onDismiss = { finish() }) {
                        pinFor.value = null
                        com.windroid.core.AppLock.markProgramUnlocked(p.id)
                        open(manager, p, uri)
                    }
                }
                message.value?.let { text ->
                    AlertDialog(
                        onDismissRequest = { finish() },
                        title = { Text(stringResource(R.string.wd_app_name)) },
                        text = { Text(text) },
                        confirmButton = { TextButton(onClick = { finish() }) { Text(stringResource(R.string.wd_ok)) } },
                    )
                }
                choices.value?.let { (matching, others) ->
                    AlertDialog(
                        onDismissRequest = { finish() },
                        title = { Text(stringResource(R.string.wd_open_with_title, fileName)) },
                        text = {
                            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                                items(matching) { p -> ProgramRow(p, recommended = true) { open(manager, p, uri) } }
                                if (matching.isNotEmpty() && others.isNotEmpty()) item { HorizontalDivider(Modifier.padding(vertical = 4.dp)) }
                                items(others) { p -> ProgramRow(p, recommended = false) { open(manager, p, uri) } }
                            }
                        },
                        confirmButton = {},
                        dismissButton = { TextButton(onClick = { finish() }) { Text(stringResource(R.string.wd_cancel)) } },
                    )
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun ProgramRow(p: Program, recommended: Boolean, onClick: () -> Unit) {
        Column {
            ListItem(
                headlineContent = { Text(p.name) },
                supportingContent = if (recommended) { { Text(stringResource(R.string.wd_open_with_recommended), color = MaterialTheme.colorScheme.primary) } } else null,
                modifier = Modifier.clickable(onClick = onClick),
            )
        }
    }

    private fun open(manager: ProgramManager, program: Program, uri: Uri) {
        choices.value = null
        lifecycleScope.launch {
            val (result, launch) = withContext(Dispatchers.IO) {
                val copy = manager.importFile(program, uri) ?: return@withContext ProgramLauncher.Result.Missing to null
                ProgramLauncher.prepare(applicationContext, manager, manager.repository.get(program.id), openFile = copy)
            }
            when (result) {
                is ProgramLauncher.Result.Started -> { launch?.let { startActivity(it) }; finish() }
                is ProgramLauncher.Result.OtherRunning -> message.value = getString(R.string.wd_another_running_body, result.name)
                ProgramLauncher.Result.EngineNotReady -> message.value = getString(R.string.wd_engine_not_ready_run)
                ProgramLauncher.Result.Missing -> message.value = getString(R.string.wd_operation_failed)
                ProgramLauncher.Result.DeviceUnsupported -> message.value = getString(R.string.wd_device_unsupported, android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "?")
                ProgramLauncher.Result.NeedsPin -> pinFor.value = program
                is ProgramLauncher.Result.TimeUp -> message.value = getString(R.string.wd_set_time_up_body, com.windroid.core.TimeLimits.formatMinutes(result.limitMinutes))
            }
        }
    }

    private fun queryName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()
}
