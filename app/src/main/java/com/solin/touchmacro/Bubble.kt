package com.solin.touchmacro

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

class Bubble(ctx: Context, private val label: String, argb: Int) : View(ctx) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f; color = Color.WHITE
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
    }

    override fun onDraw(c: Canvas) {
        val r = width / 2f
        txt.textSize = r * (if (label.length > 2) 0.6f else 0.9f)
        c.drawCircle(r, r, r - 3, fill)
        c.drawCircle(r, r, r - 3, ring)
        c.drawText(label, r, r + txt.textSize * 0.35f, txt)
    }
}
