package app.ripple.ui.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ripple.core.RippleDay

/**
 * Lies over a whole card and takes the taps: a column for each of [starts], which is a day or the first of a week. Those
 * after [last] can't be opened. [inWords] is what a screen reader says of one, by its place.
 */
@Composable
fun Columns(
    starts: List<RippleDay>,
    last: RippleDay,
    onOpen: (RippleDay) -> Unit,
    inWords: @Composable (Int) -> String,
    modifier: Modifier
) {
    Row(modifier) {
        starts.forEachIndexed { index, start ->
            val words = inWords(index)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(ColumnShape)
                    .clickable(enabled = start <= last) { onOpen(start) }
                    .semantics { contentDescription = words }
            )
        }
    }
}

private val ColumnShape = RoundedCornerShape(6.dp)
