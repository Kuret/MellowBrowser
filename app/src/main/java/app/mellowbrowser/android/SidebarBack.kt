package app.mellowbrowser.android

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.abs

/**
 * Some quick system swipes, including on One UI, only deliver a final Back.
 * Use a recent, system-cancelled edge touch once. A tap, scroll or second finger invalidates it.
 */
internal class EdgeTouches {
    private var right: Boolean? = null
    private var cancelledAt: Long? = null
    private var startX = 0f
    private var startY = 0f

    fun clear() {
        right = null
        cancelledAt = null
    }

    fun down(x: Float, y: Float, width: Int, leftZone: Float, rightZone: Float) {
        clear()
        startX = x
        startY = y
        right = when {
            x !in 0f..width.toFloat() || width <= 0 -> null
            x < leftZone -> false
            x > width - rightZone -> true
            else -> null
        }
    }

    fun move(x: Float, y: Float, slop: Float) {
        val travel = (x - startX) * if (right ?: return) -1 else 1
        val vertical = abs(y - startY)
        if (travel < -slop || vertical > slop && vertical > travel) clear()
    }

    fun cancelled(time: Long) { cancelledAt = time }

    fun take(time: Long): Boolean? {
        val side = right?.takeIf { cancelledAt?.let { time - it in 0..1_200 } == true }
        clear()
        return side
    }

    fun observe(view: View, event: MotionEvent) {
        if (event.pointerCount != 1 || event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) return clear()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val insets = ViewCompat.getRootWindowInsets(view)?.getInsets(WindowInsetsCompat.Type.systemGestures())
                val minimum = 24 * view.resources.displayMetrics.density
                down(event.x, event.y, view.width, maxOf(minimum, insets?.left?.toFloat() ?: 0f),
                    maxOf(minimum, insets?.right?.toFloat() ?: 0f))
            }
            MotionEvent.ACTION_MOVE -> if (right != null) {
                move(event.x, event.y, ViewConfiguration.get(view.context).scaledTouchSlop.toFloat())
            }
            MotionEvent.ACTION_CANCEL -> if (event.eventTime - event.downTime <= ViewConfiguration.getLongPressTimeout()) {
                cancelled(event.eventTime)
            } else clear()
            else -> clear()
        }
    }
}

/** Edge swipes reveal the sidebar or navigate the page. A Back key still uses the normal dispatcher. */
@Composable
internal fun SidebarBack(model: BrowserModel, motion: SidebarMotion) {
    val activity = LocalActivity.current as MainActivity
    DisposableEffect(activity, model, motion, model.prefs.controls.edgeSide) {
        val dispatcher = activity.onBackPressedDispatcher
        val touches = EdgeTouches()
        activity.edgeTouches = touches
        val callback = object : OnBackPressedCallback(true) {
            private var started = false
            private var fromRight: Boolean? = null

            override fun handleOnBackStarted(backEvent: BackEventCompat) {
                started = true
                touches.clear()
                fromRight = null
                handleOnBackProgressed(backEvent)
            }

            override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                // Android 15 also sends EDGE_LEFT at (0, 0) for a Back key. Wait for a real
                // touch position before claiming a side, even if it arrives after the start.
                if (fromRight == null) {
                    if (backEvent.touchX == 0f && backEvent.touchY == 0f) return
                    val right = when (backEvent.swipeEdge) {
                        BackEventCompat.EDGE_LEFT -> false
                        BackEventCompat.EDGE_RIGHT -> true
                        else -> return
                    }
                    if (!model.acceptsSidebarEdge(right)) return
                    fromRight = right
                }
                if (!model.drawer) fromRight?.let { motion.preview(it, backEvent.progress, predictive = true) }
            }

            override fun handleOnBackCancelled() {
                started = false
                fromRight = null
                touches.clear()
                motion.clear(predictive = true)
            }

            override fun handleOnBackPressed() {
                val right = if (started) fromRight else touches.take(SystemClock.uptimeMillis())
                handleOnBackCancelled()
                if (right != null && model.acceptsSidebarEdge(right)) {
                    model.commitSidebarEdge(right)
                } else {
                    // AndroidX ignores a second dispatch while completing the current gesture.
                    // Defer one main-loop turn so history and the regular system Back action still run.
                    activity.window.decorView.post {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            isEnabled = false
                            try { dispatcher.onBackPressed() } finally { isEnabled = true }
                        }
                    }
                }
            }
        }
        dispatcher.addCallback(activity, callback)
        onDispose {
            callback.remove()
            callback.handleOnBackCancelled()
            activity.edgeTouches = null
        }
    }
}
