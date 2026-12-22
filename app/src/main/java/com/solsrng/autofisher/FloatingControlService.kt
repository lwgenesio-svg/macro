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
    private var statusTxt: TextView? = null
    private var menu: LinearLayout? = null
    private var recorder: FrameLayout? = null
    private var running = false
    private var gen = 0
    private var cycles = 0

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    private fun overlayType() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private fun btn(label: String, bg: Int, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 12f
        setTextColor(Color.WHITE)
        background = Ui.rounded(bg, dp(10).toFloat())
        minHeight = 0; minimumHeight = 0
        setPadding(dp(8), dp(8), dp(8), dp(8))
        setOnClickListener { onClick() }
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(8))
            background = Ui.rounded(Color.argb(240, 22, 22, 28), dp(16).toFloat(), Ui.CARD_STROKE, dp(1))
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(12); y = dp(120) }

        val handle = TextView(this).apply {
            text = "⠿ ARRASTAR"; textSize = 10f; gravity = Gravity.CENTER
            setTextColor(Ui.MUTED); setPadding(0, dp(6), 0, dp(4))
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

        val st = TextView(this).apply {
            text = "Parado"; textSize = 11f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); setPadding(0, 0, 0, dp(4))
        }
        statusTxt = st

        val tg = btn("▶ INICIAR", Ui.GREEN) { if (running) stop() else start() }
        toggle = tg

        val m = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        fun addMenu(label: String, mode: String) {
            m.addView(btn(label, Ui.GRAY) { startRecording(mode) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        addMenu("● IR AO LOCAL", Macro.GO)
        addMenu("● PONTO DA PESCA", Macro.FISHPOS)
        addMenu("● VENDER", Macro.SELL)
        addMenu("● VOLTAR", Macro.BACK)
        menu = m

        val gear = btn("⚙ GRAVAR", Ui.GRAY) {
            m.visibility = if (m.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        val close = btn("× FECHAR", Color.rgb(60, 30, 30)) { stopSelf() }

        box.addView(handle)
        box.addView(st)
        box.addView(tg, LinearLayout.LayoutParams(-1, -2))
        box.addView(gear, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        box.addView(m, LinearLayout.LayoutParams(-1, -2))
        box.addView(close, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        panel = box
        wm.addView(box, params)
    }

    // ---------------- execução do macro ----------------

    private fun setPhase(name: String) {
        statusTxt?.text = "Ciclo $cycles • $name"
    }

    private fun setRunningUi(r: Boolean) {
        toggle?.text = if (r) "■ PARAR" else "▶ INICIAR"
        toggle?.background = Ui.rounded(if (r) Ui.RED else Ui.GREEN, dp(10).toFloat())
        if (!r) statusTxt?.text = "Parado"
    }

    private fun start() {
        if (TapAccessibilityService.instance == null) {
            toast("Ative o serviço de acessibilidade primeiro"); return
        }
        menu?.visibility = View.GONE
        running = true; gen++; cycles = 0
        setRunningUi(true)
        val g = gen
        runSteps(Macro.load(this, Macro.GO), "INDO", g) { fishPhase(g) }
    }

    private fun stop() {
        running = false; gen++
        handler.removeCallbacksAndMessages(null)
        setRunningUi(false)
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
        cycles++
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
        var live = true
        var autoWait = true
        var busy = false
        var lastEnd = SystemClock.uptimeMillis()
        var gap = 0L
        val title = when (mode) {
            Macro.GO -> "IR AO LOCAL DE PESCA"
            Macro.SELL -> "VENDER OS PEIXES"
            Macro.BACK -> "VOLTAR À PESCA"
            else -> "PONTO DA PESCA"
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        val root = FrameLayout(this).apply { setBackgroundColor(Color.argb(45, 229, 57, 53)) }
        val markers = MarkerView(this)
        markers.sw = sz[0]
        markers.sh = sz[1]
        markers.steps = steps
        root.addView(markers, FrameLayout.LayoutParams(-1, -1))

        val info = TextView(this).apply {
            textSize = 12f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        }
        fun refresh() {
            val real = steps.filter { it.type != 'W' }
            info.text = if (single) "TOQUE UMA VEZ NO PONTO DA PESCA"
            else "GRAVANDO: $title\n${real.size} passos • último: ${real.lastOrNull()?.describe() ?: "nenhum"}"
            markers.invalidate()
        }
        refresh()

        fun setTouchable(t: Boolean) {
            params.flags = if (t) params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            else params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            try { wm.updateViewLayout(root, params) } catch (_: Exception) {}
        }

        fun finish(save: Boolean) {
            if (save && !single) {
                while (steps.isNotEmpty() && steps.last().type == 'W') steps.removeAt(steps.size - 1)
                Macro.save(this, mode, steps)
                toast("Salvo: ${steps.size} passos")
            }
            try { wm.removeView(root) } catch (_: Exception) {}
            recorder = null
            panel?.visibility = View.VISIBLE
        }

        // refaz o gesto no jogo para que o menu/personagem reaja enquanto você grava
        fun replay(stp: Step) {
            val svc = TapAccessibilityService.instance
            if (svc == null) { lastEnd = SystemClock.uptimeMillis(); return }
            busy = true
            setTouchable(false)
            handler.postDelayed({
                val ok = svc.perform(stp, sz[0], sz[1]) {
                    handler.postDelayed({
                        setTouchable(true); busy = false; lastEnd = SystemClock.uptimeMillis()
                    }, 150)
                }
                if (!ok) { setTouchable(true); busy = false; lastEnd = SystemClock.uptimeMillis() }
            }, 120)
        }

        // ----- barra de controle -----
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(Color.argb(240, 18, 18, 22), dp(14).toFloat(), Ui.CARD_STROKE, dp(1))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        bar.addView(info)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        if (!single) {
            row1.addView(btn("↩ DESFAZER", Ui.GRAY) {
                if (steps.isNotEmpty()) {
                    steps.removeAt(steps.size - 1)
                    if (steps.isNotEmpty() && steps.last().type == 'W') steps.removeAt(steps.size - 1)
                    refresh()
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row1.addView(btn("✔ CONCLUIR", Ui.GREEN) { finish(true) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
        }
        row1.addView(btn("✖ CANCELAR", Color.rgb(120, 30, 30)) { finish(false) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = if (single) 0 else dp(4) })
        bar.addView(row1, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        val barLp = FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            topMargin = dp(28); leftMargin = dp(8); rightMargin = dp(8)
        }
        if (!single) {
            val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val liveBtn = btn("", Ui.GRAY) {}
            val waitBtn = btn("", Ui.GRAY) {}
            fun upd() {
                liveBtn.text = if (live) "AO VIVO: SIM" else "AO VIVO: NÃO"
                waitBtn.text = if (autoWait) "ESPERA AUTO: SIM" else "ESPERA AUTO: NÃO"
            }
            upd()
            liveBtn.setOnClickListener { live = !live; upd() }
            waitBtn.setOnClickListener { autoWait = !autoWait; upd() }
            val moveBtn = btn("↕", Ui.GRAY) {
                if (barLp.gravity == Gravity.TOP) {
                    barLp.gravity = Gravity.BOTTOM; barLp.topMargin = 0; barLp.bottomMargin = dp(28)
                } else {
                    barLp.gravity = Gravity.TOP; barLp.bottomMargin = 0; barLp.topMargin = dp(28)
                }
                bar.layoutParams = barLp
            }
            row2.addView(liveBtn, LinearLayout.LayoutParams(0, -2, 1f))
            row2.addView(waitBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
            row2.addView(moveBtn, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(4) })
            bar.addView(row2, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        root.addView(bar, barLp)

        // ----- captura dos toques -----
        var downX = 0f; var downY = 0f; var downT = 0L
        root.setOnTouchListener { _, e ->
            if (busy) return@setOnTouchListener true
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; downT = SystemClock.uptimeMillis()
                    gap = downT - lastEnd
                }
                MotionEvent.ACTION_UP -> {
                    val dt = SystemClock.uptimeMillis() - downT
                    val dist = hypot(e.rawX - downX, e.rawY - downY)
                    val x1 = downX / sz[0]; val y1 = downY / sz[1]
                    val x2 = e.rawX / sz[0]; val y2 = e.rawY / sz[1]
                    if (single) {
                        Macro.setFishPos(this, x1, y1)
                        toast("Ponto da pesca salvo")
                        handler.post { finish(false) }
                    } else {
                        val stp = when {
                            dist > dp(24) -> Step('S', x1, y1, x2, y2, dt.coerceAtLeast(100))
                            dt > 400 -> Step('H', x1, y1, 0f, 0f, dt)
                            else -> Step('T', x1, y1)
                        }
                        if (autoWait && steps.isNotEmpty() && gap >= 700) {
                            steps.add(Step('W', dur = (minOf(gap, 15000L) / 100) * 100))
                        }
                        steps.add(stp)
                        refresh()
                        if (live) replay(stp) else lastEnd = SystemClock.uptimeMillis()
                    }
                }
            }
            true
        }

        recorder = root
        wm.addView(root, params)
        toast(if (single) "Toque no ponto da pesca" else "Gravando: faça os toques como no jogo")
    }

    override fun onDestroy() {
        stop()
        recorder?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }
}
