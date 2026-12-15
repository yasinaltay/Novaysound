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
import com.novay.sound.util.SpeedLimits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Arabadayken GPS hızını ve OpenStreetMap hız sınırını takip eder,
 * Auto'nun çalıyor ekranı için "87 km/h · Sınır 100" yazısı üretir.
 */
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
    private var lastQuery: Location? = null
    private var lastQueryAt = 0L
    private var inFlight = false
    private var loggedLimitError = false
    private var failures = 0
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
        onInfo(null)
    }

    private fun onLocation(loc: Location) {
        lastFixAt = SystemClock.elapsedRealtime()
        val kmh = if (loc.hasSpeed()) loc.speed * 3.6f else 0f
        speed = if (kmh < 3f) 0 else Math.round(kmh)
        queryLimit(loc)
        publish()
    }

    private fun publish() {
        val now = SystemClock.elapsedRealtime()
        if (limit != null && now - limitFoundAt > 90_000) limit = null
        onInfo(SpeedInfo(speed = speed, limit = limit, hasFix = now - lastFixAt <= 5_000))
    }

    /** En fazla 8 sn'de bir; 150 m gitmediyse 20 sn'de bir. */
    private fun queryLimit(loc: Location) {
        if (inFlight) return
        val now = SystemClock.elapsedRealtime()
        val prev = lastQuery
        if (prev != null && now - lastQueryAt < 8_000) return
        if (prev != null && prev.distanceTo(loc) < 150f && now - lastQueryAt < 20_000) return
        inFlight = true
        lastQuery = loc
        lastQueryAt = now
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SpeedLimits.fetch(loc.latitude, loc.longitude) } }
            // Tüm sunucular art arda 5 kez başarısız olursa bir kez kaydet (kısa kesintiler kayda yazılmaz)
            if (r.isFailure) failures++ else failures = 0
            if (failures >= 5 && !loggedLimitError) { loggedLimitError = true; CrashLogger.log("Hız sınırı uzun süredir alınamıyor (OpenStreetMap)", r.exceptionOrNull()!!) }
            val l = r.getOrNull()
            inFlight = false
            if (l != null) { limit = l; limitFoundAt = SystemClock.elapsedRealtime(); publish() }
        }
    }
}
