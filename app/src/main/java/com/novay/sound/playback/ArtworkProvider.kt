package com.novay.sound.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.novay.sound.util.ArtworkUrls
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Android Auto, bildirim ve kilit ekranı için kare, yüksek çözünürlüklü kapak.
 * content://<paket>.artwork/art?u=<asıl adres> -> indirir, ortadan kare kırpar, 720 px, diskte saklar.
 * (Android Auto liste kapaklarında http adresi yerine content:// ister.)
 */
class ArtworkProvider : ContentProvider() {
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
    }
    private val dir by lazy { File(context!!.cacheDir, "artwork").apply { mkdirs() } }

    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val source = uri.getQueryParameter("u") ?: return null
        val file = File(dir, md5(source) + ".jpg")
        if (!file.exists() || file.length() == 0L) {
            synchronized(lock(file.name)) {
                if (!file.exists() || file.length() == 0L) build(source, file)
            }
        }
        if (!file.exists()) return null
        trim()
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun build(source: String, out: File) {
        val bytes = ArtworkUrls.candidates(source).firstNotNullOfOrNull { url ->
            runCatching {
                client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (r.isSuccessful) r.body?.bytes()?.takeIf { it.size > 2_000 } else null // YouTube'un gri "yok" resmini atla
                }
            }.getOrNull()
        } ?: return
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
        val side = minOf(src.width, src.height)
        val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val scaled = if (side > 720) Bitmap.createScaledBitmap(square, 720, 720, true) else square
        val tmp = File(out.parentFile, out.name + ".tmp")
        tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        tmp.renameTo(out)
    }

    /** Önbellek 40 MB'ı geçerse en eski dosyaları sil. */
    private fun trim() {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total < 40L * 1024 * 1024) break
            total -= f.length(); f.delete()
        }
    }

    private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()
        private fun lock(key: String) = locks.getOrPut(key) { Any() }

        /** Uzak kapak adresini sağlayıcı adresine çevirir; yerel (content://) adresler olduğu gibi kalır. */
        fun uriFor(packageName: String, url: String?): Uri? {
            if (url.isNullOrBlank()) return null
            if (!url.startsWith("http")) return Uri.parse(url)
            return Uri.Builder().scheme("content").authority("$packageName.artwork").path("art")
                .appendQueryParameter("u", url).build()
        }
    }
}
