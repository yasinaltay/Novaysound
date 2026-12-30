package com.novay.sound.voice

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Dinleme sesleri: yumuşak, çan gibi iki nota. Saf hesap: test edilebilir. */
enum class WakeTone(private vararg val notes: Double) {
    /** Dinliyorum: yükselir. */
    LISTENING(659.3, 987.8),
    /** Anladım: iki kısa, yakın nota. */
    DONE(987.8, 1174.7),
    /** Anlamadım: alçalır. */
    MISSED(523.3, 392.0);

    fun samples(): ShortArray {
        val gap = RATE * 110 / 1000
        val out = FloatArray(gap * (notes.size - 1) + RATE * 300 / 1000)
        notes.forEachIndexed { n, hz ->
            for (i in n * gap until out.size) {
                val t = (i - n * gap) / RATE.toDouble()
                val rise = min(1.0, t / 0.008) // tık sesi olmasın
                out[i] += (rise * exp(-t * 14) * (sin(2 * PI * hz * t) + 0.25 * sin(4 * PI * hz * t))).toFloat()
            }
        }
        val fade = RATE / 50
        for (i in 0 until fade) out[out.size - 1 - i] *= i / fade.toFloat()
        val peak = out.maxOf { kotlin.math.abs(it) }
        return ShortArray(out.size) { (out[it] / peak * VOLUME * 32767).toInt().toShort() }
    }

    companion object {
        const val RATE = 22_050
        private const val VOLUME = 0.45f
    }
}
