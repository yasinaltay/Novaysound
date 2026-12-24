package com.novay.sound.playback

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.SimpleCache
import com.novay.sound.data.model.Song
import com.novay.sound.data.repository.LibraryRepository
import com.novay.sound.di.PlaybackCache
import com.novay.sound.data.smart.SmartList
import com.novay.sound.data.smart.SmartPlaylists
import com.novay.sound.data.radio.RadioCountry
import com.novay.sound.data.radio.RadioRepository
import com.novay.sound.download.DownloadTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android Auto gezinme ağacı (kökteki 4 klasör Auto'da üst sekme olur):
 *   ROOT
 *    ├─ Ana sayfa    -> devam et, yolculuk listesi, son aramalar, ruh hali, keşif
 *    ├─ Radyo        -> son dinlenen istasyonlar + Türkiye / Almanya / favori
 *    ├─ Favoriler    -> beğenilenler, listeler, son çalınanlar, akıllı listeler
 *    └─ İndirilenler -> internetsiz çalabilen şarkılar
 */
@OptIn(UnstableApi::class)
@Singleton
class LibraryTree @Inject constructor(
    private val library: LibraryRepository,
    @PlaybackCache private val cache: SimpleCache,
    private val downloads: DownloadTracker,
    private val youtube: com.novay.sound.data.youtube.YouTubeRepository,
    private val smart: SmartPlaylists,
    private val radio: RadioRepository,
    private val recents: AutoRecents,
    private val hidden: com.novay.sound.data.hidden.HiddenRepository,
    private val generator: com.novay.sound.data.smart.PlaylistGenerator
) {
    companion object {
        const val ROOT = "root"
        const val RECENT = "recent"
        const val OFFLINE = "offline"
        const val PLAYLISTS = "playlists"
        const val FAVORITES = "favorites"
        const val PLAYLIST_PREFIX = "playlist:"
        const val FOR_YOU = "foryou"
        const val TRENDING = "trending"
        const val TAB_DISCOVER = "tab_discover"
        const val TAB_LIBRARY = "tab_library"
        const val SMART_PREFIX = "smart:"
        const val RADIO_TR = "radio_tr"
        const val RADIO_DE = "radio_de"
        const val RADIO_FAV = "radio_fav"
        const val CONTINUE = "continue"
        const val MOODS = "moods"
        const val MOOD_PREFIX = "mood:"
        const val RESUME = "action:resume"
        const val SHUFFLE_FAV = "action:shuffle_fav"
        const val TAB_HOME = "tab_home"
        const val TAB_RADIO = "tab_radio"
        const val RECENT_SEARCHES = "recent_searches"
        const val TRIP_PREFIX = "action:trip:"
        const val SEARCH_PREFIX = "action:search:"
        const val MIX_PREFIX = "action:mix:"
        const val ARTIST_PREFIX = "action:artist:"
        const val GROUP_HINT = "android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT"
    }

    val root: MediaItem = folder(ROOT, "Novay Sound")

    /** Android Auto kökte en fazla 4 sekme gösterir. */
    private val categories = listOf(
        folder(TAB_HOME, "Ana sayfa", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        folder(TAB_RADIO, "Radyo", MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS),
        folder(TAB_LIBRARY, "Favoriler", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        folder(OFFLINE, "İndirilenler", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
    )

    private val discoverFolders = listOf(
        folder(RECENT_SEARCHES, "Son aramalar"),
        folder(MOODS, "Ruh hali", gridChildren = true),
        folder(FOR_YOU, "Senin için (radyo)"),
        folder(SMART_PREFIX + SmartList.DISCOVER.name, SmartList.DISCOVER.title),
        folder(TRENDING, "Türkiye'de trend")
    ).map { it.withGroup("Keşfet") }

    private val radioFolders = listOf(
        folder(RADIO_FAV, "Favori radyolar"),
        folder(RADIO_TR, "Türkiye", gridChildren = false),
        folder(RADIO_DE, "Almanya", gridChildren = false)
    ).map { it.withGroup("Tüm istasyonlar") }

    private val libraryFolders = listOf(
        folder(FAVORITES, "Beğenilen şarkılar"),
        folder(PLAYLISTS, "Çalma listeleri", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, gridChildren = true),
        folder(RECENT, "Son çalınanlar"),
        folder(SMART_PREFIX + SmartList.MONTH_TOP.name, SmartList.MONTH_TOP.title),
        folder(SMART_PREFIX + SmartList.FORGOTTEN.name, SmartList.FORGOTTEN.title)
    )

    /** Ana sayfa sekmesi: hızlı başlatma + yolculuk listesi + keşif klasörleri. */
    private suspend fun homeItems(resumeTitle: String?): List<MediaItem> = buildList {
        if (resumeTitle != null) add(action(RESUME, "Kaldığın yerden devam", resumeTitle).withGroup("Hızlı başlat"))
        add(action(SHUFFLE_FAV, "Favorileri karıştır", "Beğendiğin şarkılar karışık").withGroup("Hızlı başlat"))
        addAll(runCatching { generator.mixes() }.getOrDefault(emptyList()).map { m ->
            action(MIX_PREFIX + m.id, m.title, m.subtitle).withGroup("Sana özel mix'ler")
        })
        listOf(30 to "30 dakika", 60 to "1 saat", 120 to "2 saat").forEach { (m, label) ->
            add(action(TRIP_PREFIX + m, "Yolculuk: $label", "Yol süresine göre karışık liste").withGroup("Yolculuk listesi"))
        }
        addAll(discoverFolders)
    }

    /** Radyo sekmesi: son dinlenen istasyonlar en üstte. */
    private fun radioItems(): List<MediaItem> =
        recents.radios().take(6).map { it.toMediaItem(parent = TAB_RADIO).withGroup("Son dinlenenler") } + radioFolders

    @Volatile private var forYouCache: Pair<Long, List<Song>>? = null

    /** Son dinlenen şarkıdan radyo (30 dk önbellek). */
    private suspend fun forYou(): List<Song> {
        forYouCache?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000 }?.let { return hidden.filter(it.second) }
        val seed = library.getRecent().firstOrNull() ?: return library.getFavorites().shuffled().take(30)
        val songs = runCatching { youtube.radio(seed.id) }.getOrDefault(emptyList()).take(40)
        if (songs.isNotEmpty()) forYouCache = System.currentTimeMillis() to songs
        return songs.ifEmpty { library.getRecent() }
    }

    private val moodCache = java.util.concurrent.ConcurrentHashMap<com.novay.sound.data.smart.Mood, Pair<Long, List<Song>>>()

    /** Ruh hali listesi (1 saat önbellek, ayıklanmış, karışık). */
    suspend fun moodSongs(mood: com.novay.sound.data.smart.Mood): List<Song> {
        moodCache[mood]?.takeIf { System.currentTimeMillis() - it.first < 3_600_000 }?.let { return hidden.filter(it.second).shuffled() }
        val songs = runCatching { youtube.search(mood.query).songs }.getOrDefault(emptyList())
            .filter { !com.novay.sound.util.JunkFilter.isJunk(it.title) && com.novay.sound.util.JunkFilter.isSongLength(it.durationSec) }
        if (songs.isNotEmpty()) moodCache[mood] = System.currentTimeMillis() to songs
        return hidden.filter(songs).shuffled()
    }

    /** "Devam et": kaldığın yer + favorileri karıştır + son çalınanlar. */
    private suspend fun continueItems(resumeTitle: String?): List<MediaItem> = buildList {
        if (resumeTitle != null) add(action(RESUME, "Kaldığın yerden devam", resumeTitle))
        add(action(SHUFFLE_FAV, "Favorileri karıştır", "Beğendiğin şarkılar karışık"))
        addAll(library.getRecent().take(15).map { it.toMediaItem(parent = RECENT) })
    }

    /** PlaybackService kaldığın şarkının adını verir. */
    @Volatile var resumeTitle: (() -> String?)? = null

    suspend fun children(parentId: String): List<MediaItem> = when (parentId) {
        ROOT -> categories
        TAB_HOME -> homeItems(resumeTitle?.invoke())
        TAB_RADIO -> radioItems()
        RECENT_SEARCHES -> recents.searches().map { action(SEARCH_PREFIX + it, it, "Tekrar ara ve çal") }
        CONTINUE -> continueItems(resumeTitle?.invoke())
        MOODS -> com.novay.sound.data.smart.Mood.entries.map { action(MOOD_PREFIX + it.name, "${it.emoji} ${it.label}", null) }
        TAB_DISCOVER -> discoverFolders
        TAB_LIBRARY -> listOf(action(SHUFFLE_FAV, "Favorileri karıştır", "Beğendiğin şarkılar karışık")) + libraryFolders
        PLAYLISTS -> library.getPlaylists().map {
            folder(
                id = PLAYLIST_PREFIX + it.playlist.id,
                title = it.playlist.name,
                type = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                subtitle = "${it.songCount} şarkı",
                artwork = it.coverUrl
            )
        }
        else -> songsOf(parentId).map { it.toMediaItem(parent = parentId) }
    }

    /** Bir klasörün şarkıları (onSetMediaItems'ta tüm listeyi kuyruğa almak için de kullanılır). */
    suspend fun songsOf(parentId: String): List<Song> = when {
        parentId == RECENT -> library.getRecent()
        parentId == FAVORITES -> library.getFavorites()
        parentId == OFFLINE -> offlineSongs()
        parentId == FOR_YOU -> forYou()
        parentId == TRENDING -> runCatching { youtube.trending() }.getOrDefault(emptyList())
        parentId == RADIO_TR -> runCatching { radio.top(RadioCountry.TR).take(100) }.getOrDefault(emptyList())
        parentId == RADIO_DE -> runCatching { radio.top(RadioCountry.DE).take(100) }.getOrDefault(emptyList())
        parentId == RADIO_FAV -> radio.favorites.value
        parentId == TAB_RADIO -> recents.radios().take(6)
        parentId.startsWith(SMART_PREFIX) ->
            runCatching { smart.songs(SmartList.valueOf(parentId.removePrefix(SMART_PREFIX))) }.getOrDefault(emptyList())
        parentId.startsWith(PLAYLIST_PREFIX) ->
            parentId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
                ?.let { library.getPlaylistSongs(it) }.orEmpty()
        else -> emptyList()
    }

    suspend fun item(mediaId: String): MediaItem? {
        (categories + discoverFolders + radioFolders + libraryFolders + root).firstOrNull { it.mediaId == mediaId }?.let { return it }
        return library.getSong(mediaId.substringAfterLast('/'))?.toMediaItem()
    }

    /** Önce indirilenler, sonra önbellekte tamamı olanlar. */
    private suspend fun offlineSongs(): List<Song> {
        val downloaded = downloads.completedSongs()
        val ids = withContext(Dispatchers.IO) { cache.keys.filter { cache.isFullyCached(it) } }
        val cached = library.getSongs(ids)
        return (downloaded + cached).distinctBy { it.id }
    }

    suspend fun cachedOnlySongs(): List<Song> {
        val ids = withContext(Dispatchers.IO) { cache.keys.filter { cache.isFullyCached(it) } }
        val dl = downloads.completedSongs().map { it.id }.toSet()
        return library.getSongs(ids).filter { it.id !in dl }
    }

    /** Dokununca hemen çalan öğe (klasör değil). */
    fun action(id: String, title: String, subtitle: String?) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                .build()
        )
        .build()

    private fun folder(
        id: String,
        title: String,
        type: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        subtitle: String? = null,
        artwork: String? = null,
        gridChildren: Boolean = false
    ) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(artwork?.let(android.net.Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(type)
                .apply {
                    if (gridChildren) setExtras(android.os.Bundle().apply {
                        putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 2) // ızgara
                    })
                }
                .build()
        )
        .build()
}

/** Auto'da öğeleri başlık altında gruplar (ör. "Son dinlenenler"). */
fun MediaItem.withGroup(title: String): MediaItem {
    val extras = android.os.Bundle(mediaMetadata.extras ?: android.os.Bundle()).apply {
        putString(LibraryTree.GROUP_HINT, title)
    }
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}
