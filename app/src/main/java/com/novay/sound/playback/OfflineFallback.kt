package com.novay.sound.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.novay.sound.util.CrashLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * İnternet gidince indirilmiş / önbellekte tam olan şarkılara geçer.
 * İnternet geri gelince, çalan şarkı bitince eski sıraya kaldığı yerden döner.
 */
@Singleton
class OfflineFallback @Inject constructor(
    @ApplicationContext context: Context,
    private val tree: LibraryTree
) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private data class Backup(val items: List<MediaItem>, val index: Int, val positionMs: Long)
    @Volatile private var backup: Backup? = null
    @Volatile private var networkBack = false
    private var callback: ConnectivityManager.NetworkCallback? = null

    val active: Boolean get() = backup != null

    fun isOnline(): Boolean = runCatching {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(true)

    /** true: indirilenlere geçildi. */
    suspend fun switchToOffline(player: Player): Boolean {
        if (backup != null) return false
        val songs = tree.songsOf(LibraryTree.OFFLINE)
        if (songs.isEmpty()) return false
        backup = Backup(
            items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) },
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition
        )
        networkBack = false
        watchNetwork()
        CrashLogger.log("İnternet yok: indirilenlere geçildi (${songs.size} şarkı)", Exception("çevrimdışı mod"))
        player.setMediaItems(songs.shuffled().map { it.toMediaItem() })
        player.prepare()
        player.play()
        return true
    }

    /** Çevrimdışı moddayken bir şarkı bitti: internet geldiyse eski sıraya dön. */
    fun onSongFinished(player: Player) {
        val b = backup ?: return
        if (!networkBack) return
        backup = null
        stopWatching()
        Handler(player.applicationLooper).post {
            if (b.items.isEmpty()) return@post
            player.setMediaItems(b.items, b.index.coerceIn(0, b.items.lastIndex), b.positionMs.takeIf { it > 0 } ?: C.TIME_UNSET)
            player.prepare()
            player.play()
            CrashLogger.log("İnternet geldi: eski sıraya dönüldü", Exception("çevrimiçi mod"))
        }
    }

    /** Kullanıcı başka bir şey çalmaya başladı: geri dönüşü iptal et. */
    fun reset() { backup = null; stopWatching() }

    private fun watchNetwork() {
        stopWatching()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) networkBack = true
            }
            override fun onLost(network: Network) { networkBack = isOnline() }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb); callback = cb }
    }

    private fun stopWatching() {
        callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        callback = null
    }
}
