package com.novay.speed

import android.content.Context
import android.content.SharedPreferences

/** Seçilebilen ekran tasarımları. Sıra kayıtlı değil, [key] kayıtlı. */
enum class Design(val key: String, val title: String, val about: String) {
    WAVES("dalga", "Dalgalar", "Yuvarlak gösterge ve hareketli çizgiler"),
    ROAD("yol", "Gece yolu", "Ufka giden yol, üstte büyük hız"),
    DIALS("kadran", "Çift kadran", "Solda müzik, sağda hız"),
    BIG("sade", "Sade büyük rakam", "Tek bakışta okunan dev rakam"),
    DAY("gunduz", "Gündüz", "Açık renk, haritayla en güzeli");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: WAVES
    }
}

/** Ekranda gösterilen her şey. */
data class DashModel(
    val speed: Int = 0,
    val hasFix: Boolean = false,
    /** null = bilinmiyor, [SpeedLimits.NONE] = sınırsız. */
    val limit: Int? = null,
    val title: String = "Çalan bir şey yok",
    val subtitle: String = "",
    val playing: Boolean = false,
    val positionMs: Long = 0,
    /** 0 = süre yok (radyo). */
    val durationMs: Long = 0,
    val tripMeters: Double = 0.0,
    val tripMinutes: Int = 0,
    val clock: String = "",
    val needsPermission: Boolean = false,
    /** Sesli komut: "Seni dinliyorum…" ya da son sonuç; boşsa gösterilmez. */
    val voice: String = "",
    val listening: Boolean = false
) {
    /** Sınır 3 km/h'den fazla aşıldı mı (GPS payı). */
    val over get() = hasFix && limit != null && limit > 0 && speed > limit + 3
}

/** Telefondaki ve arabadaki ayar ekranlarının ortak kaydı. */
class Settings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("speedo", Context.MODE_PRIVATE)

    var design: Design
        get() = Design.of(prefs.getString("design", null))
        set(v) = prefs.edit().putString("design", v.key).apply()
    var warn: Boolean
        get() = prefs.getBoolean("warn", true)
        set(v) = prefs.edit().putBoolean("warn", v).apply()
    var animate: Boolean
        get() = prefs.getBoolean("animate", true)
        set(v) = prefs.edit().putBoolean("animate", v).apply()
    /** Temaların arkasında harita. */
    var map: Boolean
        get() = prefs.getBoolean("map", false)
        set(v) = prefs.edit().putBoolean("map", v).apply()
    var trip: String?
        get() = prefs.getString("trip", null)
        set(v) = prefs.edit().putString("trip", v).apply()

    fun register(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(l)
    fun unregister(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)
}
