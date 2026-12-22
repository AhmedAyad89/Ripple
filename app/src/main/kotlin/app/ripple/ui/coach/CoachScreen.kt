package app.ripple.ui.coach

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.core.EntryId
import app.ripple.core.RippleDay
import app.ripple.data.Message
import app.ripple.data.Note
import app.ripple.data.Work
import app.ripple.ui.SayOnce
import app.ripple.ui.ScreenTitle
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.Markdown
import app.ripple.ui.parts.QuietButton
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.SegmentedControl
import app.ripple.ui.parts.WordsField
import app.ripple.ui.parts.addWords
import app.ripple.ui.rememberSpeech
import app.ripple.ui.spanOf
import app.ripple.ui.spoken
import java.time.LocalDate

@Composable
fun CoachScreen(
    model: CoachViewModel,
    notebook: NotebookViewModel,
    onOpen: (EntryId) -> Unit,
    onOpenNote: (Note.Id) -> Unit
) {
    val messages by model.all.collectAsStateWithLifecycle()
    val trials by notebook.trials.collectAsStateWithLifecycle()
    val progress by model.progress.collectAsStateWithLifecycle()
    SayOnce(model.problem, model::problemShown)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
        ScreenTitle(stringResource(R.string.tab_coach))
        SegmentedControl(
            options = listOf(false, true),
            selected = model.showsNotebook,
            onSelect = model::show,
            label = { stringResource(if (it) R.string.notebook else R.string.conversation) }
        )
        if (model.showsNotebook) {
            NotebookList(notebook, model.today(), onOpenNote)
            return@Column
        }
        val running = trials.orEmpty().filter { it.isRunning(model.today()) }
        if (running.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                running.forEach { trial ->
                    ActionChip(
                        stringResource(R.string.trial_day, trial.what, trial.dayNumber(model.today())),
                        onClick = { onOpenNote(trial.note) },
                        icon = R.drawable.ic_trial
                    )
                }
            }
        }
        val all = messages
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                all == null -> Unit

                all.isEmpty() -> NothingSaid(onPick = model.text::setTextAndPlaceCursorAtEnd)

                else -> Conversation(
                    all,
                    stringResource(progress),
                    model.today(),
                    onOpen,
                    onOpenNote,
                    onRetry = model::retry
                )
            }
        }
        SayField(model.text, model::send)
    }
}

@Composable
private fun Conversation(
    messages: List<Message>,
    progress: String,
    today: RippleDay,
    onOpen: (EntryId) -> Unit,
    onOpenNote: (Note.Id) -> Unit,
    onRetry: (Message) -> Unit
) {
    val list = rememberLazyListState()
    val newest = messages.last().id
    val lastWeekly = messages.lastOrNull { it.work.week != null }?.id
    // Goes to what is new, but stays where it was when the user only comes back.
    var seen by rememberSaveable { mutableStateOf(newest) }
    LaunchedEffect(newest) {
        if (seen != newest) list.animateScrollToItem(0)
        seen = newest
    }
    // From the bottom up, so that the end stays in view when the keyboard opens.
    LazyColumn(
        Modifier.fillMaxSize(),
        list,
        PaddingValues(vertical = 4.dp),
        reverseLayout = true,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom)
    ) {
        if (messages.any { it.state == Message.State.Waiting }) item("progress") { Progress(progress) }
        items(messages.size, key = { messages[messages.lastIndex - it].id }) {
            val index = messages.lastIndex - it
            val message = messages[index]
            val day = RippleDay.of(message.at)
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (index == 0 || RippleDay.of(messages[index - 1].at) != day) DayMark(day.spoken(today))
                when (message.by) {
                    Message.By.User -> FromUser(message.text)

                    Message.By.Coach -> {
                        val week = message.work.week?.let { RippleDay(LocalDate.parse(it)) }
                        if (week == null) {
                            FromCoach(message, onOpen, onOpenNote)
                        } else {
                            RippleCard {
                                Text(
                                    stringResource(R.string.weekly_note_of, spanOf(week, week + 6, today)),
                                    Modifier.padding(bottom = 8.dp),
                                    style = MaterialTheme.typography.labelLarge
                                )
                                FromCoach(message, onOpen, onOpenNote)
                                if (message.id == lastWeekly) OfferNotification()
                            }
                        }
                    }
                }
                if (message.state == Message.State.Failed) Failed(message.work.refusal, onRetry = { onRetry(message) })
            }
        }
    }
}

/** Asks for leave to notify where it is plain what for. */
@Composable
private fun OfferNotification() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val activity = LocalActivity.current ?: return
    val permission = Manifest.permission.POST_NOTIFICATIONS
    var isAnswered by rememberSaveable {
        mutableStateOf(ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED)
    }
    var couldAsk by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed ->
        // After a second no Android doesn't ask any more, and only the phone's settings can allow it.
        if (!isAllowed && !couldAsk && !activity.shouldShowRequestPermissionRationale(permission)) {
            activity.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
            )
        } else {
            isAnswered = true
        }
    }
    if (!isAnswered) {
        QuietButton(
            stringResource(R.string.weekly_note_tell),
            onClick = {
                couldAsk = activity.shouldShowRequestPermissionRationale(permission)
                ask.launch(permission)
            },
            // Its words start where those above do.
            Modifier.offset(x = (-12).dp)
        )
    }
}

@Composable
private fun DayMark(day: String) = Text(
    day,
    Modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
    style = MaterialTheme.typography.bodySmall
)

@Composable
private fun FromUser(text: String) {
    Box(Modifier.fillMaxWidth().padding(start = 48.dp), Alignment.CenterEnd) {
        Surface(
            shape = UserShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Text(
                text,
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private val UserShape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)

@Composable
private fun FromCoach(message: Message, onOpen: (EntryId) -> Unit, onOpenNote: (Note.Id) -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Markdown(message.text, style = MaterialTheme.typography.titleMedium)
        message.work.entries.forEach {
            ActionChip(stringResource(R.string.coach_logged), onClick = { onOpen(it) }, icon = R.drawable.ic_check)
        }
        message.work.trials.forEach {
            ActionChip(
                stringResource(if (it.isNew) R.string.coach_trial_started else R.string.coach_trial_changed, it.what),
                onClick = { onOpenNote(Note.Id(it.note)) },
                icon = R.drawable.ic_trial
            )
        }
        message.work.notes.forEach {
            ActionChip(
                stringResource(R.string.coach_note, it.title),
                onClick = { onOpenNote(Note.Id(it.id)) },
                icon = R.drawable.ic_note
            )
        }
        with(message.work) {
            if (looks.isNotEmpty() || searches.isNotEmpty() || sources.isNotEmpty()) WhatItRestsOn(this)
        }
    }
}

/** What the coach looked at for an answer: folded away, for whoever wants to check it. */
@Composable
private fun WhatItRestsOn(work: Work) {
    var open by rememberSaveable { mutableStateOf(false) }
    ActionChip(
        stringResource(R.string.coach_work),
        onClick = { open = !open },
        icon = if (open) R.drawable.ic_collapse else R.drawable.ic_expand
    )
    if (!open) return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall
    val links = LocalUriHandler.current
    RippleCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            work.looks.forEach { look ->
                val query = look.query
                val rows = look.rows
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (query == null) {
                        Text(
                            stringResource(R.string.coach_looked_at_days, look.first.orEmpty(), look.last.orEmpty()),
                            style = small
                        )
                    } else {
                        Text(query, style = small.copy(fontFamily = FontFamily.Monospace))
                        Text(
                            rows?.let { pluralStringResource(R.plurals.coach_rows, it, it) }
                                ?: stringResource(R.string.coach_looked_at_failed),
                            color = muted,
                            style = small
                        )
                    }
                }
            }
            work.searches.forEach { Text(stringResource(R.string.coach_searched, it), style = small) }
            work.sources.forEach { source ->
                ActionChip(source.title, onClick = { links.openUri(source.url) }, icon = R.drawable.ic_forward)
            }
        }
    }
}

@Composable
private fun Progress(text: String) = Text(
    text,
    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall
)

@Composable
private fun Failed(refusal: String?, onRetry: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.coach_failed),
                Modifier.weight(1f, fill = false),
                color = muted,
                style = small
            )
            QuietButton(stringResource(R.string.try_again), onRetry)
        }
        if (refusal != null) Text(stringResource(R.string.coach_refusal, refusal), color = muted, style = small)
    }
}

@Composable
private fun NothingSaid(onPick: (String) -> Unit) {
    // Scrolls, since the keyboard leaves little room.
    Column(Modifier.verticalScroll(rememberScrollState())) {
        RippleCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.coach_empty), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.coach_empty_detail),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(R.string.coach_example_gut, R.string.coach_example_before, R.string.coach_example_sleep)
                        .map { stringResource(it) }
                        .forEach { ActionChip(it, onClick = { onPick(it) }) }
                }
            }
        }
    }
}

@Composable
private fun SayField(text: TextFieldState, onSend: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val speak = rememberSpeech(text::addWords)
    Surface(shape = RoundedCornerShape(26.dp), color = colors.surface) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            WordsField(
                text,
                stringResource(R.string.coach_hint),
                stringResource(R.string.coach_words),
                Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp).heightIn(max = 160.dp)
            )
            IconAction(R.drawable.ic_mic, stringResource(R.string.speak), speak, shape = CircleShape)
            IconAction(
                R.drawable.ic_send,
                stringResource(R.string.send),
                onSend,
                enabled = text.text.isNotBlank(),
                shape = CircleShape,
                color = if (text.text.isNotBlank()) colors.primary else colors.surfaceVariant,
                contentColor = if (text.text.isNotBlank()) colors.onPrimary else colors.onSurfaceVariant
            )
        }
    }
}
