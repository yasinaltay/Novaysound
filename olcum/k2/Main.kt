import com.novay.sound.voice.*
import java.io.File
import ai.onnxruntime.*
import java.nio.FloatBuffer
fun run(f: String, vararg shape: Long): (FloatArray) -> FloatArray { val env = OrtEnvironment.getEnvironment(); val s = env.createSession(f, OrtSession.SessionOptions().apply { setIntraOpNumThreads(1) }); val name = s.inputNames.first()
    return { x -> OnnxTensor.createTensor(env, FloatBuffer.wrap(x), shape).use { i -> s.run(mapOf(name to i)).use { r -> val b = (r[0] as OnnxTensor).floatBuffer; FloatArray(b.remaining()).also { b.get(it) } } } } }
fun main() {
    val tag = System.getProperty("tag"); val e = WakeEngine(File("model"), NetWakeDetector(run("cache/melspectrogram.onnx", 1, 1760), run("cache/embedding_model.onnx", 1, 76, 32, 1), WakeNet(File("model.bin").readBytes()), System.getProperty("thr").toFloat())); val t = java.util.TreeMap<String, DoubleArray>()
    val want = listOf("", "Play:tarkan", "Play:sezen", "Next", "Previous", "Pause", "Resume", "Louder", "Quieter", "Like")
    val lines = File("list.txt").readLines().filter { it.isNotBlank() }; val t0 = System.nanoTime(); var audio = 0.0
    lines.forEach { l ->
        val (f, group) = l.split("|")
        val b = File(f).readBytes(); val s = ShortArray((b.size - 44) / 2 + 32000) { i -> if (45 + i * 2 < b.size) ((b[45 + i * 2].toInt() shl 8) or (b[44 + i * 2].toInt() and 255)).toShort() else 0 }
        val got = ArrayList<String>(); var i = 0; val buf = ShortArray(1600)
        while (i < s.size) { val n = minOf(1600, s.size - i); s.copyInto(buf, 0, i, i + n); i += n
            e.feed(buf, n).forEach { when (it) { is WakeEngine.Event.Command -> got += (it.action as? VoiceAction.Play)?.let { p -> "Play:" + p.query } ?: it.action.toString(); WakeEngine.Event.Woke -> got += "Woke"; WakeEngine.Event.Checking -> got += "?"; else -> {} } } }
        audio += s.size / 16000.0
        val r = t.getOrPut(group) { DoubleArray(6) }; val real = got.filter { it != "?" }; val cmd = real.filter { it != "Woke" }
        if (real.isNotEmpty()) r[0]++; r[1]++; r[2] += real.size.toDouble(); r[3] += s.size / 16000.0 / 3600; r[5] += got.count { it == "?" }.toDouble()
        val j = Regex("_[nm](\\d+)_").find(f)?.groupValues?.get(1)?.toInt()
        if (j != null) { val w = want[j]; if (if (w == "") cmd.isEmpty() && "Woke" in real else cmd.firstOrNull()?.startsWith(w) == true) r[4]++ }
        else if (real.isNotEmpty() && (group.startsWith("uzun") || group.endsWith("normal"))) println("YANLIS $tag $f $real")
    }
    t.forEach { (k, v) -> println("KARSI %-14s %-26s uyandi %d/%d dogru %d olay %d suphe %d saat %.1f".format(tag, k, v[0].toInt(), v[1].toInt(), v[4].toInt(), v[2].toInt(), v[5].toInt(), v[3])) }
    println("KARSI %s hiz: %.0f sn / %.0f sn ses".format(tag, (System.nanoTime() - t0) / 1e9, audio))
}
