package com.novay.sound.data.smart

import com.novay.sound.data.model.Song
import com.novay.sound.util.TextFold

/**
 * Uyku sesleri: YouTube'daki uzun (saatlerce) kayıtlardan çalınır, tekrar modunda.
 * [words]: seçilen kaydın adında bunlardan biri geçmeli (YouTube başlıkları Türkçeye de çevirebiliyor).
 */
enum class SleepSound(val label: String, val emoji: String, val query: String, val nature: Boolean, vararg val words: String) {
    RAIN("Yağmur", "🌧️", "rain sounds for sleeping 10 hours", true, "rain", "yağmur"),
    OCEAN("Dalgalar", "🌊", "ocean waves sounds for sleep 10 hours", true, "ocean", "wave", "sea", "dalga", "okyanus", "deniz"),
    STORM("Fırtına", "⛈️", "thunderstorm sounds for sleeping 10 hours", true, "thunder", "storm", "fırtına", "gök gürültü"),
    STREAM("Dere", "🏞️", "river stream water sounds for sleeping 10 hours", true, "river", "stream", "creek", "brook", "dere", "nehir", "ırmak"),
    WIND("Rüzgâr", "🍃", "wind sounds for sleeping 10 hours", true, "wind", "rüzgar"),
    FOREST("Orman", "🌲", "forest night sounds 10 hours", true, "forest", "orman"),
    CRICKETS("Cırcır böcekleri", "🦗", "crickets night sounds for sleeping 10 hours", true, "cricket", "cırcır"),
    FIRE("Şömine", "🔥", "fireplace crackling sounds 10 hours", true, "fire", "şömine", "ateş"),

    WHITE("Beyaz gürültü", "⚪", "white noise 10 hours", false, "white noise", "beyaz gürültü"),
    PINK("Pembe gürültü", "🌸", "pink noise 10 hours", false, "pink noise", "pembe gürültü"),
    BROWN("Kahverengi gürültü", "🟤", "brown noise 10 hours", false, "brown noise", "kahverengi gürültü"),
    ROAD("Araba yolculuğu", "🚗", "car interior driving noise highway for sleeping 10 hours", false, "car", "driving", "highway", "road", "araba", "araç", "otoyol", "sürüş", "yol"),
    CAR_RAIN("Arabada yağmur", "🌂", "rain on car sounds for sleeping 10 hours", false, "car", "araba", "araç"),
    TRAIN("Tren", "🚆", "train sounds for sleeping 10 hours", false, "train", "railroad", "tren"),
    PLANE("Uçak kabini", "✈️", "airplane cabin white noise 10 hours", false, "airplane", "plane", "aircraft", "flight", "jet", "uçak"),
    FAN("Vantilatör", "🌀", "fan noise for sleeping 10 hours", false, "fan", "vantilatör"),
    DRYER("Saç kurutma", "💨", "hair dryer sound for sleeping 10 hours", false, "dryer", "drier", "kurutma"),
    VACUUM("Elektrik süpürgesi", "🧹", "vacuum cleaner sound for sleeping 10 hours", false, "vacuum", "hoover", "süpürge");

    /** Adı sese uyan ilk uzun kayıt; yoksa uyanların en uzunu, o da yoksa en uzun sonuç. */
    fun pick(results: List<Song>): Song? {
        val keys = words.map { Regex("(?<![\\p{L}])" + Regex.escape(TextFold.fold(it))) }
        val fits = results.filter { s -> TextFold.fold(s.title).let { t -> keys.any { it.containsMatchIn(t) } } }
        return fits.firstOrNull { it.durationSec >= 3 * 3600 } ?: (fits.ifEmpty { results }).maxByOrNull { it.durationSec }
    }
}
