package com.novay.sound.data.hidden

import android.content.Context
import com.novay.sound.data.model.Song
import com.novay.sound.util.TextFold
import com.novay.sound.util.TitleCleaner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** [key]: aynı şarkının başka yüklemeleri de gizlensin diye başlık + sanatçı anahtarı. */
@Serializable
data class HiddenSong(val id: String, val title: String, val artist: String, val key: String)

@Serializable
data class HiddenList(val songs: List<HiddenSong> = emptyList(), val artists: List<String> = emptyList()) {
    val isEmpty get() = songs.isEmpty() && artists.isEmpty()

    fun hides(s: Song): Boolean {
        if (isEmpty || s.isRadio) return false
        if (songs.any { it.id == s.id }) return true
        val artist = TextFold.fold(s.artist)
        if (artists.any { a -> matches(artist, TextFold.fold(a)) }) return true
        return songs.isNotEmpty() && TitleCleaner.key(s.title, s.artist).let { k -> songs.any { it.key == k } }
    }

    /** "Tarkan" gizliyse "Tarkan, Sezen Aksu" da gizlenir ama "Tarkanlar" gizlenmez. */
    private fun matches(artist: String, hidden: String): Boolean =
        artist == hidden || artist.split(',', '&', ';').any { it.trim() == hidden } ||
            Regex("\\s(?:feat|ft)\\.?\\s").split(artist).any { it.trim() == hidden }
}

/** "Bir daha önerme": radyo, keşif ve karışık listelerde çıkmaz; arayınca yine bulunur. */
@Singleton
class HiddenRepository @Inject constructor(@ApplicationContext context: Context, private val json: Json) {
    private val file = File(context.filesDir, "hidden.json")
    private val _list = MutableStateFlow(read(runCatching { file.readText() }.getOrDefault("")))
    val list = _list.asStateFlow()

    private fun read(text: String) = runCatching { json.decodeFromString(HiddenList.serializer(), text) }.getOrDefault(HiddenList())

    fun filter(songs: List<Song>): List<Song> = _list.value.let { h -> if (h.isEmpty) songs else songs.filterNot(h::hides) }
    fun hides(s: Song) = _list.value.hides(s)

    @Synchronized fun hideSong(s: Song) = update {
        it.copy(songs = listOf(HiddenSong(s.id, s.title, s.artist, TitleCleaner.key(s.title, s.artist))) + it.songs.filter { o -> o.id != s.id })
    }
    @Synchronized fun hideArtist(name: String) = update { if (name.isBlank() || name in it.artists) it else it.copy(artists = listOf(name) + it.artists) }
    @Synchronized fun showSong(id: String) = update { it.copy(songs = it.songs.filter { s -> s.id != id }) }
    @Synchronized fun showArtist(name: String) = update { it.copy(artists = it.artists - name) }

    fun export(): String = json.encodeToString(HiddenList.serializer(), _list.value)
    @Synchronized fun restore(text: String) = update { read(text) }

    private fun update(change: (HiddenList) -> HiddenList) {
        _list.value = change(_list.value)
        runCatching { file.writeText(export()) }
    }
}
