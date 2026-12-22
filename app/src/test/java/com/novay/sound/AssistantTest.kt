package com.novay.sound

import com.novay.sound.playback.SmartQuery
import com.novay.sound.util.CrashLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartQueryTest {
    @Test fun uzunCumle() {
        val r = SmartQuery.parse("Bana 90'lardan hareketli Türkçe pop çal")!!
        assertEquals("90'lar", r.decade); assertEquals("hareketli", r.mood)
        assertEquals("pop", r.genre); assertEquals("türkçe", r.language)
        assertEquals("90'lar türkçe hareketli pop şarkılar", r.searchQuery())
    }
    @Test fun donemEkleri() {
        assertEquals("80'ler", SmartQuery.parse("1980'lerin şarkıları")?.decade)
        assertEquals("2000'ler", SmartQuery.parse("2000'ler pop")?.decade)
        assertEquals("90'lar", SmartQuery.parse("doksanlar arabesk")?.decade)
    }
    @Test fun turkuDilDegil() {
        val r = SmartQuery.parse("hüzünlü türküler")!!
        assertEquals("türkü", r.genre); assertNull(r.language); assertEquals("duygusal", r.mood)
    }
    @Test fun benzeri() {
        assertEquals("tarkan", SmartQuery.parse("Tarkan gibi şarkılar çal")?.similarTo)
        assertEquals("sezen aksu", SmartQuery.parse("sezen aksu tarzı bir şey çal")?.similarTo)
    }
    @Test fun sarkiAdlariNormalAramayaGider() {
        assertNull(SmartQuery.parse("kuzu kuzu"))
        assertNull(SmartQuery.parse("deli gibi sevdim"))
        assertNull(SmartQuery.parse("tarkan"))
    }
    @Test fun sanatciAdiTurSanilmaz() {
        for (q in listOf("Metallica çal", "Yeni Türkü çal", "Yeni Türkü şarkıları", "Raphael", "Popeye", "Rocky", "Yeniden", "aşk"))
            assertNull(q, SmartQuery.parse(q))
    }
    @Test fun tariflerHalaCalisir() {
        val r = SmartQuery.parse("yeni türküler çal")!!
        assertTrue(r.newest); assertEquals("türkü", r.genre)
        assertEquals("metal", SmartQuery.parse("metal müzik çal")?.genre)
        assertEquals("rap", SmartQuery.parse("rapler")?.genre)
        assertEquals("türkü", SmartQuery.parse("halk müziği çal")?.genre)
        assertEquals("türk sanat müziği", SmartQuery.parse("türk sanat müziği")?.genre)
        assertEquals("romantik", SmartQuery.parse("aşk şarkıları")?.mood)
    }
    @Test fun yeniVePopuler() {
        val r = SmartQuery.parse("yeni çıkan popüler rap şarkıları")!!
        assertTrue(r.newest); assertTrue(r.popular); assertEquals("rap", r.genre)
    }
    @Test fun ozet() = assertEquals("90'lar · Türkçe · hareketli · pop",
        SmartQuery.parse("90'lardan hareketli türkçe pop")!!.description())
}

class CrashLogSummaryTest {
    private val dev = "Sürüm 1 | Android 17 | Test"
    private val tr1 = listOf("java.io.IOException: Overpass 504", "\tat a.b(c:1)")

    @Test fun ayniHataToplanir() {
        var log = CrashLogger.compose("", "2026-01-01 10:00:00", "Sesli arama: zi", dev, tr1)
        log = CrashLogger.compose(log, "2026-01-01 10:00:05", "Sesli arama: ziy", dev, tr1)
        log = CrashLogger.compose(log, "2026-01-01 10:00:09", "Sesli arama: ziyn", dev, tr1)
        assertEquals(1, Regex("(?m)^===== ").findAll(log).count())
        assertTrue(log.startsWith("===== 2026-01-01 10:00:09 | Sesli arama: ziyn ×3 (ilk 2026-01-01 10:00:00)"))
    }
    @Test fun farkliHataAyriKayit() {
        var log = CrashLogger.compose("", "t1", "A", dev, tr1)
        log = CrashLogger.compose(log, "t2", "B", dev, listOf("java.lang.IllegalStateException"))
        log = CrashLogger.compose(log, "t3", "A", dev, tr1)
        assertEquals(3, Regex("(?m)^===== ").findAll(log).count())
        assertNotNull(log)
    }
}
