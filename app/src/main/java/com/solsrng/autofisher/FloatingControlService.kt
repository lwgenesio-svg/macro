package com.solsrng.autofisher

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class FloatingControlService : Service() {
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var panel: LinearLayout? = null
    private var toggle: Button? = null
    private var statusTxt: TextView? = null
    private var menu: LinearLayout? = null
    private var editor: MarkerEditor? = null
    private var running = false
    private var gen = 0
    private var cycles = 0

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun sec(ms: Long) = String.format(java.util.Locale.US, "%.2fs", ms / 1000.0)

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    private fun overlayType() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private fun btn(label: String, bg: Int, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 12f
        setTextColor(Color.WHITE)
        background = Ui.rounded(bg, dp(10).toFloat())
        minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        setPadding(dp(8), dp(8), dp(8), dp(8))
        setOnClickListener { onClick() }
    }

    // =====================================================================
    //  Janela flutuante de controle
    // =====================================================================

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(8))
            background = Ui.rounded(Color.argb(240, 22, 22, 28), dp(16).toFloat(), Ui.CARD_STROKE, dp(1))
            alpha = Macro.opacity(this@FloatingControlService) / 100f
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(12); y = dp(60) }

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
            m.addView(btn(label, Ui.GRAY) { openEditor(mode) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        addMenu("1 • RESETAR PERSONAGEM", Macro.RESET)
        addMenu("2 • IR AO LOCAL", Macro.GO)
        addMenu("3 • PONTO DA PESCA", Macro.FISHPOS)
        addMenu("4 • VENDER", Macro.SELL)
        menu = m

        val gear = btn("⚙ EDITAR PASSOS", Ui.GRAY) {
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

    // =====================================================================
    //  Execução do macro
    //  ciclo: resetar -> ir ao local -> pescar -> resetar -> vender -> resetar -> ir ao local ...
    // =====================================================================

    private fun setPhase(name: String) { statusTxt?.text = "Ciclo $cycles • $name" }

    private fun setRunningUi(r: Boolean) {
        toggle?.text = if (r) "■ PARAR" else "▶ INICIAR"
        toggle?.background = Ui.rounded(if (r) Ui.RED else Ui.GREEN, dp(10).toFloat())
        if (!r) statusTxt?.text = "Parado"
    }

    private fun start() {
        if (TapAccessibilityService.instance == null) {
            toast("Ative o serviço de acessibilidade primeiro"); return
        }
        if (Macro.load(this, Macro.SELL).isNotEmpty() && Macro.load(this, Macro.RESET).isEmpty()) {
            toast("Grave o passo 1 (resetar personagem) para poder vender"); return
        }
        menu?.visibility = View.GONE
        running = true; gen++; cycles = 0
        setRunningUi(true)
        goPhase(gen)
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

    private fun afterReset(g: Int, next: () -> Unit) {
        val reset = Macro.load(this, Macro.RESET)
        runSteps(reset, "RESETANDO", g) {
            if (reset.isEmpty()) next()
            else handler.postDelayed({ if (running && g == gen) next() }, Macro.resetWaitSec(this) * 1000L)
        }
    }

    private fun goPhase(g: Int) {
        afterReset(g) {
            runSteps(Macro.load(this, Macro.GO), "INDO", g) { fishPhase(g) }
        }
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
        val sell = Macro.load(this, Macro.SELL)
        if (sell.isEmpty()) { fishPhase(g); return }
        afterReset(g) {
            runSteps(sell, "VENDENDO", g) { goPhase(g) }
        }
    }

    // =====================================================================
    //  Editor por marcadores
    // =====================================================================

    private fun openEditor(mode: String) {
        if (editor != null) return
        stop()
        menu?.visibility = View.GONE
        panel?.visibility = View.GONE
        val e = MarkerEditor(mode)
        editor = e
        e.open()
        toast(if (mode == Macro.FISHPOS) "Arraste o marcador até o ponto da pesca" else "Use + TOQUE / + DESLIZE e arraste os marcadores")
    }

    private inner class MarkerEditor(val mode: String) {
        val ctx = this@FloatingControlService
        val sz = Macro.realSize(ctx)
        val single = mode == Macro.FISHPOS
        val marks = ArrayList<Mk>()
        var selected: Mk? = null
        var testing = false
        val size = dp(52)

        val lines = MarkerView(ctx)
        val panelView = LinearLayout(ctx)
        val panelParams = WindowManager.LayoutParams(
            minOf(sz[0] - dp(24), dp(440)), WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(12); y = dp(24) }
        val infoTxt = TextView(ctx)
        val waitTxt = TextView(ctx)
        val durTxt = TextView(ctx)
        var testBtn: Button? = null

        fun open() {
            lines.sw = sz[0]; lines.sh = sz[1]; lines.marks = marks
            wm.addView(
                lines,
                WindowManager.LayoutParams(
                    -1, -1, overlayType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                )
            )
            if (single) {
                val mk = Mk('T', Macro.fishX(ctx), Macro.fishY(ctx), delay = 0L)
                marks.add(mk); createMarkerView(mk, false); selected = mk
            } else {
                var pending = 0L
                for (s in Macro.load(ctx, mode)) {
                    when (s.type) {
                        'W' -> pending += s.dur
                        'S' -> {
                            val mk = Mk('S', s.x1, s.y1, s.x2, s.y2, pending, s.dur)
                            marks.add(mk); createMarkerView(mk, false); createMarkerView(mk, true)
                            pending = 0L
                        }
                        else -> {
                            val mk = Mk('T', s.x1, s.y1, delay = pending, dur = if (s.type == 'H') s.dur else 0L)
                            marks.add(mk); createMarkerView(mk, false)
                            pending = 0L
                        }
                    }
                }
            }
            renumber()
            buildPanel()
            styleAll()
            refresh()
        }

        // ---------- marcadores ----------

        fun markerParams(cx: Float, cy: Float) = WindowManager.LayoutParams(
            size, size, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (cx * sz[0] - size / 2f).toInt()
            y = (cy * sz[1] - size / 2f).toInt()
        }

        fun createMarkerView(mk: Mk, isEnd: Boolean) {
            val tv = TextView(ctx).apply {
                gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
            }
            val p = if (isEnd) markerParams(mk.x2, mk.y2) else markerParams(mk.x1, mk.y1)
            var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
            tv.setOnTouchListener { _, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { sx = p.x; sy = p.y; tx = e.rawX; ty = e.rawY; select(mk) }
                    MotionEvent.ACTION_MOVE -> {
                        p.x = (sx + (e.rawX - tx).toInt()).coerceIn(-size / 2, sz[0] - size / 2)
                        p.y = (sy + (e.rawY - ty).toInt()).coerceIn(-size / 2, sz[1] - size / 2)
                        try { wm.updateViewLayout(tv, p) } catch (_: Exception) {}
                        val cx = (p.x + size / 2f) / sz[0]
                        val cy = (p.y + size / 2f) / sz[1]
                        if (isEnd) { mk.x2 = cx; mk.y2 = cy } else { mk.x1 = cx; mk.y1 = cy }
                        lines.invalidate()
                    }
                }
                true
            }
            if (isEnd) { mk.v2 = tv; mk.p2 = p } else { mk.v1 = tv; mk.p1 = p }
            wm.addView(tv, p)
        }

        fun circle(color: Int, sel: Boolean) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(dp(if (sel) 3 else 1), if (sel) Color.WHITE else Color.argb(170, 0, 0, 0))
        }

        fun style(mk: Mk) {
            val sel = mk === selected
            val c1 = if (mk.type == 'S' || mk.dur < 300) Color.argb(215, 229, 57, 53) else Color.argb(215, 251, 140, 0)
            mk.v1?.background = circle(c1, sel)
            mk.v2?.background = circle(Color.argb(215, 255, 193, 7), sel)
        }

        fun styleAll() { for (m in marks) style(m) }

        fun renumber() {
            marks.forEachIndexed { i, m ->
                m.v1?.text = if (single) "●" else "${i + 1}"
                m.v2?.text = "${i + 1}▸"
            }
        }

        fun select(mk: Mk) {
            val old = selected
            selected = mk
            if (old != null) style(old)
            style(mk)
            refresh()
        }

        fun refresh() {
            val m = selected
            if (single) { infoTxt.text = "Arraste o marcador até o ponto da pesca e toque em SALVAR"; return }
            val idx = if (m == null) -1 else marks.indexOf(m)
            infoTxt.text = if (m == null) "${marks.size} marcadores • toque em um para editar"
            else "#${idx + 1} • " + when {
                m.type == 'S' -> "DESLIZE"
                m.dur >= 300 -> "SEGURAR"
                else -> "TOQUE"
            }
            waitTxt.text = if (m == null) "-" else sec(m.delay)
            durTxt.text = if (m == null) "-" else if (m.type != 'S' && m.dur < 300) "toque" else sec(m.dur)
        }

        // ---------- ações ----------

        fun addMarker(type: Char) {
            val i = marks.size
            val off = 0.05f * (i % 6)
            val first = marks.isEmpty()
            val mk = if (type == 'S')
                Mk('S', 0.35f + off, 0.55f, 0.55f + off, 0.55f, if (first) 0L else 800L, 1500L)
            else
                Mk('T', 0.50f + off, 0.40f + off, delay = if (first) 0L else 800L)
            marks.add(mk)
            createMarkerView(mk, false)
            if (type == 'S') createMarkerView(mk, true)
            renumber()
            select(mk)
            lines.invalidate()
        }

        fun removeSelected() {
            val m = selected ?: return
            m.v1?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            m.v2?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            marks.remove(m)
            selected = null
            renumber()
            refresh()
            lines.invalidate()
        }

        fun adjustWait(d: Long) {
            val m = selected ?: return
            m.delay = (m.delay + d).coerceIn(0L, 30000L)
            refresh()
        }

        fun adjustDur(d: Long) {
            val m = selected ?: return
            var v = m.dur + d
            if (m.type == 'S') v = v.coerceIn(200L, 20000L)
            else {
                v = v.coerceIn(0L, 20000L)
                if (v in 1L..299L) v = if (d > 0) 500L else 0L
            }
            m.dur = v
            style(m)
            refresh()
        }

        fun toSteps(): List<Step> {
            val out = ArrayList<Step>()
            for (m in marks) {
                if (m.delay > 0) out.add(Step('W', dur = m.delay))
                when {
                    m.type == 'S' -> out.add(Step('S', m.x1, m.y1, m.x2, m.y2, m.dur))
                    m.dur >= 300 -> out.add(Step('H', m.x1, m.y1, 0f, 0f, m.dur))
                    else -> out.add(Step('T', m.x1, m.y1))
                }
            }
            return out
        }

        fun showMarkers(v: Boolean) {
            val vis = if (v) View.VISIBLE else View.GONE
            for (m in marks) { m.v1?.visibility = vis; m.v2?.visibility = vis }
            lines.visibility = vis
        }

        fun endTest() {
            if (!testing) return
            testing = false
            stop()
            testBtn?.text = "▶ TESTAR"
            showMarkers(true)
        }

        fun toggleTest() {
            if (testing) { endTest(); return }
            val steps = toSteps()
            if (steps.isEmpty()) { toast("Nada para testar"); return }
            if (TapAccessibilityService.instance == null) { toast("Ative a acessibilidade primeiro"); return }
            testing = true
            testBtn?.text = "■ PARAR TESTE"
            showMarkers(false)
            running = true; gen++
            val g = gen
            runSteps(steps, "TESTE", g) { handler.post { endTest() } }
        }

        fun close(save: Boolean) {
            if (testing) endTest()
            if (save) {
                if (single) {
                    val m = marks.firstOrNull()
                    if (m != null) { Macro.setFishPos(ctx, m.x1, m.y1); toast("Ponto da pesca salvo") }
                } else {
                    Macro.save(ctx, mode, toSteps())
                    toast("Salvo: ${marks.size} marcadores")
                }
            }
            for (m in marks) {
                m.v1?.let { try { wm.removeView(it) } catch (_: Exception) {} }
                m.v2?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            }
            try { wm.removeView(lines) } catch (_: Exception) {}
            try { wm.removeView(panelView) } catch (_: Exception) {}
            editor = null
            panel?.visibility = View.VISIBLE
        }

        // ---------- painel do editor ----------

        fun stepperRow(title: String, valueTv: TextView, onAdj: (Long) -> Unit): LinearLayout {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(ctx).apply { text = title; textSize = 12f; setTextColor(Color.LTGRAY) },
                LinearLayout.LayoutParams(0, -2, 1f))
            val minus = btn("−", Ui.GRAY) { onAdj(-250L) }
            minus.setOnLongClickListener { onAdj(-1000L); true }
            val plus = btn("+", Ui.GRAY) { onAdj(250L) }
            plus.setOnLongClickListener { onAdj(1000L); true }
            valueTv.apply { textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; minWidth = dp(64) }
            row.addView(minus, LinearLayout.LayoutParams(dp(44), -2))
            row.addView(valueTv, LinearLayout.LayoutParams(-2, -2))
            row.addView(plus, LinearLayout.LayoutParams(dp(44), -2))
            return row
        }

        fun buildPanel() {
            panelView.orientation = LinearLayout.VERTICAL
            panelView.setPadding(dp(10), dp(4), dp(10), dp(10))
            panelView.background = Ui.rounded(Color.argb(245, 20, 20, 26), dp(16).toFloat(), Ui.CARD_STROKE, dp(1))

            val handle = TextView(ctx).apply {
                text = "⠿ ARRASTAR  •  ${when (mode) {
                    Macro.RESET -> "1 RESETAR PERSONAGEM"
                    Macro.GO -> "2 IR AO LOCAL"
                    Macro.FISHPOS -> "3 PONTO DA PESCA"
                    else -> "4 VENDER"
                }}"
                textSize = 11f; gravity = Gravity.CENTER
                setTextColor(Ui.MUTED); setPadding(0, dp(6), 0, dp(4))
            }
            var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
            handle.setOnTouchListener { _, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { sx = panelParams.x; sy = panelParams.y; tx = e.rawX; ty = e.rawY }
                    MotionEvent.ACTION_MOVE -> {
                        panelParams.x = sx + (e.rawX - tx).toInt()
                        panelParams.y = sy + (e.rawY - ty).toInt()
                        try { wm.updateViewLayout(panelView, panelParams) } catch (_: Exception) {}
                    }
                }
                true
            }
            panelView.addView(handle)
            infoTxt.apply { textSize = 12f; setTextColor(Color.WHITE); gravity = Gravity.CENTER }
            panelView.addView(infoTxt)

            if (!single) {
                val rowA = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                rowA.addView(btn("+ TOQUE", Ui.GRAY) { addMarker('T') }, LinearLayout.LayoutParams(0, -2, 1f))
                rowA.addView(btn("+ DESLIZE", Ui.GRAY) { addMarker('S') },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
                rowA.addView(btn("REMOVER", Color.rgb(120, 30, 30)) { removeSelected() },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
                panelView.addView(rowA, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
                panelView.addView(stepperRow("Espera antes", waitTxt) { adjustWait(it) },
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
                panelView.addView(stepperRow("Duração (deslize/segurar)", durTxt) { adjustDur(it) },
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            }

            val rowC = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            if (!single) {
                val tb = btn("▶ TESTAR", Ui.GRAY) { toggleTest() }
                testBtn = tb
                rowC.addView(tb, LinearLayout.LayoutParams(0, -2, 1f))
            }
            rowC.addView(btn("✔ SALVAR", Ui.GREEN) { close(true) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = if (single) 0 else dp(4) })
            rowC.addView(btn("✖", Color.rgb(120, 30, 30)) { close(false) },
                LinearLayout.LayoutParams(dp(52), -2).apply { leftMargin = dp(4) })
            panelView.addView(rowC, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

            wm.addView(panelView, panelParams)
        }
    }

    override fun onDestroy() {
        stop()
        editor?.close(false)
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }
}
