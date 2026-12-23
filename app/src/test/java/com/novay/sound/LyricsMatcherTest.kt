package com.novay.sound

import com.novay.sound.data.lyrics.LyricsCandidate
import com.novay.sound.data.lyrics.LyricsMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsMatcherTest {
    private fun c(track: String, artist: String, dur: Double?, synced: Boolean = true) = LyricsCandidate(track, artist, dur, synced, true)
    private fun choose(title: String, artist: String, dur: Long, vararg l: LyricsCandidate) = LyricsMatcher.choose(title, artist, dur, l.toList())

    @Test fun enYakinSureSecilir() =
        assertEquals(LyricsMatcher.Choice(1, true), choose("Kuzu Kuzu", "Tarkan", 230, c("Kuzu Kuzu", "Tarkan", 236.0), c("Kuzu Kuzu", "Tarkan", 230.4)))
    @Test fun klipSuresiTutmuyorsaKesinDegil() =
        assertEquals(LyricsMatcher.Choice(0, false), choose("Tarkan - Kuzu Kuzu (Official Video)", "netd müzik", 237, c("Kuzu Kuzu", "Tarkan", 230.0)))
    @Test fun baskaSanatcininSarkisiAlinmaz() =
        assertNull(choose("Yalan", "Sezen Aksu", 200, c("Yalan", "Rafet El Roman", 200.0)))
    @Test fun baskaSarkiAlinmaz() = assertNull(choose("Gülümse", "Sezen Aksu", 200, c("Hadi Bakalım", "Sezen Aksu", 200.0)))
    @Test fun canliKayitAyriSayilir() {
        assertEquals(LyricsMatcher.Choice(1, true), choose("Firuze", "Sezen Aksu", 300, c("Firuze (Canlı)", "Sezen Aksu", 300.0), c("Firuze", "Sezen Aksu", 301.0)))
        assertEquals(LyricsMatcher.Choice(0, true), choose("Firuze (Live)", "Sezen Aksu", 300, c("Firuze (Canlı)", "Sezen Aksu", 300.0), c("Firuze", "Sezen Aksu", 300.0)))
    }
    @Test fun turkceHarfFarki() =
        assertEquals(LyricsMatcher.Choice(0, true), choose("IŞIK", "Müslüm Gürses", 200, c("Işık", "Muslum Gurses", 201.0)))
    @Test fun sureBilinmiyorsaKesinDegil() =
        assertEquals(LyricsMatcher.Choice(0, false), choose("Kuzu Kuzu", "Tarkan", 0, c("Kuzu Kuzu", "Tarkan", 230.0)))
    @Test fun duzSozYedek() =
        assertEquals(LyricsMatcher.Choice(0, false), choose("Kuzu Kuzu", "Tarkan", 230, c("Kuzu Kuzu", "Tarkan", 290.0, synced = false)))

    @Test fun kaydirmaSatiriDegistirir() {
        val l = com.novay.sound.data.lyrics.Lyrics(
            listOf(com.novay.sound.data.lyrics.LyricLine(10_000, "a"), com.novay.sound.data.lyrics.LyricLine(15_000, "b")), null)
        assertEquals(-1, l.lineAt(9_000))
        assertEquals(0, l.lineAt(9_700))
        assertEquals(0, l.lineAt(9_000, 1_000))   // daha erken
        assertEquals(0, l.lineAt(15_500, -1_000)) // daha geç
        // Eşitle: 12. saniyede "b" satırına dokunuldu
        assertEquals(1, l.lineAt(12_000, 15_000L - 12_000L))
    }
}
