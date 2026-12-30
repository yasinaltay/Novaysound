package com.novay.speed

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Son 7 günün kilometreleri, gün gün çubuk. */
@SuppressLint("ViewConstructor")
class WeekChart(context: Context, private val days: List<Pair<String, Double>>) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val box = RectF()

    init { contentDescription = days.joinToString { "${it.first} ${Format.km(it.second)}" } }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val sp = d * resources.configuration.fontScale
        val top = 20 * sp; val bottom = height - 22 * sp
        val most = days.maxOf { it.second }.coerceAtLeast(1.0)
        val slot = width / days.size.toFloat()
        val half = minOf(slot * 0.32f, 18 * d)
        text.textSize = 12 * sp
        days.forEachIndexed { i, (name, meters) ->
            val x = slot * (i + 0.5f)
            val h = if (meters > 0) maxOf(4 * d, ((bottom - top) * (meters / most)).toFloat()) else 2 * d
            fill.color = if (meters > 0) MainActivity.ACCENT else Color.parseColor("#332B3F")
            box.set(x - half, bottom - h, x + half, bottom)
            canvas.drawRoundRect(box, 4 * d, 4 * d, fill)
            text.color = Color.WHITE
            if (meters > 0) canvas.drawText(if (meters < 9_950) Format.km(meters).removeSuffix(" km") else "${Math.round(meters / 1000)}", x, bottom - h - 6 * d, text)
            text.color = if (i == days.lastIndex) Color.WHITE else MainActivity.SOFT
            canvas.drawText(name, x, height - 5 * sp, text)
        }
    }
}
