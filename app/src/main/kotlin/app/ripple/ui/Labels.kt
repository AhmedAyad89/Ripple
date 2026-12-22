package app.ripple.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.ripple.R
import app.ripple.core.Axis
import app.ripple.core.DayLevel
import app.ripple.core.Level
import app.ripple.core.Portion
import app.ripple.core.Severity

// What the screens call the things that `core` names.

val Axis.label: Int
    @StringRes get() = when (this) {
        Axis.Overall -> R.string.axis_overall
        Axis.Gut -> R.string.axis_gut
        Axis.Sleep -> R.string.axis_sleep
        Axis.Energy -> R.string.axis_energy
    }

val Level.label: Int
    @StringRes get() = when (this) {
        Level.Fine -> R.string.level_fine
        Level.Meh -> R.string.level_meh
        Level.Bad -> R.string.level_bad
    }

val DayLevel?.label: Int
    @StringRes get() = this?.level?.label ?: R.string.level_unknown

/** For a screen reader, which can't see whether it is a guess. */
@Composable
fun DayLevel?.inWords(axis: Axis): String = stringResource(
    if (this?.isTapped == false) R.string.level_guessed else R.string.level_tapped,
    stringResource(axis.label).lowercase(),
    stringResource(label).lowercase()
)

val Portion.label: Int
    @StringRes get() = when (this) {
        Portion.Small -> R.string.portion_small
        Portion.Medium -> R.string.portion_medium
        Portion.Large -> R.string.portion_large
    }

val Severity.label: Int
    @StringRes get() = when (this) {
        Severity.Good -> R.string.severity_good
        Severity.Mild -> R.string.severity_mild
        Severity.Moderate -> R.string.severity_moderate
        Severity.Severe -> R.string.severity_severe
    }
