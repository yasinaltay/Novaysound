package com.novay.sound.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.SimpleCache
import com.novay.sound.data.model.Song
import com.novay.sound.di.DownloadCache
import com.novay.sound.di.PlaybackCache
import com.novay.sound.util.CrashLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tünel modu: sıradaki birkaç şarkıyı önceden tamamen önbelleğe indirir.
 * İnternet kısa süre kopsa da (tünel, çekmeyen yer) müzik kesilmez.
 */
@OptIn(UnstableApi::class)
@Singleton
class Prefetcher @Inject constructor(
    private val sources: AudioDataSourceFactory,
    @PlaybackCache private val cache: SimpleCache,
    @DownloadCache private val downloadCache: SimpleCache
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** Kaç şarkı internetsiz çalmaya hazır (önbellekte tam ya da indirilmiş). */
    private val _ready = MutableStateFlow(0)
    val ready = _ready.asStateFlow()

    fun isReady(id: String) = downloadCache.isFullyCached(id) || cache.isFullyCached(id)

    fun prefetch(next: List<Song>) {
        job?.cancel()
        val songs = next.filter { !it.isRadio && !it.isLocal }
        _ready.value = songs.count { isReady(it.id) }
        job = scope.launch {
            for (s in songs) {
                if (isReady(s.id)) continue
                runCatching { download(s.id) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; CrashLogger.log("Önden indirme başarısız (${s.title})", it) }
                _ready.value = songs.count { isReady(it.id) }
            }
        }
    }

    /** Oynatıcının kullandığı zinciri sonuna kadar okumak, şarkıyı önbelleğe yazar. */
    private suspend fun download(id: String) {
        val ds = sources.create().createDataSource()
        try {
            ds.open(DataSpec.Builder().setUri(Uri.parse("https://youtu.be/$id")).setKey(id).build())
            val buf = ByteArray(64 * 1024)
            while (true) {
                kotlin.coroutines.coroutineContext.ensureActive()
                if (ds.read(buf, 0, buf.size) == C.RESULT_END_OF_INPUT) break
            }
        } finally {
            runCatching { ds.close() }
        }
    }

    fun cancel() { job?.cancel() }
}
