package com.novay.speed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RouteTest {
    private fun encode(p: List<Pair<Double, Double>>): String {
        val s = StringBuilder(); var a = 0L; var b = 0L
        fun put(v: Long) { var n = if (v < 0) (v shl 1).inv() else v shl 1; while (n >= 32) { s.append(((32 or (n and 31).toInt()) + 63).toChar()); n = n shr 5 }; s.append((n.toInt() + 63).toChar()) }
        for ((la, lo) in p) { val x = Math.round(la * 1e6); val y = Math.round(lo * 1e6); put(x - a); put(y - b); a = x; b = y }
        return s.toString()
    }

    @Test fun rotaOkunur() {
        val pts = listOf(51.70 to 10.25, 51.71 to 10.25, 51.71 to 10.26, 51.72 to 10.26, 51.72 to -0.5)
        val shape = org.json.JSONObject.quote(encode(pts))
        val r = Route.parse("""{"trip":{"legs":[{"shape":$shape,"maneuvers":[
            {"type":1,"begin_shape_index":0,"time":60,"street_names":["A"]},
            {"type":15,"begin_shape_index":1,"time":30,"street_names":["Hauptstraße","B 243","X"]},
            {"type":26,"begin_shape_index":2,"time":10,"roundabout_exit_count":2},
            {"type":27,"begin_shape_index":3,"time":50,"street_names":["Ausfahrt"]},
            {"type":4,"begin_shape_index":4,"time":0}]}]}}""", "Ev")
        assertEquals(5, r.lats.size); assertEquals(-0.5, r.lons[4], 1e-9)
        assertEquals(listOf(Turn.LEFT, Turn.ROUNDABOUT, Turn.ARRIVE), r.steps.map { it.turn })
        assertEquals(listOf("Hauptstraße / B 243", "Ausfahrt", "Ev"), r.steps.map { it.street })
        assertEquals("döner kavşakta 2. çıkıştan çık", r.steps[1].words)
        assertEquals(1113.2, r.steps[0].at, 1.0)
        assertEquals(150.0, r.secondsLeft(0.0), 0.1); assertEquals(120.0, r.secondsLeft(556.6), 0.5); assertEquals(0.0, r.secondsLeft(r.length), 0.1)
        org.json.JSONObject(r.geoJson())
    }

    @Test fun ayniYoldanDonus() {
        // Gidip aynı yoldan dönen rota: gidişte dönüş kısmına atlamamalı
        val la = doubleArrayOf(51.70, 51.705, 51.71, 51.705, 51.70); val r = Route(la, DoubleArray(5) { 10.25 }, emptyList(), listOf(0.0 to 0.0))
        val f = RouteFollower(r)
        f.update(51.7001, 10.25); assertTrue(f.at < 50); f.update(51.702, 10.25); assertEquals(222.0, f.at, 5.0)
        for (i in 3..10) f.update(51.70 + i * 0.001, 10.25)
        for (i in 9 downTo 5) f.update(51.70 + i * 0.001, 10.25)
        assertTrue("${f.at}", f.at > 1_500)
    }

    @Test fun adresSonuclari() {
        val h = RouteService.parseHits("""{"features":[{"geometry":{"coordinates":[10.18,51.89],"type":"Point"},"type":"Feature","properties":{"name":"Seesen","postcode":"38723","country":"Deutschland"}},
            {"geometry":{"coordinates":[10.2,51.7],"type":"Point"},"type":"Feature","properties":{"street":"Hauptstraße","housenumber":"3","city":"Osterode","country":"Deutschland"}}]}""")
        assertEquals("Seesen", h[0].name); assertEquals(51.89, h[0].lat, 0.0); assertEquals("Hauptstraße 3", h[1].name); assertEquals("Osterode, Deutschland", h[1].detail); assertEquals(Hit.Kind.HOUSE, h[1].kind)
        val u = RouteService.searchUrl("Köln & Dom", 51.72934, 10.25271); assertTrue(u, u.endsWith("q=K%C3%B6ln+%26+Dom&lat=51.73&lon=10.25"))
        assertTrue(java.net.URLDecoder.decode(RouteService.routeUrl(1.0, 2.0, 359.8f, h[0]), "UTF-8").contains("\"heading\":0"))
    }

    @Test fun mesafeYazilari() {
        assertEquals("10 m", Navigator.near(3.0)); assertEquals("130 m", Navigator.near(128.0)); assertEquals("450 m", Navigator.near(460.0)); assertEquals("1,2 km", Navigator.near(1_240.0)); assertEquals("62 km", Navigator.near(62_300.0))
        assertEquals("250 metre", Navigator.spoken(240.0)); assertEquals("1 kilometre", Navigator.spoken(990.0))
    }
}
