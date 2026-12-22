package com.novay.sound.playback

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.novay.sound.util.CrashLogger
import com.novay.sound.util.Road
import com.novay.sound.util.RoadMatcher
import com.novay.sound.util.RoadTile
import com.novay.sound.util.RoadTileStore
import com.novay.sound.util.SpeedLimits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ekranda gösterilecek hız bilgisi. limit: null bilinmiyor, SpeedLimits.NONE sınırsız. */
data class SpeedInfo(
    val speed: Int = 0,
    val limit: Int? = null,
    val hasFix: Boolean = false,
    val message: String? = null       // "Hız için konum izni gerekli" gibi
) {
    val over get() = limit != null && limit > 0 && speed > limit + 3

    /** Yazı hali: "⚠ 112 km/h · Sınır 100" */
    fun text(): String = message ?: if (!hasFix) "GPS bekleniyor" else listOfNotNull(
        (if (over) "⚠ " else "") + "$speed km/h",
        when (limit) { null -> null; SpeedLimits.NONE -> "Sınırsız"; else -> "Sınır $limit" }
    ).joinToString(" · ")
}

/**
 * Arabadayken GPS hızını takip eder. Hız sınırı, telefona indirilen harita karesinden
 * (yaklaşık 2 x 2 km) gidiş yönüne göre bulunur: sunucuya tam konum gönderilmez.
 */
class SpeedTracker(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onInfo: (SpeedInfo?) -> Unit
) {
    private var lm: LocationManager? = null
    private var ticker: Job? = null
    private var speed = 0
    private var lastFixAt = 0L
    private var limit: Int? = null
    private var limitFoundAt = 0L
    private var roadId: Long? = null
    private var loading: Job? = null
    private val store = RoadTileStore(java.io.File(context.cacheDir, "roads"))
    /** Son kullanılan kareler bellekte (en fazla 6). */
    private val tiles = LinkedHashMap<RoadTile, List<Road>>()
    /** İndirilemeyen kare: (deneme sayısı, bir sonraki deneme zamanı). */
    private val failed = HashMap<RoadTile, Pair<Int, Long>>()
    val running get() = lm != null

    private val listener = LocationListener { onLocation(it) }

    fun hasPermission() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        if (!hasPermission()) { onInfo(SpeedInfo(message = "Hız için konum izni gerekli")); return }
        val m = context.getSystemService(LocationManager::class.java) ?: return
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val provider = if (fine && m.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER
            else if (android.os.Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else LocationManager.NETWORK_PROVIDER
        runCatching { m.requestLocationUpdates(provider, 1_000L, 0f, listener, Looper.getMainLooper()) }
            .onFailure { CrashLogger.log("Hız: konum başlatılamadı", it); return }
        lm = m
        ticker = scope.launch {
            while (isActive) {
                delay(1_000)
                publish()
            }
        }
        publish()
    }

    fun stop() {
        runCatching { lm?.removeUpdates(listener) }
        lm = null
        ticker?.cancel()
        ticker = null
        loading?.cancel()
        limit = null
        roadId = null
        onInfo(null)
    }

    private fun onLocation(loc: Location) {
        lastFixAt = SystemClock.elapsedRealtime()
        val kmh = if (loc.hasSpeed()) loc.speed * 3.6f else 0f
        speed = if (kmh < 3f) 0 else Math.round(kmh)
        updateLimit(loc, kmh)
        publish()
    }

    private fun publish() {
        val now = SystemClock.elapsedRealtime()
        onInfo(SpeedInfo(speed = speed, limit = limit, hasFix = now - lastFixAt <= 5_000))
    }

    private fun updateLimit(loc: Location, kmh: Float) {
        val here = RoadTile.of(loc.latitude, loc.longitude)
        val moving = kmh >= 10f
        val bearing = if (moving && loc.hasBearing()) loc.bearing else null
        // Kareden çıkmadan sıradakini hazırla: 40 sn (en az 500 m) ilerisi
        val ahead = bearing?.let {
            val d = maxOf(500.0, loc.speed * 40.0) / 111_320.0
            val r = Math.toRadians(it.toDouble())
            RoadTile.of(loc.latitude + d * Math.cos(r), loc.longitude + d * Math.sin(r) / Math.cos(Math.toRadians(loc.latitude)))
        }
        load(here, ahead)

        // Dururken GPS yönü güvenilmez: bulunan sınır korunur
        if (!moving && limit != null) return
        val now = SystemClock.elapsedRealtime()
        val m = tiles[here]?.let { RoadMatcher.match(it, loc.latitude, loc.longitude, bearing, roadId) }
        when {
            m?.limit != null -> { limit = m.limit; limitFoundAt = now; roadId = m.roadId }
            // Yol belli ama sınırı haritada yok: eski yolun sınırını gösterme
            m != null -> { roadId = m.roadId; if (now - limitFoundAt > 5_000) limit = null }
            now - limitFoundAt > 20_000 -> { limit = null; roadId = null }
        }
    }

    private fun load(vararg wanted: RoadTile?) {
        if (loading?.isActive == true) return
        val now = SystemClock.elapsedRealtime()
        val t = wanted.firstOrNull { it != null && it !in tiles && (failed[it]?.second ?: 0L) <= now } ?: return
        loading = scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { store.load(t) } }
            r.onSuccess {
                failed.remove(t)
                tiles[t] = it
                while (tiles.size > 6) tiles.remove(tiles.keys.first())
            }.onFailure {
                // Sunucular yoğun olabilir: 30 sn, 1 dk, 2 dk, en fazla 5 dk arayla dene
                val n = (failed[t]?.first ?: 0) + 1
                failed[t] = n to SystemClock.elapsedRealtime() + minOf(300_000L, 30_000L shl (n - 1).coerceAtMost(4))
            }
        }
    }
}
