package com.novay.sound

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import android.content.Intent
import com.novay.sound.ui.MainActivity
import com.novay.sound.voice.WakeService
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
            // Mikrofon düğmesi (Novay Hız): söz söylenmeden komut beklenir, gelmezse kapanır
            assertEquals(listOf<WakeEngine.Event>(WakeEngine.Event.Woke), e.wake())
            assertTrue(e.wake().isEmpty())
            assertEquals(listOf(VoiceAction.Play("tarkan çal")), e.hear("s1").commands())
            e.wake()
            val quiet = ArrayList<WakeEngine.Event>()
            repeat(90) { quiet += e.feed(ShortArray(1_600), 1_600) }
            assertEquals(listOf<WakeEngine.Event>(WakeEngine.Event.Slept(true)), quiet)
        }
        VoiceModel.delete(ctx)
    }

    /** Ayarlardan aç: izin var, model iner, telefon şarjda (sanal telefon hep şarjda) -> servis dinlemeye başlar. */
    @Test fun ayarlardanAcilincaDinler() {
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        fun fresh() { if (android.os.Build.VERSION.SDK_INT >= 34) inst.uiAutomation.clearCache() }
        fun shot(name: String) { Thread.sleep(500); device.executeShellCommand("screencap -p /data/local/tmp/ekranlar/$name.png") }
        fun waitFor(what: String, ms: Long, ok: () -> Boolean) {
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) { fresh(); if (runCatching(ok).getOrDefault(false)) return; Thread.sleep(300) }
            shot("hata_hey_novay")
            throw AssertionError(what)
        }
        fun tap(sel: BySelector, swipe: Boolean = false) = waitFor("Ekranda yok: $sel", 25_000) {
            val o = device.findObject(sel)
            if (o == null) { if (swipe) device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 2, 40); false }
            else { val c = o.visibleCenter; device.click(c.x, c.y); true }
        }
        device.executeShellCommand("mkdir -p /data/local/tmp/ekranlar")
        listOf("RECORD_AUDIO", "POST_NOTIFICATIONS").forEach { device.executeShellCommand("pm grant ${ctx.packageName} android.permission.$it") }
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        tap(By.desc("Ayarlar"))
        tap(By.text("Sesli komut"), swipe = true)
        Thread.sleep(1_000)
        // Açılan bölüm mini oynatıcının altında kalabilir: yukarı kaydır
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 3, 40)
        Thread.sleep(1_000)
        tap(By.checkable(true), swipe = true)
        waitFor("Dinleme başlamadı: ${WakeService.state.value}", 120_000) { WakeService.state.value == WakeService.State.LISTENING }
        // Fiş çekilince durur; "Uygulama ekrandayken" seçilince pilde de dinler ama ekrandan çıkınca durur
        fun state(what: String, s: WakeService.State) = waitFor("$what: ${WakeService.state.value}", 30_000) { WakeService.state.value == s }
        device.executeShellCommand("dumpsys battery unplug")
        state("Fiş çekildi, durmadı", WakeService.State.OFF)
        tap(By.text("Uygulama ekrandayken"), swipe = true)
        state("Ekrandayken başlamadı", WakeService.State.LISTENING)
        device.pressHome()
        state("Ekrandan çıkınca durmadı", WakeService.State.OFF)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        state("Dönünce başlamadı", WakeService.State.LISTENING)
        // Seçenek satırı yana kayar
        fun chip(text: String) = waitFor("$text seçeneği yok", 40_000) {
            val o = device.findObject(By.text(text))?.visibleCenter
            if (o != null && o.x in 30..device.displayWidth - 30) { device.click(o.x, o.y); true }
            else {
                val y = listOf("Uygulama ekrandayken", "Android Auto'ya bağlıyken", "Şarjdayken", "Her zaman").firstNotNullOfOrNull { device.findObject(By.text(it)) }?.visibleCenter?.y
                if (y != null) device.swipe(device.displayWidth * 3 / 4, y, device.displayWidth / 3, y, 30)
                false
            }
        }
        // Araba yokken mikrofon kapalı bekler, bağlanınca açılır, ayrılınca kapanır; uygulama ekranda olmasa da
        chip("Android Auto'ya bağlıyken")
        state("Beklemeye geçmedi", WakeService.State.STANDBY)
        shot("h4_auto_bekliyor")
        device.pressHome()
        Thread.sleep(2_000)
        com.novay.sound.voice.CarLink.connected.value = true
        state("Arabaya bağlanınca dinlemedi", WakeService.State.LISTENING)
        com.novay.sound.voice.CarLink.connected.value = false
        state("Arabadan ayrılınca durmadı", WakeService.State.STANDBY)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        chip("Her zaman")
        Thread.sleep(1_500)
        state("Pilde başlamadı", WakeService.State.LISTENING)
        assertTrue(WakeService.listenNow())
        state("Düğmeyle dinlemedi", WakeService.State.AWAKE)
        state("Komut gelmeyince kapanmadı", WakeService.State.LISTENING)
        shot("h1_hey_novay_ayar")
        // Cevap örneği: önce dalga, sonra anlaşılan komut. Seçenek değişince de çökmez
        fun sample(name: String) {
            tap(By.text("Örneği göster"), swipe = true)
            waitFor("Dalga görünmedi", 5_000) { device.hasObject(By.text("Seni dinliyorum…")) }
            shot("h3_dalga_$name")
            waitFor("Sonuç görünmedi", 5_000) { device.hasObject(By.text("✓ Sonraki şarkı")) }
            waitFor("Dalga kapanmadı", 8_000) { !device.hasObject(By.text("✓ Sonraki şarkı")) }
        }
        sample("ses")
        tap(By.text("Konuşma"), swipe = true)
        Thread.sleep(1_500)
        sample("konusma")
        assertEquals("Konuşma cevabı mikrofonu durdurmamalı", WakeService.State.LISTENING, WakeService.state.value)
        // Uygulama ekrandan çıkınca da sürmeli
        device.pressHome()
        Thread.sleep(3_000)
        assertEquals(WakeService.State.LISTENING, WakeService.state.value)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).setAction("com.novay.sound.action.CAR_MODE").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        waitFor("Araç modunda bilgi yok", 15_000) { device.hasObject(By.textContains("Hey Novay")) }
        shot("h2_arac_modu")
        // Kapatılınca mikrofon bırakılır
        device.executeShellCommand("cmd statusbar collapse")
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        tap(By.desc("Ayarlar"))
        tap(By.text("Sesli komut"), swipe = true)
        Thread.sleep(1_000)
        // Açılan bölüm mini oynatıcının altında kalabilir: yukarı kaydır
        device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 3, 40)
        Thread.sleep(1_000)
        tap(By.checkable(true), swipe = true)
        device.executeShellCommand("dumpsys battery reset")
        waitFor("Kapatılınca durmadı", 10_000) { WakeService.state.value == WakeService.State.OFF }
        device.pressHome()
    }
}
