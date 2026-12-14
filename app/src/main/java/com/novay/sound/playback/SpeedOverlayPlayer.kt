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
        val artist = base.artist?.toString()?.takeIf { it.isNotBlank() }
        return base.buildUpon()
            .setArtist(if (artist != null) "$extra · $artist" else extra)
            .build()
    }

    /** null: ek yok. Aynı yazı tekrar gelirse kimseye haber verilmez. */
    fun setOverlay(text: String?) {
        if (text == overlay) return
        overlay = text
        val meta = mediaMetadata
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_METADATA_CHANGED).build())
        listeners.forEach {
            it.onMediaMetadataChanged(meta)
            it.onEvents(this, events)
        }
    }
}
