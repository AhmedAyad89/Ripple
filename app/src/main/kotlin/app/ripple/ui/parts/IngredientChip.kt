package app.ripple.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.Ingredient

/**
 * One ingredient. What the user said or a photo shows is solid and can be removed. A guess is dashed until a tap on it
 * confirms it. A removed one is struck through, and a tap puts it back.
 */
@Composable
fun IngredientChip(ingredient: Ingredient, onHas: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val name = ingredient.name
    val solid = !ingredient.maybe && !ingredient.removed
    Row(
        modifier
            .clip(CircleShape)
            .then(if (solid) Modifier.background(colors.surfaceVariant) else Modifier.dashedPill(colors.outline))
            .then(
                when {
                    ingredient.removed ->
                        Modifier.clickable(
                            onClickLabel = stringResource(R.string.put_back_ingredient, name),
                            onClick = onHas
                        )

                    ingredient.maybe ->
                        Modifier.clickable(
                            onClickLabel = stringResource(R.string.confirm_ingredient, name),
                            onClick = onHas
                        )

                    else -> Modifier
                }
            )
            .heightIn(min = 36.dp)
            .padding(start = 12.dp, end = if (ingredient.removed) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            name,
            // A long name wraps, so that it leaves room for what comes after it.
            Modifier.weight(1f, fill = false).padding(vertical = 8.dp),
            color = if (ingredient.removed) colors.onSurfaceVariant else colors.onSurface,
            textDecoration = if (ingredient.removed) TextDecoration.LineThrough else null,
            style = MaterialTheme.typography.labelLarge
        )
        if (ingredient.maybe && !ingredient.removed) {
            Text(
                stringResource(R.string.maybe),
                Modifier.padding(start = 4.dp),
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (!ingredient.removed) {
            IconAction(
                R.drawable.ic_close,
                stringResource(R.string.remove_ingredient, name),
                onRemove,
                Modifier.size(36.dp),
                iconSize = 14.dp
            )
        }
    }
}

/** The outline of something the app is only guessing. */
fun Modifier.dashedPill(color: Color) = drawBehind {
    val stroke = 1.dp.toPx()
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
    inset(stroke / 2) {
        drawRoundRect(
            color,
            cornerRadius = CornerRadius(size.height / 2),
            style = Stroke(stroke, pathEffect = dash)
        )
    }
}
