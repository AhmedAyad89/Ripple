package app.ripple.ui.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.ui.parts.IconAction
import app.ripple.ui.parts.QuietButton
import app.ripple.ui.parts.WordsField
import app.ripple.ui.parts.addWords
import app.ripple.ui.rememberSpeech

/** Where a correction is told in the user's own words. Claude then reads the whole entry again. */
@Composable
fun DetailField(text: TextFieldState, onAdd: () -> Unit) {
    val focus = LocalFocusManager.current
    val speak = rememberSpeech(text::addWords)
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)
            .heightIn(min = 48.dp)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WordsField(
            text,
            stringResource(R.string.add_detail_hint),
            stringResource(R.string.add_detail),
            Modifier.weight(1f).padding(horizontal = 10.dp)
        )
        if (text.text.isBlank()) {
            IconAction(R.drawable.ic_mic, stringResource(R.string.speak), speak)
        } else {
            QuietButton(
                stringResource(R.string.add),
                onClick = {
                    onAdd()
                    focus.clearFocus()
                }
            )
        }
    }
}
