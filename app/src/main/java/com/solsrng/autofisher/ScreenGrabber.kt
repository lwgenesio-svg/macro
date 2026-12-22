package com.solsrng.autofisher

import android.os.SystemClock

/** Último quadro da tela, reduzido para uma grade de luminância (paisagem 64x36, retrato 36x64). */
object ScreenGrabber {
    class Frame(val grid: IntArray, val colorGrid: IntArray, val gw: Int, val gh: Int, val t: Long)

    const val LONG_SIDE = 192
    const val SHORT_SIDE = 108

    @Volatile var latest: Frame? = null
    @Volatile var active = false

    fun publish(grid: IntArray, colorGrid: IntArray, gw: Int, gh: Int) {
        latest = Frame(grid, colorGrid, gw, gh, SystemClock.uptimeMillis())
    }

    fun fresh(maxAgeMs: Long = 1500L): Frame? {
        val f = latest ?: return null
        return if (SystemClock.uptimeMillis() - f.t <= maxAgeMs) f else null
    }
}
