package com.novay.sound.ui.home

import com.novay.sound.ui.theme.Ph
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.res.painterResource
import com.novay.sound.R
import com.novay.sound.ui.theme.BrandTitle
import com.novay.sound.ui.components.CastButton
import com.novay.sound.ui.smart.SmartListCards
import com.novay.sound.data.smart.SmartList
import com.novay.sound.data.smart.Mood
import com.novay.sound.data.settings.AppSettings
import com.novay.sound.data.settings.SettingsRepository
import com.novay.sound.data.settings.Toggle
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.novay.sound.data.model.Song
import com.novay.sound.data.repository.LibraryRepository
import com.novay.sound.data.youtube.YouTubeRepository
import com.novay.sound.ui.components.EmptyState
import com.novay.sound.ui.components.PlainChip
import com.novay.sound.ui.components.SectionHeader
import com.novay.sound.ui.components.SongPager
import com.novay.sound.ui.components.SongActions
import com.novay.sound.ui.components.SongCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val youtube: YouTubeRepository,
    private val generator: com.novay.sound.data.smart.PlaylistGenerator,
    private val follows: com.novay.sound.data.follow.FollowRepository,
    private val hidden: com.novay.sound.data.hidden.HiddenRepository,
    settings: SettingsRepository
) : ViewModel() {
    val settings = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    private fun <T> kotlinx.coroutines.flow.Flow<List<T>>.state() =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recent = library.recent.state()
    val favorites = library.favorites.state()
    val mostPlayed = library.mostPlayed.state()

    /** Gizlenen şarkı ve sanatçılar listeden hemen kaybolur. */
    private fun kotlinx.coroutines.flow.Flow<List<Song>>.visible() =
        combine(hidden.list) { songs, h -> songs.filterNot(h::hides) }.state()

    private val _quickPicks = MutableStateFlow<List<Song>>(emptyList())
    val quickPicks = _quickPicks.visible()
    private val _trending = MutableStateFlow<List<Song>>(emptyList())
    val trending = _trending.visible()
    private val _newReleases = MutableStateFlow<List<Song>>(emptyList())
    val newReleases = _newReleases.visible()
    private val _mixes = MutableStateFlow<List<com.novay.sound.data.smart.Mix>>(emptyList())
    val mixes = _mixes.asStateFlow()

    private var loading: kotlinx.coroutines.Job? = null
    private var trendingAt = 0L

    init {
        viewModelScope.launch { hidden.list.collect { loadMixes() } }
        // İnternetsiz açıldıysa boş kalan bölümler bağlantı gelince dolar
        viewModelScope.launch {
            youtube.networkAvailable.collectLatest { kotlinx.coroutines.delay(1_500); refreshIfNeeded() }
        }
    }

    private suspend fun loadMixes() { _mixes.value = runCatching { generator.mixes() }.getOrDefault(emptyList()) }

    /** Ana sayfa her göründüğünde: boş ya da eskimiş bölümleri yükle. */
    fun refreshIfNeeded() {
        if (loading?.isActive == true) return
        loading = viewModelScope.launch {
            launch { loadMixes() }
            if (_quickPicks.value.isEmpty()) launch {
                _quickPicks.value = runCatching { generator.quickPicksCached() }.getOrDefault(emptyList())
            }
            launch {
                val fresh = runCatching { generator.newReleases(follows.artists.value.map { it.url }) }.getOrDefault(emptyList())
                if (fresh.isNotEmpty() || _newReleases.value.isEmpty()) _newReleases.value = fresh
            }
            val now = System.currentTimeMillis()
            if (_trending.value.isEmpty() || now - trendingAt > 6 * 3_600_000) launch {
                runCatching { youtube.trending() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { _trending.value = it.take(20); trendingAt = now }
            }
        }
    }

    /** Son dinlenen şarkıya benzeyenlerden "Hızlı seçimler". İnternet yoksa eldekiler kalır. */
    fun refreshQuickPicks(force: Boolean = false) = viewModelScope.launch {
        runCatching { generator.quickPicksCached(force) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { _quickPicks.value = it }
    }
}

/** Ana ekrandaki "Araçlar" bölümünün eylemleri. */
data class HomeTools(
    val onLyricsSearch: () -> Unit = {},
    val onDuration: (Int) -> Unit = {},
    val onMultiArtist: (List<String>) -> Unit = {},
    val loadArtists: suspend () -> List<String> = { emptyList() }
)

@Composable
fun HomeScreen(
    actions: SongActions,
    currentId: String?,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSmart: (SmartList) -> Unit,
    onOpenCar: () -> Unit,
    onMood: (Mood) -> Unit,
    onVoice: (String) -> Unit = {},
    onMix: (com.novay.sound.data.smart.Mix) -> Unit = {},
    tools: HomeTools = HomeTools(),
    onGlow: (Float) -> Unit = {},
    toTop: kotlinx.coroutines.flow.Flow<Unit> = kotlinx.coroutines.flow.emptyFlow(),
    vm: HomeViewModel = hiltViewModel()
) {
    val recent by vm.recent.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val mostPlayed by vm.mostPlayed.collectAsStateWithLifecycle()
    val quick by vm.quickPicks.collectAsStateWithLifecycle()
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refreshIfNeeded(); onPauseOrDispose { } }
    val mixes by vm.mixes.collectAsStateWithLifecycle()
    val newReleases by vm.newReleases.collectAsStateWithLifecycle()
    val trending by vm.trending.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    var durationDialog by rememberSaveable { mutableStateOf(false) }
    var artistDialog by rememberSaveable { mutableStateOf(false) }

    val voiceLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { r -> r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onVoice) }
    // Üstteki renk geçişi aşağı kaydırdıkça söner
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(list) {
        androidx.compose.runtime.snapshotFlow {
            if (list.firstVisibleItemIndex > 1) 0f else (1f - (list.firstVisibleItemIndex * 200 + list.firstVisibleItemScrollOffset) / 700f).coerceIn(0f, 1f)
        }.collect(onGlow)
    }
    // Ana sayfa sekmesine tekrar basıldı
    androidx.compose.runtime.LaunchedEffect(list, toTop) { toTop.collect { list.animateScrollToItem(0) } }

    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(painterResource(R.drawable.logo_mark), null, Modifier.size(30.dp))
                Spacer(Modifier.width(8.dp))
                BrandTitle(Modifier.weight(1f), fontSize = 20.sp)
                // Sesli asistan: "90'lardan hareketli Türkçe pop çal", "Tarkan gibi şarkılar"...
                IconButton(onClick = {
                    runCatching {
                        voiceLauncher.launch(
                            android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Ne dinlemek istersin? Ör. \"90'lardan hareketli Türkçe pop\"")
                        )
                    }
                }) { Icon(Ph.Mic, "Sesli asistan") }
                CastButton()
                IconButton(onClick = onOpenSettings) { Icon(Ph.Settings, "Ayarlar") }
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (favorites.isNotEmpty()) item { PlainChip("Karışık favoriler") { actions.play(favorites.shuffled(), 0) } }
                if (s.on(Toggle.SHOW_MOODS)) items(Mood.entries.toList()) { m -> PlainChip(m.label) { onMood(m) } }
                item { PlainChip("Araç modu", onOpenCar) }
            }
        }

        if (recent.isEmpty() && favorites.isEmpty()) {
            item {
                EmptyState(Ph.MusicNote, "Henüz bir şey dinlemedin.\nArayarak başla!")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Button(onClick = onOpenSearch) { Text("Şarkı ara") }
                }
            }
        }

        if (s.on(Toggle.SHOW_QUICK) && quick.isNotEmpty()) {
            item {
                SectionHeader("Hızlı seçimler", { actions.play(quick, 0) }) {
                    IconButton(onClick = { vm.refreshQuickPicks(force = true) }) { Icon(Ph.Refresh, "Yenile", Modifier.size(20.dp)) }
                }
            }
            item { SongPager(quick, currentId, actions) }
        }
        if (mixes.isNotEmpty()) {
            item { SectionHeader("Sana özel mix'ler") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(mixes, key = { it.id }) { m -> MixCard(m) { onMix(m) } }
                }
            }
        }
        pagerSection("Son çalınanlar", recent.take(20), currentId, actions)
        pagerSection("Yeni çıkanlar", newReleases, currentId, actions)
        if (s.on(Toggle.SHOW_SMART) && (recent.isNotEmpty() || favorites.isNotEmpty())) {
            item { SectionHeader("Senin için") }
            item { SmartListCards(onOpenSmart) }
        }
        if (s.on(Toggle.SHOW_TRENDING)) pagerSection("Türkiye'de trend", trending, currentId, actions)
        if (favorites.isNotEmpty()) {
            item { SectionHeader("Favoriler", { actions.play(favorites, 0) }) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(favorites, key = { _, x -> x.id }) { i, song -> SongCard(song, onClick = { actions.play(favorites, i) }) }
                }
            }
        }
        pagerSection("En çok dinlenenler", mostPlayed.take(20), currentId, actions)

        item { SectionHeader("Araçlar") }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { PlainChip("Sözden şarkı bul", tools.onLyricsSearch) }
                item { PlainChip("Süreye göre liste") { durationDialog = true } }
                item { PlainChip("Çoklu sanatçı radyosu") { artistDialog = true } }
            }
        }
    }

    if (durationDialog) DurationDialog(onDismiss = { durationDialog = false }, onCreate = { durationDialog = false; tools.onDuration(it) })
    if (artistDialog) MultiArtistDialog(tools.loadArtists, onDismiss = { artistDialog = false },
        onStart = { artistDialog = false; tools.onMultiArtist(it) })
}

@Composable
private fun MixCard(mix: com.novay.sound.data.smart.Mix, onClick: () -> Unit) {
    Column(Modifier.width(156.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).clickable(onClick = onClick)) {
        androidx.compose.foundation.layout.Box(Modifier.size(156.dp)) {
            com.novay.sound.ui.components.Artwork(mix.cover, Modifier.fillMaxSize(), corner = 10.dp, large = true, px = com.novay.sound.util.ArtworkUrls.CARD)
            // Kapağın altı koyulaşır, üstünde "MIX" yazısı her resimde okunur
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(0.45f to androidx.compose.ui.graphics.Color.Transparent, 1f to com.novay.sound.ui.theme.BrandViolet.copy(alpha = 0.9f))
            ))
            Text("MIX", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
        }
        Text(mix.title, style = MaterialTheme.typography.titleSmall, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(mix.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.pagerSection(
    title: String, songs: List<Song>, currentId: String?, actions: SongActions
) {
    if (songs.isEmpty()) return
    item(key = "title_$title", contentType = "title") { SectionHeader(title, { actions.play(songs, 0) }) }
    item(key = "row_$title", contentType = "pager") { SongPager(songs, currentId, actions) }
}

@Composable
private fun DurationDialog(onDismiss: () -> Unit, onCreate: (Int) -> Unit) {
    var minutes by remember { mutableFloatStateOf(45f) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Süreye göre liste") },
        text = {
            Column {
                Text("${minutes.toInt()} dakika", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                androidx.compose.material3.Slider(value = minutes, onValueChange = { minutes = it }, valueRange = 15f..180f, steps = 10)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30, 45, 60, 90).forEach { m ->
                        androidx.compose.material3.FilterChip(selected = minutes.toInt() == m, onClick = { minutes = m.toFloat() },
                            label = { Text("$m") })
                    }
                }
                Text("Favorilerin, son dinlediklerin ve benzerlerinden hazırlanır, kitaplığa kaydedilir.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onCreate(minutes.toInt()) }) { Text("Hazırla ve çal") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}

@Composable
private fun MultiArtistDialog(load: suspend () -> List<String>, onDismiss: () -> Unit, onStart: (List<String>) -> Unit) {
    val candidates by androidx.compose.runtime.produceState(emptyList<String>()) { value = load() }
    val selected = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    var custom by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Çoklu sanatçı radyosu") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text("2-5 sanatçı seç (${selected.size} seçili)", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (selected.filter { it !in candidates } + candidates).forEach { a ->
                        androidx.compose.material3.FilterChip(
                            selected = a in selected,
                            onClick = { if (a in selected) selected.remove(a) else if (selected.size < 5) selected.add(a) },
                            label = { Text(a, maxLines = 1) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(custom, { custom = it }, singleLine = true,
                        label = { Text("Başka sanatçı ekle") }, modifier = Modifier.weight(1f))
                    androidx.compose.material3.TextButton(enabled = custom.isNotBlank() && selected.size < 5, onClick = {
                        if (custom.trim() !in selected) selected.add(custom.trim()); custom = ""
                    }) { Text("Ekle") }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(enabled = selected.size >= 2, onClick = { onStart(selected.toList()) }) { Text("Radyoyu başlat") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("İptal") } }
    )
}
