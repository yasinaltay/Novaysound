package com.novay.sound.ui.search

import com.novay.sound.ui.theme.Ph
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.novay.sound.data.model.Song
import com.novay.sound.data.youtube.SearchFilter
import com.novay.sound.data.settings.SettingsRepository
import com.novay.sound.data.settings.Toggle
import com.novay.sound.data.youtube.ArtistItem
import com.novay.sound.ui.components.Artwork
import com.novay.sound.ui.artist.formatCount
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import com.novay.sound.data.youtube.SearchPage
import com.novay.sound.data.youtube.YouTubeRepository
import com.novay.sound.ui.components.EmptyState
import com.novay.sound.ui.components.SongActions
import com.novay.sound.ui.components.SongRow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SearchUi {
    data object Idle : SearchUi
    data object Loading : SearchUi
    data class Results(
        val songs: List<Song>,
        val canLoadMore: Boolean,
        val loadingMore: Boolean = false,
        val artists: List<ArtistItem> = emptyList(),
        val albums: List<com.novay.sound.data.youtube.AlbumItem> = emptyList(),
        val fromVideos: Boolean = false,         // YouTube Music cevap vermedi
        val verified: Set<String> = emptySet()   // sözden bulmada sözleri gerçekten eşleşenler
    ) : SearchUi
    data class Error(val message: String) : SearchUi
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val youtube: YouTubeRepository,
    private val settings: SettingsRepository,
    private val lyricsFinder: com.novay.sound.data.lyrics.LyricsFinder
) : ViewModel() {

    val history = settings.searchHistory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun removeHistory(q: String) = viewModelScope.launch { settings.removeSearch(q) }
    fun clearHistory() = viewModelScope.launch { settings.clearSearches() }

    val query = MutableStateFlow("")
    val filter = MutableStateFlow(SearchFilter.SONGS)

    private val _ui = MutableStateFlow<SearchUi>(SearchUi.Idle)
    val ui = _ui.asStateFlow()

    val suggestions = query.debounce(300).mapLatest { q ->
        if (q.length < 2 || filter.value == SearchFilter.LYRICS || youtube.parseLink(q) != null) emptyList() else youtube.suggestions(q)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var page: SearchPage? = null
    private var job: Job? = null

    fun isLink(text: String) = youtube.parseLink(text) != null || text.contains("open.spotify.com")

    fun search(q: String = query.value) {
        if (q.isBlank()) return
        query.value = q
        viewModelScope.launch { if (settings.current().on(Toggle.SEARCH_HISTORY)) settings.addSearch(q) }
        job?.cancel()
        job = viewModelScope.launch {
            _ui.value = SearchUi.Loading
            try {
                if (filter.value == SearchFilter.LYRICS) {
                    page = null
                    val m = lyricsFinder.find(q.trim())
                    _ui.value = SearchUi.Results(m.songs, false, verified = m.verified)
                } else if (filter.value == SearchFilter.ALBUMS) {
                    page = null
                    _ui.value = SearchUi.Results(emptyList(), false, albums = youtube.searchAlbums(q.trim()))
                } else if (filter.value == SearchFilter.ARTISTS) {
                    page = null
                    _ui.value = SearchUi.Results(emptyList(), false, artists = youtube.searchArtists(q.trim()))
                } else {
                    val result = youtube.search(q.trim(), filter.value)
                    page = result
                    _ui.value = SearchUi.Results(result.songs, result.hasMore, fromVideos = result.fromVideos)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                com.novay.sound.util.CrashLogger.log("Arama hatası", e)
                _ui.value = SearchUi.Error(com.novay.sound.data.youtube.YouTubeErrors.text(e))
            }
        }
    }

    fun setFilter(f: SearchFilter) {
        filter.value = f
        if (query.value.isNotBlank() && _ui.value !is SearchUi.Idle) search()
    }

    fun loadMore() {
        val p = page ?: return
        val cur = _ui.value as? SearchUi.Results ?: return
        if (!cur.canLoadMore || cur.loadingMore) return
        _ui.value = cur.copy(loadingMore = true)
        viewModelScope.launch {
            runCatching { youtube.searchMore(p) }
                .onSuccess {
                    page = it
                    _ui.value = SearchUi.Results((cur.songs + it.songs).distinctBy { s -> s.id }, it.hasMore, fromVideos = it.fromVideos)
                }
                .onFailure { _ui.value = cur.copy(loadingMore = false, canLoadMore = false) }
        }
    }

    fun clear() {
        job?.cancel()
        query.value = ""
        _ui.value = SearchUi.Idle
    }
}

@Composable
fun SearchScreen(
    actions: SongActions,
    currentId: String?,
    onLink: (String) -> Boolean,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit = {},
    requestedFilter: SearchFilter? = null,
    onFilterConsumed: () -> Unit = {},
    vm: SearchViewModel = hiltViewModel()
) {
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val clipboard = LocalClipboardManager.current
    val focus = remember { FocusRequester() }

    val voice = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { r ->
        r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
            vm.query.value = it
            keyboard?.hide()
            vm.search(it)
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    fun startVoice() {
        val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Şarkı veya sanatçı söyle")
        runCatching { voice.launch(intent) }.onFailure {
            android.widget.Toast.makeText(context, "Bu cihazda sesle arama yok", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun submit(text: String = query) {
        keyboard?.hide()
        if (vm.isLink(text)) { onLink(text); vm.clear() } else vm.search(text)
    }

    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    LaunchedEffect(requestedFilter) {
        requestedFilter?.let { vm.setFilter(it); onFilterConsumed(); focus.requestFocus() }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { vm.query.value = it },
            placeholder = {
                Text(if (filter == SearchFilter.LYRICS) "Aklında kalan sözü yaz…" else "Şarkı, sanatçı veya link",
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            leadingIcon = { Icon(Ph.Search, null) },
            trailingIcon = {
                Row {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = vm::clear) { Icon(Ph.Close, "Temizle") }
                    } else {
                        IconButton(onClick = ::startVoice) { Icon(Ph.Mic, "Sesle ara") }
                        IconButton(onClick = {
                            clipboard.getText()?.text?.let { submit(it) }
                        }) { Icon(Ph.ContentPaste, "Linki yapıştır") }
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedBorderColor = Color.Transparent
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            modifier = Modifier.fillMaxWidth().padding(16.dp).focusRequester(focus)
        )

        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = filter == SearchFilter.SONGS, onClick = { vm.setFilter(SearchFilter.SONGS) },
                label = { Text("Şarkılar") })
            FilterChip(selected = filter == SearchFilter.VIDEOS, onClick = { vm.setFilter(SearchFilter.VIDEOS) },
                label = { Text("Videolar") })
            FilterChip(selected = filter == SearchFilter.ARTISTS, onClick = { vm.setFilter(SearchFilter.ARTISTS) },
                label = { Text("Sanatçılar") })
            FilterChip(selected = filter == SearchFilter.ALBUMS, onClick = { vm.setFilter(SearchFilter.ALBUMS) },
                label = { Text("Albümler") })
            FilterChip(selected = filter == SearchFilter.LYRICS, onClick = { vm.setFilter(SearchFilter.LYRICS) },
                label = { Text("🎤 Sözden bul") })
        }

        when (val state = ui) {
            SearchUi.Idle -> LazyColumn(Modifier.fillMaxSize()) {
                if (query.isBlank() && history.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Son aramalar", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            androidx.compose.material3.TextButton(onClick = vm::clearHistory) { Text("Temizle") }
                        }
                    }
                    items(history, key = { "h_$it" }) { h ->
                        Row(
                            Modifier.fillMaxWidth().clickable { submit(h) }.padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Ph.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Box(Modifier.width(16.dp))
                            Text(h, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            IconButton(onClick = { vm.removeHistory(h) }) {
                                Icon(Ph.Close, "Sil", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                items(suggestions) { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable { submit(s) }.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Ph.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(Modifier.width(16.dp))
                        Text(s, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            SearchUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is SearchUi.Error -> EmptyState(Ph.ErrorOutline, state.message)
            is SearchUi.Results -> {
                val listState = rememberLazyListState()
                val nearEnd by remember {
                    derivedStateOf {
                        val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        last >= listState.layoutInfo.totalItemsCount - 4
                    }
                }
                LaunchedEffect(nearEnd) { if (nearEnd) vm.loadMore() }

                if (state.songs.isEmpty() && state.artists.isEmpty() && state.albums.isEmpty()) EmptyState(Ph.Search, "Sonuç bulunamadı")
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(vertical = 8.dp)) {
                    if (state.fromVideos) item(key = "from_videos", contentType = "note") {
                        Text("YouTube Music şu an cevap vermiyor, sonuçlar YouTube'dan", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                    }
                    items(state.albums, key = { "al" + it.url }, contentType = { "album" }) { a ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpenAlbum(a.url) }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Artwork(a.cover, Modifier.size(56.dp), corner = 8.dp)
                            Box(Modifier.width(14.dp))
                            Column {
                                Text(a.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOf("Albüm", a.artist, if (a.count > 0) "${a.count} şarkı" else "").filter { it.isNotBlank() }.joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                    items(state.artists, key = { it.url }, contentType = { "artist" }) { a ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpenArtist(a.url) }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Artwork(a.avatar, Modifier.size(56.dp).clip(CircleShape), corner = 28.dp)
                            Box(Modifier.width(14.dp))
                            Column {
                                Text(a.name, style = MaterialTheme.typography.bodyLarge)
                                if (a.subscribers > 0) Text("${formatCount(a.subscribers)} abone",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (state.verified.isNotEmpty()) item {
                        Text("✓ Sözleri eşleşenler", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    } else if (filter == SearchFilter.LYRICS && state.songs.isNotEmpty()) item {
                        Text("Sözleri doğrulanamadı, olası şarkılar:", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                    itemsIndexed(state.songs, key = { _, s -> s.id }, contentType = { _, _ -> "song" }) { i, song ->
                        if (state.verified.isNotEmpty() && i == state.verified.size) Text(
                            "Diğer olasılıklar", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        // Arama sonucuna dokununca: şarkı + benzerleri (radyo)
                        SongRow(song, song.id == currentId, actions, onClick = { actions.radio(song) })
                    }
                    if (state.loadingMore) item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}
