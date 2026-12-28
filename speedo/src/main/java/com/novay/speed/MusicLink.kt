package com.novay.speed

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/** Novay Sound'a uzaktan kumanda: çalanı okur, şarkıyı değiştirir. */
class MusicLink(private val context: Context, private val onChange: () -> Unit) {
    companion object {
        const val PACKAGE = "com.novay.sound"

        /** Novay Sound arabada başlığa hız ya da söz satırı ekleyebiliyor; onlar şarkı adı değildir. */
        fun isDecorated(title: String) = title.startsWith("♪") || Regex("""\d+ km/h""").containsMatchIn(title) || title == "GPS bekleniyor"

        fun texts(isRadio: Boolean, itemTitle: String?, itemArtist: String?, liveTitle: String?): Pair<String, String> {
            val item = itemTitle?.takeIf { it.isNotBlank() }
            if (!isRadio) return (item ?: liveTitle?.takeIf { it.isNotBlank() && !isDecorated(it) } ?: "Bilinmeyen şarkı") to itemArtist.orEmpty()
            val song = liveTitle?.takeIf { it.isNotBlank() && it != item && !isDecorated(it) }
            return if (song != null) song to item.orEmpty() else (item ?: "Radyo") to "Radyo"
        }
    }

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var retryAt = 0L
    private var closed = false

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = onChange()
    }

    /** Bağlı değilse bağlanır. Saniyede bir çağrılabilir, denemeler 10 sn aralıklıdır. */
    fun connect() {
        if (closed || controller != null || future != null || SystemClock.elapsedRealtime() < retryAt) return
        retryAt = SystemClock.elapsedRealtime() + 10_000
        val token = runCatching { SessionToken(context, ComponentName(PACKAGE, "$PACKAGE.playback.PlaybackService")) }.getOrNull() ?: return
        val f = MediaController.Builder(context, token).setListener(object : MediaController.Listener {
            override fun onDisconnected(c: MediaController) {
                controller = null
                onChange()
            }
        }).buildAsync()
        future = f
        f.addListener({
            future = null
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            if (closed) { c.release(); return@addListener }
            controller = c
            c.addListener(listener)
            onChange()
        }, ContextCompat.getMainExecutor(context))
    }

    val playing get() = controller?.isPlaying == true

    fun fill(m: DashModel): DashModel {
        val c = controller
        val item = c?.currentMediaItem
        if (c == null || item == null) return m.copy(
            title = "Çalan bir şey yok", subtitle = if (c == null) "Novay Sound bağlı değil" else "", playing = false, positionMs = 0, durationMs = 0
        )
        val (title, subtitle) = texts(
            item.mediaId.contains("radio:"), item.mediaMetadata.title?.toString(),
            item.mediaMetadata.artist?.toString(), c.mediaMetadata.title?.toString()
        )
        val duration = c.duration.takeIf { it != C.TIME_UNSET && !c.isCurrentMediaItemLive } ?: 0L
        return m.copy(title = title, subtitle = subtitle, playing = c.isPlaying, positionMs = c.currentPosition, durationMs = duration)
    }

    fun tap(t: Tap) {
        val c = controller ?: run { retryAt = 0; connect(); return }
        when (t) {
            Tap.PREV -> c.seekToPrevious()
            Tap.NEXT -> c.seekToNext()
            Tap.PLAY -> if (c.isPlaying) c.pause() else {
                if (c.playbackState == Player.STATE_IDLE) c.prepare()
                c.play()
            }
        }
    }

    fun close() {
        closed = true
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        future?.let { MediaController.releaseFuture(it) }
        future = null
    }
}
