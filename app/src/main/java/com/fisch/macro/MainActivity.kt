package com.fisch.macro
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48); setBackgroundColor(0xFF0B3D5C.toInt()) }
        fun label(t: String, size: Float) = box.addView(android.widget.TextView(this).apply {
            text = t; textSize = size; setTextColor(-1); setPadding(0, 0, 0, 32) })
        label("🎣 Isca Auto", 30f)
        label("Siga os passos 1 e 2, abra o Fisch e calibre com a barra de pesca visível.", 16f)
        fun button(t: String, f: () -> Unit) = box.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        button("1. Ativar acessibilidade") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        button("2. Permitir captura da tela") {
            startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), 1)
        }
        setContentView(box)
    }
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (res == RESULT_OK && data != null)
            startForegroundService(Intent(this, CaptureService::class.java).putExtra("res", res).putExtra("data", data))
    }
}
