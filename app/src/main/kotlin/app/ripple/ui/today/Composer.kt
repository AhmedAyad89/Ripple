package app.ripple.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.ui.clock
import app.ripple.ui.entry.TimeDialog
import app.ripple.ui.entry.dayFor
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.PhotoThumb
import app.ripple.ui.parts.PrimaryButton
import app.ripple.ui.parts.RippleCard
import java.time.OffsetDateTime

/** The one input. It is a single line until there is something in it, then it opens up. */
@Composable
fun Composer(model: TodayViewModel, onBowelMovement: () -> Unit) {
    val capture = rememberCapture(onPhotos = model::addPhotos, onWords = model::addWords)
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val open = focused || !model.isEmpty
    val colors = MaterialTheme.colorScheme
    val question = stringResource(R.string.what_happened)

    RippleCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(question, style = MaterialTheme.typography.titleLarge)
            if (model.photoNames.isNotEmpty()) DraftPhotos(model)
            // Stays the same text field when the card opens up, or the keyboard would close again.
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (open) colors.surface else colors.surfaceVariant, MaterialTheme.shapes.small)
                    .padding(if (open) 0.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    model.text,
                    Modifier
                        .weight(1f)
                        .heightIn(min = if (open) 66.dp else 0.dp)
                        .padding(horizontal = if (open) 0.dp else 10.dp)
                        .onFocusChanged { focused = it.isFocused }
                        .semantics { contentDescription = question },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    cursorBrush = SolidColor(colors.primary),
                    decorator = { field ->
                        Box {
                            if (model.text.text.isEmpty()) {
                                Text(
                                    stringResource(R.string.what_happened_hint),
                                    color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            field()
                        }
                    }
                )
                if (!open) {
                    IconAction(R.drawable.ic_mic, stringResource(R.string.speak), capture.speak)
                    IconAction(
                        R.drawable.ic_camera,
                        stringResource(R.string.take_photo),
                        capture.takePhoto,
                        color = colors.primary,
                        contentColor = colors.onPrimary
                    )
                }
            }
            if (open) {
                HorizontalDivider(color = colors.outlineVariant)
                // The time and Save go on a line of their own when there is no room beside the icons.
                FlowRow(
                    Modifier.fillMaxWidth(),
                    Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Row {
                        IconAction(R.drawable.ic_camera, stringResource(R.string.take_photo), capture.takePhoto)
                        IconAction(R.drawable.ic_gallery, stringResource(R.string.pick_photos), capture.pickPhotos)
                        IconAction(R.drawable.ic_mic, stringResource(R.string.speak), capture.speak)
                    }
                    Row(Modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        WhenChip(model.time, model::now, model::pickTime)
                        PrimaryButton(
                            stringResource(R.string.save),
                            onClick = {
                                model.save()
                                focus.clearFocus()
                            },
                            enabled = model.canSave
                        )
                    }
                }
            } else {
                ActionChip(stringResource(R.string.bowel_movement), onBowelMovement, icon = R.drawable.ic_add)
            }
        }
    }
}

@Composable
private fun DraftPhotos(model: TodayViewModel) {
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        model.photoNames.forEach { name ->
            Box {
                PhotoThumb(model.photo(name), stringResource(R.string.photo), Modifier.size(72.dp))
                IconAction(
                    R.drawable.ic_close,
                    stringResource(R.string.remove_photo),
                    onClick = { model.removePhoto(name) },
                    Modifier.align(Alignment.TopEnd).padding(4.dp).size(24.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/** The time of something not saved yet: now, until the user sets another. */
@Composable
fun WhenChip(time: OffsetDateTime?, now: () -> OffsetDateTime, onPick: (OffsetDateTime) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val label = when {
        time == null -> stringResource(R.string.now)
        time.toLocalDate() == now().toLocalDate() -> time.clock()
        else -> stringResource(R.string.day_and_time, time.dayFor(now()), time.clock())
    }
    ActionChip(label, onClick = { picking = true }, icon = R.drawable.ic_time, on = time != null)
    if (picking) {
        TimeDialog(
            start = time ?: now(),
            around = now(),
            now = now(),
            onPick = {
                onPick(it)
                picking = false
            },
            onDismiss = { picking = false }
        )
    }
}
