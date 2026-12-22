package com.solsrng.autofisher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var pillAcc: TextView
    private lateinit var pillOv: TextView
    private val counts = HashMap<String, TextView>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun label(s: String, size: Float = 14f, color: Int = Color.LTGRAY) =
        TextView(this).apply { text = s; textSize = size; setTextColor(color) }

    private fun bigButton(s: String, bg: Int = Ui.RED, onClick: () -> Unit) =
        Button(this).apply {
            text = s; textSize = 15f; setTextColor(Color.WHITE)
            background = Ui.rounded(bg, dp(14).toFloat())
            setPadding(dp(12), dp(14), dp(12), dp(14))
            setOnClickListener { onClick() }
        }

    private fun smallButton(s: String, onClick: () -> Unit) =
        Button(this).apply {
            text = s; textSize = 11f; setTextColor(Color.WHITE)
            background = Ui.rounded(Ui.GRAY, dp(10).toFloat())
            minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { onClick() }
        }

    private fun card(title: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = Ui.rounded(Ui.CARD, dp(18).toFloat(), Ui.CARD_STROKE, dp(1))
            addView(label(title.uppercase(), 12f, Ui.MUTED))
        }

    private fun LinearLayout.addTop(v: View, top: Int = 12) {
        addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })
    }

    private fun pill(): TextView = TextView(this).apply {
        textSize = 13f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        setPadding(dp(8), dp(12), dp(8), dp(12))
    }

    private fun slider(parent: LinearLayout, title: (Int) -> String, min: Int, max: Int, cur: Int, onChange: (Int) -> Unit) {
        val t = label(title(cur), 14f, Color.WHITE)
        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = cur - min
        sb.progressTintList = ColorStateList.valueOf(Ui.RED)
        sb.thumbTintList = ColorStateList.valueOf(Ui.RED)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) {
                t.text = title(p + min); onChange(p + min)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        parent.addTop(t, 14)
        parent.addView(sb)
    }

    private fun recRow(parent: LinearLayout, title: String, key: String, actionLabel: String, action: () -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(title, 15f, Color.WHITE))
        val c = label("", 12f, Ui.MUTED)
        counts[key] = c
        col.addView(c)
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(smallButton(actionLabel, action))
        parent.addTop(row, 14)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(28))
            setBackgroundColor(Ui.BG)
        }

        // ----- cabeçalho -----
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val icon = ImageView(this)
        icon.setImageResource(R.mipmap.ic_launcher)
        header.addView(icon, LinearLayout.LayoutParams(dp(56), dp(56)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(label("Sol's RNG", 24f, Color.WHITE).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) })
        titles.addView(label("Auto Fisher • marcadores e reset", 13f, Ui.MUTED))
        header.addView(titles, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(12) })
        root.addView(header)

        // ----- permissões -----
        val perms = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        pillAcc = pill().apply {
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        pillOv = pill().apply {
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else toast("Sobreposição já permitida")
            }
        }
        perms.addView(pillAcc, LinearLayout.LayoutParams(0, -2, 1f))
        perms.addView(pillOv, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(10) })
        root.addTop(perms, 20)
        root.addTop(label("Toque em uma permissão marcada com ✘ para ativá-la.", 11f, Ui.MUTED), 6)

        root.addTop(bigButton("MOSTRAR BOTÃO FLUTUANTE") {
            if (!Settings.canDrawOverlays(this)) {
                toast("Ative a sobreposição primeiro")
            } else {
                startService(Intent(this, FloatingControlService::class.java))
                toast("Abra o Roblox e use o botão flutuante")
            }
        }, 16)

        // ----- gravações -----
        val rec = card("Passos do ciclo")
        recRow(rec, "1. Resetar personagem", Macro.RESET, "EDITAR") { editPhase(Macro.RESET, "Resetar personagem") }
        recRow(rec, "2. Ir ao local de pesca", Macro.GO, "EDITAR") { editPhase(Macro.GO, "Ir ao local de pesca") }
        recRow(rec, "3. Ponto da pesca", Macro.FISHPOS, "REDEFINIR") {
            Macro.clearFishPos(this); refresh(); toast("Ponto apagado. Defina de novo pelo botão flutuante.")
        }
        recRow(rec, "4. Vender os peixes", Macro.SELL, "EDITAR") { editPhase(Macro.SELL, "Vender os peixes") }
        root.addTop(rec, 18)

        // ----- ajustes -----
        val adj = card("Ajustes")
        slider(adj, { "Tempo pescando por ciclo: $it min" }, 1, 30, Macro.fishMinutes(this)) {
            Macro.setFishMinutes(this, it)
        }
        slider(adj, { "Intervalo entre toques: $it ms" }, 300, 3000, Macro.intervalMs(this).toInt()) {
            Macro.setIntervalMs(this, it)
        }
        slider(adj, { "Espera após resetar: $it s" }, 1, 15, Macro.resetWaitSec(this)) {
            Macro.setResetWaitSec(this, it)
        }
        slider(adj, { "Opacidade da janela flutuante: $it%" }, 30, 100, Macro.opacity(this)) {
            Macro.setOpacity(this, it)
        }
        adj.addTop(label("A opacidade vale na próxima vez que mostrar o botão flutuante.", 11f, Ui.MUTED), 6)
        root.addTop(adj, 14)

        // ----- como usar -----
        val how = card("Como funciona")
        how.addTop(label(
            "O ciclo sempre parte de um ponto base: o personagem é resetado e depois segue o caminho gravado.\n\n" +
            "1. Mostre o botão flutuante e abra o Sol's RNG.\n" +
            "2. Toque em ⚙ EDITAR PASSOS e escolha um passo.\n" +
            "3. Use + TOQUE e + DESLIZE para criar marcadores numerados e arraste cada um até o lugar certo. O jogo continua funcionando por baixo, então abra o menu do jogo para ver onde colocar.\n" +
            "4. Toque num marcador para ajustar a espera antes dele e a duração (+ e −; segure para mudar de 1 em 1 segundo).\n" +
            "5. ▶ TESTAR executa só aquele passo. ✔ SALVAR guarda.\n" +
            "6. Passo 1: menu do jogo > resetar personagem. Passo 2: caminho do ponto base até a pesca. Passo 3: o ponto onde toca para pescar. Passo 4: caminho até o vendedor e a venda.\n" +
            "7. ▶ INICIAR roda: resetar, ir, pescar, resetar, vender, resetar, ir, pescar...",
            13f, Color.LTGRAY), 10)
        root.addTop(how, 14)

        // ----- rodapé -----
        root.addTop(smallButton("LIMPAR TODAS AS GRAVAÇÕES") {
            AlertDialog.Builder(this)
                .setTitle("Limpar gravações?")
                .setMessage("Isso apaga todos os passos gravados.")
                .setPositiveButton("Apagar") { _, _ -> Macro.clearAll(this); refresh() }
                .setNegativeButton("Cancelar", null)
                .show()
        }, 18)
        root.addTop(label("Macros podem violar as regras do Roblox e levar a punição da conta. Use por sua conta e risco.", 11f, Ui.MUTED), 14)
        root.addTop(label("v4.0", 11f, Ui.MUTED).apply { gravity = Gravity.CENTER }, 8)

        setContentView(ScrollView(this).apply { addView(root); setBackgroundColor(Ui.BG) })
    }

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

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        val accOk = TapAccessibilityService.instance != null
        val ovOk = Settings.canDrawOverlays(this)
        pillAcc.text = if (accOk) "✔ Acessibilidade" else "✘ Acessibilidade"
        pillAcc.background = Ui.rounded(if (accOk) Ui.OK_BG else Ui.BAD_BG, dp(12).toFloat())
        pillOv.text = if (ovOk) "✔ Sobreposição" else "✘ Sobreposição"
        pillOv.background = Ui.rounded(if (ovOk) Ui.OK_BG else Ui.BAD_BG, dp(12).toFloat())

        fun n(k: String): String {
            val c = Macro.load(this, k).count { it.type != 'W' }
            return if (c == 0) "não gravado" else "$c passos gravados"
        }
        counts[Macro.RESET]?.text = n(Macro.RESET)
        counts[Macro.GO]?.text = n(Macro.GO)
        counts[Macro.SELL]?.text = n(Macro.SELL)
                counts[Macro.FISHPOS]?.text = if (Macro.hasFishPos(this)) "definido" else "padrão (centro da tela)"
    }
}
