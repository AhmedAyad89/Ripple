package app.ripple.ui.overview

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A swipe to the right goes [onEarlier] and one to the left [onLater], as on a calendar. What is shown follows the
 * finger, and only lifting it decides: far enough or a flick moves on, and anything else goes back to where it was.
 * [content] says what is shown, so that what is next comes in from the side once it has loaded.
 */
@Composable
fun rememberSwipe(content: Any?, canGoLater: Boolean, onEarlier: () -> Unit, onLater: () -> Unit): Swipe {
    val scope = rememberCoroutineScope()
    val swipe = remember { Swipe(scope) }
    SideEffect {
        swipe.canGoLater = canGoLater
        swipe.onEarlier = onEarlier
        swipe.onLater = onLater
    }
    // Not a LaunchedEffect, which would come only after the new content was drawn in the old one's place.
    DisposableEffect(content) {
        swipe.arrive()
        onDispose {}
    }
    return swipe
}

class Swipe(private val scope: CoroutineScope) {
    var canGoLater = false
    var onEarlier = {}
    var onLater = {}

    /** How far what is shown is from its place. */
    var offset by mutableFloatStateOf(0f)
        private set

    /** The finger's own way. What it caught while still moving started from [caughtAt]. */
    private var way = 0f
    private var caughtAt = 0f
    private var isHeld = false

    /** How far aside the next content starts, or 0 when none is awaited. */
    private var awaited = 0f
    private var settling: Job? = null

    fun start() {
        settling?.cancel()
        isHeld = true
        way = 0f
        caughtAt = offset
    }

    fun dragBy(distance: Float) {
        way += distance
        // Nothing is later than now, so it only gives a little.
        offset = caughtAt + if (way < 0 && !canGoLater) way * GIVE else way
    }

    /** The finger was lifted at this [velocity]. A [flick] is at least so fast, both in pixels a second. */
    fun lift(velocity: Float, flick: Float, width: Int) {
        val moves = if (abs(velocity) >= flick) velocity.sign == way.sign else abs(way) > width * FAR_ENOUGH
        if (moves && way > 0) {
            awaited = -width.toFloat()
            onEarlier()
        } else if (moves && canGoLater) {
            awaited = width.toFloat()
            onLater()
        }
        settle()
    }

    /** To its place, also when nothing arrives. */
    fun settle() {
        isHeld = false
        settling?.cancel()
        settling = scope.launch {
            Animatable(offset).animateTo(0f) { offset = value }
            awaited = 0f
        }
    }

    fun arrive() {
        if (awaited == 0f) return
        offset += awaited
        caughtAt += awaited
        awaited = 0f
        if (!isHeld) settle()
    }
}

/** For the whole screen, so that a swipe also works below a short day. */
fun Modifier.takesSwipes(swipe: Swipe) = pointerInput(swipe) {
    awaitEachGesture {
        val velocity = VelocityTracker()
        val down = awaitFirstDown(requireUnconsumed = false)
        velocity.addPointerInputChange(down)
        var beyond = 0f
        val first = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
            change.consume()
            beyond = overSlop
        } ?: return@awaitEachGesture
        velocity.addPointerInputChange(first)
        swipe.start()
        swipe.dragBy(beyond)
        val isLifted = horizontalDrag(first.id) {
            velocity.addPointerInputChange(it)
            swipe.dragBy(it.positionChange().x)
            it.consume()
        }
        if (isLifted) {
            // Lifting counts too: after a pause the finger has no speed left.
            currentEvent.changes.find { it.changedToUpIgnoreConsumed() }?.let(velocity::addPointerInputChange)
            swipe.lift(velocity.calculateVelocity().x, FLICK.toPx(), size.width)
        } else {
            swipe.settle()
        }
    }
}

/** For what a swipe moves. */
fun Modifier.movesWith(swipe: Swipe) = graphicsLayer { translationX = swipe.offset }

/** Of the width. */
private const val FAR_ENOUGH = 0.3f
private const val GIVE = 0.2f

/** In a second. */
private val FLICK = 400.dp
