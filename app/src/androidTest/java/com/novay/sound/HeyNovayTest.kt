package com.novay.sound

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.novay.sound.voice.VoiceAction
import com.novay.sound.voice.VoiceModel
import com.novay.sound.voice.WakeEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Ses modeli iner, kurulur ve gerçek ses dosyalarındaki komutları anlar mı? (sesler: yapay Türkçe konuşma) */
@RunWith(AndroidJUnit4::class)
class HeyNovayTest {
    private val inst = InstrumentationRegistry.getInstrumentation()

    private fun WakeEngine.hear(vararg files: String): List<WakeEngine.Event> {
        val out = ArrayList<WakeEngine.Event>()
        fun play(s: ShortArray) {
            var i = 0
            while (i < s.size) { val n = minOf(1_600, s.size - i); out += feed(s.copyOfRange(i, i + n), n); i += n }
        }
        files.forEach { f ->
            val b = inst.context.assets.open("voice/$f.wav").use { it.readBytes() }
            play(ShortArray((b.size - 44) / 2) { ((b[45 + it * 2].toInt() shl 8) or (b[44 + it * 2].toInt() and 255)).toShort() })
        }
        play(ShortArray(16_000 * 2))
        return out
    }
    private fun List<WakeEngine.Event>.commands() = filterIsInstance<WakeEngine.Event.Command>().map { it.action }

    @Test fun komutlarAnlasilirKonusmaUyandirmaz() {
        val ctx = inst.targetContext
        VoiceModel.delete(ctx)
        runBlocking { VoiceModel.install(ctx, okhttp3.OkHttpClient()) }
        assertTrue(VoiceModel.isReady(ctx))
        WakeEngine(VoiceModel.dir(ctx)).use { e ->
            assertEquals(listOf(VoiceAction.Play("tarkan çal")), e.hear("s1").commands())
            assertEquals(listOf(VoiceAction.Next), e.hear("s2").commands())
            assertEquals(listOf(VoiceAction.Like), e.hear("s3").commands())
            assertEquals(emptyList<VoiceAction>(), e.hear("s6").commands())
            assertTrue("Konuşma uyandırdı", WakeEngine.Event.Woke !in e.hear("s6"))
        }
        VoiceModel.delete(ctx)
    }
}
