package com.novay.sound.voice

import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.Closeable
import java.io.File
import kotlin.math.sqrt

/**
 * Mikrofondan gelen sesi (16 kHz, tek kanal) dinler. Ses telefonda işlenir, saklanmaz ve gönderilmez.
 * Sürekli çalışan hafif tanıma yalnız uyandırma sözünü arar; şüphelenince son saniyeler serbest tanımayla
 * doğrulanır ([WakePhrase]). Mikrofondan bağımsızdır: test ses dosyasıyla çalıştırır. Tek iş parçacığından kullanılmalı.
 */
class WakeEngine(modelDir: File) : Closeable {
    sealed interface Event {
        /** Uyandırma sözüne benzer bir şey duyuldu: cümlenin sonu anlaşılsın diye müzik kısılmalı. */
        data object Checking : Event
        /** Söz tek başına söylendi, komut bekleniyor. */
        data object Woke : Event
        data class Command(val action: VoiceAction) : Event
        /** Bitti; [wasAwake]: komut bekleniyordu ama gelmedi ya da anlaşılmadı. */
        data class Slept(val wasAwake: Boolean) : Event
    }

    private enum class Mode { IDLE, CHECKING, AWAKE }

    private val model = Model(modelDir.path)
    private val light = Recognizer(model, SAMPLE_RATE.toFloat(), WakePhrase.GRAMMAR)
    private val full = Recognizer(model, SAMPLE_RATE.toFloat())
    private var mode = Mode.IDLE
    private var modeSamples = 0L
    private var quietSamples = 0L
    private var suspectText = ""
    /** Son [KEEP] parça: şüphelenince sözün başı da yazıya dökülsün. */
    private val recent = ArrayDeque<ShortArray>()

    fun feed(samples: ShortArray, count: Int): List<Event> {
        if (count <= 0) return emptyList()
        val out = ArrayList<Event>(2)
        if (mode == Mode.IDLE) listen(samples, count, out) else follow(samples, count, out)
        return out
    }

    private fun listen(samples: ShortArray, count: Int, out: MutableList<Event>) {
        recent.addLast(samples.copyOf(count))
        while (recent.size > KEEP) recent.removeFirst()
        // Ortam sessizken tanıma durur: pil harcamasın
        if (rms(samples, count) < SILENCE) quietSamples += count else quietSamples = 0
        if (quietSamples > SAMPLE_RATE * 2) return

        val text = if (light.acceptWaveForm(samples, count)) text(light.result, "text") else text(light.partialResult, "partial")
        if (!WakePhrase.suspicious(text)) return
        suspectText = text
        light.reset()
        full.reset()
        mode = Mode.CHECKING
        modeSamples = 0
        out += Event.Checking
        val replay = recent.toList()
        recent.clear()
        replay.forEach { if (mode == Mode.CHECKING) follow(it, it.size, out, live = false) }
    }

    private fun follow(samples: ShortArray, count: Int, out: MutableList<Event>, live: Boolean = true) {
        if (live) modeSamples += count
        if (full.acceptWaveForm(samples, count)) handle(text(full.result, "text"), out, live)
        // Müzik sürerken cümle sonu bulunamayabilir: sonsuza kadar bekleme
        if (mode != Mode.IDLE && modeSamples > SAMPLE_RATE * MAX_SEC) {
            handle(text(full.finalResult, "text"), out, live)
            if (mode != Mode.IDLE) sleep(out)
        }
    }

    private fun handle(text: String, out: MutableList<Event>, live: Boolean) {
        if (text.isBlank()) return
        when (val r = WakePhrase.decide(text, suspectText)) {
            is WakePhrase.Result.Do -> { reset(); out += Event.Command(r.action) }
            WakePhrase.Result.Wait -> { if (mode != Mode.AWAKE) out += Event.Woke; mode = Mode.AWAKE; modeSamples = 0 }
            WakePhrase.Result.Ignore -> {
                val action = if (mode == Mode.AWAKE) VoiceAction.parse(text, sure = true) else null
                when {
                    action != null -> { reset(); out += Event.Command(action) }
                    // Sözden hemen önce biten başka bir cümle olabilir: asıl cümleyi bekle
                    mode == Mode.CHECKING && (!live || modeSamples < SAMPLE_RATE / 2) -> {}
                    mode == Mode.CHECKING -> sleep(out)
                }
            }
        }
    }

    private fun sleep(out: MutableList<Event>) {
        out += Event.Slept(mode == Mode.AWAKE)
        reset()
    }

    private fun reset() {
        mode = Mode.IDLE
        quietSamples = 0
        recent.clear()
        light.reset()
    }

    private fun text(json: String, key: String) = JSONObject(json).optString(key)

    private fun rms(s: ShortArray, n: Int): Double {
        var sum = 0.0
        for (i in 0 until n) sum += s[i].toDouble() * s[i]
        return sqrt(sum / n)
    }

    override fun close() { light.close(); full.close(); model.close() }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val SILENCE = 60.0
        private const val MAX_SEC = 7
        private const val KEEP = 18 // 1,8 sn
    }
}
