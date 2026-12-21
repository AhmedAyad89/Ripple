package app.ripple.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * A day as Ripple counts it: from 02:00 to 02:00 local time, so a late evening stays with the day it
 * belongs to. A separate type from [LocalDate] so that a calendar date can't be used by mistake.
 */
@JvmInline
value class RippleDay(val date: LocalDate) : Comparable<RippleDay> {
    override fun compareTo(other: RippleDay): Int = date.compareTo(other.date)

    override fun toString(): String = date.toString()

    companion object {
        private const val START_HOUR = 2L

        /** The day [instant] falls in, using the [offset] that was in force where it was logged. */
        fun of(instant: Instant, offset: ZoneOffset): RippleDay =
            RippleDay(instant.atOffset(offset).minusHours(START_HOUR).toLocalDate())
    }
}
