package com.fisch.macro
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.abs

class MacroService : AccessibilityService() {
    // AJUSTE AQUI se a sua vara/skin usar outras cores
    private var fishColor = intArrayOf(67, 75, 91)
    private var barColor = intArrayOf(241, 241, 241)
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
        load()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(16, 8, 16, 12)
            background = GradientDrawable().apply { setColor(0xE60B3D5C.toInt()); cornerRadius = 32f }
        }
        val title = TextView(this).apply { text = "⠿ Parado"; setTextColor(-1); setPadding(8, 12, 8, 12) }
        label = title
        val start = Button(this).apply { text = "▶" }
        val calib = Button(this).apply { text = "Calibrar" }
        box.addView(title); box.addView(start); box.addView(calib)
        val lp = params(-2, -2).apply { gravity = Gravity.TOP or Gravity.START; y = 80 }
        window().addView(box, lp)
        var dx = 0f; var dy = 0f
        title.setOnTouchListener { _, e ->   // arrastar
            if (e.action == MotionEvent.ACTION_DOWN) { dx = e.rawX - lp.x; dy = e.rawY - lp.y }
            if (e.action == MotionEvent.ACTION_MOVE) {
                lp.x = (e.rawX - dx).toInt(); lp.y = (e.rawY - dy).toInt(); window().updateViewLayout(box, lp)
            }
            true
        }
        start.setOnClickListener {
            if (points.size < 3 || CaptureService.instance == null) {
                toast("Permita a captura e calibre primeiro"); return@setOnClickListener
            }
            running = !running
            start.text = if (running) "■" else "▶"
            if (!running) title.text = "⠿ Parado"
            worker.post { if (running) { lastSeen = 0; lastAction = 0; loop() } else wantHold = false }
        }
        calib.setOnClickListener { if (!running) calibrate() }
    }

    private var label: TextView? = null
    private fun status(t: String) { label?.post { if (running) label?.text = "⠿ $t" } }
    private fun window() = getSystemService(WindowManager::class.java)
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
        if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = 3
    }

    private fun calibrate() {
        val shot = CaptureService.instance?.frame() ?: return toast("Permita a captura primeiro")
        points.clear()
        val names = listOf("o botão de LANÇAR", "a ponta ESQUERDA da barra", "a ponta DIREITA da barra",
            "o PEIXE (risco fino)", "a sua BARRA (longe do peixe)")
        val v = ImageView(this).apply { setImageBitmap(shot.bitmap()); scaleType = ImageView.ScaleType.FIT_XY }
        toast("Toque em " + names[0])
        v.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                points.add(PointF(e.rawX, e.rawY))
                if (points.size < 5) toast("Toque em " + names[points.size])
                else {
                    val x = points[3].x.toInt(); val y = points[3].y.toInt()
                    val base = shot.rgb(x - 30, y)
                    fishColor = (x - 20..x + 20).map { shot.rgb(it, y) }
                        .maxByOrNull { c -> (0..2).sumOf { abs(c[it] - base[it]) } }!!
                    barColor = shot.rgb(points[4].x.toInt(), points[4].y.toInt())
                    save(); window().removeView(v); toast("Calibrado e salvo")
                }
            }
            true
        }
        window().addView(v, params(-1, -1))
    }

    private fun prefs() = getSharedPreferences("cal", MODE_PRIVATE)
    private fun save() = prefs().edit().putString("v",
        (points.take(3).flatMap { listOf(it.x, it.y) } + (fishColor + barColor).map { it.toFloat() }).joinToString(",")).apply()
    private fun load() {
        val n = prefs().getString("v", null)?.split(",")?.map { it.toFloat() } ?: return
        points = MutableList(3) { PointF(n[it * 2], n[it * 2 + 1]) }
        fishColor = IntArray(3) { n[6 + it].toInt() }
        barColor = IntArray(3) { n[9 + it].toInt() }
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
        var fish = emptyList<Int>()
        var bar = emptyList<Int>()
        for (dy in intArrayOf(0, -6, 6, -12, 12)) {
            val a = xs.filter { matches(f.rgb(it, y + dy), fishColor) }
            val b = xs.filter { matches(f.rgb(it, y + dy), barColor) }
            if (a.isNotEmpty() && b.size > 5) { fish = a; bar = b; break }
        }
        status(if (fish.isNotEmpty()) "Puxando" else "Esperando")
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
        } else if (now - lastAction > 2000) shake(f)
    }

    // Procura a palavra SHAKE com reconhecimento de texto no aparelho
    private val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var reading = false
    private var lastShake = 0L
    private fun shake(f: Frame) {
        if (reading || SystemClock.uptimeMillis() - lastShake < 500) return
        reading = true
        lastShake = SystemClock.uptimeMillis()
        ocr.process(InputImage.fromBitmap(f.bitmap(), 0))
            .addOnSuccessListener { r ->
                val box = r.textBlocks.flatMap { it.lines }
                    .firstOrNull { it.text.contains("SHAKE", true) }?.boundingBox
                if (box != null && running) worker.post {
                    tap(box.exactCenterX(), box.exactCenterY(), 40)
                    lastAction = SystemClock.uptimeMillis() - 3000
                }
            }
            .addOnCompleteListener { reading = false }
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
