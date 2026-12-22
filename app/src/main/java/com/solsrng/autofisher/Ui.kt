package com.solsrng.autofisher

import android.graphics.Color
import android.graphics.drawable.GradientDrawable

object Ui {
    val BG = Color.parseColor("#09090B")
    val CARD = Color.parseColor("#171116")
    val CARD_STROKE = Color.parseColor("#4A2028")
    val ACCENT = Color.parseColor("#E11D48")
    val BLUE = Color.parseColor("#991B1B")
    val RED = Color.parseColor("#EF4444")
    val GREEN = Color.parseColor("#16A34A")
    val AMBER = Color.parseColor("#F59E0B")
    val GRAY = Color.parseColor("#332027")
    val TEXT = Color.parseColor("#E6EDF7")
    val MUTED = Color.parseColor("#B9A5AA")
    val OK_BG = Color.parseColor("#123B2A")
    val BAD_BG = Color.parseColor("#45121B")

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
