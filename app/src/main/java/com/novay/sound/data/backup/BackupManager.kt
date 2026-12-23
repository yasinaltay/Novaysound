package com.novay.sound.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.novay.sound.data.db.AppDatabase
import com.novay.sound.data.db.entity.PlayEventEntity
import com.novay.sound.data.db.entity.PlaylistEntity
import com.novay.sound.data.db.entity.PlaylistSongCrossRef
import com.novay.sound.data.db.entity.SongEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class BackupFile(
    val app: String = "NovaySound",
    val version: Int = 2,
    val createdAt: Long = System.currentTimeMillis(),
    val songs: List<SongEntity>,
    val playlists: List<PlaylistEntity>,
    val playlistSongs: List<PlaylistSongCrossRef>,
    val playEvents: List<PlayEventEntity> = emptyList(),
    // Sürüm 2 (eski yedeklerde yok: null ise o bölüme dokunulmaz)
    val radios: String? = null,
    val followed: String? = null,
    val words: String? = null,
    val hidden: String? = null,
    val lyricOffsets: Map<String, Long>? = null,
    val settings: Map<String, String>? = null
)

data class BackupSummary(val songs: Int, val playlists: Int, val favorites: Int)

/**
 * JSON yedekleme / geri yükleme. Uri'ler SAF ile alınır:
 * dışa aktar -> ActivityResultContracts.CreateDocument("application/json")
 * içe aktar  -> ActivityResultContracts.OpenDocument()
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val radio: com.novay.sound.data.radio.RadioRepository,
    private val follows: com.novay.sound.data.follow.FollowRepository,
    private val wordBook: com.novay.sound.data.learn.WordBook,
    private val hidden: com.novay.sound.data.hidden.HiddenRepository,
    private val lyrics: com.novay.sound.data.lyrics.LyricsRepository,
    private val settings: com.novay.sound.data.settings.SettingsRepository,
    private val json: Json
) {
    suspend fun export(uri: Uri): BackupSummary = withContext(Dispatchers.IO) {
        val file = BackupFile(
            songs = db.songDao().getAll(),
            playlists = db.playlistDao().getAllPlaylists(),
            playlistSongs = db.playlistDao().getAllRefs(),
            playEvents = db.statsDao().getAll(),
            radios = radio.export(),
            followed = follows.export(),
            words = wordBook.export(),
            hidden = hidden.export(),
            lyricOffsets = lyrics.offsets.value,
            settings = settings.export()
        )
        context.contentResolver.openOutputStream(uri, "wt")
            ?.use { it.write(json.encodeToString(BackupFile.serializer(), file).toByteArray()) }
            ?: error("Dosya yazılamadı")
        file.summary()
    }

    /** Mevcut kitaplığı SİLER ve yedektekiyle değiştirir. */
    suspend fun import(uri: Uri): BackupSummary = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)
            ?.use { it.readBytes().decodeToString() }
            ?: error("Dosya okunamadı")
        val file = json.decodeFromString(BackupFile.serializer(), text)
        require(file.app == "NovaySound") { "Bu bir Novay Sound yedeği değil" }

        db.withTransaction {
            db.playlistDao().deleteAll()   // playlist_songs CASCADE ile silinir
            db.songDao().deleteAll()
            db.songDao().insertAll(file.songs)
            db.playlistDao().insertPlaylists(file.playlists)
            db.playlistDao().insertRefs(file.playlistSongs)
            db.statsDao().deleteAll()
            db.statsDao().insertAll(file.playEvents)
        }
        file.radios?.let(radio::restore)
        file.followed?.let(follows::restore)
        file.words?.let(wordBook::restore)
        file.hidden?.let(hidden::restore)
        file.lyricOffsets?.let(lyrics::restoreOffsets)
        file.settings?.let {
            settings.restore(it)
            com.novay.sound.alarm.AlarmScheduler.reschedule(context)
        }
        file.summary()
    }

    private fun BackupFile.summary() = BackupSummary(
        songs = songs.size,
        playlists = playlists.size,
        favorites = songs.count { it.likedAt != null }
    )
}
