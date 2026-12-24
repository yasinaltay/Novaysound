package com.novay.sound

import com.novay.sound.data.youtube.NewPipeDownloader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamHeadersTest {
    private fun ua(c: String) = NewPipeDownloader.streamHeaders("https://rr1.googlevideo.com/videoplayback?expire=1&c=$c&clen=5")["User-Agent"]!!

    @Test fun visionOsKendiKimligiyleIner() = assertTrue(ua("VISIONOS"), ua("VISIONOS").startsWith("com.google.visionos.youtube/"))
    @Test fun webTarayiciKimligiyleIner() = assertEquals(NewPipeDownloader.USER_AGENT, ua("WEB_REMIX"))
}
