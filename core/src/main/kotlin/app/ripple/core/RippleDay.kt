package app.ripple.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * A day as Ripple counts it: from 02:00 to 02:00 local time, so a late evening stays with the day it
 * belongs to. A separate type from [LocalDate] so that a calendar date can't be used by mistake.
 */
@JvmInline
value class RippleDay(val date: LocalDate) : Comparable<RippleDay> {
    override fun compareTo(other: RippleDay): Int = date.compareTo(other.date)

    override fun toString(): String = date.toString()

    operator fun plus(days: Int): RippleDay = RippleDay(date.plusDays(days.toLong()))

    operator fun minus(days: Int): RippleDay = this + -days

    companion object {
        private const val START_HOUR = 2L

        /** Before there was anything to look back on. */
        val FIRST = RippleDay(LocalDate.of(2024, 1, 1))

        /** The day [instant] falls in, using the [offset] that was in force where it was logged. */
        fun of(instant: Instant, offset: ZoneOffset): RippleDay =
            RippleDay(instant.atOffset(offset).minusHours(START_HOUR).toLocalDate())

        fun of(time: OffsetDateTime): RippleDay = of(time.toInstant(), time.offset)

        /**
         * [time] on the same day as [around], which is what someone means who sets only the hour and minute. If that is
         * still to come at [now], they mean the day before.
         */
        fun timeNear(around: OffsetDateTime, time: LocalTime, now: Instant): OffsetDateTime {
            val day = of(around).date
            val date = if (time.hour < START_HOUR) day.plusDays(1) else day
            val at = date.atTime(time).atOffset(around.offset)
            return if (at.toInstant() > now) at.minusDays(1) else at
        }
    }
}
