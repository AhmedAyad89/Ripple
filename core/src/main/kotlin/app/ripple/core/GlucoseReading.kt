package app.ripple.core

import java.time.OffsetDateTime

/** What a glucose sensor measured. Kept in mg/dL, as it comes, and shown in mmol/L. */
data class GlucoseReading(val at: OffsetDateTime, val mgdl: Int) {
    val mmol: Float get() = mmolOf(mgdl.toDouble())
}

/** All of a day's readings in short, in mmol/L. */
data class GlucoseDay(val lowest: Float, val highest: Float, val mean: Float)

fun mmolOf(mgdl: Double): Float = (mgdl / 18.016).toFloat()
