package com.novay.speed

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.location.Location
import android.net.ConnectivityManager
import android.util.Log
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource

/** Tasarımların arkasındaki harita. 3 boyutlu [MapLayer] açılamazsa sade [RoadMapLayer]. */
interface MapBackground {
    val view: View
    fun setDesign(d: Design, light: Boolean = d.light)
    /** [r] haritada çizilir. [strip]: üstte yol tarifi şeridi var, ok onun altında kalan alana göre yerleşir. */
    fun setRoute(r: Route?, strip: Boolean) {}
    fun setSigns(l: List<RoadSign>) {}
    fun setLook(v: MapLook, trafficKey: String?) {}
    /** Parmakla gezilirken araba takip edilmez. */
    val free: Boolean get() = false
    fun pan(dx: Float, dy: Float) {}
    fun zoom(factor: Float, x: Float, y: Float) {}
    fun recenter() {}
    fun setVisibleArea(r: Rect?)
    fun onLocation(loc: Location)
    fun refresh() {}
    fun close()
}

/** MapLibre ile 3 boyutlu harita: gidiş yönüne döner, arabayı takip eder. [street] üzerinde gidilen yol. */
class MapLayer(private val context: Context, private var design: Design, private val waiting: () -> String, private val street: () -> String) : MapBackground {
    private var map: MapLibreMap? = null
    private var last: Location? = null
    private var bearing = 0.0
    private var area: Rect? = null
    private var closed = false
    private var light = design.light
    private var route: Route? = null
    private var strip = false
    /** Araba ekranında yazılar uzaktan okunur: ekran ne kadar büyükse o kadar büyütülür. */
    private val big = context.resources.displayMetrics.let { (minOf(it.widthPixels, it.heightPixels) / it.density / 420f).coerceIn(1f, 1.6f) }

    private var traffic: String? = null
    private var look = MapLook.TILTED
    override var free = false
        private set
    private val back = Runnable { recenter() }

    override fun setLook(v: MapLook, trafficKey: String?) {
        if (trafficKey != traffic) { traffic = trafficKey; map?.let { load(it) } }
        if (v != look) { look = v; pointer.invalidate(); last?.let { move(it, false) } }
    }

    /** Dokunulmadan 20 saniye geçince harita arabaya döner. */
    private fun roam(m: MapLibreMap) {
        if (!free) { m.cancelTransitions(); free = true }
        view.removeCallbacks(back); view.postDelayed(back, 20_000)
        pointer.invalidate()
    }
    override fun pan(dx: Float, dy: Float) { val m = map ?: return; if (last == null) return; roam(m); m.scrollBy(-dx, -dy) }
    override fun zoom(factor: Float, x: Float, y: Float) {
        val m = map ?: return; if (last == null || factor <= 0f) return
        roam(m)
        val by = kotlin.math.log2(factor.toDouble())
        // Bazı arabalar odağı bildirmez, -1 gönderir
        m.moveCamera(if (x < 0 || y < 0) CameraUpdateFactory.zoomBy(by) else CameraUpdateFactory.zoomBy(by, android.graphics.Point(x.toInt(), y.toInt())))
    }
    override fun recenter() {
        view.removeCallbacks(back)
        if (!free) return
        free = false; pointer.invalidate(); last?.let { move(it, true) }
    }

    private val pointer = Pointer(context)
    private val map3d: MapView
    /** Harita çizimi ve yer simgeleri: renkli yuvarlak içinde işaret. */
    private fun style(light: Boolean): Style.Builder {
        val b = Style.Builder().fromJson(MapStyle.json(light, big, traffic))
        val s = (24 * big * context.resources.displayMetrics.density).toInt()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = s * 0.5f }
        // Yol numarası levhaları: sarı federal yol, mavi otoban
        for ((id, back, edge) in listOf(Triple("levha", 0xFFF4CF45.toInt(), 0xFF2B2612.toInt()), Triple("levha-a", 0xFF1D5FBF.toInt(), Color.WHITE))) {
            val i = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val c = Canvas(i); val q = s * 0.12f
            p.color = edge; c.drawRoundRect(0f, 0f, s.toFloat(), s.toFloat(), q, q, p); p.color = back; c.drawRoundRect(s * 0.06f, s * 0.06f, s * 0.94f, s * 0.94f, q, q, p)
            b.withImage(id, i)
        }
        for (k in RoadSign.Kind.entries) b.withImage(k.image, signImage(k, s))
        b.withImage("tekyon", arrow(s, if (light) 0xFF7C8A99.toInt() else 0xFFE4ECF8.toInt(), true))
        b.withImage("rota-ok", arrow(s, Color.WHITE, false))
        if (traffic != null) for (k in Traffic.Incident.entries) b.withImage(k.image, incidentImage(k, s))
        for (k in MapStyle.Poi.entries) {
            val i = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val c = Canvas(i); val r = s / 2f
            p.color = Color.WHITE; c.drawCircle(r, r, r, p); p.color = k.color; c.drawCircle(r, r, r * 0.88f, p)
            p.color = Color.WHITE; c.drawText(k.sign, r, r - (p.ascent() + p.descent()) / 2, p)
            b.withImage(k.key, i)
        }
        return b
    }
    private fun incidentImage(k: Traffic.Incident, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.scale(size / 24f, size / 24f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG); p.color = Color.WHITE; c.drawCircle(12f, 12f, 12f, p)
        p.color = when (k) { Traffic.Incident.CLOSED -> 0xFFD9202A.toInt(); Traffic.Incident.WORKS -> 0xFFF5A400.toInt(); Traffic.Incident.DANGER -> 0xFFE5561B.toInt() }
        c.drawCircle(12f, 12f, 10.6f, p); p.color = Color.WHITE
        when (k) {
            Traffic.Incident.CLOSED -> c.drawRoundRect(5.5f, 10f, 18.5f, 14f, 1f, 1f, p)
            Traffic.Incident.WORKS -> { // kürekli işçi
                p.color = 0xFF2A1B00.toInt(); p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 2f
                c.drawCircle(10.2f, 6.6f, 1.8f, p); c.drawLine(10f, 9.6f, 9f, 13.4f, p); c.drawLine(9f, 13.4f, 7f, 18f, p); c.drawLine(9f, 13.4f, 11.6f, 18f, p)
                p.strokeWidth = 1.5f; c.drawLine(10f, 10f, 13.6f, 12.4f, p); c.drawLine(11.4f, 9f, 16f, 15.6f, p)
                c.drawPath(Path().apply { moveTo(14f, 18.4f); lineTo(16.6f, 15f); lineTo(19f, 18.4f); close() }, p)
            }
            Traffic.Incident.DANGER -> { c.drawRoundRect(10.7f, 5.4f, 13.3f, 13.8f, 1.2f, 1.2f, p); c.drawCircle(12f, 17f, 1.6f, p) }
        }
        return b
    }

    private fun signImage(k: RoadSign.Kind, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.scale(size / 24f, size / 24f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG); val t = Path(); val red = 0xFFD9202A.toInt()
        fun shape(color: Int, vararg v: Float) { t.rewind(); t.moveTo(v[0], v[1]); for (i in 2 until v.size step 2) t.lineTo(v[i], v[i + 1]); t.close(); p.color = color; c.drawPath(t, p) }
        fun octagon(r: Float, color: Int) = shape(color, *FloatArray(16) { i -> val a = Math.toRadians(22.5 + (i / 2) * 45.0); 12f + r * (if (i % 2 == 0) Math.cos(a) else Math.sin(a)).toFloat() })
        when (k) {
            RoadSign.Kind.LIGHT -> {
                p.color = Color.WHITE; c.drawRoundRect(6f, 0.5f, 18f, 23.5f, 4f, 4f, p); p.color = 0xFF1B2026.toInt(); c.drawRoundRect(7f, 1.5f, 17f, 22.5f, 3.2f, 3.2f, p)
                for ((i, q) in intArrayOf(0xFFFF4B3E.toInt(), 0xFFFFC21A.toInt(), 0xFF2FD566.toInt()).withIndex()) { p.color = q; c.drawCircle(12f, 5.6f + i * 6.4f, 2.5f, p) }
            }
            RoadSign.Kind.STOP -> {
                octagon(11.8f, Color.WHITE); octagon(10.6f, red)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 7.2f; p.typeface = Typeface.DEFAULT_BOLD; c.drawText("STOP", 12f, 14.6f, p)
            }
            RoadSign.Kind.YIELD -> { shape(Color.WHITE, 0f, 2f, 24f, 2f, 12f, 23f); shape(red, 1.6f, 3f, 22.4f, 3f, 12f, 21.2f); shape(Color.WHITE, 6.2f, 5.8f, 17.8f, 5.8f, 12f, 15.8f) }
            RoadSign.Kind.RAIL -> {
                p.strokeCap = Paint.Cap.BUTT
                for ((w, q) in listOf(6.4f to red, 4f to Color.WHITE)) { p.color = q; p.strokeWidth = w; c.drawLine(2f, 4f, 22f, 20f, p); c.drawLine(2f, 20f, 22f, 4f, p) }
                p.color = red; p.strokeWidth = 4f; for (q in listOf(floatArrayOf(2f, 4f, 5.4f, 6.7f), floatArrayOf(22f, 20f, 18.6f, 17.3f), floatArrayOf(2f, 20f, 5.4f, 17.3f), floatArrayOf(22f, 4f, 18.6f, 6.7f))) c.drawLine(q[0], q[1], q[2], q[3], p)
            }
        }
        return b
    }

    /** Tek yön ve rota oku: çizginin yönünde, yani sağa bakar. */
    private fun arrow(size: Int, tone: Int, stem: Boolean): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.scale(size / 24f, size / 24f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone; strokeWidth = if (stem) 2.6f else 4.2f; strokeCap = Paint.Cap.ROUND }
        if (stem) c.drawLine(4f, 12f, 19f, 12f, p); c.drawLine(19f, 12f, 14f, 7.5f, p); c.drawLine(19f, 12f, 14f, 16.5f, p)
        return b
    }
    private var signs: List<RoadSign> = emptyList()
    override fun setSigns(l: List<RoadSign>) { if (l !== signs) { signs = l; map?.style?.let { drawSigns(it) } } }
    private fun drawSigns(s: Style) { runCatching { s.getSourceAs<GeoJsonSource>("signs")?.setGeoJson(RoadSign.geoJson(signs)) }.onFailure { Log.w("NovayHiz", "Levhalar çizilemedi", it) } }
    private var failed = false
    private var loaded = false
    private val retry = Runnable { if (!closed) map?.let { load(it) } }
    private fun load(m: MapLibreMap) = m.setStyle(style(light)) { drawRoute(it); drawSigns(it) }
    private fun offline() = context.getSystemService(ConnectivityManager::class.java)?.let { it.activeNetwork == null } ?: false

    init {
        MapLibre.getInstance(context.applicationContext)
        // Doku kipi: gösterge haritanın üstüne sorunsuz çizilsin
        map3d = MapView(context, MapLibreMapOptions().textureMode(true).compassEnabled(false).logoEnabled(false).attributionEnabled(false)
            .maxPitchPreference(60.0).camera(CameraPosition.Builder().target(LatLng(51.73, 10.25)).zoom(5.0).build()))
        map3d.onCreate(null); map3d.onStart(); map3d.onResume()
    }

    override val view = FrameLayout(context).apply {
        addView(map3d, MATCH_PARENT, MATCH_PARENT); addView(pointer, MATCH_PARENT, MATCH_PARENT)
    }

    init {
        map3d.getMapAsync { m ->
            if (closed) return@getMapAsync
            map = m
            m.uiSettings.setAllGesturesEnabled(false)
            m.addOnCameraMoveListener { if (free) pointer.invalidate() }
            load(m)
            last?.let { move(it, false) }
        }
        map3d.addOnDidFinishLoadingMapListener { failed = false; loaded = true; pointer.invalidate() }
        map3d.addOnDidFailLoadingMapListener {
            Log.w("NovayHiz", "Harita yüklenemedi: $it")
            failed = true; pointer.invalidate()
            // İnternet sonradan gelirse kendiliğinden açılsın
            view.removeCallbacks(retry); view.postDelayed(retry, 10_000)
        }
        map3d.setMaximumFps(30)
    }

    /** Harita boşsa nedeni ekranda yazsın. */
    private fun problem(): String? = when {
        last == null -> waiting()
        !loaded && offline() -> "İnternet yok, harita inemiyor"
        failed -> "Harita yüklenemedi, yeniden deneniyor"
        else -> null
    }

    override fun setRoute(r: Route?, strip: Boolean) {
        if (r === route && strip == this.strip) return
        val moved = strip != this.strip
        route = r; this.strip = strip
        map?.style?.let { drawRoute(it) }
        if (moved) { pointer.invalidate(); last?.let { move(it, false) } }
    }
    private fun drawRoute(s: Style) { runCatching {
        s.getSourceAs<GeoJsonSource>("route")?.setGeoJson(route?.geoJson() ?: Route.EMPTY)
        s.getLayerAs<LineLayer>("flow")?.setProperties(PropertyFactory.lineOffset(Expression.raw(if (route != null) Traffic.NAV_OFFSET else Traffic.OFFSET)))
    }.onFailure { Log.w("NovayHiz", "Rota çizilemedi", it) } }

    override fun setDesign(d: Design, light: Boolean) {
        if (d == design && light == this.light) return
        val restyle = light != this.light
        design = d; this.light = light
        if (restyle) map?.let { load(it) }
        pointer.invalidate()
        last?.let { move(it, false) }
    }

    override fun setVisibleArea(r: Rect?) {
        area = r?.takeIf { !it.isEmpty }?.let { Rect(it) }
        pointer.invalidate()
        last?.let { move(it, false) }
    }

    override fun refresh() = pointer.invalidate()
    override fun onLocation(loc: Location) { move(loc, last != null); last = loc; pointer.invalidate() }

    private fun place(): Rect {
        val a = area ?: Rect(0, 0, view.width, view.height)
        return if (strip) Rect(a.left, a.top + DashRenderer.strip(a.width().toFloat(), a.height().toFloat()).toInt(), a.right, a.bottom) else a
    }

    private fun move(loc: Location, smooth: Boolean) {
        val m = map ?: return
        val w = view.width; val h = view.height
        if (w == 0 || h == 0) { view.post { if (!closed && view.width > 0) last?.let { move(it, false) } }; return }
        // Dururken GPS yönü güvenilmez: harita dönmesin
        if (loc.hasBearing() && loc.speed > 2.2f) bearing = loc.bearing.toDouble()
        if (free) return
        val a = place(); val (fx, fy) = design.focus
        val x = a.left + a.width() * fx; val y = a.top + a.height() * fy
        // Araba, tasarımda boş kalan yere denk gelsin: boşluklar noktayı ortalar
        val pad = doubleArrayOf((2.0 * x - w).coerceAtLeast(0.0), (2.0 * y - h).coerceAtLeast(0.0), (w - 2.0 * x).coerceAtLeast(0.0), (h - 2.0 * y).coerceAtLeast(0.0))
        // Hızlı giderken uzağı göster
        val zoom = when { loc.speed > 25f -> 15.0; loc.speed > 14f -> 16.0; else -> 16.9 }
        val to = CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder().target(LatLng(loc.latitude, loc.longitude)).zoom(zoom).bearing(if (look == MapLook.NORTH) 0.0 else bearing).tilt(if (look == MapLook.TILTED) 50.0 else 0.0).padding(pad[0], pad[1], pad[2], pad[3]).build()
        )
        // Saniyede bir gelen konumlar arasında sabit hızla ak
        if (smooth) m.easeCamera(to, 1_050, false) else m.moveCamera(to)
    }

    override fun close() {
        closed = true; map = null; view.removeCallbacks(retry); view.removeCallbacks(back)
        runCatching { map3d.onPause(); map3d.onStop(); map3d.onDestroy() }.onFailure { Log.w("NovayHiz", "Harita kapatılamadı", it) }
    }

    /** Ufuktaki sis, araba oku ve sokak adı. */
    @SuppressLint("ViewConstructor")
    private inner class Pointer(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val box = RectF()
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER }

        override fun onDraw(c: Canvas) {
            val haze = if (light) 0xE8F1F7 else 0x0A1424
            if (look == MapLook.TILTED) { p.shader = LinearGradient(0f, 0f, 0f, height * 0.24f, haze or (0xC8 shl 24), haze, Shader.TileMode.CLAMP); p.color = Color.BLACK
            c.drawRect(0f, 0f, width.toFloat(), height * 0.24f, p); p.shader = null }
            val a = place(); val (fx, fy) = design.focus
            val u = a.width() / 380f
            problem()?.let { s ->
                text.textSize = 12f * u
                val x = a.left + a.width() * fx; val y = a.top + a.height() * fy - 40f * u; val half = text.measureText(s) / 2 + 10f * u
                box.set(x - half, y - 10f * u, x + half, y + 10f * u); p.color = if (light) 0xF2FFFFFF.toInt() else 0xE60D1219.toInt(); c.drawRoundRect(box, 10f * u, 10f * u, p)
                text.color = if (light) 0xFF0B2A4A.toInt() else Color.WHITE; c.drawText(s, x, y + 4.2f * u, text)
            }
            if (last == null) return
            // Takip ederken ok yerinde durur, gezerken arabanın haritadaki yerine gider
            val at = if (free) map?.projection?.toScreenLocation(LatLng(last!!.latitude, last!!.longitude)) ?: return
                else android.graphics.PointF(a.left + a.width() * fx, a.top + a.height() * fy)
            c.save(); c.translate(at.x, at.y)
            val tone = 0x1A73E8
            c.save(); c.scale(u * 0.8f, if (look == MapLook.TILTED) u * 0.62f else u * 0.8f)
            if (free) c.rotate((bearing - (map?.cameraPosition?.bearing ?: bearing)).toFloat()) else if (look == MapLook.NORTH) c.rotate(bearing.toFloat())
            p.color = tone or (0x30 shl 24); c.drawCircle(0f, 0f, 27f, p); p.color = tone or (0x48 shl 24); c.drawCircle(0f, 0f, 20f, p)
            // Mavi ok, beyaz kenarlı: her zeminde seçilir
            path.rewind(); path.moveTo(0f, -18f); path.lineTo(14f, 15f); path.lineTo(0f, 7f); path.lineTo(-14f, 15f); path.close()
            p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.strokeJoin = Paint.Join.ROUND; c.drawPath(path, p); p.style = Paint.Style.FILL
            for (s in intArrayOf(1, -1)) {
                path.rewind(); path.moveTo(0f, -18f); path.lineTo(14f * s, 15f); path.lineTo(0f, 7f); path.close()
                p.color = if (s == 1) 0xFF1258C0.toInt() else 0xFF2B85FF.toInt()
                c.drawPath(path, p)
            }
            c.restore()
            val name = street().let { if (it.length > 26) it.take(25) + "…" else it }
            if (name.isNotBlank() && design.names && !free) {
                text.textSize = 11.5f * u
                val half = text.measureText(name) / 2 + 9f * u
                box.set(-half, 16f * u, half, 34f * u); p.color = if (light) 0xF2FFFFFF.toInt() else 0xE60D1219.toInt(); c.drawRoundRect(box, 9f * u, 9f * u, p)
                text.color = if (light) 0xFF0B2A4A.toInt() else Color.WHITE; c.drawText(name, 0f, 29f * u, text)
            }
            c.restore()
        }
    }
}
