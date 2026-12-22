package com.novay.sound.playback

import com.novay.sound.data.smart.Mood
import java.util.Locale

/**
 * Sesli komut ayrıştırma (Android Auto / Google Asistan). Saf mantık: test edilebilir.
 * Not: Android'in regex motoru (ICU) "(?U)" bayrağını desteklemiyor (çöküyor). Kelime sınırı ve
 * harf sınıfı bu yüzden \p{L} ile elle yazılıyor; Türkçe harfler (ş, ı, ğ, ü, ö, ç) hem telefonda
 * hem JVM testlerinde aynı çalışır.
 */
object VoiceCommand {
    private val tr = Locale.forLanguageTag("tr")
    private const val W = "[\\p{L}\\p{N}_]"          // kelime harfi
    private const val B0 = "(?<![\\p{L}\\p{N}_])"      // kelime başı
    private const val B1 = "(?![\\p{L}\\p{N}_])"       // kelime sonu
    /** Türkçe ek (ler, lerden, sü, leri...): "rap" "rapler"i tanısın ama "Raphael"i tanımasın. */
    const val SUFFIX = "(?:s[ıiuü])?(?:l[ae]r)?(?:[ıiuü]m?n?[ıiuü]?)?(?:d[ae]n?|n?[ae]|y[ıiuü]|n[ıiuü]n)?$B1"
    private val filler = Regex("$B0(?:çal|oynat|aç|dinle|başlat|novay|sound|novaysound|da|de|lütfen)$B1|['’](?:da|de|ta|te)$B1")
    private val spaces = Regex("\\s+")
    private val radioWord = Regex("$B0(?:radyo|radyosu|radio|fm)$B1")
    private val stationWord = Regex("$B0(?:radyosu|radyo)$B1")
    private val genericWords = Regex("$B0(?:şarkı$W*|müzi$W*|liste$W*|karışık|türkçe)$B1")

    private val moodWords = mapOf(
        Mood.TURKU to "türkü|halk$B1|bağlama", Mood.KARADENIZ to "karadeniz|horon|kemençe",
        Mood.SPORT to "spor|antrenman|koşu", Mood.FOCUS to "odak|çalışma|ders$B1|dersler|lofi",
        Mood.ROAD to "yol|yolculuk|araba", Mood.CALM to "sakin|sakinleştirici|rahat|rahatlatıcı", Mood.PARTY to "parti|eğlence|eğlenceli|hareketli",
        Mood.ROMANTIC to "romantik|aşk", Mood.SAD to "hüzün|hüzünlü|duygusal|acıklı", Mood.RAP to "rap|hip hop"
    ).mapValues { (_, w) -> Regex("^(?:$w)$SUFFIX$") }

    fun normalize(query: String): String =
        query.lowercase(tr).replace(filler, " ").replace(spaces, " ").trim()

    fun isFavorites(q: String) = q.isBlank() || Regex("favori|beğendi").containsMatchIn(q)
    fun isOffline(q: String) = Regex("indirilen|çevrimdışı|offline").containsMatchIn(q)
    fun isResume(q: String) = Regex("^(kaldığım yerden)?\\s*(devam( et)?)?$").matches(q) && q.isNotBlank() ||
        q.contains("kaldığım yer")

    /** Sadece "türkü", "türküler", "karadeniz şarkıları" gibi komutlar; "aşk olsun" gibi şarkı adları aramaya gider. */
    fun mood(q: String): Mood? {
        val stripped = q.replace(genericWords, " ").replace(spaces, " ").trim()
        if (stripped.isEmpty()) return null
        return moodWords.entries.firstOrNull { (_, r) -> r.matches(stripped) }?.key
    }

    private val artistSongs = Regex("^(.+?)(?:['’]$W+)?\\s+(?:şarkı|parça)$W*$")
    private val genitive = Regex("(n?[ıiuü]n)$")

    /**
     * "tarkan'ın şarkılarını" / "müslüm gürses şarkıları" -> sanatçı adı adayları
     * (kesme işaretsiz "tarkanın" için ek atılmış hali de denenir). Şarkı adı ise null.
     */
    fun artist(q: String): List<String>? {
        val name = artistSongs.find(q)?.groupValues?.get(1)?.trim()?.takeIf { it.length >= 2 } ?: return null
        val bare = name.replace(genitive, "").trim()
        return listOf(name, bare).filter { it.length >= 2 }.distinct()
    }

    fun isRadio(q: String) = radioWord.containsMatchIn(q)
    /** "trt fm radyosu" -> "trt fm" (istasyon araması için). */
    fun stationQuery(q: String) = q.replace(stationWord, " ").replace(spaces, " ").trim().ifEmpty { q }
    /** "tarkan radyosu" -> "tarkan" (sanatçı/şarkı radyosu için). */
    fun seedQuery(q: String) = q.replace(radioWord, " ").replace(spaces, " ").trim()
}
