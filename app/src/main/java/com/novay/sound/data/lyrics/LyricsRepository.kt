package com.novay.sound.data.lyrics

import com.novay.sound.BuildConfig
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import com.novay.sound.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class LrcResult(
    val trackName: String? = null,
    val artistName: String? = null,
    val duration: Double? = null,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
    val instrumental: Boolean = false
)

@Serializable
data class LyricLine(val timeMs: Long, val text: String)
@Serializable
data class Lyrics(
    val synced: List<LyricLine>,
    val plain: String?,
    /** Zamanlar başka bir kayda ait olabilir (süre tutmuyor). */
    val approx: Boolean = false,
    val version: Int = 0
) {
    val isSynced get() = synced.isNotEmpty()

    /** [positionMs] anında söylenen satır, ilk satırdan önce -1. Satır 0,3 sn önce gelir. */
    fun lineAt(positionMs: Long, offsetMs: Long = 0): Int = synced.indexOfLast { it.timeMs <= positionMs + LEAD_MS + offsetMs }

    companion object { const val LEAD_MS = 300L }
}

/** Seçim kuralı değişince artar: telefondaki eski sözler yeniden aranır. */
private const val VERSION = 1

/** LRCLIB (ücretsiz, anahtarsız) üzerinden senkron şarkı sözleri. */
@Singleton
class LyricsRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val client: OkHttpClient,
    private val json: Json
) {
    private val cache = ConcurrentHashMap<String, Lyrics>()
    private val misses = ConcurrentHashMap.newKeySet<String>()
    private val base = "https://lrclib.net/api".toHttpUrl()
    private val dir = File(context.filesDir, "lyrics").apply { mkdirs() }

    private val prefs = context.getSharedPreferences("lyrics_offsets", Context.MODE_PRIVATE)
    private val _offsets = MutableStateFlow(
        prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()
    )
    /** Kullanıcının şarkı şarkı ayarladığı kaydırma (ms). Artı: sözler daha erken gelir. */
    val offsets: StateFlow<Map<String, Long>> = _offsets.asStateFlow()

    fun offset(id: String): Long = _offsets.value[id] ?: 0L

    /** null: ayarı sil. */
    fun setOffset(id: String, ms: Long?) {
        prefs.edit().apply { if (ms == null) remove(id) else putLong(id, ms) }.apply()
        _offsets.update { if (ms == null) it - id else it + (id to ms) }
    }

    fun restoreOffsets(map: Map<String, Long>) {
        prefs.edit().clear().apply { map.forEach { (k, v) -> putLong(k, v) } }.apply()
        _offsets.value = map
    }

    /** Tek satır gösteren yerlerde (araba, kilit ekranı) zamanı güvenilir mi? */
    fun isTimed(id: String, lyrics: Lyrics) = lyrics.isSynced && (!lyrics.approx || id in _offsets.value)

    /** Bulunan sözler diske de yazılır: bir kez açılan/indirilen şarkının sözleri internetsiz görünür. */
    suspend fun get(song: Song): Lyrics? {
        cache[song.id]?.let { return it }
        return withContext(Dispatchers.IO) {
            val name = song.id.replace(':', '_')
            val file = File(dir, "$name.json")
            val saved = runCatching { json.decodeFromString(Lyrics.serializer(), file.readText()) }.getOrNull()
            if (saved != null && saved.version >= VERSION) {
                cache[song.id] = saved
                return@withContext saved
            }
            if (song.id in misses) return@withContext null
            val found = try {
                find(song)
            } catch (e: IOException) {
                return@withContext saved // internet yok: eskisi varsa onu göster, sonra yeniden dene
            }
            if (found == null) {
                // Eski sürümün seçtiği söz bu şarkının değilmiş
                file.delete()
                misses += song.id
                return@withContext null
            }
            // Satırlar değiştiyse kayıtlı çeviri artık uymaz
            if (saved != null && saved.synced.map { it.text } != found.synced.map { it.text }) File(dir, "$name.tr.json").delete()
            cache[song.id] = found
            runCatching { file.writeText(json.encodeToString(Lyrics.serializer(), found)) }
            found
        }
    }

    private fun find(song: Song): Lyrics? {
        val (artist, title) = cleanup(song)
        val pool = LinkedHashSet<LrcResult>()
        val steps = listOf<() -> List<LrcResult>>(
            { listOfNotNull(exact(artist, title, song.durationSec)) },
            { search("$artist $title") },
            { search(title) }
        )
        for (step in steps) {
            pool += step().filter { !it.instrumental }
            pick(song, pool.toList())?.takeIf { !it.approx }?.let { return it }
        }
        return pick(song, pool.toList())
    }

    private fun pick(song: Song, list: List<LrcResult>): Lyrics? {
        val parsed = list.map { LrcParser.parse(it.syncedLyrics.orEmpty()) }
        val choice = LyricsMatcher.choose(song.title, song.artist, song.durationSec, list.mapIndexed { i, r ->
            LyricsCandidate(r.trackName.orEmpty(), r.artistName.orEmpty(), r.duration, parsed[i].isNotEmpty(), !r.plainLyrics.isNullOrBlank())
        }) ?: return null
        val synced = parsed[choice.index]
        return Lyrics(synced, list[choice.index].plainLyrics?.takeIf(String::isNotBlank), synced.isNotEmpty() && !choice.exact, VERSION)
    }

    private fun exact(artist: String, title: String, duration: Long): LrcResult? {
        val url = base.newBuilder().addPathSegment("get")
            .addQueryParameter("artist_name", artist)
            .addQueryParameter("track_name", title)
            .apply { if (duration > 0) addQueryParameter("duration", duration.toString()) }
            .build()
        return fetch(url)?.let { runCatching { json.decodeFromString(LrcResult.serializer(), it) }.getOrNull() }
    }

    private fun search(query: String): List<LrcResult> {
        val url = base.newBuilder().addPathSegment("search").addQueryParameter("q", query).build()
        return fetch(url)?.let { runCatching { json.decodeFromString<List<LrcResult>>(it) }.getOrNull() }.orEmpty()
    }

    /** Bulunamadıysa null; bağlantı ya da sunucu sorununda IOException. */
    private fun fetch(url: HttpUrl): String? =
        client.newCall(
            Request.Builder().url(url)
                .header("User-Agent", "NovaySound/${BuildConfig.VERSION_NAME} (https://github.com/yasinaltay/Novaysound)")
                .build()
        ).execute().use {
            when {
                it.isSuccessful -> it.body?.string()
                it.code == 429 || it.code >= 500 -> throw IOException("LRCLIB ${it.code}")
                else -> null
            }
        }

    /** "Sanatçı - Şarkı (Official Video) [4K]" gibi başlıkları temizle. */
    private fun cleanup(song: Song): Pair<String, String> {
        var title = song.title
            .replace(Regex("""[(\[{].*?[)\]}]"""), "")
            .replace(Regex("""(?i)\b(official|video|klip|lyrics?|audio|hd|4k|mv)\b"""), "")
        var artist = song.artist
        if (title.contains(" - ")) {
            val (a, t) = title.split(" - ", limit = 2)
            artist = a; title = t
        }
        title = title.split(Regex("""(?i)\s(ft\.?|feat\.?)\s""")).first()
        return artist.trim() to title.replace(Regex("\\s+"), " ").trim()
    }

}

/** "[01:23.45] söz" biçimindeki LRC metnini zamanlı satırlara çevirir. */
object LrcParser {
    private val re = Regex("""\[(\d+):(\d+(?:\.\d+)?)]""")
    private val offset = Regex("""(?im)^\s*\[offset:\s*([+-]?\d+)\s*]""")
    fun parse(lrc: String): List<LyricLine> {
        // LRC kuralı: artı değer sözleri öne alır
        val shift = offset.find(lrc)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return lrc.lines().flatMap { line ->
            val text = line.replace(re, "").trim()
            re.findAll(line).map { m ->
                val ms = m.groupValues[1].toLong() * 60_000 + (m.groupValues[2].toDouble() * 1000).toLong()
                LyricLine((ms - shift).coerceAtLeast(0), text)
            }.toList()
        }.sortedBy { it.timeMs }
    }
}
