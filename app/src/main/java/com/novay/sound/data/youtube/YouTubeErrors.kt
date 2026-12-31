package com.novay.sound.data.youtube

/** YouTube Music kapalıyken aramalar normal YouTube'dan yapılır; bir süre sonra yeniden denenir. Saf mantık. */
class MusicGate(private val now: () -> Long = System::currentTimeMillis) {
    @Volatile private var closedUntil = 0L
    val open get() = now() >= closedUntil
    fun close() { closedUntil = now() + PAUSE_MS }
    fun reset() { closedUntil = 0L }

    companion object { const val PAUSE_MS = 15 * 60_000L }
}

/** YouTube hatalarını tanır ve kullanıcıya anlaşılır biçimde yazar. */
object YouTubeErrors {
    /** Google, JSON yerine "çok fazla istek" gibi bir web sayfası gönderdi. */
    fun isRefused(e: Throwable): Boolean = chain(e).any {
        it is org.schabi.newpipe.extractor.exceptions.ReCaptchaException || it.message.orEmpty().contains("Got HTML document")
    }

    /** Şarkı YouTube'da yok ya da oturum açmadan çalınmıyor; yeniden denemek işe yaramaz. */
    fun isUnavailable(e: Throwable?): Boolean = e != null && chain(e).any {
        it is org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
    }

    fun text(e: Throwable): String = when {
        isRefused(e) -> "YouTube şu an cevap vermiyor. Birkaç dakika sonra yeniden dene."
        isUnavailable(e) -> "Bu içerik YouTube'da artık yok ya da burada açılmıyor."
        chain(e).any { it is java.net.UnknownHostException || it is java.net.ConnectException } -> "İnternet bağlantısı yok."
        chain(e).any { it is java.io.InterruptedIOException } -> "İnternet çok yavaş, cevap gelmedi. Yeniden dene."
        e is Shown -> e.message.orEmpty()
        else -> "YouTube'dan okunamadı. Biraz sonra yeniden dene."
    }

    /** Mesajı olduğu gibi gösterilecek hata. */
    class Shown(message: String) : Exception(message)

    private fun chain(e: Throwable) = generateSequence(e) { it.cause }.take(12)
}
