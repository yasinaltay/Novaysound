package com.novay.sound.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Yalnız "Hey Müzik" ve "Hey Novay" için eğitilmiş küçük ağ. Girdi: son 16 ses özeti (her biri 96 sayı, 80 ms arayla),
 * çıktı: iki sözün olasılığı. Ağırlıklar assets/wake/model.bin (küçük uçlu float32: ağırlık, sapma sırasıyla).
 */
class WakeNet(bytes: ByteArray) {
    private val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
    private fun take(n: Int) = FloatArray(n).also { b.get(it) }
    private val w1 = take(IN * H); private val b1 = take(H); private val g1 = take(H); private val o1 = take(H)
    private val w2 = take(H * H); private val b2 = take(H); private val g2 = take(H); private val o2 = take(H)
    private val w3 = take(H * 2); private val b3 = take(2)

    /** [x]: 16 x 96, en eski başta. Sonuç: müzik, novay (0-1). */
    fun score(x: FloatArray): FloatArray {
        val a = norm(dense(x, w1, b1), g1, o1)
        val c = norm(dense(a, w2, b2), g2, o2)
        return dense(c, w3, b3).also { for (i in it.indices) it[i] = 1f / (1f + exp(-it[i])) }
    }

    private fun dense(x: FloatArray, w: FloatArray, bias: FloatArray) = FloatArray(bias.size) { r ->
        var s = bias[r]; val at = r * x.size
        for (i in x.indices) s += w[at + i] * x[i]
        s
    }

    /** Katman dengeleme (LayerNorm) ve ReLU. */
    private fun norm(x: FloatArray, g: FloatArray, o: FloatArray): FloatArray {
        val mean = x.average().toFloat()
        var v = 0f
        for (e in x) v += (e - mean) * (e - mean)
        val sd = sqrt(v / x.size + 1e-5f)
        return FloatArray(x.size) { maxOf(0f, (x[it] - mean) / sd * g[it] + o[it]) }
    }

    companion object { const val IN = 1536; const val H = 96 }
}

enum class WakeHit(val text: String) { MUZIK("hey müzik"), NOVAY("hey no vay") }

/** Ses parçalarını sırayla alır; uyandırma sözü duyulunca hangisi olduğunu söyler. */
interface WakeDetector : java.io.Closeable {
    fun feed(samples: ShortArray, count: Int): WakeHit?
    fun reset()
}

/**
 * openWakeWord'ün (Apache-2.0) ses özeti modelleri üzerinde [WakeNet]. [mel]: 1760 örnek -> 8 x 32,
 * [embed]: 76 x 32 -> 96. Modeller dışarıdan verilir: bilgisayarda da denenebilir.
 */
class NetWakeDetector(
    private val mel: (FloatArray) -> FloatArray,
    private val embed: (FloatArray) -> FloatArray,
    private val net: WakeNet,
    private val threshold: Float,
    private val onClose: () -> Unit = {}
) : WakeDetector {
    private val audio = FloatArray(STEP + BACK)
    private var filled = 0
    private val mels = FloatArray(76 * 32)
    private val past = FloatArray(WakeNet.IN)
    private var steps = 0
    /** Aynı söz iki kez sayılmasın. */
    private var pause = 0
    @Volatile var lastScore = 0f
        private set

    override fun feed(samples: ShortArray, count: Int): WakeHit? {
        var hit: WakeHit? = null
        var i = 0
        while (i < count) {
            val n = minOf(count - i, STEP - filled)
            for (k in 0 until n) audio[BACK + filled + k] = samples[i + k].toFloat()
            filled += n; i += n
            if (filled == STEP) {
                step()?.let { hit = it }
                audio.copyInto(audio, 0, STEP, STEP + BACK)
                filled = 0
            }
        }
        return hit
    }

    private fun step(): WakeHit? {
        val m = mel(audio)
        mels.copyInto(mels, 0, 8 * 32)
        for (k in 0 until 8 * 32) mels[68 * 32 + k] = m[k] / 10f + 2f
        past.copyInto(past, 0, 96)
        embed(mels).copyInto(past, WakeNet.IN - 96)
        if (++steps < WARM) return null
        if (pause > 0) { pause--; return null }
        val s = net.score(past)
        lastScore = maxOf(s[0], s[1])
        if (lastScore < threshold) return null
        pause = PAUSE
        return if (s[0] >= s[1]) WakeHit.MUZIK else WakeHit.NOVAY
    }

    override fun reset() { pause = 0 }
    override fun close() = onClose()

    companion object {
        private const val STEP = 1_280 // 80 ms
        private const val BACK = 480
        private const val WARM = 25
        private const val PAUSE = 12
    }
}
