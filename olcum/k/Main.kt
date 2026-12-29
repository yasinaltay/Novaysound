import com.novay.sound.voice.*
import java.io.File
// Şimdiki sistem: her dosyada kaç kez uyandı?
fun main() {
    val e = WakeEngine(File("model")); val t = HashMap<String, DoubleArray>()
    File("list.txt").readLines().filter { it.isNotBlank() }.forEach { l ->
        val (f, group) = l.split("|")
        val b = File(f).readBytes(); val s = ShortArray((b.size - 44) / 2 + 32000) { i -> if (44 + i * 2 + 1 < b.size) ((b[45 + i * 2].toInt() shl 8) or (b[44 + i * 2].toInt() and 255)).toShort() else 0 }
        var woke = 0; var i = 0; val buf = ShortArray(1600)
        while (i < s.size) { val n = minOf(1600, s.size - i); s.copyInto(buf, 0, i, i + n); i += n
            e.feed(buf, n).forEach { if (it is WakeEngine.Event.Command || it is WakeEngine.Event.Woke) woke++ } }
        val r = t.getOrPut(group) { DoubleArray(4) }; r[0] += if (woke > 0) 1.0 else 0.0; r[1] += 1.0; r[2] += woke.toDouble(); r[3] += s.size / 16000.0 / 3600
    }
    t.toSortedMap().forEach { (k, v) -> println("ESKI %-28s dosya %d/%d  olay %d  saat %.2f".format(k, v[0].toInt(), v[1].toInt(), v[2].toInt(), v[3])) }
}
