package com.novay.sound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeedLimitsTest {
    private val p = com.novay.sound.util.SpeedLimits

    @Test fun sayi() { assertEquals(50, p.parse("50")); assertEquals(120, p.parse(" 120 ")) }
    @Test fun mil() = assertEquals(48, p.parse("30 mph"))
    @Test fun sinirsiz() { assertEquals(p.NONE, p.parse("none")); assertEquals(p.NONE, p.parse("DE:motorway")) }
    @Test fun ulkeKurallari() {
        assertEquals(50, p.parse("DE:urban")); assertEquals(100, p.parse("DE:rural"))
        assertEquals(90, p.parse("TR:rural")); assertEquals(120, p.parse("TR:motorway"))
    }
    @Test fun bolge() = assertEquals(30, p.parse("DE:zone30"))
    @Test fun cokluDeger() = assertEquals(70, p.parse("70;50"))
    @Test fun bilinmeyen() { assertNull(p.parse("signals")); assertNull(p.parse("")); assertNull(p.parse(null)) }
}

class SpeedLimitTagsTest {
    private val p = com.novay.sound.util.SpeedLimits
    @Test fun bolgeEtiketi() = assertEquals(30, p.fromTags(mapOf("highway" to "residential", "zone:maxspeed" to "DE:30")))
    @Test fun tipEtiketi() = assertEquals(50, p.fromTags(mapOf("maxspeed:type" to "DE:urban")))
    @Test fun oncelikMaxspeed() = assertEquals(70, p.fromTags(mapOf("maxspeed" to "70", "zone:maxspeed" to "DE:30")))
    @Test fun etiketYok() = assertNull(p.fromTags(mapOf("highway" to "residential")))
}
