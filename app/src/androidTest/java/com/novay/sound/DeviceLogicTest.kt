package com.novay.sound

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.novay.sound.data.smart.Mood
import com.novay.sound.playback.SmartQuery
import com.novay.sound.playback.VoiceCommand
import com.novay.sound.util.CrashLogger
import com.novay.sound.util.SpeedLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Gerçek Android üzerinde çalışan testler. Bilgisayardaki (JVM) testler bazı hataları yakalayamıyor:
 * ör. Android'in regex motoru (ICU) "(?U)" bayrağında çöküyordu, JVM'de sorun yoktu.
 */
@RunWith(AndroidJUnit4::class)
class DeviceLogicTest {
    private fun n(s: String) = VoiceCommand.normalize(s)

    @Test fun sesliKomutTurkceHarfler() {
        assertEquals("tarkan", n("Novay Sound'da Tarkan çal"))
        assertEquals(Mood.TURKU, VoiceCommand.mood(n("türküler çal")))
        assertEquals(Mood.KARADENIZ, VoiceCommand.mood(n("Karadeniz şarkıları")))
        assertEquals(listOf("tarkan"), VoiceCommand.artist(n("Tarkan'ın şarkılarını çal")))
        assertTrue(VoiceCommand.isRadio(n("Kral FM aç")))
        assertNull(VoiceCommand.mood(n("aşk olsun")))
    }

    @Test fun sesliAsistanUzunCumle() {
        val r = SmartQuery.parse("Bana 90'lardan hareketli Türkçe pop çal")!!
        assertEquals("90'lar türkçe hareketli pop şarkılar", r.searchQuery())
        assertEquals("tarkan", SmartQuery.parse("Tarkan gibi şarkılar çal")?.similarTo)
        assertEquals("türkü", SmartQuery.parse("hüzünlü türküler")?.genre)
        assertNull(SmartQuery.parse("kuzu kuzu"))
    }

    @Test fun hizSiniriJson() {
        // org.json telefonda gerçek (JVM testlerinde yok)
        val json = """{"elements":[{"tags":{"highway":"residential","zone:maxspeed":"DE:30"}},
            {"tags":{"highway":"residential","maxspeed":"30"}},{"tags":{"highway":"primary","maxspeed":"50"}}]}"""
        assertEquals(30, SpeedLimits.pick(json))
        assertEquals(SpeedLimits.NONE, SpeedLimits.parse("DE:motorway"))
    }

    @Test fun hataKaydiOzeti() {
        val t = listOf("java.io.IOException: x")
        var log = CrashLogger.compose("", "t1", "Hata: a", "cihaz", t)
        log = CrashLogger.compose(log, "t2", "Hata: b", "cihaz", t)
        assertTrue(log.startsWith("===== t2 | Hata: b ×2 (ilk t1)"))
    }
}
