package com.novay.speed

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.location.Location
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Anahtarsız harita: hız sınırı için inen OpenStreetMap verisinden çizilir. Gidiş yönü yukarıdadır.
 * [tiles] inmiş kareler, [street] üzerinde gidilen yolun adı.
 */
@SuppressLint("ViewConstructor")
class RoadMapLayer(
    context: Context,
    private var design: Design,
    private val tiles: () -> Map<RoadTile, TileData>,
    private val street: () -> String
) : View(context), MapBackground {
    private companion object {
        const val M = 111_320.0
        const val KINDS = 4
        val WIDTHS = floatArrayOf(7f, 9f, 11f, 13f)
        /** Arabanın arkasında çizilen en uzak nokta: ufuk uzaklığına oranla. */
        const val NEAR = 0.7f
    }

    override val view: View get() = this

    /** Bir karenin çizime hazır hali: karenin güneybatı köşesine göre metre, yukarısı eksi. */
    private class Geo(t: RoadTile, d: TileData) {
        val kx = M * cos(Math.toRadians((t.south + t.north) / 2))
        private fun x(t: RoadTile, lon: Double) = ((lon - t.west) * kx).toFloat()
        private fun y(t: RoadTile, lat: Double) = (-(lat - t.south) * M).toFloat()
        val lines: Array<FloatArray> = Array(KINDS) { k ->
            val rs = d.roads.filter { it.kind == k }
            val out = FloatArray(rs.sumOf { (it.lats.size - 1) * 4 })
            var n = 0
            for (r in rs) for (i in 0 until r.lats.size - 1) {
                out[n++] = x(t, r.lons[i]); out[n++] = y(t, r.lats[i])
                out[n++] = x(t, r.lons[i + 1]); out[n++] = y(t, r.lats[i + 1])
            }
            out
        }
        /** Köşeler: x, y, x, y... */
        val shapes = d.shapes.map { s -> s.kind to FloatArray(s.lats.size * 2) { i -> if (i % 2 == 0) x(t, s.lons[i / 2]) else y(t, s.lats[i / 2]) } }
    }

    private class Colors(val ground: Int, val casing: Int, val roads: IntArray, val water: Int, val green: Int, val arrow: Int, val text: Int, val textBack: Int, val haze: Int)
    private fun c(s: String) = Color.parseColor(s)
    private val dark = Colors(c("#172030"), c("#0B111B"), intArrayOf(c("#3C4C66"), c("#54688A"), c("#A88A4A"), c("#E0A544")), c("#123F66"), c("#17382F"), c("#2A9BFF"), Color.WHITE, c("#E60D1219"), c("#F20A1220"))
    private val light = Colors(c("#EEF0EC"), c("#CFD4CB"), intArrayOf(Color.WHITE, Color.WHITE, c("#FFE3A3"), c("#FFC766")), c("#A9D3EE"), c("#C9E4C0"), c("#185FA5"), c("#042C53"), c("#F2FFFFFF"), c("#F2DCEBF5"))

    private val geos = HashMap<RoadTile, Pair<TileData, Geo>>()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER }
    private val arrow = Path()
    private val box = RectF()

    private var area: Rect? = null
    private var fix: Location? = null
    private var fixAt = 0L
    private var course = 0f
    private var ready = false
    private var lat = 0.0
    private var lon = 0.0
    private var bearing = 0f
    private var across = 450f
    private var lastFrame = 0L

    override fun setDesign(d: Design) { design = d; invalidate() }
    override fun setVisibleArea(r: Rect?) { area = r?.takeIf { !it.isEmpty }?.let { Rect(it) }; invalidate() }
    override fun refresh() = invalidate()
    override fun close() = geos.clear()

    override fun onLocation(loc: Location) {
        val p = fix
        // Dururken GPS yönü güvenilmez: harita dönmesin. Yön gelmiyorsa iki nokta arasından bulunur.
        if (loc.speed > 2.2f) {
            if (loc.hasBearing()) course = loc.bearing
            else if (p != null) {
                val dx = (loc.longitude - p.longitude) * cos(Math.toRadians(loc.latitude)); val dy = loc.latitude - p.latitude
                if (hypot(dx, dy) * M > 4) course = Math.toDegrees(atan2(dx, dy)).toFloat()
            }
        }
        fix = loc; fixAt = SystemClock.uptimeMillis()
        if (!ready || hypot((loc.longitude - lon) * cos(Math.toRadians(lat)), loc.latitude - lat) * M > 400) {
            ready = true; lat = loc.latitude; lon = loc.longitude; bearing = course
        }
        invalidate()
    }

    /** GPS saniyede bir gelir: arada hız ve yönle ilerlet. true: hâlâ hareket var. */
    private fun step(): Boolean {
        val f = fix ?: return false
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0.04f else ((now - lastFrame) / 1000f).coerceIn(0f, 0.2f)
        lastFrame = now
        val t = ((now - fixAt) / 1000.0).coerceIn(0.0, 1.5)
        val go = if (f.speed > 0.8f) f.speed * t else 0.0
        val r = Math.toRadians(course.toDouble())
        val toLat = f.latitude + go * cos(r) / M
        val toLon = f.longitude + go * sin(r) / (M * cos(Math.toRadians(f.latitude)))
        val k = 1 - exp(-5f * dt)
        lat += (toLat - lat) * k; lon += (toLon - lon) * k
        val turn = ((course - bearing + 540f) % 360f) - 180f
        bearing = (bearing + turn * k + 360f) % 360f
        // Hızlı giderken uzağı göster: ekranın genişliği 450 m'den 1500 m'ye çıkar
        val want = 450f + ((f.speed * 3.6f - 30f).coerceIn(0f, 100f)) * 10.5f
        across += (want - across) * (1 - exp(-0.8f * dt))
        return f.speed > 0.8f && now - fixAt < 1_600 || abs(turn) > 0.5f || abs(want - across) > 2f || hypot(toLat - lat, toLon - lon) * M > 0.4
    }

    override fun onDraw(canvas: Canvas) {
        val col = if (design == Design.DAY) light else dark
        canvas.drawColor(col.ground)
        val a = area ?: Rect(0, 0, width, height)
        val u = a.width() / 380f
        val moving = step()
        if (ready) {
            val (fx, fy) = design.focus
            val x = a.left + a.width() * fx
            val y = a.top + a.height() * fy
            val scale = a.width() / across
            // Navigasyondaki gibi öne eğik: ufuk ekranın üstünden biraz yukarıda
            far = (y + height * 0.12f).coerceAtLeast(height * 0.75f)
            up = y / (1 - y / far).coerceAtLeast(0.12f) + 40f * u
            side = maxOf(x, width - x) * (1 + up / far)
            cx = x; cy = y; zoom = scale
            val r = Math.toRadians(bearing.toDouble()); turnX = cos(r).toFloat(); turnY = sin(r).toFloat()
            world(canvas, col, u)
            fill.shader = android.graphics.LinearGradient(0f, 0f, 0f, y * 0.75f, col.haze, col.haze and 0xFFFFFF, android.graphics.Shader.TileMode.CLAMP)
            fill.color = Color.BLACK; canvas.drawRect(0f, 0f, width.toFloat(), y * 0.75f, fill); fill.shader = null
            car(canvas, col, x, y, u)
        }
        if (moving) postInvalidateDelayed(40) else lastFrame = 0L
    }

    // Eğik görünümü ekran kartı değil biz hesaplarız: arkada kalan uzun yollar bazı sürücüleri çökertiyor.
    private var far = 1f
    private var up = 0f
    private var side = 0f
    private var cx = 0f
    private var cy = 0f
    private var zoom = 1f
    private var turnX = 1f
    private var turnY = 0f

    /** Arabaya göre metreyi, yön yukarı gelecek şekilde piksele çevirir (henüz eğilmemiş). */
    private fun flatX(x: Float, y: Float) = (x * turnX + y * turnY) * zoom
    private fun flatY(x: Float, y: Float) = (y * turnX - x * turnY) * zoom
    /** Uzaklık bölücüsü: araba hizasında 1, ufka doğru büyür. */
    private fun depth(fy: Float) = 1f - fy / far

    private fun world(canvas: Canvas, col: Colors, u: Float) {
        val all = tiles()
        geos.keys.retainAll(all.keys)
        val visible = all.entries.mapNotNull { (t, d) ->
            val g = geos[t]?.takeIf { it.first === d } ?: (d to Geo(t, d)).also { geos[t] = it }
            val ox = ((t.west - lon) * g.second.kx).toFloat(); val oy = (-(t.south - lat) * M).toFloat()
            Triple(g.second, ox, oy)
        }
        for ((g, ox, oy) in visible) for ((kind, p) in g.shapes) {
            if (kind == Shape.Kind.RIVER) continue
            fill.color = if (kind == Shape.Kind.GREEN) col.green else col.water
            if (area(p, ox, oy)) canvas.drawPath(ground, fill)
        }
        // Nehirler 12 m genişlikte
        for (b in bands) b.n = 0
        for ((g, ox, oy) in visible) for ((kind, p) in g.shapes) if (kind == Shape.Kind.RIVER)
            for (i in 0 until p.size / 2 - 1) add(p[i * 2] + ox, p[i * 2 + 1] + oy, p[i * 2 + 2] + ox, p[i * 2 + 3] + oy)
        strokes(canvas, col.water, 12f * zoom)

        // Uzaklaşınca yollar incelsin, ama kaybolmasın
        val z = (450f / across).coerceIn(0.45f, 1f)
        val kinds = Array(KINDS) { k ->
            for (b in bands) b.n = 0
            for ((g, ox, oy) in visible) { val s = g.lines[k]; for (i in s.indices step 4) add(s[i] + ox, s[i + 1] + oy, s[i + 2] + ox, s[i + 3] + oy) }
            Array(bands.size) { bands[it].points.copyOf(bands[it].n) }
        }
        for (pass in 0..1) for (k in 0 until KINDS) kinds[k].forEachIndexed { i, pts ->
            if (pts.isEmpty()) return@forEachIndexed
            line.color = if (pass == 0) col.casing else col.roads[k]
            line.strokeWidth = (WIDTHS[k] + if (pass == 0) 2f else 0f) * u * z / bands[i].at
            canvas.drawLines(pts, line)
        }
    }

    /** Aynı uzaklıktaki çizgiler: hepsi aynı kalınlıkta çizilir. */
    private class Band(val from: Float, val at: Float) { var points = FloatArray(1024); var n = 0 }
    private val bands = arrayOf(Band(0f, 0.85f), Band(1.1f, 1.25f), Band(1.45f, 1.7f), Band(2f, 2.6f), Band(3.3f, 4.2f))

    private fun strokes(canvas: Canvas, color: Int, width: Float) {
        for (b in bands) if (b.n > 0) { line.color = color; line.strokeWidth = width / b.at; canvas.drawLines(b.points, 0, b.n, line) }
    }

    /** Çizgiyi (arabaya göre metre) kırpar, eğer, uzaklığına uygun gruba koyar. */
    private fun add(x1: Float, y1: Float, x2: Float, y2: Float) {
        var ax = flatX(x1, y1); var ay = flatY(x1, y1); var bx = flatX(x2, y2); var by = flatY(x2, y2)
        val low = far * NEAR
        if (minOf(ay, by) > low || maxOf(ay, by) < -up || minOf(ax, bx) > side || maxOf(ax, bx) < -side) return
        // Arkada kalan ve ufkun ötesindeki kısım kesilir
        fun cut(limit: Float, below: Boolean) {
            if (if (below) ay > limit else ay < limit) { ax += (bx - ax) * (limit - ay) / (by - ay); ay = limit }
            if (if (below) by > limit else by < limit) { bx = ax + (bx - ax) * (limit - ay) / (by - ay); by = limit }
        }
        cut(low, true); cut(-up, false)
        // Uzun çizgi yakından uzağa giderken incelsin
        val n = (abs(depth(ay) - depth(by)) / 0.35f).toInt().coerceAtMost(12) + 1
        var px = ax; var py = ay
        for (i in 1..n) {
            val qx = ax + (bx - ax) * i / n; val qy = ay + (by - ay) * i / n
            val w1 = depth(py); val w2 = depth(qy); val mid = (w1 + w2) / 2
            val b = bands.last { mid >= it.from }
            if (b.n + 4 > b.points.size) b.points = b.points.copyOf(b.points.size * 2)
            b.points[b.n++] = cx + px / w1; b.points[b.n++] = cy + py / w1; b.points[b.n++] = cx + qx / w2; b.points[b.n++] = cy + qy / w2
            px = qx; py = qy
        }
    }

    private val ground = Path()
    /** Su ya da yeşil alanı eğip [ground] yoluna yazar. false: görünmüyor. */
    private fun area(p: FloatArray, ox: Float, oy: Float): Boolean {
        val n = p.size / 2
        if (n < 3) return false
        val low = far * NEAR
        var l = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var t = Float.MAX_VALUE; var b = -Float.MAX_VALUE
        ground.rewind(); var first = true
        fun point(x: Float, y: Float) { val w = depth(y); val sx = cx + x / w; val sy = cy + y / w; if (first) ground.moveTo(sx, sy) else ground.lineTo(sx, sy); first = false }
        var px = flatX(p[2 * n - 2] + ox, p[2 * n - 1] + oy); var py = flatY(p[2 * n - 2] + ox, p[2 * n - 1] + oy)
        for (i in 0 until n) {
            val x = flatX(p[2 * i] + ox, p[2 * i + 1] + oy); val y = flatY(p[2 * i] + ox, p[2 * i + 1] + oy)
            l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); b = maxOf(b, y)
            if ((py > low) != (y > low)) point(px + (x - px) * (low - py) / (y - py), low)
            if (y <= low) point(x, y)
            px = x; py = y
        }
        if (first || t > low || b < -up || l > side || r < -side) return false
        ground.close()
        return true
    }

    private fun car(canvas: Canvas, col: Colors, x: Float, y: Float, u: Float) {
        canvas.save(); canvas.translate(x, y); canvas.scale(u, u * 0.76f)
        fill.color = (col.arrow and 0xFFFFFF) or (0x40 shl 24); canvas.drawCircle(0f, 0f, 21f, fill)
        fill.color = (col.arrow and 0xFFFFFF) or (0x30 shl 24); canvas.drawCircle(0f, 0f, 27f, fill)
        for (half in 0..1) {
            val s = if (half == 0) 1f else -1f
            arrow.rewind(); arrow.moveTo(0f, -18f); arrow.lineTo(14f * s, 15f); arrow.lineTo(0f, 7f); arrow.close()
            fill.color = if (col === light) (if (half == 0) c("#0F4FA8") else col.arrow) else if (half == 0) c("#C4DCF7") else Color.WHITE
            canvas.drawPath(arrow, fill)
        }
        canvas.restore()
        // Bu tasarımlarda adın sığacağı boş yer yok
        if (design == Design.NEON || design == Design.BIG) return
        val name = if (tiles().containsKey(RoadTile.of(lat, lon))) street() else "Harita iniyor…"
        if (name.isBlank()) return
        text.textSize = 11.5f * u
        val s = if (name.length > 26) name.take(25) + "…" else name
        val half = text.measureText(s) / 2 + 9f * u
        box.set(x - half, y + 17f * u, x + half, y + 35f * u)
        fill.color = col.textBack; canvas.drawRoundRect(box, 9f * u, 9f * u, fill)
        text.color = col.text; canvas.drawText(s, x, y + 30f * u, text)
    }
}
