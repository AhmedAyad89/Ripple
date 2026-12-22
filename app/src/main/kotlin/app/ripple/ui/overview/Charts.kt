package app.ripple.ui.overview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.BristolForm
import app.ripple.core.GlucoseDay
import app.ripple.core.Severity
import app.ripple.ui.parts.bar
import app.ripple.ui.parts.nameBeside
import java.util.Locale

// What the week, the month and the day are drawn with, besides the lanes in `ui/parts`.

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

/**
 * Where each of [count] dots stands around the middle of its day, in steps: in the order they came, in rows of at most
 * [perRow].
 */
fun placesAround(count: Int, perRow: Int): List<Offset> = (0 until count).chunked(perRow).let { rows ->
    rows.flatMapIndexed { y, row ->
        row.indices.map { x -> Offset(x - (row.size - 1) / 2f, y - (rows.size - 1) / 2f) }
    }
}

/** What the glucose drawing reaches from and to, in mmol/L: far enough for all [values], and never less than 3 to 10. */
fun glucoseScale(values: List<Float>): ClosedFloatingPointRange<Float> =
    minOf(3f, values.minOrNull() ?: 3f)..maxOf(10f, values.maxOrNull() ?: 10f)

fun DrawScope.heightOf(mmol: Float, scale: ClosedFloatingPointRange<Float>): Float =
    size.height * (1 - (mmol.coerceIn(scale) - scale.start) / (scale.endInclusive - scale.start))

/** For a screen reader. */
@Composable
fun GlucoseDay.inWords(): String = stringResource(R.string.glucose_mean, "%.1f".format(Locale.ROOT, mean))

/** From 3.9 to 7.8 mmol/L, named at both ends. */
fun DrawScope.glucoseTarget(
    scale: ClosedFloatingPointRange<Float>,
    measurer: TextMeasurer,
    style: TextStyle,
    band: Color,
    ink: Color
) {
    val top = heightOf(7.8f, scale)
    val bottom = heightOf(3.9f, scale)
    drawRect(band, Offset(0f, top), Size(size.width, bottom - top))
    nameBeside(measurer.measure("7.8", style), top, ink)
    nameBeside(measurer.measure("3.9", style), bottom, ink)
}
