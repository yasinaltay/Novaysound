package com.novay.sound

import com.novay.sound.data.lyrics.LrcParser
import com.novay.sound.data.model.Song
import com.novay.sound.data.share.PlaylistCodec
import com.novay.sound.update.Versions
import com.novay.sound.data.radio.popularRank
import com.novay.sound.data.radio.rankStations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {
    @Test fun zamanlarVeSatirlarOkunur() {
        val lines = LrcParser.parse("[00:12.50]Merhaba\n[01:02.00][01:30.10]Nakarat\nzamansız satır")
        assertEquals(listOf(12_500L, 62_000L, 90_100L), lines.map { it.timeMs })
        assertEquals(listOf("Merhaba", "Nakarat", "Nakarat"), lines.map { it.text })
    }

    @Test fun offsetEtiketiUygulanir() {
        assertEquals(listOf(9_500L), LrcParser.parse("[offset:+500]\n[00:10.00]a").map { it.timeMs })
        assertEquals(listOf(10_500L), LrcParser.parse("[offset:-500]\n[00:10.00]a").map { it.timeMs })
    }

    @Test fun bosMetinBosListe() = assertTrue(LrcParser.parse("").isEmpty())
}

class VersionsTest {
    @Test fun sayisalKarsilastirma() {
        assertTrue(Versions.isNewer("0.10.0", "0.9.3"))
        assertTrue(Versions.isNewer("v1.0", "0.9.9"))
        assertFalse(Versions.isNewer("0.9.1", "0.9.1"))
        assertFalse(Versions.isNewer("0.9.0", "0.9.1"))
    }
}

class PlaylistCodecTest {
    private val songs = listOf(
        Song("abc123", "Git", "Blok3", null, 159),
        Song("local:5", "Yerel", "Ben", null, 100),
        Song("radio:x", "Kral FM", "Canlı", null, 0, streamUrl = "https://x"),
        Song("def456", "Kayıp Kalp", "Blok3", null, 154)
    )

    @Test fun gidipGelir() {
        val link = PlaylistCodec.encode("Yol listesi", songs)
        assertTrue(link.startsWith(PlaylistCodec.PREFIX))
        val (name, back) = PlaylistCodec.decode("Bak bu listeye: $link 🎵")!!
        assertEquals("Yol listesi", name)
        // yerel dosya ve radyo paylaşılmaz
        assertEquals(listOf("abc123", "def456"), back.map { it.id })
        assertEquals("Kayıp Kalp", back[1].title)
    }

    @Test fun bozukLinkNull() = assertNull(PlaylistCodec.decode(PlaylistCodec.PREFIX + "bozukveri!!"))
}

class RadioRankTest {
    @Test fun turkceHarflerSadelesir() {
        assertEquals("superfm", com.novay.sound.data.radio.radioKey("Süper FM"))
        assertEquals("1live", com.novay.sound.data.radio.radioKey("1LIVE"))
    }

    @Test fun populerIstasyonlarSiralanir() {
        val tr = com.novay.sound.data.radio.RadioCountry.TR
        assertEquals(0, tr.popularRank("Kral FM"))
        assertTrue(tr.popularRank("Süper FM") in 0..5)
        assertEquals(-1, tr.popularRank("Mahalle Radyosu"))
        assertEquals(0, com.novay.sound.data.radio.RadioCountry.DE.popularRank("1LIVE"))
    }

    @Test fun anaIstasyonAltKanaldanAyrilir() {
        fun main(n: String, p: String) = com.novay.sound.data.radio.isMainStation(n, p)
        assertTrue(main("Kral FM", "kralfm"))
        assertTrue(main("KRAL FM 92.0", "kralfm"))
        assertTrue(main("Radyo D", "radyod"))
        assertTrue(main("PowerTürk", "powerturk"))
        assertFalse(main("PowerTürk Dans", "powerturk"))
        assertFalse(main("Kral FM Akustik", "kralfm"))
        assertFalse(main("Radyo Dance", "radyod"))
    }

    @Test fun enUnludenAsagiya() {
        // isim -> dinlenme puanı (PowerTürk Dans en çok tıklanan olsa da ana istasyonların arkasına düşer)
        val list = listOf("PowerTürk Dans" to 900L, "Süper FM" to 300L, "Mahalle Radyosu" to 50L, "Kral FM" to 200L, "PowerTürk" to 100L)
        val ranked = with(com.novay.sound.data.radio.RadioCountry.TR) { rankStations(list, { it.first }, { it.second }) }.map { it.first }
        assertEquals(listOf("Kral FM", "PowerTürk", "Süper FM", "PowerTürk Dans", "Mahalle Radyosu"), ranked)
    }
}

class QuickPickFilterTest {
    private fun junk(t: String) = com.novay.sound.data.smart.PlaylistGenerator.isJunkTitle(t)

    @Test fun sarkiOlmayanlarElenir() {
        listOf("Türkçe Pop Mix 2026", "Blok3 - Git (Slowed + Reverb)", "1 Saat Arabesk", "Tarkan Full Album",
            "Kuzu Kuzu Karaoke", "Git (Sped Up)", "Yağmur Sesi 10 Hours").forEach { assertTrue(it, junk(it)) }
    }

    @Test fun normalSarkilarKalir() {
        listOf("Git", "Kayıp Kalp", "Kuzu Kuzu", "Gel Gör Beni Aşk Neyledi", "Bir Derdim Var").forEach { assertFalse(it, junk(it)) }
    }
}

class JunkFilterTest {
    @org.junit.Test fun lengths() {
        org.junit.Assert.assertTrue(com.novay.sound.util.JunkFilter.isSongLength(0))
        org.junit.Assert.assertTrue(com.novay.sound.util.JunkFilter.isSongLength(200))
        org.junit.Assert.assertFalse(com.novay.sound.util.JunkFilter.isSongLength(3600))
        org.junit.Assert.assertFalse(com.novay.sound.util.JunkFilter.isSongLength(30))
    }
    @org.junit.Test fun titles() {
        org.junit.Assert.assertTrue(com.novay.sound.util.JunkFilter.isJunk("Türkçe Pop Mix 2025 - 2 Saat"))
        org.junit.Assert.assertFalse(com.novay.sound.util.JunkFilter.isJunk("Tarkan - Kuzu Kuzu"))
    }
}

class ConcertParseTest {
    @org.junit.Test fun sadeceDogruSanatci() {
        val repo = com.novay.sound.data.concerts.ConcertRepository(okhttp3.OkHttpClient(), kotlinx.serialization.json.Json { ignoreUnknownKeys = true })
        val body = """{"_embedded":{"events":[
          {"id":"1","name":"Tarkan Live","url":"u1","dates":{"start":{"localDate":"2027-03-01"}},
           "_embedded":{"attractions":[{"name":"Tarkan"}],"venues":[{"name":"Uber Arena","city":{"name":"Berlin"}}]}},
          {"id":"2","name":"Tarkan Tribute","url":"u2","dates":{"start":{"localDate":"2027-04-01"}},
           "_embedded":{"attractions":[{"name":"Cover Band"}],"venues":[{"name":"X","city":{"name":"Köln"}}]}}
        ]}}"""
        val list = repo.parse(body, "Tarkan", "DE")
        org.junit.Assert.assertEquals(1, list.size)
        org.junit.Assert.assertEquals("Berlin", list[0].city)
    }
}

class VoiceCommandTest {
    private fun n(s: String) = com.novay.sound.playback.VoiceCommand.normalize(s)
    private val V = com.novay.sound.playback.VoiceCommand
    @org.junit.Test fun sanatciSarkilari() {
        org.junit.Assert.assertEquals(listOf("tarkan"), V.artist(n("Tarkan'ın şarkılarını çal")))
        org.junit.Assert.assertEquals(listOf("müslüm gürses"), V.artist(n("Müslüm Gürses şarkıları")))
        org.junit.Assert.assertEquals(listOf("tarkanın", "tarka"), V.artist(n("tarkanın şarkıları")))
        org.junit.Assert.assertNull(V.artist(n("kuzu kuzu çal")))
    }
    @org.junit.Test fun ruhHali() {
        org.junit.Assert.assertEquals(com.novay.sound.data.smart.Mood.TURKU, V.mood(n("türkü çal")))
        org.junit.Assert.assertEquals(com.novay.sound.data.smart.Mood.TURKU, V.mood(n("Türküler")))
        org.junit.Assert.assertEquals(com.novay.sound.data.smart.Mood.KARADENIZ, V.mood(n("Karadeniz şarkıları çal")))
        org.junit.Assert.assertNull(V.mood(n("aşk olsun")))
        org.junit.Assert.assertNull(V.mood(n("Tarkan")))
        for (q in listOf("Raphael", "Partizan", "Halka", "Dersim"))
            org.junit.Assert.assertNull(q, V.mood(n(q)))
    }
    @org.junit.Test fun digerleri() {
        org.junit.Assert.assertTrue(V.isFavorites(n("favorilerimi çal")))
        org.junit.Assert.assertTrue(V.isFavorites(n("müzik çal").let { "" }))
        org.junit.Assert.assertTrue(V.isResume(n("kaldığım yerden devam et")))
        org.junit.Assert.assertFalse(V.isResume(n("Tarkan")))
        org.junit.Assert.assertTrue(V.isRadio(n("TRT FM aç")))
        org.junit.Assert.assertEquals("trt fm", V.stationQuery(n("TRT FM aç")))
        org.junit.Assert.assertEquals("tarkan", V.seedQuery(n("Tarkan radyosu")))
    }
}

class ArtworkUrlsTest {
    private val A = com.novay.sound.util.ArtworkUrls
    @org.junit.Test fun youtubeVideo() {
        org.junit.Assert.assertEquals("https://i.ytimg.com/vi/abcDEF12345/hq720.jpg", A.best("https://i.ytimg.com/vi/abcDEF12345/hqdefault.jpg?sqp=x"))
        org.junit.Assert.assertEquals("https://i.ytimg.com/vi/abcDEF12345/mqdefault.jpg", A.best("https://i.ytimg.com/vi/abcDEF12345/hqdefault.jpg", large = false))
        org.junit.Assert.assertEquals("https://i.ytimg.com/vi/abcDEF12345/mqdefault.jpg", A.candidates("https://i.ytimg.com/vi/abcDEF12345/hqdefault.jpg")[2])
    }
    @org.junit.Test fun youtubeMusic() {
        org.junit.Assert.assertEquals("https://lh3.googleusercontent.com/abc=w1080-h1080-l90-rj", A.best("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj"))
        org.junit.Assert.assertEquals("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj", A.best("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj", px = A.CARD))
    }
    @org.junit.Test fun digerleri() {
        org.junit.Assert.assertEquals("https://radio.example/logo.png", A.best("https://radio.example/logo.png"))
        org.junit.Assert.assertNull(A.best(null))
    }
}

