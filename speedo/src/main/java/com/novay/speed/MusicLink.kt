package com.novay.speed

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Novay Sound'a uzaktan kumanda: çalanı okur, şarkıyı değiştirir. */
class MusicLink(private val context: Context, private val onChange: () -> Unit) {
    companion object {
        const val PACKAGE = "com.novay.sound"
        // Novay Sound PlaybackService ile aynı olmalı
        private const val CMD_LISTEN = "novay.LISTEN"
        private const val EXTRA_STATE = "novay.voice"
        private const val EXTRA_NOTE = "novay.voiceNote"

        /** Bu Novay Sound sürümü mikrofon düğmesini tanıyor mu (0.27.0 ve sonrası)? */
        fun hearsUs(version: String): Boolean {
            val p = version.split('.', '-').map { it.toIntOrNull() ?: 0 }
            return p.getOrElse(0) { 0 } > 0 || p.getOrElse(1) { 0 } >= 27
        }

        /** Novay Sound'un hız rozetli kapağı yerine sade kapak: yalnızca asıl adres kalır. */
        fun plainCover(uri: Uri): Uri {
            if (uri.isOpaque || uri.getQueryParameter("spd") == null) return uri
            val source = uri.getQueryParameter("u") ?: return uri
            return uri.buildUpon().clearQuery().appendQueryParameter("u", source).build()
        }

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
            override fun onExtrasChanged(c: MediaController, extras: Bundle) = onChange()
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

    fun fill(base: DashModel): DashModel {
        val (said, listening) = voice()
        val m = base.copy(voice = said, listening = listening)
        val c = controller
        val item = c?.currentMediaItem
        if (c == null || item == null) return m.copy(
            title = "Çalan bir şey yok", subtitle = if (c == null) "Novay Sound bağlı değil" else "", playing = false, positionMs = 0, durationMs = 0
        )
        val (title, subtitle) = texts(
            item.mediaId.contains("radio:"), item.mediaMetadata.title?.toString(),
            item.mediaMetadata.artist?.toString(), c.mediaMetadata.title?.toString()
        )
        loadCover(item.mediaMetadata.artworkUri, item.mediaMetadata.artworkData)
        val duration = c.duration.takeIf { it != C.TIME_UNSET && !c.isCurrentMediaItemLive } ?: 0L
        return m.copy(title = title, subtitle = subtitle, playing = c.isPlaying, positionMs = c.currentPosition, durationMs = duration, cover = cover)
    }

    private var cover: Bitmap? = null
    @Volatile private var coverKey: Any? = null
    private var coverRetryAt = 0L
    private var worker: ExecutorService? = null
    private val main = Handler(Looper.getMainLooper())

    /** Kapağı arka planda okur (Novay Sound gerekirse indirir). Olmazsa yarım dakikada bir yeniden dener. */
    private fun loadCover(uri: Uri?, data: ByteArray?) {
        val key: Any? = uri?.let { plainCover(it) } ?: data?.contentHashCode()
        if (key == coverKey && (key == null || cover != null || SystemClock.elapsedRealtime() < coverRetryAt)) return
        if (key != coverKey) cover = null
        coverKey = key
        coverRetryAt = SystemClock.elapsedRealtime() + 30_000
        if (key == null) return
        val w = worker ?: Executors.newSingleThreadExecutor().also { worker = it }
        w.execute {
            if (key != coverKey) return@execute // sıradayken şarkı değişti
            val b = runCatching {
                val bytes = if (key is Uri) context.contentResolver.openInputStream(key)?.use { it.readBytes() } else data
                bytes?.let { decode(it) }
            }.getOrNull() ?: return@execute
            main.post { if (!closed && key == coverKey) { cover = b; onChange() } }
        }
    }

    /** En uzun kenarı 720 pikseli geçmeyecek kadar küçültür. */
    private fun decode(bytes: ByteArray): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var n = 1
        while (maxOf(o.outWidth, o.outHeight) / n > 720) n *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = n })
    }

    private var note = ""
    private var noteUntil = 0L
    private fun say(s: String) { note = s; noteUntil = SystemClock.elapsedRealtime() + 5_000; onChange() }

    /** "Hey Müzik" demeden komut dinlet. Dinleyen Novay Sound'dur, ses telefonda işlenir. */
    fun listen() {
        val c = controller ?: run { retryAt = 0; connect(); say("Novay Sound'a bağlanılıyor, tekrar dene"); return }
        val cmd = SessionCommand(CMD_LISTEN, Bundle.EMPTY)
        if (!c.isSessionCommandAvailable(cmd)) { say("Novay Sound'u güncelle"); return }
        val f = c.sendCustomCommand(cmd, Bundle.EMPTY)
        f.addListener({
            if (runCatching { f.get().resultCode }.getOrNull() != SessionResult.RESULT_SUCCESS) say("Hey Müzik kapalı, telefonda Novay Sound'u aç")
        }, ContextCompat.getMainExecutor(context))
    }

    /** Novay Sound'un bildirdiği dinleme durumu ve son sonuç. */
    private fun voice(): Pair<String, Boolean> {
        val e = controller?.sessionExtras
        if (e?.getString(EXTRA_STATE) == "AWAKE") return "Seni dinliyorum…" to true
        return (e?.getString(EXTRA_NOTE) ?: note.takeIf { SystemClock.elapsedRealtime() < noteUntil }).orEmpty() to false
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
            else -> {}
        }
    }

    fun close() {
        closed = true
        worker?.shutdownNow(); worker = null
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        future?.let { MediaController.releaseFuture(it) }
        future = null
    }
}
