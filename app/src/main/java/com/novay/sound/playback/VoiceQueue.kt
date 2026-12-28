package com.novay.sound.playback

import com.novay.sound.data.model.Song
import com.novay.sound.util.TextFold
import com.novay.sound.util.TitleCleaner

/**
 * Sesli komutla istenen şarkının arkasına ne geleceği. "Tarkan'dan Kuzu Kuzu çal" aramasının sonuçları
 * çoğunlukla aynı şarkının başka kayıtlarıdır (remix, canlı, cover); sıraya onlar değil benzer şarkılar girer.
 */
object VoiceQueue {
    private const val LIMIT = 40
    private val split = Regex("[^\\p{L}\\p{N}]+")
    private val brackets = Regex("[(\\[【][^)\\]】]*[)\\]】]")
    private val variant = setOf(
        "remix", "mix", "edit", "cover", "live", "canli", "akustik", "acoustic", "karaoke", "version", "versiyon", "versiyonu",
        "slowed", "reverb", "sped", "speed", "up", "8d", "nightcore", "enstrumantal", "instrumental", "remastered", "remaster",
        "official", "video", "audio", "lyrics", "lyric", "klip", "sozleri", "ft", "feat", "extended", "radio", "original", "orijinal"
    )

    /** Kesme işaretinden sonra kalan ekler: "Tarkan'dan" -> tarkan, dan. */
    private val suffixes = setOf("da", "de", "ta", "te", "dan", "den", "tan", "ten", "in", "un", "nin", "nun", "i", "u", "yi", "yu")

    private fun words(s: String) = TextFold.fold(s).split(split).filter { it.isNotEmpty() }

    /** Şarkı adının asıl kelimeleri: "Kuzu Kuzu (Remix)" -> [kuzu, kuzu]. */
    private fun core(s: Song): List<String> {
        val clean = TitleCleaner.clean(s.title, s.artist).first
        val w = words(clean.replace(brackets, " ")).ifEmpty { words(clean) }
        return w.filter { it !in variant }.ifEmpty { w }
    }

    /** [b], [a]'nın aynısı ya da başka kaydı mı (remix, canlı, başkasının söylediği hali). */
    fun sameSong(a: Song, b: Song): Boolean {
        if (a.id == b.id) return true
        val x = core(a)
        val y = core(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        val at = y.windowed(x.size).indexOf(x)
        if (at < 0) return false
        if (x.size >= 2) return true
        // Tek kelimelik ad ("Aşk") başka şarkıların içinde de geçer: kalan kelimeler sanatçı adı olmalı
        val artist = words(a.artist).toSet() + words(b.artist)
        return y.filterIndexed { i, _ -> i != at }.all { it in artist }
    }

    /** Sadece sanatçı mı söylendi ("tarkan çal")? O zaman o sanatçının şarkıları çalar. */
    fun isArtistOnly(query: String, top: Song): Boolean {
        val said = words(query).filter { it !in suffixes }
        val artist = words(top.artist)
        // "tarkandan", "tarkanı": Türkçe ek en fazla 4 harf
        return said.isNotEmpty() && said.all { q -> artist.any { q == it || (it.length >= 3 && q.startsWith(it) && q.length - it.length <= 4) } }
    }

    /** İstenen şarkı ([found]'un ilki) başta, arkasında birbirinin kopyası olmayan [similar] şarkılar. */
    fun build(found: List<Song>, similar: List<Song>): List<Song> {
        val out = ArrayList<Song>()
        for (s in found.take(1) + similar.ifEmpty { found.drop(1) }) {
            if (out.size >= LIMIT) break
            if (out.none { sameSong(it, s) || sameSong(s, it) }) out += s
        }
        return out
    }
}
