package com.novay.speed

import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** GPS saniyede bir hız verir; ibre arada yumuşak ilerler. */
class Smoother(private val rate: Float = 5f) {
    var value = 0f
        private set

    /** true: hedefe varmadı, bir kare daha çizilmeli. */
    fun step(target: Float, dt: Float): Boolean {
        value += (target - value) * (1f - exp(-rate * dt.coerceIn(0f, 0.5f)))
        if (abs(target - value) < 0.1f) value = target
        return value != target
    }

    fun jump(to: Float) { value = to }
}

/** Yolculuk: mesafe ve süre. 30 dakika ara verilince yeni yolculuk başlar. */
class TripMeter(saved: String? = null) {
    companion object {
        const val BREAK_MS = 30 * 60_000L

        fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val a = sin(Math.toRadians(lat2 - lat1) / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(Math.toRadians(lon2 - lon1) / 2).pow(2)
            return 2 * 6_371_000.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        }
    }

    var meters = 0.0
        private set
    private var startAt = 0L
    private var lastAt = 0L
    private var lat = Double.NaN
    private var lon = Double.NaN
    private var pointAt = 0L

    init {
        val p = saved?.split(';')
        if (p?.size == 3) runCatching {
            val m = p[0].toDouble(); val s = p[1].toLong(); val l = p[2].toLong()
            meters = m; startAt = s; lastAt = l
        }
    }

    fun save() = String.format(Locale.ROOT, "%.0f;%d;%d", meters, startAt, lastAt)

    fun onFix(newLat: Double, newLon: Double, kmh: Float, now: Long) {
        // now < lastAt: telefonun saati geri alınmış
        if (startAt == 0L || now - lastAt > BREAK_MS || now < lastAt) {
            meters = 0.0; startAt = now; lat = Double.NaN
        }
        lastAt = now
        if (lat.isNaN()) { point(newLat, newLon, now); return }
        val d = distance(lat, lon, newLat, newLon)
        val seconds = (now - pointAt) / 1000.0
        when {
            // Dururken GPS titremesi yol sayılmaz; tünel gibi uzun aralar kuş uçuşu eklenir
            kmh < 3f && !(seconds > 10 && d > 100) -> return
            // 100 m/sn üstü: GPS sıçraması
            seconds <= 0 || d / seconds > 100 -> Unit
            else -> meters += d
        }
        point(newLat, newLon, now)
    }

    private fun point(a: Double, o: Double, now: Long) { lat = a; lon = o; pointAt = now }

    fun minutes(now: Long): Int = when {
        startAt == 0L || now < startAt || now - lastAt > BREAK_MS -> 0
        else -> ((now - startAt) / 60_000).toInt()
    }

    fun metersAt(now: Long): Double = if (now - lastAt > BREAK_MS || now < lastAt) 0.0 else meters
}

object Format {
    /** 9,8 km · 124 km */
    fun km(meters: Double): String {
        val km = meters / 1000
        return if (km < 99.95) String.format(Locale.GERMANY, "%.1f km", km) else "${Math.round(km)} km"
    }

    fun minutes(m: Int): String = if (m < 60) "$m dk" else "${m / 60} sa ${m % 60} dk"

    fun time(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return if (s < 3600) String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
        else String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    }
}
