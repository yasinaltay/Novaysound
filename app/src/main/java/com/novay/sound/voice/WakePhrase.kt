package com.novay.sound.voice

import com.novay.sound.util.TextFold

/**
 * "Hey Novay" yakalama. Türkçe ses modeli "Novay" kelimesini bilmiyor, duyduğunu bildiği kelimelerle
 * yazıyor: "hey no vay", "hey no bay", "hey nur olay", "zeyno may"… Bu yüzden yazı değil, ses benzerliği aranır.
 * Saf mantık: test edilebilir.
 */
object WakePhrase {
    /** [command]: sözden sonra söylenenler. [sure]: benzerlik yüksek; değilse yalnız bilinen bir komut varsa uyanılır. */
    data class Match(val command: String, val sure: Boolean)

    private const val TARGET = "heynovay"
    private val heads = setOf("hey", "ey", "zeyno", "zeynom", "ney", "neyin", "hayno")

    fun find(text: String): Match? {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty() || TextFold.fold(words[0]) !in heads) return null
        // Söz 1-4 kelimeye dağılmış olabilir: en yakın bölünme
        val best = (1..minOf(4, words.size)).map { n -> n to distance(words.take(n).joinToString("")) }
            .minWith(compareBy({ it.second }, { -it.first }))
        val rest = words.drop(best.first).joinToString(" ")
        return when {
            best.second <= SURE -> Match(rest, true)
            best.second <= MAYBE -> Match(rest, false)
            else -> null
        }
    }

    const val SURE = 1.6f
    const val MAYBE = 3.1f

    private fun distance(heard: String): Float = distance(TextFold.fold(heard).filter { it.isLetter() }, TARGET)

    /** Harf değişimi maliyeti: ağızda yakın çıkan sesler (v-b-m, o-u-a…) daha ucuz. */
    internal fun distance(a: String, b: String): Float {
        var prev = FloatArray(b.length + 1) { it.toFloat() }
        for (i in 1..a.length) {
            val cur = FloatArray(b.length + 1)
            cur[0] = i.toFloat()
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1f, cur[j - 1] + 1f, prev[j - 1] + cost(a[i - 1], b[j - 1]))
            }
            prev = cur
        }
        return prev[b.length]
    }

    private val near = listOf("vbmwf", "oua", "ei", "hz", "yi")
    private fun cost(x: Char, y: Char) = when {
        x == y -> 0f
        near.any { x in it && y in it } -> 0.4f
        else -> 1f
    }
}
