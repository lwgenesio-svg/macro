package com.solsrng.autofisher

import android.content.Context
import android.util.DisplayMetrics
import android.view.WindowManager

/** Um passo gravado. type: T=toque, S=deslizar, H=segurar, W=esperar. Coordenadas em fração da tela (0..1). */
data class Step(
    val type: Char,
    val x1: Float = 0f, val y1: Float = 0f,
    val x2: Float = 0f, val y2: Float = 0f,
    val dur: Long = 0L
) {
    fun encode() = "$type,$x1,$y1,$x2,$y2,$dur"

    fun describe(): String {
        fun p(v: Float) = (v * 100).toInt()
        fun sec(ms: Long) = String.format(java.util.Locale.US, "%.1fs", ms / 1000.0)
        return when (type) {
            'T' -> "Toque em (${p(x1)}%, ${p(y1)}%)"
            'S' -> "Deslizar (${p(x1)}%, ${p(y1)}%) para (${p(x2)}%, ${p(y2)}%) - ${sec(dur)}"
            'H' -> "Segurar (${p(x1)}%, ${p(y1)}%) - ${sec(dur)}"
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
    const val RESET = "reset"  // resetar o personagem (volta ao ponto base)
    const val GO = "go"        // do ponto base até o local de pesca
    const val SELL = "sell"    // do ponto base até o vendedor + vender
    const val FISHPOS = "fishpos"

    private fun prefs(c: Context) = c.getSharedPreferences("macro", Context.MODE_PRIVATE)

    fun load(c: Context, key: String): List<Step> =
        (prefs(c).getString(key, "") ?: "").split(";").mapNotNull { if (it.isBlank()) null else Step.decode(it) }

    fun save(c: Context, key: String, steps: List<Step>) {
        prefs(c).edit().putString(key, steps.joinToString(";") { it.encode() }).apply()
    }

    fun clearAll(c: Context) {
        prefs(c).edit().remove(RESET).remove(GO).remove(SELL).remove("fx").remove("fy").apply()
    }

    fun clearFishPos(c: Context) { prefs(c).edit().remove("fx").remove("fy").apply() }
    fun hasFishPos(c: Context) = prefs(c).contains("fx")
    fun fishX(c: Context) = prefs(c).getFloat("fx", 0.5f)
    fun fishY(c: Context) = prefs(c).getFloat("fy", 0.71f)
    fun setFishPos(c: Context, x: Float, y: Float) {
        prefs(c).edit().putFloat("fx", x).putFloat("fy", y).apply()
    }

    fun intervalMs(c: Context) = prefs(c).getInt("interval", 900).toLong()
    fun setIntervalMs(c: Context, v: Int) { prefs(c).edit().putInt("interval", v).apply() }

    fun resetWaitSec(c: Context) = prefs(c).getInt("resetWait", 5)
    fun setResetWaitSec(c: Context, v: Int) { prefs(c).edit().putInt("resetWait", v).apply() }

    fun opacity(c: Context) = prefs(c).getInt("opacity", 90)
    fun setOpacity(c: Context, v: Int) { prefs(c).edit().putInt("opacity", v).apply() }

    fun fishMinutes(c: Context) = prefs(c).getInt("fishMin", 5)
    fun setFishMinutes(c: Context, v: Int) { prefs(c).edit().putInt("fishMin", v).apply() }

    @Suppress("DEPRECATION")
    fun realSize(c: Context): IntArray {
        val dm = DisplayMetrics()
        (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return intArrayOf(dm.widthPixels, dm.heightPixels)
    }
}
