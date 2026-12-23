package com.novay.sound

import com.novay.sound.data.hidden.HiddenList
import com.novay.sound.data.hidden.HiddenSong
import com.novay.sound.data.model.Song
import com.novay.sound.util.TextFold
import com.novay.sound.util.TitleCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenAndFoldTest {
    private fun s(id: String, t: String, a: String) = Song(id, t, a, null, 200)

    @Test fun turkceHarfler() {
        assertEquals(TextFold.fold("şımarık"), TextFold.fold("Şımarık"))
        assertEquals(TextFold.fold("istanbul"), TextFold.fold("İSTANBUL"))
        assertEquals(TextFold.fold("çiğ köfte"), TextFold.fold("ÇİĞ KÖFTE"))
    }
    @Test fun ayniSarkininBaskaYuklemesiDeGizlenir() {
        val h = HiddenList(songs = listOf(HiddenSong("a", "Git", "Blok3", TitleCleaner.key("Git", "Blok3"))))
        assertTrue(h.hides(s("a", "Git", "Blok3")))
        assertTrue(h.hides(s("b", "Git (Official Video)", "Blok3")))
        assertFalse(h.hides(s("c", "Gel", "Blok3")))
    }
    @Test fun sanatciGizleme() {
        val h = HiddenList(artists = listOf("Tarkan"))
        assertTrue(h.hides(s("1", "x", "TARKAN")))
        assertTrue(h.hides(s("2", "x", "Sezen Aksu & Tarkan")))
        assertFalse(h.hides(s("3", "x", "Tarkanlar")))
        assertFalse(h.hides(Song("radio:1", "Tarkan FM", "Tarkan", null, 0)))
    }
}
