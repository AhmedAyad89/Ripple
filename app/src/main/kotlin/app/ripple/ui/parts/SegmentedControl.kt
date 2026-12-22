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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Picks one of a few [options]. With [selected] null, none is picked yet. A [mark] goes before the label. */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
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
            Row(
                Modifier
                    .weight(1f)
                    .clip(SegmentShape)
                    .then(if (isSelected) Modifier.background(colors.surface) else Modifier)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(option) }
                    .heightIn(min = 40.dp),
                Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                Alignment.CenterVertically
            ) {
                mark?.invoke(option)
                Text(
                    label(option),
                    color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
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
private val SegmentShape = RoundedCornerShape(10.dp)
