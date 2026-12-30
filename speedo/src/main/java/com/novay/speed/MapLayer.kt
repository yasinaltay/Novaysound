package com.novay.speed

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.location.Location
import android.util.Log
import android.view.View
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapColorScheme
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions

/** Temaların arkasındaki harita: Google (anahtar varsa) ya da OpenStreetMap ([RoadMapLayer]). */
interface MapBackground {
    val view: View
    fun setDesign(d: Design)
    fun setVisibleArea(r: Rect?)
    fun onLocation(loc: Location)
    fun refresh() {}
    fun close()
}

/** Temaların arkasındaki Google haritası: temaya göre koyu ya da açık, gidiş yönüne döner, arabayı takip eder. */
class MapLayer(context: Context, private var design: Design) : MapBackground {
    private var map: GoogleMap? = null
    private var car: Marker? = null
    private var last: Location? = null
    private var bearing = 0f
    private var area: Rect? = null
    private var closed = false

    override val view = MapView(context, GoogleMapOptions().mapColorScheme(scheme(design))).apply {
        onCreate(null); onStart(); onResume()
    }

    init {
        view.getMapAsync { m ->
            if (closed) return@getMapAsync
            map = m
            m.uiSettings.apply {
                isMapToolbarEnabled = false; isZoomControlsEnabled = false
                isCompassEnabled = false; isMyLocationButtonEnabled = false
            }
            applyPadding()
            last?.let { move(it, false) }
        }
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyPadding() }
    }

    override fun setDesign(d: Design) {
        if (d == design) return
        design = d
        map?.mapColorScheme = scheme(d)
        applyPadding()
        last?.let { move(it, false) }
    }

    override fun setVisibleArea(r: Rect?) { area = r?.takeIf { !it.isEmpty }?.let { Rect(it) }; applyPadding() }

    private fun scheme(d: Design) = if (d == Design.DAY) MapColorScheme.LIGHT else MapColorScheme.DARK

    /** Araba işareti, tasarımda boş kalan yere denk gelsin. */
    private fun applyPadding() {
        val m = map ?: return
        val w = view.width; val h = view.height
        if (w == 0 || h == 0) return
        val a = area ?: Rect(0, 0, w, h)
        val aw = a.width(); val ah = a.height()
        val (l, t, r) = when (design) {
            Design.WAVES -> Triple((aw * 0.38f).toInt(), (ah * 0.3f).toInt(), (aw * 0.4f).toInt())
            Design.ROAD -> Triple(0, (ah * 0.35f).toInt(), 0)
            Design.DIALS -> Triple(0, 0, 0)
            Design.FULL, Design.CARDS, Design.RETRO -> Triple(0, 0, 0)
            Design.DAY -> Triple((aw * 0.3f).toInt(), (ah * 0.1f).toInt(), 0)
            Design.BIG -> Triple((aw * 0.55f).toInt(), (ah * 0.3f).toInt(), (aw * 0.1f).toInt())
        }
        m.setPadding(a.left + l, a.top + t, w - a.right + r, h - a.bottom)
    }

    override fun onLocation(loc: Location) { move(loc, last != null); last = loc }

    private fun move(loc: Location, smooth: Boolean) {
        val m = map ?: return
        // Dururken GPS yönü güvenilmez: harita dönmesin
        if (loc.hasBearing() && loc.speed > 2.2f) bearing = loc.bearing
        val here = LatLng(loc.latitude, loc.longitude)
        val marker = car ?: m.addMarker(
            MarkerOptions().position(here).flat(true).anchor(0.5f, 0.5f).icon(BitmapDescriptorFactory.fromBitmap(arrow()))
        )?.also { car = it }
        marker?.position = here
        marker?.rotation = bearing
        // Hızlı giderken uzağı göster
        val zoom = when { loc.speed > 25f -> 15.5f; loc.speed > 14f -> 16.2f; else -> 17f }
        val camera = CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder().target(here).zoom(zoom).bearing(bearing).tilt(if (design == Design.ROAD) 60f else 40f).build()
        )
        if (smooth) m.animateCamera(camera, 950, null) else m.moveCamera(camera)
    }

    private fun arrow(): Bitmap {
        val s = (30 * view.resources.displayMetrics.density).toInt().coerceAtLeast(24)
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val f = s.toFloat()
        val path = Path().apply { moveTo(f * .5f, f * .08f); lineTo(f * .86f, f * .88f); lineTo(f * .5f, f * .7f); lineTo(f * .14f, f * .88f); close() }
        p.color = Color.parseColor("#FF7A45"); c.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = f * .06f; p.color = Color.WHITE; p.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, p)
        return b
    }

    override fun close() {
        closed = true
        map = null; car = null
        runCatching { view.onPause(); view.onStop(); view.onDestroy() }.onFailure { Log.w("NovayHiz", "Harita kapatılamadı", it) }
    }
}
