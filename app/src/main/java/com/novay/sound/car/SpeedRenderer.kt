package com.novay.sound.car

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.Surface
import androidx.car.app.SurfaceContainer

/** Auto ekranındaki hız göstergesini çizer (tek tuval, kumandasız). */
class SpeedRenderer {
    data class Model(
        val speedKmh: Int = 0,
        val hasFix: Boolean = false,
        val limit: Int? = null,          // null = bilinmiyor, SpeedLimits.NONE = sınırsız
        val mediaHeader: String = "Novay Sound",
        val mediaTitle: String = "Çalan bir şey yok",
        val mediaSubtitle: String = "",
        val needsPermission: Boolean = false
    )

    private var surface: Surface? = null
    private var width = 0
    private var height = 0
    private var visible: Rect? = null
    var model = Model()
        set(value) { field = value; draw() }

    private val green = Color.parseColor("#1DB954")
    private val orange = Color.parseColor("#FFB000")
    private val red = Color.parseColor("#E5484D")
    private val card = Color.parseColor("#1C1C1E")
    private val track = Color.parseColor("#2C2C2E")
    private val muted = Color.parseColor("#8E8E93")

    private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)

    fun onSurfaceAvailable(c: SurfaceContainer) {
        surface = c.surface; width = c.width; height = c.height
        draw()
    }

    fun onSurfaceDestroyed() { surface = null }

    fun onVisibleAreaChanged(r: Rect) { visible = Rect(r); draw() }

    /** Hız sınırı aşılmış mı (3 km/h tolerans). */
    fun isOver(m: Model) = m.limit != null && m.limit > 0 && m.speedKmh > m.limit + 3

    fun draw() {
        val s = surface ?: return
        if (!s.isValid || width <= 0 || height <= 0) return
        val canvas = runCatching { s.lockCanvas(null) }.getOrNull() ?: return
        try { render(canvas) } finally { runCatching { s.unlockCanvasAndPost(canvas) } }
    }

    private fun render(c: Canvas) {
        c.drawColor(Color.BLACK)
        val area = visible?.takeIf { !it.isEmpty } ?: Rect(0, 0, width, height)
        val m = model
        val pad = area.height() * 0.06f

        if (m.needsPermission) {
            text.color = Color.WHITE; text.typeface = bold; text.textSize = area.height() * 0.07f
            text.textAlign = Paint.Align.CENTER
            c.drawText("Konum izni gerekli", area.exactCenterX(), area.exactCenterY(), text)
            text.typeface = Typeface.DEFAULT; text.color = muted; text.textSize = area.height() * 0.045f
            c.drawText("Sağ üstteki \"İzin ver\" düğmesine bas, telefonda onayla", area.exactCenterX(), area.exactCenterY() + area.height() * 0.09f, text)
            return
        }

        // ---------- Sol: hız göstergesi ----------
        val leftW = area.width() * 0.55f
        val cx = area.left + leftW / 2f
        val cy = area.top + area.height() * 0.52f
        val radius = minOf(leftW, area.height().toFloat()) * 0.38f
        val arc = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        val over = isOver(m)
        val near = !over && m.limit != null && m.limit > 0 && m.speedKmh >= m.limit - 5
        val color = when { over -> red; near -> orange; else -> green }
        stroke.strokeWidth = radius * 0.12f
        stroke.color = track
        c.drawArc(arc, 135f, 270f, false, stroke)
        val maxScale = if (m.limit != null && m.limit > 0) maxOf(m.limit * 1.6f, 60f) else 200f
        val sweep = (m.speedKmh / maxScale).coerceIn(0f, 1f) * 270f
        if (sweep > 0.5f) { stroke.color = color; c.drawArc(arc, 135f, sweep, false, stroke) }

        text.textAlign = Paint.Align.CENTER
        text.typeface = bold
        text.color = if (over) red else Color.WHITE
        text.textSize = radius * 0.75f
        c.drawText(if (m.hasFix) m.speedKmh.toString() else "–", cx, cy + text.textSize * 0.32f, text)
        text.typeface = Typeface.DEFAULT; text.color = muted; text.textSize = radius * 0.17f
        c.drawText("km/h", cx, cy + radius * 0.52f, text)
        text.textSize = radius * 0.14f
        c.drawText(if (m.hasFix) "GPS hazır" else "GPS bekleniyor…", cx, cy + radius * 1.02f, text)

        // ---------- Sağ: kartlar ----------
        val rx = area.left + leftW + pad * 0.3f
        val rw = area.right - rx - pad
        val cardH = (area.height() - pad * 3) / 2f
        val r1 = RectF(rx, area.top + pad, rx + rw, area.top + pad + cardH)
        val r2 = RectF(rx, r1.bottom + pad, rx + rw, r1.bottom + pad + cardH)
        val corner = cardH * 0.12f
        fill.color = card
        c.drawRoundRect(r1, corner, corner, fill)
        c.drawRoundRect(r2, corner, corner, fill)

        // Hız sınırı tabelası
        val signR = minOf(cardH * 0.36f, rw * 0.2f)
        val sx = r1.left + pad * 0.5f + signR
        val sy = r1.centerY()
        fill.color = Color.WHITE
        c.drawCircle(sx, sy, signR, fill)
        val unknown = m.limit == null
        val unlimited = m.limit == SpeedLimits.NONE
        stroke.strokeCap = Paint.Cap.BUTT
        stroke.strokeWidth = signR * 0.2f
        stroke.color = if (unknown || unlimited) muted else red
        c.drawCircle(sx, sy, signR - stroke.strokeWidth / 2f, stroke)
        if (unlimited) {
            stroke.strokeWidth = signR * 0.08f; stroke.color = Color.BLACK
            c.drawLine(sx - signR * 0.55f, sy + signR * 0.55f, sx + signR * 0.55f, sy - signR * 0.55f, stroke)
        } else {
            text.color = Color.BLACK; text.typeface = bold
            val label = if (unknown) "?" else m.limit.toString()
            text.textSize = signR * (if (label.length >= 3) 0.72f else 0.9f)
            c.drawText(label, sx, sy + text.textSize * 0.35f, text)
        }
        stroke.strokeCap = Paint.Cap.ROUND

        text.textAlign = Paint.Align.LEFT
        val tx = sx + signR + pad * 0.5f
        val tw = r1.right - tx - pad * 0.4f
        text.typeface = Typeface.DEFAULT; text.color = muted; text.textSize = cardH * 0.13f
        c.drawText("Hız limiti", tx, sy - cardH * 0.08f, text)
        text.typeface = bold; text.textSize = cardH * 0.15f
        val (status, statusColor) = when {
            unknown -> "Bilinmiyor" to muted
            unlimited -> "Sınırsız" to Color.WHITE
            over -> "Limiti aşıyorsun" to red
            near -> "Limite yakın" to orange
            else -> "Limit içinde" to green
        }
        text.color = statusColor
        c.drawText(ellipsize(status, tw), tx, sy + cardH * 0.14f, text)

        // Çalan şarkı / radyo
        val mx = r2.left + pad * 0.6f
        val mw = r2.width() - pad * 1.2f
        text.typeface = Typeface.DEFAULT; text.color = muted; text.textSize = cardH * 0.12f
        c.drawText(ellipsize(m.mediaHeader, mw), mx, r2.top + cardH * 0.27f, text)
        text.typeface = bold; text.color = Color.WHITE; text.textSize = cardH * 0.17f
        c.drawText(ellipsize(m.mediaTitle, mw), mx, r2.top + cardH * 0.55f, text)
        text.typeface = Typeface.DEFAULT; text.color = muted; text.textSize = cardH * 0.13f
        c.drawText(ellipsize(m.mediaSubtitle, mw), mx, r2.top + cardH * 0.8f, text)
    }

    private fun ellipsize(s: String, w: Float): String =
        TextUtils.ellipsize(s, text, w.coerceAtLeast(1f), TextUtils.TruncateAt.END).toString()
}
