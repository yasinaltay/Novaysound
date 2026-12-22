package com.novay.sound.util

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
}
