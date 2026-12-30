package com.novay.speed

import android.content.Context
import android.content.SharedPreferences

/** Seçilebilen ekran tasarımları, [DeepDesigns] ve [LuxDesigns] çizer. Sıra kayıtlı değil, [key] kayıtlı. */
enum class Design(val key: String, val title: String, val about: String, val group: Group, val map: Map = Map.NEVER) {
    NEON("neon", "Neon", "Işıklı dalgalar, parlayan kadran", Group.GAUGE, Map.OPTIONAL),
    CHROME("krom", "Krom", "Metal çerçeve, karbon zemin, kırmızı ibre", Group.GAUGE),
    DIALS("kadran", "Çift kadran", "Solda şarkı kapağı, sağda ibreli hız", Group.GAUGE),
    ANTIQUE("antika", "Antika", "Ahşap zemin, pirinç çerçeve, krem kadran", Group.GAUGE),
    BIG("sade", "Sade büyük rakam", "Tek bakışta okunan dev rakam", Group.GAUGE, Map.OPTIONAL),
    COCKPIT("kokpit", "Dijital kokpit", "Ortada harita, yanlarda hız ve müzik", Group.MAP, Map.ALWAYS),
    FULL("tamharita", "Tam harita", "Bütün ekran harita, köşede hız", Group.MAP, Map.ALWAYS),
    DAY("gunduz", "Gündüz", "Açık renk harita, beyaz paneller", Group.MAP, Map.ALWAYS),
    ROAD("yol", "Gece yolu", "Ay ışığında otoban, akan şeritler", Group.MAP),
    CITY("sehir", "Gece şehri", "3 boyutlu binalar arasında akan yol", Group.MAP),
    COVER("kapak", "Kapak", "Renkler çalan şarkının kapağından", Group.COLOR),
    SUNSET("gunbatimi", "Gün batımı", "80'ler tarzı güneş ve akan neon zemin", Group.COLOR),
    ELECTRIC("elektrikli", "Elektrikli", "Ortada araba, yanlarda ışıklı çubuklar", Group.COLOR),
    RETRO("retro", "Retro dijital", "Cam arkasında ışıklı eski usul rakamlar", Group.COLOR),
    LUX("luks", "Lüks kronometre", "Krom çerçeve, bakır ışıklı kadran", Group.LUXURY),
    HERITAGE("miras", "Miras GT", "Kök ceviz, altın plaka, analog saat", Group.LUXURY),
    KINETIC("kinetik", "Kinetik", "Metal rakam, hızla uzayan ışık çizgisi", Group.LUXURY),
    GLASS("buzlucam", "Buzlu cam", "Açık renk harita üstünde cam kadran", Group.LUXURY, Map.ALWAYS),
    SPATIAL("nav3b", "3B navigasyon", "3 boyutlu şehir, pusula ve cam panel", Group.NEXT, Map.ALWAYS),
    PERFORMANCE("performans", "Elektrik performans", "Akan şeritler, ışıklı dilim kadran", Group.NEXT),
    NIGHT("gecegorusu", "Gece görüşü", "Hilal, tepeler ve bariyerli otoban", Group.NEXT),
    CYBER("siber", "Siber ekran", "Hız grafiği, pusula, dijital rakam", Group.NEXT);

    /** Açık renkli harita isteyen tasarımlar. */
    val light get() = this == DAY || this == GLASS
    /** Haritada sokak adının sığacağı yer var mı? */
    val names get() = this != NEON && this != BIG

    /** Haritada arabanın yeri: görünen alanın genişliğine ve yüksekliğine oranla. */
    val focus: Pair<Float, Float> get() = when (this) {
        NEON -> 0.24f to 0.22f
        BIG -> 0.70f to 0.30f
        COCKPIT -> 0.50f to 0.58f
        SPATIAL -> 0.52f to 0.60f
        else -> 0.57f to 0.50f
    }

    /** Listede başlıklar. Auto sürüşte 6 satır gösterdiği için her grupta en fazla 6 tasarım olmalı. */
    enum class Group(val title: String) { GAUGE("Göstergeler"), MAP("Harita ve yol"), COLOR("Renkli"), LUXURY("Lüks"), NEXT("Yeni nesil") }

    enum class Map { OPTIONAL, ALWAYS, NEVER }

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: NEON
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
    val cover: android.graphics.Bitmap? = null,
    /** Son 2 dakikanın hızı, saniyede bir. */
    val history: List<Float> = emptyList()
) {
    /** Sınır, uyarı payından fazla aşıldı mı? */
    val over get() = hasFix && limit != null && limit > 0 && speed > limit + tolerance
}

/** Telefondaki ve arabadaki ayar ekranlarının ortak kaydı. */
class Settings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("speedo", Context.MODE_PRIVATE)

    companion object {
        const val AUTO_DAY_OFF = "Gündüz açık renge geçme kapatıldı"
        val TOLERANCES = listOf(0, 3, 5, 10, 15)
    }

    var design: Design
        get() = Design.of(prefs.getString("design", null))
        set(v) = prefs.edit().putString("design", v.key).apply()
    /**
     * Elle seçilen tasarım. "Gündüz açık renge geç" açıksa kapatılır, yoksa seçim güneş batana kadar görünmezdi.
     * true: o ayar bu yüzden kapandı.
     */
    fun choose(d: Design): Boolean {
        val was = autoDay && d != Design.DAY
        if (was) autoDay = false
        design = d
        return was
    }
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
    /** Kayıtlı adresler, telefondan çıkmaz. */
    var places: List<Place>
        get() = prefs.getString("places", null).orEmpty().lineSequence().mapNotNull { Place.parse(it) }.toList()
        set(v) = prefs.edit().putString("places", v.take(Place.MAX).joinToString("\n") { it.save() }).apply()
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

    /** "Arkada harita" açılınca seçili tasarımda harita çıkmayacaksa söylenecek söz. */
    fun mapHint(): String? = if (map && design.map == Design.Map.NEVER) "${design.title} haritasız bir tasarım. Harita için 3B navigasyon'u seç" else null

    /** Harita bu tasarımda gösterilecek mi? */
    fun mapFor(d: Design) = when (d.map) { Design.Map.ALWAYS -> true; Design.Map.NEVER -> false; Design.Map.OPTIONAL -> map }

    fun register(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(l)
    fun unregister(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)
}
