package com.novay.sound.playback

import com.novay.sound.data.smart.Mood
import java.util.Locale

/**
 * Sesli komut ayrıştırma (Android Auto / Google Asistan). Saf mantık: test edilebilir.
 * (?U): Türkçe harfler (ş, ı, ğ, ü, ö, ç) kelime karakteri sayılsın.
 */
object VoiceCommand {
    private val tr = Locale.forLanguageTag("tr")
    private val filler = Regex("(?U)\\b(çal|oynat|aç|dinle|başlat|novay|sound|novaysound|da|de|'da|'de|lütfen)\\b")
    private val spaces = Regex("\\s+")
    private val radioWord = Regex("(?U)\\b(radyo|radyosu|radio|fm)\\b")
    private val stationWord = Regex("(?U)\\b(radyosu|radyo)\\b")
    private val genericWords = Regex("(?U)\\b(şarkı\\w*|müzi\\w*|liste\\w*|karışık|türkçe)\\b")

    private val moodWords = mapOf(
        Mood.TURKU to "türkü|halk|bağlama", Mood.KARADENIZ to "karadeniz|horon|kemençe",
        Mood.SPORT to "spor|antrenman|koşu", Mood.FOCUS to "odak|çalışma|ders|lofi",
        Mood.ROAD to "yol|yolculuk|araba", Mood.CALM to "sakin|rahat", Mood.PARTY to "parti|eğlence|hareketli",
        Mood.ROMANTIC to "romantik|aşk", Mood.SAD to "hüzün|hüzünlü|duygusal|acıklı", Mood.RAP to "rap|hip hop"
    ).mapValues { (_, w) -> Regex("(?U)^($w)\\w*$") }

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

    private val artistSongs = Regex("(?U)^(.+?)(?:['’]\\w+)?\\s+(?:şarkı|parça)\\w*$")
    private val genitive = Regex("(?U)(n?[ıiuü]n)$")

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
