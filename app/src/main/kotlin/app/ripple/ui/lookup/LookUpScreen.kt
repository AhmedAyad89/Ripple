package app.ripple.ui.lookup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.core.KnownTopic
import app.ripple.core.Topic
import app.ripple.ui.Screen
import app.ripple.ui.parts.ActionChip
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.parts.WordsField

/** Finds any food, tag or symptom of the record. Before a word is written it shows the most usual ones. */
@Composable
fun LookUpScreen(model: LookUpViewModel, onOpen: (Topic) -> Unit, onBack: () -> Unit) {
    val found by model.found.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Screen(
        stringResource(R.string.look_up),
        titleStyle = MaterialTheme.typography.headlineMedium,
        action = { IconAction(R.drawable.ic_close, stringResource(R.string.close), onBack) }
    ) {
        RippleCard {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceVariant, MaterialTheme.shapes.small)
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 12.dp),
                Arrangement.spacedBy(10.dp),
                Alignment.CenterVertically
            ) {
                Icon(painterResource(R.drawable.ic_search), null, Modifier.size(18.dp), colors.onSurfaceVariant)
                WordsField(
                    model.sought,
                    stringResource(R.string.look_up_hint),
                    stringResource(R.string.look_up),
                    Modifier.weight(1f),
                    isOneLine = true
                )
            }
            val all = found ?: return@RippleCard
            if (all.isEmpty()) {
                Text(
                    stringResource(
                        if (model.sought.text.isBlank()) R.string.nothing_to_look_up else R.string.not_found
                    ),
                    Modifier.padding(top = 12.dp),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            val most = if (model.sought.text.isBlank()) FEW else MANY
            Topics(R.string.foods, all, Topic.Kind.Food, most, onOpen)
            Topics(R.string.tags, all, Topic.Kind.Tag, most, onOpen)
            Topics(R.string.symptoms, all, Topic.Kind.Symptom, most, onOpen)
        }
    }
}

@Composable
private fun Topics(title: Int, all: List<KnownTopic>, kind: Topic.Kind, most: Int, onOpen: (Topic) -> Unit) {
    val topics = all.filter { it.topic.kind == kind }.take(most)
    if (topics.isEmpty()) return
    Column(Modifier.padding(top = 16.dp)) {
        Text(
            stringResource(title),
            Modifier.semantics { heading() },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            topics.forEach { ActionChip(it.topic.title, onClick = { onOpen(it.topic) }) }
        }
    }
}

/** Foods are kept in lower case. */
val Topic.title: String get() = name.replaceFirstChar { it.uppercase() }

private const val FEW = 8
private const val MANY = 30
