package com.novay.sound.playback

/** Oynatma hatasında ne yapılacağına karar veren saf mantık. */
object RetryPolicy {
    const val MAX_NETWORK_TRIES = 4
    /** Art arda bu kadar şarkı açılamazsa atlamayı bırak (tüm sırayı hızla tüketmesin). */
    const val MAX_SKIPS_IN_ROW = 5

    /** Geçici ağ sorunu mu (kopma, zaman aşımı, sunucu hatası)? Şarkı atlanmaz, yeniden denenir. */
    fun isTemporary(error: Throwable?, httpCode: Int?): Boolean {
        if (httpCode != null) return httpCode >= 500
        return generateSequence(error) { it.cause }.take(12).any {
            it is java.net.SocketException || it is java.net.UnknownHostException ||
                it is java.io.InterruptedIOException || it is javax.net.ssl.SSLException ||
                it is java.net.ProtocolException || it is java.io.EOFException
        }
    }

    /** 2, 4, 8, 8 sn */
    fun delayMs(attempt: Int): Long = (2_000L shl attempt.coerceIn(0, 2))
}
