package com.novay.sound.data.radio

import android.content.Context
import com.novay.sound.BuildConfig
import com.novay.sound.data.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class RbStation(
    val stationuuid: String,
    val name: String = "",
    val url_resolved: String = "",
    val url: String = "",
    val favicon: String = "",
    val tags: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val lastcheckok: Int = 1,
    val clickcount: Int = 0,
    val votes: Int = 0
)

enum class RadioCountry(val code: String, val label: String, val flag: String, val popular: List<String>) {
    // Herkesin bildiği büyük istasyonlar (sıra = öncelik). İsimler sadeleştirilmiş halde aranır.
    // Dinlenme oranına göre en ünlüden aşağıya
    TR("TR", "Türkiye", "🇹🇷", listOf(
        "kralfm", "powerturk", "superfm", "kralpop", "joyturk", "number1", "metrofm", "fenomen",
        "powerfm", "bestfm", "alemfm", "radyod", "slowturk", "virginradio", "joyfm", "showradyo",
        "trtfm", "trtturku", "radyoseymen", "kralturku", "palstation", "radyo45lik", "radyoviva",
        "ntvradyo", "radyotrafik", "trtnagme"
    )),
    DE("DE", "Almanya", "🇩🇪", listOf(
        "1live", "swr3", "bayern3", "antennebayern", "wdr2", "ndr2", "hr3", "hitradioffh", "radioffn",
        "bigfm", "radiohamburg", "energy", "deutschlandfunk", "rockantenne", "radiobob", "metropolfm",
        "sunshinelive", "jamfm", "njoy", "fritz", "swr1", "bayern1", "wdr4", "ndr1"
    ))
}

/** "Süper FM" -> "superfm": Türkçe harfler sadeleşir, boşluk/işaret silinir. */
fun radioKey(name: String): String = name.lowercase(java.util.Locale.forLanguageTag("tr"))
    .map { when (it) { 'ç' -> 'c'; 'ğ' -> 'g'; 'ı' -> 'i'; 'ö' -> 'o'; 'ş' -> 's'; 'ü' -> 'u'; else -> it } }
    .filter { it.isLetterOrDigit() }.joinToString("")

/** Popüler listedeki sırası (yoksa -1). */
fun RadioCountry.popularRank(name: String): Int {
    val key = radioKey(name)
    return popular.indexOfFirst { key.contains(it) }
}

/**
 * Ana istasyon mu? "Kral FM", "KralFM 92.0", "Radyo Kral FM" -> evet;
 * "Kral FM Akustik", "PowerTürk Dans" gibi alt kanallar -> hayır (genel puanla sıralanır).
 */
fun isMainStation(name: String, popularKey: String): Boolean {
    val key = radioKey(name).removePrefix("radyo").removePrefix("radio")
    val p = popularKey.removePrefix("radyo").removePrefix("radio")
    if (!key.startsWith(p)) return false
    val rest = key.removePrefix(p)
    // Kalan kısım sadece frekans / "fm" / "türkiye" gibi bir ekse ana istasyondur
    return rest.isEmpty() || Regex("^(fm|radyo|radio|turkiye|tr|de|live|canli)?\\d{0,4}(fm)?$").matches(rest)
}

/**
 * En ünlüden aşağıya sıralama: önce her ünlü istasyonun ana yayını (listedeki sırayla, her birinden bir tane),
 * sonra geri kalanlar (alt kanallar dahil) dinlenme puanına göre.
 */
fun <T> RadioCountry.rankStations(stations: List<T>, name: (T) -> String, score: (T) -> Long): List<T> {
    val sorted = stations.sortedByDescending(score)
    val picked = LinkedHashSet<T>()
    popular.forEach { p -> sorted.firstOrNull { it !in picked && isMainStation(name(it), p) }?.let { picked += it } }
    return picked.toList() + sorted.filter { it !in picked }
}

/** Radio Browser (radio-browser.info): ücretsiz, anahtarsız, topluluk tarafından güncellenen istasyon listesi. */
@Singleton
class RadioRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val client: OkHttpClient,
    private val json: Json
) {
    private val servers = listOf(
        "https://de1.api.radio-browser.info", "https://nl1.api.radio-browser.info", "https://at1.api.radio-browser.info"
    )
    private val cache = ConcurrentHashMap<String, Pair<Long, List<Song>>>()
    private val favFile = File(context.filesDir, "radio_favorites.json")
    private val listSer = ListSerializer(Song.serializer())

    private val _favorites = MutableStateFlow(
        runCatching { json.decodeFromString(listSer, favFile.readText()) }.getOrDefault(emptyList())
    )
    val favorites = _favorites.asStateFlow()

    /** Ülkenin en çok dinlenen istasyonları (6 saat önbellek). */
    suspend fun top(country: RadioCountry): List<Song> = query(country, null)

    suspend fun search(country: RadioCountry, name: String): List<Song> = query(country, name.trim())

    private suspend fun query(country: RadioCountry, name: String?): List<Song> = withContext(Dispatchers.IO) {
        val key = "${country.code}|${name.orEmpty()}"
        cache[key]?.takeIf { System.currentTimeMillis() - it.first < 6 * 3_600_000 }?.let { return@withContext it.second }
        var lastError: Throwable? = null
        for (server in servers) {
            val url = "$server/json/stations/search".toHttpUrl().newBuilder()
                .addQueryParameter("countrycode", country.code)
                .addQueryParameter("order", "clickcount")
                .addQueryParameter("reverse", "true")
                .addQueryParameter("hidebroken", "true")
                .addQueryParameter("limit", if (name.isNullOrBlank()) "200" else "100")
                .apply { if (!name.isNullOrBlank()) addQueryParameter("name", name) }
                .build()
            val result = runCatching {
                client.newCall(
                    Request.Builder().url(url).header("User-Agent", "NovaySound/${BuildConfig.VERSION_NAME}").build()
                ).execute().use { r ->
                    if (!r.isSuccessful) error("HTTP ${r.code}")
                    json.decodeFromString(ListSerializer(RbStation.serializer()), r.body?.string().orEmpty())
                }
            }
            result.onFailure { lastError = it }
            val stations = result.getOrNull() ?: continue
            // Sıralama: önce bilinen popüler istasyonlar (listedeki sırayla), sonra tıklanma + oy puanı
            val score = { st: RbStation -> st.clickcount * 3L + st.votes }
            val songs = stations
                .filter { it.lastcheckok == 1 && (it.url_resolved.ifBlank { it.url }).startsWith("http") }
                .sortedByDescending(score)
                .distinctBy { radioKey(it.name) }   // aynı istasyonun kopyalarından en çok dinleneni kalır
                .let { list -> if (name.isNullOrBlank()) country.rankStations(list, { it.name }, score) else list }
                .map { it.toSong(country) }
            cache[key] = System.currentTimeMillis() to songs
            return@withContext songs
        }
        throw lastError ?: IllegalStateException("Radyo listesi alınamadı")
    }

    fun export(): String = json.encodeToString(listSer, _favorites.value)
    fun restore(text: String) {
        _favorites.value = runCatching { json.decodeFromString(listSer, text) }.getOrNull() ?: return
        runCatching { favFile.writeText(text) }
    }

    fun isFavorite(id: String) = _favorites.value.any { it.id == id }

    fun toggleFavorite(station: Song) {
        val list = _favorites.value
        _favorites.value = if (list.any { it.id == station.id }) list.filter { it.id != station.id } else list + station
        runCatching { favFile.writeText(json.encodeToString(listSer, _favorites.value)) }
    }

    private fun RbStation.toSong(country: RadioCountry): Song {
        val genre = tags.split(',').map { it.trim() }.filter { it.isNotBlank() }.take(2).joinToString(", ")
        val quality = if (bitrate > 0) "$bitrate kbps" else codec
        return Song(
            id = "radio:$stationuuid",
            title = name.trim(),
            artist = listOf("${country.flag} Canlı", genre, quality).filter { it.isNotBlank() }.joinToString(" • "),
            thumbnailUrl = favicon.takeIf { it.startsWith("http") },
            durationSec = 0,
            streamUrl = url_resolved.ifBlank { url }
        )
    }
}
