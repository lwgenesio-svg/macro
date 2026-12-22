package com.solsrng.autofisher

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class FloatingControlService : Service() {
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var engine: FishEngine
    private var root: LinearLayout? = null
    private var bubble: FrameLayout? = null
    private var body: LinearLayout? = null
    private var toggle: Button? = null
    private var statusTxt: TextView? = null
    private var menu: LinearLayout? = null
    private var editor: MarkerEditor? = null
    private var running = false
    private var calibrating = false
    private var gen = 0
    private var cycles = 0

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun sec(ms: Long) = String.format(java.util.Locale.US, "%.2fs", ms / 1000.0)
    private fun log(s: String) = Logger.add(s)

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    private fun overlayType() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private fun btn(label: String, bg: Int, onClick: () -> Unit) = Button(this).apply {
        text = label; textSize = 12f
        setTextColor(Color.WHITE)
        background = Ui.rounded(bg, dp(10).toFloat())
        minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        setPadding(dp(8), dp(8), dp(8), dp(8))
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun rootRect(): Rect? {
        val v = root ?: return null
        if (v.visibility != View.VISIBLE || v.width == 0) return null
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
    }

    // =====================================================================
    //  Botão flutuante (bolha) + painel
    // =====================================================================

    private fun setBubble(color: Int) {
        bubble?.background = Ui.circle(color)
    }

    private fun buildPad(onKey: (Int) -> Unit): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        fun key(label: String, d: Int) = btn(label, Ui.BLUE) { onKey(d) }.apply {
            textSize = 15f; setTypeface(typeface, Typeface.BOLD); setPadding(0, 0, 0, 0)
        }
        col.addView(key("W", 0), LinearLayout.LayoutParams(dp(42), dp(38)))
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bottom.addView(key("A", 1), LinearLayout.LayoutParams(dp(42), dp(38)))
        bottom.addView(key("S", 2), LinearLayout.LayoutParams(dp(42), dp(38)).apply { leftMargin = dp(3) })
        bottom.addView(key("D", 3), LinearLayout.LayoutParams(dp(42), dp(38)).apply { leftMargin = dp(3) })
        col.addView(bottom, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3) })
        return col
    }

    private fun quickMove(d: Int) {
        if (running || calibrating) return
        val svc = TapAccessibilityService.instance
        if (svc == null) { toast("Ative a acessibilidade"); return }
        val sz = Macro.realSize(this)
        svc.perform(Step('M', d.toFloat(), 0f, 0f, 0f, Macro.moveStepMs(this)), sz[0], sz[1], null)
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        engine = FishEngine(this, handler) { rootRect() }

        val r = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            alpha = Macro.opacity(this@FloatingControlService) / 100f
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(10); y = dp(60) }

        // ----- bolha -----
        val b = FrameLayout(this)
        val icon = ImageView(this)
        icon.setImageResource(R.drawable.ic_launcher_foreground)
        icon.scaleX = 1.7f
        icon.scaleY = 1.7f
        b.addView(icon, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER))
        bubble = b
        setBubble(Ui.GRAY)
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
        var moved = false
        b.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = params.x; sy = params.y; tx = e.rawX; ty = e.rawY; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - tx).toInt()
                    val dy = (e.rawY - ty).toInt()
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                    if (moved) {
                        params.x = sx + dx
                        params.y = sy + dy
                        try { wm.updateViewLayout(r, params) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) toggleBody()
            }
            true
        }
        r.addView(b, LinearLayout.LayoutParams(dp(52), dp(52)))

        // ----- painel -----
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            minimumWidth = dp(224)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = Ui.rounded(Color.argb(245, 15, 21, 38), dp(16).toFloat(), Ui.CARD_STROKE, dp(1))
        }
        body = panel

        val st = TextView(this).apply {
            text = "Parado"; textSize = 11f; gravity = Gravity.CENTER
            setTextColor(Ui.TEXT)
        }
        statusTxt = st
        panel.addView(st, LinearLayout.LayoutParams(-1, -2))

        val tg = btn("▶ Iniciar", Ui.GREEN) { if (running) stop() else start() }
        toggle = tg
        val cal = btn("⌖ Calibrar", Ui.GRAY) { calibrate() }
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(tg, LinearLayout.LayoutParams(0, -2, 1f))
        row1.addView(cal, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
        panel.addView(row1, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        // WASD + menu de passos
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row2.addView(buildPad { d -> quickMove(d) })
        val side = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, 0, 0) }
        val m = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        fun addMenu(label: String, mode: String) {
            m.addView(btn(label, Ui.GRAY) { openEditor(mode) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
        }
        addMenu("1 • Resetar", Macro.RESET)
        addMenu("2 • Ir ao local", Macro.GO)
        addMenu("3 • Botão pescar", Macro.FISHPOS)
        addMenu("4 • Toque minigame", Macro.REELPOS)
        addMenu("5 • Vender", Macro.SELL)
        menu = m
        side.addView(TextView(this).apply {
            text = "WASD anda\no personagem"; textSize = 10f; setTextColor(Ui.MUTED)
        })
        side.addView(btn("✎ Passos", Ui.GRAY) {
            m.visibility = if (m.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        row2.addView(side, LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(row2, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        panel.addView(m, LinearLayout.LayoutParams(-1, -2))

        panel.addView(btn("× Fechar", Color.rgb(70, 30, 36)) { stopSelf() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        r.addView(panel, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
        root = r
        wm.addView(r, params)
    }

    private fun toggleBody() {
        val b = body ?: return
        b.visibility = if (b.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    private fun collapse() { body?.visibility = View.GONE }

    // =====================================================================
    //  Calibração
    // =====================================================================

    private fun calibrate() {
        if (running || calibrating) return
        if (TapAccessibilityService.instance == null) { toast("Ative a acessibilidade"); return }
        if (!ScreenGrabber.active) { toast("Ligue a captura de tela no app (aba Início)"); return }
        collapse()
        menu?.visibility = View.GONE
        calibrating = true
        setBubble(Ui.BLUE)
        statusTxt?.text = "Calibrando..."
        toast("Calibrando: fique no local de pesca com o botão Pescar visível")
        engine.calibrate({ s -> log(s) }) { ok ->
            handler.post {
                calibrating = false
                setBubble(Ui.GRAY)
                statusTxt?.text = "Parado"
                toast(if (ok) "Calibrado!" else "Calibração falhou (veja o Registro)")
            }
        }
    }

    // =====================================================================
    //  Ciclo: resetar -> ir -> pescar (lendo a tela) -> resetar -> vender -> resetar -> ir ...
    // =====================================================================

    private fun setPhase(name: String) { statusTxt?.text = "Ciclo $cycles • $name" }

    private fun setRunningUi(r: Boolean) {
        toggle?.text = if (r) "■ Parar" else "▶ Iniciar"
        toggle?.background = Ui.rounded(if (r) Ui.RED else Ui.GREEN, dp(10).toFloat())
        setBubble(if (r) Ui.GREEN else Ui.GRAY)
        if (!r) statusTxt?.text = "Parado"
    }

    private fun start() {
        if (calibrating) return
        if (TapAccessibilityService.instance == null) {
            toast("Ative o serviço de acessibilidade primeiro"); return
        }
        if (Macro.load(this, Macro.SELL).isNotEmpty() && Macro.load(this, Macro.RESET).isEmpty()) {
            toast("Grave o passo 1 (resetar personagem) para poder vender"); return
        }
        collapse()
        menu?.visibility = View.GONE
        running = true; gen++; cycles = 0
        setRunningUi(true)
        log("Macro iniciado")
        goPhase(gen)
    }

    private fun stop() {
        if (running) log("Macro parado")
        running = false; calibrating = false; gen++
        engine.cancel()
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
        val cap = Macro.sellMinutes(this) * 60_000L
        engine.fish(
            alive = { running && g == gen },
            capMs = cap,
            log = { s -> log(s) },
            status = { s -> statusTxt?.text = "Ciclo $cycles • $s" },
            onSell = { reason -> handler.post { onSellRequest(g, reason) } }
        )
    }

    private fun onSellRequest(g: Int, reason: String) {
        if (!running || g != gen) return
        if (reason == "erro") { stop(); return }
        val sell = Macro.load(this, Macro.SELL)
        if (sell.isEmpty()) {
            if (reason == "cheio") {
                log("Inventário cheio e nenhuma rota de venda gravada. Parando.")
                toast("Inventário cheio: grave o passo 5 (Vender)")
                stop()
            } else {
                fishPhase(g)
            }
            return
        }
        cycles++
        log("Indo vender ($reason)")
        afterReset(g) {
            runSteps(sell, "VENDENDO", g) { goPhase(g) }
        }
    }

    // =====================================================================
    //  Editor de passos (marcadores + WASD)
    // =====================================================================

    private fun openEditor(mode: String) {
        if (editor != null) return
        stop()
        menu?.visibility = View.GONE
        root?.visibility = View.GONE
        val e = MarkerEditor(mode)
        editor = e
        e.open()
    }

    private inner class MarkerEditor(val mode: String) {
        val ctx = this@FloatingControlService
        val sz = Macro.realSize(ctx)
        val single = mode == Macro.FISHPOS || mode == Macro.REELPOS
        val marks = ArrayList<Mk>()
        val joy = Mk('J', Macro.joyX(ctx), Macro.joyY(ctx), delay = 0L)
        var joyShown = !Macro.joyCalibrated(ctx)
        var selected: Mk? = null
        var testing = false
        val size = dp(52)

        val lines = MarkerView(ctx)
        val panelView = LinearLayout(ctx)
        val panelParams = WindowManager.LayoutParams(
            minOf(sz[0] - dp(24), dp(520)), WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(12); y = dp(16) }
        val infoTxt = TextView(ctx)
        val trailTxt = TextView(ctx)
        val waitTxt = TextView(ctx)
        val durTxt = TextView(ctx)
        val stepTxt = TextView(ctx)
        var testBtn: Button? = null

        fun title(): String = when (mode) {
            Macro.RESET -> "1 • RESETAR PERSONAGEM"
            Macro.GO -> "2 • IR AO LOCAL"
            Macro.FISHPOS -> "3 • BOTÃO PESCAR"
            Macro.REELPOS -> "4 • TOQUE DO MINIGAME"
            else -> "5 • VENDER"
        }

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
                val x = if (mode == Macro.FISHPOS) Macro.fishX(ctx) else Macro.reelX(ctx)
                val y = if (mode == Macro.FISHPOS) Macro.fishY(ctx) else Macro.reelY(ctx)
                val mk = Mk('T', x, y, delay = 0L)
                marks.add(mk); createMarkerView(mk, false); selected = mk
            } else {
                var pending = 0L
                for (s in Macro.load(ctx, mode)) {
                    when (s.type) {
                        'W' -> pending += s.dur
                        'M' -> {
                            marks.add(Mk('M', s.x1, 0f, delay = pending, dur = s.dur))
                            pending = 0L
                        }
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
                createMarkerView(joy, false)
                joy.v1?.visibility = if (joyShown) View.VISIBLE else View.GONE
            }
            renumber()
            buildPanel()
            styleAll()
            refresh()
            toast(
                if (single) "Arraste o marcador até o ponto e toque em Salvar"
                else if (joyShown) "Arraste o ⌖ até o centro do analógico e use WASD ou + Toque"
                else "Use WASD para andar e + Toque para botões"
            )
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
            if (mk.type == 'J') tv.text = "⌖"
            wm.addView(tv, p)
        }

        fun bg(color: Int, sel: Boolean) = Ui.circle(
            color, if (sel) Color.WHITE else Color.argb(170, 0, 0, 0), dp(if (sel) 3 else 1)
        )

        fun style(mk: Mk) {
            val sel = mk === selected
            if (mk.type == 'J') { mk.v1?.background = bg(Color.argb(225, 14, 165, 233), false); return }
            val c1 = if (mk.type == 'S' || mk.dur < 300) Color.argb(215, 239, 68, 68) else Color.argb(215, 245, 158, 11)
            mk.v1?.background = bg(c1, sel)
            mk.v2?.background = bg(Color.argb(215, 255, 200, 87), sel)
        }

        fun styleAll() { for (m in marks) style(m); style(joy) }

        fun renumber() {
            var n = 0
            for (m in marks) {
                if (m.type == 'M') continue
                n++
                m.v1?.text = if (single) "●" else "$n"
                m.v2?.text = "$n▸"
            }
        }

        fun select(mk: Mk) {
            if (mk.type == 'J') return
            val old = selected
            selected = mk
            if (old != null) style(old)
            style(mk)
            refresh()
        }

        fun trail(): String {
            var n = 0
            val parts = marks.map { m ->
                when (m.type) {
                    'M' -> "${"WASD"[m.x1.toInt().coerceIn(0, 3)]}${String.format(java.util.Locale.US, "%.1f", m.dur / 1000.0)}"
                    'S' -> { n++; "↗$n" }
                    else -> { n++; "●$n" }
                }
            }
            val tail = if (parts.size > 10) listOf("…") + parts.takeLast(10) else parts
            return if (tail.isEmpty()) "(vazio)" else tail.joinToString(" › ")
        }

        fun refresh() {
            stepTxt.text = sec(Macro.moveStepMs(ctx))
            if (single) { infoTxt.text = "Arraste o marcador até o ponto e toque em Salvar"; return }
            trailTxt.text = trail()
            val m = selected
            infoTxt.text = if (m == null) "${marks.size} passos • toque num marcador para editar"
            else "#${marks.indexOf(m) + 1} • " + when {
                m.type == 'S' -> "DESLIZE"
                m.dur >= 300 -> "SEGURAR"
                else -> "TOQUE"
            }
            waitTxt.text = if (m == null) "-" else sec(m.delay)
            durTxt.text = if (m == null) "-" else if (m.type != 'S' && m.dur < 300) "toque" else sec(m.dur)
        }

        // ---------- ações ----------

        fun setTouchable(t: Boolean) {
            fun upd(v: View?, p: WindowManager.LayoutParams?) {
                if (v == null || p == null) return
                p.flags = if (t) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
            }
            for (m in marks) { upd(m.v1, m.p1); upd(m.v2, m.p2) }
            upd(joy.v1, joy.p1)
        }

        fun addMove(d: Int) {
            val stepMs = Macro.moveStepMs(ctx)
            val last = marks.lastOrNull()
            if (last != null && last.type == 'M' && last.x1.toInt() == d && last.delay == 0L) last.dur += stepMs
            else marks.add(Mk('M', d.toFloat(), 0f, delay = 0L, dur = stepMs))
            refresh()
            val svc = TapAccessibilityService.instance
            if (svc != null) {
                setTouchable(false)
                val ok = svc.perform(Step('M', d.toFloat(), 0f, 0f, 0f, stepMs), sz[0], sz[1]) {
                    handler.postDelayed({ setTouchable(true) }, 100)
                }
                if (!ok) setTouchable(true)
            }
        }

        fun addMarker(type: Char) {
            val i = marks.count { it.type != 'M' }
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

        fun dropViews(m: Mk) {
            m.v1?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            m.v2?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            m.v1 = null; m.v2 = null
        }

        fun undoLast() {
            val m = marks.lastOrNull() ?: return
            dropViews(m)
            marks.remove(m)
            if (selected === m) selected = null
            renumber(); refresh(); lines.invalidate()
        }

        fun removeSelected() {
            val m = selected ?: return
            dropViews(m)
            marks.remove(m)
            selected = null
            renumber(); refresh(); lines.invalidate()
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
                    m.type == 'M' -> out.add(Step('M', m.x1, 0f, 0f, 0f, m.dur))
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
            joy.v1?.visibility = if (v && joyShown) View.VISIBLE else View.GONE
            lines.visibility = vis
        }

        fun endTest() {
            if (!testing) return
            testing = false
            stop()
            testBtn?.text = "▶ Testar"
            showMarkers(true)
        }

        fun toggleTest() {
            if (testing) { endTest(); return }
            val steps = toSteps()
            if (steps.isEmpty()) { toast("Nada para testar"); return }
            if (TapAccessibilityService.instance == null) { toast("Ative a acessibilidade primeiro"); return }
            testing = true
            testBtn?.text = "■ Parar teste"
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
                    if (m != null) {
                        if (mode == Macro.FISHPOS) Macro.setFishPos(ctx, m.x1, m.y1)
                        else Macro.setReelPos(ctx, m.x1, m.y1)
                        toast("Ponto salvo")
                    }
                } else {
                    Macro.save(ctx, mode, toSteps())
                    if (joyShown) Macro.setJoy(ctx, joy.x1, joy.y1)
                    toast("Salvo: ${marks.size} passos")
                }
            }
            for (m in marks) dropViews(m)
            dropViews(joy)
            try { wm.removeView(lines) } catch (_: Exception) {}
            try { wm.removeView(panelView) } catch (_: Exception) {}
            editor = null
            root?.visibility = View.VISIBLE
        }

        // ---------- painel do editor ----------

        fun stepperRow(title: String, valueTv: TextView, small: Long, big: Long, onAdj: (Long) -> Unit): LinearLayout {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(ctx).apply { text = title; textSize = 11f; setTextColor(Ui.MUTED) },
                LinearLayout.LayoutParams(0, -2, 1f))
            val minus = btn("−", Ui.GRAY) { onAdj(-small) }
            minus.setOnLongClickListener { onAdj(-big); true }
            val plus = btn("+", Ui.GRAY) { onAdj(small) }
            plus.setOnLongClickListener { onAdj(big); true }
            valueTv.apply { textSize = 12f; setTextColor(Ui.TEXT); gravity = Gravity.CENTER; minWidth = dp(54) }
            row.addView(minus, LinearLayout.LayoutParams(dp(38), -2))
            row.addView(valueTv, LinearLayout.LayoutParams(-2, -2))
            row.addView(plus, LinearLayout.LayoutParams(dp(38), -2))
            return row
        }

        fun buildPanel() {
            panelView.orientation = LinearLayout.VERTICAL
            panelView.setPadding(dp(10), dp(4), dp(10), dp(10))
            panelView.background = Ui.rounded(Color.argb(248, 15, 21, 38), dp(16).toFloat(), Ui.CARD_STROKE, dp(1))

            val handle = TextView(ctx).apply {
                text = "⠿ ARRASTAR  •  ${title()}"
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

            if (single) {
                infoTxt.apply { textSize = 12f; setTextColor(Ui.TEXT); gravity = Gravity.CENTER }
                panelView.addView(infoTxt)
            } else {
                val cols = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val right = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(10), 0, 0, 0)
                }

                infoTxt.apply { textSize = 11f; setTextColor(Ui.TEXT) }
                trailTxt.apply { textSize = 11f; setTextColor(Ui.ACCENT); setPadding(0, dp(2), 0, dp(4)) }
                left.addView(infoTxt)
                left.addView(trailTxt)

                val rowA = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                rowA.addView(btn("+ Toque", Ui.GRAY) { addMarker('T') }, LinearLayout.LayoutParams(0, -2, 1f))
                rowA.addView(btn("+ Deslize", Ui.GRAY) { addMarker('S') },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
                left.addView(rowA)
                val rowB = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                rowB.addView(btn("↩ Desfazer", Ui.GRAY) { undoLast() }, LinearLayout.LayoutParams(0, -2, 1f))
                rowB.addView(btn("Remover", Color.rgb(120, 30, 40)) { removeSelected() },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
                left.addView(rowB, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
                left.addView(stepperRow("Espera antes", waitTxt, 250L, 1000L) { adjustWait(it) },
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
                left.addView(stepperRow("Duração", durTxt, 250L, 1000L) { adjustDur(it) },
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })

                right.addView(TextView(ctx).apply { text = "ANDAR"; textSize = 10f; setTextColor(Ui.MUTED) })
                right.addView(buildPad { d -> addMove(d) })
                right.addView(stepperRow("Passo", stepTxt, 100L, 500L) { dlt ->
                    Macro.setMoveStepMs(ctx, (Macro.moveStepMs(ctx) + dlt).coerceIn(100L, 3000L).toInt())
                    refresh()
                }, LinearLayout.LayoutParams(dp(150), -2).apply { topMargin = dp(4) })
                right.addView(btn("⌖ Analógico", Ui.GRAY) {
                    joyShown = !joyShown
                    joy.v1?.visibility = if (joyShown) View.VISIBLE else View.GONE
                }, LinearLayout.LayoutParams(dp(150), -2).apply { topMargin = dp(4) })

                cols.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
                cols.addView(right, LinearLayout.LayoutParams(-2, -2))
                panelView.addView(cols)
            }

            val rowC = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            if (!single) {
                val tb = btn("▶ Testar", Ui.GRAY) { toggleTest() }
                testBtn = tb
                rowC.addView(tb, LinearLayout.LayoutParams(0, -2, 1f))
            }
            rowC.addView(btn("✔ Salvar", Ui.GREEN) { close(true) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = if (single) 0 else dp(4) })
            rowC.addView(btn("✖", Color.rgb(120, 30, 40)) { close(false) },
                LinearLayout.LayoutParams(dp(52), -2).apply { leftMargin = dp(4) })
            panelView.addView(rowC, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

            wm.addView(panelView, panelParams)
        }
    }

    override fun onDestroy() {
        stop()
        editor?.close(false)
        root?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }
}
