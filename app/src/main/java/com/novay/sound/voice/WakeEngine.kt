package com.novay.sound.voice

import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.Closeable
import java.io.File
import kotlin.math.sqrt

/**
 * Mikrofondan gelen sesi (16 kHz, tek kanal) dinler. Ses telefonda işlenir, saklanmaz ve gönderilmez.
 * Mikrofondan bağımsızdır: test ses dosyasıyla da çalıştırılabilir. Tek iş parçacığından kullanılmalı.
 */
class WakeEngine(modelDir: File) : Closeable {
    sealed interface Event {
        /** "Hey Novay" duyuldu, komut bekleniyor: müzik kısılmalı. */
        data object Woke : Event
        data class Command(val action: VoiceAction) : Event
        /** Uyanmıştı ama komut gelmedi ya da anlaşılmadı. */
        data object Slept : Event
    }

    private val model = Model(modelDir.path)
    private val rec = Recognizer(model, SAMPLE_RATE.toFloat())
    private var awake = false
    /** Söz tek başına söylendi: sıradaki cümle doğrudan komuttur. */
    private var expectCommand = false
    private var awakeSamples = 0L
    private var quietSamples = 0L
    private val before = ArrayDeque<ShortArray>()

    fun feed(samples: ShortArray, count: Int): List<Event> {
        val out = ArrayList<Event>(2)
        // Ortam sessizken tanıma çalışmaz: pil harcamasın. Sözün başı kaçmasın diye son 0,4 sn saklanır.
        if (rms(samples, count) < SILENCE) quietSamples += count else quietSamples = 0
        if (!awake && quietSamples > SAMPLE_RATE * 2) {
            if (before.isEmpty()) rec.reset()
            before.addLast(samples.copyOf(count))
            while (before.size > 4) before.removeFirst()
            return out
        }
        while (before.isNotEmpty()) before.removeFirst().let { rec.acceptWaveForm(it, it.size) }

        if (awake) awakeSamples += count
        if (rec.acceptWaveForm(samples, count)) {
            handle(JSONObject(rec.result).optString("text"), out)
        } else if (!awake) {
            val partial = JSONObject(rec.partialResult).optString("partial")
            if (WakePhrase.find(partial)?.sure == true) wake(out)
        }
        // Müzik sürerken cümle sonu bulunamayabilir: en fazla 7 sn bekle
        if (awake && awakeSamples > SAMPLE_RATE * MAX_AWAKE_SEC) {
            handle(JSONObject(rec.finalResult).optString("text"), out)
            if (awake) sleep(out)
        }
        return out
    }

    private fun handle(text: String, out: MutableList<Event>) {
        if (text.isBlank()) return
        val wake = WakePhrase.find(text)
        val action = when {
            wake != null -> VoiceAction.parse(wake.command, wake.sure || awake)
            expectCommand -> VoiceAction.parse(text, sure = true)
            else -> null
        }
        when {
            action != null -> { awake = false; expectCommand = false; out += Event.Command(action) }
            wake != null && (wake.sure || awake) -> { wake(out); expectCommand = true; awakeSamples = 0 }
            awake -> sleep(out)
        }
    }

    private fun wake(out: MutableList<Event>) {
        if (awake) return
        awake = true
        awakeSamples = 0
        out += Event.Woke
    }

    private fun sleep(out: MutableList<Event>) {
        awake = false
        expectCommand = false
        out += Event.Slept
    }

    private fun rms(s: ShortArray, n: Int): Double {
        if (n == 0) return 0.0
        var sum = 0.0
        for (i in 0 until n) sum += s[i].toDouble() * s[i]
        return sqrt(sum / n)
    }

    override fun close() { rec.close(); model.close() }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val SILENCE = 60.0
        private const val MAX_AWAKE_SEC = 7
    }
}
