package com.windroid.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.windroid.engine.SessionController
import com.windroid.engine.SessionOptions
import com.windroid.engine.SessionPrefs
import com.windroid.engine.SessionSettingsDialog
import com.windroid.engine.UsageLog
import com.winlator.R
import com.winlator.core.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** The activity log: time spent in each program and the latest sessions. Kept on the device only. */
class ActivityLogActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(Languages.ensureDefault(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val focus = intent.getStringExtra(SessionController.EXTRA_FOCUS_PROGRAM)
        setContent {
            WindroidTheme(AppState.loadTheme(this)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ActivityLogScreen(focusProgramId = focus, onBack = { finish() })
                }
            }
        }
    }

    companion object {
        /** Opens the activity log (optionally showing one program first). */
        @JvmStatic
        fun intent(context: Context, programId: String? = null): Intent =
            Intent(context, ActivityLogActivity::class.java).apply { programId?.let { putExtra(SessionController.EXTRA_FOCUS_PROGRAM, it) } }
    }
}

/** "2 h 5 min", "12 min", "40 s". */
@Composable
fun durationText(ms: Long): String {
    val (h, m, s) = UsageLog.parts(ms)
    return when {
        h > 0 -> stringResource(R.string.wd_ses_dur_hm, h.toInt(), m.toInt())
        m > 0 -> stringResource(R.string.wd_ses_dur_m, m.toInt())
        else -> stringResource(R.string.wd_ses_dur_s, s.toInt())
    }
}

@Composable
private fun outcomeText(o: UsageLog.Outcome): String = stringResource(when (o) {
    UsageLog.Outcome.NORMAL -> R.string.wd_ses_outcome_normal
    UsageLog.Outcome.ERROR -> R.string.wd_ses_outcome_error
    UsageLog.Outcome.CRASHED -> R.string.wd_ses_outcome_crashed
    UsageLog.Outcome.INTERRUPTED -> R.string.wd_ses_outcome_interrupted
})

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActivityLogScreen(focusProgramId: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val records = produceState(emptyList<UsageLog.Record>(), version) { value = withContext(Dispatchers.IO) { UsageLog.load(context) } }.value
    var filter by remember { mutableStateOf(focusProgramId) }
    var confirmClear by remember { mutableStateOf(false) }
    val totals = UsageLog.totals(records)
    val shown = records.filter { filter == null || it.programId == filter }
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.wd_ses_activity_log)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.wd_back)) } },
            actions = {
                if (records.isNotEmpty()) IconButton(onClick = { confirmClear = true }) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.wd_ses_log_clear)) }
            },
        )
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                Text(stringResource(R.string.wd_ses_log_private), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(16.dp, 8.dp))
            }
            if (records.isEmpty()) item {
                Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.History, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.wd_ses_log_empty), style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (totals.isNotEmpty()) item {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                    SectionTitle(stringResource(R.string.wd_ses_log_totals))
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            totals.forEachIndexed { i, t ->
                                if (i > 0) HorizontalDivider()
                                Row(Modifier.fillMaxWidth().clickable { filter = if (filter == t.programId) null else t.programId }.padding(16.dp, 10.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(t.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                                        Text(stringResource(R.string.wd_ses_log_sessions, t.sessions, dateFormat.format(Date(t.lastStart))),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(durationText(t.totalMs), fontWeight = FontWeight.Medium,
                                        color = if (filter == t.programId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text(stringResource(R.string.wd_ses_log_all)) })
                        filter?.let { id -> totals.firstOrNull { it.programId == id }?.let { t -> FilterChip(selected = true, onClick = { filter = null }, label = { Text(t.name) }) } }
                    }
                    SectionTitle(stringResource(R.string.wd_ses_log_recent))
                }
            }
            items(shown.take(200), key = { it.programId + it.start }) { r ->
                Row(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.name, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content), fontWeight = FontWeight.Medium)
                        Text(buildString {
                            append(dateFormat.format(Date(r.start)))
                            if (r.loadMs > 0) append("  ·  ").append(context.getString(R.string.wd_ses_log_loaded_in, UsageLog.seconds(r.loadMs)))
                        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (r.outcome != UsageLog.Outcome.NORMAL) Text(outcomeText(r.outcome), style = MaterialTheme.typography.bodySmall,
                            color = if (r.outcome == UsageLog.Outcome.CRASHED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
                    }
                    Text(durationText(r.durationMs), style = MaterialTheme.typography.bodyMedium)
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.wd_ses_log_clear)) },
            text = { Text(stringResource(R.string.wd_ses_log_clear_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    if (filter != null) UsageLog.clear(context, filter!!) else UsageLog.clear(context)
                    filter = null
                    version++
                }) { Text(stringResource(R.string.wd_ses_log_clear_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.wd_cancel)) } },
        )
    }
}

/**
 * On a program's page: time used, last load time, and the options for when it runs (Back,
 * screen, background, volume keys), with a link to the activity log.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgramSessionCard(programId: String) {
    val context = LocalContext.current
    var options by remember(programId) { mutableStateOf(SessionPrefs.load(context, programId)) }
    val records = produceState(emptyList<UsageLog.Record>(), programId) { value = withContext(Dispatchers.IO) { UsageLog.forProgram(context, programId) } }.value
    fun save(o: SessionOptions) { options = o; SessionPrefs.save(context, programId, o) }

    SectionTitle(stringResource(R.string.wd_ses_card_title))
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Column(Modifier.padding(16.dp)) {
            InfoRow(stringResource(R.string.wd_ses_card_total), if (records.isEmpty()) stringResource(R.string.wd_never) else durationText(records.sumOf { it.durationMs }))
            if (records.isNotEmpty()) InfoRow(stringResource(R.string.wd_ses_card_sessions), records.size.toString())
            if (options.lastLoadMs > 0) InfoRow(stringResource(R.string.wd_ses_card_load), stringResource(R.string.wd_ses_seconds, UsageLog.seconds(options.lastLoadMs)))
            SwitchRow(stringResource(R.string.wd_ses_card_confirm_back), options.backAction == SessionOptions.BackAction.ASK) {
                save(options.copy(backAction = if (it) SessionOptions.BackAction.ASK else SessionOptions.BackAction.MENU))
            }
            SwitchRow(stringResource(R.string.wd_ses_set_keep_screen_on), options.keepScreenOn) { save(options.copy(keepScreenOn = it)) }
            SwitchRow(stringResource(R.string.wd_ses_set_background), options.runInBackground) { save(options.copy(runInBackground = it)) }
            Text(stringResource(R.string.wd_ses_set_volume_keys), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SessionOptions.VolumeKeys.entries.forEach { v ->
                    FilterChip(selected = options.volumeKeys == v, onClick = { save(options.copy(volumeKeys = v)) },
                        label = { Text(stringResource(SessionSettingsDialog.volumeLabel(v))) })
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { context.startActivity(ActivityLogActivity.intent(context, programId)) }) {
                Icon(Icons.Outlined.History, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.wd_ses_activity_log))
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
