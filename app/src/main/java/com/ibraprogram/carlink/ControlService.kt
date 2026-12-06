package com.ibraprogram.carlink

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Performs the touches and buttons pressed on the car screen on the phone.
 * Only used for gestures; it never reads screen content.
 */
class ControlService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private val points = ArrayList<FloatArray>()
    private var downTime = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun onKey(key: Int) {
        main.post {
            when (key) {
                Proto.KEY_BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
                Proto.KEY_HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
                Proto.KEY_RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            }
        }
    }

    /** Collects a stroke and replays it as one gesture when the finger is lifted. */
    fun onTouch(action: Int, x: Float, y: Float) {
        main.post {
            when (action) {
                Proto.TOUCH_DOWN -> {
                    points.clear()
                    points.add(floatArrayOf(x, y))
                    downTime = SystemClock.uptimeMillis()
                }
                Proto.TOUCH_MOVE -> if (points.isNotEmpty()) {
                    val last = points.last()
                    if (Math.hypot((x - last[0]).toDouble(), (y - last[1]).toDouble()) > 6) points.add(floatArrayOf(x, y))
                }
                Proto.TOUCH_UP -> if (points.isNotEmpty()) {
                    points.add(floatArrayOf(x, y))
                    dispatch(SystemClock.uptimeMillis() - downTime)
                    points.clear()
                }
            }
        }
    }

    private fun dispatch(heldMs: Long) {
        val first = points.first()
        var maxDist = 0.0
        for (p in points) maxDist = maxOf(maxDist, Math.hypot((p[0] - first[0]).toDouble(), (p[1] - first[1]).toDouble()))

        val path = Path().apply { moveTo(first[0].coerceAtLeast(0f), first[1].coerceAtLeast(0f)) }
        val duration: Long
        if (maxDist < 24) {
            // tap or long press
            duration = if (heldMs >= 450) heldMs.coerceAtMost(3000) else 40
        } else {
            for (i in 1 until points.size) path.lineTo(points[i][0].coerceAtLeast(0f), points[i][1].coerceAtLeast(0f))
            duration = heldMs.coerceIn(60, 2500)
        }
        try {
            val g = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
                .build()
            dispatchGesture(g, null, null)
        } catch (_: Exception) {
        }
    }

    companion object {
        @Volatile var instance: ControlService? = null

        fun isEnabled(c: Context): Boolean {
            if (instance != null) return true
            val list = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return list.contains(c.packageName + "/")
        }
    }
}
