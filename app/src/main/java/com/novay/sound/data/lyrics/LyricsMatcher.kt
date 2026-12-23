package com.novay.sound.data.lyrics

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** LRCLIB adayı. [duration] saniye. */
data class LyricsCandidate(
    val track: String,
    val artist: String,
    val duration: Double?,
    val hasSynced: Boolean,
    val hasPlain: Boolean
)

/**
 * Bulunan sözlerden bu kayda ait olanı seçer. Senkron zamanlar sadece aynı kayıtta tutar:
 * klip girişi, canlı kayıt ya da remix birkaç saniye kaydırır. Bu yüzden önce süreye bakılır.
 */
object LyricsMatcher {
    /** [exact] false ise sözler doğru, zamanlaması bu kayda uymayabilir. */
    data class Choice(val index: Int, val exact: Boolean)

    /** Aynı kaydın farklı kopyalarında süre en fazla bu kadar oynar. */
    const val SAME_RECORDING_SEC = 2.0
    private const val MAX_DIFF_SEC = 30.0

    /** Aynı sürümü anlatan kelimeler bir arada ("canlı" = "live"). */
    private val variants = listOf(
        "remix|mix", "canlı|canli|live|konser", "akustik|acoustic", "karaoke|enstrümantal|instrumental",
        "cover", "sped up|speed up|nightcore", "slowed", "extended"
    ).map { Regex("(?<!\\p{L})(?:$it)(?!\\p{L})") }
    private val marks = Regex("\\p{Mn}+")

    fun choose(title: String, artist: String, durationSec: Long, list: List<LyricsCandidate>): Choice? {
        val hay = norm("$title $artist")
        val titleKey = norm(title)
        val wanted = variantsOf(title)
        val fit = list.withIndex().filter { (_, c) ->
            val t = norm(plainTitle(c.track))
            val a = norm(c.artist.split(',', '&', ';').first().split(Regex("(?i)\\s(?:feat|ft)\\.?\\s")).first())
            val sameArtist = a.isNotEmpty() && (hay.contains(a) || a.contains(norm(artist)) && artist.isNotBlank())
            t.isNotEmpty() && titleKey.contains(t) && sameArtist
        }
        fun diff(c: LyricsCandidate) = if (durationSec <= 0 || c.duration == null) MAX_DIFF_SEC else abs(c.duration - durationSec)
        fun sameVersion(c: LyricsCandidate) = variantsOf(c.track) == wanted
        val synced = fit.filter { it.value.hasSynced }
        synced.filter { sameVersion(it.value) && diff(it.value) <= SAME_RECORDING_SEC }
            .minByOrNull { diff(it.value) }?.let { return Choice(it.index, true) }
        synced.filter { diff(it.value) <= MAX_DIFF_SEC }
            .minWithOrNull(compareBy({ !sameVersion(it.value) }, { diff(it.value) }))?.let { return Choice(it.index, false) }
        return fit.filter { it.value.hasPlain }
            .minWithOrNull(compareBy({ !sameVersion(it.value) }, { diff(it.value) }))?.let { Choice(it.index, false) }
    }

    private fun variantsOf(s: String): Set<Int> {
        val l = s.lowercase(Locale.ROOT)
        return variants.indices.filter { variants[it].containsMatchIn(l) }.toSet()
    }

    private fun plainTitle(s: String) = s.replace(Regex("[(\\[].*?[)\\]]"), "").split(" - ").first()

    private fun norm(s: String): String = Normalizer.normalize(s.lowercase(Locale.ROOT).replace('ı', 'i'), Normalizer.Form.NFD)
        .replace(marks, "").filter { it.isLetterOrDigit() }
}
