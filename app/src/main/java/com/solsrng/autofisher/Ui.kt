package com.solsrng.autofisher

import android.graphics.Color
import android.graphics.drawable.GradientDrawable

object Ui {
    val BG = Color.parseColor("#0B1020")
    val CARD = Color.parseColor("#131A2E")
    val CARD_STROKE = Color.parseColor("#22304F")
    val ACCENT = Color.parseColor("#22D3EE")
    val BLUE = Color.parseColor("#2563EB")
    val RED = Color.parseColor("#EF4444")
    val GREEN = Color.parseColor("#16A34A")
    val AMBER = Color.parseColor("#F59E0B")
    val GRAY = Color.parseColor("#26324F")
    val TEXT = Color.parseColor("#E6EDF7")
    val MUTED = Color.parseColor("#7C8BA8")
    val OK_BG = Color.parseColor("#0F3A2A")
    val BAD_BG = Color.parseColor("#40181F")

    fun rounded(color: Int, radius: Float, strokeColor: Int = 0, strokeW: Int = 0) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            if (strokeW > 0) setStroke(strokeW, strokeColor)
        }

    fun circle(color: Int, strokeColor: Int = Color.argb(200, 255, 255, 255), strokeW: Int = 2) =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(strokeW, strokeColor)
        }
}
