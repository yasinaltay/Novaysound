package com.novay.sound

import androidx.media3.common.PlaybackException
import com.novay.sound.playback.DecoderRetry
import com.novay.sound.playback.RetryPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoderRetryTest {
    @Test fun `once ayni yer sonra bir saniye ileri sonra vazgec`() {
        val r = DecoderRetry()
        assertEquals(50_000L, r.next("a", 50_000))
        assertEquals(51_100L, r.next("a", 50_100))
        assertNull(r.next("a", 51_200))
    }

    @Test fun `baska sarki ya da uzun sure calmak sayaci sifirlar`() {
        val r = DecoderRetry()
        r.next("a", 0); r.next("a", 0)
        assertEquals(0L, r.next("b", 0))
        r.next("b", 0)
        assertEquals(90_000L, r.next("b", 90_000))
    }

    @Test fun `cozucu hatasi internet hatasi sayilmaz`() {
        assertTrue(RetryPolicy.isDeviceError(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertTrue(RetryPolicy.isDeviceError(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertTrue(RetryPolicy.isDeviceError(PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED))
        assertFalse(RetryPolicy.isDeviceError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertFalse(RetryPolicy.isDeviceError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
    }
}
