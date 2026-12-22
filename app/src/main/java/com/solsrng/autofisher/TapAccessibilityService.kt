package com.solsrng.autofisher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class TapAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** Executa um passo (T/H/S/M). Chama [done] quando o gesto termina ou é cancelado. */
    fun perform(s: Step, w: Int, h: Int, done: (() -> Unit)?): Boolean {
        if (s.type == 'M') return move(s, w, h, done)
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

    /** Anda arrastando o analógico para W/A/S/D e segurando pelo tempo do passo. */
    private fun move(s: Step, w: Int, h: Int, done: (() -> Unit)?): Boolean {
        val cx = Macro.joyX(this) * w
        val cy = Macro.joyY(this) * h
        val r = Macro.joyR(this) * h
        var dx = 0f
        var dy = 0f
        when (s.x1.toInt()) {
            0 -> dy = -r
            1 -> dx = -r
            2 -> dy = r
            else -> dx = r
        }
        val ex = cx + dx
        val ey = cy + dy
        val p1 = Path().apply { moveTo(cx, cy); lineTo(ex, ey) }
        val st1 = GestureDescription.StrokeDescription(p1, 0, 90, true)
        val g1 = GestureDescription.Builder().addStroke(st1).build()
        return dispatchGesture(g1, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                val p2 = Path().apply { moveTo(ex, ey) }
                val st2 = st1.continueStroke(p2, 0, s.dur.coerceIn(100L, 30000L), false)
                val g2 = GestureDescription.Builder().addStroke(st2).build()
                val ok2 = dispatchGesture(g2, object : GestureResultCallback() {
                    override fun onCompleted(gd: GestureDescription?) { done?.invoke() }
                    override fun onCancelled(gd: GestureDescription?) { done?.invoke() }
                }, null)
                if (!ok2) done?.invoke()
            }
            override fun onCancelled(gestureDescription: GestureDescription?) { done?.invoke() }
        }, null)
    }

    companion object {
        var instance: TapAccessibilityService? = null
    }

    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
}
