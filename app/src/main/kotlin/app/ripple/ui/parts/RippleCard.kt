package app.ripple.ui.parts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.ripple.ui.cardShadow

/** The surface everything on a screen sits on. A card that holds [EntryRow]s takes [CardOfRows] as its padding. */
@Composable
fun RippleCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.medium
    // A Surface rather than a background, so that text inside gets the right ink in the dark too.
    Surface(modifier.fillMaxWidth().cardShadow(shape), shape) {
        Column(Modifier.padding(padding), content = content)
    }
}

/** Rows bring their own side padding, so that a press lights up the full width of the card. */
val CardOfRows = PaddingValues(vertical = 2.dp)
