package com.novay.speed

import android.content.Context
import android.content.SharedPreferences

/** Seçilebilen ekran tasarımları. Sıra kayıtlı değil, [key] kayıtlı. [deep]: [DeepDesigns] çizer. */
enum class Design(val key: String, val title: String, val about: String, val group: Group, val map: Map = Map.NEVER, val deep: Boolean = false) {
    NEON("neon", "Neon", "Işıklı dalgalar, parlayan kadran", Group.GAUGE, deep = true),
    CHROME("krom", "Krom", "Metal çerçeve, karbon zemin, kırmızı ibre", Group.GAUGE, deep = true),
    COVER("kapak", "Kapak", "Renkler çalan şarkının kapağından", Group.COLOR, deep = true),
    SUNSET("gunbatimi", "Gün batımı", "80'ler tarzı güneş ve akan neon zemin", Group.COLOR, deep = true),
    CITY("sehir", "Gece şehri", "3 boyutlu binalar arasında akan yol", Group.COLOR, deep = true),
    ELECTRIC("elektrikli", "Elektrikli", "Ortada araba, yanlarda ışıklı çubuklar", Group.COLOR, deep = true),
    WAVES("dalga", "Dalgalar", "Yuvarlak gösterge ve hareketli çizgiler", Group.GAUGE, Map.OPTIONAL),
    ROAD("yol", "Gece yolu", "Ufka giden yol, üstte büyük hız", Group.MAP, Map.OPTIONAL),
    DIALS("kadran", "Çift kadran", "Solda müzik, sağda hız", Group.GAUGE, Map.OPTIONAL),
    BIG("sade", "Sade büyük rakam", "Tek bakışta okunan dev rakam", Group.GAUGE, Map.OPTIONAL),
    DAY("gunduz", "Gündüz", "Açık renk, haritayla en güzeli", Group.MAP, Map.OPTIONAL),
    FULL("tamharita", "Tam harita", "Bütün ekran harita, köşede hız", Group.MAP, Map.ALWAYS),
    RETRO("retro", "Retro dijital", "Işıklı eski usul rakamlar", Group.COLOR),
    ANTIQUE("antika", "Antika", "Krem kadran, pirinç çerçeve", Group.GAUGE),
    POSTER("afis", "Afiş", "Turuncu zemin, kocaman siyah rakam", Group.COLOR),
    SIGN("levha", "Yol levhası", "Otoban tabelası gibi mavi", Group.MAP),
    COMPASS("pusula", "Pusula", "Harita ve dönen pusula halkası", Group.MAP, Map.ALWAYS),
    PANORAMA("panorama", "Panorama", "Ortada boydan boya harita şeridi", Group.MAP, Map.ALWAYS);

    /** Listede başlıklar. Auto sürüşte 6 satır gösterdiği için her grupta en fazla 6 tasarım olmalı. */
    enum class Group(val title: String) { GAUGE("Göstergeler"), MAP("Harita ve yol"), COLOR("Renkli") }

    enum class Map { OPTIONAL, ALWAYS, NEVER }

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
    val listening: Boolean = false,
    /** Sınır kaç km/h aşılınca uyarılsın. */
    val tolerance: Int = 3,
    /** Gidiş yönü, derece (kuzey 0, doğu 90). Bilinmiyorsa null. */
    val heading: Float? = null,
    /** Çalan şarkının kapağı; yoksa tasarım kendi resmini çizer. */
    val cover: android.graphics.Bitmap? = null
) {
    /** Sınır, uyarı payından fazla aşıldı mı? */
    val over get() = hasFix && limit != null && limit > 0 && speed > limit + tolerance
}

/** Telefondaki ve arabadaki ayar ekranlarının ortak kaydı. */
class Settings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("speedo", Context.MODE_PRIVATE)

    companion object { val TOLERANCES = listOf(0, 3, 5, 10, 15) }

    var design: Design
        get() = Design.of(prefs.getString("design", null))
        set(v) = prefs.edit().putString("design", v.key).apply()
    var warn: Boolean
        get() = prefs.getBoolean("warn", true)
        set(v) = prefs.edit().putBoolean("warn", v).apply()
    /** Uyarı payı (km/h): [TOLERANCES] içinden. */
    var tolerance: Int
        get() = prefs.getInt("tolerance", 3)
        set(v) = prefs.edit().putInt("tolerance", v).apply()
    fun nextTolerance() { tolerance = TOLERANCES[(TOLERANCES.indexOf(tolerance) + 1) % TOLERANCES.size] }
    /** Güneş varken Gündüz tasarımı, hava kararınca seçili tasarım. */
    var autoDay: Boolean
        get() = prefs.getBoolean("autoDay", false)
        set(v) = prefs.edit().putBoolean("autoDay", v).apply()
    /** Biten yolculuklar, yenisi başta. Konum saklanmaz. */
    var trips: List<Trip>
        get() = prefs.getString("trips", null).orEmpty().lineSequence().mapNotNull { Trip.parse(it) }.toList()
        set(v) = prefs.edit().putString("trips", v.take(30).joinToString("\n") { it.save() }).apply()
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

    /** Harita bu tasarımda gösterilecek mi? */
    fun mapFor(d: Design) = when (d.map) { Design.Map.ALWAYS -> true; Design.Map.NEVER -> false; Design.Map.OPTIONAL -> map }

    fun register(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(l)
    fun unregister(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)
}
