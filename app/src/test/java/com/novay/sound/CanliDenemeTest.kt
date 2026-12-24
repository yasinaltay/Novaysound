package com.novay.sound

import com.novay.sound.data.youtube.NewPipeDownloader
import org.junit.Test
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo

class CanliDenemeTest {
    @Test fun canli() {
        val out = StringBuilder()
        val http = okhttp3.OkHttpClient()
        NewPipe.init(NewPipeDownloader(http), org.schabi.newpipe.extractor.localization.Localization("tr", "TR"), org.schabi.newpipe.extractor.localization.ContentCountry("TR"))
        for (id in listOf("dQw4w9WgXcQ", "kJQP7kiw5Fk", "9bZkp7q19f0")) try {
            val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
            val s = info.audioStreams.filter { it.deliveryMethod == org.schabi.newpipe.extractor.stream.DeliveryMethod.PROGRESSIVE_HTTP }.maxByOrNull { it.averageBitrate }
            val url = s!!.content
            val c = Regex("[?&]c=([A-Z_]+)").find(url)?.groupValues?.get(1)
            fun code(h: Map<String, String>, range: String?): String {
                val b = okhttp3.Request.Builder().url(url); h.forEach { (k, v) -> b.header(k, v) }; range?.let { b.header("Range", it) }
                return http.newCall(b.build()).execute().use { r -> var n = 0L; val buf = ByteArray(65536); val st = r.body!!.byteStream()
                    try { while (true) { val k = st.read(buf); if (k < 0) break; n += k } } catch (e: Exception) { return@use "${r.code} kesildi $n" }
                    "${r.code} $n bayt" }
            }
            out.append("$id istemci=$c clen=${Regex("clen=([0-9]+)").find(url)?.groupValues?.get(1)}\n")
            out.append("  eski kimlik: ${code(mapOf("User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"), null)}\n")
            out.append("  yeni kimlik: ${code(NewPipeDownloader.streamHeaders(url), null)}\n")
            out.append("  yeni, ortadan: ${code(NewPipeDownloader.streamHeaders(url), "bytes=2000000-")}\n")
        } catch (e: Throwable) { out.append("$id HATA $e\n") }
        java.io.File("/tmp/canli.txt").writeText(out.toString())
    }
}
