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

    /** Telefonun ses çözücüsü ya da ses çıkışı hata verdi (Media3 kodları 4000-5999): internetle ilgisi yok. */
    fun isDeviceError(errorCode: Int): Boolean = errorCode in 4000..5999

    /** 2, 4, 8, 8 sn */
    fun delayMs(attempt: Int): Long = (2_000L shl attempt.coerceIn(0, 2))
}

/**
 * Ses çözücüsü çökünce şarkıyı atlamadan yeniden başlatır: önce kaldığı yerden, yine olursa 1 sn ileriden
 * (kayıttaki bozuk yeri geçmek için). Aynı yerde üçüncü hatada vazgeçer.
 */
class DecoderRetry {
    private var id: String? = null
    private var positionMs = 0L
    private var tries = 0

    /** Devam edilecek konum; null: bu şarkı çalınamıyor. */
    fun next(songId: String, atMs: Long): Long? {
        // Son hatadan beri en az 30 sn çaldıysa bu yeni bir hatadır
        if (songId != id || kotlin.math.abs(atMs - positionMs) > 30_000) tries = 0
        id = songId
        positionMs = atMs
        return when (tries++) {
            0 -> atMs
            1 -> atMs + 1_000
            else -> null
        }
    }
}
