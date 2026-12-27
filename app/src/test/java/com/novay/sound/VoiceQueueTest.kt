package com.novay.sound

import com.novay.sound.data.model.Song
import com.novay.sound.playback.VoiceCommand
import com.novay.sound.playback.VoiceQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceQueueTest {
    private var n = 0
    private fun song(title: String, artist: String) = Song("id${n++}", title, artist, null, 200)
    private val kuzu = song("Kuzu Kuzu", "Tarkan")

    @Test fun ayniSarkininBaskaKayitlari() {
        for (s in listOf(
            song("KUZU KUZU", "Tarkan"), song("Kuzu Kuzu (Remix)", "Tarkan"), song("Tarkan - Kuzu Kuzu (Official Video)", "Tarkan"),
            song("Kuzu Kuzu Canlı", "Tarkan"), song("Tarkan Kuzu Kuzu Cover", "Bir Kanal"), song("Kuzu Kuzu - Akustik", "Başkası")
        )) assertTrue(s.title, VoiceQueue.sameSong(kuzu, s))
    }

    @Test fun baskaSarkilar() {
        for (s in listOf(song("Şımarık", "Tarkan"), song("Kuzu", "Başkası"), song("Dudu", "Tarkan")))
            assertFalse(s.title, VoiceQueue.sameSong(kuzu, s))
        assertFalse(VoiceQueue.sameSong(song("Aşk", "Birisi"), song("Aşk Laftan Anlamaz", "Başkası")))
        assertTrue(VoiceQueue.sameSong(song("Şımarık", "Tarkan"), song("Tarkan Şımarık (Remix)", "Kanal")))
    }

    @Test fun istenenSarkidanSonraBenzerleri() {
        val found = listOf(kuzu, song("Kuzu Kuzu (Remix)", "Tarkan"), song("Kuzu Kuzu Cover", "X"))
        val similar = listOf(song("Kuzu Kuzu", "Tarkan"), song("Şımarık", "Tarkan"), song("Her Şeyi Yak", "Sezen Aksu"), song("Şımarık (Remix)", "Tarkan"))
        assertEquals(listOf("Kuzu Kuzu", "Şımarık", "Her Şeyi Yak"), VoiceQueue.build(found, similar).map { it.title })
        // Benzerler gelmediyse arama sonuçlarından farklı olanlar
        assertEquals(listOf("Kuzu Kuzu", "Dudu"), VoiceQueue.build(found + song("Dudu", "Tarkan"), emptyList()).map { it.title })
        assertTrue(VoiceQueue.build(emptyList(), emptyList()).isEmpty())
    }

    @Test fun sanatciMiSarkiMi() {
        fun artistOnly(said: String) = VoiceQueue.isArtistOnly(VoiceCommand.normalize(said), kuzu)
        assertTrue(artistOnly("Tarkan çal")); assertTrue(artistOnly("Tarkan'dan çal")); assertTrue(artistOnly("tarkandan çal"))
        assertFalse(artistOnly("Tarkan'dan Kuzu Kuzu çal")); assertFalse(artistOnly("tarkanda kuzu çal")); assertFalse(artistOnly("kuzu kuzu"))
    }
}
