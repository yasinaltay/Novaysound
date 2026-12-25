package com.novay.sound

import com.novay.sound.data.model.Song
import com.novay.sound.data.smart.SleepSound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepSoundTest {
    private fun s(id: String, title: String, hours: Int) = Song(id = id, title = title, artist = "x", thumbnailUrl = null, durationSec = hours * 3600L)

    @Test fun `adi uyan uzun kayit en uzun ama alakasiz kayda tercih edilir`() {
        val r = listOf(s("a", "White Noise", 12), s("b", "Pink Noise Short", 1), s("c", "PINK NOISE | 10 Hours", 10))
        assertEquals("c", SleepSound.PINK.pick(r)?.id)
        assertEquals("b", SleepSound.PINK.pick(r.take(2))?.id)
    }

    @Test fun `turkceye cevrilmis basliklar taninir`() {
        assertEquals("b", SleepSound.PINK.pick(listOf(s("a", "Beyaz Gürültü", 12), s("b", "Pembe GÜRÜLTÜ 10 saat", 10)))?.id)
        assertEquals("b", SleepSound.WIND.pick(listOf(s("a", "Yağmur", 12), s("b", "Rüzgâr sesi", 10)))?.id)
    }

    @Test fun `kelimenin ortasindaki benzerlik sayilmaz`() {
        // "train" içindeki "rain" yağmur değildir
        assertEquals("b", SleepSound.RAIN.pick(listOf(s("a", "Train sounds", 12), s("b", "Rain sounds", 8)))?.id)
    }

    @Test fun `uyan yoksa en uzunu, sonuc yoksa bos`() {
        assertEquals("b", SleepSound.TRAIN.pick(listOf(s("a", "x", 1), s("b", "y", 5)))?.id)
        assertNull(SleepSound.TRAIN.pick(emptyList()))
    }
}
