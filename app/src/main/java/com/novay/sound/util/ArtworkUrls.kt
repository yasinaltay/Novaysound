package com.novay.sound.util

/**
 * Kapak adresleri: kare ve yüksek çözünürlüklü sürümü seçer.
 * - YouTube Music (googleusercontent/ggpht): zaten kare, boyut parametresi büyütülür.
 * - YouTube video (i.ytimg.com): hqdefault/sddefault'ta üst-alt siyah bant var; bantsız hq720 (yoksa mqdefault)
 *   kullanılır, kare kırpma ekranda / ArtworkProvider'da yapılır.
 */
object ArtworkUrls {
    /** Liste kartı için yeterli kenar uzunluğu (piksel). */
    const val CARD = 544

    private val ytId = Regex("i\\.ytimg\\.com/(?:vi|vi_webp)/([A-Za-z0-9_-]{6,})/")
    private val gSize = Regex("=(?:w\\d+-h\\d+|s\\d+)[^/]*$")

    fun videoId(url: String?): String? = url?.let { ytId.find(it)?.groupValues?.get(1) }

    /** En iyi aday; [large] false ise küçük liste satırları için hafif sürüm. */
    fun best(url: String?, large: Boolean = true, px: Int = if (large) 1080 else 300): String? {
        if (url.isNullOrBlank()) return url
        if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
            return if (gSize.containsMatchIn(url)) url.replace(gSize, "=w$px-h$px-l90-rj") else url
        }
        val id = videoId(url) ?: return url
        return if (large) "https://i.ytimg.com/vi/$id/hq720.jpg" else "https://i.ytimg.com/vi/$id/mqdefault.jpg"
    }

    /** [best] bulunamazsa (eski videolarda hq720 olmayabilir) denenecek yedekler, sırayla. */
    fun candidates(url: String?): List<String> {
        if (url.isNullOrBlank()) return emptyList()
        val id = videoId(url) ?: return listOfNotNull(best(url), url).distinct()
        return listOf(
            "https://i.ytimg.com/vi/$id/hq720.jpg",
            "https://i.ytimg.com/vi/$id/maxresdefault.jpg",
            "https://i.ytimg.com/vi/$id/mqdefault.jpg",
            url
        ).distinct()
    }
}
