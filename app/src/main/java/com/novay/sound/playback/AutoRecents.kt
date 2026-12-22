package com.novay.sound.playback

import android.content.Context
import com.novay.sound.data.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Android Auto için son aramalar ve son dinlenen radyo istasyonları. */
@Singleton
class AutoRecents @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("auto_recents", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val ser = ListSerializer(Song.serializer())

    fun searches(): List<String> =
        prefs.getString("searches", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty().withoutPrefixes()

    /** Eski sürümün harf harf kaydettikleri ("zi", "ziy"...) listede görünmesin. */
    private fun List<String>.withoutPrefixes() =
        filter { a -> none { b -> b.length > a.length && b.startsWith(a, ignoreCase = true) } }

    fun addSearch(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val list = (listOf(q) + searches().filterNot { it.equals(q, ignoreCase = true) }).take(10)
        prefs.edit().putString("searches", list.joinToString("\n")).apply()
    }

    fun radios(): List<Song> = runCatching {
        json.decodeFromString(ser, prefs.getString("radios", null) ?: return emptyList())
    }.getOrDefault(emptyList())

    fun addRadio(station: Song) {
        if (!station.isRadio) return
        val list = (listOf(station) + radios().filterNot { it.id == station.id }).take(8)
        prefs.edit().putString("radios", json.encodeToString(ser, list)).apply()
    }
}
