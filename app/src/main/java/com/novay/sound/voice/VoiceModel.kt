package com.novay.sound.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** İnternetsiz çalışan Türkçe ses modeli (Vosk). Özellik ilk açıldığında bir kez iner: 35 MB, telefonda 59 MB. */
object VoiceModel {
    private const val URL = "https://alphacephei.com/vosk/models/vosk-model-small-tr-0.3.zip"
    private const val SHA256 = "8c8d07cec1bce31add14967c16891c84152cdf76d391e33c08278119b9ea96e5"

    /** İndirme ilerlemesi 0..1; null: indirme yok. */
    private val _progress = MutableStateFlow<Float?>(null)
    val progress = _progress.asStateFlow()
    private val mutex = Mutex()

    fun dir(context: Context) = File(context.filesDir, "voice/tr")
    fun isReady(context: Context) = File(dir(context), "ready").exists()

    suspend fun install(context: Context, client: OkHttpClient) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isReady(context)) return@withLock
            val target = dir(context)
            val zip = File(context.cacheDir, "voice.zip")
            _progress.value = 0f
            try {
                client.newCall(Request.Builder().url(URL).build()).execute().use { r ->
                    if (!r.isSuccessful) error("Ses modeli indirilemedi: ${r.code}")
                    val body = r.body ?: error("Boş yanıt")
                    val total = body.contentLength()
                    val md = MessageDigest.getInstance("SHA-256")
                    zip.outputStream().use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                md.update(buf, 0, n)
                                done += n
                                if (total > 0) _progress.value = done.toFloat() / total
                            }
                        }
                    }
                    if (md.digest().joinToString("") { "%02x".format(it) } != SHA256) error("Ses modeli bozuk indi, tekrar dene")
                }
                target.deleteRecursively()
                target.mkdirs()
                val root = target.canonicalPath + File.separator
                ZipInputStream(zip.inputStream().buffered()).use { z ->
                    while (true) {
                        val e = z.nextEntry ?: break
                        // İlk klasör adı atılır: vosk-model-small-tr-0.3/final.mdl -> final.mdl
                        val name = e.name.substringAfter('/', "")
                        if (name.isEmpty()) continue
                        val f = File(target, name)
                        if (!f.canonicalPath.startsWith(root)) error("Geçersiz dosya: ${e.name}")
                        if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } }
                    }
                }
                File(target, "ready").writeText("1")
            } finally {
                zip.delete()
                _progress.value = null
            }
        }
    }

    fun delete(context: Context) { File(context.filesDir, "voice").deleteRecursively() }
}
