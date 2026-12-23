package com.windroid.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.windroid.programs.Library
import com.windroid.programs.Program
import com.winlator.R

/** Words for "how long ago", e.g. "לפני 5 דקות". */
@Composable
fun agoText(ago: Library.Ago): String = when (ago) {
    Library.Ago.Never -> stringResource(R.string.wd_lib_never_used)
    Library.Ago.JustNow -> stringResource(R.string.wd_lib_ago_now)
    is Library.Ago.Minutes -> if (ago.n == 1) stringResource(R.string.wd_lib_ago_minute) else stringResource(R.string.wd_lib_ago_minutes, ago.n)
    is Library.Ago.Hours -> when (ago.n) {
        1 -> stringResource(R.string.wd_lib_ago_hour)
        2 -> stringResource(R.string.wd_lib_ago_two_hours)
        else -> stringResource(R.string.wd_lib_ago_hours, ago.n)
    }
    Library.Ago.Yesterday -> stringResource(R.string.wd_lib_ago_yesterday)
    is Library.Ago.Days -> if (ago.n == 2) stringResource(R.string.wd_lib_ago_two_days) else stringResource(R.string.wd_lib_ago_days, ago.n)
    is Library.Ago.Weeks -> when (ago.n) {
        1 -> stringResource(R.string.wd_lib_ago_week)
        2 -> stringResource(R.string.wd_lib_ago_two_weeks)
        else -> stringResource(R.string.wd_lib_ago_weeks, ago.n)
    }
    is Library.Ago.Months -> when (ago.n) {
        1 -> stringResource(R.string.wd_lib_ago_month)
        2 -> stringResource(R.string.wd_lib_ago_two_months)
        else -> stringResource(R.string.wd_lib_ago_months, ago.n)
    }
    Library.Ago.LongAgo -> stringResource(R.string.wd_lib_ago_long)
}

@Composable
fun categoryLabel(c: Library.Category): String = stringResource(
    when (c) {
        Library.Category.GAME -> R.string.wd_lib_cat_game
        Library.Category.OFFICE -> R.string.wd_lib_cat_office
        Library.Category.TOOLS -> R.string.wd_lib_cat_tools
        Library.Category.INSTALLER -> R.string.wd_lib_cat_installer
        Library.Category.DOS -> R.string.wd_lib_cat_dos
        Library.Category.DOTNET -> R.string.wd_lib_cat_dotnet
        Library.Category.OTHER -> R.string.wd_lib_cat_other
    },
)

@Composable
fun sortLabel(s: Library.SortOrder): String = stringResource(
    when (s) {
        Library.SortOrder.NAME -> R.string.wd_lib_sort_name
        Library.SortOrder.RECENT -> R.string.wd_lib_sort_recent
        Library.SortOrder.MOST_USED -> R.string.wd_lib_sort_most_used
        Library.SortOrder.ADDED -> R.string.wd_lib_sort_added
        Library.SortOrder.SIZE -> R.string.wd_lib_sort_size
    },
)

/** Rename dialog: trimmed, not empty, not too long, not a name another program has. */
@Composable
fun RenameDialog(program: Program, others: List<Program>, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(program.name, TextRange(0, program.name.length))) }
    val problem = Library.checkName(value.text, others, program.id)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val submit = { if (problem == null) { if (value.text.trim() != program.name) onRename(value.text.trim()); onDismiss() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.wd_lib_rename_title)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.copy(text = it.text.replace("\n", "").take(Library.MAX_NAME + 10)) },
                label = { Text(stringResource(R.string.wd_lib_name)) },
                singleLine = true,
                isError = problem != null && value.text.isNotEmpty(),
                supportingText = {
                    when (problem) {
                        Library.NameProblem.EMPTY -> Text(stringResource(R.string.wd_lib_name_empty))
                        Library.NameProblem.TOO_LONG -> Text(stringResource(R.string.wd_lib_name_long, Library.MAX_NAME))
                        Library.NameProblem.TAKEN -> Text(stringResource(R.string.wd_lib_name_taken))
                        null -> Text("${value.text.trim().length}/${Library.MAX_NAME}")
                    }
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(enabled = problem == null, onClick = submit) { Text(stringResource(R.string.wd_lib_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.wd_cancel)) } },
    )
}

@Composable
fun NoteDialog(program: Program, note: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf(note) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.wd_lib_note_title)) },
        text = {
            Column {
                Text(program.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.take(AppState.MAX_NOTE) },
                    placeholder = { Text(stringResource(R.string.wd_lib_note_hint)) },
                    supportingText = { Text("${value.length}/${AppState.MAX_NOTE}") },
                    minLines = 3, maxLines = 8,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value); onDismiss() }) { Text(stringResource(R.string.wd_lib_save)) } },
        dismissButton = {
            Row {
                if (note.isNotEmpty()) TextButton(onClick = { onSave(""); onDismiss() }) { Text(stringResource(R.string.wd_lib_note_clear)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.wd_cancel)) }
            }
        },
    )
}

@Composable
fun CategoryDialog(program: Program, chosen: Library.Category?, detected: Library.Category, onDismiss: () -> Unit, onChoose: (Library.Category?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.wd_lib_category_title, program.name)) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                val options: List<Library.Category?> = listOf(null) + Library.Category.entries
                options.forEach { c ->
                    val label = if (c == null) stringResource(R.string.wd_lib_cat_auto, categoryLabel(detected)) else categoryLabel(c)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected = chosen == c, role = Role.RadioButton, onClick = { onChoose(c); onDismiss() }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = chosen == c, onClick = null)
                        Text(label, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.wd_cancel)) } },
    )
}

/** Simple confirm dialog; [danger] colors the confirm button as destructive. */
@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onDismiss: () -> Unit, danger: Boolean = false, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirm, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.wd_cancel)) } },
    )
}

/** A list of choices in a dialog (used to pick the program's file again). */
@Composable
fun <T> ChoiceDialog(title: String, body: String, items: List<T>, label: (T) -> String, detail: (T) -> String, onDismiss: () -> Unit, onChoose: (T) -> Unit, extra: @Composable (() -> Unit)? = null) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(body, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                items.forEach { item ->
                    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onDismiss(); onChoose(item) }.padding(vertical = 8.dp)) {
                        Text(label(item), style = MaterialTheme.typography.bodyLarge)
                        Text(detail(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.wd_lib_close)) } },
        dismissButton = extra,
    )
}
