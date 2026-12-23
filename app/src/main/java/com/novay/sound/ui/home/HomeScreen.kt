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
import com.novay.sound.ui.components.QuickTile
import com.novay.sound.ui.components.SectionTitle
import com.novay.sound.ui.components.SongActions
import com.novay.sound.ui.components.SongCard
import com.novay.sound.ui.components.SongRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val youtube: YouTubeRepository,
    private val generator: com.novay.sound.data.smart.PlaylistGenerator,
    settings: SettingsRepository
) : ViewModel() {
    val settings = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    private fun <T> kotlinx.coroutines.flow.Flow<List<T>>.state() =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recent = library.recent.state()
    val favorites = library.favorites.state()
    val mostPlayed = library.mostPlayed.state()

    private val _quickPicks = MutableStateFlow<List<Song>>(emptyList())
    val quickPicks = _quickPicks.asStateFlow()

    private val _trending = MutableStateFlow<List<Song>>(emptyList())
    val trending = _trending.asStateFlow()

    init {
        refreshQuickPicks()
        viewModelScope.launch { _trending.value = runCatching { youtube.trending() }.getOrDefault(emptyList()).take(20) }
    }

    /** Son dinlenen şarkıya benzeyenlerden "Hızlı seçimler". */
    fun refreshQuickPicks(force: Boolean = false) = viewModelScope.launch {
        _quickPicks.value = runCatching { generator.quickPicksCached(force) }.getOrDefault(emptyList())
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
    tools: HomeTools = HomeTools(),
    vm: HomeViewModel = hiltViewModel()
) {
    val recent by vm.recent.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val mostPlayed by vm.mostPlayed.collectAsStateWithLifecycle()
    val quick by vm.quickPicks.collectAsStateWithLifecycle()
    val trending by vm.trending.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    var durationDialog by rememberSaveable { mutableStateOf(false) }
    var artistDialog by rememberSaveable { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(painterResource(R.drawable.logo_mark), null, Modifier.size(30.dp))
                Spacer(Modifier.width(8.dp))
                BrandTitle(Modifier.weight(1f), fontSize = 20.sp)
                IconButton(onClick = onOpenCar) { Icon(Ph.DirectionsCar, "Araç modu") }
                CastButton()
                IconButton(onClick = onOpenSettings) { Icon(Ph.Settings, "Ayarlar") }
            }
        }
        // Arama çubuğu: dokununca arama ekranı, mikrofonla sesli komut
        item {
                // Sesli asistan: "90'lardan hareketli Türkçe pop çal", "Tarkan gibi şarkılar"...
                val voiceLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
                ) { r -> r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onVoice) }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(54.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(27.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(onClick = onOpenSearch).padding(start = 18.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ph.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Şarkı, sanatçı veya albüm ara", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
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
                }
        }

        // Tek dokunuşla başla: favoriler karışık + son çalınanlar
        val tiles = recent.take(if (favorites.isEmpty()) 6 else 5)
        if (tiles.isNotEmpty() || favorites.isNotEmpty()) item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val cells = buildList<@Composable (Modifier) -> Unit> {
                    if (favorites.isNotEmpty()) add { m ->
                        QuickTile("Karışık favoriler", { actions.play(favorites.shuffled(), 0) }, m, icon = Ph.Shuffle)
                    }
                    tiles.forEachIndexed { i, song ->
                        add { m -> QuickTile(song.title, { actions.play(recent, i) }, m, artwork = song.thumbnailUrl, current = song.id == currentId) }
                    }
                }
                cells.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { cell -> cell(Modifier.weight(1f)) }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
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

        if (s.on(Toggle.SHOW_SMART) && (recent.isNotEmpty() || favorites.isNotEmpty())) {
            item { SectionTitle("Senin için") }
            item { SmartListCards(onOpenSmart) }
        }

        if (s.on(Toggle.SHOW_MOODS)) {
            item { SectionTitle("Ruh haline göre") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Mood.entries.toList()) { m ->
                        AssistChip(onClick = { onMood(m) }, leadingIcon = { ChipIcon(m.icon()) }, label = { Text(m.label) })
                    }
                }
            }
        }

        if (s.on(Toggle.SHOW_QUICK) && quick.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Hızlı seçimler", Modifier.weight(1f))
                    IconButton(onClick = { vm.refreshQuickPicks(force = true) }, modifier = Modifier.padding(top = 12.dp, end = 4.dp)) {
                        Icon(Ph.Refresh, "Yenile")
                    }
                }
            }
            itemsIndexed(quick, key = { _, s -> "q" + s.id }) { i, song ->
                SongRow(song, song.id == currentId, actions, onClick = { actions.play(quick, i) })
            }
        }

        if (s.on(Toggle.SHOW_TRENDING)) horizontalSection("Türkiye'de trend", trending, actions)
        horizontalSection("Son çalınanlar", recent.drop(5), actions)
        horizontalSection("Favoriler", favorites, actions)

        if (mostPlayed.isNotEmpty()) {
            item { SectionTitle("En çok dinlenenler") }
            itemsIndexed(mostPlayed.take(10), key = { _, s -> "m" + s.id }) { i, song ->
                SongRow(song, song.id == currentId, actions, onClick = { actions.play(mostPlayed, i) })
            }
        }

        item { SectionTitle("Araçlar") }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { AssistChip(onClick = tools.onLyricsSearch, leadingIcon = { ChipIcon(Ph.Lyrics) }, label = { Text("Sözden şarkı bul") }) }
                item { AssistChip(onClick = { durationDialog = true }, leadingIcon = { ChipIcon(Ph.Timer) }, label = { Text("Süreye göre liste") }) }
                item { AssistChip(onClick = { artistDialog = true }, leadingIcon = { ChipIcon(Ph.Users) }, label = { Text("Çoklu sanatçı radyosu") }) }
            }
        }
    }

    if (durationDialog) DurationDialog(onDismiss = { durationDialog = false }, onCreate = { durationDialog = false; tools.onDuration(it) })
    if (artistDialog) MultiArtistDialog(tools.loadArtists, onDismiss = { artistDialog = false },
        onStart = { artistDialog = false; tools.onMultiArtist(it) })
}

@Composable
private fun ChipIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) =
    Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)

private fun Mood.icon() = when (this) {
    Mood.SPORT -> Ph.Barbell; Mood.FOCUS -> Ph.Headphones; Mood.ROAD -> Ph.Road; Mood.CALM -> Ph.Bedtime
    Mood.PARTY -> Ph.Confetti; Mood.ROMANTIC -> Ph.FavoriteBorder; Mood.SAD -> Ph.Rain; Mood.RAP -> Ph.Stage
    Mood.KARADENIZ -> Ph.Waves; Mood.TURKU -> Ph.Guitar
}

private fun androidx.compose.foundation.lazy.LazyListScope.horizontalSection(
    title: String, songs: List<Song>, actions: SongActions
) {
    if (songs.isEmpty()) return
    item(key = "title_$title") { SectionTitle(title) }
    item(key = "row_$title") {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(songs, key = { _, s -> s.id }) { i, song ->
                SongCard(song, onClick = { actions.play(songs, i) })
            }
        }
    }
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
