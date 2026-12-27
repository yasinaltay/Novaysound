package com.novay.sound

import com.novay.sound.data.model.Song
import com.novay.sound.playback.SongRequest
import com.novay.sound.playback.VoiceCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongRequestTest {
    private fun s(id: String, title: String, artist: String) = Song(id, title, artist, null, 200)
    private val kuzu = s("1", "Kuzu Kuzu", "Tarkan")
    private fun pick(said: String, vararg r: Song) = SongRequest.pick(VoiceCommand.normalize(said), r.toList())?.id

    @Test fun tarkandanKuzuCal() {
        val r = arrayOf(s("9", "Kuzu", "Başka Biri"), s("8", "Şımarık", "Tarkan"), kuzu)
        assertEquals("1", pick("Tarkandan Kuzu çal", *r))
        assertEquals("1", pick("Tarkan'dan Kuzu Kuzu çal", *r))
        assertEquals("1", pick("Tarkan'ın Kuzu Kuzu şarkısını çal", *r))
    }

    @Test fun ikiKelimelikSanatci() =
        assertEquals("2", pick("sezen aksudan gülümse çal", s("1", "Gülümse", "Zeynep"), s("2", "Gülümse", "Sezen Aksu")))

    @Test fun addaEkGibiGorunenHece() =
        assertEquals("1", pick("candan erçetin yalan çal", s("1", "Yalan", "Candan Erçetin"), s("2", "Yalan", "X")))

    @Test fun ayniSarkininKayitlariGelmez() {
        val next = SongRequest.similar(kuzu, listOf(
            kuzu, s("2", "Kuzu Kuzu (Remix)", "Tarkan"), s("3", "KUZU-KUZU - Live", "Tarkan"), s("4", "Kuzu Kuzu", "Coverci"),
            s("5", "Tarkan - Kuzu Kuzu Harbiye", "Netd"), s("6", "Şımarık", "Tarkan"), s("7", "Şımarık (Official Video)", "Tarkan"), s("8", "Yalan", "Kenan Doğulu")
        ))
        assertEquals(listOf("6", "8"), next.map { it.id })
    }

    @Test fun sadeceSanatci() {
        val r = listOf(kuzu, s("2", "Şımarık", "Tarkan"), s("3", "Yolla", "Tarkan"))
        assertTrue(SongRequest.isArtistOnly("tarkan", r))
        assertFalse(SongRequest.isArtistOnly("kuzu kuzu", r))
        assertFalse(SongRequest.isArtistOnly("tarkan kuzu", r))
    }
}
