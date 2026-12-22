package app.ripple.ui.parts

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * A small action: outlined, or green while [on]. Null when it is not something that can be on. A [guess] of the app's is
 * dashed.
 */
@Composable
fun ActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    on: Boolean? = null,
    guess: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { if (on != null) selected = on },
        shape = CircleShape,
        color = if (on == true) colors.primaryContainer else Color.Transparent,
        contentColor = if (on == true) colors.onPrimaryContainer else colors.onSurfaceVariant,
        border = if (on == true || guess) null else BorderStroke(1.dp, colors.outlineVariant)
    ) {
        ChipContent(label, icon, if (guess) Modifier.dashedPill(colors.outline) else Modifier)
    }
}

/** A label, such as a food's tag. Not something to tap. */
@Composable
fun TagChip(label: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, CircleShape, color = colors.surfaceVariant, contentColor = colors.onSurface) {
        ChipContent(label, icon = null)
    }
}

@Composable
private fun ChipContent(label: String, @DrawableRes icon: Int?, modifier: Modifier = Modifier) {
    Row(
        modifier.heightIn(min = 32.dp).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, Modifier.size(14.dp))
        Text(label, maxLines = 1, style = MaterialTheme.typography.bodySmall)
    }
}
