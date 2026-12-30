package com.novay.sound.voice

import com.novay.sound.util.TextFold

/** "Hey Novay"dan sonra söylenen söz ne yapsın? Saf mantık: test edilebilir. */
sealed interface VoiceAction {
    data object Next : VoiceAction
    data object Previous : VoiceAction
    data object Pause : VoiceAction
    data object Resume : VoiceAction
    data object Louder : VoiceAction
    data object Quieter : VoiceAction
    data object Like : VoiceAction
    data class Play(val query: String) : VoiceAction

    companion object {
        private val next = Regex("^(bir )?(sonraki|sonra ki|siradaki|diger|baska)( (sarki|sarkiyi|sarkiya|parca|parcaya|sarti|isaret|isareti|sayfa|cal|gec|ac))*$|^(sarkiyi )?(gec|atla|degistir)$")
        private val previous = Regex("^(bir )?(onceki|oncekini)( (sarki|sarkiyi|sarkiya|parca|parcaya|sarti|isaret|isareti|cal|ac|don))*$|^geri( don| al)?$")
        private val pause = Regex("^(muzigi |sarkiyi )?(dur|durdur|durdu|duraklat|kapat|sus|yeter)$|^(dort|dorder|dogru|dogrudur|zordur|durdurdu)$") // ikinci grup: modelin "dur" yerine yazdıkları
        private val resume = Regex("^(devam|devam et|devam ettir|oynat|baslat|muzigi ac|muzik ac)$")
        private val louder = Regex("^(muzigin |muzigi |biraz )?(sesi|sesini|ses)( biraz)? (ac|agac|arttir|artir|yukselt)$")
        private val quieter = Regex("^(muzigin |muzigi |biraz )?(sesi|sesini|ses)( biraz)? (kis|kiz|azalt|dusur)$")
        private val like = Regex("^(bunu |bu sarkiyi |sarkiyi )?(begen|begendim|begendi|sevdim)$|^(bunu |sarkiyi )?favorilere ekle$")
        /** "çal" kısa bir söz, model bazen yanlış yazıyor. */
        private val playEnd = Regex("\\s+(çal|çalsana|çalar mısın|aç|oynat|dinlet|çam|can|cam|çan|çağ|çağın|çağı|çaldı|çalın|sal|ağaç|kaç)$")
        private val realPlay = Regex("\\s+(çal|çalsana|çalar mısın|aç|oynat|dinlet)$")

        fun saysPlay(s: String) = realPlay.containsMatchIn(" $s")
        /** "tarkan çal" -> "tarkan" */
        fun withoutPlay(s: String) = realPlay.replace(" $s", "").trim()
        fun endsLikePlay(s: String) = playEnd.containsMatchIn(" $s")

        private val radio = Regex("(^| )(radyo|radyosu|fm)( |$)")

        /** [sure] değilse yalnız açık bir komut kabul edilir: konuşurken yanlışlıkla şarkı değişmesin. */
        fun parse(said: String, sure: Boolean): VoiceAction? {
            val s = said.trim()
            if (s.isEmpty()) return null
            val f = TextFold.fold(s)
            return when {
                next.matches(f) -> Next
                previous.matches(f) -> Previous
                pause.matches(f) -> Pause
                resume.matches(f) -> Resume
                louder.matches(f) -> Louder
                quieter.matches(f) -> Quieter
                like.matches(f) -> Like
                // "kapıyı aç" konuşmadır: emin değilken "aç" yalnız radyo için geçer
                realPlay.containsMatchIn(" $s") && (sure || !f.endsWith(" ac") || radio.containsMatchIn(f)) -> play(s)
                sure -> play(s)
                else -> null
            }
        }

        private fun play(s: String): VoiceAction? =
            " $s".replace(playEnd, "").trim()
                // "çal" denmemiş tek kelime büyük olasılıkla yanlış duyulmuş bir komuttur
                .takeIf { it.length >= 2 && (playEnd.containsMatchIn(" $s") || ' ' in it) }
                ?.let { Play(it.replace(tarkan, "tarkandan ") + " çal") }

        /** Model "tarkandan"ı bilmiyor, "arkandan" yazıyor. */
        private val tarkan = Regex("^(?:müzikte )?(?:arkandan|arkamdan|tarkan'dan)\\s+")
    }
}
