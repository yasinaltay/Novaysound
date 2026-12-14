package com.novay.sound.playback

import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.novay.sound.BuildConfig
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.abs

/**
 * Oturuma (Auto, bildirim) verilen oynatıcı: arabadayken hızı gösterir.
 *  - STYLE_SUBTITLE: şarkının altındaki satırın başında
 *  - STYLE_TITLE:    büyük başlık satırında (şarkı adı alt satıra iner)
 *  - STYLE_COVER:    kapağın köşesinde, Google Haritalar'daki gibi tabela + hız
 * Şarkının kendisi (MediaItem) değişmez; sıra, istatistik ve indirmeler etkilenmez.
 */
@OptIn(UnstableApi::class)
class SpeedOverlayPlayer(player: Player) : ForwardingPlayer(player) {
    companion object {
        const val STYLE_SUBTITLE = 0
        const val STYLE_TITLE = 1
        const val STYLE_COVER = 2
    }

    private val listeners = CopyOnWriteArraySet<Player.Listener>()
    private var info: SpeedInfo? = null
    var style = STYLE_COVER
        set(value) { if (field != value) { field = value; notifyChanged() } }

    // Kapaktaki değer: Auto resmi her değişimde yeniden yüklediği için seyrek güncellenir
    private var artInfo: SpeedInfo? = null
    private var artAt = 0L

    init {
        // Şarkı değişince ya da radyo başlığı gelince yeni bilgiler eki ezer: eki hemen yeniden gönder
        player.addListener(object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                if (info != null) android.os.Handler(player.applicationLooper).post { notifyChanged() }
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
        val i = info ?: return base
        val extra = i.text()
        fun join(v: CharSequence?) = v?.toString()?.takeIf { it.isNotBlank() }?.let { "$extra · $it" } ?: extra
        val b = base.buildUpon()
        when (style) {
            STYLE_TITLE -> {
                val song = listOfNotNull(base.title?.toString(), base.artist?.toString()).filter { it.isNotBlank() }.joinToString(" · ")
                b.setTitle(extra).setDisplayTitle(extra).setSubtitle(song).setArtist(song)
            }
            else -> b.setArtist(join(base.artist)).setSubtitle(join(base.subtitle ?: base.artist))
        }
        if (style == STYLE_COVER) badgeUri(base.artworkUri, artInfo ?: i)?.let { b.setArtworkUri(it).setArtworkData(null, null) }
        return b.build()
    }

    /** Kapak + rozet adresi (ArtworkProvider çizer). */
    private fun badgeUri(art: Uri?, i: SpeedInfo): Uri? {
        val authority = "${BuildConfig.APPLICATION_ID}.artwork"
        val builder = if (art != null && art.authority == authority) art.buildUpon()
            else if (art == null) Uri.Builder().scheme("content").authority(authority).path("art")
            else return null // yerel şarkı kapağı: rozet yok, yazı yine görünür
        return builder
            .appendQueryParameter("spd", if (i.hasFix) i.speed.toString() else "-1")
            .appendQueryParameter("lim", (i.limit ?: 0).toString())
            .build()
    }

    /** null: ek yok. Aynı bilgi tekrar gelirse kimseye haber verilmez. */
    fun setInfo(value: SpeedInfo?) {
        if (value == info) return
        info = value
        // Kapak: hız 4 km/h'den fazla değişince, sınır/GPS değişince ya da 3 sn geçince yenile
        val a = artInfo
        val now = SystemClock.elapsedRealtime()
        if (value == null || a == null || a.limit != value.limit || a.hasFix != value.hasFix || a.over != value.over ||
            (abs(a.speed - value.speed) >= 4 && now - artAt >= 1_500) || (a.speed != value.speed && now - artAt >= 3_000)
        ) { artInfo = value; artAt = now }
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
