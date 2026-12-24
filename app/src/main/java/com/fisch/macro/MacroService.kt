package com.fisch.macro
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.*
import kotlin.math.abs

class MacroService : AccessibilityService() {
    // AJUSTE AQUI se a sua vara/skin usar outras cores
    private val fishColor = intArrayOf(67, 75, 91)
    private val barColor = intArrayOf(241, 241, 241)
    private val tolerance = 14

    private val thread = HandlerThread("macro").apply { start() }
    private val worker by lazy { Handler(thread.looper) }
    private var running = false
    private var points = mutableListOf<PointF>()   // lançar, barra esquerda, barra direita
    private var wantHold = false
    private var holding = false
    private var stroke: StrokeDescription? = null
    private var lastSeen = 0L
    private var lastAction = 0L

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onServiceConnected() {
        val box = LinearLayout(this)
        val start = Button(this).apply { text = "▶" }
        val calib = Button(this).apply { text = "Calibrar" }
        box.addView(start); box.addView(calib)
        window().addView(box, params(-2, -2).apply { gravity = Gravity.TOP or Gravity.START })
        start.setOnClickListener {
            if (points.size < 3 || CaptureService.instance == null) {
                toast("Permita a captura e calibre primeiro"); return@setOnClickListener
            }
            running = !running
            start.text = if (running) "■" else "▶"
            worker.post { if (running) { lastSeen = 0; lastAction = 0; loop() } else wantHold = false }
        }
        calib.setOnClickListener { if (!running) calibrate() }
    }

    private fun window() = getSystemService(WindowManager::class.java)
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
        if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = 3
    }

    private fun calibrate() {
        points.clear()
        val names = listOf("o ponto para LANÇAR", "a ponta ESQUERDA da barra de pesca", "a ponta DIREITA da barra")
        val v = View(this).apply { setBackgroundColor(0x44000000) }
        toast("Toque em " + names[0])
        v.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                points.add(PointF(e.rawX, e.rawY))
                if (points.size == 3) { window().removeView(v); toast("Calibrado") }
                else toast("Toque em " + names[points.size])
            }
            true
        }
        window().addView(v, params(-1, -1))
    }

    private fun matches(c: IntArray, t: IntArray) = (0..2).all { abs(c[it] - t[it]) <= tolerance }

    private fun loop() {
        if (!running) return
        val f = CaptureService.instance?.frame()
        if (f != null) step(f)
        worker.postDelayed({ loop() }, 30)
    }

    private fun step(f: Frame) {
        val now = SystemClock.uptimeMillis()
        val y = ((points[1].y + points[2].y) / 2).toInt()
        val xs = points[1].x.toInt()..points[2].x.toInt()
        val fish = xs.filter { matches(f.rgb(it, y), fishColor) }
        val bar = xs.filter { matches(f.rgb(it, y), barColor) }
        if (fish.isNotEmpty() && bar.size > 5) {          // minigame
            lastSeen = now
            hold(fish.average() > bar.average())
            return
        }
        hold(false)
        if (holding || now - lastSeen < 2500) return
        if (now - lastAction > 15000) {                   // lançar
            lastAction = now
            tap(points[0].x, points[0].y, 900)
        } else if (now - lastAction > 2000) findShake(f)?.let { tap(it.x, it.y, 40) }
    }

    // Experimental: procura o texto branco "SHAKE" no centro da tela
    private var lastShake = 0L
    private fun findShake(f: Frame): PointF? {
        if (SystemClock.uptimeMillis() - lastShake < 600) return null
        val cell = f.h / 12
        var best: PointF? = null
        var score = 12
        for (cy in f.h / 5 until f.h * 3 / 4 step cell) for (cx in f.w / 5 until f.w * 4 / 5 step cell) {
            var white = 0; var dark = 0
            for (py in cy until cy + cell step 6) for (px in cx until cx + cell step 6) {
                val c = f.rgb(px, py)
                if (c.all { it > 240 }) white++ else if (c.all { it < 70 }) dark++
            }
            if (white > score && dark > white) { score = white; best = PointF(cx + cell / 2f, cy + cell / 2f) }
        }
        if (best != null) lastShake = SystemClock.uptimeMillis()
        return best
    }

    private fun path(x: Float, y: Float) = Path().apply { moveTo(x, y) }
    private fun tap(x: Float, y: Float, ms: Long) {
        dispatchGesture(GestureDescription.Builder().addStroke(StrokeDescription(path(x, y), 0, ms)).build(), null, null)
    }

    private fun hold(h: Boolean) {
        wantHold = h
        if (h && !holding) pump()
    }

    private fun pump() {
        val p = path(points[0].x, points[0].y)
        val s = stroke?.continueStroke(p, 0, 40, wantHold) ?: StrokeDescription(p, 0, 40, true)
        holding = true
        val ok = dispatchGesture(GestureDescription.Builder().addStroke(s).build(), object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) {
                stroke = if (s.willContinue()) s else null
                if (stroke != null) pump() else holding = false
            }
            override fun onCancelled(g: GestureDescription?) { stroke = null; holding = false }
        }, worker)
        if (!ok) { stroke = null; holding = false }
    }

    override fun onDestroy() { running = false; thread.quitSafely() }
}
