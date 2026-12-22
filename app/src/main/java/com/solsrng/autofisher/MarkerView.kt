package com.solsrng.autofisher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/** Desenha na tela de gravação os pontos já gravados (numerados) e os deslizes. */
class MarkerView(c: Context) : View(c) {
    var steps: List<Step> = emptyList()
    var sw = 1
    var sh = 1

    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 229, 57, 53); style = Paint.Style.FILL
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 255, 193, 7); style = Paint.Style.STROKE; strokeWidth = 7f
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 32f; textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }

    override fun onDraw(canvas: Canvas) {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        var n = 0
        for (s in steps) {
            if (s.type == 'W') continue
            n++
            val x = s.x1 * sw - loc[0]
            val y = s.y1 * sh - loc[1]
            if (s.type == 'S') {
                val x2 = s.x2 * sw - loc[0]
                val y2 = s.y2 * sh - loc[1]
                canvas.drawLine(x, y, x2, y2, line)
                canvas.drawCircle(x2, y2, 14f, line)
            }
            canvas.drawCircle(x, y, 30f, dot)
            canvas.drawText(n.toString(), x, y + 11f, txt)
        }
    }
}
