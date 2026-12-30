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

/** Biten bir yolculuk. */
data class Trip(val start: Long, val end: Long, val meters: Double, val max: Int) {
    val minutes get() = ((end - start) / 60_000).toInt()
    /** Molalar dahil ortalama hız. */
    val average get() = if (end - start < 60_000) 0 else (meters / ((end - start) / 1000.0) * 3.6).toInt()
    fun save() = String.format(Locale.ROOT, "%d;%d;%.0f;%d", start, end, meters, max)
    companion object {
        fun parse(s: String): Trip? = s.split(';').takeIf { it.size == 4 }?.let { p ->
            runCatching { Trip(p[0].toLong(), p[1].toLong(), p[2].toDouble(), p[3].toInt()) }.getOrNull()
        }
    }
}

/** Güneş ufkun üstünde mi? Yaklaşık hesap, birkaç dakika sapabilir. */
object Sun {
    fun isUp(lat: Double, lon: Double, utcMs: Long): Boolean {
        val days = utcMs / 86_400_000.0 - 10957.5          // 1 Ocak 2000 öğleden beri
        val g = Math.toRadians(357.529 + 0.98560028 * days)
        val l = Math.toRadians(280.459 + 0.98564736 * days + 1.915 * sin(g) + 0.020 * sin(2 * g))
        val tilt = Math.toRadians(23.439)
        val declination = asin(sin(tilt) * sin(l))
        val rightAscension = kotlin.math.atan2(cos(tilt) * sin(l), cos(l))
        val hour = Math.toRadians(280.46061837 + 360.98564736629 * days + lon) - rightAscension
        val f = Math.toRadians(lat)
        return sin(f) * sin(declination) + cos(f) * cos(declination) * cos(hour) > sin(Math.toRadians(-0.83))
    }
}

/** Yolculuk: mesafe ve süre. 30 dakika ara verilince yeni yolculuk başlar. */
class TripMeter(saved: String? = null, private val onEnd: (Trip) -> Unit = {}) {
    companion object {
        const val BREAK_MS = 30 * 60_000L
        /** Bundan kısa yolculuklar (park yeri değiştirme) geçmişe yazılmaz. */
        const val MIN_METERS = 500.0

        /** Kayıttaki yolculuk (sürüyor ya da yeni bitmiş). */
        fun peek(saved: String?): Trip? = TripMeter(saved).run { if (meters >= MIN_METERS) Trip(startAt, lastAt, meters, max) else null }

        fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val a = sin(Math.toRadians(lat2 - lat1) / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(Math.toRadians(lon2 - lon1) / 2).pow(2)
            return 2 * 6_371_000.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        }
    }

    var meters = 0.0
        private set
    var max = 0
        private set
    private var startAt = 0L
    private var lastAt = 0L
    private var lat = Double.NaN
    private var lon = Double.NaN
    private var pointAt = 0L

    init {
        val p = saved?.split(';')
        if (p != null && p.size in 3..4) runCatching {
            val m = p[0].toDouble(); val s = p[1].toLong(); val l = p[2].toLong()
            meters = m; startAt = s; lastAt = l; max = p.getOrNull(3)?.toIntOrNull() ?: 0
        }
    }

    fun save() = String.format(Locale.ROOT, "%.0f;%d;%d;%d", meters, startAt, lastAt, max)

    fun onFix(newLat: Double, newLon: Double, kmh: Float, now: Long) {
        // now < lastAt: telefonun saati geri alınmış
        if (startAt == 0L || now - lastAt > BREAK_MS || now < lastAt) {
            if (startAt != 0L && meters >= MIN_METERS) onEnd(Trip(startAt, lastAt, meters, max))
            meters = 0.0; max = 0; startAt = now; lat = Double.NaN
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
        if (kmh > max) max = Math.round(kmh)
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
