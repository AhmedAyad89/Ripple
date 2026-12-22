package app.ripple.ui.overview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ripple.core.BristolForm
import app.ripple.core.Severity

// What the week, the month and the day are drawn with.

/** The names of the lanes stand left of the drawing. */
val LaneNames = 68.dp

/** A part of a card, with a [note] on how to read it. */
@Composable
fun SectionTitle(title: String, note: String? = null, isFirst: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    if (!isFirst) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = colors.outlineVariant)
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.SpaceBetween, Alignment.Bottom) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge)
        if (note != null) Text(note, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

/** One row of a drawing. */
@Composable
fun Lane(name: String, height: Dp, draw: DrawScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            Modifier.width(LaneNames),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            style = MaterialTheme.typography.labelSmall
        )
        Canvas(Modifier.weight(1f).height(height), draw)
    }
}

/** Standing on the bottom, with its data end rounded. */
fun DrawScope.bar(x: Float, top: Float, bottom: Float, width: Dp, color: Color) = drawRoundRect(
    color,
    Offset(x - width.toPx() / 2, top),
    Size(width.toPx(), bottom - top),
    CornerRadius(minOf(3.dp, width / 2).toPx())
)

/** A symptom: the stronger, the taller. Stands on the lane's bottom. */
fun DrawScope.tick(x: Float, severity: Severity, color: Color) {
    val height = size.height * severity.strength / 3
    bar(x, size.height - height, size.height, 4.dp, color)
}

/** A bowel movement: a dot, or a ring when it was off form. */
fun DrawScope.movement(at: Offset, form: BristolForm, radius: Dp, color: Color) = if (form.isOff) {
    val line = 1.4.dp.toPx()
    drawCircle(color, radius.toPx() - line / 2, at, style = Stroke(line))
} else {
    drawCircle(color, radius.toPx(), at)
}

/** Text with its middle at [x]. */
fun DrawScope.words(text: TextLayoutResult, x: Float, top: Float, color: Color) =
    drawText(text, color, Offset(x - text.size.width / 2f, top))

/** Names a [height] in the lane, to the left of it. */
fun DrawScope.nameBeside(text: TextLayoutResult, height: Float, color: Color) =
    drawText(text, color, Offset(-text.size.width - 6.dp.toPx(), height - text.size.height / 2f))
