package com.novay.speed

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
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
        /** Hızın kadrandaki açısı: 0 sol altta (135°), 240 sağ altta (405°). */
        /** Panorama: üst ve alt şeridin sahne birimi olarak yüksekliği. */
        private const val PAN_TOP = 58f
        private const val PAN_BOTTOM = 60f
        private fun sceneScale(w: Float, h: Float) = max(0.01f, min(w / MIN_W, h / MIN_H))
        fun panoramaBottom(w: Float, h: Float) = h - PAN_BOTTOM * sceneScale(w, h)
        /** Harita şeridinin ortası sahnenin ortasından ne kadar yukarıda (iki katı). */
        fun panoramaShift(w: Float, h: Float) = (PAN_BOTTOM - PAN_TOP) * sceneScale(w, h) + 16f * sceneScale(w, h)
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
    private val italic: Typeface = Typeface.create("sans-serif-medium", Typeface.ITALIC)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val oval = RectF()

    private val white = Color.WHITE
    private val soft = Color.parseColor("#D1D1D1")
    private val muted = Color.parseColor("#B3B3B3")
    private val red = Color.parseColor("#E5484D")
    private val redSoft = Color.parseColor("#FF9592")
    private val navy = Color.parseColor("#042C53")
    private val slate = Color.parseColor("#5E5E5E")
    private val blue = Color.parseColor("#185FA5")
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
     * [road] 0-1 arası yol çizgisi konumu, [map] arkada harita var, [heading] yumuşatılmış yön,
     * [still] alan o an kaymıyor.
     */
    fun draw(c: Canvas, area: RectF, design: Design, m: DashModel, speed: Float, time: Float, road: Float, map: Boolean,
             heading: Float? = m.heading, still: Boolean = true) {
        scale = max(0.01f, min(area.width() / MIN_W, area.height() / MIN_H))
        left = area.left; top = area.top
        w = area.width() / scale; h = area.height() / scale
        buttons.clear()

        val back = when (design) {
            Design.WAVES -> Color.parseColor("#0D0A12")
            Design.ROAD -> Color.parseColor("#07111C")
            Design.DIALS -> Color.parseColor("#120C0A")
            Design.BIG -> Color.BLACK
            Design.DAY -> Color.parseColor("#EEF0EC")
            Design.FULL -> Color.parseColor("#1A222C")
            Design.RETRO -> Color.parseColor("#04110F")
            Design.ANTIQUE -> Color.parseColor("#2A1D14")
            Design.POSTER -> if (m.over) Color.parseColor("#FFD400") else Color.parseColor("#FF6A2B")
            Design.SIGN -> Color.parseColor("#10151B")
            Design.NEON, Design.SUNSET -> Color.parseColor("#05040C")
            Design.CHROME, Design.ELECTRIC -> Color.parseColor("#060809")
            Design.COVER -> Color.parseColor("#120A18")
            Design.CITY -> Color.parseColor("#070D18")
            Design.COMPASS, Design.PANORAMA -> Color.parseColor("#1A222C")
        }
        // Bu tasarımlarda bilgiler kendi zemininde durur: harita karartılmaz
        if (map && (design == Design.DAY || design.map == Design.Map.ALWAYS)) Unit else if (map) c.drawColor(alpha(back, 0x59)) else c.drawColor(back)

        if (design.deep && !m.needsPermission) deep.draw(c, area, design, m, speed, time, road, still)
        c.save()
        c.translate(left, top)
        c.scale(scale, scale)
        if (m.needsPermission) permission(c, design == Design.DAY) else when (design) {
            Design.WAVES -> waves(c, m, speed, time, map)
            Design.ROAD -> road(c, m, speed, road, map)
            Design.DIALS -> dials(c, m, speed, map)
            Design.BIG -> big(c, m, speed, map)
            Design.DAY -> day(c, m, speed, road, map)
            Design.FULL -> full(c, m, speed, road, map)
            Design.RETRO -> retro(c, m, speed)
            Design.ANTIQUE -> antique(c, m, speed)
            Design.POSTER -> poster(c, m, speed)
            Design.SIGN -> board(c, m, speed)
            Design.COMPASS -> compass(c, m, speed, road, map, heading)
            Design.PANORAMA -> panorama(c, m, speed, road, map)
            else -> Unit // derin tasarım, yukarıda çizildi
        }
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

    private fun permission(c: Canvas, light: Boolean) {
        label(c, "Konum izni gerekli", w / 2, h / 2 - 6, 20f, if (light) navy else white, Paint.Align.CENTER, medium)
        label(c, "Sağ üstteki \"İzin ver\" düğmesine bas, telefonda onayla", w / 2, h / 2 + 16, 12f, if (light) slate else muted, Paint.Align.CENTER, max = w - 24)
    }

    // ---------------- Dalgalar ----------------

    private fun waves(c: Canvas, m: DashModel, speed: Float, time: Float, map: Boolean) {
        val oy = (h - MIN_H) / 2
        val cx = w - 104f
        val cy = oy + 105f
        val end = cx - 60f
        if (map) panel(c, 8f, oy + 58f, 178f, oy + 206f, 0xB3)
        line.strokeWidth = 1.1f
        for (i in waveColors.indices) {
            path.rewind()
            var x = 0f
            while (x <= end) {
                val k = x / end
                val e = k * k * (3 - 2 * k)
                val swing = oy + 44f + sin(x / 34f + time * 1.3f + i * 0.32f) * (16f + i * 2f) * (1 - e * 0.7f)
                val y = swing * (1 - e) + (cy - 48f + i * 16f) * e
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 5f
            }
            line.color = alpha(waveColors[i], 0xBF)
            c.drawPath(path, line)
        }
        fill.color = if (map) alpha(Color.parseColor("#0D0A12"), 0xD9) else Color.parseColor("#0D0A12")
        c.drawCircle(cx, cy, 84f, fill)
        line.strokeWidth = 1f
        for (i in waveColors.indices) { line.color = waveColors[i]; c.drawCircle(cx, cy, 82f + i * 2.6f, line) }
        ticks(c, cx, cy, 64f, 60f, 56f, 45f, muted, soft)
        arc(c, cx, cy, 71f, speed, 5f, if (m.over) red else orange)
        val a = angle(speed) * PI.toFloat() / 180f
        fill.color = white
        c.drawCircle(cx + 71f * cos(a), cy + 71f * sin(a), 5f, fill)
        number(c, m, speed, cx, cy + 10f, 44f, Paint.Align.CENTER, italic)
        label(c, "km/h", cx, cy + 25f, 11f, Color.parseColor("#F4C0D1"), Paint.Align.CENTER)
        label(c, Format.km(m.tripMeters), cx, cy + 47f, 11.5f, white, Paint.Align.CENTER, medium)
        label(c, Format.minutes(m.tripMinutes), cx, cy + 60f, 10.5f, muted, Paint.Align.CENTER)
        sign(c, m, w - 17f, oy + 17f, 14f)

        label(c, if (m.hasFix) "Novay Sound" else "GPS bekleniyor", 18f, oy + 78f, 11f, Color.parseColor("#ED93B1"), max = 150f)
        label(c, m.title, 18f, oy + 99f, 17f, white, face = medium, max = 154f)
        label(c, m.subtitle, 18f, oy + 115f, 12f, muted, max = 150f)
        progress(c, m, 18f, 148f, oy + 128f, orange)
        controls(c, m, 82f, oy + 178f, 46f, true)
    }

    // ---------------- Gece yolu ----------------

    private fun road(c: Canvas, m: DashModel, speed: Float, phase: Float, map: Boolean) {
        val cx = w / 2
        val horizon = h * 0.457f
        val bottom = h + 1f
        if (!map) {
            fill.color = Color.parseColor("#0F2C47"); c.drawCircle(cx, horizon, 44f, fill)
            fill.color = Color.parseColor("#0B1D30")
            mountains(c, 0f, cx, horizon); mountains(c, cx, w, horizon)
            fill.color = Color.parseColor("#091725"); c.drawRect(0f, horizon, w, bottom, fill)
            val foot = 130f
            path.rewind(); path.moveTo(cx - 12f, horizon); path.lineTo(cx + 12f, horizon)
            path.lineTo(cx + foot, bottom); path.lineTo(cx - foot, bottom); path.close()
            fill.color = Color.parseColor("#10263A"); c.drawPath(path, fill)
            line.color = Color.parseColor("#38BDF8"); line.strokeWidth = 2f
            c.drawLine(cx - 12f, horizon, cx - foot, bottom, line)
            c.drawLine(cx + 12f, horizon, cx + foot, bottom, line)
            fill.color = Color.parseColor("#B5D4F4")
            for (i in 0 until 5) {
                val a = ((i + phase) / 5f).pow(2)
                val b = min(((i + phase + 0.45f) / 5f).pow(2), 1f)
                val y1 = horizon + a * (h - horizon); val y2 = horizon + b * (h - horizon)
                val w1 = 0.6f + a * 5f; val w2 = 0.6f + b * 5f
                path.rewind(); path.moveTo(cx - w1, y1); path.lineTo(cx + w1, y1)
                path.lineTo(cx + w2, y2); path.lineTo(cx - w2, y2); path.close()
                c.drawPath(path, fill)
            }
        } else panel(c, cx - 62f, 8f, cx + 62f, 92f, 0xB3)

        number(c, m, speed, cx, 64f, 58f, Paint.Align.CENTER, medium)
        label(c, if (m.hasFix) "km/h" else "GPS bekleniyor", cx, 82f, 12f, Color.parseColor("#9CC7F2"), Paint.Align.CENTER)
        if (map) panel(c, 8f, 8f, 84f, 48f, 0xB3)
        label(c, Format.km(m.tripMeters), 16f, 26f, 13f, white, face = medium)
        label(c, Format.minutes(m.tripMinutes), 16f, 41f, 11f, Color.parseColor("#9CC7F2"))
        sign(c, m, w - 34f, 34f, 20f)

        val t = h - 52f
        fill.color = alpha(Color.parseColor("#0D2237"), if (map) 0xE6 else 0xFF)
        oval.set(10f, t, w - 10f, h - 8f); c.drawRoundRect(oval, 10f, 10f, fill)
        label(c, m.title, 24f, t + 19f, 14f, white, face = medium, max = w - 180f)
        label(c, m.subtitle, 24f, t + 35f, 11f, Color.parseColor("#9CC7F2"), max = w - 180f)
        controls(c, m, w - 78f, t + 22f, 46f, false)
    }

    private fun mountains(c: Canvas, x1: Float, x2: Float, y: Float) {
        val d = x2 - x1
        path.rewind(); path.moveTo(x1, y)
        path.lineTo(x1 + d * 0.26f, y - 24f); path.lineTo(x1 + d * 0.48f, y - 6f)
        path.lineTo(x1 + d * 0.73f, y - 32f); path.lineTo(x2, y); path.close()
        c.drawPath(path, fill)
    }

    // ---------------- Çift kadran ----------------

    private fun dials(c: Canvas, m: DashModel, speed: Float, map: Boolean) {
        val r = 86f
        val cy = h / 2
        val lx = max(r + 6f, w * 0.26f)
        val rx = w - lx
        val amber = Color.parseColor("#EF9F27")
        val face = alpha(Color.parseColor("#1B1310"), if (map) 0xE0 else 0xFF)
        for (x in floatArrayOf(lx, rx)) {
            fill.color = face; c.drawCircle(x, cy, r, fill)
            line.color = Color.parseColor("#5A3A24"); line.strokeWidth = 2f; c.drawCircle(x, cy, r, line)
        }
        // Müzik kadranı: çerçevedeki halka şarkının ilerleyişi
        line.strokeWidth = 5f; line.color = Color.parseColor("#3A2A20"); c.drawCircle(lx, cy, 76f, line)
        val p = part(m)
        if (p > 0f) {
            line.color = amber; oval.set(lx - 76f, cy - 76f, lx + 76f, cy + 76f)
            c.drawArc(oval, -90f, p * 360f, false, line)
        }
        note(c, lx, cy - 42f, amber)
        label(c, m.title, lx, cy, 15f, white, Paint.Align.CENTER, medium, 128f)
        label(c, m.subtitle, lx, cy + 16f, 11.5f, soft, Paint.Align.CENTER, max = 122f)
        controls(c, m, lx, cy + 44f, 36f, false)

        ticks(c, rx, cy, 79f, 74f, 70f, 57f, Color.parseColor("#FAC775"), soft)
        val a = angle(speed) * PI.toFloat() / 180f
        line.color = red; line.strokeWidth = 3.5f
        c.drawLine(rx + 30f * cos(a), cy + 30f * sin(a), rx + 69f * cos(a), cy + 69f * sin(a), line)
        fill.color = Color.parseColor("#120C0A"); c.drawCircle(rx, cy, 29f, fill)
        line.color = if (m.over) red else amber; line.strokeWidth = 1.5f; c.drawCircle(rx, cy, 29f, line)
        number(c, m, speed, rx, cy + 9f, 26f, Paint.Align.CENTER, medium)
        label(c, "km/h", rx, cy + 50f, 11.5f, Color.parseColor("#FAC775"), Paint.Align.CENTER)

        val mid = w / 2
        // Saat ve yol, kadranların arasında kalan üst ve alt boşlukta
        label(c, m.clock, mid, cy - 84f, 12f, soft, Paint.Align.CENTER)
        label(c, if (m.hasFix) Format.km(m.tripMeters) else "GPS yok", mid, cy + 92f, 11.5f, soft, Paint.Align.CENTER)
        sign(c, m, w - 17f, cy - 84f, 14f)
    }

    private fun note(c: Canvas, x: Float, y: Float, color: Int) {
        fill.color = color
        c.drawCircle(x - 6f, y + 8f, 4.5f, fill)
        c.drawCircle(x + 9f, y + 5f, 4.5f, fill)
        c.drawRect(x - 3.8f, y - 9f, x - 1.5f, y + 8f, fill)
        c.drawRect(x + 11.2f, y - 12f, x + 13.5f, y + 5f, fill)
        path.rewind(); path.moveTo(x - 3.8f, y - 9f); path.lineTo(x + 13.5f, y - 12f)
        path.lineTo(x + 13.5f, y - 7f); path.lineTo(x - 3.8f, y - 4f); path.close()
        c.drawPath(path, fill)
    }

    // ---------------- Sade büyük rakam ----------------

    private fun big(c: Canvas, m: DashModel, speed: Float, map: Boolean) {
        val oy = (h - MIN_H) / 2
        if (map) { panel(c, 8f, oy + 8f, 236f, oy + 140f, 0xB3); panel(c, 8f, oy + 162f, w - 8f, oy + 208f, 0xCC) }
        number(c, m, speed, 20f, oy + 110f, 112f, Paint.Align.LEFT, medium)
        label(c, if (m.hasFix) "km/h" else "GPS bekleniyor", 26f, oy + 132f, 14f, muted)
        val rx = w - 52f
        if (map) panel(c, rx - 42f, oy + 84f, rx + 42f, oy + 126f, 0xB3)
        sign(c, m, rx, oy + 44f, 30f)
        label(c, Format.km(m.tripMeters), rx, oy + 101f, 13f, white, Paint.Align.CENTER, medium)
        label(c, Format.minutes(m.tripMinutes), rx, oy + 118f, 12f, muted, Paint.Align.CENTER)

        val count = 24
        val step = (w - 44f + 3f) / count
        for (i in 0 until count) {
            fill.color = if (i * 10 < speed) (if (m.over) red else orange) else alpha(Color.parseColor("#3A3A3A"), if (map) 0xE0 else 0xFF)
            oval.set(22f + i * step, oy + 146f, 22f + i * step + step - 3f, oy + 154f)
            c.drawRoundRect(oval, 2f, 2f, fill)
        }
        label(c, m.title, 22f, oy + 183f, 15f, white, face = medium, max = w - 190f)
        label(c, m.subtitle, 22f, oy + 199f, 12f, muted, max = w - 190f)
        controls(c, m, w - 80f, oy + 185f, 46f, false)
    }

    // ---------------- Gündüz ----------------

    private fun day(c: Canvas, m: DashModel, speed: Float, phase: Float, map: Boolean) {
        if (!map) streets(c, phase, w / 2 + 34f, h * 0.42f, Color.parseColor("#E0E3DC"), Color.parseColor("#C5E3C0"), white, Color.parseColor("#FFD98A"), blue)
        card(c, 10f, 10f, 128f, 98f)
        label(c, if (m.hasFix) speed.roundToInt().toString() else "–", 69f, 64f, 52f, if (m.over) Color.parseColor("#C4202B") else navy, Paint.Align.CENTER, medium)
        label(c, if (m.hasFix) "km/h" else "GPS bekleniyor", 69f, 84f, 12f, slate, Paint.Align.CENTER, max = 108f)
        card(c, 10f, 104f, 128f, 130f)
        label(c, "${Format.km(m.tripMeters)} · ${Format.minutes(m.tripMinutes)}", 69f, 121f, 11f, navy, Paint.Align.CENTER, max = 108f)
        sign(c, m, w - 34f, 34f, 20f)

        val t = h - 56f
        card(c, 10f, t, w - 10f, h - 8f)
        label(c, m.title, 26f, t + 21f, 14.5f, navy, face = medium, max = w - 180f)
        label(c, m.subtitle, 26f, t + 38f, 12f, slate, max = w - 180f)
        val p = part(m)
        if (p > 0f) {
            line.strokeWidth = 2.5f; line.color = blue
            c.drawLine(24f, h - 9.5f, 24f + (w - 48f) * p, h - 9.5f, line)
        }
        controls(c, m, w - 78f, t + 23f, 46f, false, blue)
    }

    private fun card(c: Canvas, l: Float, t: Float, r: Float, b: Float) {
        oval.set(l, t, r, b)
        fill.color = white; c.drawRoundRect(oval, 12f, 12f, fill)
        line.color = Color.parseColor("#D1D1D1"); line.strokeWidth = 1f; c.drawRoundRect(oval, 12f, 12f, line)
    }

    /** Harita kapalıyken: hızla akan sade sokak deseni. */
    private fun streets(c: Canvas, phase: Float, cx: Float, cy: Float, block: Int, green: Int, street: Int, main: Int, arrow: Int) {
        val step = 120f
        // Sahnenin dışına da taşar: Auto'nun üst şeridi açıkken kenarlar boş kalmasın
        var y = -2 * step + phase * step
        while (y < h + step) {
            fill.color = block
            for (x in floatArrayOf(cx - 210f, cx - 122f, cx + 68f, cx + 152f)) c.drawRect(x, y + 14f, x + 66f, y + 48f, fill)
            fill.color = green
            c.drawRect(cx - 122f, y + 76f, cx - 56f, y + 110f, fill); c.drawRect(cx + 152f, y + 76f, cx + 218f, y + 110f, fill)
            fill.color = street; c.drawRect(-w, y + 58f, 2 * w, y + 66f, fill)
            y += step
        }
        fill.color = street
        for (x in floatArrayOf(cx - 134f, cx - 48f, cx + 56f, cx + 142f)) c.drawRect(x, -h, x + 6f, 2 * h, fill)
        fill.color = main; c.drawRect(cx - 9f, -h, cx + 9f, 2 * h, fill)
        path.rewind(); path.moveTo(cx, cy - 14f); path.lineTo(cx + 11f, cy + 12f)
        path.lineTo(cx, cy + 6f); path.lineTo(cx - 11f, cy + 12f); path.close()
        line.color = white; line.strokeWidth = 4f; c.drawPath(path, line)
        fill.color = arrow; c.drawPath(path, fill)
    }

    // ---------------- Tam harita ----------------

    private fun full(c: Canvas, m: DashModel, speed: Float, phase: Float, map: Boolean) {
        val deep = Color.parseColor("#0D0A12")
        if (!map) streets(c, phase, w * 0.56f, h * 0.52f, Color.parseColor("#253241"), Color.parseColor("#1F3A30"), Color.parseColor("#3B4B5E"), Color.parseColor("#8A7440"), orange)
        val cx = 56f; val cy = h - 54f
        fill.color = alpha(deep, 0xF0); c.drawCircle(cx, cy, 48f, fill)
        line.color = Color.parseColor("#3A3146"); line.strokeWidth = 5f
        oval.set(cx - 42f, cy - 42f, cx + 42f, cy + 42f); c.drawArc(oval, 135f, 270f, false, line)
        arc(c, cx, cy, 42f, speed, 5f, if (m.over) red else orange)
        number(c, m, speed, cx, cy + 9f, 33f, Paint.Align.CENTER, medium)
        label(c, if (m.hasFix) "km/h" else "GPS yok", cx, cy + 25f, 11f, soft, Paint.Align.CENTER)

        fill.color = alpha(deep, 0xF0)
        oval.set(10f, 10f, 132f, 36f); c.drawRoundRect(oval, 13f, 13f, fill)
        label(c, "${Format.km(m.tripMeters)} · ${Format.minutes(m.tripMinutes)}", 71f, 27f, 11.5f, white, Paint.Align.CENTER, max = 110f)
        sign(c, m, w - 34f, 34f, 20f)

        val l = 114f; val t = h - 48f
        fill.color = alpha(deep, 0xF0); oval.set(l, t, w - 10f, h - 8f); c.drawRoundRect(oval, 20f, 20f, fill)
        val room = w - 10f - l - 162f
        label(c, m.title, l + 18f, t + 18f, 13f, white, face = medium, max = room)
        label(c, m.subtitle, l + 18f, t + 32f, 10.5f, muted, max = room)
        controls(c, m, w - 78f, t + 20f, 44f, false)
    }

    // ---------------- Retro dijital ----------------

    // Yedi parçalı rakam: a üst, b sağ üst, c sağ alt, d alt, e sol alt, f sol üst, g orta
    private val digits = arrayOf("abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "abcdfg")

    private fun retro(c: Canvas, m: DashModel, speed: Float) {
        val oy = (h - MIN_H) / 2
        val off = Color.parseColor("#0A2A24")
        val on = if (m.over) redSoft else Color.parseColor("#5DFFD0")
        val teal = Color.parseColor("#5DCAA5")
        val amber = Color.parseColor("#EF9F27")
        val mono = Typeface.MONOSPACE
        line.color = Color.parseColor("#0F6E56"); line.strokeWidth = 1f
        oval.set(6f, 6f, w - 6f, h - 6f); c.drawRoundRect(oval, 8f, 8f, line)
        val step = (w - 48f + 4f) / 24
        for (i in 0 until 24) {
            fill.color = when { i * 10 >= speed || !m.hasFix -> off; i >= 20 -> red; i >= 13 -> amber; else -> Color.parseColor("#1D9E75") }
            c.drawRect(24f + i * step, oy + 52f - (10f + i * 1.3f), 24f + i * step + step - 4f, oy + 52f, fill)
        }
        val s = if (m.hasFix) speed.roundToInt().toString().padStart(3) else "---"
        val left = w / 2 - 128f
        for (i in 0..2) digit(c, left + i * 62f, oy + 66f, when { s[i] == '-' -> "g"; s[i] == ' ' -> ""; else -> digits[s[i] - '0'] }, on, off)
        val tx = left + 196f
        label(c, if (m.hasFix) "km/h" else "GPS yok", tx, oy + 130f, 15f, teal, face = medium)
        label(c, Format.km(m.tripMeters), tx, oy + 82f, 13f, amber, face = mono)
        label(c, Format.minutes(m.tripMinutes), tx, oy + 99f, 13f, amber, face = mono)
        sign(c, m, w - 32f, oy + 84f, 18f)
        line.color = Color.parseColor("#0F6E56"); line.strokeWidth = 1f; c.drawLine(20f, oy + 146f, w - 20f, oy + 146f, line)
        label(c, m.title, 24f, oy + 170f, 14f, Color.parseColor("#9FE1CB"), face = mono, max = w - 200f)
        label(c, m.subtitle, 24f, oy + 188f, 11.5f, teal, face = mono, max = w - 200f)
        controls(c, m, w - 84f, oy + 174f, 46f, false, Color.parseColor("#9FE1CB"))
    }

    private fun digit(c: Canvas, x: Float, y: Float, lit: String, on: Int, off: Int) {
        fun seg(k: Char, l: Float, t: Float, r: Float, b: Float) {
            fill.color = if (k in lit) on else off
            oval.set(x + l, y + t, x + r, y + b); c.drawRoundRect(oval, 2f, 2f, fill)
        }
        seg('a', 6f, 0f, 42f, 7f); seg('g', 6f, 30f, 42f, 37f); seg('d', 6f, 60f, 42f, 67f)
        seg('f', -2f, 4f, 5f, 32f); seg('b', 43f, 4f, 50f, 32f); seg('e', -2f, 35f, 5f, 63f); seg('c', 43f, 35f, 50f, 63f)
    }

    private val directions = arrayOf("K", "KD", "D", "GD", "G", "GB", "B", "KB")

    /** Altta tek satır müzik: solda ad, sağda düğmeler. [y] satırın ortası. */
    private fun music(c: Canvas, m: DashModel, x: Float, y: Float, color: Int, second: Int, buttons: Int, face: Typeface = medium) {
        val room = w - x - 160f
        label(c, m.title, x, y, 14.5f, color, face = face, max = room)
        label(c, m.subtitle, x, y + 15f, 11.5f, second, face = if (face === medium) Typeface.DEFAULT else face, max = room)
        controls(c, m, w - 78f, y + 1f, 46f, false, buttons)
    }

    // ---------------- Antika ----------------

    private fun antique(c: Canvas, m: DashModel, speed: Float) {
        val ivory = Color.parseColor("#F3E7CC"); val brass = Color.parseColor("#B08D4F"); val ink = Color.parseColor("#3B2A1A"); val wine = Color.parseColor("#9B1C1C")
        val serif = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        val cy = h / 2; val cx = 112f; val r = 98f
        fill.color = Color.parseColor("#6E5426"); c.drawCircle(cx, cy, r, fill)
        fill.color = brass; c.drawCircle(cx, cy, r - 2f, fill)
        fill.color = ivory; c.drawCircle(cx, cy, r - 9f, fill)
        line.strokeCap = Paint.Cap.BUTT
        for (s in 0..240 step 10) {
            val a = angle(s.toFloat()) * PI.toFloat() / 180f; val major = s % 20 == 0
            line.color = ink; line.strokeWidth = if (major) 2f else 1f
            c.drawLine(cx + 84f * cos(a), cy + 84f * sin(a), cx + (if (major) 74f else 79f) * cos(a), cy + (if (major) 74f else 79f) * sin(a), line)
            if (s % 40 == 0) label(c, s.toString(), cx + 60f * cos(a), cy + 60f * sin(a) + 4.5f, 13f, ink, Paint.Align.CENTER, serif)
        }
        line.strokeCap = Paint.Cap.ROUND
        label(c, "km/h", cx, cy - 26f, 12f, ink, Paint.Align.CENTER, serif)
        // Rakam penceresi
        fill.color = ink; oval.set(cx - 27f, cy + 28f, cx + 27f, cy + 56f); c.drawRoundRect(oval, 5f, 5f, fill)
        label(c, if (m.hasFix) speed.roundToInt().toString() else "–", cx, cy + 50f, 22f, if (m.over) redSoft else ivory, Paint.Align.CENTER, serif)
        val a = angle(speed) * PI.toFloat() / 180f
        line.color = wine; line.strokeWidth = 4f
        c.drawLine(cx - 16f * cos(a), cy - 16f * sin(a), cx + 74f * cos(a), cy + 74f * sin(a), line)
        fill.color = brass; c.drawCircle(cx, cy, 9f, fill); fill.color = ink; c.drawCircle(cx, cy, 4f, fill)

        val l = 224f; val t = cy - 22f
        label(c, if (m.hasFix) Format.km(m.tripMeters) else "GPS bekleniyor", l + 4f, cy - 62f, if (m.hasFix) 18f else 13f, ivory, face = serif)
        label(c, Format.minutes(m.tripMinutes), l + 4f, cy - 44f, 13f, Color.parseColor("#D8C49A"), face = Typeface.SERIF)
        sign(c, m, w - 36f, cy - 64f, 22f)
        fill.color = brass; oval.set(l, t, w - 12f, cy + 92f); c.drawRoundRect(oval, 8f, 8f, fill)
        fill.color = ivory; oval.set(l + 3f, t + 3f, w - 15f, cy + 89f); c.drawRoundRect(oval, 6f, 6f, fill)
        val mid = (l + w - 12f) / 2; val room = w - l - 34f
        label(c, m.title, mid, t + 32f, 16f, ink, Paint.Align.CENTER, serif, room)
        label(c, m.subtitle, mid, t + 51f, 12.5f, Color.parseColor("#6B5136"), Paint.Align.CENTER, Typeface.SERIF, room)
        controls(c, m, mid, t + 84f, 46f, false, ink)
    }

    // ---------------- Afiş ----------------

    private fun poster(c: Canvas, m: DashModel, speed: Float) {
        val ink = Color.parseColor("#140A05")
        val bold = Typeface.create("sans-serif-black", Typeface.NORMAL)
        val oy = (h - MIN_H) / 2
        label(c, if (m.hasFix) speed.roundToInt().toString() else "–", 10f, oy + 134f, 164f, ink, face = bold)
        val right = w - 16f
        if (m.limit != null) sign(c, m, w - 40f, oy + 40f, 26f)
        label(c, if (m.hasFix) "km/h" else "GPS yok", right, oy + 92f, 17f, ink, Paint.Align.RIGHT, bold)
        label(c, Format.km(m.tripMeters), right, oy + 114f, 15f, ink, Paint.Align.RIGHT, medium)
        label(c, Format.minutes(m.tripMinutes), right, oy + 131f, 12.5f, ink, Paint.Align.RIGHT, medium)
        fill.color = ink; c.drawRect(-w, h - 58f, 2 * w, 2 * h, fill)
        music(c, m, 16f, h - 32f, white, soft, if (m.over) Color.parseColor("#FFD400") else Color.parseColor("#FF8A55"))
    }

    // ---------------- Yol levhası ----------------

    private fun board(c: Canvas, m: DashModel, speed: Float) {
        val panel = if (m.over) Color.parseColor("#A32D2D") else Color.parseColor("#0B4EA2")
        fill.color = white; oval.set(8f, 8f, w - 8f, h - 8f); c.drawRoundRect(oval, 16f, 16f, fill)
        fill.color = panel; oval.set(11f, 11f, w - 11f, h - 11f); c.drawRoundRect(oval, 13f, 13f, fill)
        line.color = white; line.strokeWidth = 2f; oval.set(15f, 15f, w - 15f, h - 15f); c.drawRoundRect(oval, 10f, 10f, line)
        val split = h - 66f
        c.drawLine(15f, split, w - 15f, split, line)
        val cy = (15f + split) / 2
        // Düz git oku
        fill.color = white
        path.rewind(); path.moveTo(44f, cy - 38f); path.lineTo(62f, cy - 14f); path.lineTo(50f, cy - 14f); path.lineTo(50f, cy + 38f)
        path.lineTo(38f, cy + 38f); path.lineTo(38f, cy - 14f); path.lineTo(26f, cy - 14f); path.close(); c.drawPath(path, fill)
        label(c, if (m.hasFix) speed.roundToInt().toString() else "–", 80f, cy + 32f, 90f, white, face = medium)
        val x = 88f + text.measureText(if (m.hasFix) speed.roundToInt().toString() else "–")
        label(c, if (m.hasFix) "km/h" else "GPS yok", min(x, w - 134f), cy + 32f, 14f, white, face = medium)
        val right = w - 28f
        sign(c, m, w - 54f, cy - 18f, 26f)
        label(c, "${Format.km(m.tripMeters)}", right, cy + 32f, 15f, white, Paint.Align.RIGHT, medium)
        label(c, Format.minutes(m.tripMinutes), right, cy + 48f, 12f, white, Paint.Align.RIGHT)
        val room = w - 200f
        label(c, m.title, 28f, split + 26f, 15f, white, face = medium, max = room)
        label(c, m.subtitle, 28f, split + 42f, 12f, white, max = room)
        controls(c, m, w - 88f, split + 26f, 46f, false)
    }

    // ---------------- Pusula ----------------

    private fun compass(c: Canvas, m: DashModel, speed: Float, phase: Float, map: Boolean, heading: Float?) {
        val cx = w / 2; val cy = h / 2; val r = 84f
        if (!map) streets(c, phase, cx, cy, Color.parseColor("#253241"), Color.parseColor("#1F3A30"), Color.parseColor("#3B4B5E"), Color.parseColor("#8A7440"), orange)
        line.color = Color.parseColor("#E00D1219"); line.strokeWidth = 24f; c.drawCircle(cx, cy, r, line)
        line.color = orange; line.strokeWidth = 1.5f; c.drawCircle(cx, cy, r + 12f, line)
        val turn = heading ?: 0f
        for (i in 0 until 24) {
            val deg = i * 15
            val a = (deg - turn - 90f) * PI.toFloat() / 180f
            if (deg % 45 == 0) label(c, directions[deg / 45], cx + r * cos(a), cy + r * sin(a) + 5f, if (deg % 90 == 0) 15f else 11f, if (deg == 0) redSoft else if (deg % 90 == 0) white else soft, Paint.Align.CENTER, medium)
            else { line.color = muted; line.strokeWidth = 1.3f; c.drawLine(cx + (r - 4f) * cos(a), cy + (r - 4f) * sin(a), cx + (r + 4f) * cos(a), cy + (r + 4f) * sin(a), line) }
        }
        val side = cx - r - 12f - 16f
        fun box(l: Float, t: Float, b: Float) { fill.color = Color.parseColor("#F00D1219"); oval.set(l, t, l + side, b); c.drawRoundRect(oval, 14f, 14f, fill) }
        box(8f, cy - 62f, cy + 62f)
        val lx = 8f + side / 2
        number(c, m, speed, lx, cy + 8f, 46f, Paint.Align.CENTER, medium)
        label(c, if (m.hasFix) "km/h" else "GPS yok", lx, cy + 26f, 12f, soft, Paint.Align.CENTER)
        label(c, Format.km(m.tripMeters), lx, cy + 48f, 12.5f, white, Paint.Align.CENTER, medium, side - 8f)
        val l = w - 8f - side; val rx = l + side / 2
        box(l, cy - 4f, cy + 92f)
        label(c, m.title, rx, cy + 20f, 13f, white, Paint.Align.CENTER, medium, side - 12f)
        label(c, m.subtitle, rx, cy + 36f, 11f, soft, Paint.Align.CENTER, max = side - 12f)
        controls(c, m, rx, cy + 65f, min(31f, side * 0.35f), false)
        sign(c, m, w - 34f, cy - 60f, 23f)
    }

    // ---------------- Panorama ----------------

    private fun panorama(c: Canvas, m: DashModel, speed: Float, phase: Float, map: Boolean) {
        val dark = Color.parseColor("#0B0F14")
        val low = h - PAN_BOTTOM
        if (!map) streets(c, phase, w / 2, (PAN_TOP + low) / 2 - 8f, Color.parseColor("#253241"), Color.parseColor("#1F3A30"), Color.parseColor("#3B4B5E"), Color.parseColor("#8A7440"), orange)
        fill.color = dark; c.drawRect(-w, -h, 2 * w, PAN_TOP, fill); c.drawRect(-w, low, 2 * w, 2 * h, fill)
        fill.color = Color.parseColor("#26313B"); c.drawRect(-w, PAN_TOP - 3f, 2 * w, PAN_TOP, fill)
        fill.color = if (m.over) red else orange; c.drawRect(0f, PAN_TOP - 3f, w * (speed / SCALE_MAX).coerceIn(0f, 1f), PAN_TOP, fill)
        number(c, m, speed, 14f, 44f, 48f, Paint.Align.LEFT, medium)
        val x = 20f + text.measureText(if (m.hasFix) speed.roundToInt().toString() else "–")
        label(c, if (m.hasFix) "km/h" else "GPS bekleniyor", x, 44f, 13f, muted)
        label(c, Format.km(m.tripMeters), w - 68f, 26f, 15f, white, Paint.Align.RIGHT, medium)
        label(c, "${Format.minutes(m.tripMinutes)} · ${m.clock}", w - 68f, 43f, 12f, muted, Paint.Align.RIGHT)
        sign(c, m, w - 32f, 28f, 20f)
        music(c, m, 16f, h - 33f, white, muted, white)
    }

    // ---------------- Ortak parçalar ----------------

    private fun alpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a shl 24)

    /** Harita üstünde yazı okunsun diye koyu zemin. */
    private fun panel(c: Canvas, l: Float, t: Float, r: Float, b: Float, a: Int) {
        fill.color = alpha(Color.parseColor("#0A0C12"), a)
        oval.set(l, t, r, b)
        c.drawRoundRect(oval, 10f, 10f, fill)
    }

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

    private fun number(c: Canvas, m: DashModel, speed: Float, x: Float, y: Float, size: Float, align: Paint.Align, face: Typeface) =
        label(c, if (m.hasFix) speed.roundToInt().toString() else "–", x, y, size, if (m.over) redSoft else white, align, face)

    private fun ticks(c: Canvas, cx: Float, cy: Float, outer: Float, small: Float, large: Float, num: Float, color: Int, numColor: Int) {
        line.strokeCap = Paint.Cap.BUTT
        for (s in 0..240 step 10) {
            val a = angle(s.toFloat()) * PI.toFloat() / 180f
            val major = s % 40 == 0
            val hot = s >= 200
            val inner = if (major) large else small
            line.color = if (hot) red else color; line.strokeWidth = if (major) 1.7f else 0.9f
            c.drawLine(cx + outer * cos(a), cy + outer * sin(a), cx + inner * cos(a), cy + inner * sin(a), line)
            if (major) label(c, s.toString(), cx + num * cos(a), cy + num * sin(a) + 3.5f, 10f, if (hot) redSoft else numColor, Paint.Align.CENTER)
        }
        line.strokeCap = Paint.Cap.ROUND
    }

    private fun arc(c: Canvas, cx: Float, cy: Float, r: Float, speed: Float, width: Float, color: Int) {
        val sweep = angle(speed) - 135f
        if (sweep <= 0.3f) return
        line.color = color; line.strokeWidth = width
        oval.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(oval, 135f, sweep, false, line)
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

    private fun progress(c: Canvas, m: DashModel, x1: Float, x2: Float, y: Float, color: Int) {
        if (m.durationMs <= 0) return
        line.strokeWidth = 3f; line.color = Color.parseColor("#4A4452"); c.drawLine(x1, y, x2, y, line)
        val p = part(m)
        if (p > 0f) { line.color = color; c.drawLine(x1, y, x1 + (x2 - x1) * p, y, line) }
        label(c, Format.time(m.positionMs), x1, y + 16f, 10.5f, muted)
        label(c, Format.time(m.durationMs), x2, y + 16f, 10.5f, muted, Paint.Align.RIGHT)
    }

    /** Geri, çal/duraklat, ileri. [accent]: ortadaki düğme renkli daire. */
    private fun controls(c: Canvas, m: DashModel, cx: Float, cy: Float, gap: Float, accent: Boolean, color: Int = white) {
        val r = if (accent) 15f else 14f
        val big = if (accent) 21f else 14f
        if (accent) {
            fill.color = Color.parseColor("#2A2233")
            c.drawCircle(cx - gap, cy, r, fill); c.drawCircle(cx + gap, cy, r, fill)
            fill.color = orange; c.drawCircle(cx, cy, big, fill)
        }
        fill.color = color
        skip(c, cx - gap, cy, -1f); skip(c, cx + gap, cy, 1f)
        if (accent) fill.color = Color.parseColor("#26100A")
        if (m.playing) {
            c.drawRect(cx - 7f, cy - 9f, cx - 2f, cy + 9f, fill); c.drawRect(cx + 2f, cy - 9f, cx + 7f, cy + 9f, fill)
        } else {
            path.rewind(); path.moveTo(cx - 6f, cy - 10f); path.lineTo(cx + 10f, cy); path.lineTo(cx - 6f, cy + 10f); path.close()
            c.drawPath(path, fill)
        }
        buttons += Button(Tap.PREV, cx - gap, cy, r)
        buttons += Button(Tap.PLAY, cx, cy, big)
        buttons += Button(Tap.NEXT, cx + gap, cy, r)
    }

    private fun skip(c: Canvas, x: Float, y: Float, d: Float) {
        path.rewind(); path.moveTo(x - 5f * d, y - 6.5f); path.lineTo(x + 4f * d, y); path.lineTo(x - 5f * d, y + 6.5f); path.close()
        c.drawPath(path, fill)
        c.drawRect(min(x + 4f * d, x + 6.2f * d), y - 6.5f, max(x + 4f * d, x + 6.2f * d), y + 6.5f, fill)
    }
}
