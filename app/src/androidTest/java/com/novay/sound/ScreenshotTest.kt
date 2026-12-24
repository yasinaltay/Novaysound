package com.novay.sound

import android.content.ComponentName
import android.content.Intent
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.novay.sound.data.db.AppDatabase
import com.novay.sound.data.db.entity.SongEntity
import com.novay.sound.data.model.toSong
import com.novay.sound.playback.PlaybackService
import com.novay.sound.playback.toMediaItem
import com.novay.sound.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** Ana ekranları açar, dolaşır ve görüntülerini kaydeder: ekran açılmıyorsa ya da düğme yoksa yayın durur. */
@RunWith(AndroidJUnit4::class)
class ScreenshotTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private val dir = "/data/local/tmp/ekranlar"

    private fun shot(name: String) {
        device.waitForIdle(3_000)
        Thread.sleep(1_200)
        device.executeShellCommand("screencap -p $dir/$name.png")
    }

    /** Test aracı ekranın eski halini hatırlayabiliyor: bilgiyi her denemede tazele. */
    private fun fresh() { if (android.os.Build.VERSION.SDK_INT >= 34) inst.uiAutomation.clearCache() }

    private fun seen(what: androidx.test.uiautomator.BySelector, there: Boolean = true, ms: Long = 8_000): Boolean {
        val end = System.currentTimeMillis() + ms
        do { fresh(); if (device.hasObject(what) == there) return true; Thread.sleep(250) } while (System.currentTimeMillis() < end)
        return false
    }

    /** Ekran geçişinde bulunan öğe eskiyebilir: konumunu alıp dokun, eskidiyse yeniden bul. */
    private fun tap(text: String) {
        repeat(4) {
            fresh()
            val at = try {
                (device.wait(Until.findObject(By.text(text)), 5_000) ?: device.wait(Until.findObject(By.desc(text)), 3_000))?.visibleCenter
            } catch (e: StaleObjectException) { null }
            if (at != null) { device.click(at.x, at.y); device.waitForIdle(2_000); return }
            Thread.sleep(500)
        }
        throw AssertionError("Ekranda yok: $text")
    }

    /** Alt menü sekmesi: aynı yazı ekranda başka yerde de olabilir, en alttakine dokun. */
    private fun tab(text: String) {
        repeat(4) {
            fresh()
            val at = try { device.wait(Until.findObjects(By.text(text)), 5_000)?.maxByOrNull { it.visibleCenter.y }?.visibleCenter }
                catch (e: StaleObjectException) { null }
            if (at != null) { device.click(at.x, at.y); device.waitForIdle(2_000); return }
            Thread.sleep(500)
        }
        throw AssertionError("Sekme yok: $text")
    }

    /** Sağlanmazsa ekranı kaydedip testi düşürür. */
    private fun expect(message: String, ok: Boolean) {
        if (!ok) shot("hata")
        assertTrue(message, ok)
    }

    @Test fun ekranlar() {
        device.executeShellCommand("mkdir -p $dir")
        // Günümüz telefonu boyutu (411 dp genişlik)
        device.executeShellCommand("wm size 1080x2340")
        device.executeShellCommand("wm density 420")
        Thread.sleep(2_000)
        device.executeShellCommand("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS")
        val songs = listOf(
            "Işıltılı Gece" to "Örnek Sanatçı", "Yol Şarkısı" to "Deneme Grubu", "Çok Uzun Bir Şarkı Adı Ekrana Sığmayabilir" to "Uzun İsimli Orkestra",
            "Şehir Işıkları" to "Örnek Sanatçı", "Deniz Kokusu" to "Kıyı", "Sabah" to "Deneme Grubu", "Üç Köprü" to "Kıyı"
        ).mapIndexed { i, (t, a) ->
            SongEntity("ornek$i", t, a, null, 180L + i * 7, likedAt = if (i % 2 == 0) 1_000L + i else null,
                lastPlayedAt = System.currentTimeMillis() - i * 60_000, playCount = 9 - i)
        }
        Room.databaseBuilder(ctx, AppDatabase::class.java, AppDatabase.NAME).addMigrations(AppDatabase.MIGRATION_1_2).build().apply {
            runBlocking { songDao().insertAll(songs) }
            close()
        }
        lateinit var f: com.google.common.util.concurrent.ListenableFuture<MediaController>
        inst.runOnMainSync { f = MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync() }
        val c = f.get(30, TimeUnit.SECONDS)
        inst.runOnMainSync { c.setMediaItems(songs.map { it.toSong().toMediaItem() }) }

        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertTrue(device.wait(Until.hasObject(By.text("Karışık favoriler")), 20_000))
        shot("1_ana_sayfa")
        device.swipe(device.displayWidth / 2, device.displayHeight * 6 / 10, device.displayWidth / 2, device.displayHeight / 5, 20)
        shot("2_ana_sayfa_alt")

        tab("Kitaplık")
        shot("3_kitaplik")
        device.wait(Until.findObject(By.desc("Seçenekler")), 5_000).click()
        shot("4_sarki_menusu")
        tap("Bu şarkıyı bir daha önerme")

        // Sekmenin içindeki sayfadan sekmeye basınca sekmenin ilk sayfasına dönülür
        tap("İstatistikler")
        assertTrue("İstatistik açılmadı", device.wait(Until.gone(By.desc("Kelime defterim")), 8_000))
        shot("4b_istatistik")
        tab("Kitaplık")
        assertTrue("Kitaplığa dönülmedi", device.wait(Until.hasObject(By.desc("Kelime defterim")), 8_000))

        tab("Ana sayfa")
        // Açık olan sekmeye üst üste basmak sayfayı bozmaz, en üste çıkarır
        repeat(3) { tab("Ana sayfa") }
        assertTrue("Ana sayfa en üste çıkmadı", device.wait(Until.hasObject(By.desc("Ayarlar")), 8_000))
        tap("Ayarlar")
        shot("5_ayarlar")
        tap("Görünüm")
        shot("6_ayarlar_gorunum")
        tap("Yeşil")
        tap("Mor")
        tap("Karanlık")
        shot("7_koyu_tema_mor")
        tap("Pembe")
        tab("Ana sayfa")
        shot("8_ana_sayfa_koyu")
        // Mini oynatıcıdan tam ekran oynatıcı. Birkaç kez aç kapat: geri tuşu her seferinde yalnız en üsttekini kapatmalı
        repeat(5) { round ->
            assertTrue(seen(By.desc("Sonraki")))
            tab("Işıltılı Gece")
            expect("Oynatıcı açılmadı $round", seen(By.text("Sözler")))
            if (round == 0) shot("9_oynatici")
            tap("Sıra")
            expect("Sıra açılmadı $round", seen(By.text("Tanıdık")))
            if (round == 0) shot("9b_sira")
            device.pressBack()
            // "Benzer" sıra penceresinde de var: pencere tamamen kapanmadan dokunma
            expect("Sıra kapanmadı $round", seen(By.text("Tanıdık"), there = false))
            expect("Sırayla birlikte oynatıcı da kapandı $round", seen(By.text("Sözler")))
            tap("Benzer")
            if (round == 0) shot("9c_benzer")
            device.pressBack()
            expect("Oynatıcı kapanmadı $round", seen(By.text("Sözler"), there = false))
            expect("Geri tuşu uygulamadan çıktı $round", seen(By.text("Kitaplık")))
        }
        tab("Radyo")
        shot("a_radyo")
        tab("Ara")
        shot("b_ara")
        inst.runOnMainSync { c.release() }
    }
}
