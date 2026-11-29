package com.novay.sound.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.novay.sound.data.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Oynatma servisinden çağrılır; ekranda widget yoksa hiçbir şey yapmaz. */
@Singleton
class WidgetUpdater @Inject constructor(@ApplicationContext private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var lastArtUrl: String? = null

    /** [upcoming]: sıradaki şarkılar (oynatıcıdaki gerçek sıra numarasıyla), büyük widget için. */
    fun update(song: Song?, playing: Boolean, upcoming: List<Pair<Int, Song>> = emptyList()) {
        job?.cancel()
        job = scope.launch {
            runCatching {
                val manager = GlanceAppWidgetManager(context)
                val widgets = listOf(NovayWidget::class.java, NovayWidgetLarge::class.java, NovayWidgetClear::class.java)
                    .associateWith { manager.getGlanceIds(it) }
                if (widgets.values.all { it.isEmpty() }) return@launch
                val artFile = File(context.filesDir, "widget_art.png")
                val url = com.novay.sound.util.ArtworkUrls.best(song?.thumbnailUrl, large = false)
                if (url != null && url != lastArtUrl) {
                    val req = ImageRequest.Builder(context).data(url).size(256).allowHardware(false).build()
                    (context.imageLoader.execute(req) as? SuccessResult)?.image?.toBitmap()?.let { bmp ->
                        artFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
                        lastArtUrl = url
                    }
                }
                val queueText = upcoming.take(6).joinToString("\n") { (i, s) ->
                    "$i\t${s.title.replace('\t', ' ')}\t${s.artist.replace('\t', ' ')}"
                }
                widgets.forEach { (cls, ids) -> ids.forEach { id ->
                    updateAppWidgetState(context, id) { p ->
                        p[WidgetKeys.QUEUE] = queueText
                        p[WidgetKeys.TITLE] = song?.title ?: "Novay Sound"
                        p[WidgetKeys.ARTIST] = song?.artist ?: "Çalmak için dokun"
                        p[WidgetKeys.PLAYING] = playing
                        if (song != null && artFile.exists()) p[WidgetKeys.ART] = artFile.absolutePath else p.remove(WidgetKeys.ART)
                    }
                    when (cls) {
                        NovayWidgetLarge::class.java -> NovayWidgetLarge().update(context, id)
                        NovayWidgetClear::class.java -> NovayWidgetClear().update(context, id)
                        else -> NovayWidget().update(context, id)
                    }
                } }
            }
        }
    }
}
