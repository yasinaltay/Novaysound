package com.novay.sound.playback

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.novay.sound.util.SpeedLimits

/**
 * 720x720 kapağın sol altına Google Haritalar tarzı rozet:
 * [ (sınır tabelası) 87 km/h ]  — sınır aşılınca hız kırmızı, rozet kırmızı çerçeveli.
 * spd = -1: GPS yok; lim = 0: sınır bilinmiyor; lim = SpeedLimits.NONE: sınırsız.
 */
object SpeedBadge {
    private const val SIZE = 720
    private val red = Color.parseColor("#E5484D")

    fun draw(cover: Bitmap?, spd: Int, lim: Int): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (cover != null) c.drawBitmap(cover, null, RectF(0f, 0f, SIZE.toFloat(), SIZE.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        else c.drawColor(Color.parseColor("#1C1C1E"))

        val hasLimit = lim > 0 || lim == SpeedLimits.NONE
        val over = spd >= 0 && lim > 0 && spd > lim + 3
        val h = 230f
        val pad = 26f
        val sign = h * 0.84f                 // tabela çapı
        val speedW = 250f
        val w = (if (hasLimit) sign + 28f else 0f) + speedW + 40f
        val box = RectF(pad, SIZE - pad - h, pad + w, SIZE - pad)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.color = Color.argb(235, 12, 12, 14)
        c.drawRoundRect(box, h / 2, h / 2, fill)
        if (over) {
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 12f; color = red }
            c.drawRoundRect(box, h / 2, h / 2, ring)
        }

        var x = box.left + 20f
        val cy = box.centerY()
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
        if (hasLimit) {
            val cx = x + sign / 2
            fill.color = Color.WHITE
            c.drawCircle(cx, cy, sign / 2, fill)
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = sign * 0.11f
                color = if (lim == SpeedLimits.NONE) Color.GRAY else red
            }
            c.drawCircle(cx, cy, sign / 2 - ring.strokeWidth / 2, ring)
            if (lim == SpeedLimits.NONE) {
                val slash = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = sign * 0.06f; color = Color.BLACK }
                val r = sign * 0.3f
                c.drawLine(cx - r, cy + r, cx + r, cy - r, slash)
            } else {
                text.color = Color.BLACK
                text.textSize = sign * (if (lim >= 100) 0.40f else 0.48f)
                c.drawText(lim.toString(), cx, cy + text.textSize * 0.36f, text)
            }
            x += sign + 28f
        }
        val sx = x + speedW / 2
        text.color = if (over) red else Color.WHITE
        text.textSize = if (spd >= 100) 118f else 132f
        c.drawText(if (spd >= 0) spd.toString() else "–", sx, cy + 30f, text)
        text.typeface = Typeface.DEFAULT
        text.color = Color.parseColor("#C7C7CC")
        text.textSize = 40f
        c.drawText(if (spd >= 0) "km/h" else "GPS yok", sx, cy + 84f, text)
        return out
    }
}
