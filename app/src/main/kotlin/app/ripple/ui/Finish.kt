package app.ripple.ui

import android.util.Log
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Runs [job], which writes something down, to its end even if the screen is closed meanwhile. False when it failed, as
 * it does when the phone is full.
 */
suspend fun finish(job: suspend () -> Unit): Boolean = withContext(NonCancellable) {
    try {
        job()
        true
    } catch (e: Exception) {
        Log.e("Ripple", "Could not write", e)
        false
    }
}
