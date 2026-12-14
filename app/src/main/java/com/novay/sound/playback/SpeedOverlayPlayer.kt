package com.novay.sound.playback

import androidx.annotation.OptIn
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Oturuma (Auto, bildirim) verilen oynatıcı: şarkı bilgisinin altındaki satıra
 * isteğe bağlı bir ek yazar, ör. "87 km/h · Sınır 100 · Tarkan".
 * Şarkının kendisi (MediaItem) değişmez; sıra, istatistik ve indirmeler etkilenmez.
 */
@OptIn(UnstableApi::class)
class SpeedOverlayPlayer(player: Player) : ForwardingPlayer(player) {
    private val listeners = CopyOnWriteArraySet<Player.Listener>()
    private var overlay: String? = null

    init {
        // Şarkı değişince ya da radyo başlığı gelince yeni bilgiler eki ezer: eki hemen yeniden gönder
        player.addListener(object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                if (overlay != null) android.os.Handler(player.applicationLooper).post { notifyChanged() }
            }
        })
    }

    override fun addListener(listener: Player.Listener) {
        super.addListener(listener)
        listeners += listener
    }

    override fun removeListener(listener: Player.Listener) {
        super.removeListener(listener)
        listeners -= listener
    }

    override fun getMediaMetadata(): MediaMetadata {
        val base = super.getMediaMetadata()
        val extra = overlay ?: return base
        // Auto alt satırda "subtitle" alanını, yoksa "artist"i gösteriyor: ikisine de yaz
        fun join(v: CharSequence?) = v?.toString()?.takeIf { it.isNotBlank() }?.let { "$extra · $it" } ?: extra
        return base.buildUpon()
            .setArtist(join(base.artist))
            .setSubtitle(join(base.subtitle ?: base.artist))
            .build()
    }

    /** null: ek yok. Aynı yazı tekrar gelirse kimseye haber verilmez. */
    fun setOverlay(text: String?) {
        if (text == overlay) return
        overlay = text
        notifyChanged()
    }

    private fun notifyChanged() {
        val meta = mediaMetadata
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_METADATA_CHANGED).build())
        listeners.forEach {
            it.onMediaMetadataChanged(meta)
            it.onEvents(this, events)
        }
    }
}
