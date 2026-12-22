package com.solsrng.autofisher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val REQ_CAPTURE = 41
    private val REQ_NOTIF = 42

    private val pages = ArrayList<View>()
    private val tabs = ArrayList<TextView>()
    private val counts = HashMap<String, TextView>()
    private val handler = Handler(Looper.getMainLooper())
    private var resumed = false

    private lateinit var accState: TextView
    private lateinit var ovState: TextView
    private lateinit var capState: TextView
    private lateinit var capBtn: Button
    private lateinit var calText: TextView
    private lateinit var logText: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun label(s: String, size: Float = 14f, color: Int = Ui.TEXT) =
        TextView(this).apply { text = s; textSize = size; setTextColor(color) }

    private fun bigButton(s: String, bg: Int = Ui.ACCENT, fg: Int = Color.parseColor("#04212A"), onClick: () -> Unit) =
        Button(this).apply {
            text = s; textSize = 15f; setTextColor(fg); isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
            background = Ui.rounded(bg, dp(14).toFloat())
            setPadding(dp(12), dp(14), dp(12), dp(14))
            setOnClickListener { onClick() }
        }

    private fun smallButton(s: String, bg: Int = Ui.GRAY, onClick: () -> Unit) =
        Button(this).apply {
            text = s; textSize = 12f; setTextColor(Color.WHITE); isAllCaps = false
            background = Ui.rounded(bg, dp(10).toFloat())
            minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { onClick() }
        }

    private fun card(title: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = Ui.rounded(Ui.CARD, dp(18).toFloat(), Ui.CARD_STROKE, dp(1))
            addView(label(title.uppercase(), 11f, Ui.MUTED).apply { letterSpacing = 0.08f })
        }

    private fun LinearLayout.addTop(v: View, top: Int = 12) {
        addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })
    }

    private fun slider(parent: LinearLayout, title: (Int) -> String, min: Int, max: Int, cur: Int, onChange: (Int) -> Unit) {
        val t = label(title(cur), 14f)
        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = (cur - min).coerceIn(0, max - min)
        sb.progressTintList = ColorStateList.valueOf(Ui.ACCENT)
        sb.thumbTintList = ColorStateList.valueOf(Ui.ACCENT)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) {
                t.text = title(p + min); onChange(p + min)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        parent.addTop(t, 16)
        parent.addView(sb)
    }

    /** Linha com título, estado e botão de ação. */
    private fun statusRow(parent: LinearLayout, title: String, hint: String, action: String, onClick: () -> Unit): Pair<TextView, Button> {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(title, 15f))
        val st = label("", 12f, Ui.MUTED)
        col.addView(st)
        col.addView(label(hint, 11f, Ui.MUTED))
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        val b = smallButton(action, Ui.BLUE) { onClick() }
        row.addView(b)
        parent.addTop(row, 14)
        return Pair(st, b)
    }

    private fun routeRow(parent: LinearLayout, title: String, key: String, actionLabel: String, action: () -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(title, 15f))
        val c = label("", 12f, Ui.MUTED)
        counts[key] = c
        col.addView(c)
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(smallButton(actionLabel) { action() })
        parent.addTop(row, 14)
    }

    private fun newPage(): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
        }
        val sv = ScrollView(this).apply { addView(col); visibility = View.GONE }
        pages.add(sv)
        return col
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
        }

        // ----- cabeçalho -----
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(22), dp(16), dp(10))
        }
        val icon = ImageView(this)
        icon.setImageResource(R.mipmap.ic_launcher)
        header.addView(icon, LinearLayout.LayoutParams(dp(52), dp(52)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(label("Sol's RNG Auto Fisher", 20f).apply { setTypeface(typeface, Typeface.BOLD) })
        titles.addView(label("pesca lendo a tela • v5.0", 12f, Ui.MUTED))
        header.addView(titles, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(12) })
        screen.addView(header)

        val content = FrameLayout(this)
        screen.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        // =============== INÍCIO ===============
        val home = newPage()
        val perms = card("Permissões")
        val a = statusRow(perms, "Acessibilidade", "Para tocar e andar no jogo", "Ativar") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        accState = a.first
        val o = statusRow(perms, "Sobreposição", "Para mostrar o botão flutuante", "Permitir") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else toast("Sobreposição já permitida")
        }
        ovState = o.first
        val c = statusRow(perms, "Captura de tela", "Escolha \"Tela inteira\" ao ligar", "Ligar") { toggleCapture() }
        capState = c.first
        capBtn = c.second
        home.addTop(perms, 6)

        home.addTop(bigButton("MOSTRAR BOTÃO FLUTUANTE") {
            if (!Settings.canDrawOverlays(this)) toast("Permita a sobreposição primeiro")
            else {
                startService(Intent(this, FloatingControlService::class.java))
                toast("Abra o Roblox e toque na bolha")
            }
        }, 16)

        val quick = card("Primeira vez? Siga esta ordem")
        quick.addTop(label(
            "1. Ative as três permissões acima.\n" +
            "2. Abra o Sol's RNG e toque na bolha flutuante.\n" +
            "3. Em ✎ Passos, grave: resetar, ir ao local, botão pescar, toque do minigame e vender.\n" +
            "4. Vá até o local de pesca, com o botão Pescar visível, e toque em ⌖ Calibrar.\n" +
            "5. Toque em ▶ Iniciar.",
            13f, Ui.TEXT), 10)
        home.addTop(quick, 14)

        val look = card("Janela flutuante")
        slider(look, { "Opacidade: $it%" }, 30, 100, Macro.opacity(this)) { Macro.setOpacity(this, it) }
        look.addTop(label("Vale na próxima vez que mostrar o botão flutuante.", 11f, Ui.MUTED), 6)
        home.addTop(look, 14)

        // =============== PESCA ===============
        val fish = newPage()
        val calCard = card("Calibração automática")
        calText = label("", 13f)
        calCard.addTop(calText, 10)
        calCard.addTop(label(
            "A calibração lança a vara uma vez e observa quais partes da tela mudam (minigame e resultado). " +
            "Depois a pesca usa isso para saber se está pescando ou parado. Faça no local de pesca, com o botão Pescar visível, " +
            "pela bolha flutuante (⌖ Calibrar). Refaça se mudar a orientação ou a interface do jogo.",
            12f, Ui.MUTED), 8)
        calCard.addTop(smallButton("APAGAR CALIBRAÇÃO") {
            CalibStore.clear(this); refresh(); toast("Calibração apagada")
        }, 12)
        fish.addTop(calCard, 6)

        val pts = card("Pontos de toque")
        routeRow(pts, "Botão pescar", Macro.FISHPOS, "Redefinir") {
            Macro.clearFishPos(this); refresh(); toast("Ponto apagado. Defina de novo pela bolha.")
        }
        routeRow(pts, "Toque do minigame", Macro.REELPOS, "Redefinir") {
            Macro.clearReelPos(this); refresh(); toast("Apagado. Vai usar o botão pescar.")
        }
        fish.addTop(pts, 14)

        val adj = card("Ajustes da pesca")
        slider(adj, { "Sensibilidade: $it% do pico (menor = mais sensível)" }, 20, 80, Macro.sensitivity(this)) {
            Macro.setSensitivity(this, it)
        }
        slider(adj, { "Intervalo entre toques: $it ms" }, 300, 3000, Macro.intervalMs(this).toInt()) {
            Macro.setIntervalMs(this, it)
        }
        slider(adj, { if (it == 0) "Vender: só quando o inventário encher" else "Vender a cada $it min (ou ao encher)" }, 0, 30, Macro.sellMinutes(this)) {
            Macro.setSellMinutes(this, it)
        }
        slider(adj, { "Tempo máximo preso: $it s" }, 15, 120, Macro.maxBusySec(this)) {
            Macro.setMaxBusySec(this, it)
        }
        fish.addTop(adj, 14)

        // =============== CAMINHO ===============
        val path = newPage()
        val routes = card("Passos do ciclo")
        routeRow(routes, "1. Resetar personagem", Macro.RESET, "Editar") { editPhase(Macro.RESET, "Resetar personagem") }
        routeRow(routes, "2. Ir ao local de pesca", Macro.GO, "Editar") { editPhase(Macro.GO, "Ir ao local de pesca") }
        routeRow(routes, "5. Vender os peixes", Macro.SELL, "Editar") { editPhase(Macro.SELL, "Vender os peixes") }
        routes.addTop(label(
            "Todo caminho parte do ponto base, depois de resetar o personagem. " +
            "Grave pela bolha flutuante (✎ Passos): use as teclas WASD para andar e + Toque para botões.",
            12f, Ui.MUTED), 12)
        path.addTop(routes, 6)

        val move = card("Andar (WASD)")
        slider(move, { "Duração de cada toque no WASD: ${it} ms" }, 100, 2000, Macro.moveStepMs(this).toInt()) {
            Macro.setMoveStepMs(this, it)
        }
        slider(move, { "Espera após resetar: $it s" }, 1, 15, Macro.resetWaitSec(this)) {
            Macro.setResetWaitSec(this, it)
        }
        move.addTop(label("O WASD arrasta o analógico do Roblox. Posicione o ⌖ no centro dele ao editar um passo.", 12f, Ui.MUTED), 10)
        path.addTop(move, 14)

        path.addTop(smallButton("APAGAR TODOS OS PASSOS", Color.parseColor("#7F1D1D")) {
            AlertDialog.Builder(this)
                .setTitle("Apagar passos?")
                .setMessage("Isso apaga resetar, ir ao local, vender e os pontos de toque.")
                .setPositiveButton("Apagar") { _, _ -> Macro.clearAll(this); refresh() }
                .setNegativeButton("Cancelar", null)
                .show()
        }, 16)

        // =============== REGISTRO ===============
        val reg = newPage()
        val regCard = card("Registro")
        logText = label("", 12f, Ui.TEXT).apply { typeface = Typeface.MONOSPACE }
        regCard.addTop(logText, 10)
        regCard.addTop(smallButton("LIMPAR") { Logger.clear(); refresh() }, 12)
        reg.addTop(regCard, 6)
        reg.addTop(label("Macros podem violar as regras do Roblox e levar a punição da conta. Use por sua conta e risco.", 11f, Ui.MUTED), 16)

        for (p in pages) content.addView(p, FrameLayout.LayoutParams(-1, -1))

        // ----- barra de abas -----
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Ui.CARD)
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val names = listOf("Início", "Pesca", "Caminho", "Registro")
        names.forEachIndexed { i, n ->
            val t = TextView(this).apply {
                text = n; textSize = 13f; gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(12))
                setOnClickListener { showTab(i) }
            }
            tabs.add(t)
            bar.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(2); rightMargin = dp(2) })
        }
        screen.addView(bar, LinearLayout.LayoutParams(-1, -2))

        setContentView(screen)
        showTab(0)
    }

    private fun showTab(i: Int) {
        pages.forEachIndexed { idx, p -> p.visibility = if (idx == i) View.VISIBLE else View.GONE }
        tabs.forEachIndexed { idx, t ->
            val sel = idx == i
            t.setTextColor(if (sel) Color.parseColor("#04212A") else Ui.MUTED)
            t.setTypeface(null, if (sel) Typeface.BOLD else Typeface.NORMAL)
            t.background = if (sel) Ui.rounded(Ui.ACCENT, dp(12).toFloat()) else null
        }
        refresh()
    }

    // ---------- captura de tela ----------

    private fun toggleCapture() {
        if (ScreenGrabber.active) {
            startService(Intent(this, CaptureService::class.java).setAction("stop"))
            handler.postDelayed({ refresh() }, 400)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            return
        }
        askCapture()
    }

    private fun askCapture() {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF) askCapture()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAPTURE) {
            if (resultCode == RESULT_OK && data != null) {
                val i = Intent(this, CaptureService::class.java).putExtra("code", resultCode).putExtra("data", data)
                startForegroundService(i)
                handler.postDelayed({ refresh() }, 700)
            } else {
                toast("Captura de tela não permitida")
            }
        }
    }

    // ---------- edição de passos ----------

    private fun editPhase(key: String, title: String) {
        val steps = Macro.load(this, key).toMutableList()
        if (steps.isEmpty()) { toast("Nada gravado ainda"); return }
        val items = steps.mapIndexed { i, s -> "${i + 1}. ${s.describe()}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("$title: toque num passo para apagar")
            .setItems(items) { _, which ->
                steps.removeAt(which)
                Macro.save(this, key, steps)
                refresh()
                if (steps.isNotEmpty()) editPhase(key, title)
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    // ---------- ciclo de vida ----------

    private val ticker = object : Runnable {
        override fun run() {
            if (!resumed) return
            refresh()
            handler.postDelayed(this, 1500)
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        handler.post(ticker)
    }

    override fun onPause() {
        resumed = false
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    private fun setState(tv: TextView, ok: Boolean, on: String, off: String) {
        tv.text = if (ok) "✔ $on" else "✘ $off"
        tv.setTextColor(if (ok) Color.parseColor("#4ADE80") else Color.parseColor("#F87171"))
    }

    private fun refresh() {
        setState(accState, TapAccessibilityService.instance != null, "Ativada", "Desativada")
        setState(ovState, Settings.canDrawOverlays(this), "Permitida", "Não permitida")
        setState(capState, ScreenGrabber.active, "Capturando", "Desligada")
        capBtn.text = if (ScreenGrabber.active) "Desligar" else "Ligar"
        calText.text = CalibStore.summary(this)

        fun n(k: String): String {
            val c = Macro.load(this, k).count { it.type != 'W' }
            return if (c == 0) "não gravado" else "$c passos gravados"
        }
        counts[Macro.RESET]?.text = n(Macro.RESET)
        counts[Macro.GO]?.text = n(Macro.GO)
        counts[Macro.SELL]?.text = n(Macro.SELL)
        counts[Macro.FISHPOS]?.text = if (Macro.hasFishPos(this)) "definido" else "padrão (centro da tela)"
        counts[Macro.REELPOS]?.text = if (Macro.hasReelPos(this)) "definido" else "usa o botão pescar"
        logText.text = Logger.text()
    }
}
