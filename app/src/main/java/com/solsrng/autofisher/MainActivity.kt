package com.solsrng.autofisher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var info: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(s: String, size: Float = 14f, color: Int = Color.LTGRAY) =
        TextView(this).apply { text = s; textSize = size; setTextColor(color) }

    private fun button(s: String, bg: Int = Color.rgb(180, 25, 35), onClick: () -> Unit) =
        Button(this).apply {
            text = s; setTextColor(Color.WHITE); setBackgroundColor(bg)
            setOnClickListener { onClick() }
        }

    private fun LinearLayout.addTop(v: android.view.View, top: Int = 8) {
        addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })
    }

    private fun slider(root: LinearLayout, title: (Int) -> String, min: Int, max: Int, cur: Int, onChange: (Int) -> Unit) {
        val t = label(title(cur), 14f, Color.WHITE)
        val sb = SeekBar(this)
        sb.max = max - min
        sb.progress = cur - min
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) {
                t.text = title(p + min); onChange(p + min)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        root.addTop(t, 14)
        root.addView(sb)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(18), dp(14), dp(24))
            setBackgroundColor(Color.rgb(16, 16, 16))
        }
        root.addView(label("SOL'S RNG", 26f, Color.rgb(255, 48, 48)).apply { gravity = Gravity.CENTER })
        root.addView(label("AUTO FISHER • MACRO COMPLETO", 14f).apply { gravity = Gravity.CENTER })

        status = label("", 14f, Color.WHITE)
        root.addTop(status, 16)

        root.addTop(button("1 • ATIVAR ACESSIBILIDADE") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addTop(button("2 • PERMITIR SOBREPOSIÇÃO") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else Toast.makeText(this, "Sobreposição já permitida", Toast.LENGTH_SHORT).show()
        })

        slider(root, { "Tempo pescando por ciclo: $it min" }, 1, 30, Macro.fishMinutes(this)) {
            Macro.setFishMinutes(this, it)
        }
        slider(root, { "Intervalo entre toques da pesca: ${it} ms" }, 300, 3000, Macro.intervalMs(this).toInt()) {
            Macro.setIntervalMs(this, it)
        }

        info = label("", 13f)
        root.addTop(info, 16)

        root.addTop(button("3 • MOSTRAR BOTÃO FLUTUANTE") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Ative a sobreposição primeiro", Toast.LENGTH_LONG).show()
            } else {
                startService(Intent(this, FloatingControlService::class.java))
                Toast.makeText(this, "Abra o Roblox e use o botão flutuante", Toast.LENGTH_LONG).show()
            }
        }, 16)
        root.addTop(button("LIMPAR TODAS AS GRAVAÇÕES", Color.DKGRAY) {
            Macro.clearAll(this); refresh()
        })

        root.addTop(label(
            "COMO USAR\n" +
            "1. Mostre o botão flutuante e abra o Roblox no Sol's RNG.\n" +
            "2. No botão flutuante, toque em ⚙ GRAVAR e grave, nesta ordem:\n" +
            "   • IR AO LOCAL: faça o caminho até a área de pesca (deslize no analógico, toque em botões de teleporte, etc.).\n" +
            "   • PONTO DA PESCA: toque onde fica o \"Click / Touch Screen to Reel\".\n" +
            "   • VENDER: caminho/toques até o vendedor e a venda dos peixes.\n" +
            "   • VOLTAR: caminho de volta ao local de pesca.\n" +
            "3. Use ⏱ +2s durante a gravação para esperar menus abrirem.\n" +
            "4. Toque em ▶ INICIAR: ele vai ao local, pesca pelo tempo configurado, vende, volta e repete. ■ PARAR interrompe.\n\n" +
            "Dica: para andar, grave um deslize lento no analógico; o tempo do deslize vira o tempo de caminhada.\n" +
            "Aviso: macros podem violar as regras do Roblox e resultar em punição da conta. Use por sua conta e risco.",
            12f), 20)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        val acc = if (TapAccessibilityService.instance != null) "✔" else "✘"
        val ov = if (Settings.canDrawOverlays(this)) "✔" else "✘"
        status.text = "Acessibilidade: $acc    Sobreposição: $ov"
        fun n(k: String) = Macro.load(this, k).size
        info.text = "Gravações:\n" +
            "• Ir ao local: ${n(Macro.GO)} passos\n" +
            "• Ponto da pesca: ${if (Macro.hasFishPos(this)) "definido" else "padrão (centro, 71%)"}\n" +
            "• Vender: ${n(Macro.SELL)} passos\n" +
            "• Voltar: ${n(Macro.BACK)} passos"
    }
}
