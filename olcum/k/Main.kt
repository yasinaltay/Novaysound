import com.novay.sound.voice.*
import java.io.File
fun main(a: Array<String>) {
    val e = WakeEngine(File("model")); var good=0; val t=HashMap<String,IntArray>(); var audio=0.0; val t0=System.nanoTime()
    File("list.txt").readLines().forEach { l ->
        val (f, want, group) = l.split("|")
        val b = File(f).readBytes().drop(44).toByteArray(); val s = ShortArray(b.size/2){ ((b[it*2+1].toInt() shl 8) or (b[it*2].toInt() and 255)).toShort() }
        val got = ArrayList<String>(); var i=0; val buf=ShortArray(1600)
        val sil = ShortArray(16000*2)
        for (src in listOf(s, sil)) { i=0; while(i<src.size){ val n=minOf(1600,src.size-i); src.copyInto(buf,0,i,i+n); i+=n; e.feed(buf,n).forEach{ ev -> when(ev){ is WakeEngine.Event.Command -> got+=(ev.action as? VoiceAction.Play)?.let{"Play:"+it.query}?:ev.action.toString(); WakeEngine.Event.Woke->got+="Woke"; else->{} } } } }
        audio+=s.size/16000.0
        val g=got.joinToString(","); val ok = if(want=="yok") got.isEmpty() else if(want.startsWith("Play")) g.substringAfter("Woke,").startsWith(want.take(9)) else g.substringAfter("Woke,")==want
        val r=t.getOrPut(group){IntArray(2)}; r[1]++; if(ok) r[0]++ else { if(g=="Woke") t.getOrPut("$group yalnizBip"){IntArray(2)}[0]++; println("YANLIS $group $f want=$want got=$g") }
    }
    t.toSortedMap().forEach{(k,v)->println("TOPLAM $k ${v[0]}/${v[1]}")}; println("TOPLAM sure ${(System.nanoTime()-t0)/1e9} / $audio sn ses")
}
