package com.novay.sound

import android.content.ComponentName
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.novay.sound.playback.LibraryTree
import com.novay.sound.playback.PlaybackService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** Müzik servisine Android Auto gibi bağlanır: servis açılıyor mu, menü (sekmeler) doğru mu? */
@RunWith(AndroidJUnit4::class)
class AutoMenuTest {
    private lateinit var browser: MediaBrowser

    @Before fun connect() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        lateinit var f: com.google.common.util.concurrent.ListenableFuture<MediaBrowser>
        InstrumentationRegistry.getInstrumentation().runOnMainSync { f = MediaBrowser.Builder(ctx, token).buildAsync() }
        browser = f.get(30, TimeUnit.SECONDS)
    }

    @After fun release() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { browser.release() }
    }

    /** Media3 komutları ana iş parçacığında çağrılmalı; sonucu test iş parçacığında bekle. */
    private fun <T> onMain(call: () -> com.google.common.util.concurrent.ListenableFuture<T>): T {
        lateinit var future: com.google.common.util.concurrent.ListenableFuture<T>
        InstrumentationRegistry.getInstrumentation().runOnMainSync { future = call() }
        return future.get(30, TimeUnit.SECONDS)
    }

    private fun children(id: String) =
        onMain { browser.getChildren(id, 0, 50, null) }.value!!

    @Test fun ustSekmeler() {
        val root = onMain { browser.getLibraryRoot(null) }.value!!
        assertEquals(LibraryTree.ROOT, root.mediaId)
        val tabs = children(LibraryTree.ROOT).map { it.mediaMetadata.title.toString() }
        assertEquals(listOf("Ana sayfa", "Radyo", "Favoriler", "İndirilenler"), tabs)
    }

    @Test fun anaSayfaYolculukListeleri() {
        val ids = children(LibraryTree.TAB_HOME).map { it.mediaId }
        assertTrue(ids.contains(LibraryTree.TRIP_PREFIX + 30))
        assertTrue(ids.contains(LibraryTree.SHUFFLE_FAV))
    }
}
