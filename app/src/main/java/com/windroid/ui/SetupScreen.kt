package com.windroid.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.windroid.core.DeviceInfo
import com.windroid.core.Diagnostics
import com.windroid.core.formatBytes
import com.windroid.engine.RuntimeInstaller
import com.winlator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs the install outside the screen, so it survives the screen being recreated and is never started twice. */
object SetupRunner {
    enum class Phase { INTRO, INSTALLING, FAILED, DONE }
    data class Job(val phase: Phase = Phase.INTRO, val progress: Int = 0, val step: RuntimeInstaller.Step = RuntimeInstaller.Step.RUNTIME, val failure: RuntimeInstaller.Failure? = null)

    val state = kotlinx.coroutines.flow.MutableStateFlow(Job())
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    @Synchronized
    fun start(context: android.content.Context) {
        if (state.value.phase == Phase.INSTALLING) return
        state.value = Job(Phase.INSTALLING)
        scope.launch {
            val ok = RuntimeInstaller.install(context, { p -> state.value = state.value.copy(progress = p) }, { s -> state.value = state.value.copy(step = s) })
            state.value = if (ok) state.value.copy(phase = Phase.DONE) else state.value.copy(phase = Phase.FAILED, failure = RuntimeInstaller.lastFailure)
        }
    }

    fun reset() { if (state.value.phase != Phase.INSTALLING) state.value = Job() }
}

/** First run: explains what Windroid is and installs the bundled engine (offline). */
@Composable
fun SetupScreen(device: DeviceInfo, onHelp: () -> Unit = {}, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val job by SetupRunner.state.collectAsState()
    val phase = job.phase
    val progress = job.progress
    val step = job.step
    val failure = job.failure
    var free by remember { mutableLongStateOf(RuntimeInstaller.freeSpace(context)) }
    val enoughSpace = free >= RuntimeInstaller.REQUIRED_SPACE_BYTES || RuntimeInstaller.state(context) != RuntimeInstaller.State.NOT_INSTALLED

    // Free space is re-read when coming back (e.g. after freeing space in Android's settings).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { free = RuntimeInstaller.freeSpace(context) } }

    // The screen stays on while installing: a sleeping phone would slow the install a lot.
    val view = LocalView.current
    DisposableEffect(phase) {
        view.keepScreenOn = phase == SetupRunner.Phase.INSTALLING
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(phase) {
        free = RuntimeInstaller.freeSpace(context)
        if (phase == SetupRunner.Phase.DONE) { SetupRunner.reset(); onDone() }
    }
    fun start() = SetupRunner.start(context.applicationContext)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Outlined.DesktopWindows, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.wd_setup_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.wd_setup_body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 520.dp))
            Spacer(Modifier.height(20.dp))
            if (!device.supportsEngine) {
                Text(stringResource(R.string.wd_device_unsupported, device.primaryAbi), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                return@Column
            }
            // What gets installed, in plain words.
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.wd_set_setup_what), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    SetupItem(stringResource(R.string.wd_set_setup_item_runtime), phase == SetupRunner.Phase.INSTALLING && step == RuntimeInstaller.Step.RUNTIME, phase == SetupRunner.Phase.INSTALLING && step != RuntimeInstaller.Step.RUNTIME)
                    SetupItem(stringResource(R.string.wd_set_setup_item_additions), phase == SetupRunner.Phase.INSTALLING && step == RuntimeInstaller.Step.ADDITIONS, phase == SetupRunner.Phase.INSTALLING && step == RuntimeInstaller.Step.DONE)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.wd_setup_space, formatBytes(RuntimeInstaller.REQUIRED_SPACE_BYTES), formatBytes(free)),
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                color = if (!enoughSpace) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            AnimatedContent(targetState = phase, label = "setup") { state ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
                    when (state) {
                        SetupRunner.Phase.INTRO, SetupRunner.Phase.DONE -> {
                            if (!enoughSpace) {
                                NoSpaceHint(RuntimeInstaller.REQUIRED_SPACE_BYTES - free)
                                Spacer(Modifier.height(12.dp))
                            }
                            Button(onClick = ::start, enabled = enoughSpace, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wd_setup_start)) }
                        }
                        SetupRunner.Phase.INSTALLING -> {
                            if (progress <= 0) LinearProgressIndicator(Modifier.fillMaxWidth())
                            else LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(10.dp))
                            Text(stringResource(R.string.wd_setup_installing, progress), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            Spacer(Modifier.height(6.dp))
                            Text(stringResource(R.string.wd_set_setup_keep_open), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                        else -> {
                            Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.height(6.dp))
                            Text(stringResource(if (failure == RuntimeInstaller.Failure.NO_SPACE) R.string.wd_set_setup_failed_space else R.string.wd_setup_failed),
                                color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
                            Spacer(Modifier.height(12.dp))
                            if (failure == RuntimeInstaller.Failure.NO_SPACE) { NoSpaceHint(RuntimeInstaller.REQUIRED_SPACE_BYTES - free); Spacer(Modifier.height(8.dp)) }
                            Button(onClick = ::start, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wd_retry)) }
                            TextButton(onClick = {
                                scope.launch {
                                    val zip = withContext(Dispatchers.IO) { runCatching { Diagnostics.build(context) }.getOrNull() }
                                    if (zip != null) runCatching { context.startActivity(Diagnostics.shareIntent(context, zip)) }
                                }
                            }) { Text(stringResource(R.string.wd_set_diagnostics_share)) }
                            TextButton(onClick = onHelp) { Text(stringResource(R.string.wd_set_help)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupItem(text: String, active: Boolean, done: Boolean) {
    androidx.compose.foundation.layout.Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            done -> Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            active -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else -> Icon(Icons.Outlined.Storage, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.size(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** How much space is missing, and a shortcut to Android's storage settings. */
@Composable
private fun NoSpaceHint(missing: Long) {
    val context = LocalContext.current
    Text(stringResource(R.string.wd_set_setup_need_more, formatBytes(missing.coerceAtLeast(0))), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = {
        runCatching { context.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wd_set_setup_free_space)) }
}
