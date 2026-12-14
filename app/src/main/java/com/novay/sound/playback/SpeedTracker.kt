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
class SpeedTracker(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onText: (String?) -> Unit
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
    val running get() = lm != null

    private val listener = LocationListener { onLocation(it) }

    fun hasPermission() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        if (!hasPermission()) { onText("Hız için konum izni gerekli"); return }
        val m = context.getSystemService(LocationManager::class.java) ?: return
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val provider = if (fine && m.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER
            else if (android.os.Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else LocationManager.NETWORK_PROVIDER
        runCatching { m.requestLocationUpdates(provider, 1_000L, 0f, listener, Looper.getMainLooper()) }
            .onFailure { CrashLogger.log("Hız: konum başlatılamadı", it); return }
        lm = m
        CrashLogger.log("Hız göstergesi başladı (konum=$provider, hassas=$fine)", Exception("bilgi"))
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
        onText(null)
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
        if (now - lastFixAt > 5_000) { onText("GPS bekleniyor"); return }
        val l = limit
        val over = l != null && l > 0 && speed > l + 3
        val limitText = when {
            l == null -> null
            l == SpeedLimits.NONE -> "Sınırsız"
            else -> "Sınır $l"
        }
        onText(listOfNotNull((if (over) "⚠ " else "") + "$speed km/h", limitText).joinToString(" · "))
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
            val l = withContext(Dispatchers.IO) { runCatching { SpeedLimits.fetch(loc.latitude, loc.longitude) }.getOrNull() }
            inFlight = false
            if (l != null) { limit = l; limitFoundAt = SystemClock.elapsedRealtime(); publish() }
        }
    }
}
