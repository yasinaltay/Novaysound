package com.novay.speed

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.HardwareBuffer
import android.media.ImageReader
import androidx.car.app.AppManager
import androidx.car.app.HandshakeInfo
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestAppManager
import androidx.car.app.testing.TestCarContext
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/** Auto'nun yaptığı gibi bir yüzey verir ve tasarımın gerçekten o yüzeye çizildiğine bakar. */
@RunWith(AndroidJUnit4::class)
class CarSurfaceTest {
    private val ins = InstrumentationRegistry.getInstrumentation()

    @Test fun tasarimlarYuzeyeCizilir() {
        ins.uiAutomation.executeShellCommand("mkdir -p /data/local/tmp/hiz").close()
        for (p in listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            ins.uiAutomation.grantRuntimePermission("com.novay.speed", p)
        val app = ApplicationProvider.getApplicationContext<Application>()
        // Android, konumu yalnız ekrandaki uygulamaya verir
        app.startActivity(android.content.Intent(app, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(2_000)
        val settings = Settings(app)
        settings.design = Design.NEON
        val w = 1280; val h = 720
        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3, HardwareBuffer.USAGE_CPU_READ_OFTEN or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
        lateinit var controller: ScreenController
        lateinit var callback: SurfaceCallback
        val box = SurfaceContainer(reader.surface, w, h, 160)
        ins.runOnMainSync {
            val car = TestCarContext.createCarContext(app)
            car.updateHandshakeInfo(HandshakeInfo("com.google.android.projection.gearhead", 7))
            controller = ScreenController(DashScreen(car))
            controller.moveToState(Lifecycle.State.RESUMED)
            callback = (car.getCarService(AppManager::class.java) as TestAppManager).surfaceCallback!!
            callback.onSurfaceAvailable(box)
            callback.onVisibleAreaChanged(Rect(0, 90, w, h))
        }
        for (d in Design.entries) {
            android.util.Log.i("NovayTest", "tasarım ${d.key}")
            ins.runOnMainSync { settings.design = d }
            Thread.sleep(1_500)
            val b = grab(reader, w, h)
            assertNotNull("$d: yüzeye hiç çizilmedi", b)
            save(b!!, "araba-${d.key}")
            var bright = 0
            for (y in 0 until h step 4) for (x in 0 until w step 4) { val p = b.getPixel(x, y); if (Color.red(p) + Color.green(p) + Color.blue(p) > 450) bright++ }
            assertTrue("$d: ekran boş görünüyor ($bright)", bright > 100)
        }
        // Harita aç/kapa. emulator.sh bu sırada sahte GPS gönderir, yollar internetten iner
        run {
            for (d in Design.entries.filter { it.map != Design.Map.NEVER }.sortedBy { it != Design.DAY }) {
                android.util.Log.i("NovayTest", "harita ${d.key}")
                for (day in listOf(false, true)) {
                    ins.runOnMainSync { DashHost.forceDay = day; settings.design = d; settings.map = true }
                    Thread.sleep(if (d == Design.DAY && !day) 25_000 else 7_000)
                    save(grab(reader, w, h) ?: error("Harita açıkken çizilmedi"), "harita-${d.key}-${if (day) "gunduz" else "gece"}")
                }
            }
            // Görünüm seçenekleri, parmakla gezme; trafik anahtarı hatalıyken harita bozulmamalı
            ins.runOnMainSync { DashHost.forceDay = true; settings.design = Design.SPATIAL; settings.look = MapLook.TOP }
            Thread.sleep(7_000); save(grab(reader, w, h)!!, "gorunum-1-tepeden")
            ins.runOnMainSync { settings.look = MapLook.NORTH }
            Thread.sleep(5_000); save(grab(reader, w, h)!!, "gorunum-2-kuzey")
            ins.runOnMainSync { settings.look = MapLook.TILTED }
            Thread.sleep(4_000)
            ins.runOnMainSync { for (i in 0 until 10) callback.onScroll(30f, 0f); callback.onScale(640f, 400f, 0.5f) }
            Thread.sleep(5_000); save(grab(reader, w, h)!!, "gorunum-3-gezme")
            android.util.Log.i("NovayTest", "yakTrafik: ${Traffic.check("AbCdEfGh1234567890AbCdEfGh123456")}")
            ins.runOnMainSync { settings.trafficKey = "AbCdEfGh1234567890AbCdEfGh123456" }
            Thread.sleep(25_000); save(grab(reader, w, h)!!, "gorunum-4-hatali-anahtar")
            ins.runOnMainSync { settings.trafficKey = "" }
            DashHost.forceDay = null
            for (n in Nearby.entries) android.util.Log.i("NovayTest", "yakında ${n.title}: ${runCatching { RouteService.nearby(n, 51.729, 10.253) }.map { l -> l.take(4).map { it.name + " | " + it.about } }}")
            android.util.Log.i("NovayTest", "hava: ${runCatching { Weather.parse(RouteService.get(Weather.url(51.7, 10.25))) }}")
            // Gerçek sunucularla yol tarifi: önce adres araması, sonra rota
            val hits = runCatching { RouteService.search("Seesen Bahnhof", 51.73, 10.25) }
            android.util.Log.i("NovayTest", "adres: ${hits.getOrNull()?.map { it.name + " | " + it.about }}")
            android.util.Log.i("NovayTest", "adres2: ${runCatching { RouteService.search("Flensburg", 51.73, 10.25) }.getOrNull()?.map { it.name + " | " + it.about }}")
            hits.getOrNull()?.firstOrNull()?.let { h ->
                ins.runOnMainSync { Navigator.start(app, h) }
                for (d in listOf(Design.NAV, Design.NEON, Design.CHROME_MAP, Design.SPLIT, Design.DAY, Design.CHROME)) {
                    ins.runOnMainSync { settings.design = d }
                    Thread.sleep(if (d == Design.NAV) 20_000 else 6_000)
                    android.util.Log.i("NovayTest", "yol tarifi ${d.key}: ${Navigator.state()}")
                    save(grab(reader, w, 720) ?: error("Yol tarifi açıkken çizilmedi"), "yoltarifi-${d.key}")
                }
                ins.runOnMainSync { Navigator.stop() }
            }
            // Uzun rota, trafik açık: rota çizgisi yine de görünmeli
            ins.runOnMainSync { Traffic.demo = true; settings.trafficKey = "AbCdEfGh1234567890AbCdEfGh123456"; settings.design = Design.SPATIAL; Navigator.start(app, Hit("Flensburg", "", 54.7836, 9.4321)) }
            for (t in 0 until 40) { if (Navigator.route != null) break; Thread.sleep(1_000) }
            if (Navigator.route == null) android.util.Log.w("NovayTest", "adres: uzun rota alınamadı, sunucu yanıt vermedi")
            else for (day in listOf(false, true)) {
                ins.runOnMainSync { DashHost.forceDay = day; settings.dayMap = true }
                Thread.sleep(15_000)
                val b = grab(reader, w, h)!!; save(b, "yoltarifi-trafik-${if (day) "gunduz" else "gece"}")
                val tone = Color.parseColor(if (day) MapStyle.ROUTE_DAY else MapStyle.ROUTE_NIGHT); var seen = 0
                for (y in 0 until h step 2) for (x in 0 until w step 2) { val p = b.getPixel(x, y); if (Math.abs(Color.red(p) - Color.red(tone)) + Math.abs(Color.green(p) - Color.green(tone)) + Math.abs(Color.blue(p) - Color.blue(tone)) < 40) seen++ }
                android.util.Log.i("NovayTest", "adres: ${Navigator.route!!.length.toInt()} m rota, $seen nokta")
                // Sahte GPS yolları izlemez, rotanın yalnız bir parçası ekrana düşebilir
                assertTrue("Rota çizgisi görünmüyor ($seen)", seen > 120)
            }
            ins.runOnMainSync { Navigator.stop(); Traffic.demo = false; settings.trafficKey = ""; DashHost.forceDay = null }
            ins.runOnMainSync { settings.map = false }
            Thread.sleep(1_000)
        }
        ins.runOnMainSync {
            callback.onClick(200f, 500f)
            callback.onSurfaceDestroyed(box)
            controller.moveToState(Lifecycle.State.DESTROYED)
        }
        reader.close()
    }

    private fun grab(r: ImageReader, w: Int, h: Int): Bitmap? {
        val i = r.acquireLatestImage() ?: return null
        val p = i.planes[0]
        val b = Bitmap.createBitmap(p.rowStride / p.pixelStride, h, Bitmap.Config.ARGB_8888)
        b.copyPixelsFromBuffer(p.buffer)
        i.close()
        return Bitmap.createBitmap(b, 0, 0, w, h)
    }

    private fun save(b: Bitmap, name: String) {
        val png = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val (o, i) = ins.uiAutomation.executeShellCommandRw("dd of=/data/local/tmp/hiz/$name.png").let { it[0] to it[1] }
        android.os.ParcelFileDescriptor.AutoCloseOutputStream(i).use { it.write(png) }
        android.os.ParcelFileDescriptor.AutoCloseInputStream(o).use { it.readBytes() }
    }
}
