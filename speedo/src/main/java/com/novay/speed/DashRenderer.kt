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

enum class Tap { PREV, PLAY, NEXT, MUTE, STOP, SEARCH, CENTER }

/**
 * Tasarımları çizer. Ölçüler en az 380 x 210 birimlik bir sahneye göredir; sahne ekrana
 * sığacak kadar büyütülür, artan yer kenarlara dağıtılır. Arabada ve telefondaki önizlemede aynı kod çalışır.
 */
class DashRenderer {
    companion object {
        const val MIN_W = 380f
        const val MIN_H = 210f
        const val SCALE_MAX = 240f
        /** Yol tarifi şeridi: tasarım bu kadar aşağıdan başlar. */
        private const val STRIP = 41f
        fun strip(width: Float, height: Float) = STRIP * min(width / MIN_W, height / MIN_H)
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
    /** Telefon listesindeki küçük resim: haritasız da çalışan tasarımın arkasına örnek harita. */
    internal var sample = false
    private val deep by lazy { MapDesigns(this) }
    internal fun button(tap: Tap, x: Float, y: Float, r: Float) { buttons += Button(tap, x, y, r) }

    private val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val bold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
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
        if (search.contains(x, y)) return if (free) Tap.CENTER else Tap.SEARCH
        navButtons.firstOrNull { (x - it.x).pow(2) + (y - it.y).pow(2) <= it.r.pow(2) }?.let { return it.tap }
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

    // ---------------- Yol tarifi şeridi ----------------

    private val navButtons = ArrayList<Button>(2)

    /** [full]: ekranın kapanmayan kısmının tamamı. Solda dönüş, sağda kalan süre ve düğmeler. */
    fun drawNav(c: Canvas, full: RectF, n: NavState?) {
        navButtons.clear()
        if (n == null) return
        val s = min(full.width() / MIN_W, full.height() / MIN_H); val wide = full.width() / s
        c.save(); c.translate(full.left, full.top); c.scale(s, s)
        val t = 5f; val b = 39f; val mid = (t + b) / 2
        val end = 6f + min(wide * 0.56f, 260f); val from = wide - 6f - min(wide * 0.36f, 160f)
        fill.color = 0xFF0B6B5E.toInt(); oval.set(6f, t, end, b); c.drawRoundRect(oval, 8f, 8f, fill)
        if (n.note.isNotEmpty()) {
            label(c, n.note, 16f, 19f, 12f, white, face = medium, max = end - 26f); label(c, n.street, 16f, 33f, 10f, 0xFFD5EBE6.toInt(), max = end - 26f)
        } else {
            var right = end - 8f
            n.then?.let { k ->
                fill.color = 0xFF07483F.toInt(); oval.set(end - 38f, t + 3f, end - 3f, b - 3f); c.drawRoundRect(oval, 6f, 6f, fill)
                label(c, "sonra", end - 20.5f, 16f, 8f, 0xFFD5EBE6.toInt(), Paint.Align.CENTER); arrow(c, k, 0, end - 20.5f, 27f, 14f); right = end - 42f
            }
            arrow(c, n.turn, n.exit, 25f, mid, 25f)
            label(c, n.distance, 45f, 20f, 15f, white, face = bold); label(c, n.street, 45f, 34f, 11f, white, max = right - 45f)
        }
        fill.color = 0xF20A1217.toInt(); oval.set(from, t, wide - 6f, b); c.drawRoundRect(oval, 8f, 8f, fill)
        val stop = wide - 21f; val mute = stop - 28f
        label(c, n.time.ifEmpty { "–" }, from + 9f, 20f, 14f, 0xFF7FD69A.toInt(), face = bold, max = mute - from - 24f); label(c, n.rest, from + 9f, 34f, 9.5f, 0xFFC2D0D8.toInt(), max = mute - from - 23f)
        fill.color = 0xFF26343C.toInt(); c.drawCircle(mute, mid, 12f, fill); fill.color = 0xFFC93636.toInt(); c.drawCircle(stop, mid, 12f, fill)
        line.color = white; line.strokeWidth = 2.2f
        c.drawLine(stop - 4f, mid - 4f, stop + 4f, mid + 4f, line); c.drawLine(stop + 4f, mid - 4f, stop - 4f, mid + 4f, line)
        fill.color = white; path.rewind(); path.moveTo(mute - 6f, mid - 2.5f); path.lineTo(mute - 3.5f, mid - 2.5f); path.lineTo(mute, mid - 6f); path.lineTo(mute, mid + 6f); path.lineTo(mute - 3.5f, mid + 2.5f); path.lineTo(mute - 6f, mid + 2.5f); path.close(); c.drawPath(path, fill)
        line.strokeWidth = 1.6f
        if (n.muted) { c.drawLine(mute + 2.5f, mid - 2.5f, mute + 7f, mid + 2.5f, line); c.drawLine(mute + 7f, mid - 2.5f, mute + 2.5f, mid + 2.5f, line) }
        else for (q in 1..2) { oval.set(mute - q * 3.2f, mid - q * 3.2f, mute + q * 3.2f, mid + q * 3.2f); c.drawArc(oval, -45f, 90f, false, line) }
        c.restore()
        for ((tap, x) in listOf(Tap.MUTE to mute, Tap.STOP to stop)) navButtons += Button(tap, full.left + x * s, full.top + mid * s, 14f * s)
    }

    private val search = RectF()
    private var free = false

    /** Haritanın üstündeki arama düğmesi ve hava. [at]: [Design.search], null ise çizilmez. */
    fun drawSearch(c: Canvas, a: RectF, at: Float?, m: DashModel, free: Boolean = false) {
        search.setEmpty(); this.free = free
        if (at == null) return
        val s = min(a.width() / MIN_W, a.height() / MIN_H); val wide = a.width() / s
        val paper = if (m.bright) 0xFAFFFFFF.toInt() else 0xEB0D1219.toInt(); val ink = if (m.bright) 0xFF14283C.toInt() else white
        c.save(); c.translate(a.left, a.top); c.scale(s, s)
        fun box(l: Float, t: Float, r: Float, b: Float) { oval.set(l, t, r, b); fill.color = paper; fill.setShadowLayer(4f, 0f, 1.5f, 0x66000000); c.drawRoundRect(oval, 13f, 13f, fill); fill.clearShadowLayer() }
        fun glass(x: Float, y: Float) {
            if (free) { // Ortala: gezerken aramanın yerini alır
                fill.color = 0xFF2B85FF.toInt(); path.rewind(); path.moveTo(x, y - 7f); path.lineTo(x + 5.6f, y + 6f); path.lineTo(x, y + 3f); path.lineTo(x - 5.6f, y + 6f); path.close(); c.drawPath(path, fill); return
            }
            line.color = ink; line.strokeWidth = 2f; c.drawCircle(x - 1.5f, y - 1.5f, 5f, line); c.drawLine(x + 2.4f, y + 2.4f, x + 6f, y + 6f, line)
        }
        val w = m.weather
        if (at < 0) {
            box(7f, 7f, 33f, 33f); glass(20f, 20f); search.set(7f, 7f, 33f, 33f)
            if (w != null) { val x = if (at < -1.5f) 31f else 0f; val y = if (x > 0f) -28f else 0f; box(x + 7f, y + 38f, x + 47f, y + 58f); sky(c, w.sky, x + 18f, y + 48f, ink); label(c, "${w.temp}°", x + 27f, y + 52f, 11f, ink, face = medium) }
        } else {
            val long = if (w != null) 122f else 78f; val l = (wide * at - long / 2).coerceIn(7f, wide - long - 7f)
            box(l, 7f, l + long, 33f); glass(l + 14f, 20f); label(c, if (free) "Ortala" else "Nereye?", l + 25f, 24.2f, 12f, ink, face = medium); search.set(l, 7f, l + 76f, 33f)
            if (w != null) { line.color = ink and 0xFFFFFF or 0x40000000; line.strokeWidth = 1f; c.drawLine(l + 77f, 13f, l + 77f, 27f, line); sky(c, w.sky, l + 89f, 20f, ink); label(c, "${w.temp}°", l + 99f, 24.2f, 12f, ink, face = medium) }
        }
        c.restore()
        // Parmakla kolay basılsın
        search.set(a.left + (search.left - 5f) * s, a.top + (search.top - 7f) * s, a.left + (search.right + 3f) * s, a.top + (search.bottom + 4f) * s)
    }

    private fun sky(c: Canvas, k: Weather.Sky, x: Float, y: Float, ink: Int) {
        val sun = 0xFFF5B301.toInt(); val blue = 0xFF3D9BF0.toInt()
        line.strokeWidth = 1.5f
        if (k == Weather.Sky.CLEAR) {
            fill.color = sun; c.drawCircle(x, y, 3.6f, fill); line.color = sun
            for (i in 0 until 8) { val t = i * 0.7854f; c.drawLine(x + 5.4f * kotlin.math.cos(t), y + 5.4f * sin(t), x + 7.2f * kotlin.math.cos(t), y + 7.2f * sin(t), line) }
            return
        }
        if (k == Weather.Sky.FOG) { line.color = ink; for (i in -1..1) c.drawLine(x - 6f + (i and 1) * 2f, y + i * 4f, x + 6f - (i and 1) * 2f, y + i * 4f, line); return }
        fill.color = ink; val t = if (k == Weather.Sky.CLOUD) y + 1f else y - 2f
        c.drawCircle(x - 3.2f, t + 0.6f, 2.9f, fill); c.drawCircle(x + 0.6f, t - 1.4f, 3.9f, fill); c.drawCircle(x + 4f, t + 0.9f, 2.6f, fill); c.drawRect(x - 3.2f, t, x + 4f, t + 3.5f, fill)
        when (k) {
            Weather.Sky.RAIN -> { line.color = blue; for (i in -1..1) c.drawLine(x + i * 3.4f + 0.8f, y + 3.6f, x + i * 3.4f - 0.6f, y + 6.6f, line) }
            Weather.Sky.SNOW -> { fill.color = blue; for (i in -1..1) c.drawCircle(x + i * 3.4f, y + 5f, 1.1f, fill) }
            Weather.Sky.STORM -> { line.color = sun; c.drawLine(x + 1f, y + 2.6f, x - 1f, y + 5f, line); c.drawLine(x - 1f, y + 5f, x + 1.4f, y + 5f, line); c.drawLine(x + 1.4f, y + 5f, x - 0.4f, y + 7.6f, line) }
            else -> {}
        }
    }

    /** Dönüş oku: ([x], [y]) ortası, [z] boyu. */
    private fun arrow(c: Canvas, k: Turn, exit: Int, x: Float, y: Float, z: Float) {
        c.save(); c.translate(x, y); c.scale(z / 24f, z / 24f)
        if (k in listOf(Turn.RIGHT, Turn.SLIGHT_RIGHT, Turn.SHARP_RIGHT, Turn.KEEP_RIGHT, Turn.EXIT_RIGHT)) c.scale(-1f, 1f)
        line.color = white; line.strokeWidth = 3.4f; line.strokeJoin = Paint.Join.ROUND
        fun head(tx: Float, ty: Float, turn: Float) { c.save(); c.translate(tx, ty); c.rotate(turn); path.rewind(); path.moveTo(-5f, 5f); path.lineTo(0f, 0f); path.lineTo(5f, 5f); c.drawPath(path, line); c.restore() }
        when (k) {
            Turn.LEFT, Turn.RIGHT -> { path.rewind(); path.moveTo(5f, 10f); path.lineTo(5f, -1f); path.quadTo(5f, -4f, 2f, -4f); path.lineTo(-8f, -4f); c.drawPath(path, line); head(-8f, -4f, -90f) }
            Turn.SLIGHT_LEFT, Turn.SLIGHT_RIGHT, Turn.KEEP_LEFT, Turn.KEEP_RIGHT -> { path.rewind(); path.moveTo(4f, 10f); path.lineTo(4f, 1f); path.lineTo(-5f, -9f); c.drawPath(path, line); head(-5f, -9f, -42f) }
            Turn.EXIT_LEFT, Turn.EXIT_RIGHT -> {
                line.color = 0x80FFFFFF.toInt(); c.drawLine(6f, 10f, 6f, -10f, line); line.color = white
                path.rewind(); path.moveTo(6f, 10f); path.lineTo(6f, 5f); path.lineTo(-5f, -6f); c.drawPath(path, line); head(-5f, -6f, -45f)
            }
            Turn.SHARP_LEFT, Turn.SHARP_RIGHT -> { path.rewind(); path.moveTo(6f, 10f); path.lineTo(6f, -8f); path.lineTo(-6f, 4f); c.drawPath(path, line); head(-6f, 4f, -135f) }
            Turn.UTURN -> { path.rewind(); path.moveTo(6f, 10f); path.lineTo(6f, -3f); path.cubicTo(6f, -11f, -6f, -11f, -6f, -3f); path.lineTo(-6f, 6f); c.drawPath(path, line); head(-6f, 6f, 180f) }
            Turn.ROUNDABOUT -> {
                oval.set(-7f, -7f, 7f, 7f); c.drawOval(oval, line); c.drawLine(0f, 7f, 0f, 12f, line); c.drawLine(5f, -5f, 9f, -9f, line); head(10f, -10f, 45f)
                if (exit > 0) label(c, exit.toString(), 0f, 3.6f, 10f, white, Paint.Align.CENTER, bold)
            }
            Turn.ARRIVE -> { path.rewind(); path.moveTo(0f, 11f); path.cubicTo(-10f, 0f, -8f, -10f, 0f, -10f); path.cubicTo(8f, -10f, 10f, 0f, 0f, 11f); fill.color = white; c.drawPath(path, fill); fill.color = 0xFF0B6B5E.toInt(); c.drawCircle(0f, -3f, 3f, fill) }
            Turn.MERGE -> { c.drawLine(0f, 2f, 0f, -9f, line); path.rewind(); path.moveTo(-7f, 10f); path.lineTo(0f, 2f); path.lineTo(7f, 10f); c.drawPath(path, line); head(0f, -9f, 0f) }
            Turn.STRAIGHT, Turn.FERRY -> { c.drawLine(0f, 10f, 0f, -9f, line); head(0f, -9f, 0f) }
        }
        c.restore()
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
