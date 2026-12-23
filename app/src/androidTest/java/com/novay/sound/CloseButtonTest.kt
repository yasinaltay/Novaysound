package com.novay.sound

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.novay.sound.data.model.Song
import com.novay.sound.playback.PlaybackService
import com.novay.sound.playback.toMediaItem
import com.novay.sound.ui.MainActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** Bildirimdeki ✕: medya kartı gerçekten kalkıyor ve geri gelmiyor mu? */
@RunWith(AndroidJUnit4::class)
class CloseButtonTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext

    private fun cardShown() = ctx.getSystemService(NotificationManager::class.java).activeNotifications
        .any { it.id == DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID }

    private fun waitFor(seconds: Int, check: () -> Boolean): Boolean {
        repeat(seconds * 5) { if (check()) return true; Thread.sleep(200) }
        return check()
    }

    @Test fun carpiMedyaKartiniKaldirir() {
        inst.uiAutomation.executeShellCommand("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS").close()
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(3_000)
        lateinit var f: com.google.common.util.concurrent.ListenableFuture<MediaController>
        inst.runOnMainSync { f = MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync() }
        val c = f.get(30, TimeUnit.SECONDS)
        inst.runOnMainSync {
            c.setMediaItems(listOf(Song("ornek1", "Kapatma denemesi", "Test", null, 200).toMediaItem()))
            c.prepare(); c.play()
        }
        assertTrue("Kart hiç görünmedi", waitFor(20) { cardShown() })
        inst.runOnMainSync { c.sendCustomCommand(SessionCommand(PlaybackService.CMD_CLOSE, Bundle.EMPTY), Bundle.EMPTY) }
        assertTrue("Kart kapanmadı", waitFor(5) { !cardShown() })
        Thread.sleep(5_000)
        assertFalse("Kart geri geldi", cardShown())
        inst.runOnMainSync { c.release() }
    }
}
