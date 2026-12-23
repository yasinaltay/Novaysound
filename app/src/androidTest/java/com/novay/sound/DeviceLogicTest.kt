package com.novay.sound

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.novay.sound.data.smart.Mood
import com.novay.sound.playback.SmartQuery
import com.novay.sound.playback.VoiceCommand
import com.novay.sound.util.CrashLogger
import com.novay.sound.util.RoadMatcher
import com.novay.sound.util.RoadTileStore
import com.novay.sound.util.SpeedLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertNull(SmartQuery.parse("Metallica çal"))
        assertNull(SmartQuery.parse("Yeni Türkü çal"))
    }

    @Test fun hizSiniriJson() {
        // org.json telefonda gerçek (JVM testlerinde yok)
        val json = """{"elements":[
            {"type":"way","id":7,"tags":{"highway":"residential","zone:maxspeed":"DE:30"},
             "geometry":[{"lat":51.7300,"lon":10.2500},{"lat":51.7320,"lon":10.2500}]},
            {"type":"way","id":8,"tags":{"highway":"primary","maxspeed":"100","maxspeed:backward":"70"},
             "geometry":[{"lat":51.7310,"lon":10.2520},{"lat":51.7310,"lon":10.2560}]}]}"""
        val roads = RoadTileStore.parse(json)
        assertEquals(30, RoadMatcher.match(roads, 51.7311, 10.25002, 0f)?.limit)
        assertEquals(100, RoadMatcher.match(roads, 51.7310, 10.2540, 90f)?.limit)
        assertEquals(70, RoadMatcher.match(roads, 51.7310, 10.2540, 270f)?.limit)
        assertEquals(SpeedLimits.NONE, SpeedLimits.parse("DE:motorway"))
    }

    @Test fun sifresizRadyoIzni() {
        val p = android.security.NetworkSecurityPolicy.getInstance()
        assertTrue(p.isCleartextTrafficPermitted("stream.ornek-radyo.com"))
        assertFalse(p.isCleartextTrafficPermitted("rr1.googlevideo.com"))
        assertFalse(p.isCleartextTrafficPermitted("api.github.com"))
    }

    @Test fun alarmSesiAcilir() {
        val ctx = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val mp = android.media.MediaPlayer.create(ctx, R.raw.alarm_chime)
        assertTrue(mp.duration in 2_000..3_000)
        mp.release()
    }

    @Test fun gizlenenlerListedenCikar() {
        fun song(id: String, t: String, a: String) = com.novay.sound.data.model.Song(id, t, a, null, 200)
        val h = com.novay.sound.data.hidden.HiddenList(artists = listOf("TARKAN"))
        assertTrue(h.hides(song("1", "Kuzu Kuzu", "Tarkan")))
        assertTrue(h.hides(song("2", "Düet", "Sezen Aksu, Tarkan")))
        assertFalse(h.hides(song("3", "Şarkı", "Tarkanlar")))
    }

    @Test fun hataKaydiOzeti() {
        val t = listOf("java.io.IOException: x")
        var log = CrashLogger.compose("", "t1", "Hata: a", "cihaz", t)
        log = CrashLogger.compose(log, "t2", "Hata: b", "cihaz", t)
        assertTrue(log.startsWith("===== t2 | Hata: b ×2 (ilk t1)"))
    }
}
