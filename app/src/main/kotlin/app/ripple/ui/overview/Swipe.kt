package app.ripple.ui.overview

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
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
    LaunchedEffect(content) { swipe.arrive() }
    return swipe
}

class Swipe(private val scope: CoroutineScope) {
    var canGoLater = false
    var onEarlier = {}
    var onLater = {}

    /** How far what is shown is from its place. */
    val offset = Animatable(0f)

    /** The finger's way, which [offset] follows. */
    private var way = 0f

    /** The side the next content comes in from, times the width, or 0 when none is awaited. */
    private var awaited = 0f

    fun start() {
        way = offset.value
    }

    fun dragBy(distance: Float) {
        way += distance
        // Nothing is later than now, so it only gives a little.
        val shown = if (way < 0 && !canGoLater) way * GIVE else way
        scope.launch { offset.snapTo(shown) }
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
        goBack()
    }

    /** Should nothing arrive, it must not stay aside. */
    fun goBack() {
        scope.launch {
            offset.animateTo(0f)
            awaited = 0f
        }
    }

    suspend fun arrive() {
        val from = awaited
        if (from == 0f) return
        awaited = 0f
        offset.snapTo(offset.value + from)
        offset.animateTo(0f)
    }
}

/** For the whole screen, so that a swipe also works below a short day. */
fun Modifier.takesSwipes(swipe: Swipe) = pointerInput(swipe) {
    val velocity = VelocityTracker()
    detectHorizontalDragGestures(
        onDragStart = {
            velocity.resetTracking()
            swipe.start()
        },
        onDragCancel = swipe::goBack,
        onDragEnd = { swipe.lift(velocity.calculateVelocity().x, FLICK.toPx(), size.width) },
        onHorizontalDrag = { change, distance ->
            velocity.addPointerInputChange(change)
            change.consume()
            swipe.dragBy(distance)
        }
    )
}

/** For what a swipe moves. */
fun Modifier.movesWith(swipe: Swipe) = graphicsLayer { translationX = swipe.offset.value }

/** Of the width. */
private const val FAR_ENOUGH = 0.3f
private const val GIVE = 0.2f

/** In a second. */
private val FLICK = 400.dp
