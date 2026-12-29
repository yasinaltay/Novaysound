package com.novay.sound.voice

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Uygulamanın içindeki uyandırma sözü modellerini yükler (assets/wake, toplam yaklaşık 3 MB). */
object WakeModels {
    fun load(context: Context): WakeDetector {
        fun read(name: String) = context.assets.open("wake/$name").use { it.readBytes() }
        val mel = Runner(read("mel.tflite"), intArrayOf(1, 1_760), 8 * 32)
        val embed = Runner(read("embed.tflite"), intArrayOf(1, 76, 32, 1), 96)
        return NetWakeDetector(mel::run, embed::run, WakeNet(read("model.bin")), THRESHOLD) { mel.close(); embed.close() }
    }

    private class Runner(model: ByteArray, shape: IntArray, private val outSize: Int) {
        private val net = Interpreter(direct(model.size).put(model).apply { rewind() }, Interpreter.Options().setNumThreads(1)).apply {
            resizeInput(0, shape)
            allocateTensors()
        }
        private val input = direct(shape.fold(1, Int::times) * 4)
        private val output = direct(outSize * 4)

        fun run(x: FloatArray): FloatArray {
            input.rewind(); input.asFloatBuffer().put(x)
            output.rewind()
            net.run(input, output)
            output.rewind()
            return FloatArray(outSize).also { output.asFloatBuffer().get(it) }
        }
        fun close() = net.close()
        private fun direct(n: Int) = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder())
    }

    /** Ölçümle seçildi: konuşma ve müzikte yanlış uyanma az, kısık sesi kaçırmaz. */
    private const val THRESHOLD = 0.7f
}
