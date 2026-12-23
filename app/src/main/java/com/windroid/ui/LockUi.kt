package com.windroid.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.windroid.core.AppLock
import com.windroid.core.PinHash
import com.winlator.R
import kotlinx.coroutines.delay

/** The PIN field plus its error line; [onSubmit] gets the typed PIN. */
@Composable
private fun PinField(error: String?, enabled: Boolean, label: String, onSubmit: (String) -> Unit) {
    var pin by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    OutlinedTextField(
        value = pin,
        onValueChange = { v -> pin = v.filter { it.isDigit() }.take(PinHash.MAX_LENGTH) },
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (pin.length >= PinHash.MIN_LENGTH) { val p = pin; pin = ""; onSubmit(p) } }),
        trailingIcon = {
            if (enabled && pin.length >= PinHash.MIN_LENGTH) androidx.compose.material3.IconButton(onClick = { val p = pin; pin = ""; onSubmit(p) }) {
                Icon(androidx.compose.material.icons.Icons.AutoMirrored.Outlined.ArrowForward, stringResource(R.string.wd_ok))
            }
        },
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

/** Checks a PIN with AppLock and turns the result into a message; handles the wait after many wrong tries. */
@Composable
private fun rememberPinChecker(onOk: () -> Unit): Triple<String?, Boolean, (String) -> Unit> {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var waitUntil by remember { mutableLongStateOf(System.currentTimeMillis() + AppLock.waitMillis(context)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(waitUntil) { while (System.currentTimeMillis() < waitUntil) { now = System.currentTimeMillis(); delay(1000) }; now = System.currentTimeMillis() }
    val waiting = now < waitUntil
    val shown = if (waiting) stringResource(R.string.wd_set_pin_wait, ((waitUntil - now + 999) / 1000).toInt()) else error
    val submit: (String) -> Unit = { pin ->
        when (val r = AppLock.check(context, pin)) {
            AppLock.Check.Ok -> { error = null; onOk() }
            AppLock.Check.Wrong -> error = context.getString(R.string.wd_set_pin_wrong)
            is AppLock.Check.Wait -> { waitUntil = System.currentTimeMillis() + r.millis; now = System.currentTimeMillis() }
        }
    }
    return Triple(shown, !waiting, submit)
}

/** Launches the phone's own screen lock; [onOk] when it was confirmed. Null when not available/turned off. */
@Composable
private fun rememberDeviceUnlock(onOk: () -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val title = stringResource(R.string.wd_set_lock_title)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) { AppLock.markUnlocked(); onOk() }
    }
    if (!AppLock.useDeviceCredential(context)) return null
    return { AppLock.deviceCredentialIntent(context, title, null)?.let { launcher.launch(it) } }
}

/** Asks for the PIN (or the phone's screen lock) before something guarded: a locked program, a time-limit change. */
@Composable
fun PinPromptDialog(title: String, onDismiss: () -> Unit, onUnlocked: () -> Unit) {
    val (error, enabled, submit) = rememberPinChecker(onUnlocked)
    val device = rememberDeviceUnlock(onUnlocked)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Lock, null) },
        title = { Text(title) },
        text = {
            Column {
                PinField(error, enabled, stringResource(R.string.wd_set_pin_enter), submit)
                if (device != null) TextButton(onClick = device) { Text(stringResource(R.string.wd_set_lock_use_device)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.wd_cancel)) } },
    )
}

/** Choose a new PIN: typed twice. */
@Composable
fun SetPinDialog(onDismiss: () -> Unit, onSet: (String) -> Unit) {
    var first by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Lock, null) },
        title = { Text(stringResource(if (first == null) R.string.wd_set_pin_new else R.string.wd_set_pin_confirm)) },
        text = {
            Column {
                Text(stringResource(R.string.wd_set_pin_rules, PinHash.MIN_LENGTH, PinHash.MAX_LENGTH), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                // A new field for the second entry (key = step).
                androidx.compose.runtime.key(first == null) {
                    PinField(error, true, stringResource(R.string.wd_set_pin_enter)) { pin ->
                        val f = first
                        when {
                            !PinHash.isValidPin(pin) -> error = context.getString(R.string.wd_set_pin_rules, PinHash.MIN_LENGTH, PinHash.MAX_LENGTH)
                            f == null -> { first = pin; error = null }
                            f == pin -> onSet(pin)
                            else -> { first = null; error = context.getString(R.string.wd_set_pin_mismatch) }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.wd_cancel)) } },
    )
}

/** Full-screen lock shown over the app while it is locked. */
@Composable
fun AppLockScreen(onUnlocked: () -> Unit) {
    val (error, enabled, submit) = rememberPinChecker(onUnlocked)
    val device = rememberDeviceUnlock(onUnlocked)
    LaunchedEffect(Unit) { device?.invoke() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.wd_set_lock_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.wd_set_lock_body), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                PinField(error, enabled, stringResource(R.string.wd_set_pin_enter), submit)
                if (device != null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = device, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wd_set_lock_use_device)) }
                }
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.wd_set_lock_forgot), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Shows [content], or the lock screen when the app lock is on and the app was away long enough. */
@Composable
fun AppLockGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var locked by remember { mutableStateOf(AppLock.needsAppUnlock(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> AppLock.onAppBackground()
                Lifecycle.Event.ON_START -> { locked = AppLock.needsAppUnlock(context); AppLock.onAppForeground(context) }
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (locked) AppLockScreen { locked = false } else content()
}

/** Asks for the PIN only when [needed]; otherwise runs [action] right away. */
class Guard(val needed: Boolean, private val ask: (() -> Unit) -> Unit) {
    fun protect(action: () -> Unit) = ask(action)
}

@Composable
fun rememberPinGuard(): Guard {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    pending?.let { action ->
        PinPromptDialog(stringResource(R.string.wd_set_pin_required), onDismiss = { pending = null }, onUnlocked = { pending = null; action() })
    }
    val needed = AppLock.hasPin(context)
    return Guard(needed) { action -> if (AppLock.hasPin(context)) pending = action else action() }
}

/** The PIN for a locked program, or the "time is up today" notice (with extra time, guarded by the PIN). */
@Composable
fun LaunchGateDialogs(
    pinToRun: Pair<com.windroid.programs.Program, String?>?,
    timeUp: Pair<com.windroid.programs.Program, Int>?,
    onDismiss: () -> Unit,
    onRun: (com.windroid.programs.Program, String?) -> Unit,
) {
    val context = LocalContext.current
    val guard = rememberPinGuard()
    pinToRun?.let { (p, preset) ->
        PinPromptDialog(stringResource(R.string.wd_set_program_locked), onDismiss = onDismiss) {
            AppLock.markProgramUnlocked(p.id)
            onRun(p, preset)
        }
    }
    timeUp?.let { (p, limit) ->
        AlertDialog(
            onDismissRequest = onDismiss,
            icon = { Icon(Icons.Outlined.Timer, null) },
            title = { Text(stringResource(R.string.wd_set_time_up_title)) },
            text = { Text(stringResource(R.string.wd_set_time_up_body, com.windroid.core.TimeLimits.formatMinutes(limit))) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.wd_ok)) } },
            dismissButton = {
                TextButton(onClick = {
                    guard.protect {
                        com.windroid.core.TimeLimits.grantExtraMinutes(context, p.id, 15)
                        onRun(p, null)
                    }
                }) { Text(stringResource(R.string.wd_set_time_extra)) }
            },
        )
    }
}
