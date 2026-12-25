package com.novay.sound.ui.player

import com.novay.sound.ui.theme.Ph
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.novay.sound.download.DlState
import com.novay.sound.playback.PlayerState
import com.novay.sound.ui.MainViewModel
import com.novay.sound.ui.components.Artwork
import com.novay.sound.ui.components.CastButton
import com.novay.sound.ui.components.shareSong
import com.novay.sound.ui.components.LocalDownloads
import com.novay.sound.ui.components.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun FullPlayer(
    state: PlayerState,
    vm: MainViewModel,
    accent: Color,
    isLiked: Boolean,
    onClose: () -> Unit,
    onOpenEqualizer: () -> Unit
) {
    val song = state.song ?: return
    val player = vm.player
    val actions = vm.actions
    val sleep by vm.sleepTimer.state.collectAsStateWithLifecycle()
    val download = LocalDownloads.current[song.id]
    val radioFavs by vm.radioFavorites.collectAsStateWithLifecycle()

    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showSleep by rememberSaveable { mutableStateOf(false) }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showRelated by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    var showVideo by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }  // başlangıç konumu, önceden çalıyor muydu
    var dragTotal by remember { mutableFloatStateOf(0f) }
    val bg = MaterialTheme.colorScheme.background
    val context = androidx.compose.ui.platform.LocalContext.current

    val settings by vm.settings.collectAsStateWithLifecycle()
    val blur = settings.on(com.novay.sound.data.settings.Toggle.BLUR_BG) &&
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && song.thumbnailUrl != null

    // Bulanık kapak (Android 12+): en altta, üstüne okunabilirlik için temaya göre perde
    if (blur) Box(Modifier.fillMaxSize().background(bg)) {
        coil3.compose.AsyncImage(
            model = com.novay.sound.util.ArtworkUrls.best(song.thumbnailUrl, large = false) ?: song.thumbnailUrl, contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(70.dp).graphicsLayer { scaleX = 1.3f; scaleY = 1.3f }
        )
        Box(Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(bg.copy(alpha = 0.35f), bg.copy(alpha = 0.6f), bg.copy(alpha = 0.92f)))
        ))
    }

    Box(
        Modifier.fillMaxSize()
            .then(if (blur) Modifier else Modifier.background(bg)
                .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.40f), bg, bg))))
            .pointerInput(showLyrics, showRelated) {   // aşağı kaydırınca kapat (liste açıkken kapalı)
                if (showLyrics || showRelated) return@pointerInput
                detectVerticalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onDragEnd = { if (dragTotal > 180f) onClose() },
                    onVerticalDrag = { _, amount -> dragTotal += amount }
                )
            }
    ) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ---- Üst çubuk ----
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Ph.KeyboardArrowDown, "Kapat", Modifier.size(32.dp)) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Şimdi çalıyor", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (sleep.active) SleepCountdown(sleep.endAt, accent)
                }
                CastButton()
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Ph.MoreVert, "Menü") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (!song.isRadio) DropdownMenuItem(
                            text = { Text("Hız ve ton (%.2gx)".format(state.speed)) },
                            leadingIcon = { Icon(Ph.Speed, null) },
                            onClick = { menu = false; showSpeed = true })
                        DropdownMenuItem(text = { Text("Ekolayzer") }, leadingIcon = { Icon(Ph.GraphicEq, null) },
                            onClick = { menu = false; onOpenEqualizer() })
                        if (!song.isLocal && !song.isRadio) DropdownMenuItem(text = { Text("Paylaş") }, leadingIcon = { Icon(Ph.Share, null) },
                            onClick = { menu = false; shareSong(context, song) })
                        if (!song.isLocal && !song.isRadio) DropdownMenuItem(text = { Text("Videoyu izle") },
                            leadingIcon = { Icon(Ph.OndemandVideo, null) },
                            onClick = {
                                menu = false
                                showVideo = player.position.value to state.isPlaying
                                player.pause()
                            })
                        if (!song.isRadio) DropdownMenuItem(text = { Text("Sanatçıya git") }, leadingIcon = { Icon(Ph.Person, null) },
                            onClick = { menu = false; actions.openArtist(song) })
                        if (!song.isRadio) DropdownMenuItem(text = { Text("Çalma listesine ekle") },
                            leadingIcon = { Icon(Ph.PlaylistAdd, null) },
                            onClick = { menu = false; actions.addToPlaylist(song) })
                        if (!song.isRadio) {
                            DropdownMenuItem(text = { Text("Bu şarkıyı bir daha önerme") }, leadingIcon = { Icon(Ph.VisibilityOff, null) },
                                onClick = { menu = false; actions.hideSong(song) })
                            if (song.artist.isNotBlank()) DropdownMenuItem(text = { Text("Bu sanatçıyı bir daha önerme") },
                                leadingIcon = { Icon(Ph.PersonOff, null) }, onClick = { menu = false; actions.hideArtist(song) })
                        }
                        if (song.isLocal || song.isRadio) Unit
                        else if (download == null || download.state == DlState.FAILED) {
                            DropdownMenuItem(text = { Text("İndir") }, leadingIcon = { Icon(Ph.Download, null) },
                                onClick = { menu = false; actions.download(song) })
                        } else {
                            DropdownMenuItem(text = { Text("İndirmeyi sil") }, leadingIcon = { Icon(Ph.DeleteOutline, null) },
                                onClick = { menu = false; actions.removeDownload(song.id) })
                        }
                    }
                }
            }

            // ---- Kapak veya sözler ----
            val pane = if (song.isRadio) 0 else if (showLyrics) 1 else if (showRelated && !song.isLocal) 2 else 0
            AnimatedContent(pane, label = "pane", modifier = Modifier.weight(1f).fillMaxWidth()) { shown ->
                if (shown == 2) {
                    RelatedPane(song, vm, Modifier.fillMaxSize())
                } else if (shown == 1) {
                    LyricsPane(song, vm, onSeek = player::seekTo, modifier = Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        // Yana kaydır: önceki / sonraki. Sol ya da sağ yarıya çift dokun: 10 sn geri / ileri
                        val scope = androidx.compose.runtime.rememberCoroutineScope()
                        val slide = remember { androidx.compose.animation.core.Animatable(0f) }
                        var jump by remember { mutableStateOf<String?>(null) }
                        LaunchedEffect(jump) { if (jump != null) { delay(700); jump = null } }
                        Artwork(
                            song.thumbnailUrl,
                            Modifier.fillMaxWidth().aspectRatio(1f)
                                .graphicsLayer { translationX = slide.value; alpha = 1f - (kotlin.math.abs(slide.value) / size.width).coerceIn(0f, 0.6f) }
                                .pointerInput(song.isRadio) {
                                    detectHorizontalDragGestures(
                                        onDragEnd = {
                                            val x = slide.value
                                            if (x < -size.width * 0.2f) player.next() else if (x > size.width * 0.2f) player.previous()
                                            scope.launch { slide.animateTo(0f) }
                                        },
                                        onDragCancel = { scope.launch { slide.animateTo(0f) } }
                                    ) { change, amount -> change.consume(); scope.launch { slide.snapTo(slide.value + amount) } }
                                }
                                .pointerInput(song.isRadio) {
                                    if (!song.isRadio) detectTapGestures(onDoubleTap = { at ->
                                        val back = at.x < size.width / 2
                                        player.seekBy(if (back) -10_000 else 10_000)
                                        jump = if (back) "10 sn geri" else "10 sn ileri"
                                    })
                                }
                                .shadow(24.dp, RoundedCornerShape(20.dp), ambientColor = accent, spotColor = accent),
                            corner = 20.dp,
                            large = true
                        )
                        jump?.let {
                            Text(it, color = Color.White, style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 10.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // ---- Başlık + favori ----
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        maxLines = 1, modifier = Modifier.basicMarquee())
                    Text(state.liveTitle?.let { "♪ $it" } ?: song.artist, style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                        modifier = Modifier.basicMarquee().clickable(enabled = !song.isRadio) { actions.openArtist(song) })
                }
                val liked = if (song.isRadio) radioFavs.any { it.id == song.id } else isLiked
                IconButton(onClick = { if (song.isRadio) vm.toggleRadioFavorite(song) else actions.toggleLike(song) }) {
                    Icon(
                        if (liked) Ph.Favorite else Ph.FavoriteBorder,
                        "Favori", tint = if (liked) accent else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // ---- İlerleme (radyoda canlı göstergesi) ----
            if (song.isRadio) {
                Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(Color(0xFFE53935), androidx.compose.foundation.shape.CircleShape))
                    Spacer(Modifier.size(8.dp))
                    Text("CANLI YAYIN", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else SeekBar(song.id, state.durationMs, player)

            Spacer(Modifier.height(8.dp))

            // ---- Kontroller ----
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = player::toggleShuffle) {
                    Icon(Ph.Shuffle, "Karıştır",
                        tint = if (state.shuffle) accent else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = player::previous, Modifier.size(56.dp)) {
                    Icon(Ph.SkipPrevious, "Önceki", Modifier.size(40.dp))
                }
                FilledIconButton(onClick = player::togglePlay, modifier = Modifier.size(76.dp)) {
                    if (state.isBuffering) {
                        CircularProgressIndicator(Modifier.size(32.dp), color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(if (state.isPlaying) Ph.Pause else Ph.PlayArrow,
                            if (state.isPlaying) "Duraklat" else "Oynat", Modifier.size(44.dp))
                    }
                }
                IconButton(onClick = player::next, Modifier.size(56.dp)) {
                    Icon(Ph.SkipNext, "Sonraki", Modifier.size(40.dp))
                }
                IconButton(onClick = player::cycleRepeat) {
                    Icon(
                        if (state.repeatMode == Player.REPEAT_MODE_ONE) Ph.RepeatOne else Ph.Repeat,
                        "Tekrar",
                        tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) accent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ---- Alt eylemler: simgenin ne yaptığı altında yazar ----
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                if (!song.isRadio) {
                    PlayerAction(Ph.Lyrics, "Sözler", showLyrics, accent) { showLyrics = !showLyrics; showRelated = false }
                    if (!song.isLocal) PlayerAction(Ph.Related, "Benzer", showRelated, accent) { showRelated = !showRelated; showLyrics = false }
                    PlayerAction(Ph.PlaylistAdd, "Listeye", false, accent) { actions.addToPlaylist(song) }
                    if (!song.isLocal) {
                        val done = download?.state == DlState.DONE
                        val busy = download != null && !done && download.state != DlState.FAILED
                        PlayerAction(
                            if (done) Ph.DownloadDone else Ph.Download,
                            if (done) "İndirildi" else if (busy) "%${download?.percent ?: 0}" else "İndir", done || busy, accent
                        ) { if (!done && !busy) actions.download(song) }
                    }
                }
                PlayerAction(Ph.Bedtime, "Uyku", sleep.active, accent) { showSleep = true }
                PlayerAction(Ph.QueueMusic, "Sıra", false, accent) { showQueue = true }
            }
        }
    }

    showVideo?.let { (start, wasPlaying) ->
        VideoDialog(song, start) { pos ->
            showVideo = null
            player.seekTo(pos)
            if (wasPlaying) player.resume()
        }
    }
    if (showQueue) QueueSheet(state, player, onDismiss = { showQueue = false }, onTune = vm::tuneRadio, onSave = vm::saveQueue)
    if (showSpeed) SpeedSheet(state.speed, state.pitch, onChange = player::setSpeed, onDismiss = { showSpeed = false })
    if (showSleep) SleepTimerSheet(
        state = sleep,
        onStart = vm.sleepTimer::start,
        onEndOfSong = vm.sleepTimer::endOfSong,
        onCancel = vm.sleepTimer::cancel,
        onDismiss = { showSleep = false }
    )
}

/** Süre çubuğu ve sayaç: konum ve sürükleme yalnız burayı yeniler. */
@Composable
private fun SeekBar(songId: String, durationMs: Long, player: com.novay.sound.playback.PlayerConnection) {
    val positionMs by player.position.collectAsStateWithLifecycle()
    var dragging by remember(songId) { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val duration = durationMs.coerceAtLeast(1L)
    val position = if (dragging) dragValue else positionMs.toFloat() / duration
    Column {
        Slider(
            value = position.coerceIn(0f, 1f),
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = { player.seekTo((dragValue * duration).toLong()); dragging = false },
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration((position * duration).toLong()).ifEmpty { "0:00" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(durationMs),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.PlayerAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, accent: Color, onClick: () -> Unit
) {
    val color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = label, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, softWrap = false,
            modifier = Modifier.padding(top = 4.dp))
    }
}

/** Çalan şarkıya benzeyenler: dokununca listenin tamamı o şarkıdan başlar. */
@Composable
private fun RelatedPane(song: com.novay.sound.data.model.Song, vm: MainViewModel, modifier: Modifier) {
    val songs by androidx.compose.runtime.produceState<List<com.novay.sound.data.model.Song>?>(null, song.id) { value = null; value = vm.related(song) }
    val list = songs
    Box(modifier, contentAlignment = Alignment.Center) {
        if (list == null) CircularProgressIndicator()
        else if (list.isEmpty()) Text("Benzer şarkı bulunamadı", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
            items(list.size) { i ->
                com.novay.sound.ui.components.SongRow(list[i], false, vm.actions, onClick = { vm.actions.play(list, i) })
            }
        }
    }
}

@Composable
private fun SleepCountdown(endAt: Long?, accent: Color) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endAt) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val text = if (endAt == null) "Şarkı bitince duracak" else {
        val left = ((endAt - now) / 1000).coerceAtLeast(0)
        "Uyku: %d:%02d".format(left / 60, left % 60)
    }
    Text(text, style = MaterialTheme.typography.labelSmall, color = accent)
}
