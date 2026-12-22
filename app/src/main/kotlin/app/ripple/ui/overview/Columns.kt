package app.ripple.ui.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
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
    picked: RippleDay?,
    onPick: (RippleDay?) -> Unit,
    onOpen: (RippleDay) -> Unit,
    inWords: @Composable (Int) -> String,
    modifier: Modifier
) {
    val open by rememberUpdatedState(onOpen)
    val pick by rememberUpdatedState(onPick)
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    Row(
        modifier.pointerInput(starts, last) {
            fun columnAt(x: Float): RippleDay {
                val index = (x / size.width * starts.size).toInt().coerceIn(starts.indices)
                return minOf(starts[index], last)
            }
            // Kept here too, since the finger can lift before [picked] has come round.
            var under = last
            fun slideTo(x: Float) {
                under = columnAt(x)
                pick(under)
            }
            detectHorizontalDragGestures(
                onDragStart = { slideTo(it.x) },
                onDragCancel = { pick(null) },
                onDragEnd = {
                    pick(null)
                    open(under)
                },
                onHorizontalDrag = { change, _ ->
                    change.consume()
                    slideTo(change.position.x)
                }
            )
        }
    ) {
        starts.forEachIndexed { index, start ->
            val words = inWords(index)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(ColumnShape)
                    .then(if (start == picked) Modifier.background(highlight) else Modifier)
                    .clickable(enabled = start <= last) { onOpen(start) }
                    .semantics { contentDescription = words }
            )
        }
    }
}

private val ColumnShape = RoundedCornerShape(6.dp)
