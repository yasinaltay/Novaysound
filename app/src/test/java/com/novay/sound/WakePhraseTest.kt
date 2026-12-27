package com.novay.sound

import com.novay.sound.voice.VoiceAction
import com.novay.sound.voice.WakePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Soldaki yazılar Türkçe ses modelinin farklı seslerden gerçekten duyduklarıdır (yapay seslerle ölçüldü). */
class WakePhraseTest {
    private fun hear(text: String) = WakePhrase.find(text)?.let { VoiceAction.parse(it.command, it.sure) }

    @Test fun duyulanSozlerdenKomut() {
        val next = VoiceAction.Next
        mapOf(
            "hey nolu ay sonraki şarkı" to next, "hey nur ay sonraki şarkı" to next, "hey no olay sonraki şarkı" to next,
            "zeyno may sonraki şartı" to next, "hey normal önceki şarkı" to VoiceAction.Previous, "hey no ay önceki şarkı" to VoiceAction.Previous,
            "hey no vay bunu beğendim" to VoiceAction.Like, "hey nur olay bunu beğendim" to VoiceAction.Like, "zeyno vay bunu beğendi" to VoiceAction.Like,
            "hey normal sesi aç" to VoiceAction.Louder, "hey nur vay sesi aç" to VoiceAction.Louder,
            "hey no bay devam et" to VoiceAction.Resume, "hey nur olay devam et" to VoiceAction.Resume,
            "hey no ay müslüm gürses affet çal" to VoiceAction.Play("müslüm gürses affet çal"),
            "hey no may tarkan can" to VoiceAction.Play("tarkan çal"), "hey nur olay tarkan çal" to VoiceAction.Play("tarkan çal"),
            "hey no bay taylor swift çal" to VoiceAction.Play("taylor swift çal"), "hey normal sezen aksu çal" to VoiceAction.Play("sezen aksu çal"),
            "hey no vay karadeniz türküleri çal" to VoiceAction.Play("karadeniz türküleri çal"),
        ).forEach { (said, want) -> assertEquals(said, want, hear(said)) }
    }

    @Test fun yalnizSozUyandirir() = listOf("hey no vay", "zeyno vay", "hey no ay", "hey no bay").forEach {
        val m = WakePhrase.find(it)
        assertTrue(it, m != null && m.sure && m.command.isEmpty())
    }

    @Test fun gunlukKonusmaUyandirmaz() = listOf(
        "bugün hava çok güzel haydi dışarı çıkalım", "hey ne var ne yok", "hayır ona söyleme yarın gelecek", "evet nova diye bir araba vardı",
        "hey oğlum buraya gel", "ne olay ama", "bir sonraki şarkıyı bekliyorum", "hey ahmet nasılsın", "ay ne güzel bir şarkı bu",
        "hey ne yapıyorsun sen", "müziğin sesi çok açık", "kapıyı aç lütfen", "hey sen de mi geldin", "zeynep ne zaman gelecek"
    ).forEach { assertNull(it, hear(it)); assertTrue(it, WakePhrase.find(it)?.sure != true) }
}
