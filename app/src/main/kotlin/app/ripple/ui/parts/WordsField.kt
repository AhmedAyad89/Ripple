package app.ripple.ui.parts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Where the user writes in their own words. [description] is what a screen reader calls it. */
@Composable
fun WordsField(
    state: TextFieldState,
    hint: String,
    description: String,
    modifier: Modifier = Modifier,
    minHeight: Dp = 0.dp,
    isOneLine: Boolean = false
) {
    val style = MaterialTheme.typography.bodyMedium
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        state,
        modifier.heightIn(min = minHeight).semantics { contentDescription = description },
        textStyle = style.copy(color = colors.onSurface),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        lineLimits = if (isOneLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
        cursorBrush = SolidColor(colors.primary),
        decorator = { field ->
            Box {
                if (state.text.isEmpty()) Text(hint, color = colors.onSurfaceVariant, style = style)
                field()
            }
        }
    )
}

/** Adds words that were spoken to the ones already there. */
fun TextFieldState.addWords(words: String) {
    val before = text.trimEnd()
    setTextAndPlaceCursorAtEnd(if (before.isEmpty()) words else "$before $words")
}
