package com.novay.sound.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.novay.sound.data.settings.WakeReply
import com.novay.sound.util.CrashLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Sesli komutun cevabı: iki notalı ses, telefonun Türkçe sesi ya da sessizlik. Ana iş parçacığından kullanılır. */
class WakeVoice(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var last = 0
    private var closed = false

    var reply = WakeReply.SOUND
        set(value) { field = value; if (value == WakeReply.SPEECH) prepare() }

    /** Seçilen konuşmacı; boşsa en doğalı. */
    var speaker = ""

    private var known = emptyList<SpeechVoice>()
    private val _speakers = MutableStateFlow(emptyList<String>())
    /** Seçilebilecek konuşmacılar; konuşma motoru hazır olunca dolar. */
    val speakers = _speakers.asStateFlow()

    fun listening() = answer(WakeTone.LISTENING, "Efendim?")
    fun done(text: String) = answer(WakeTone.DONE, text)
    fun missed() = answer(WakeTone.MISSED, "Anlayamadım")

    private fun answer(tone: WakeTone, text: String) {
        when (reply) {
            WakeReply.SILENT -> {}
            WakeReply.SOUND -> play(tone)
            // Telefonda Türkçe ses yoksa ya da daha hazır değilse: ses
            WakeReply.SPEECH -> if (!speak(text)) play(tone)
        }
    }

    private fun prepare() {
        if (tts != null || closed) return
        tts = runCatching {
            TextToSpeech(context.applicationContext) { status ->
                main.post {
                    val t = tts ?: return@post
                    ready = status == TextToSpeech.SUCCESS &&
                        runCatching { t.setLanguage(Locale("tr", "TR")) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
                    if (ready) runCatching {
                        t.setAudioAttributes(attributes(AudioAttributes.CONTENT_TYPE_SPEECH))
                        known = t.voices.orEmpty()
                            .filter { it.locale.language == "tr" && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
                            .map { SpeechVoice(it.name, it.quality, it.isNetworkConnectionRequired) }
                        _speakers.value = WakeSpeakers.list(known)
                        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(id: String?) {}
                            override fun onDone(id: String?) = finished(id)
                            @Deprecated("Deprecated in Java") override fun onError(id: String?) = failed(id)
                            override fun onError(id: String?, code: Int) = failed(id)
                        })
                    }
                }
            }
        }.onFailure { CrashLogger.log("Konuşma sesi açılamadı", it) }.getOrNull()
    }

    private var said = ""
    private var saidOnline = false

    private fun internet(): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }.getOrDefault(false)

    private fun speak(text: String, online: Boolean = internet()): Boolean {
        val t = tts?.takeIf { ready } ?: return false
        val v = WakeSpeakers.pick(known, speaker, online)
        if (v != null) runCatching { t.voices.firstOrNull { it.name == v.name }?.let { t.voice = it } }
        said = text
        saidOnline = v?.online == true
        val id = ++last
        _speaking.value = true
        // Bitti haberi gelmezse mikrofon sağır kalmasın
        main.postDelayed({ finished(id.toString()) }, MAX_MS)
        val ok = runCatching { t.speak(text, TextToSpeech.QUEUE_FLUSH, null, id.toString()) == TextToSpeech.SUCCESS }.getOrDefault(false)
        if (!ok) _speaking.value = false
        return ok
    }

    /** İnternetten ses gelmediyse aynı sözü telefondaki sesle söyle. */
    private fun failed(id: String?) {
        main.post {
            if (closed || id != last.toString()) return@post
            if (!saidOnline || !speak(said, online = false)) _speaking.value = false
        }
    }

    private fun finished(id: String?) { main.post { if (!closed && id == last.toString()) _speaking.value = false } }

    private fun play(tone: WakeTone) {
        runCatching {
            val s = tone.samples()
            val track = AudioTrack.Builder()
                .setAudioAttributes(attributes(AudioAttributes.CONTENT_TYPE_SONIFICATION))
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(WakeTone.RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(s.size * 2).build()
            track.write(s, 0, s.size)
            track.play()
            main.postDelayed({ runCatching { track.release() } }, s.size * 1000L / WakeTone.RATE + 400)
        }.onFailure { CrashLogger.log("Dinleme sesi çalınamadı", it) }
    }

    private fun attributes(type: Int) = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(type).build()

    fun close() {
        closed = true
        _speaking.value = false
        runCatching { tts?.shutdown() }
        tts = null
    }

    companion object {
        private const val MAX_MS = 6_000L
        private val _speaking = MutableStateFlow(false)
        /** Uygulama konuşuyor: müzik kısılır, mikrofon kendi sesimizi komut sanmasın diye beklenir. */
        val speaking = _speaking.asStateFlow()
    }
}
