package com.novay.sound.playback

import java.util.Locale

/**
 * Sesli asistan: "bana 90'lardan hareketli türkçe pop çal" gibi uzun cümleleri anlar.
 * Dönem, ruh hali, tür, dil, "yeni çıkan / popüler" ve "X gibi / X tarzı" parçalarını ayırır,
 * bunlardan YouTube araması kurar. Saf mantık (Android'siz): JVM ve telefon testleri çağırır.
 *
 * Not: Android'in regex motoru "(?U)" desteklemiyor; harf sınıfı \p{L} ile yazıldı.
 */
object SmartQuery {
    private val tr = Locale.forLanguageTag("tr")
    private const val W = "[\\p{L}\\p{N}_]"
    private const val B0 = "(?<![\\p{L}\\p{N}_])"
    private const val B1 = "(?![\\p{L}\\p{N}_])"

    data class Request(
        val decade: String? = null,
        val mood: String? = null,
        val genre: String? = null,
        val language: String? = null,
        val similarTo: String? = null,
        val newest: Boolean = false,
        val popular: Boolean = false
    ) {
        /** YouTube'da aranacak cümle, ör. "90'lar türkçe hareketli pop şarkılar". */
        fun searchQuery(): String = listOfNotNull(
            decade, language, mood, genre,
            "yeni çıkan".takeIf { newest }, "en popüler".takeIf { popular }, "şarkılar"
        ).joinToString(" ")

        /** Kullanıcıya gösterilecek özet, ör. "90'lar · Türkçe · hareketli · pop". */
        fun description(): String = (similarTo?.let { listOf("$it tarzı") } ?: listOfNotNull(
            decade, language?.replaceFirstChar { it.titlecase(tr) }, mood, genre,
            "yeni çıkanlar".takeIf { newest }, "popüler".takeIf { popular }
        )).joinToString(" · ")
    }

    private fun rx(words: String) = Regex("$B0(?:$words)${VoiceCommand.SUFFIX}")
    private fun exact(words: String) = Regex("$B0(?:$words)$B1")

    // ---- Dönem: "90'lar", "1990'lardan", "doksanlar", "2000'ler", "iki binler" ----
    private val decadeNumber = Regex("$B0(?:19)?([5-9]0|20[0-2]0)['’]?l[ae]r$W*")
    private val decadeWords = listOf(
        "ellili" to "50'ler", "altmışlar" to "60'lar", "yetmişler" to "70'ler", "seksenler" to "80'ler",
        "doksanlar" to "90'lar", "iki ?binler" to "2000'ler"
    ).map { (w, label) -> rx(w) to label }

    private val moods = listOf(
        "hareketli|enerjik|oynak|dans|coşkulu" to "hareketli",
        "sakin|yavaş|slow|rahatlatıcı|dingin" to "slow",
        "hüzünlü|duygusal|acıklı|damar|ağlatan" to "duygusal",
        "romantik|aşk" to "romantik",
        "neşeli|mutlu|eğlenceli" to "neşeli",
        "motivasyon|spor|antrenman" to "motivasyon"
    ).map { (w, label) -> rx(w) to label }

    private val genres = listOf(
        "pop" to "pop", "rock|rok" to "rock", "rap|hip ?hop" to "rap", "arabesk" to "arabesk",
        "fantezi" to "fantezi", "türkü|halk müzi$W*" to "türkü", "türk sanat müzi$W*|türk sanat|sanat müzi$W*" to "türk sanat müziği",
        "caz|jazz" to "jazz", "klasik müzi$W*|klasik" to "klasik müzik", "elektronik|edm|house|tekno" to "elektronik",
        "metal" to "metal", "özgün" to "özgün müzik", "reggaeton" to "reggaeton", "slow" to "slow",
        "çocuk şarkı" to "çocuk şarkıları", "ninni" to "ninni"
    ).map { (w, label) -> rx(w) to label }

    private val languages = listOf(
        "türkçe|türk" to "türkçe", "yabancı|ingilizce" to "ingilizce", "almanca" to "almanca",
        "kürtçe" to "kürtçe", "arapça" to "arapça", "fransızca" to "fransızca", "ispanyolca" to "ispanyolca"
    ).map { (w, label) -> rx(w) to label }

    private val newestWords = exact("yeni|yeni çıkan$W*|son çıkan$W*|güncel|bu yıl")
    private val popularWords = rx("popüler|hit|en çok dinlenen|en iyi|meşhur|ünlü")
    /** Adı tarif gibi duran sanatçı: "Yeni Türkü" (ama "yeni türküler" bir tariftir). */
    private val properName = Regex("^yeni türkü(?!l[ae]r)(?:['’]?$W*)?(?:\\s+(?:şarkı|parça)$W*)?$")
    private val generic = Regex("$B0(?:şarkı|müzi|parça|liste|şey)$W*")
    // "tarkan gibi şarkılar", "tarkan tarzı bir şey": sonda sadece şarkı/müzik kelimesi olabilir
    // ("deli gibi sevdim" gibi şarkı adları buna girmez)
    private val similar = Regex("^(.+?)(?:['’]$W+)?\\s+(?:gibi|tarzı|tarzında|benzeri)(?:\\s+(?:bir\\s+)?(?:şarkı|müzi|parça|şey)$W*)?$")
    private val command = Regex("$B0(?:çal|çalsana|oynat|aç|dinle|dinleyelim|başlat|koy|lütfen)$B1")

    /** Komut kelimeleri ve dolgu: bunlar dışında kelime kalırsa cümle bir şarkı adı olabilir. */
    private val filler = Regex(
        "$B0(?:bana|bize|biraz|birkaç|bir|şey|şeyler|şarkı$W*|müzi$W*|parça$W*|liste$W*|karışık|" +
            "çal|çalsana|çalar mısın|oynat|aç|dinle|dinleyelim|başlat|koy|lütfen|novay|sound|da|de|dan|den|ve|ile)$B1|['’]"
    )
    private val spaces = Regex("\\s+")

    /**
     * Cümle tarif ise (dönem / tür / ruh hali / dil / "X gibi"), [Request] döner.
     * Sıradan bir şarkı ya da sanatçı adıysa null döner (normal arama yapılır).
     */
    fun parse(raw: String): Request? {
        val q = raw.lowercase(tr).replace(spaces, " ").trim()
        if (q.isEmpty()) return null

        val noCmd = q.replace(command, " ").replace(spaces, " ").trim()
        if (properName.matches(noCmd)) return null
        similar.find(noCmd)?.groupValues?.get(1)?.let { name ->
            val clean = name.replace(filler, " ").replace(spaces, " ").trim()
            if (clean.length >= 2) return Request(similarTo = clean)
        }

        var rest = q
        fun take(r: Regex): Boolean = r.containsMatchIn(rest).also { if (it) rest = rest.replace(r, " ") }
        fun pick(list: List<Pair<Regex, String>>): String? = list.firstOrNull { (r, _) -> take(r) }?.second

        val decade = decadeNumber.find(rest)?.let { m ->
            rest = rest.replace(decadeNumber, " ")
            val d = m.groupValues[1]
            // Türkçe ek uyumu: 60'lar, 70'ler, 80'ler, 90'lar, 2000'ler, 2010'lar, 2020'ler
            "$d'" + when (d) { "60", "90", "2010" -> "lar"; else -> "ler" }
        } ?: pick(decadeWords)
        val newest = take(newestWords)
        val popular = take(popularWords)
        // Tür, dilden önce: "türkü" kelimesi "türk" diline yakalanmasın
        val genre = pick(genres)
        val language = pick(languages)
        val mood = pick(moods)

        val leftover = rest.replace(filler, " ").replace(spaces, " ").trim()
        val found = listOfNotNull(decade, mood, genre, language).size + (if (newest) 1 else 0) + (if (popular) 1 else 0)
        // Kalan kelime yoksa tek parça yeter ("pop çal"); kalan varsa en az iki parça gerekir
        // ("kuzu kuzu" gibi şarkı adları normal aramaya gitsin)
        if (found == 0) return null
        if (leftover.isNotEmpty() && found < 2) return null
        // Tek başına "aşk", "dans", "hit" bir şarkı adı da olabilir: "aşk şarkıları" denirse tariftir
        if (found == 1 && (mood != null || newest || popular) && !generic.containsMatchIn(q)) return null
        return Request(decade, mood, genre, language, null, newest, popular)
    }
}
