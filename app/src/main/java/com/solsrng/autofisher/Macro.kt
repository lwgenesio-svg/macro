package com.solsrng.autofisher

import android.content.Context
import android.util.DisplayMetrics
import android.view.WindowManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Um passo gravado.
 * type: T=toque, H=segurar, S=deslizar, W=esperar, M=andar (x1 = direção 0 W, 1 A, 2 S, 3 D; dur = tempo).
 * Coordenadas em fração da tela (0..1).
 */
data class Step(
    val type: Char,
    val x1: Float = 0f, val y1: Float = 0f,
    val x2: Float = 0f, val y2: Float = 0f,
    val dur: Long = 0L
) {
    fun encode() = "$type,$x1,$y1,$x2,$y2,$dur"

    fun describe(): String {
        fun p(v: Float) = (v * 100).toInt()
        fun sec(ms: Long) = String.format(Locale.US, "%.1fs", ms / 1000.0)
        return when (type) {
            'T' -> "Toque em (${p(x1)}%, ${p(y1)}%)"
            'S' -> "Deslizar (${p(x1)}%, ${p(y1)}%) para (${p(x2)}%, ${p(y2)}%) - ${sec(dur)}"
            'H' -> "Segurar (${p(x1)}%, ${p(y1)}%) - ${sec(dur)}"
            'M' -> "Andar ${"WASD"[x1.toInt().coerceIn(0, 3)]} por ${sec(dur)}"
            else -> "Esperar ${sec(dur)}"
        }
    }

    companion object {
        fun decode(s: String): Step? = try {
            val p = s.split(",")
            Step(p[0][0], p[1].toFloat(), p[2].toFloat(), p[3].toFloat(), p[4].toFloat(), p[5].toLong())
        } catch (e: Exception) {
            null
        }
    }
}

object Macro {
    const val RESET = "reset"      // resetar o personagem (volta ao ponto base)
    const val GO = "go"            // do ponto base até o local de pesca
    const val SELL = "sell"        // do ponto base até o vendedor + vender
    const val FISHPOS = "fishpos"  // botão de pescar
    const val REELPOS = "reelpos"  // toque durante o minigame

    private fun prefs(c: Context) = c.getSharedPreferences("macro", Context.MODE_PRIVATE)

    fun load(c: Context, key: String): List<Step> =
        (prefs(c).getString(key, "") ?: "").split(";").mapNotNull { if (it.isBlank()) null else Step.decode(it) }

    fun save(c: Context, key: String, steps: List<Step>) {
        prefs(c).edit().putString(key, steps.joinToString(";") { it.encode() }).apply()
    }

    fun clearAll(c: Context) {
        prefs(c).edit().remove(RESET).remove(GO).remove(SELL)
            .remove("fx").remove("fy").remove("rx").remove("ry").remove("jx").remove("jy").apply()
    }

    // ---- pontos de toque ----
    fun hasFishPos(c: Context) = prefs(c).contains("fx")
    fun fishX(c: Context) = prefs(c).getFloat("fx", 0.415f)
    fun fishY(c: Context) = prefs(c).getFloat("fy", 0.753f)
    fun setFishPos(c: Context, x: Float, y: Float) { prefs(c).edit().putFloat("fx", x).putFloat("fy", y).apply() }
    fun clearFishPos(c: Context) { prefs(c).edit().remove("fx").remove("fy").apply() }

    fun hasReelPos(c: Context) = prefs(c).contains("rx")
    fun reelX(c: Context) = if (hasReelPos(c)) prefs(c).getFloat("rx", 0.5f) else fishX(c)
    fun reelY(c: Context) = if (hasReelPos(c)) prefs(c).getFloat("ry", 0.71f) else fishY(c)
    fun setReelPos(c: Context, x: Float, y: Float) { prefs(c).edit().putFloat("rx", x).putFloat("ry", y).apply() }
    fun clearReelPos(c: Context) { prefs(c).edit().remove("rx").remove("ry").apply() }

    // ---- analógico (WASD) ----
    fun joyCalibrated(c: Context) = prefs(c).contains("jx")
    fun joyX(c: Context) = prefs(c).getFloat("jx", 0.14f)
    fun joyY(c: Context) = prefs(c).getFloat("jy", 0.70f)
    fun joyR(c: Context) = 0.09f
    fun setJoy(c: Context, x: Float, y: Float) { prefs(c).edit().putFloat("jx", x).putFloat("jy", y).apply() }

    fun moveStepMs(c: Context) = prefs(c).getInt("moveStep", 500).toLong()
    fun setMoveStepMs(c: Context, v: Int) { prefs(c).edit().putInt("moveStep", v).apply() }

    // ---- ajustes ----
    fun intervalMs(c: Context) = prefs(c).getInt("interval", 900).toLong()
    fun setIntervalMs(c: Context, v: Int) { prefs(c).edit().putInt("interval", v).apply() }

    fun sellMinutes(c: Context) = prefs(c).getInt("sellMin", 10)
    fun setSellMinutes(c: Context, v: Int) { prefs(c).edit().putInt("sellMin", v).apply() }

    fun resetWaitSec(c: Context) = prefs(c).getInt("resetWait", 5)
    fun setResetWaitSec(c: Context, v: Int) { prefs(c).edit().putInt("resetWait", v).apply() }

    fun sensitivity(c: Context) = prefs(c).getInt("sens", 50)
    fun setSensitivity(c: Context, v: Int) { prefs(c).edit().putInt("sens", v).apply() }

    fun maxBusySec(c: Context) = prefs(c).getInt("maxBusy", 60)
    fun setMaxBusySec(c: Context, v: Int) { prefs(c).edit().putInt("maxBusy", v).apply() }

    fun opacity(c: Context) = prefs(c).getInt("opacity", 90)
    fun setOpacity(c: Context, v: Int) { prefs(c).edit().putInt("opacity", v).apply() }

    @Suppress("DEPRECATION")
    fun realSize(c: Context): IntArray {
        val dm = DisplayMetrics()
        (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return intArrayOf(dm.widthPixels, dm.heightPixels)
    }
}

/** Registro simples das últimas ações, mostrado na aba REGISTRO. */
object Logger {
    private val lines = ArrayList<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Synchronized fun add(s: String) {
        lines.add("${fmt.format(Date())}  $s")
        while (lines.size > 120) lines.removeAt(0)
    }

    @Synchronized fun text(): String = if (lines.isEmpty()) "Nada registrado ainda." else lines.reversed().joinToString("\n")
    @Synchronized fun clear() { lines.clear() }
}
