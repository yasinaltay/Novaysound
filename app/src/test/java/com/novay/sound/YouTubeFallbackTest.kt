package com.novay.sound

import com.novay.sound.data.model.Song
import com.novay.sound.data.youtube.MusicGate
import com.novay.sound.data.youtube.YouTubeErrors
import com.novay.sound.playback.SongRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import java.io.IOException

class YouTubeFallbackTest {
    private fun s(id: String, title: String, artist: String, sec: Long) = Song(id = id, title = title, artist = artist, thumbnailUrl = "", durationSec = sec)

    @Test fun engellenenMuzikBirSureSorulmaz() {
        var t = 1_000L
        val g = MusicGate { t }
        assertTrue(g.open)
        g.close(); assertFalse(g.open)
        t += MusicGate.PAUSE_MS; assertTrue(g.open)
        g.close(); g.reset(); assertTrue(g.open)
    }

    @Test fun hatalarAnlasilir() {
        val html = ParsingException("Got HTML document, expected JSON response (latest url was: \"https://music.youtube.com/youtubei/v1/search\")")
        assertTrue(YouTubeErrors.isRefused(html))
        assertFalse("Got HTML" in YouTubeErrors.text(html))
        val gone = IOException("Ses akışı çözülemedi", ContentNotAvailableException("Got error UNPLAYABLE: \"This video is not available\""))
        assertTrue(YouTubeErrors.isUnavailable(gone))
        assertFalse(YouTubeErrors.isRefused(gone))
        assertFalse(YouTubeErrors.isUnavailable(IOException("kopma")))
        assertEquals("deneme", YouTubeErrors.text(YouTubeErrors.Shown("deneme")))
    }

    @Test fun calinamayanSarkininAyniKaydiBulunur() {
        val song = s("a", "Dik Oyna", "Aylin Demir", 200)
        val found = listOf(
            s("a", "Dik Oyna", "Aylin Demir", 200), s("b", "Dik Oyna (Remix)", "Aylin Demir", 330), s("c", "Dik Oyna", "Başka Biri", 200),
            s("d", "Dik Oyna karaoke", "Aylin Demir", 200), s("e", "Aylin Demir - Dik Oyna (Official Video)", "Riva Müzik", 208)
        )
        assertEquals("e", SongRequest.replacement(song, found)?.id)
        assertEquals(null, SongRequest.replacement(song, found.take(4)))
    }
}
