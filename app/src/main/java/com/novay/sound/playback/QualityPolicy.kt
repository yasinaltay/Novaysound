package com.novay.sound.playback

import android.content.Context
import android.net.ConnectivityManager
import com.novay.sound.data.settings.AudioQuality
import com.novay.sound.data.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Oynatma anında hangi kalitede akış isteneceğine karar verir (veri dostu). */
@Singleton
class QualityPolicy @Inject constructor(
    @ApplicationContext private val context: Context,
    settings: SettingsRepository
) {
    @Volatile private var mode = AudioQuality.HIGH

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            settings.settings.collect { mode = it.audioQuality }
        }
    }

    /** Mobil veride sinyal zayıfsa (tahmini hız ~1,5 Mbit/sn altı) düşük kalite iste: takılma olmasın. */
    fun weakSignal(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) &&
            caps.linkDownstreamBandwidthKbps in 1 until 1_500
    }.getOrDefault(false)

    fun preferLow(): Boolean = weakSignal() || when (mode) {
        AudioQuality.HIGH -> false
        AudioQuality.LOW -> true
        AudioQuality.AUTO -> runCatching {
            (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
        }.getOrDefault(false)
    }
}
