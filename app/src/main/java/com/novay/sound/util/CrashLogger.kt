package com.novay.sound.util

import android.content.Context
import android.os.Build
import com.novay.sound.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Çökmeleri ve önemli hataları dosyaya yazar (Ayarlar > Hata kaydı). */
object CrashLogger {
    private const val MAX_BYTES = 96 * 1024
    private lateinit var file: File

    fun install(context: Context) {
        file = File(context.filesDir, "crash_log.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write("ÇÖKME (${thread.name})", error) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun log(tag: String, error: Throwable) { runCatching { write(tag, error) } }

    fun read(): String = if (::file.isInitialized && file.exists()) file.readText() else ""
    fun clear() { if (::file.isInitialized) file.delete() }

    @Synchronized
    private fun write(tag: String, error: Throwable) {
        if (!::file.isInitialized) return
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val device = "Sürüm ${BuildConfig.VERSION_NAME} | Android ${Build.VERSION.RELEASE} | ${Build.MANUFACTURER} ${Build.MODEL}"
        val old = if (file.exists()) file.readText() else ""
        file.writeText(compose(old, time, tag, device, trace.lines().take(40)).take(MAX_BYTES))
    }

    private val countSuffix = Regex(""" ×(\d+) \(ilk (.+?)\)$""")

    /**
     * Yeni kaydı en üste ekler. En üstteki kayıt aynı hataysa (aynı başlık, ":" öncesi, ve aynı ilk hata
     * satırı) yeni kayıt eklemez; üstteki kaydın başlığını "×N (ilk ...)" diye günceller.
     * Saf fonksiyon: JVM ve telefon testleri doğrudan çağırır.
     */
    fun compose(existing: String, time: String, tag: String, device: String, trace: List<String>): String {
        val firstLine = trace.firstOrNull().orEmpty()
        if (existing.startsWith("===== ")) {
            val end = existing.indexOf("\n===== ", 1).let { if (it < 0) existing.length else it + 1 }
            val top = existing.substring(0, end)
            val lines = top.lines()
            val header = lines[0]
            val topTag = header.substringAfter(" | ", "")
            val topFirstLine = lines.getOrNull(2).orEmpty()
            val m = countSuffix.find(topTag)
            val baseTag = if (m != null) topTag.removeSuffix(m.value) else topTag
            if (baseTag.substringBefore(':') == tag.substringBefore(':') && topFirstLine == firstLine) {
                val count = (m?.groupValues?.get(1)?.toIntOrNull() ?: 1) + 1
                val firstTime = m?.groupValues?.get(2) ?: header.removePrefix("===== ").substringBefore(" | ")
                val newHeader = "===== $time | $tag ×$count (ilk $firstTime)"
                return newHeader + "\n" + device + "\n" + lines.drop(2).joinToString("\n") + existing.substring(end)
            }
        }
        val entry = "===== $time | $tag\n$device\n" + trace.joinToString("\n") + "\n\n"
        return entry + existing
    }
}
