package com.novay.sound

import com.novay.sound.data.model.Song
import com.novay.sound.data.smart.PlaylistGenerator
import com.novay.sound.data.smart.RadioTune
import com.novay.sound.ui.components.formatViews
import org.junit.Assert.assertEquals
import org.junit.Test

class RadioTuneTest {
    private fun s(id: String, artist: String) = Song(id, "Şarkı $id", artist, null, 200)
    private val base = listOf(s("1", "Tarkan"), s("2", "Yeni Grup"), s("3", "Sezen Aksu"))
    private val own = listOf(s("9", "Barış Manço"), s("3", "Sezen Aksu"), s("8", "Tarkan"))
    private fun pick(t: RadioTune) =
        PlaylistGenerator.pickTuned(t, base, own, setOf("9", "3", "8"), setOf("barış manço", "sezen aksu", "tarkan")).map { it.id }

    @Test fun benzerAynenKalir() = assertEquals(listOf("1", "2", "3"), pick(RadioTune.SIMILAR))
    @Test fun kesfetBilinenleriAtar() = assertEquals(listOf("2"), pick(RadioTune.DISCOVER))
    @Test fun tanidikBilinenlerdenKurulur() = assertEquals(listOf("1", "3", "8", "9"), pick(RadioTune.FAMILIAR))

    @Test fun dinlenmeSayisi() {
        assertEquals("275 Mn dinlenme", formatViews(275_400_000))
        assertEquals("5,2 Mn dinlenme", formatViews(5_200_000))
        assertEquals("322 B dinlenme", formatViews(322_900))
        assertEquals("3 Mr dinlenme", formatViews(3_000_000_000))
        assertEquals("", formatViews(0))
    }
}
