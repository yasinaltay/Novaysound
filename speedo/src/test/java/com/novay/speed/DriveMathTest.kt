package com.novay.speed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveMathTest {
    private val lat = 51.72
    private val lon = 10.25
    /** Kuzeye metre. */
    private fun north(m: Double) = lat + m / 111_195.0

    /** Saniyede 20 m (72 km/h) giden araba. */
    private fun drive(t: TripMeter, seconds: Int, from: Long = 1_000_000, start: Double = 0.0) {
        for (s in 0..seconds) t.onFix(north(start + s * 20.0), lon, 72f, from + s * 1000L)
    }

    @Test fun mesafeToplanir() { val t = TripMeter(); drive(t, 100); assertEquals(2000.0, t.meters, 5.0) }

    @Test fun dururkenTitremeSayilmaz() {
        val t = TripMeter()
        for (s in 0..600) t.onFix(north(if (s % 2 == 0) 0.0 else 4.0), lon, 0f, 1_000_000 + s * 1000L)
        assertEquals(0.0, t.meters, 0.0)
        assertEquals(10, t.minutes(1_000_000 + 600_000))
    }

    @Test fun tunelKusUcusuEklenir() {
        val t = TripMeter(); drive(t, 10)
        t.onFix(north(1400.0), lon, 72f, 1_000_000 + 70_000)
        assertEquals(1400.0, t.meters, 5.0)
    }

    @Test fun gpsSicramasiSayilmaz() {
        val t = TripMeter(); drive(t, 10)
        t.onFix(north(5000.0), lon, 72f, 1_000_000 + 11_000)
        assertEquals(200.0, t.meters, 2.0)
    }

    @Test fun kisaMoladaDevamUzunMoladaYeni() {
        val a = TripMeter(); drive(a, 100)
        val son = 1_100_000L
        val b = TripMeter(a.save())
        assertEquals(2000.0, b.metersAt(son + 60_000), 5.0)
        drive(b, 50, son + 10 * 60_000, 2000.0)
        assertEquals(3000.0, b.meters, 10.0)
        val c = TripMeter(a.save())
        assertEquals(0.0, c.metersAt(son + 31 * 60_000), 0.0)
        drive(c, 50, son + 31 * 60_000, 2000.0)
        assertEquals(1000.0, c.meters, 5.0)
    }

    @Test fun bitenYolculukGecmiseYazilir() {
        val son = ArrayList<Trip>()
        val t = TripMeter(null) { son += it }
        drive(t, 100)
        assertTrue(son.isEmpty())
        assertEquals(72, TripMeter.peek(t.save())!!.max)
        drive(TripMeter(t.save()) { son += it }, 5, 1_100_000 + 31 * 60_000, 9000.0)
        val y = son.single()
        assertEquals(2000.0, y.meters, 5.0); assertEquals(72, y.max); assertEquals(1, y.minutes); assertEquals(72, y.average)
        assertEquals(y.copy(meters = 2000.0), Trip.parse(y.save())!!.copy(meters = 2000.0))
        assertEquals(null, Trip.parse("a;b")); assertEquals(null, Trip.parse(""))
        // Kısa yolculuk yazılmaz
        val kisa = ArrayList<Trip>(); val k = TripMeter(null) { kisa += it }
        drive(k, 5); drive(k, 5, 1_000_000 + 40 * 60_000); assertTrue(kisa.isEmpty())
    }

    @Test fun gunesDogdumu() {
        // Osterode, 30 Aralık 2026: güneş yaklaşık 07:27'de doğar, 15:14'te batar (UTC)
        val gun = 1_798_588_800_000L
        fun up(h: Int, m: Int) = Sun.isUp(51.73, 10.25, gun + (h * 60 + m) * 60_000L)
        assertFalse(up(7, 5)); assertTrue(up(7, 50)); assertTrue(up(11, 0)); assertTrue(up(14, 50)); assertFalse(up(15, 40)); assertFalse(up(0, 0))
    }

    @Test fun uyariPayi() {
        assertTrue(DashModel(speed = 101, hasFix = true, limit = 100, tolerance = 0).over)
        assertFalse(DashModel(speed = 110, hasFix = true, limit = 100, tolerance = 10).over)
    }

    @Test fun haftalikToplam() {
        val now = System.currentTimeMillis()
        val w = Week.of(listOf(Trip(now, now, 1_000.0, 0), Trip(now, now, 500.0, 0), Trip(now - 10 * 86_400_000L, now, 9_000.0, 0)), now)
        assertEquals(7, w.size); assertEquals(1_500.0, w.last().second, 0.0); assertEquals(1_500.0, w.sumOf { it.second }, 0.0)
    }

    @Test fun novaySoundSurumu() {
        assertTrue(MusicLink.hearsUs("0.27.0")); assertTrue(MusicLink.hearsUs("0.30")); assertTrue(MusicLink.hearsUs("1.0.0"))
        assertFalse(MusicLink.hearsUs("0.26.5")); assertFalse(MusicLink.hearsUs(""))
    }

    @Test fun bozukKayit() { assertEquals(0.0, TripMeter("a;b;c").meters, 0.0); assertEquals(0.0, TripMeter("").meters, 0.0) }

    @Test fun ibreYumusakVarir() {
        val s = Smoother()
        assertTrue(s.step(100f, 0.033f)); assertTrue(s.value in 1f..40f)
        var n = 0
        while (s.step(100f, 0.033f)) n++
        assertEquals(100f, s.value, 0f); assertTrue(n < 60)
        assertFalse(s.step(100f, 0.033f))
    }

    @Test fun yazilar() {
        assertEquals("9,8 km", Format.km(9_800.0)); assertEquals("0,0 km", Format.km(0.0)); assertEquals("124 km", Format.km(123_900.0))
        assertEquals("52 dk", Format.minutes(52)); assertEquals("1 sa 5 dk", Format.minutes(65))
        assertEquals("1:04", Format.time(64_000)); assertEquals("1:01:01", Format.time(3_661_000))
    }

    @Test fun sinirAsimi() {
        assertFalse(DashModel(speed = 103, hasFix = true, limit = 100).over)
        assertTrue(DashModel(speed = 104, hasFix = true, limit = 100).over)
        assertFalse(DashModel(speed = 200, hasFix = true, limit = SpeedLimits.NONE).over)
        assertFalse(DashModel(speed = 200, hasFix = true).over)
    }

    @Test fun sarkiAdi() {
        assertEquals("A" to "B", MusicLink.texts(false, "A", "B", "112 km/h · Sınır 100"))
        assertEquals("Şarkı" to "Radyo X", MusicLink.texts(true, "Radyo X", null, "Şarkı"))
        assertEquals("Radyo X" to "Radyo", MusicLink.texts(true, "Radyo X", null, "♪ söz"))
        assertEquals("Radyo X" to "Radyo", MusicLink.texts(true, "Radyo X", null, "86 km/h"))
    }

    @Test fun tasarimAnahtari() {
        Design.entries.forEach { assertEquals(it, Design.of(it.key)) }
        assertEquals(Design.WAVES, Design.of(null)); assertEquals(Design.WAVES, Design.of("eski"))
    }
}
