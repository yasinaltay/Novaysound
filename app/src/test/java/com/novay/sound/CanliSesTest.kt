package com.novay.sound

import com.novay.sound.data.model.Song
import com.novay.sound.data.smart.SleepSound
import com.novay.sound.data.youtube.NewPipeDownloader
import com.novay.sound.data.youtube.SearchFilter
import org.junit.Test
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.*
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

class CanliSesTest {
    @Test fun canli() {
        NewPipe.init(NewPipeDownloader(okhttp3.OkHttpClient()), Localization("tr", "TR"), ContentCountry("TR"))
        val yt = ServiceList.YouTube
        val out = SleepSound.entries.joinToString(" ## ") { s ->
            runCatching {
                val i = SearchInfo.getInfo(yt, yt.searchQHFactory.fromQuery(s.query, listOf(SearchFilter.VIDEOS.value), ""))
                val l = i.relatedItems.filterIsInstance<StreamInfoItem>().map { Song(id = it.url, title = it.name, artist = it.uploaderName ?: "", thumbnailUrl = null, durationSec = it.duration) }
                val p = s.pick(l)
                "${s.name}: ${p?.title} [${(p?.durationSec ?: 0) / 3600}s] ${l.size}"
            }.getOrElse { "${s.name}: HATA $it" }
        }
        throw AssertionError("SONUC $out")
    }
}
