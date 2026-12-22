package com.novay.sound.playback

import kotlinx.coroutines.flow.MutableSharedFlow

/** Müzik servisindeki komut motorundan telefondaki ekrana kısa mesajlar ("bulunamadı" gibi). */
object VoiceFeedback {
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
}
