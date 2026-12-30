package com.novay.speed

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Tasarım listesindeki küçük resimler. Her biri arka planda bir kez çizilip saklanır; yoksa liste her açılışta ve
 * her seçimde telefonu dondurur.
 */
internal object Previews {
    private const val W = 720
    private const val H = W * 210 / 380
    private val ready = HashMap<Design, Bitmap>()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Ana iş parçacığından çağrılır. Resim hazır değilse çizilince [into]'ya konur. */
    fun show(d: Design, into: ImageView) {
        ready[d]?.let { into.setImageBitmap(it); return }
        worker.execute {
            val b = runCatching { draw(d) }.getOrNull() ?: return@execute
            main.post { into.setImageBitmap(ready.getOrPut(d) { b }) }
        }
    }

    /** Sıradaki bütün çizimler bitince tamamlanır. */
    fun settled(): Future<*> = worker.submit {}

    private fun draw(d: Design): Bitmap {
        val m = MainActivity.SAMPLE
        return Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also {
            val r = DashRenderer().apply { sample = d.map == Design.Map.OPTIONAL }
            r.draw(Canvas(it), RectF(0f, 0f, W.toFloat(), H.toFloat()), d, m, m.speed.toFloat(), 0.6f, 0.4f, r.sample)
        }
    }
}
