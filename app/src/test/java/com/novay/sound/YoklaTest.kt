package com.novay.sound
import org.junit.Test
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.localization.*
class YoklaTest {
    @Test fun yokla() {
        NewPipe.init(com.novay.sound.data.youtube.NewPipeDownloader(okhttp3.OkHttpClient()), Localization("tr", "TR"), ContentCountry("TR"))
        val y = ServiceList.YouTube
        for (f in listOf("music_songs", "videos", "channels", "music_artists", "music_albums")) {
            val r = runCatching { SearchInfo.getInfo(y, y.searchQHFactory.fromQuery("aylin demir dik oyna", listOf(f), "")).relatedItems }
            println("YOKLA $f: " + r.fold({ l -> "${l.size} " + l.take(4).joinToString { it.name + " <" + it.url.takeLast(11) + ">" } }, { "HATA " + it.message }))
        }
        for (id in listOf("uA-504Wirfs", "dQw4w9WgXcQ")) println("YOKLA $id: " + runCatching { StreamInfo.getInfo(y, "https://www.youtube.com/watch?v=$id").let { it.name + " / " + it.uploaderName + " ses " + it.audioStreams.size } }.getOrElse { "HATA " + it.message })
    }
}
