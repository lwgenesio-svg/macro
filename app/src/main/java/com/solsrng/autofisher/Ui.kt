package com.solsrng.autofisher

import android.graphics.Color
import android.graphics.drawable.GradientDrawable

object Ui {
    val BG = Color.parseColor("#0E0E10")
    val CARD = Color.parseColor("#1A1A1F")
    val CARD_STROKE = Color.parseColor("#2A2A32")
    val RED = Color.parseColor("#E53935")
    val GREEN = Color.parseColor("#2E7D32")
    val GRAY = Color.parseColor("#3A3A44")
    val MUTED = Color.parseColor("#9A9AA6")
    val OK_BG = Color.parseColor("#14391A")
    val BAD_BG = Color.parseColor("#44151A")

    fun rounded(color: Int, radius: Float, strokeColor: Int = 0, strokeW: Int = 0) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            if (strokeW > 0) setStroke(strokeW, strokeColor)
        }
}
