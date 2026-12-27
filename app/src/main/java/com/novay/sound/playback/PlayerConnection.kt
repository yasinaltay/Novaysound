package com.novay.sound.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.novay.sound.data.model.Song
import com.novay.sound.data.youtube.YouTubeRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Konum burada değil: [PlayerConnection.position] saniyede iki kez değişir, bütün ekranı yeniletmesin. */
data class PlayerState(
    val song: Song? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0,
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val liveTitle: String? = null,  // radyoda o an çalan şarkı (yayın bilgisi)
    val speed: Float = 1f,
    val pitch: Float = 1f
)

/** Arayüzün PlaybackService'e MediaController ile bağlandığı tek nokta. */
@Singleton
class PlayerConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    private val youtube: YouTubeRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private var ticker: Job? = null

    private val _state = MutableStateFlow(PlayerState())
    val state = _state.asStateFlow()

    private val _position = MutableStateFlow(0L)
    /** Çalma konumu (ms). Yalnız süreyi gösteren parçalar dinler. */
    val position = _position.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) =
            refresh(queueChanged = events.contains(Player.EVENT_TIMELINE_CHANGED))
    }

    /** Açık ekranlar. Yeni ekran, eskisi kapanmadan açılabilir: bağlantı son ekran kapanınca kesilir. */
    private val screens = mutableSetOf<Any>()

    fun attach(screen: Any) { screens += screen; connect() }

    fun detach(screen: Any, keepConnected: Boolean) {
        screens -= screen
        if (screens.isEmpty() && !keepConnected) disconnect()
    }

    private fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull()
            if (c == null) { future = null; return@addListener }
            controller = c
            c.addListener(listener)
            refresh()
            pending.forEach { it(c) }
            pending.clear()
        }, ContextCompat.getMainExecutor(context))
    }

    private fun disconnect() {
        ticker?.cancel()
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
    }

    private fun withController(block: (MediaController) -> Unit) {
        controller?.let(block) ?: run { pending += block; connect() }
    }

    /** [queueChanged]: sıra yüzlerce şarkı olabilir, yalnız değiştiğinde baştan okunur. */
    private fun refresh(queueChanged: Boolean = true) {
        val c = controller ?: return
        val queue = if (queueChanged) (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).toSongOrNull() } else _state.value.queue
        _position.value = c.currentPosition
        val song = c.currentMediaItem?.toSongOrNull()
        _state.value = PlayerState(
            song = song,
            liveTitle = if (song?.isRadio == true) c.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() && it != song.title } else null,
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            durationMs = c.duration.takeIf { it > 0 } ?: 0,
            queue = queue,
            currentIndex = c.currentMediaItemIndex,
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            speed = c.playbackParameters.speed,
            pitch = c.playbackParameters.pitch
        )
        if (c.isPlaying) startTicker() else ticker?.cancel()
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                delay(500)
                val c = controller ?: break
                _position.value = c.currentPosition
                val duration = c.duration.takeIf { it > 0 } ?: 0
                if (duration != _state.value.durationMs) _state.update { it.copy(durationMs = duration) }
            }
        }
    }

    // ---------------- Komutlar ----------------

    /** Uyku sesinden önceki tekrar ayarı; null: uyku sesi çalmıyor. */
    private var repeatBeforeSleep: Int? = null

    /** Uyku sesinin tek şarkı tekrarı, sonra açılan müziğe kalmasın. */
    private fun endSleepSound(c: MediaController) {
        repeatBeforeSleep?.let { c.repeatMode = it }
        repeatBeforeSleep = null
    }

    fun playSleepSound(song: Song) {
        play(listOf(song))
        withController { c ->
            repeatBeforeSleep = c.repeatMode
            c.repeatMode = Player.REPEAT_MODE_ONE
        }
    }

    fun play(songs: List<Song>, index: Int = 0) = withController {
        endSleepSound(it)
        it.setMediaItems(songs.map { s -> s.toMediaItem() }, index, C.TIME_UNSET)
        it.prepare()
        it.play()
    }

    fun playNext(song: Song) = withController { c ->
        if (c.mediaItemCount == 0) play(listOf(song))
        else c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
    }

    fun enqueue(song: Song) = withController { c ->
        if (c.mediaItemCount == 0) play(listOf(song)) else c.addMediaItem(song.toMediaItem())
    }

    /** Şarkıyı hemen çal, arkasına benzer şarkıları ekle. */
    fun startRadio(song: Song) {
        play(listOf(song))
        scope.launch {
            val more = runCatching { youtube.radio(song.id) }.getOrDefault(emptyList())
                .let { com.novay.sound.playback.SongRequest.similar(song, it) }.take(30)
            if (more.isNotEmpty()) withController { c ->
                // Liste gelene kadar başka bir şey açıldıysa onun sırasına karışma
                if (c.mediaItemCount == 0 || c.getMediaItemAt(0).videoId != song.id) return@withController
                val queued = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).videoId }.toSet()
                c.addMediaItems(more.filter { it.id !in queued }.map { s -> s.toMediaItem() })
            }
        }
    }

    fun togglePlay() = withController {
        if (it.isPlaying) it.pause()
        else {
            if (it.playbackState == Player.STATE_IDLE) it.prepare()
            it.play()
        }
    }

    fun pause() = withController { it.pause() }

    /** Sesli asistan: cümleyi müzik servisine gönderir (Auto ile aynı komut motoru çözer ve çalar). */
    fun playQuery(query: String) = withController {
        endSleepSound(it)
        it.setMediaItem(
            androidx.media3.common.MediaItem.Builder()
                .setMediaId("")
                .setRequestMetadata(androidx.media3.common.MediaItem.RequestMetadata.Builder().setSearchQuery(query).build())
                .build()
        )
        it.prepare()
        it.play()
    }

    /** Mini oynatıcıdaki ✕: müziği durdurur, sırayı boşaltır (mini oynatıcı kaybolur). */
    fun close() = withController { endSleepSound(it); it.pause(); it.stop(); it.clearMediaItems() }
    fun resume() = withController { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() }
    fun next() = withController { it.seekToNext() }
    fun previous() = withController { it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun skipTo(index: Int) = withController { it.seekToDefaultPosition(index); it.play() }
    /** Çalan şarkıya dokunmadan sonrasını değiştir (radyo ayarı). Şarkı bu arada değiştiyse dokunma. */
    fun replaceUpcoming(currentId: String, songs: List<Song>) = withController { c ->
        if (c.currentMediaItem?.videoId != currentId) return@withController
        val from = c.currentMediaItemIndex + 1
        c.shuffleModeEnabled = false
        if (c.mediaItemCount > from) c.removeMediaItems(from, c.mediaItemCount)
        c.addMediaItems(songs.map { it.toMediaItem() })
    }

    fun seekBy(ms: Long) = withController { c ->
        val end = c.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        c.seekTo((c.currentPosition + ms).coerceIn(0, end))
    }

    /** Gizlenen şarkıları sıradan çıkar (çalıyorsa sonrakine geçer). */
    fun removeWhere(match: (Song) -> Boolean) = withController { c ->
        for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).toSongOrNull()?.let(match) == true) c.removeMediaItem(i)
    }
    fun removeAt(index: Int) = withController { it.removeMediaItem(index) }
    fun move(from: Int, to: Int) = withController { it.moveMediaItem(from, to) }
    fun setSpeed(speed: Float, pitch: Float) = withController {
        it.playbackParameters = androidx.media3.common.PlaybackParameters(speed, pitch)
    }
    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController {
        repeatBeforeSleep = null // elle seçilen ayar kalır
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
}
