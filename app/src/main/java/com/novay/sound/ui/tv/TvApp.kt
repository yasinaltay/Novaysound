package com.novay.sound.ui.tv

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.novay.sound.data.model.Song
import com.novay.sound.data.lyrics.Lyrics
import com.novay.sound.data.radio.RadioCountry
import com.novay.sound.data.smart.Mood
import com.novay.sound.playback.PlayerState
import com.novay.sound.ui.MainViewModel
import com.novay.sound.ui.UpdateUi
import com.novay.sound.ui.components.Artwork
import com.novay.sound.ui.home.HomeViewModel
import com.novay.sound.ui.radio.RadioUi
import com.novay.sound.ui.radio.RadioViewModel
import com.novay.sound.ui.search.SearchUi
import com.novay.sound.ui.search.SearchViewModel
import com.novay.sound.ui.theme.BrandTitle
import com.novay.sound.ui.theme.NovayTheme

/** Fire TV / Google TV için kumandayla gezilen arayüz. */
private enum class TvTab(val label: String, val icon: ImageVector) {
    HOME("Ana sayfa", Icons.Default.Home),
    SEARCH("Ara", Icons.Default.Search),
    RADIO("Radyo", Icons.Default.Radio),
    FAVORITES("Favoriler", Icons.Default.Favorite),
    NOW("Çalıyor", Icons.Default.MusicNote),
    SETTINGS("Ayarlar", Icons.Default.Settings)
}

private val Brand = Brush.linearGradient(listOf(Color(0xFFFFB000), Color(0xFFFF3D77), Color(0xFF8E2DE2)))

@Composable
fun TvApp(vm: MainViewModel) {
    NovayTheme(darkTheme = true, pureBlack = true) {
        val state by vm.playerState.collectAsStateWithLifecycle()
        var tab by rememberSaveable { mutableStateOf(TvTab.HOME) }
        val snackbar = remember { SnackbarHostState() }
        val firstItem = remember { FocusRequester() }

        LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
        LaunchedEffect(Unit) { runCatching { firstItem.requestFocus() } }
        var showExit by remember { mutableStateOf(false) }
        val activity = LocalContext.current as? android.app.Activity
        // Çıkış: müziği tamamen durdur ve uygulamayı kapat
        val exitApp: () -> Unit = {
            com.novay.sound.playback.PlaybackService.instance?.get()?.closePlayback() ?: vm.player.pause()
            activity?.finishAndRemoveTask()
        }
        BackHandler(enabled = tab != TvTab.HOME) { tab = TvTab.HOME }
        // Ana sayfada geri: müzik çalıyorsa sor, çalmıyorsa doğrudan çık
        BackHandler(enabled = tab == TvTab.HOME && !showExit) {
            if (state.song != null && state.isPlaying) showExit = true else exitApp()
        }

        val play: (List<Song>, Int) -> Unit = { list, i -> vm.actions.play(list, i); tab = TvTab.NOW }

        Box(Modifier.fillMaxSize().background(Color(0xFF0B0B10))) {
            Row(Modifier.fillMaxSize()) {
                // ---- Sol menü ----
                Column(
                    Modifier.width(220.dp).fillMaxHeight().background(Color(0xFF121218)).padding(top = 24.dp, bottom = 20.dp, start = 20.dp, end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BrandTitle(Modifier.padding(start = 8.dp, bottom = 14.dp), fontSize = 24.sp)
                    TvTab.entries.forEachIndexed { i, t ->
                        if (t == TvTab.NOW && state.song == null) return@forEachIndexed
                        TvFocusable(
                            onClick = { tab = t },
                            modifier = Modifier.fillMaxWidth().let { if (i == 0) it.focusRequester(firstItem) else it },
                            shape = RoundedCornerShape(12.dp)
                        ) { focused ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(if (tab == t) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(t.icon, null, tint = if (focused || tab == t) Color.White else Color.White.copy(alpha = 0.6f))
                                Spacer(Modifier.width(14.dp))
                                Text(t.label, color = if (focused || tab == t) Color.White else Color.White.copy(alpha = 0.7f),
                                    fontSize = 18.sp, fontWeight = if (tab == t) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                    TvFocusable(onClick = { if (state.song != null && state.isPlaying) showExit = true else exitApp() },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) { focused ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PowerSettingsNew, null, tint = if (focused) Color(0xFFFF6A8A) else Color.White.copy(alpha = 0.6f))
                            Spacer(Modifier.width(14.dp))
                            Text("Çıkış", color = if (focused) Color.White else Color.White.copy(alpha = 0.7f), fontSize = 18.sp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    state.song?.let { s -> MiniNowPlaying(s, state, onClick = { tab = TvTab.NOW }, onToggle = vm.player::togglePlay) }
                }
                // ---- İçerik ----
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (tab) {
                        TvTab.HOME -> TvHome(vm, play)
                        TvTab.SEARCH -> TvSearch(play)
                        TvTab.RADIO -> TvRadio(vm, state.song?.id, play)
                        TvTab.FAVORITES -> TvFavorites(play)
                        TvTab.NOW -> TvNowPlaying(vm, state)
                        TvTab.SETTINGS -> TvSettings(vm)
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(24.dp))
            if (showExit) ExitDialog(
                onStopAndExit = exitApp,
                onKeepPlaying = { showExit = false; activity?.moveTaskToBack(true) },
                onCancel = { showExit = false }
            )
        }
    }
}

/** Odaklanınca büyüyen ve beyaz çerçeve alan, kumandayla seçilebilen kutu. */
@Composable
private fun TvFocusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    focusScale: Float = 1.06f,
    content: @Composable (focused: Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusScale else 1f, label = "tvFocus")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (focused) Modifier.border(3.dp, Color.White, shape) else Modifier)
            .clip(shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) { content(focused) }
}

@Composable
private fun MiniNowPlaying(song: Song, state: PlayerState, onClick: () -> Unit, onToggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TvFocusable(onClick = onClick, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
            Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song.thumbnailUrl, Modifier.size(48.dp), corner = 6.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.liveTitle ?: song.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        TvFocusable(onClick = onToggle, shape = CircleShape) {
            Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Çal/Durdur",
                tint = Color.White, modifier = Modifier.padding(8.dp).size(26.dp))
        }
    }
}

// ================= Ana sayfa =================

@Composable
private fun TvHome(vm: MainViewModel, play: (List<Song>, Int) -> Unit, home: HomeViewModel = hiltViewModel()) {
    val recent by home.recent.collectAsStateWithLifecycle()
    val quick by home.quickPicks.collectAsStateWithLifecycle()
    val trending by home.trending.collectAsStateWithLifecycle()
    val favorites by home.favorites.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        updateRow(update, vm)
        songRow("Son dinlenenler", recent.take(20), play)
        if (settings.on(com.novay.sound.data.settings.Toggle.SHOW_QUICK)) songRow("Hızlı seçimler", quick, play)
        if (settings.on(com.novay.sound.data.settings.Toggle.SHOW_TRENDING)) songRow("Türkiye'de trend", trending, play)
        songRow("Favoriler", favorites.take(30), play)
        if (settings.on(com.novay.sound.data.settings.Toggle.SHOW_MOODS)) item {
            Column {
                RowTitle("Ruh hali")
                LazyRow(contentPadding = PaddingValues(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(Mood.entries.toList()) { m ->
                        TvFocusable(onClick = { vm.playMood(m) }) {
                            Box(Modifier.size(width = 200.dp, height = 110.dp).background(Brand), contentAlignment = Alignment.Center) {
                                Text("${m.emoji}  ${m.label}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.updateRow(update: UpdateUi, vm: MainViewModel) {
    val text: String
    val action: () -> Unit
    when (update) {
        is UpdateUi.Available -> { text = "Yeni sürüm var: ${update.info.version} — indirmek için seç"; action = { vm.downloadUpdate() } }
        is UpdateUi.Downloading -> { text = "İndiriliyor… %${(update.progress * 100).toInt()}"; action = {} }
        is UpdateUi.Ready -> { text = "${update.info.version} hazır — kurmak için seç"; action = { vm.installUpdate() } }
        UpdateUi.None -> return
    }
    item {
        TvFocusable(onClick = { action() }, modifier = Modifier.padding(horizontal = 32.dp)) {
            Row(Modifier.background(Brand).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SystemUpdate, null, tint = Color.White)
                Spacer(Modifier.width(12.dp))
                Text(text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.songRow(title: String, songs: List<Song>, play: (List<Song>, Int) -> Unit) {
    if (songs.isEmpty()) return
    item(key = title) {
        Column {
            RowTitle(title)
            LazyRow(contentPadding = PaddingValues(horizontal = 32.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                itemsIndexed(songs, key = { _, s -> s.id }) { i, s -> SongCard(s) { play(songs, i) } }
            }
        }
    }
}

@Composable
private fun RowTitle(text: String) {
    Text(text, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 32.dp, bottom = 6.dp))
}

@Composable
private fun SongCard(song: Song, size: Int = 180, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(size.dp)) {
        TvFocusable(onClick = onClick, modifier = Modifier.onFocusChanged { focused = it.hasFocus }) {
            Artwork(song.thumbnailUrl, Modifier.size(size.dp), corner = 0.dp, large = true)
        }
        Spacer(Modifier.height(10.dp))
        Text(song.title, color = if (focused) Color.White else Color.White.copy(alpha = 0.85f), fontSize = 15.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(song.artist, color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SongGrid(songs: List<Song>, play: (List<Song>, Int) -> Unit, header: (@Composable () -> Unit)? = null) {
    LazyVerticalGrid(
        GridCells.Adaptive(190.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(32.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        if (header != null) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { header() }
        itemsIndexed(songs, key = { _, s -> s.id }) { i, s -> SongCard(s, 170) { play(songs, i) } }
    }
}

// ================= Arama =================

@Composable
private fun TvSearch(play: (List<Song>, Int) -> Unit, svm: SearchViewModel = hiltViewModel()) {
    val ui by svm.ui.collectAsStateWithLifecycle()
    val history by svm.history.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf(svm.query.value) }
    val context = LocalContext.current
    val voiceIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Şarkı ya da sanatçı söyle")
    }
    val canVoice = remember { voiceIntent.resolveActivity(context.packageManager) != null }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { text = it; svm.search(it) }
    }

    val header: @Composable () -> Unit = {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    placeholder = { Text("Şarkı, sanatçı ya da albüm") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { svm.search(text) }),
                    modifier = Modifier.width(560.dp)
                )
                Spacer(Modifier.width(14.dp))
                TvButton("Ara", Icons.Default.Search) { svm.search(text) }
                if (canVoice) {
                    Spacer(Modifier.width(10.dp))
                    TvButton("Sesle", Icons.Default.Mic) { runCatching { voice.launch(voiceIntent) } }
                }
            }
            if (ui is SearchUi.Idle && history.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                Text("Son aramalar", color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(history.take(10)) { q -> TvButton(q) { text = q; svm.search(q) } }
                }
            }
        }
    }

    when (val u = ui) {
        is SearchUi.Results -> SongGrid(u.songs, play, header)
        is SearchUi.Loading -> Column(Modifier.padding(32.dp)) { header(); Spacer(Modifier.height(40.dp)); CircularProgressIndicator() }
        is SearchUi.Error -> Column(Modifier.padding(32.dp)) { header(); Spacer(Modifier.height(30.dp)); Text(u.message, color = Color.White) }
        SearchUi.Idle -> Column(Modifier.padding(32.dp)) { header() }
    }
}

@Composable
private fun TvButton(label: String, icon: ImageVector? = null, onClick: () -> Unit) {
    TvFocusable(onClick = onClick, shape = RoundedCornerShape(50)) { focused ->
        Row(
            Modifier.background(if (focused) Color.White else Color.White.copy(alpha = 0.12f)).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val c = if (focused) Color.Black else Color.White
            if (icon != null) { Icon(icon, null, tint = c); Spacer(Modifier.width(8.dp)) }
            Text(label, color = c, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}

// ================= Radyo =================

@Composable
private fun TvRadio(vm: MainViewModel, currentId: String?, play: (List<Song>, Int) -> Unit, rvm: RadioViewModel = hiltViewModel()) {
    val country by rvm.country.collectAsStateWithLifecycle()
    val ui by rvm.ui.collectAsStateWithLifecycle()
    val favorites by rvm.favorites.collectAsStateWithLifecycle()
    var showFav by rememberSaveable { mutableStateOf(false) }
    val stations = if (showFav) favorites else (ui as? RadioUi.Ready)?.stations.orEmpty()

    LazyVerticalGrid(
        GridCells.Adaptive(170.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(32.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RadioCountry.entries.forEach { c ->
                    TvChip("${c.flag} ${c.label}", selected = !showFav && c == country) { showFav = false; rvm.setCountry(c) }
                }
                TvChip("❤ Favori istasyonlar", selected = showFav) { showFav = true }
            }
        }
        if (!showFav && ui is RadioUi.Loading) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { CircularProgressIndicator() }
        if (!showFav && ui is RadioUi.Error) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Text((ui as RadioUi.Error).message, color = Color.White)
        }
        if (showFav && favorites.isEmpty()) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Text("Henüz favori istasyon yok. Telefondaki uygulamadan ❤ ile ekleyebilirsin ya da burada bir istasyonu açıp Çalıyor ekranında ❤'ye bas.",
                color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
        }
        itemsIndexed(stations, key = { _, s -> s.id }) { i, s ->
            val playing = s.id == currentId
            Column(Modifier.width(170.dp)) {
                TvFocusable(onClick = { play(stations, i) }) {
                    Box(Modifier.size(170.dp).background(Color.White), contentAlignment = Alignment.Center) {
                        Artwork(s.thumbnailUrl, Modifier.size(150.dp), corner = 8.dp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text((if (playing) "▶ " else "") + s.title, color = Color.White, fontSize = 15.sp,
                    fontWeight = if (playing) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TvChip(label: String, selected: Boolean, onClick: () -> Unit) {
    TvFocusable(onClick = onClick, shape = RoundedCornerShape(50)) { focused ->
        Text(
            label,
            color = if (focused) Color.Black else Color.White,
            fontSize = 17.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier
                .background(when { focused -> Color.White; selected -> Color(0xFFFF3D77); else -> Color.White.copy(alpha = 0.12f) })
                .padding(horizontal = 20.dp, vertical = 11.dp)
        )
    }
}

// ================= Favoriler =================

@Composable
private fun TvFavorites(play: (List<Song>, Int) -> Unit, home: HomeViewModel = hiltViewModel()) {
    val favorites by home.favorites.collectAsStateWithLifecycle()
    if (favorites.isEmpty()) {
        Text("Henüz favori şarkın yok. Çalıyor ekranında ❤'ye basarak ekleyebilirsin.",
            color = Color.White.copy(alpha = 0.7f), fontSize = 18.sp, modifier = Modifier.padding(32.dp))
        return
    }
    SongGrid(favorites, play) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Favoriler · ${favorites.size} şarkı", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(12.dp))
            TvButton("Karıştır", Icons.Default.Shuffle) { play(favorites.shuffled(), 0) }
            TvButton("Sırayla çal", Icons.Default.PlayArrow) { play(favorites, 0) }
        }
    }
}

// ================= Çalıyor =================

@Composable
private fun TvNowPlaying(vm: MainViewModel, state: PlayerState, rvm: RadioViewModel = hiltViewModel()) {
    val song = state.song ?: return
    val radioFavs by rvm.favorites.collectAsStateWithLifecycle()
    val songLiked by remember(song.id) { vm.isLiked(song.id) }.collectAsState(initial = false)
    val liked = if (song.isRadio) radioFavs.any { it.id == song.id } else songLiked
    val offsets by vm.lyricsOffsets.collectAsStateWithLifecycle()
    var lyrics by remember(song.id) { mutableStateOf<Lyrics?>(null) }
    val playFocus = remember { FocusRequester() }

    LaunchedEffect(song.id) {
        lyrics = null
        if (!song.isRadio) lyrics = runCatching { vm.lyrics(song) }.getOrNull()
    }
    LaunchedEffect(Unit) { runCatching { playFocus.requestFocus() } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Kapak boyutu ekran yüksekliğine göre: kontroller her zaman ekrana sığsın
        val cover = (maxHeight * 0.40f).coerceIn(150.dp, 300.dp)
        // Kapaktan yumuşak arka plan
        Artwork(song.thumbnailUrl, Modifier.fillMaxSize().graphicsLayer { alpha = 0.18f }, corner = 0.dp)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xEE0B0B10), Color(0xCC0B0B10)))))

        Row(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Artwork(song.thumbnailUrl, Modifier.size(cover), corner = 16.dp, large = true)
                Spacer(Modifier.height(14.dp))
                Text(song.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(state.liveTitle ?: song.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                if (!song.isRadio && state.durationMs > 0) {
                    LinearProgressIndicator(
                        progress = { (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) },
                        modifier = Modifier.width(cover + 60.dp).height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = Color(0xFFFF3D77), trackColor = Color.White.copy(alpha = 0.2f)
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.width(cover + 60.dp)) {
                        Text(fmt(state.positionMs), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                        Spacer(Modifier.weight(1f))
                        Text(fmt(state.durationMs), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    }
                } else if (song.isRadio) {
                    Text("● CANLI", color = Color(0xFFFF3D77), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                // 1. sıra: önceki / çal / sonraki (sol kolon dar olsa da sığsın diye iki sıra)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundBtn(Icons.Default.SkipPrevious, "Önceki") { vm.player.previous() }
                    RoundBtn(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Çal/Durdur", big = true,
                        modifier = Modifier.focusRequester(playFocus)) { vm.player.togglePlay() }
                    RoundBtn(Icons.Default.SkipNext, "Sonraki") { vm.player.next() }
                }
                Spacer(Modifier.height(10.dp))
                // 2. sıra: favori / karıştır / tekrarla
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvButton(if (liked) "Favorilerde" else "Favorilere ekle", if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder) {
                        if (song.isRadio) vm.toggleRadioFavorite(song) else vm.actions.toggleLike(song)
                    }
                    if (!song.isRadio) RoundBtn(Icons.Default.Shuffle, "Karıştır", small = true, active = state.shuffle) { vm.player.toggleShuffle() }
                    if (!song.isRadio) RoundBtn(
                        if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, "Tekrarla",
                        small = true, active = state.repeatMode != Player.REPEAT_MODE_OFF
                    ) { vm.player.cycleRepeat() }
                }
            }
            if (!song.isRadio) {
                Spacer(Modifier.width(24.dp))
                Box(Modifier.weight(1f).fillMaxHeight()) { TvLyrics(lyrics, state.positionMs + (offsets[song.id] ?: 0L)) }
            }
        }
    }
}

@Composable
private fun TvLyrics(lyrics: Lyrics?, positionMs: Long) {
    when {
        lyrics == null -> Text("Şarkı sözü bulunamadı", color = Color.White.copy(alpha = 0.45f), fontSize = 20.sp, modifier = Modifier.align0())
        lyrics.isSynced -> {
            val lines = lyrics.synced
            val current = lyrics.lineAt(positionMs).coerceAtLeast(0)
            val list = rememberLazyListState()
            LaunchedEffect(current) { runCatching { list.animateScrollToItem((current - 3).coerceAtLeast(0)) } }
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(vertical = 80.dp)) {
                itemsIndexed(lines) { i, l ->
                    Text(
                        l.text.ifBlank { "♪" },
                        color = when { i == current -> Color.White; i < current -> Color.White.copy(alpha = 0.35f); else -> Color.White.copy(alpha = 0.55f) },
                        fontSize = if (i == current) 26.sp else 21.sp,
                        fontWeight = if (i == current) FontWeight.Bold else FontWeight.Medium,
                        lineHeight = 34.sp
                    )
                }
            }
        }
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 40.dp)) {
            item { Text(lyrics.plain.orEmpty(), color = Color.White.copy(alpha = 0.85f), fontSize = 22.sp, lineHeight = 34.sp) }
        }
    }
}

private fun Modifier.align0(): Modifier = this.padding(top = 160.dp)

@Composable
private fun RoundBtn(
    icon: ImageVector, desc: String, modifier: Modifier = Modifier, big: Boolean = false, small: Boolean = false, active: Boolean = false, onClick: () -> Unit
) {
    TvFocusable(onClick = onClick, modifier = modifier, shape = CircleShape, focusScale = 1.12f) { focused ->
        Box(
            Modifier.size(if (big) 64.dp else if (small) 44.dp else 52.dp)
                .background(when { focused -> Color.White; big -> Color(0xFFFF3D77); else -> Color.White.copy(alpha = 0.12f) }),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, desc, Modifier.size(if (big) 36.dp else if (small) 22.dp else 28.dp),
                tint = when { focused -> Color.Black; active -> Color(0xFFFF6A8A); else -> Color.White })
        }
    }
}

private fun fmt(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

/** Çıkarken sor: müziği durdur mu, arka planda mı çalsın? */
@Composable
private fun ExitDialog(onStopAndExit: () -> Unit, onKeepPlaying: () -> Unit, onCancel: () -> Unit) {
    val first = remember { FocusRequester() }
    BackHandler { onCancel() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF1A1A22)).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Novay Sound'dan çık", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Müzik çalıyor. Ne yapmak istersin?", color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp)
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.focusRequester(first)) { TvButton("Müziği durdur ve çık", Icons.Default.PowerSettingsNew, onStopAndExit) }
                TvButton("Arka planda çalsın", Icons.Default.MusicNote, onKeepPlaying)
                TvButton("Vazgeç", null, onCancel)
            }
        }
    }
}
