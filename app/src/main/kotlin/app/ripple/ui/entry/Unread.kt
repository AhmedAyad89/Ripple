package app.ripple.ui.entry

import androidx.annotation.StringRes
import app.ripple.R
import app.ripple.claude.KeyState
import app.ripple.work.CatchUpState
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

/** Why a saved entry has not been read yet, in the words its row says it with. */
enum class Unread(@param:StringRes val text: Int) {
    Soon(R.string.unread_soon),
    Reading(R.string.unread_reading),
    Offline(R.string.unread_offline),
    WillRetry(R.string.unread_will_retry),
    NoKey(R.string.unread_no_key),
    KeyRefused(R.string.unread_key_refused),
    OutOfCredit(R.string.unread_out_of_credit)
}

@OptIn(ExperimentalCoroutinesApi::class)
fun whyUnread(key: Flow<KeyState>, job: Flow<CatchUpState>): Flow<Unread> = combine(key, job) { keyState, jobState ->
    when (keyState) {
        KeyState.Missing -> Unread.NoKey

        KeyState.Refused -> Unread.KeyRefused

        KeyState.OutOfCredit -> Unread.OutOfCredit

        KeyState.Working -> when (jobState) {
            CatchUpState.Idle -> Unread.Soon
            CatchUpState.Reading -> Unread.Reading
            CatchUpState.WaitingForConnection -> Unread.Offline
            CatchUpState.WaitingToRetry -> Unread.WillRetry
        }
    }
}.distinctUntilChanged().transformLatest {
    // Every job waits for a moment before it starts, also with a connection. Only a longer wait means there is none.
    if (it == Unread.Offline) {
        emit(Unread.Soon)
        delay(2.seconds)
    }
    emit(it)
}
