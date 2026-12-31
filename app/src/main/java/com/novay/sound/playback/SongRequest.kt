package com.novay.sound.playback

import com.novay.sound.data.model.Song
import com.novay.sound.util.JunkFilter
import com.novay.sound.util.TextFold

/**
 * "Tarkan'dan Kuzu Kuzu çal": arama sonuçları içinden istenen şarkıyı bulur. Arkasına ne geleceğini
 * [VoiceQueue] seçer. Saf mantık: test edilebilir.
 */
object SongRequest {
    private val songWord = Regex("\\s+(?:(?:adlı|isimli)\\s+)?(?:şarkısını|şarkısı|şarkıyı|parçasını|parçası|parçayı)$")
    private val fromApostrophe = Regex("^(.+?)['’](?:dan|den|tan|ten|ın|in|un|ün|nın|nin|nun|nün)\\s+(.+)$")
    private val fromPlain = Regex("^(.+?)(?:dan|den|tan|ten|nın|nin|nun|nün|ın|in|un|ün)\\s+(.+)$")

    /** Sondaki "şarkısını" gibi sözler atılmış arama metni. */
    fun query(q: String): String = q.replace(songWord, "").trim().ifEmpty { q }

    /**
     * "tarkandan kuzu" -> (tarkan, kuzu). Kesme işareti yoksa ek yalnız tahmindir ("candan erçetin" bir addır):
     * [pick] bunu ancak sonuçlarda o sanatçı varsa kullanır.
     */
    fun split(q: String): List<Pair<String, String>> {
        val s = query(q)
        fromApostrophe.find(s)?.let { return listOf(it.groupValues[1].trim() to it.groupValues[2].trim()) }
        val words = s.split(' ').filter { it.isNotBlank() }
        // Ek, sanatçı adının son kelimesindedir: "sezen aksudan gülümse"
        return (1 until words.size).mapNotNull { n ->
            fromPlain.find(words.take(n).joinToString(" ") + " " + words.drop(n).joinToString(" "))
                ?.takeIf { it.groupValues[1].split(' ').size == n && it.groupValues[1].length >= 3 }
                ?.let { it.groupValues[1].trim() to it.groupValues[2].trim() }
        }.distinct()
    }

    /** Sonuçlar içinden istenen şarkı: söylenen sanatçıya ve ada uyan, yoksa ada uyan, yoksa ilk sonuç. */
    fun pick(q: String, results: List<Song>): Song? {
        for ((artist, title) in split(q)) {
            results.firstOrNull { has(it.artist, artist) && has(it.title, title) }?.let { return it }
        }
        return results.firstOrNull()
    }

    /** [seed]'den sonra çalınacaklar: aynı şarkının başka kayıtları ve kopyalar elenir. */
    fun similar(seed: Song, candidates: List<Song>): List<Song> = VoiceQueue.build(listOf(seed), candidates).drop(1)

    /** Çalınamayan [song]'un yerine geçecek kayıt: aynı ad, aynı sanatçı, yakın süre; remix ve canlı kayıt değil. */
    fun replacement(song: Song, results: List<Song>): Song? = results.firstOrNull { r ->
        r.id != song.id && VoiceQueue.sameSong(song, r) &&
            (song.artist.isBlank() || TextFold.fold(song.artist).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }
                .let { names -> names.isEmpty() || names.any { has(r.artist, it) || has(r.title, it) } }) &&
            (song.durationSec <= 0 || r.durationSec <= 0 || kotlin.math.abs(song.durationSec - r.durationSec) <= 20) &&
            (JunkFilter.isJunk(song.title) || !JunkFilter.isJunk(r.title))
    }

    /** Söylenen her kelime metinde bir kelimenin başında geçiyor mu? */
    private fun has(text: String, said: String): Boolean {
        val words = TextFold.fold(text).split(Regex("[^\\p{L}\\p{N}]+"))
        val want = TextFold.fold(said).split(' ').filter { it.isNotBlank() }
        return want.isNotEmpty() && want.all { w -> words.any { it.startsWith(w) } }
    }
}
