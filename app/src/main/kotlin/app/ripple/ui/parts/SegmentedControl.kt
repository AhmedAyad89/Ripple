package app.ripple.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Picks one of a few [options]. With [selected] null, none is picked yet, and the app's own [guess] may have a dashed
 * edge. A [mark] goes before the label.
 */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    guess: T? = null,
    mark: (@Composable (T) -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelLarge
    Row(
        modifier
            .fillMaxWidth()
            .background(colors.surfaceVariant, MaterialTheme.shapes.small)
            .padding(2.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val isGuess = selected == null && option == guess
            Row(
                Modifier
                    .weight(1f)
                    .clip(SegmentShape)
                    .then(if (isSelected) Modifier.background(colors.surface) else Modifier)
                    .then(if (isGuess) Modifier.dashedEdge(colors.onSurfaceVariant) else Modifier)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(option) }
                    .heightIn(min = 40.dp),
                Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                Alignment.CenterVertically
            ) {
                mark?.invoke(option)
                Text(
                    label(option),
                    color = if (isSelected || isGuess) colors.onSurface else colors.onSurfaceVariant,
                    // Four of them have to fit beside each other on a narrow phone, with its font at twice the size too.
                    autoSize = TextAutoSize.StepBased(minFontSize = 4.5.sp, maxFontSize = style.fontSize),
                    softWrap = false,
                    maxLines = 1,
                    style = style
                )
            }
        }
    }
}

// 2 inside a 12 corner.
private val SegmentCorner = 10.dp
private val SegmentShape = RoundedCornerShape(SegmentCorner)

private fun Modifier.dashedEdge(color: Color) = drawBehind {
    val line = 1.dp.toPx()
    val dash = 3.dp.toPx()
    drawRoundRect(
        color,
        Offset(line / 2, line / 2),
        Size(size.width - line, size.height - line),
        CornerRadius(SegmentCorner.toPx() - line / 2),
        Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
    )
}
