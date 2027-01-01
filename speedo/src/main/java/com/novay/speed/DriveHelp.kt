package com.novay.speed

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

/** Mola hatırlatma: [LIMIT] dakika sürünce, sonra her [AGAIN] dakikada bir. 15 dakika durmak mola sayılır. */
class BreakTimer {
    companion object {
        const val LIMIT = 120
        const val AGAIN = 30
        private const val REST_MS = 15 * 60_000L
        /** Auto kopup yeniden bağlanınca süre sıfırlanmasın diye uygulama boyunca tektir. */
        val shared = BreakTimer()
    }
    private var driven = 0L
    private var lastAt = 0L
    private var movedAt = 0L
    private var due = LIMIT

    /** Saniyede bir, [now] milisaniye. Hatırlatma zamanıysa sürülen dakika, değilse null. */
    fun tick(speed: Int, now: Long): Int? {
        val gap = now - lastAt
        if (speed >= 5) {
            if (movedAt > 0 && now - movedAt >= REST_MS) { driven = 0; due = LIMIT }
            movedAt = now
        }
        // Kısa duruşlar (ışık, trafik) sürüşten sayılır
        if (lastAt > 0 && gap in 1..10_000 && movedAt > 0 && now - movedAt < 3 * 60_000L) driven += gap
        lastAt = now
        val min = (driven / 60_000L).toInt()
        if (min < due) return null
        due = min + AGAIN
        return min
    }
}

/** O anki hava. [rainSoon]: şimdi yağmıyor ama bir iki saat içinde yağacak. */
data class Weather(val temp: Int, val sky: Sky, val rainSoon: Boolean = false) {
    enum class Sky { CLEAR, CLOUD, FOG, RAIN, SNOW, STORM }
    /** Yol 3 derecenin altında buz tutabilir. */
    val icy get() = temp <= 3

    companion object {
        fun sky(code: Int) = when (code) { 0, 1 -> Sky.CLEAR; 45, 48 -> Sky.FOG; in 51..67, in 80..82 -> Sky.RAIN; in 71..77, 85, 86 -> Sky.SNOW; in 95..99 -> Sky.STORM; else -> Sky.CLOUD }

        /** Konum 10 km'ye yuvarlanır: hava için yeter. */
        fun url(lat: Double, lon: Double) = String.format(Locale.ROOT,
            "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f&current=temperature_2m,precipitation,weather_code&hourly=precipitation&forecast_hours=3", lat, lon)

        fun parse(json: String): Weather {
            val o = JSONObject(json); val c = o.getJSONObject("current")
            val h = o.optJSONObject("hourly")?.optJSONArray("precipitation")
            val soon = if (h == null) 0.0 else (1 until h.length()).maxOfOrNull { h.optDouble(it, 0.0) } ?: 0.0
            return Weather(c.getDouble("temperature_2m").roundToInt(), sky(c.getInt("weather_code")), c.optDouble("precipitation", 0.0) < 0.1 && soon >= 0.4)
        }
    }
}

/** Havayı yarım saatte bir sorar. */
class WeatherLink(private val scope: CoroutineScope, private val onNew: (Weather) -> Unit) {
    var now: Weather? = null
        private set
    private var job: Job? = null
    private var nextAt = 0L
    private var gotAt = 0L

    fun tick(lat: Double, lon: Double, time: Long) {
        if (gotAt > 0 && time - gotAt > 2 * 3_600_000L) now = null
        if (job?.isActive == true || time < nextAt) return
        nextAt = time + 5 * 60_000L
        job = scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Weather.parse(RouteService.get(Weather.url(lat, lon))) } }
            r.onSuccess { now = it; gotAt = time; nextAt = time + 30 * 60_000L; onNew(it) }.onFailure { Log.w("NovayHiz", "Hava alınamadı", it) }
        }
    }
}

/** Arabanın bırakıldığı yer. */
data class Parked(val lat: Double, val lon: Double, val time: Long, val street: String) {
    fun save() = "$lat\t$lon\t$time\t${street.replace('\t', ' ')}"
    companion object {
        fun load(s: String?): Parked? {
            val p = s?.split('\t')?.takeIf { it.size == 4 } ?: return null
            return Parked(p[0].toDoubleOrNull() ?: return null, p[1].toDoubleOrNull() ?: return null, p[2].toLongOrNull() ?: return null, p[3])
        }
    }
}

/** Yakında aranacak yer türleri. [maps]: Google Haritalar'da aranacak söz. */
enum class Nearby(val title: String, val tags: List<String>, val maps: String) {
    FUEL("Benzinlik", listOf("amenity:fuel"), "Tankstelle"),
    PARKING("Otopark", listOf("amenity:parking"), "Parkplatz"),
    SHOP("Market", listOf("shop:supermarket"), "Supermarkt"),
    FOOD("Yemek", listOf("amenity:restaurant", "amenity:fast_food"), "Restaurant"),
    PHARMACY("Eczane", listOf("amenity:pharmacy"), "Apotheke"),
    CHARGE("Şarj istasyonu", listOf("amenity:charging_station"), "Ladestation")
}

/** Söylenen cümleden adresi ayıklar: "Göttingen Bahnhof'a git", "navigiere nach Seesen". */
object Spoken {
    private val front = Regex("^(bitte\\s+)?(navigiere?|navigation|route|fahre?|bring)?\\s*(mich\\s+)?(bitte\\s+)?(nach|zum|zur|zu)\\s+", RegexOption.IGNORE_CASE)
    private val back = Regex("(['’]?\\s?[yn]?[ae])?\\s+(git|gidelim|götür|yol tarifi)$", RegexOption.IGNORE_CASE)
    fun address(s: String) = s.trim().trimEnd('.').replace(front, "").replace(back, "").trim()
}
