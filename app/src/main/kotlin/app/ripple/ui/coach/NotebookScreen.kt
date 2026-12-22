package app.ripple.ui.coach

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.coach.summary
import app.ripple.core.RippleDay
import app.ripple.data.Message
import app.ripple.data.Note
import app.ripple.data.Pinned
import app.ripple.data.Trial
import app.ripple.data.Version
import app.ripple.ui.SayOnce
import app.ripple.ui.Screen
import app.ripple.ui.clock
import app.ripple.ui.full
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.CardOfRows
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.Markdown
import app.ripple.ui.parts.PrimaryButton
import app.ripple.ui.parts.QuietButton
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.RippleSheet
import app.ripple.ui.parts.TagChip
import app.ripple.ui.parts.WordsField
import app.ripple.ui.parts.addWords
import app.ripple.ui.rememberSpeech
import app.ripple.ui.spanOf
import app.ripple.ui.spoken

/** All notes, in place of the conversation. */
@Composable
fun NotebookList(model: NotebookViewModel, today: RippleDay, onOpen: (Note.Id) -> Unit) {
    val notes by model.notes.collectAsStateWithLifecycle()
    val trials by model.trials.collectAsStateWithLifecycle()
    val (pinned, others) = notes?.partition { it.isPinned } ?: return
    val open = trials.orEmpty().filter { it.last == null }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        if (open.isNotEmpty()) {
            Heading(stringResource(R.string.trials), open.size.toString())
            TrialRows(open, today, onOpen)
        }
        Heading(stringResource(R.string.notes_pinned), stringResource(R.string.notes_pinned_detail))
        NoteRows(pinned, today, onOpen)
        Heading(stringResource(R.string.notes_other), others.size.takeIf { it > 0 }?.toString())
        if (others.isEmpty()) {
            RippleCard { Muted(stringResource(R.string.notes_none)) }
        } else {
            NoteRows(others, today, onOpen)
        }
    }
}

@Composable
private fun Heading(title: String, detail: String?) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp).semantics(true) { heading() },
        Arrangement.SpaceBetween,
        Alignment.Bottom
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        if (detail != null) Muted(detail)
    }
}

@Composable
private fun Muted(text: String) = Text(
    text,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall
)

@Composable
private fun NoteRows(notes: List<Note>, today: RippleDay, onOpen: (Note.Id) -> Unit) = RippleCard(
    padding = CardOfRows
) {
    notes.forEachIndexed { index, note ->
        if (index > 0) Divider()
        Column(
            Modifier.fillMaxWidth().clickable { onOpen(note.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
            Arrangement.spacedBy(4.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(note.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (note.version.by == Message.By.User) TagChip(stringResource(R.string.note_edited_by_you))
                note.version.at?.let { Muted(RippleDay.of(it).spoken(today)) }
            }
            Text(
                note.summary.ifEmpty { stringResource(R.string.about_me_empty) },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun TrialRows(trials: List<Trial>, today: RippleDay, onOpen: (Note.Id) -> Unit) = RippleCard(
    padding = CardOfRows
) {
    trials.forEachIndexed { index, trial ->
        if (index > 0) Divider()
        Column(
            Modifier.fillMaxWidth().clickable { onOpen(trial.note) }.padding(horizontal = 16.dp, vertical = 12.dp),
            Arrangement.spacedBy(2.dp)
        ) {
            Text(trial.what, style = MaterialTheme.typography.titleMedium)
            Muted(trial.inWords(today))
        }
    }
}

@Composable
private fun Trial.inWords(today: RippleDay): String {
    val end = last
    val until = until
    return when {
        end != null -> stringResource(R.string.trial_was, spanOf(first, end, today))
        !isRunning(today) -> stringResource(R.string.trial_starts, first.full())
        until == null -> stringResource(R.string.trial_since, dayNumber(today), first.full())
        else -> stringResource(R.string.trial_since_until, dayNumber(today), first.full(), until.full())
    }
}

@Composable
private fun TrialCard(trial: Trial, today: RippleDay, onEnd: () -> Unit, onGoOn: () -> Unit, onCallOff: () -> Unit) =
    RippleCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_trial), contentDescription = null, Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(trial.what, style = MaterialTheme.typography.titleMedium)
                Muted(trial.inWords(today))
            }
            when {
                // Only on the same day, in case it was a slip of the finger. Later a new trial is clearer.
                trial.last != null -> if (trial.last >= today) QuietButton(stringResource(R.string.trial_go_on), onGoOn)

                trial.isRunning(today) -> QuietButton(stringResource(R.string.trial_end), onEnd)

                else -> QuietButton(stringResource(R.string.trial_call_off), onCallOff)
            }
        }
    }

@Composable
private fun Divider() =
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

/** One note, to read, change, look back in, or talk about. */
@Composable
fun NoteScreen(model: NotebookViewModel, id: Note.Id, onTalk: (String) -> Unit, onBack: () -> Unit) {
    val notes by model.notes.collectAsStateWithLifecycle()
    val trials by model.trials.collectAsStateWithLifecycle()
    val today = model.today()
    val text = rememberTextFieldState()
    var isEditing by rememberSaveable { mutableStateOf(false) }
    var showsHistory by rememberSaveable { mutableStateOf(false) }
    SayOnce(model.problem, model::problemShown)
    val note = notes?.find { it.id == id } ?: return
    // What the note said when the user began to change it.
    var before by rememberSaveable { mutableStateOf("") }
    var callingOff by rememberSaveable { mutableStateOf<Long?>(null) }
    var asksToDiscard by rememberSaveable { mutableStateOf(false) }
    val leaveEditing = {
        if (text.text.toString() == before) isEditing = false else asksToDiscard = true
    }
    BackHandler(enabled = isEditing, onBack = leaveEditing)
    Screen(
        note.title,
        subtitle = note.version.at?.let { note.version.writtenBy(RippleDay.of(it).spoken(today)) },
        titleStyle = MaterialTheme.typography.headlineMedium,
        action = {
            IconAction(
                R.drawable.ic_close,
                stringResource(R.string.close),
                onClick = if (isEditing) leaveEditing else onBack
            )
        }
    ) {
        if (isEditing) {
            if (note.body != before) ChangedMeanwhile(note.body)
            NoteEditor(
                text,
                hint = stringResource(if (id == Pinned.AboutMe.id) R.string.about_me_empty else R.string.note_text),
                // Only About me may be left empty.
                canSave = text.text.isNotBlank() || id == Pinned.AboutMe.id,
                onCancel = leaveEditing,
                // By now the user has seen what it says.
                onSave = { model.write(id, text.text.toString(), was = note.body) { isEditing = false } }
            )
            return@Screen
        }
        trials.orEmpty().filter { it.note == id }.forEach { trial ->
            TrialCard(
                trial,
                today,
                onEnd = { model.end(trial) },
                onGoOn = { model.goOn(trial) },
                onCallOff = { callingOff = trial.id }
            )
        }
        RippleCard {
            if (note.body.isBlank()) {
                Muted(stringResource(R.string.about_me_empty))
            } else {
                Markdown(note.body)
            }
        }
        val talkStart = stringResource(R.string.note_talk_start, note.title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(
                stringResource(R.string.edit),
                onClick = {
                    text.setTextAndPlaceCursorAtEnd(note.body)
                    before = note.body
                    isEditing = true
                },
                icon = R.drawable.ic_edit
            )
            if (note.versions > 1) {
                ActionChip(
                    stringResource(R.string.note_history),
                    onClick = { showsHistory = true },
                    icon = R.drawable.ic_time
                )
            }
            ActionChip(
                stringResource(R.string.note_talk),
                onClick = { onTalk(talkStart) },
                icon = R.drawable.ic_coach
            )
        }
    }
    if (asksToDiscard) {
        AskFirst(
            stringResource(R.string.note_discard_title),
            yes = stringResource(R.string.note_discard),
            no = stringResource(R.string.note_keep_writing),
            onYes = { isEditing = false },
            onClose = { asksToDiscard = false }
        )
    }
    trials?.find { it.id == callingOff }?.let { trial ->
        AskFirst(
            stringResource(R.string.trial_call_off_title, trial.what),
            yes = stringResource(R.string.trial_call_off),
            no = stringResource(R.string.trial_keep),
            onYes = { model.callOff(trial) },
            onClose = { callingOff = null }
        )
    }
    if (showsHistory) {
        RippleSheet(onDismiss = { showsHistory = false }) {
            History(model, note, today, onBringBack = { model.write(id, it, was = note.body) { showsHistory = false } })
        }
    }
}

@Composable
private fun AskFirst(question: String, yes: String, no: String, onYes: () -> Unit, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    confirmButton = {
        QuietButton(yes, onClick = {
            onClose()
            onYes()
        })
    },
    dismissButton = { QuietButton(no, onClose) },
    title = { Text(question, style = MaterialTheme.typography.titleLarge) }
)

@Composable
private fun ChangedMeanwhile(body: String) = RippleCard {
    Text(stringResource(R.string.note_changed), style = MaterialTheme.typography.bodyMedium)
    Markdown(body, Modifier.padding(top = 12.dp))
}

@Composable
private fun NoteEditor(text: TextFieldState, hint: String, canSave: Boolean, onCancel: () -> Unit, onSave: () -> Unit) {
    val speak = rememberSpeech(text::addWords)
    RippleCard {
        WordsField(text, hint, stringResource(R.string.note_text), Modifier.fillMaxWidth(), minHeight = 160.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconAction(R.drawable.ic_mic, stringResource(R.string.speak), speak)
            Row(Modifier.weight(1f), Arrangement.End) {
                QuietButton(stringResource(R.string.cancel), onCancel)
                PrimaryButton(stringResource(R.string.save), onSave, enabled = canSave)
            }
        }
    }
}

@Composable
private fun Version.writtenBy(whenWritten: String) =
    stringResource(if (by == Message.By.User) R.string.note_by_you else R.string.note_by_coach, whenWritten)

@Composable
private fun History(model: NotebookViewModel, note: Note, today: RippleDay, onBringBack: (String) -> Unit) {
    val versions by remember(note.id) { model.history(note.id) }.collectAsStateWithLifecycle(emptyList())
    // Counted from the first version, since new ones come in front.
    var open by rememberSaveable { mutableIntStateOf(-1) }
    Text(stringResource(R.string.note_history), style = MaterialTheme.typography.titleLarge)
    Muted(stringResource(R.string.note_history_detail))
    versions.forEachIndexed { index, version ->
        val number = versions.size - index
        val at = version.at ?: return@forEachIndexed
        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            Modifier.fillMaxWidth().clickable { open = if (open == number) -1 else number }.padding(vertical = 4.dp),
            Arrangement.spacedBy(4.dp)
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(
                    version.writtenBy("${RippleDay.of(at).spoken(today)}, ${at.clock()}"),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (index == 0) Muted(stringResource(R.string.note_now))
            }
            if (open == number) {
                Markdown(version.body)
                if (index > 0) {
                    QuietButton(stringResource(R.string.note_bring_back), onClick = { onBringBack(version.body) })
                }
            }
        }
    }
}
