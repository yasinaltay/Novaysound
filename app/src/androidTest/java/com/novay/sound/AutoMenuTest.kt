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
        browser = MediaBrowser.Builder(ctx, token).buildAsync().get(30, TimeUnit.SECONDS)
    }

    @After fun release() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { browser.release() }
    }

    private fun children(id: String) =
        browser.getChildren(id, 0, 50, null).get(30, TimeUnit.SECONDS).value!!

    @Test fun ustSekmeler() {
        val root = browser.getLibraryRoot(null).get(30, TimeUnit.SECONDS).value!!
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
