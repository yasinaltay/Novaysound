package com.novay.speed

import android.content.Context
import android.content.SharedPreferences

/** Seçilebilen ekran tasarımları, [DeepDesigns] ve [LuxDesigns] çizer. Sıra kayıtlı değil, [key] kayıtlı. */
enum class Design(val key: String, val title: String, val about: String, val group: Group, val map: Map = Map.NEVER) {
    NEON("neon", "Neon", "Işıklı halkalar, parlayan kadran", Group.MAP_DIAL, Map.OPTIONAL),
    COCKPIT("kokpit", "Dijital kokpit", "Ortada harita, yanlarda hız ve müzik", Group.MAP_DIAL, Map.ALWAYS),
    CHROME_MAP("kromharita", "Krom harita", "Metal çerçeveli kadran, yanında harita", Group.MAP_DIAL, Map.ALWAYS),
    LUX_MAP("luksharita", "Lüks harita", "Bakır çerçeveli kadran, yanında harita", Group.MAP_DIAL, Map.ALWAYS),
    CYBER_MAP("siberharita", "Siber harita", "Turkuaz ışıklı kadran, yanında harita", Group.MAP_DIAL, Map.ALWAYS),
    BIG("sade", "Sade büyük rakam", "Tek bakışta okunan dev rakam", Group.MAP_DIAL, Map.OPTIONAL),
    NAV("navigasyon", "Navigasyon", "Navigasyon ekranı, gündüz açık gece koyu", Group.MAP_FULL, Map.ALWAYS),
    FULL("tamharita", "Tam harita", "Bütün ekran harita, köşede hız", Group.MAP_FULL, Map.ALWAYS),
    DAY("gunduz", "Gündüz", "Açık renk harita, beyaz paneller", Group.MAP_FULL, Map.ALWAYS),
    GLASS("buzlucam", "Buzlu cam", "Açık renk harita üstünde cam kadran", Group.MAP_FULL, Map.ALWAYS),
    SPATIAL("nav3b", "3B navigasyon", "3 boyutlu şehir, pusula ve cam panel", Group.MAP_FULL, Map.ALWAYS),
    SPLIT("ikibolme", "İki bölme", "Solda hız ve müzik, sağda büyük harita", Group.MAP_FULL, Map.ALWAYS),
    CHROME("krom", "Krom", "Metal çerçeve, karbon zemin, kırmızı ibre", Group.GAUGE),
    DIALS("kadran", "Çift kadran", "Solda şarkı kapağı, sağda ibreli hız", Group.GAUGE),
    ANTIQUE("antika", "Antika", "Ahşap zemin, pirinç çerçeve, krem kadran", Group.GAUGE),
    LUX("luks", "Lüks kronometre", "Krom çerçeve, bakır ışıklı kadran", Group.GAUGE),
    HERITAGE("miras", "Miras GT", "Kök ceviz, altın plaka, analog saat", Group.GAUGE),
    ROAD("yol", "Gece yolu", "Ay ışığında otoban, akan şeritler", Group.SCENE),
    CITY("sehir", "Gece şehri", "3 boyutlu binalar arasında akan yol", Group.SCENE),
    NIGHT("gecegorusu", "Gece görüşü", "Hilal, tepeler ve bariyerli otoban", Group.SCENE),
    SUNSET("gunbatimi", "Gün batımı", "80'ler tarzı güneş ve akan neon zemin", Group.SCENE),
    ELECTRIC("elektrikli", "Elektrikli", "Ortada araba, yanlarda ışıklı çubuklar", Group.SCENE),
    COVER("kapak", "Kapak", "Renkler çalan şarkının kapağından", Group.DIGITAL),
    RETRO("retro", "Retro dijital", "Cam arkasında ışıklı eski usul rakamlar", Group.DIGITAL),
    KINETIC("kinetik", "Kinetik", "Metal rakam, hızla uzayan ışık çizgisi", Group.DIGITAL),
    PERFORMANCE("performans", "Elektrik performans", "Akan şeritler, ışıklı dilim kadran", Group.DIGITAL),
    CYBER("siber", "Siber ekran", "Hız grafiği, pusula, dijital rakam", Group.DIGITAL);

    /** Açık renkli harita isteyen tasarımlar. */
    val light get() = this == DAY || this == GLASS
    /** Haritada sokak adının sığacağı yer var mı? */
    val names get() = group != Group.MAP_DIAL || this == COCKPIT

    /** Haritada arabanın yeri: görünen alanın genişliğine ve yüksekliğine oranla. */
    val focus: Pair<Float, Float> get() = when (this) {
        NEON -> 0.24f to 0.22f
        BIG -> 0.70f to 0.30f
        COCKPIT -> 0.50f to 0.58f
        SPATIAL -> 0.52f to 0.60f
        CHROME_MAP, LUX_MAP, CYBER_MAP -> 0.27f to 0.32f
        NAV -> 0.62f to 0.58f
        SPLIT -> 0.68f to 0.58f
        else -> 0.57f to 0.50f
    }

    /** Haritadaki arama düğmesinin yeri: genişlik oranı; -1 ise yalnız yuvarlak düğme sığar, hava altında durur; -2 ise yanında. */
    val search: Float get() = when (this) { COCKPIT -> -2f; NEON, CHROME_MAP, LUX_MAP, CYBER_MAP -> -1f; NAV, BIG -> 0.17f; SPLIT -> 0.82f; SPATIAL -> 0.39f; else -> 0.5f }

    /** Listede başlıklar. Auto sürüşte 6 satır gösterdiği için her grupta en fazla 6 tasarım olmalı. */
    enum class Group(val title: String, val map: Boolean) {
        MAP_DIAL("Kadranlı harita", true), MAP_FULL("Tam ekran harita", true),
        GAUGE("İbreli göstergeler", false), SCENE("Yol ve manzara", false), DIGITAL("Dijital ve renkli", false)
    }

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
    val history: List<Float> = emptyList(),
    /** Güneş var: [Design.NAV] açık renge geçer. */
    val day: Boolean = false,
    /** Yol tarifi açıksa üstteki şerit. */
    val nav: NavState? = null,
    /** Az ileride başlayacak sınır: levhanın köşesinde küçük levha. */
    val nextLimit: Int? = null,
    /** Arkadaki harita açık renkte çiziliyor. */
    val bright: Boolean = false,
    val weather: Weather? = null
) {
    /** Sınır, uyarı payından fazla aşıldı mı? */
    val over get() = hasFix && limit != null && limit > 0 && speed > limit + tolerance
}

/** Haritanın duruşu. */
enum class MapLook(val title: String) { TILTED("3 boyutlu"), TOP("Tepeden"), NORTH("Kuzey yukarıda") }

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
    /** Son gidilen yerler, yenisi başta. Telefondan çıkmaz, arama sayfasından silinir. */
    var recents: List<Hit>
        get() = prefs.getString("recents", null).orEmpty().lineSequence().mapNotNull { Hit.load(it) }.toList()
        set(v) = prefs.edit().putString("recents", v.take(8).joinToString("\n") { it.save() }).apply()
    var animate: Boolean
        get() = prefs.getBoolean("animate", true)
        set(v) = prefs.edit().putBoolean("animate", v).apply()
    /** Temaların arkasında harita. */
    var map: Boolean
        get() = prefs.getBoolean("map", true)
        set(v) = prefs.edit().putBoolean("map", v).apply()
    var look: MapLook
        get() = MapLook.entries.firstOrNull { it.name == prefs.getString("look", null) } ?: MapLook.TILTED
        set(v) = prefs.edit().putString("look", v.name).apply()
    /** Canlı trafik için kullanıcının kendi TomTom anahtarı. Yalnız telefonda durur. */
    var trafficKey: String
        get() = prefs.getString("trafficKey", null).orEmpty()
        set(v) = prefs.edit().putString("trafficKey", v).apply()
    var traffic: Boolean
        get() = prefs.getBoolean("traffic", true)
        set(v) = prefs.edit().putBoolean("traffic", v).apply()
    /** Güneş varken haritayı açık renge çevir. */
    var dayMap: Boolean
        get() = prefs.getBoolean("dayMap", true)
        set(v) = prefs.edit().putBoolean("dayMap", v).apply()
    var breaks: Boolean
        get() = prefs.getBoolean("breaks", true)
        set(v) = prefs.edit().putBoolean("breaks", v).apply()
    var parked: Parked?
        get() = Parked.load(prefs.getString("parked", null))
        set(v) = prefs.edit().putString("parked", v?.save()).apply()
    /** Yol tarifi sesi kapalı mı? */
    var mute: Boolean
        get() = prefs.getBoolean("mute", false)
        set(v) = prefs.edit().putBoolean("mute", v).apply()
    var trip: String?
        get() = prefs.getString("trip", null)
        set(v) = prefs.edit().putString("trip", v).apply()

    /** "Arkada harita" açılınca seçili tasarımda harita çıkmayacaksa söylenecek söz. */
    fun mapHint(): String? = if (map && design.map == Design.Map.NEVER) "${design.title} haritasız bir tasarım. Haritalı bölümünden birini seç" else null

    /** Harita bu tasarımda gösterilecek mi? Yol tarifi sürerken rota görünsün diye ayara bakılmaz. */
    fun mapFor(d: Design, guided: Boolean = false) = when (d.map) { Design.Map.ALWAYS -> true; Design.Map.NEVER -> false; Design.Map.OPTIONAL -> map || guided }

    fun register(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(l)
    fun unregister(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)
}
