package com.novay.speed

import android.annotation.SuppressLint
import android.content.Context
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

/** Tasarımların arkasındaki harita. 3 boyutlu [MapLayer] açılamazsa sade [RoadMapLayer]. */
interface MapBackground {
    val view: View
    fun setDesign(d: Design)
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
    private val pointer = Pointer(context)
    private val map3d: MapView
    private var failed = false
    private var loaded = false
    private val retry = Runnable { if (!closed) map?.setStyle(Style.Builder().fromJson(MapStyle.json(design.light))) }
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
            m.setStyle(Style.Builder().fromJson(MapStyle.json(design.light)))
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

    override fun setDesign(d: Design) {
        if (d == design) return
        val restyle = d.light != design.light
        design = d
        if (restyle) map?.setStyle(Style.Builder().fromJson(MapStyle.json(d.light)))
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

    private fun place(): Rect = area ?: Rect(0, 0, view.width, view.height)

    private fun move(loc: Location, smooth: Boolean) {
        val m = map ?: return
        val w = view.width; val h = view.height
        if (w == 0 || h == 0) { view.post { if (!closed && view.width > 0) last?.let { move(it, false) } }; return }
        // Dururken GPS yönü güvenilmez: harita dönmesin
        if (loc.hasBearing() && loc.speed > 2.2f) bearing = loc.bearing.toDouble()
        val a = place(); val (fx, fy) = design.focus
        val x = a.left + a.width() * fx; val y = a.top + a.height() * fy
        // Araba, tasarımda boş kalan yere denk gelsin: boşluklar noktayı ortalar
        val pad = doubleArrayOf((2.0 * x - w).coerceAtLeast(0.0), (2.0 * y - h).coerceAtLeast(0.0), (w - 2.0 * x).coerceAtLeast(0.0), (h - 2.0 * y).coerceAtLeast(0.0))
        // Hızlı giderken uzağı göster
        val zoom = when { loc.speed > 25f -> 15.0; loc.speed > 14f -> 15.8; else -> 16.6 }
        val to = CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder().target(LatLng(loc.latitude, loc.longitude)).zoom(zoom).bearing(bearing).tilt(58.0).padding(pad[0], pad[1], pad[2], pad[3]).build()
        )
        // Saniyede bir gelen konumlar arasında sabit hızla ak
        if (smooth) m.easeCamera(to, 1_050, false) else m.moveCamera(to)
    }

    override fun close() {
        closed = true; map = null; view.removeCallbacks(retry)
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
            val light = design.light
            val haze = if (light) 0xE8F1F7 else 0x0A1424
            p.shader = LinearGradient(0f, 0f, 0f, height * 0.42f, haze or (0xF5 shl 24), haze, Shader.TileMode.CLAMP); p.color = Color.BLACK
            c.drawRect(0f, 0f, width.toFloat(), height * 0.42f, p); p.shader = null
            val a = place(); val (fx, fy) = design.focus
            val u = a.width() / 380f
            problem()?.let { s ->
                text.textSize = 12f * u
                val x = a.left + a.width() * fx; val y = a.top + a.height() * fy - 40f * u; val half = text.measureText(s) / 2 + 10f * u
                box.set(x - half, y - 10f * u, x + half, y + 10f * u); p.color = if (light) 0xF2FFFFFF.toInt() else 0xE60D1219.toInt(); c.drawRoundRect(box, 10f * u, 10f * u, p)
                text.color = if (light) 0xFF0B2A4A.toInt() else Color.WHITE; c.drawText(s, x, y + 4.2f * u, text)
            }
            if (last == null) return
            c.save(); c.translate(a.left + a.width() * fx, a.top + a.height() * fy)
            val tone = if (light) 0x1769E0 else 0x2A9BFF
            c.save(); c.scale(u, u * 0.72f)
            p.color = tone or (0x30 shl 24); c.drawCircle(0f, 0f, 27f, p); p.color = tone or (0x48 shl 24); c.drawCircle(0f, 0f, 20f, p)
            for (s in intArrayOf(1, -1)) {
                path.rewind(); path.moveTo(0f, -18f); path.lineTo(14f * s, 15f); path.lineTo(0f, 7f); path.close()
                p.color = if (light) (if (s == 1) 0xFF0F4FA8.toInt() else 0xFF1769E0.toInt()) else if (s == 1) 0xFFC4DCF7.toInt() else Color.WHITE
                c.drawPath(path, p)
            }
            c.restore()
            val name = street().let { if (it.length > 26) it.take(25) + "…" else it }
            if (name.isNotBlank() && design.names) {
                text.textSize = 11.5f * u
                val half = text.measureText(name) / 2 + 9f * u
                box.set(-half, 16f * u, half, 34f * u); p.color = if (light) 0xF2FFFFFF.toInt() else 0xE60D1219.toInt(); c.drawRoundRect(box, 9f * u, 9f * u, p)
                text.color = if (light) 0xFF0B2A4A.toInt() else Color.WHITE; c.drawText(name, 0f, 29f * u, text)
            }
            c.restore()
        }
    }
}
