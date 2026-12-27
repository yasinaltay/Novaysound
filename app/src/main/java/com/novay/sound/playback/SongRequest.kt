package com.novay.sound.playback

import com.novay.sound.data.model.Song
import com.novay.sound.util.TextFold

/**
 * "Tarkan'dan Kuzu Kuzu çal": istenen tek şarkıyı bulur, ardına aynı şarkının başka kayıtlarını değil
 * benzer şarkıları koyar. Saf mantık: test edilebilir.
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

    /** Yalnız sanatçı adı söylendi ("tarkan"): o zaman sanatçının şarkıları çalınır. */
    fun isArtistOnly(q: String, results: List<Song>): Boolean {
        val f = plain(query(q))
        return f.length >= 2 && results.take(5).count { plain(it.artist) == f } >= 2 && results.take(3).none { core(it.title) == f }
    }

    /** [seed]'den sonra çalınacaklar: aynı şarkının canlı, remix, cover kayıtları ve kendi içindeki kopyalar elenir. */
    fun similar(seed: Song, candidates: List<Song>): List<Song> {
        val seen = HashSet<String>()
        return candidates.filter { it.id != seed.id && !sameSong(seed, it) && seen.add(core(it.title) + "|" + plain(it.artist)) }
    }

    fun sameSong(a: Song, b: Song): Boolean {
        val x = core(a.title); val y = core(b.title)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        // "Tarkan - Kuzu Kuzu" gibi sanatçı adı başlıkta kalmış kayıtlar
        return x.length >= 6 && y.contains(x) && plain(b.title).contains(plain(a.artist)) && plain(a.artist).length >= 3
    }

    private val brackets = Regex("[(\\[{].*?[)\\]}]")
    private val versions = Regex(
        "(?<![\\p{L}])(?:feat|ft)\\.?\\s.*$|(?<![\\p{L}])(?:remix|mix|live|canlı|akustik|acoustic|cover|remastered|remaster|version|versiyon|" +
            "official|video|klip|audio|lyrics?|sözleri|karaoke|enstrümantal|instrumental|slowed|reverb|sped up|konser)(?![\\p{L}])", RegexOption.IGNORE_CASE
    )

    /** Şarkı adının özü: "Kuzu Kuzu (Remix)" ve "KUZU-KUZU - Live" -> "kuzukuzu". */
    fun core(title: String): String = plain(title.replace(brackets, " ").replace(versions, " ")).ifEmpty { plain(title) }

    private fun plain(s: String) = TextFold.fold(s).filter { it.isLetterOrDigit() }

    /** Söylenen her kelime metinde bir kelimenin başında geçiyor mu? */
    private fun has(text: String, said: String): Boolean {
        val words = TextFold.fold(text).split(Regex("[^\\p{L}\\p{N}]+"))
        val want = TextFold.fold(said).split(' ').filter { it.isNotBlank() }
        return want.isNotEmpty() && want.all { w -> words.any { it.startsWith(w) } }
    }
}
