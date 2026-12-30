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
        val shapes = d.shapes.map { s ->
            s.kind to Path().apply { s.lats.indices.forEach { i -> if (i == 0) moveTo(x(t, s.lons[0]), y(t, s.lats[0])) else lineTo(x(t, s.lons[i]), y(t, s.lats[i])) } }
        }
    }

    private class Colors(val ground: Int, val casing: Int, val roads: IntArray, val water: Int, val green: Int, val arrow: Int, val text: Int, val textBack: Int)
    private fun c(s: String) = Color.parseColor(s)
    private val dark = Colors(c("#1A222C"), c("#0E141B"), intArrayOf(c("#465467"), c("#5D6E82"), c("#9A8148"), c("#C4913C")), c("#1D4568"), c("#1E3A2C"), c("#FF7A45"), Color.WHITE, c("#D90D1219"))
    private val light = Colors(c("#EEF0EC"), c("#CFD4CB"), intArrayOf(Color.WHITE, Color.WHITE, c("#FFE3A3"), c("#FFC766")), c("#A9D3EE"), c("#C9E4C0"), c("#185FA5"), c("#042C53"), c("#F2FFFFFF"))

    private val geos = HashMap<RoadTile, Pair<TileData, Geo>>()
    private var buffer = FloatArray(4096)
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
            // DashRenderer sahnesinin ölçüleri: harita penceresi ve pusulanın ortası birebir tutsun
            val sceneBottom = a.height() - DashView.LOGO_DP * resources.displayMetrics.density
            val (fx, fy) = when (design) {
                Design.WAVES -> 0.30f to 0.17f
                Design.ROAD -> 0.50f to 0.50f
                Design.DIALS -> 0.50f to 0.50f
                Design.BIG -> 0.69f to 0.42f
                Design.DAY -> 0.62f to 0.50f
                Design.COMPASS -> 0.50f to sceneBottom / 2 / a.height()
                Design.PANORAMA -> 0.50f to (sceneBottom - DashRenderer.panoramaShift(a.width().toFloat(), sceneBottom)) / 2 / a.height()
                else -> 0.56f to 0.52f
            }
            val x = a.left + a.width() * fx
            val y = a.top + a.height() * fy
            val scale = a.width() / across
            canvas.save()
            canvas.translate(x, y); canvas.rotate(-bearing); canvas.scale(scale, scale)
            world(canvas, col, u, scale, hypot(width.toFloat(), height.toFloat()) / scale)
            canvas.restore()
            car(canvas, col, x, y, u)
        }
        text.textAlign = Paint.Align.LEFT; text.textSize = 9.5f * u; text.color = (col.text and 0xFFFFFF) or (0xB0 shl 24)
        val creditY = if (design != Design.PANORAMA) a.bottom - 5f * u
            else a.top + DashRenderer.panoramaBottom(a.width().toFloat(), a.height() - DashView.LOGO_DP * resources.displayMetrics.density) - 5f * u
        canvas.drawText("© OpenStreetMap", a.left + 8f * u, creditY, text)
        text.textAlign = Paint.Align.CENTER
        if (moving) postInvalidateDelayed(40) else lastFrame = 0L
    }

    private fun world(canvas: Canvas, col: Colors, u: Float, scale: Float, radius: Float) {
        val all = tiles()
        geos.keys.retainAll(all.keys)
        val visible = all.entries.mapNotNull { (t, d) ->
            val g = geos[t]?.takeIf { it.first === d } ?: (d to Geo(t, d)).also { geos[t] = it }
            val ox = ((t.west - lon) * g.second.kx).toFloat(); val oy = (-(t.south - lat) * M).toFloat()
            Triple(g.second, ox, oy)
        }
        for ((g, ox, oy) in visible) {
            if (g.shapes.isEmpty()) continue
            canvas.save(); canvas.translate(ox, oy)
            for ((kind, p) in g.shapes) when (kind) {
                Shape.Kind.GREEN -> { fill.color = col.green; canvas.drawPath(p, fill) }
                Shape.Kind.WATER -> { fill.color = col.water; canvas.drawPath(p, fill) }
                Shape.Kind.RIVER -> { line.color = col.water; line.strokeWidth = 12f; canvas.drawPath(p, line) }
            }
            canvas.restore()
        }
        // Uzaklaşınca yollar incelsin, ama kaybolmasın
        val z = (450f / across).coerceIn(0.45f, 1f)
        val widths = floatArrayOf(7f, 9f, 11f, 13f).map { it * u * z / scale }
        val gap = 2f * u * z / scale
        for (pass in 0..1) for (k in 0 until KINDS) {
            val n = collect(visible, k, radius)
            if (n == 0) continue
            line.color = if (pass == 0) col.casing else col.roads[k]
            line.strokeWidth = widths[k] + if (pass == 0) gap else 0f
            canvas.drawLines(buffer, 0, n, line)
        }
    }

    /** Ekrandaki yol parçalarını arabaya göre metre olarak [buffer]'a yazar. */
    private fun collect(visible: List<Triple<Geo, Float, Float>>, kind: Int, radius: Float): Int {
        var n = 0
        for ((g, ox, oy) in visible) {
            val s = g.lines[kind]
            var i = 0
            while (i < s.size) {
                val x1 = s[i] + ox; val y1 = s[i + 1] + oy; val x2 = s[i + 2] + ox; val y2 = s[i + 3] + oy
                i += 4
                if (maxOf(x1, x2) < -radius || minOf(x1, x2) > radius || maxOf(y1, y2) < -radius || minOf(y1, y2) > radius) continue
                if (n + 4 > buffer.size) buffer = buffer.copyOf(buffer.size * 2)
                buffer[n++] = x1; buffer[n++] = y1; buffer[n++] = x2; buffer[n++] = y2
            }
        }
        return n
    }

    private fun car(canvas: Canvas, col: Colors, x: Float, y: Float, u: Float) {
        arrow.rewind()
        arrow.moveTo(x, y - 14f * u); arrow.lineTo(x + 11f * u, y + 12f * u); arrow.lineTo(x, y + 6f * u); arrow.lineTo(x - 11f * u, y + 12f * u); arrow.close()
        line.color = Color.WHITE; line.strokeWidth = 4f * u; canvas.drawPath(arrow, line)
        fill.color = col.arrow; canvas.drawPath(arrow, fill)
        // Bu tasarımlarda adın sığacağı boş yer yok
        if (design == Design.WAVES || design == Design.DIALS || design == Design.BIG) return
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
