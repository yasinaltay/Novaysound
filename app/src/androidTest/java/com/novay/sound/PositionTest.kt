package com.novay.sound

import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.provider.MediaStore
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.novay.sound.data.lyrics.LyricLine
import com.novay.sound.data.lyrics.Lyrics
import com.novay.sound.data.model.Song
import com.novay.sound.playback.PlaybackService
import com.novay.sound.playback.toMediaItem
import com.novay.sound.ui.MainActivity
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/** Gerçek bir ses dosyası çalarken süre, süre çubuğu ve sözler ilerliyor mu? Telefon ve TV arayüzünde. */
@RunWith(AndroidJUnit4::class)
class PositionTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private val dir = "/data/local/tmp/ekranlar"
    private lateinit var uri: android.net.Uri
    private lateinit var c: MediaController

    private fun shot(name: String) { Thread.sleep(500); device.executeShellCommand("screencap -p $dir/$name.png") }

    private fun fresh() { if (android.os.Build.VERSION.SDK_INT >= 34) inst.uiAutomation.clearCache() }

    private fun find(text: String, ms: Long = 10_000): android.graphics.Point {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            fresh()
            runCatching { (device.findObjects(By.text(text)) + device.findObjects(By.desc(text))).maxByOrNull { it.visibleCenter.y }?.visibleCenter }
                .getOrNull()?.let { return it }
            Thread.sleep(250)
        }
        shot("hata_konum")
        throw AssertionError("Ekranda yok: $text")
    }
    private fun tap(text: String) = find(text).let { device.click(it.x, it.y); device.waitForIdle(1_000) }

    /** Ekrandaki geçen süre (saniye): "1:30" toplamdan farklı olan süre yazısı. */
    private fun shownSeconds(): Int {
        val time = java.util.regex.Pattern.compile("\\d+:\\d\\d")
        repeat(20) {
            fresh()
            runCatching {
                device.findObjects(By.text(time)).filter { it.visibleCenter.y > 200 }.map { it.text }.firstOrNull { it != "1:30" }
            }.getOrNull()?.let { t -> return t.substringBefore(':').toInt() * 60 + t.substringAfter(':').toInt() }
            Thread.sleep(200)
        }
        shot("hata_konum")
        throw AssertionError("Geçen süre ekranda yok")
    }

    /** Görünen söz satırlarının numaraları. Liste kayarken bulunan öğe eskiyebilir: yeniden dene. */
    private fun lyricLines(): List<Int> {
        repeat(20) {
            fresh()
            runCatching {
                device.findObjects(By.textStartsWith("Deneme satırı")).map { it.text.removePrefix("Deneme satırı ").substringBefore(',').toInt() }
            }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
            Thread.sleep(100)
        }
        return emptyList()
    }

    private fun wav(seconds: Int): ByteArray {
        val rate = 8_000
        val data = rate * seconds
        val b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(rate).putInt(rate).putShort(1).putShort(8).put("data".toByteArray()).putInt(data)
        repeat(data) { b.put((128 + 20 * kotlin.math.sin(it * 0.3)).toInt().toByte()) }
        return b.array()
    }

    @Before fun hazirla() {
        device.executeShellCommand("mkdir -p $dir")
        device.executeShellCommand("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS")
        uri = ctx.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "novay_test_${System.currentTimeMillis()}.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
        })!!
        ctx.contentResolver.openOutputStream(uri)!!.use { it.write(wav(90)) }
        val id = "local:${uri.lastPathSegment}"
        val lyrics = Lyrics((0 until 45).map { LyricLine(it * 2_000L, "Deneme satırı $it, ekrana sığan bir söz") }, null, false, 99)
        File(ctx.filesDir, "lyrics").mkdirs()
        File(ctx.filesDir, "lyrics/${id.replace(':', '_')}.json").writeText(Json.encodeToString(Lyrics.serializer(), lyrics))
        val song = Song(id, "Konum Denemesi", "Test Sanatçısı", null, 90)
        lateinit var f: com.google.common.util.concurrent.ListenableFuture<MediaController>
        inst.runOnMainSync { f = MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync() }
        c = f.get(30, TimeUnit.SECONDS)
        inst.runOnMainSync {
            c.setMediaItems(listOf(song, song.copy(title = "İkinci Şarkı")).map { it.toMediaItem() })
            c.repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF
            c.prepare(); c.play()
        }
    }

    @After fun temizle() {
        inst.runOnMainSync { c.stop(); c.clearMediaItems(); c.release() }
        ctx.contentResolver.delete(uri, null, null)
        device.executeShellCommand("wm size reset")
        device.executeShellCommand("wm density reset")
        device.pressHome()
    }

    private fun open(tv: Boolean) = ctx.startActivity(Intent(ctx, MainActivity::class.java).putExtra("tv", tv)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))

    private fun assertAdvances(where: String) {
        val a = shownSeconds()
        Thread.sleep(4_000)
        val b = shownSeconds()
        assertTrue("$where: süre ilerlemiyor ($a -> $b)", b - a in 2..12)
    }

    @Test fun telefondaSureCubukVeSozlerIlerler() {
        device.executeShellCommand("wm size 1080x2340")
        device.executeShellCommand("wm density 420")
        Thread.sleep(2_000)
        open(tv = false)
        tap("Konum Denemesi")
        find("Sözler")
        assertAdvances("Telefon")
        shot("k1_telefon_calar")

        // Süre çubuğunu ortaya sürükle: 90 saniyelik şarkıda yaklaşık 45. saniye
        val before = shownSeconds()
        fresh()
        val y = find("1:30").y - (38 * 420 / 160)
        val left = 24 * 420 / 160 + 10
        val start = left + (device.displayWidth - 2 * left) * before / 90
        device.swipe(start, y, device.displayWidth / 2, y, 30)
        Thread.sleep(1_000)
        val after = shownSeconds()
        assertTrue("Sürükleme işlemedi ($before -> $after)", after in 35..60)
        assertAdvances("Sürükledikten sonra")

        tap("Sözler")
        Thread.sleep(1_500)
        val line = shownSeconds() / 2
        val visible = lyricLines()
        shot("k2_telefon_sozler")
        assertTrue("Söz ekranı şarkıyı izlemiyor: satır $line, görünen $visible", line in visible)

        inst.runOnMainSync { c.pause() }
        Thread.sleep(1_000)
        val p = shownSeconds()
        Thread.sleep(2_500)
        assertTrue("Duraklatınca süre durmadı", shownSeconds() == p)
        // Şarkı değişince ekran da değişir
        inst.runOnMainSync { c.seekToNextMediaItem() }
        find("İkinci Şarkı")
    }

    @Test fun tvdeSureVeSozlerIlerler() {
        device.executeShellCommand("wm size 1920x1080")
        device.executeShellCommand("wm density 320")
        Thread.sleep(2_000)
        open(tv = true)
        find("Favoriler")
        shot("k3_tv_ana_sayfa")
        tap("Çalıyor")
        find("Favorilere ekle")
        assertAdvances("TV")
        val line = shownSeconds() / 2
        val visible = lyricLines()
        shot("k4_tv_caliyor")
        assertTrue("TV sözleri şarkıyı izlemiyor: satır $line, görünen $visible", line in visible)
        Thread.sleep(8_000)
        shot("k5_tv_caliyor_sonra")
        // Sıra bilgisi yalnız değişince okunuyor: sonraki şarkı yine de görünmeli
        inst.runOnMainSync { c.seekToNextMediaItem() }
        find("İkinci Şarkı")
    }
}
