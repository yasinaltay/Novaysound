package com.novay.sound.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.novay.sound.data.lyrics.Lyrics
import com.novay.sound.data.lyrics.LyricsRepository
import com.novay.sound.data.model.Song
import com.novay.sound.data.repository.LibraryRepository
import com.novay.sound.data.settings.AppSettings
import com.novay.sound.data.settings.SettingsRepository
import com.novay.sound.data.spotify.SpotifyImporter
import com.novay.sound.data.smart.SmartList
import com.novay.sound.data.smart.Mood
import com.novay.sound.data.radio.RadioRepository
import com.novay.sound.data.follow.FollowRepository
import com.novay.sound.data.follow.FollowedArtist
import com.novay.sound.data.follow.NewReleaseWorker
import com.novay.sound.data.share.PlaylistCodec
import com.novay.sound.data.smart.SleepSound
import com.novay.sound.data.smart.SmartPlaylists
import com.novay.sound.data.spotify.SpotifyLink
import com.novay.sound.data.youtube.YouTubeLink
import com.novay.sound.data.youtube.YouTubeRepository
import com.novay.sound.download.DownloadTracker
import com.novay.sound.playback.PlayerConnection
import com.novay.sound.playback.SleepTimer
import com.novay.sound.ui.components.SongActions
import com.novay.sound.update.UpdateInfo
import com.novay.sound.update.UpdateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class ImportProgress(val name: String, val done: Int, val total: Int)

sealed interface UpdateUi {
    data object None : UpdateUi
    data class Available(val info: UpdateInfo) : UpdateUi
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateUi
    data class Ready(val info: UpdateInfo, val file: File) : UpdateUi
}

@HiltViewModel
class MainViewModel @Inject constructor(
    val player: PlayerConnection,
    val sleepTimer: SleepTimer,
    private val library: LibraryRepository,
    private val youtube: YouTubeRepository,
    private val downloads: DownloadTracker,
    private val lyricsRepo: LyricsRepository,
    private val updates: UpdateRepository,
    private val spotify: SpotifyImporter,
    private val smart: SmartPlaylists,
    private val radio: RadioRepository,
    private val follows: FollowRepository,
    private val settingsRepo: SettingsRepository,
    private val translator: com.novay.sound.data.learn.LyricsTranslator,
    private val generator: com.novay.sound.data.smart.PlaylistGenerator,
    private val wordBook: com.novay.sound.data.learn.WordBook,
    private val hidden: com.novay.sound.data.hidden.HiddenRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context
) : ViewModel() {

    val settings = settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val playerState = player.state
    val playlists = library.playlists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val downloadItems = downloads.items

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    /** Ekran geçişi istekleri (ör. sanatçı sayfası). */
    private val _navigation = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val navigation = _navigation.asSharedFlow()

    /** Çalma listesine eklenmek üzere seçilen şarkı (dialog açık). */
    val playlistTarget = MutableStateFlow<Song?>(null)

    private val _import = MutableStateFlow<ImportProgress?>(null)
    val import = _import.asStateFlow()

    private val _update = MutableStateFlow<UpdateUi>(UpdateUi.None)
    val update = _update.asStateFlow()

    val actions = SongActions(
        play = player::play,
        playNext = { player.playNext(it); msg("Sıradaki: ${it.title}") },
        enqueue = { player.enqueue(it); msg("Sıraya eklendi") },
        radio = player::startRadio,
        toggleLike = { s -> viewModelScope.launch { library.toggleLike(s) } },
        addToPlaylist = { playlistTarget.value = it },
        download = { downloads.download(it); msg("İndiriliyor: ${it.title}") },
        removeDownload = { downloads.remove(it); msg("İndirme silindi") },
        downloadAll = { songs -> downloads.downloadAll(songs); msg("${songs.size} şarkı indirilecek") },
        openArtist = ::openArtist,
        hideSong = { s ->
            hidden.hideSong(s)
            player.removeWhere { it.id == s.id }
            msg("\"${s.title}\" artık önerilmeyecek")
        },
        hideArtist = { s ->
            hidden.hideArtist(s.artist)
            player.removeWhere(hidden::hides)
            msg("${s.artist} artık önerilmeyecek")
        }
    )

    init {
        viewModelScope.launch { com.novay.sound.playback.VoiceFeedback.messages.collect { msg(it) } }
        viewModelScope.launch {
            if (settingsRepo.current().autoUpdateCheck) checkUpdate(manual = false)
        }
    }

    fun isLiked(id: String): Flow<Boolean> = library.isLiked(id)

    // ---- Şarkı bulma araçları ----
    /** Ana ekrandan "Sözden bul" seçilince arama ekranı bu filtreyle açılır. */
    val pendingSearchFilter = MutableStateFlow<com.novay.sound.data.youtube.SearchFilter?>(null)
    fun openLyricsSearch() {
        pendingSearchFilter.value = com.novay.sound.data.youtube.SearchFilter.LYRICS
        _navigation.tryEmit("search")
    }

    fun makeDurationPlaylist(minutes: Int) = viewModelScope.launch {
        msg("⏱ $minutes dakikalık liste hazırlanıyor…")
        val songs = runCatching { generator.byDuration(minutes) }.getOrDefault(emptyList())
        if (songs.isEmpty()) { msg("Liste oluşturulamadı"); return@launch }
        val total = songs.sumOf { it.durationSec } / 60
        val id = library.createPlaylist("⏱ $minutes dk liste")
        songs.forEach { library.addToPlaylist(id, it) }
        player.play(songs)
        msg("${songs.size} şarkı, toplam $total dk – kitaplığa kaydedildi")
    }

    fun playMix(id: String, title: String) = viewModelScope.launch {
        msg("$title hazırlanıyor…")
        val songs = runCatching { generator.mixSongs(id) }.getOrDefault(emptyList())
        if (songs.isEmpty()) msg("Mix hazırlanamadı") else player.play(songs)
    }

    /** Oynatıcıdaki "Benzer" listesi. */
    suspend fun related(song: Song): List<Song> = runCatching { youtube.radio(song.id) }.getOrDefault(emptyList()).take(30)

    fun tuneRadio(seed: Song, tune: com.novay.sound.data.smart.RadioTune) = viewModelScope.launch {
        val songs = runCatching { generator.tuned(seed, tune) }.getOrDefault(emptyList())
        if (songs.isEmpty()) msg("Bu ayara uygun şarkı bulunamadı")
        else { player.replaceUpcoming(seed.id, songs); msg("Radyo: ${tune.label}, ${songs.size} şarkı") }
    }

    fun saveQueue(name: String, songs: List<Song>) = viewModelScope.launch {
        val list = songs.filter { !it.isRadio }
        if (list.isEmpty()) { msg("Sırada kaydedilecek şarkı yok"); return@launch }
        val id = library.createPlaylist(name)
        list.forEach { library.addToPlaylist(id, it) }
        msg("\"$name\" kaydedildi (${list.size} şarkı)")
    }

    fun multiArtistRadio(names: List<String>) = viewModelScope.launch {
        msg("📻 ${names.joinToString(" + ")} radyosu hazırlanıyor…")
        val songs = runCatching { generator.multiArtist(names) }.getOrDefault(emptyList())
        if (songs.isEmpty()) msg("Şarkı bulunamadı") else player.play(songs)
    }

    /** Çoklu sanatçı seçicisi için öneriler: en çok dinlediklerin + favorilerindeki sanatçılar. */
    suspend fun artistCandidates(): List<String> {
        val fromFavs = library.getFavorites().map { it.artist }
        val fromRecent = library.getRecent().map { it.artist }
        return (fromFavs + fromRecent).filter { it.isNotBlank() && !it.startsWith("📻") }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(20)
    }

    // ---- Söz çevirisi + öğrenme modu ----
    val translationDownloading = translator.downloading
    suspend fun translateLyrics(song: Song, lines: List<String>) = translator.translate(song.id, lines)
    suspend fun translateWord(word: String, lang: String) = translator.translateWord(word, lang)
    val savedWords = wordBook.words
    fun isWordSaved(word: String, lang: String) = wordBook.contains(word, lang)
    fun saveWord(w: com.novay.sound.data.learn.SavedWord) { wordBook.add(w); msg("\"${w.word}\" kelime defterine eklendi") }
    fun removeWord(w: com.novay.sound.data.learn.SavedWord) = wordBook.remove(w)
    fun setWakeSpeaker(name: String) = viewModelScope.launch { settingsRepo.setWakeSpeaker(name) }
    fun setToggle(t: com.novay.sound.data.settings.Toggle, on: Boolean) = viewModelScope.launch { settingsRepo.setToggle(t, on) }
    suspend fun lyrics(song: Song): Lyrics? = lyricsRepo.get(song)
    val lyricsOffsets = lyricsRepo.offsets
    fun setLyricsOffset(songId: String, ms: Long?) = lyricsRepo.setOffset(songId, ms)

    fun addToPlaylist(playlistId: Long, song: Song) = viewModelScope.launch {
        val added = library.addToPlaylist(playlistId, song)
        msg(if (added) "Listeye eklendi" else "Bu şarkı zaten listede")
        playlistTarget.value = null
    }

    fun createPlaylistAndAdd(name: String, song: Song) = viewModelScope.launch {
        val id = library.createPlaylist(name)
        library.addToPlaylist(id, song)
        msg("\"$name\" oluşturuldu")
        playlistTarget.value = null
    }

    fun openArtist(song: Song) = viewModelScope.launch {
        val url = song.artistUrl ?: youtube.findArtistUrl(song.artist)
        if (url == null) { msg("Sanatçı bulunamadı"); return@launch }
        openArtistUrl(url)
    }

    /** Ruh hali listesi: YouTube Music'te ara, karıştır, çal (sonsuz radyo devam ettirir). */
    fun playMood(mood: Mood) = viewModelScope.launch {
        msg("${mood.emoji} ${mood.label} hazırlanıyor…")
        val songs = runCatching { youtube.search(mood.query).songs }.getOrDefault(emptyList())
            .filter { !com.novay.sound.util.JunkFilter.isJunk(it.title) && com.novay.sound.util.JunkFilter.isSongLength(it.durationSec) }
        if (songs.isEmpty()) msg("Liste yüklenemedi") else player.play(hidden.filter(songs).ifEmpty { songs }.shuffled())
    }

    // ---- Uyku sesleri ----
    fun playSleepSound(sound: SleepSound) = viewModelScope.launch {
        msg("${sound.emoji} ${sound.label} yükleniyor…")
        val song = sound.pick(runCatching { youtube.search(sound.query, com.novay.sound.data.youtube.SearchFilter.VIDEOS).songs }
            .getOrDefault(emptyList()))
        if (song == null) { msg("Ses bulunamadı"); return@launch }
        player.playSleepSound(song)
        if (!sleepTimer.state.value.active) {
            sleepTimer.start(60)
            msg("Uyku zamanlayıcısı 60 dakikaya kuruldu")
        }
    }

    // ---- Sanatçı takibi ----
    val followedArtists = follows.artists
    fun toggleFollow(name: String, url: String, avatar: String?) {
        if (follows.isFollowing(url)) { follows.unfollow(url); msg("$name takipten çıkarıldı") }
        else {
            follows.follow(FollowedArtist(name, url, avatar))
            NewReleaseWorker.schedule(appContext)
            msg("$name takip ediliyor: yeni şarkı çıkınca haber vereceğim")
        }
    }

    // ---- Liste paylaşma ----
    fun shareLink(name: String, songs: List<Song>): String = PlaylistCodec.encode(name, songs)

    private fun importShared(text: String): Boolean {
        val (name, songs) = PlaylistCodec.decode(text) ?: return false
        viewModelScope.launch {
            if (songs.isEmpty()) { msg("Paylaşılan liste boş"); return@launch }
            val id = library.createPlaylist(name)
            songs.forEach { library.addToPlaylist(id, it) }
            player.play(songs)
            msg("\"$name\" kitaplığa eklendi (${songs.size} şarkı)")
        }
        return true
    }

    val radioFavorites = radio.favorites
    fun toggleRadioFavorite(station: Song) = radio.toggleFavorite(station)

    fun navigateTo(route: String) { _navigation.tryEmit(route) }

    fun playSmart(type: SmartList) = viewModelScope.launch {
        val songs = runCatching { smart.songs(type) }.getOrDefault(emptyList())
        if (songs.isEmpty()) msg("${type.title} şu an boş") else player.play(songs)
    }

    fun openArtistUrl(url: String) { _navigation.tryEmit("artist?url=${Uri.encode(url)}") }

    // ---------------- Güncelleme ----------------

    fun checkUpdate(manual: Boolean) = viewModelScope.launch {
        runCatching { updates.check() }
            .onSuccess { info ->
                if (info != null) _update.value = UpdateUi.Available(info)
                else if (manual) msg("Uygulama güncel")
            }
            .onFailure { if (manual) msg("Güncelleme denetlenemedi: ${it.message}") }
    }

    fun downloadUpdate() {
        val info = (_update.value as? UpdateUi.Available)?.info ?: return
        viewModelScope.launch {
            _update.value = UpdateUi.Downloading(info, 0f)
            runCatching { updates.download(info) { p -> _update.value = UpdateUi.Downloading(info, p) } }
                .onSuccess { file -> _update.value = UpdateUi.Ready(info, file); installUpdate() }
                .onFailure { _update.value = UpdateUi.Available(info); msg("İndirme başarısız: ${it.message}") }
        }
    }

    fun installUpdate() {
        val ready = _update.value as? UpdateUi.Ready ?: return
        if (!updates.canInstall()) {
            msg("\"Bilinmeyen uygulamaları yükle\" iznini verip tekrar Kur'a dokun")
            updates.openInstallPermissionSettings()
            return
        }
        updates.install(ready.file)
    }

    fun dismissUpdate() { _update.value = UpdateUi.None }

    // ---------------- Link / sesli komut ----------------

    /** Paylaşılan / yapıştırılan metin YouTube linkiyse işle. Link değilse false. */
    fun handleText(text: String): Boolean {
        if (text.contains(PlaylistCodec.PREFIX)) return importShared(text)
        spotify.parse(text)?.let { importSpotify(it); return true }
        val link = youtube.parseLink(text) ?: return false
        viewModelScope.launch {
            when (link) {
                is YouTubeLink.Video -> {
                    val song = runCatching { youtube.getSong(link.id) }.getOrElse {
                        msg("Video açılamadı: ${it.message}"); return@launch
                    }
                    player.startRadio(song)
                }
                is YouTubeLink.Playlist -> {
                    msg("Çalma listesi alınıyor…")
                    val (name, songs) = runCatching { youtube.getPlaylist(link.url) }.getOrElse {
                        msg("Liste alınamadı: ${it.message}"); return@launch
                    }
                    if (songs.isEmpty()) { msg("Liste boş"); return@launch }
                    val id = library.createPlaylist(name)
                    songs.forEach { library.addToPlaylist(id, it) }
                    player.play(songs)
                    msg("\"$name\" kitaplığa kaydedildi (${songs.size} şarkı)")
                }
            }
        }
        return true
    }

    /** Spotify listesi/albümü -> YouTube'da eşleştir -> yeni çalma listesi. */
    private fun importSpotify(link: SpotifyLink) = viewModelScope.launch {
        if (_import.value != null) { msg("Bir aktarım zaten sürüyor"); return@launch }
        _import.value = ImportProgress("Spotify", 0, 0)
        try {
            val (name, tracks) = runCatching { spotify.fetch(link) }.getOrElse {
                msg("Spotify okunamadı: ${it.message}"); return@launch
            }
            if (tracks.isEmpty()) { msg("Liste boş"); return@launch }
            _import.value = ImportProgress(name, 0, tracks.size)
            val songs = spotify.match(tracks) { done, total -> _import.value = ImportProgress(name, done, total) }
            if (songs.isEmpty()) { msg("Hiçbir şarkı eşleşmedi"); return@launch }
            if (link.type == "track") player.startRadio(songs.first())
            else {
                val id = library.createPlaylist(name)
                songs.forEach { library.addToPlaylist(id, it) }
                player.play(songs)
                msg("\"$name\": ${songs.size}/${tracks.size} şarkı bulundu ve kaydedildi")
            }
        } finally {
            _import.value = null
        }
    }

    /** Sesli komut (MEDIA_PLAY_FROM_SEARCH) uygulama ekranına gelirse. */
    fun playFromSearch(query: String) = viewModelScope.launch {
        if (query.isBlank()) {
            val favs = library.getFavorites().shuffled().ifEmpty { library.getRecent() }
            if (favs.isNotEmpty()) player.play(favs) else msg("Kitaplık boş")
            return@launch
        }
        // Komutu servisteki ortak motor çözer: "türkü çal", "Kral FM aç", "90'lardan hareketli türkçe pop" ...
        player.playQuery(query)
        val understood = com.novay.sound.playback.SmartQuery.parse(query)?.description()
        msg(if (understood != null) "🎙 Anladım: $understood" else "🎙 \"$query\" aranıyor…")
    }

    fun msg(text: String) { _messages.tryEmit(text) }
}
