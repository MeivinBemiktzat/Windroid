package com.windroid.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import com.windroid.launcher.AppShortcutInstaller
import com.windroid.programs.ProgramManager
import com.winlator.R
import com.winlator.core.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Invisible entry point that runs one program: used by the program's own launcher APK (app-list
 * entry), by pinned home-screen shortcuts and by the library. Shows a dialog only if the program
 * cannot start (engine not installed, another program running, program removed).
 */
class RunProgramActivity : ComponentActivity() {
    private val message = mutableStateOf<String?>(null)
    /** settings: the program is locked; the PIN dialog is shown. */
    private val askPin = mutableStateOf(false)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(Languages.ensureDefault(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WindroidTheme(AppState.loadTheme(this)) {
                if (askPin.value) PinPromptDialog(stringResource(R.string.wd_set_program_locked), onDismiss = { finish() }) {
                    askPin.value = false
                    programId()?.let { com.windroid.core.AppLock.markProgramUnlocked(it) }
                    start()
                }
                message.value?.let { text ->
                    AlertDialog(
                        onDismissRequest = { finish() },
                        title = { Text(stringResource(R.string.wd_app_name)) },
                        text = { Text(text) },
                        confirmButton = { TextButton(onClick = { finish() }) { Text(stringResource(R.string.wd_ok)) } },
                    )
                }
            }
        }
        start()
    }

    private fun programId(): String? = intent.getStringExtra(ProgramManager.EXTRA_PROGRAM_ID)
        ?: intent.getStringExtra(EXTRA_STUB_PACKAGE)?.let { AppShortcutInstaller.programIdFromStubPackage(it) }

    private fun start() {
        val id = programId()
        val manager = ProgramManager(applicationContext)
        lifecycleScope.launch {
            val (result, launch) = withContext(Dispatchers.IO) {
                ProgramLauncher.prepare(applicationContext, manager, id?.let { manager.repository.get(it) }, intent.getStringExtra(ProgramManager.EXTRA_PRESET_ID))
            }
            when (result) {
                is ProgramLauncher.Result.Started -> {
                    launch?.let { startActivity(it) }
                    // "Recent" shortcuts and the home-screen widget follow the launch.
                    Thread { runCatching { com.windroid.launcher.LibraryShortcuts.update(applicationContext) } }.start()
                    finish()
                }
                is ProgramLauncher.Result.OtherRunning -> message.value = getString(R.string.wd_another_running_body, result.name)
                ProgramLauncher.Result.EngineNotReady -> message.value = getString(R.string.wd_engine_not_ready_run)
                ProgramLauncher.Result.Missing -> message.value = getString(R.string.wd_program_missing)
                ProgramLauncher.Result.DeviceUnsupported -> message.value = getString(R.string.wd_device_unsupported, android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "?")
                ProgramLauncher.Result.NeedsPin -> askPin.value = true
                is ProgramLauncher.Result.TimeUp -> message.value = getString(R.string.wd_set_time_up_body, com.windroid.core.TimeLimits.formatMinutes(result.limitMinutes))
            }
        }
    }

    companion object {
        const val ACTION_RUN_PROGRAM = "com.windroid.action.RUN_PROGRAM"
        /** Sent by program-launcher APKs (stub module): their own package name. */
        const val EXTRA_STUB_PACKAGE = "stub_package"
    }
}
