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
            for (d in listOf(Design.DAY, Design.FULL, Design.COCKPIT, Design.NEON, Design.BIG, Design.SPATIAL, Design.GLASS)) {
                android.util.Log.i("NovayTest", "harita ${d.key}")
                ins.runOnMainSync { settings.design = d; settings.map = true }
                Thread.sleep(if (d == Design.DAY) 25_000 else 9_000)
                save(grab(reader, w, h) ?: error("Harita açıkken çizilmedi"), "harita-${d.key}")
            }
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
