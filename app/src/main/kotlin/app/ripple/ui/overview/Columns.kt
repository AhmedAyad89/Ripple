package app.ripple.ui.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ripple.core.RippleDay

/**
 * Lies over a whole card and takes the taps: a column for each of [starts], which is a day or the first of a week. Those
 * after [last] can't be picked, and [picked] is marked, if
 * a tap [canMark] at all. [inWords] is what a screen reader says of one, by its place.
 */
@Composable
fun Columns(
    starts: List<RippleDay>,
    last: RippleDay,
    picked: RippleDay?,
    canMark: Boolean,
    onPick: (RippleDay) -> Unit,
    inWords: @Composable (Int) -> String,
    modifier: Modifier
) {
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    Row(modifier) {
        starts.forEachIndexed { index, start ->
            val words = inWords(index)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(ColumnShape)
                    .then(if (start == picked) Modifier.background(highlight) else Modifier)
                    .clickable(enabled = start <= last) { onPick(start) }
                    .semantics {
                        contentDescription = words
                        if (canMark) selected = start == picked
                    }
            )
        }
    }
}

private val ColumnShape = RoundedCornerShape(6.dp)
