package com.novay.sound

import com.novay.sound.voice.VoiceAction
import com.novay.sound.voice.WakePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Soldaki yazılar Türkçe ses modelinin farklı seslerden gerçekten duyduklarıdır (yapay seslerle ölçüldü). */
class WakePhraseTest {
    private fun hear(text: String) = (WakePhrase.decide(text) as? WakePhrase.Result.Do)?.action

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

    @Test fun yalnizSozUyandirir() = listOf("hey no vay", "zeyno vay", "hey no ay", "hey no bay", "hey normal", "hey olay", "hey müzik")
        .forEach { assertEquals(it, WakePhrase.Result.Wait, WakePhrase.decide(it)) }

    @Test fun sozuTamDuyulmayanKomut() {
        assertEquals(VoiceAction.Play("tarkan çal"), hear("vay tarkan çal"))
        assertEquals(VoiceAction.Like, hear("no vay bunu beğendim"))
        assertEquals(VoiceAction.Play("kral fm çal"), hear("vay kral fm aç"))
    }

    @Test fun heyMuzik() {
        assertEquals(VoiceAction.Play("tarkandan kuzu kuzu çal"), hear("hey müzikte arkandan kuzu kuzu çal"))
        assertEquals(VoiceAction.Play("tarkandan kuzu kuzu çal"), hear("hey no vay arkandan kuzu kuzu çal"))
        assertEquals(VoiceAction.Pause, hear("hey müzik dörder"))
        assertEquals(WakePhrase.Result.Ignore, WakePhrase.decide("hey müzik ton"))
        assertEquals(VoiceAction.Next, hear("hey müzik sonraki şarkı"))
        assertEquals(VoiceAction.Louder, (WakePhrase.decide("müzik sesi aç", "hey müzik") as WakePhrase.Result.Do).action)
        assertEquals(WakePhrase.Result.Ignore, WakePhrase.decide("müziğin sesi çok açık", "müzik hey müzik"))
    }

    @Test fun gunlukKonusmaUyandirmaz() = listOf(
        "bugün hava çok güzel haydi dışarı çıkalım", "hey ne var ne yok", "hayır ona söyleme yarın gelecek", "evet nova diye bir araba vardı",
        "hey oğlum buraya gel", "ne olay ama", "bir sonraki şarkıyı bekliyorum", "hey ahmet nasılsın", "ay ne güzel bir şarkı bu",
        "hey ne yapıyorsun sen", "müziğin sesi çok açık", "kapıyı aç lütfen", "hey ne olur kapıyı aç", "hey sen de mi geldin", "zeynep ne zaman gelecek"
    ).forEach { assertEquals(it, WakePhrase.Result.Ignore, WakePhrase.decide(it)) }

    @Test fun seslerBasveSondaTikYapmaz() = com.novay.sound.voice.WakeTone.entries.forEach { t ->
        val s = t.samples()
        assertTrue("$t kısa olmalı", s.size < com.novay.sound.voice.WakeTone.RATE / 2)
        assertTrue("$t duyulmalı", s.maxOf { kotlin.math.abs(it.toInt()) } in 10_000..20_000)
        assertTrue("$t tık", kotlin.math.abs(s.first().toInt()) < 300 && kotlin.math.abs(s.last().toInt()) < 300)
    }

    @Test fun acilanSarkiSoylenir() {
        assertEquals("tarkan", VoiceAction.withoutPlay("tarkan çal"))
        assertEquals("tarkandan kuzu kuzu", VoiceAction.withoutPlay("tarkandan kuzu kuzu çalar mısın"))
        assertEquals("", VoiceAction.withoutPlay("çal"))
    }

    @Test fun enDogalSesSecilir() {
        fun v(n: String, q: Int = 400) = com.novay.sound.voice.SpeechVoice(n, q, n.endsWith("-network"))
        val all = listOf(v("tr-TR-language"), v("tr-tr-x-ama-local"), v("tr-tr-x-ama-network"), v("tr-tr-x-efu-local"), v("tr-tr-x-mfm-local", 300))
        val s = com.novay.sound.voice.WakeSpeakers
        assertEquals(listOf("tr-tr-x-ama", "tr-tr-x-efu", "tr-tr-x-mfm"), s.list(all))
        assertEquals("tr-tr-x-ama-network", s.pick(all, "", true)?.name)
        assertEquals("tr-tr-x-ama-local", s.pick(all, "", false)?.name)
        assertEquals("tr-tr-x-mfm-local", s.pick(all, "tr-tr-x-mfm", true)?.name)
        assertEquals("tr-tr-x-ama-network", s.pick(all, "silinmiş", true)?.name)
        assertEquals("tr-TR-language", s.pick(listOf(v("tr-TR-language")), "", false)?.name)
        assertEquals(null, s.pick(emptyList(), "", true))
    }

    @Test fun ucDinleyiciBirlikte() {
        fun all(heard: String, commands: String, awake: Boolean = false, light: String = "hey müzik") = WakePhrase.decide(heard, light, commands, awake)
        assertEquals(WakePhrase.Result.Do(VoiceAction.Next), all("hey müzik zoraki şarkı", "hey müzik sonraki şarkı"))
        assertEquals(WakePhrase.Result.Do(VoiceAction.Pause), all("hey müzik dörtnala", "[unk] hey müzik dur"))
        assertEquals(WakePhrase.Result.Do(VoiceAction.Play("tarkan çal")), all("hey müzik tarkan çal", "hey müzik [unk] sesi aç"))
        // Gerisi anlaşılmadı: bip ver, bekle
        assertEquals(WakePhrase.Result.Wait, all("yüzük terk kanca", "hey müzik [unk]"))
        assertEquals(WakePhrase.Result.Do(VoiceAction.Pause), all("dörtnala", "dur", awake = true))
        assertEquals(WakePhrase.Result.Do(VoiceAction.Play("sezen aksu gülümse çal")), all("sezen aksu gülümse", "[unk]", awake = true))
        assertEquals(WakePhrase.Result.Ignore, all("hey ne var ne yok", "hey no vay [unk]", light = "hey no vay"))
        assertEquals(WakePhrase.Result.Ignore, all("müziğin sesi çok açık", "[unk] sesi aç [unk]", light = "hey no ay"))
    }
}
