package app.ripple.ui.parts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.ripple.core.Level
import app.ripple.ui.LocalLevelColors

/** A level's mark: full, half or empty, so that it can be told apart without its colour. */
@Composable
fun LevelMark(level: Level, modifier: Modifier = Modifier) {
    val colors = LocalLevelColors.current
    Canvas(modifier.size(9.dp)) {
        val outline = Stroke(1.5.dp.toPx())
        val radius = (size.minDimension - outline.width) / 2
        when (level) {
            Level.Fine -> drawCircle(colors.fine)

            Level.Meh -> {
                drawCircle(colors.meh, radius, style = outline)
                drawArc(colors.meh, startAngle = 90f, sweepAngle = 180f, useCenter = true)
            }

            Level.Bad -> drawCircle(colors.bad, radius, style = outline)
        }
    }
}
