package com.solsrng.autofisher

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.hypot

class FloatingControlService : Service() {
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var panel: LinearLayout? = null
    private var toggle: Button? = null
    private var menu: LinearLayout? = null
    private var recorder: FrameLayout? = null
    private var running = false
    private var gen = 0

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    private fun overlayType() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private fun btn(label: String, bg: Int, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 12f
        setTextColor(Color.WHITE); setBackgroundColor(bg)
        minHeight = 0; minimumHeight = 0
        setPadding(dp(8), dp(6), dp(8), dp(6))
        setOnClickListener { onClick() }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val red = Color.rgb(190, 25, 35)
        val gray = Color.rgb(70, 70, 70)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setBackgroundColor(Color.argb(230, 20, 20, 20))
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(12); y = dp(120) }

        // alça para arrastar
        val handle = TextView(this).apply {
            text = "⠿ ARRASTAR"; textSize = 11f; gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY); setPadding(0, dp(4), 0, dp(6))
        }
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = params.x; sy = params.y; tx = e.rawX; ty = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    params.x = sx + (e.rawX - tx).toInt()
                    params.y = sy + (e.rawY - ty).toInt()
                    try { wm.updateViewLayout(box, params) } catch (_: Exception) {}
                }
            }
            true
        }

        val tg = btn("▶ INICIAR", red) { if (running) stop() else start() }
        toggle = tg

        val m = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        fun addMenu(label: String, mode: String) {
            m.addView(btn(label, gray) { startRecording(mode) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        addMenu("● GRAVAR: IR AO LOCAL", Macro.GO)
        addMenu("● PONTO DA PESCA", Macro.FISHPOS)
        addMenu("● GRAVAR: VENDER", Macro.SELL)
        addMenu("● GRAVAR: VOLTAR", Macro.BACK)
        menu = m

        val gear = btn("⚙ GRAVAR", gray) {
            m.visibility = if (m.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        val close = btn("× FECHAR", Color.DKGRAY) { stopSelf() }

        box.addView(handle)
        box.addView(tg, LinearLayout.LayoutParams(-1, -2))
        box.addView(gear, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        box.addView(m, LinearLayout.LayoutParams(-1, -2))
        box.addView(close, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        panel = box
        wm.addView(box, params)
    }

    // ---------------- execução do macro ----------------

    private fun setPhase(name: String) { toggle?.text = "■ PARAR\n($name)" }

    private fun start() {
        if (TapAccessibilityService.instance == null) {
            toast("Ative o serviço de acessibilidade primeiro"); return
        }
        menu?.visibility = View.GONE
        running = true; gen++
        val g = gen
        runSteps(Macro.load(this, Macro.GO), "INDO", g) { fishPhase(g) }
    }

    private fun stop() {
        running = false; gen++
        handler.removeCallbacksAndMessages(null)
        toggle?.text = "▶ INICIAR"
    }

    private fun runSteps(steps: List<Step>, label: String, g: Int, next: () -> Unit) {
        setPhase(label)
        fun step(i: Int) {
            if (!running || g != gen) return
            if (i >= steps.size) { next(); return }
            val s = steps[i]
            if (s.type == 'W') { handler.postDelayed({ step(i + 1) }, s.dur); return }
            val svc = TapAccessibilityService.instance
            if (svc == null) { stop(); toast("Acessibilidade desligada"); return }
            val sz = Macro.realSize(this)
            val ok = svc.perform(s, sz[0], sz[1]) { handler.postDelayed({ step(i + 1) }, 300) }
            if (!ok) handler.postDelayed({ step(i + 1) }, 300)
        }
        step(0)
    }

    private fun fishPhase(g: Int) {
        if (!running || g != gen) return
        setPhase("PESCANDO")
        val end = SystemClock.uptimeMillis() + Macro.fishMinutes(this) * 60_000L
        val ctx = this
        val tick = object : Runnable {
            override fun run() {
                if (!running || g != gen) return
                if (SystemClock.uptimeMillis() >= end) { sellPhase(g); return }
                val svc = TapAccessibilityService.instance
                if (svc == null) { stop(); toast("Acessibilidade desligada"); return }
                val sz = Macro.realSize(ctx)
                svc.perform(Step('T', Macro.fishX(ctx), Macro.fishY(ctx)), sz[0], sz[1], null)
                handler.postDelayed(this, Macro.intervalMs(ctx))
            }
        }
        handler.post(tick)
    }

    private fun sellPhase(g: Int) {
        runSteps(Macro.load(this, Macro.SELL), "VENDENDO", g) {
            runSteps(Macro.load(this, Macro.BACK), "VOLTANDO", g) { fishPhase(g) }
        }
    }

    // ---------------- gravação ----------------

    private fun startRecording(mode: String) {
        if (recorder != null) return
        stop()
        menu?.visibility = View.GONE
        panel?.visibility = View.GONE
        val sz = Macro.realSize(this)
        val steps = ArrayList<Step>()
        val single = mode == Macro.FISHPOS
        val title = when (mode) {
            Macro.GO -> "GRAVANDO: IR AO LOCAL DE PESCA"
            Macro.SELL -> "GRAVANDO: VENDER PEIXES"
            Macro.BACK -> "GRAVANDO: VOLTAR À PESCA"
            else -> "TOQUE UMA VEZ NO PONTO DA PESCA"
        }

        val root = FrameLayout(this).apply { setBackgroundColor(Color.argb(60, 200, 0, 0)) }
        val info = TextView(this).apply {
            textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        }
        fun refresh() { info.text = if (single) title else "$title\n${steps.size} passos gravados" }
        refresh()

        fun finish(save: Boolean) {
            if (save && !single) { Macro.save(this, mode, steps); toast("Salvo: ${steps.size} passos") }
            try { wm.removeView(root) } catch (_: Exception) {}
            recorder = null
            panel?.visibility = View.VISIBLE
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(235, 15, 15, 15))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        bar.addView(info)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        if (!single) {
            row.addView(btn("↩ DESFAZER", Color.DKGRAY) {
                if (steps.isNotEmpty()) { steps.removeAt(steps.size - 1); refresh() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(btn("⏱ +2s", Color.DKGRAY) {
                steps.add(Step('W', dur = 2000)); refresh()
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
            row.addView(btn("✔ CONCLUIR", Color.rgb(30, 130, 50)) { finish(true) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
        }
        row.addView(btn("✖ CANCELAR", Color.rgb(150, 30, 30)) { finish(false) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = if (single) 0 else dp(4) })
        bar.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(28) })

        var downX = 0f; var downY = 0f; var downT = 0L
        root.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; downT = SystemClock.uptimeMillis() }
                MotionEvent.ACTION_UP -> {
                    val dt = SystemClock.uptimeMillis() - downT
                    val dist = hypot(e.rawX - downX, e.rawY - downY)
                    val x1 = downX / sz[0]; val y1 = downY / sz[1]
                    val x2 = e.rawX / sz[0]; val y2 = e.rawY / sz[1]
                    if (single) {
                        Macro.setFishPos(this, x1, y1)
                        toast("Ponto da pesca salvo")
                        finish(false)
                    } else {
                        val st = when {
                            dist > dp(24) -> Step('S', x1, y1, x2, y2, dt.coerceAtLeast(100))
                            dt > 400 -> Step('H', x1, y1, 0f, 0f, dt)
                            else -> Step('T', x1, y1)
                        }
                        steps.add(st)
                        refresh()
                    }
                }
            }
            true
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        recorder = root
        wm.addView(root, params)
    }

    override fun onDestroy() {
        stop()
        recorder?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }
}
