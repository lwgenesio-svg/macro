package com.solsrng.autofisher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class TapAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** Executa um passo (T/S/H). Chama [done] quando o gesto termina ou é cancelado. */
    fun perform(s: Step, w: Int, h: Int, done: (() -> Unit)?): Boolean {
        val path = Path().apply {
            moveTo(s.x1 * w, s.y1 * h)
            if (s.type == 'S') lineTo(s.x2 * w, s.y2 * h)
        }
        val dur = if (s.type == 'T') 60L else s.dur.coerceIn(50L, 60000L)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, dur))
            .build()
        val cb = if (done == null) null else object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { done() }
            override fun onCancelled(gestureDescription: GestureDescription?) { done() }
        }
        return dispatchGesture(gesture, cb, null)
    }

    companion object {
        var instance: TapAccessibilityService? = null
    }

    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
}
