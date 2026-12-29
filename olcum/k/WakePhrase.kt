package com.novay.sound.voice

import com.novay.sound.util.TextFold

/**
 * "Hey Novay" / "Hey Müzik" yakalama, iki aşamalı:
 *  1. [GRAMMAR] ile yalnız uyandırma sözüne odaklı hafif dinleme sürekli çalışır. Sözü kaçırmaz ama kolay kanar
 *     ("hey ne var ne yok" da "hey no vay" gibi duyulur).
 *  2. O şüphelenince cümlenin tamamı serbest tanımayla yazıya dökülür ve [decide] karar verir.
 * Türkçe model "Novay" kelimesini bilmediği için benzer kelimelerle yazar: "hey no bay", "zeyno vay", "hey normal"…
 * Saf mantık: test edilebilir.
 */
object WakePhrase {
    const val GRAMMAR = "[\"hey no vay\",\"hey no bay\",\"hey no may\",\"hey no ay\",\"hey nur ay\",\"hey müzik\",\"hey\",\"[unk]\"]"

    private val suspect = Regex("(?:^|\\s)hey (?:müzik|(?:no|nur) (?:vay|bay|may|ay))(?:\\s|$)")

    /** Hafif dinleme uyandırma sözüne benzer bir şey duydu mu? */
    fun suspicious(grammarText: String): Boolean = suspect.containsMatchIn(grammarText)

    /** Kısa komutlara odaklı dinleme: yankılı ve kısık seste serbest tanımadan daha güvenilir. */
    const val COMMANDS = "[\"hey müzik\",\"hey no vay\",\"hey no bay\",\"hey no may\",\"hey no ay\",\"hey nur ay\"," +
        "\"sonraki şarkı\",\"önceki şarkı\",\"dur\",\"durdur\",\"devam et\",\"sesi aç\",\"sesi kıs\",\"bunu beğendim\",\"hey\",\"[unk]\"]"

    private val commandText = Regex("^(?:\\[unk] )*hey (?:müzik|(?:no|nur) (?:vay|bay|may|ay)) ([^\\[]+)$")
    private val musicOnly = Regex("^(?:\\[unk] )*hey müzik(?: .*)?$")

    /**
     * Üç dinleyicinin ortak kararı. [heard]: serbest tanıma, [light]: şüpheyi başlatan hafif tanıma,
     * [commands]: [COMMANDS] ile duyulan. [awake]: bip verildi, komut bekleniyor.
     */
    fun decide(heard: String, light: String, commands: String, awake: Boolean): Result {
        val free = decide(heard, light)
        // "… çal" açıkça duyulduysa şarkı isteğidir
        if (free is Result.Do && free.action is VoiceAction.Play && VoiceAction.saysPlay(heard)) return free
        val said = commandText.find(commands)?.groupValues?.get(1) ?: commands.takeIf { awake && '[' !in it }
        said?.trim()?.let { VoiceAction.parse(it, sure = false) }?.let { return Result.Do(it) }
        if (free is Result.Do && (free.action !is VoiceAction.Play || awake || VoiceAction.endsLikePlay(heard))) return free
        if (awake) VoiceAction.parse(heard, sure = true)?.let { return Result.Do(it) }
        if (free == Result.Wait) return free
        // "Hey müzik" iki dinleyicide de kesin, gerisi anlaşılmadı: sessiz kalma, komutu sor
        return if (!awake && "hey müzik" in light && musicOnly.matches(commands)) Result.Wait else Result.Ignore
    }

    sealed interface Result {
        data class Do(val action: VoiceAction) : Result
        /** Söz tek başına söylendi: komut bekle. */
        data object Wait : Result
        data object Ignore : Result
    }

    private const val TARGET = "heynovay"
    private const val SURE = 1.6f
    private const val MAYBE = 3.1f
    private val heads = setOf("hey", "ey", "zeyno", "ney", "neyin", "beyin", "seyin")
    /** Modelin "hey novay" yerine yazdığı parçalar (ölçümlerden). */
    private val pieces = setOf(
        "hey", "ey", "ay", "no", "nu", "nur", "nun", "nolu", "noel", "vay", "bay", "may", "ait", "olay", "onay", "normal", "numan",
        "zeyno", "neyin", "beyin", "seyin", "dolayi", "you", "novay", "nova"
    )

    /** Şüpheden sonra yazıya dökülen cümle: gerçekten bize mi söylendi, ne istendi? */
    fun decide(heard: String, grammarText: String = ""): Result {
        val words = heard.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return Result.Ignore
        val f = words.map { TextFold.fold(it).filter(Char::isLetterOrDigit) }

        // "hey müzik ..." modelin bildiği kelimeler: birebir
        // "hey müzik tarkandan" -> "hey müzikte arkandan"
        val glued = f.indexOf("muzikte")
        if (glued > 0 && f[glued - 1] in heads && f.getOrNull(glued + 1)?.startsWith("arka") == true)
            return command(words.drop(glued + 1), sure = true)
        val music = f.indexOf("muzik")
        if (music >= 0 && ((music > 0 && f[music - 1] in heads) || (music <= 1 && "hey müzik" in grammarText)))
            return command(words.drop(music + 1), sure = true)

        // "hey novay ..."a ses olarak en yakın yer
        var best = Triple(Float.MAX_VALUE, 0, 0)
        for (i in f.indices) if (f[i] in heads) for (n in 1..minOf(4, f.size - i)) {
            val d = distance(f.subList(i, i + n).joinToString(""), TARGET)
            if (d < best.first || (d == best.first && n > best.third)) best = Triple(d, i, n)
        }
        if (best.first <= MAYBE) {
            val r = command(words.drop(best.second + best.third), sure = best.first <= SURE)
            if (r != Result.Ignore) return r
        }
        // Sözün kendisi seçilememiş ("vay tarkan çal"): kalan açık bir komutsa kabul et
        val rest = words.drop(f.indexOfFirst { it !in pieces }.let { if (it < 0) words.size else it })
        return if (rest.isEmpty()) Result.Wait else command(rest, sure = false)
    }

    private fun command(rest: List<String>, sure: Boolean): Result = when {
        rest.isEmpty() -> if (sure) Result.Wait else Result.Ignore
        else -> VoiceAction.parse(rest.joinToString(" "), sure)?.let { Result.Do(it) } ?: Result.Ignore
    }

    /** Harf değişimi maliyeti: ağızda yakın çıkan sesler (v-b-m, o-u-a…) daha ucuz. */
    private fun distance(a: String, b: String): Float {
        var prev = FloatArray(b.length + 1) { it.toFloat() }
        for (i in 1..a.length) {
            val cur = FloatArray(b.length + 1)
            cur[0] = i.toFloat()
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1f, cur[j - 1] + 1f, prev[j - 1] + cost(a[i - 1], b[j - 1]))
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
