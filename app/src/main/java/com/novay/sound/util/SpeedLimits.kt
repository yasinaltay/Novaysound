package com.novay.sound.util

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** Hız sınırı: km/h. [NONE] = sınırsız (Almanya otoyolu), null = bilinmiyor. */
object SpeedLimits {
    const val NONE = -1

    /** OpenStreetMap "maxspeed" değerini km/h'ye çevirir. */
    fun parse(raw: String?): Int? {
        val v = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        // "50;30" gibi birden çok değer: ilkini al
        val first = v.split(';').first().trim()
        Regex("""^(\d{1,3})\s*(mph)?$""").find(first)?.let { m ->
            val n = m.groupValues[1].toInt()
            return if (m.groupValues[2] == "mph") Math.round(n * 1.609f) else n
        }
        if (first == "none") return NONE
        Regex("""zone:?(\d{2})""").find(first)?.let { return it.groupValues[1].toInt() }
        Regex("""^[a-z]{2}:(\d{1,3})$""").find(first)?.let { return it.groupValues[1].toInt() }
        return when (first) {
            "de:motorway" -> NONE
            "de:urban", "tr:urban", "at:urban", "nl:urban" -> 50
            "de:rural", "at:rural" -> 100
            "tr:rural" -> 90
            "tr:motorway" -> 120
            "tr:trunk" -> 110
            "at:motorway", "nl:motorway" -> 130
            "de:living_street", "tr:living_street", "walk" -> 7
            "de:bicycle_road" -> 30
            else -> null
        }
    }

    /** Bir yolun etiketlerinden hız sınırı: maxspeed, yoksa bölge / tip etiketleri (ör. 30'luk bölge). */
    fun fromTags(tags: Map<String, String>): Int? =
        listOf("maxspeed", "zone:maxspeed", "maxspeed:type", "source:maxspeed")
            .firstNotNullOfOrNull { parse(tags[it]) }

    /** Overpass yanıtındaki yollardan hız sınırını seçer (en çok tekrar eden değer). */
    fun pick(json: String): Int? {
        val elements = JSONObject(json).optJSONArray("elements") ?: return null
        val values = (0 until elements.length()).mapNotNull { i ->
            val t = elements.optJSONObject(i)?.optJSONObject("tags") ?: return@mapNotNull null
            fromTags(t.keys().asSequence().associateWith { t.optString(it) })
        }
        return values.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }

    /** Konumun 20 m yakınındaki yolların hız sınırı (OpenStreetMap / Overpass). Ağ hatasında istisna atar. */
    fun fetch(lat: Double, lon: Double): Int? {
        // Sadece araç yolları; sınır etiketi yoksa da gelsin (bölge etiketinden çıkarılır)
        val q = ("[out:json][timeout:8];way(around:20,%.6f,%.6f)[highway~\"^(motorway|trunk|primary|secondary|tertiary|" +
            "unclassified|residential|living_street|service|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link)$\"];out tags;")
            .format(Locale.ROOT, lat, lon)
        // Ücretsiz sunucular yoğunlukta 502 / zaman aşımı veriyor: son çalışandan başlayıp sırayla dene
        var last: Exception? = null
        for (n in MIRRORS.indices) {
            val i = (preferred + n) % MIRRORS.size
            try {
                return query(MIRRORS[i], q).also { preferred = i }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: java.io.IOException("Overpass yok")
    }

    private val MIRRORS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter"
    )
    @Volatile private var preferred = 0

    private fun query(endpoint: String, q: String): Int? {
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 5_000
            conn.readTimeout = 7_000
            conn.doOutput = true
            conn.setRequestProperty("User-Agent", "NovaySound (Android Auto speedometer)")
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
            if (conn.responseCode != 200) throw java.io.IOException("Overpass ${conn.responseCode}")
            return pick(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }
}
