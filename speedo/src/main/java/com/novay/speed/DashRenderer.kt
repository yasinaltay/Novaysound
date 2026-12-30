package com.novay.speed

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

enum class Tap { PREV, PLAY, NEXT }

/**
 * Tasarımları çizer. Ölçüler en az 380 x 210 birimlik bir sahneye göredir; sahne ekrana
 * sığacak kadar büyütülür, artan yer kenarlara dağıtılır. Arabada ve telefondaki önizlemede aynı kod çalışır.
 */
class DashRenderer {
    companion object {
        const val MIN_W = 380f
        const val MIN_H = 210f
        const val SCALE_MAX = 240f
        private val BACK = Color.parseColor("#05060A")
        /** Hızın kadrandaki açısı: 0 sol altta (135°), 240 sağ altta (405°). */
        fun angle(speed: Float) = 135f + (speed / SCALE_MAX).coerceIn(0f, 1f) * 270f
    }

    private class Button(val tap: Tap, val x: Float, val y: Float, val r: Float)
    private val buttons = ArrayList<Button>(3)
    private var scale = 1f
    private var left = 0f
    private var top = 0f
    internal var w = MIN_W
        private set
    internal var h = MIN_H
        private set
    private val deep by lazy { DeepDesigns(this) }
    internal fun button(tap: Tap, x: Float, y: Float, r: Float) { buttons += Button(tap, x, y, r) }

    private val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val oval = RectF()

    private val white = Color.WHITE
    private val muted = Color.parseColor("#B3B3B3")
    private val orange = Color.parseColor("#FF7A45")
    private val waveColors = intArrayOf(
        Color.parseColor("#FF7A45"), Color.parseColor("#FF7463"), Color.parseColor("#F56C86"), Color.parseColor("#E565A6"),
        Color.parseColor("#C45FC4"), Color.parseColor("#9A5CE0"), Color.parseColor("#7F77DD")
    )

    /** Dokunulan yer bir düğmeyse onu verir (ekran pikseli). */
    fun hit(x: Float, y: Float): Tap? {
        val sx = (x - left) / scale
        val sy = (y - top) / scale
        // Araba ekranında parmakla kolay basılsın: düğmeden 8 birim geniş alan
        return buttons.filter { (sx - it.x).pow(2) + (sy - it.y).pow(2) <= (it.r + 8f).pow(2) }
            .minByOrNull { (sx - it.x).pow(2) + (sy - it.y).pow(2) }?.tap
    }

    /**
     * [area] ekranın kapanmayan kısmı, [speed] yumuşatılmış hız, [time] saniye (çizgilerin hareketi),
     * [road] 0-1 arası yol çizgisi konumu, [map] arkada harita var,
     * [still] alan o an kaymıyor.
     */
    fun draw(c: Canvas, area: RectF, design: Design, m: DashModel, speed: Float, time: Float, road: Float, map: Boolean,
             still: Boolean = true) {
        scale = max(0.01f, min(area.width() / MIN_W, area.height() / MIN_H))
        left = area.left; top = area.top
        w = area.width() / scale; h = area.height() / scale
        buttons.clear()

        // Harita tasarımı arkadaki haritayı kapatmasın
        if (m.needsPermission || !map) c.drawColor(BACK)
        if (!m.needsPermission) deep.draw(c, area, design, m, speed, time, road, still, map)
        c.save()
        c.translate(left, top)
        c.scale(scale, scale)
        if (m.needsPermission) permission(c)
        if (m.voice.isNotEmpty()) voice(c, m, time)
        c.restore()
    }

    /** Sesli komut bilgisi: üst ortada, dinlerken oynayan çubuklarla. */
    private fun voice(c: Canvas, m: DashModel, time: Float) {
        text.textSize = 14f; text.typeface = medium
        val s = fit(m.voice, w - 90f)
        val half = (text.measureText(s) + (if (m.listening) 58f else 32f)) / 2
        val cx = w / 2
        fill.color = Color.parseColor("#F01A1326")
        oval.set(cx - half, 8f, cx + half, 40f); c.drawRoundRect(oval, 16f, 16f, fill)
        line.color = orange; line.strokeWidth = 1.5f; c.drawRoundRect(oval, 16f, 16f, line)
        var x = cx - half + 16f
        if (m.listening) {
            line.strokeWidth = 2.6f
            for (i in 0 until 4) {
                val y = 3f + 6f * kotlin.math.abs(sin(time * 7f + i * 1.1f))
                line.color = waveColors[i * 2]
                c.drawLine(x + i * 5f, 24f - y, x + i * 5f, 24f + y, line)
            }
            x += 26f
        }
        label(c, s, x, 29f, 14f, white, face = medium)
    }

    private fun permission(c: Canvas) {
        label(c, "Konum izni gerekli", w / 2, h / 2 - 6, 20f, white, Paint.Align.CENTER, medium)
        label(c, "Sağ üstteki \"İzin ver\" düğmesine bas, telefonda onayla", w / 2, h / 2 + 16, 12f, muted, Paint.Align.CENTER, max = w - 24)
    }

    // ---------------- Ortak parçalar ----------------

    private fun label(
        c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int,
        align: Paint.Align = Paint.Align.LEFT, face: Typeface = Typeface.DEFAULT, max: Float = 0f
    ) {
        if (s.isEmpty()) return
        text.textSize = size; text.color = color; text.textAlign = align; text.typeface = face
        c.drawText(if (max > 0f) fit(s, max) else s, x, y, text)
    }

    /** Sığmayan yazının sonunu "…" ile keser. */
    private fun fit(s: String, max: Float): String {
        if (text.measureText(s) <= max) return s
        val n = text.breakText(s, true, max - text.measureText("…"), null)
        return s.take(n).trimEnd() + "…"
    }

    /** Hız sınırı levhası. Sınır bilinmiyorsa hiç çizilmez. */
    internal fun sign(c: Canvas, m: DashModel, x: Float, y: Float, r: Float) {
        val limit = m.limit ?: return
        fill.color = white; c.drawCircle(x, y, r, fill)
        if (limit == SpeedLimits.NONE) {
            line.color = Color.parseColor("#555555"); line.strokeWidth = r * 0.1f
            c.drawCircle(x, y, r * 0.93f, line)
            for (k in -1..1) c.drawLine(x - r * 0.5f + k * r * 0.2f, y + r * 0.5f + k * r * 0.2f, x + r * 0.5f + k * r * 0.2f, y - r * 0.5f + k * r * 0.2f, line)
            return
        }
        line.color = Color.parseColor("#D9202A"); line.strokeWidth = r * 0.22f
        c.drawCircle(x, y, r * 0.88f, line)
        val s = limit.toString()
        val size = r * if (s.length >= 3) 0.72f else 0.95f
        label(c, s, x, y + size * 0.36f, size, Color.BLACK, Paint.Align.CENTER, medium)
    }

    internal fun part(m: DashModel) = if (m.durationMs > 0) (m.positionMs.toFloat() / m.durationMs).coerceIn(0f, 1f) else 0f
}
