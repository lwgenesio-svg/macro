package com.solsrng.autofisher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.WindowManager
import android.widget.TextView

/** Item do editor: T toque/segurar, S deslizar (ponto final x2,y2), M andar (x1 = direção), J analógico. */
class Mk(
    var type: Char,
    var x1: Float,
    var y1: Float,
    var x2: Float = 0f,
    var y2: Float = 0f,
    var delay: Long = 800L,
    var dur: Long = 0L
) {
    var v1: TextView? = null
    var p1: WindowManager.LayoutParams? = null
    var v2: TextView? = null
    var p2: WindowManager.LayoutParams? = null
}

/** Camada transparente que só desenha as setas dos deslizes entre os marcadores. */
class MarkerView(c: Context) : View(c) {
    var marks: List<Mk> = emptyList()
    var sw = 1
    var sh = 1

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 255, 193, 7); style = Paint.Style.STROKE
        strokeWidth = 8f; strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        for (m in marks) {
            if (m.type != 'S') continue
            val x1 = m.x1 * sw - loc[0]
            val y1 = m.y1 * sh - loc[1]
            val x2 = m.x2 * sw - loc[0]
            val y2 = m.y2 * sh - loc[1]
            canvas.drawLine(x1, y1, x2, y2, line)
            val ang = Math.atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
            val a = 34f
            for (d in doubleArrayOf(2.6, -2.6)) {
                canvas.drawLine(
                    x2, y2,
                    x2 + (a * Math.cos(ang + d)).toFloat(),
                    y2 + (a * Math.sin(ang + d)).toFloat(),
                    line
                )
            }
        }
    }
}
