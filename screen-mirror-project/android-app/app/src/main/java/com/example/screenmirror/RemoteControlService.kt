package com.example.screenmirror

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

/**
 * This service runs in the background and lets the laptop remotely control
 * the phone — simulating taps, swipes, and hardware buttons.
 *
 * Must be enabled once by the user:
 *   Settings → Accessibility → ScreenCast → turn ON
 */
class RemoteControlService : AccessibilityService() {

    companion object {
        /** Static reference so ScreenCaptureService can call it directly. */
        var instance: RemoteControlService? = null
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    // ── Gestures ─────────────────────────────────────────────────────────────

    /**
     * Tap at normalized coordinates (0..1) relative to screen size.
     * The laptop sends values in 0–1 range so they work on any phone resolution.
     */
    fun executeTap(normX: Float, normY: Float) {
        val w = resources.displayMetrics.widthPixels.toFloat()
        val h = resources.displayMetrics.heightPixels.toFloat()
        val path = Path().apply { moveTo(normX * w, normY * h) }
        dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
                .build(),
            null, null
        )
    }

    /**
     * Swipe from (x1,y1) to (x2,y2), all normalized 0..1.
     */
    fun executeSwipe(normX1: Float, normY1: Float, normX2: Float, normY2: Float) {
        val w = resources.displayMetrics.widthPixels.toFloat()
        val h = resources.displayMetrics.heightPixels.toFloat()
        val path = Path().apply {
            moveTo(normX1 * w, normY1 * h)
            lineTo(normX2 * w, normY2 * h)
        }
        dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 300))
                .build(),
            null, null
        )
    }

    // ── Hardware buttons ──────────────────────────────────────────────────────

    fun pressBack()    = performGlobalAction(GLOBAL_ACTION_BACK)
    fun pressHome()    = performGlobalAction(GLOBAL_ACTION_HOME)
    fun pressRecents() = performGlobalAction(GLOBAL_ACTION_RECENTS)

    // Required overrides
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
