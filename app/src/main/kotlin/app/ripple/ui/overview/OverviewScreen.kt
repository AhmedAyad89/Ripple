package app.ripple.ui.overview

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ripple.R
import app.ripple.core.EntryId
import app.ripple.ui.Screen
import app.ripple.ui.entry.EntryList
import app.ripple.ui.entry.EntryViewModel
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.RippleCard
import app.ripple.ui.spoken

@Composable
fun OverviewScreen(model: OverviewViewModel, entry: EntryViewModel, onOpen: (EntryId) -> Unit) {
    LifecycleResumeEffect(model) {
        model.refresh()
        onPauseOrDispose {}
    }
    val day by model.day.collectAsStateWithLifecycle()
    val list by model.list.collectAsStateWithLifecycle()
    val unread by entry.unread.collectAsStateWithLifecycle()
    val today = model.today()

    Screen(stringResource(R.string.tab_overview)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconAction(R.drawable.ic_back, stringResource(R.string.day_before), model::earlier)
            Text(
                day.spoken(today),
                Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge
            )
            IconAction(
                R.drawable.ic_forward,
                stringResource(R.string.day_after),
                model::later,
                enabled = day < today
            )
        }
        list?.let { (entries, recorded) ->
            // Garmin alone doesn't make it a logged day.
            if (entries.isEmpty()) NothingLogged()
            if (entries.isNotEmpty() || recorded.isNotEmpty()) {
                EntryList(entries, unread, onOpen, onRetry = entry::retry, recorded)
            }
        }
    }
}

@Composable
private fun NothingLogged() {
    RippleCard {
        Text(stringResource(R.string.nothing_that_day), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.nothing_that_day_detail),
            Modifier.padding(top = 4.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
