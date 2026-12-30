package com.novay.sound.ui

import com.novay.sound.ui.theme.Ph
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import com.novay.sound.ui.radio.RadioScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import kotlinx.coroutines.flow.collectLatest
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.novay.sound.ui.components.AddToPlaylistDialog
import com.novay.sound.ui.components.LocalDownloads
import com.novay.sound.ui.components.LocalNowPlaying
import com.novay.sound.ui.components.NowPlaying
import com.novay.sound.ui.artist.ArtistScreen
import com.novay.sound.ui.smart.SmartScreen
import com.novay.sound.ui.car.CarModeScreen
import com.novay.sound.ui.album.AlbumScreen
import com.novay.sound.ui.wrapped.WrappedScreen
import com.novay.sound.ui.learn.WordBookScreen
import com.novay.sound.ui.stats.StatsScreen
import com.novay.sound.ui.settings.EqualizerScreen
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import com.novay.sound.ui.home.HomeScreen
import com.novay.sound.ui.home.HomeTools
import com.novay.sound.ui.library.LibraryScreen
import com.novay.sound.ui.library.PlaylistScreen
import com.novay.sound.ui.player.FullPlayer
import com.novay.sound.ui.player.MiniPlayer
import com.novay.sound.ui.search.SearchScreen
import com.novay.sound.ui.settings.SettingsScreen
import androidx.compose.ui.unit.dp
import com.novay.sound.ui.theme.NovayTheme
import com.novay.sound.ui.theme.rememberArtworkAccent

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val TABS = listOf(
    Tab("home", "Ana sayfa", Ph.Home, Ph.HomeFill),
    Tab("search", "Ara", Ph.Search, Ph.SearchFill),
    Tab("radio", "Radyo", Ph.Radio, Ph.RadioFill),
    Tab("library", "Kitaplık", Ph.Bookmark, Ph.BookmarkFill)
)

@Composable
fun NovayRoot(vm: MainViewModel, darkTheme: Boolean) {
    val state by vm.playerState.collectAsStateWithLifecycle()
    val position = vm.player.position.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val accent by rememberArtworkAccent(state.song?.thumbnailUrl, settings.artworkColors, darkTheme, settings.accentColor)

    NovayTheme(darkTheme = darkTheme, pureBlack = settings.pureBlack, accent = accent) {
        val nav = rememberNavController()
        val snackbar = remember { SnackbarHostState() }
        val homeToTop = remember { kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
        var glow by remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
        var showPlayer by rememberSaveable { mutableStateOf(false) }
        val actions = vm.actions
        val currentId = state.song?.id

        val downloads by vm.downloadItems.collectAsStateWithLifecycle()
        val followed by vm.followedArtists.collectAsStateWithLifecycle()
        val pendingFilter by vm.pendingSearchFilter.collectAsStateWithLifecycle()

        // Yeni mesaj öncekinin yerini alır. Tam ekran oynatıcı ve sıra penceresi alttaki mesaj kutusunu örter: orada Toast
        val context = androidx.compose.ui.platform.LocalContext.current
        LaunchedEffect(Unit) {
            vm.messages.collectLatest {
                if (showPlayer) android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show()
                else snackbar.showSnackbar(it)
            }
        }
        LaunchedEffect(Unit) {
            vm.navigation.collect { route ->
                showPlayer = false
                if (route in setOf("home", "search", "radio", "library")) nav.navigateTab(route) else nav.navigate(route)
            }
        }
        NotificationPermission()

        CompositionLocalProvider(
            LocalDownloads provides downloads,
            LocalNowPlaying provides NowPlaying(state.song?.id, state.isPlaying)
        ) {

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val onHome = nav.currentBackStackEntryAsState().value?.destination?.route.let { it == null || it == "home" }
            if (onHome) HomeGlow(accent) { glow }
            Scaffold(
                containerColor = if (onHome) Color.Transparent else MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    if (nav.currentBackStackEntryAsState().value?.destination?.route !in setOf("car", "wrapped")) Column {
                        MiniPlayer(state, position = { position.value }, onOpen = { showPlayer = true },
                            onToggle = vm.player::togglePlay, onNext = vm.player::next, onPrevious = vm.player::previous,
                            onClose = vm.player::close)
                        BottomBar(nav, onHomeAgain = { homeToTop.tryEmit(Unit) })
                    }
                }
            ) { padding ->
                NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
                    composable("home") {
                        HomeScreen(actions, currentId, onOpenSearch = { nav.navigateTab("search") },
                            onOpenSettings = { nav.navigate("settings") },
                            onOpenSmart = { nav.navigate("smart/${it.name}") },
                            onOpenCar = { nav.navigate("car") },
                            onMood = vm::playMood,
                            onVoice = vm::playFromSearch,
                            onGlow = { glow = it },
                            toTop = homeToTop,
                            onMix = { vm.playMix(it.id, it.title) },
                            tools = HomeTools(
                                onLyricsSearch = vm::openLyricsSearch,
                                onDuration = vm::makeDurationPlaylist,
                                onMultiArtist = vm::multiArtistRadio,
                                loadArtists = vm::artistCandidates
                            ))
                    }
                    composable("search") {
                        SearchScreen(actions, currentId, onLink = vm::handleText, onOpenArtist = vm::openArtistUrl,
                            onOpenAlbum = { nav.navigate("album?url=${android.net.Uri.encode(it)}") },
                            requestedFilter = pendingFilter, onFilterConsumed = { vm.pendingSearchFilter.value = null })
                    }
                    composable("radio") { RadioScreen(currentId, onPlay = actions.play, onSleepSound = vm::playSleepSound) }
                    composable("library") {
                        LibraryScreen(actions, currentId, onOpenPlaylist = { nav.navigate("playlist/$it") },
                            onOpenStats = { nav.navigate("stats") },
                            onOpenSmart = { nav.navigate("smart/${it.name}") },
                            followed = followed, onOpenArtist = vm::openArtistUrl,
                            onOpenWords = { nav.navigate("words") })
                    }
                    composable("settings") {
                        SettingsScreen(
                            onBack = { nav.popBackStack() },
                            onOpenEqualizer = { nav.navigate("equalizer") },
                            onOpenStats = { nav.navigate("stats") },
                            onCheckUpdate = { vm.checkUpdate(manual = true) }
                        )
                    }
                    composable("car") { CarModeScreen(vm, onClose = { nav.popBackStack() }) }
                    composable("smart/{type}", arguments = listOf(navArgument("type") { type = NavType.StringType })) {
                        SmartScreen(actions, currentId, onBack = { nav.popBackStack() })
                    }
                    composable("equalizer") { EqualizerScreen(onBack = { nav.popBackStack() }) }
                    composable("stats") {
                        StatsScreen(actions, onBack = { nav.popBackStack() }, onOpenArtist = vm::openArtistUrl,
                            onOpenWrapped = { nav.navigate("wrapped") })
                    }
                    composable("words") { WordBookScreen(vm, onBack = { nav.popBackStack() }) }
                    composable("wrapped") { WrappedScreen(onClose = { nav.popBackStack() }) }
                    composable("album?url={url}", arguments = listOf(navArgument("url") { type = NavType.StringType })) {
                        AlbumScreen(actions, currentId, onBack = { nav.popBackStack() }, onMessage = vm::msg)
                    }
                    composable("artist?url={url}", arguments = listOf(navArgument("url") { type = NavType.StringType })) {
                        ArtistScreen(actions, currentId, onBack = { nav.popBackStack() },
                            followed = followed.map { it.url }.toSet(),
                            onToggleFollow = vm::toggleFollow,
                            onOpenAlbum = { nav.navigate("album?url=${android.net.Uri.encode(it)}") })
                    }
                    composable("playlist/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                        PlaylistScreen(actions, currentId, onBack = { nav.popBackStack() })
                    }
                }
            }

            AnimatedVisibility(
                visible = showPlayer && state.song != null,
                enter = slideInVertically { it },
                exit = slideOutVertically { it }
            ) {
                val liked by remember(currentId) { vm.isLiked(currentId.orEmpty()) }
                    .collectAsStateWithLifecycle(false)
                // Scaffold dışında: renk verilmezse yazı ve simgeler koyu temada siyah kalır
                CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                    FullPlayer(
                        state = state, vm = vm, accent = accent, isLiked = liked,
                        onClose = { showPlayer = false },
                        onOpenEqualizer = { showPlayer = false; nav.navigate("equalizer") }
                    )
                }
            }
            // Sesli komut dalgası: her ekranın, tam ekran oynatıcının da üstünde. Araç modunda düğmeleri örtmesin diye üstte
            val inCar = nav.currentBackStackEntryAsState().value?.destination?.route == "car" && !showPlayer
            com.novay.sound.voice.WakeLight(settings.on(com.novay.sound.data.settings.Toggle.WAKE_LIGHT),
                if (inCar) Modifier.align(androidx.compose.ui.Alignment.TopCenter).systemBarsPadding().padding(top = 12.dp)
                else Modifier.align(androidx.compose.ui.Alignment.BottomCenter).systemBarsPadding().padding(bottom = 160.dp))
        }
        }

        BackHandler(enabled = showPlayer) { showPlayer = false }

        val import by vm.import.collectAsStateWithLifecycle()
        import?.let { p ->
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Spotify'dan aktarılıyor") },
                text = {
                    Column {
                        Text(p.name, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(12.dp))
                        if (p.total > 0) {
                            LinearProgressIndicator(progress = { p.done / p.total.toFloat() }, modifier = Modifier.fillMaxWidth())
                            Text("${p.done} / ${p.total} şarkı YouTube'da aranıyor", style = MaterialTheme.typography.bodySmall)
                        } else LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {}
            )
        }

        val update by vm.update.collectAsStateWithLifecycle()
        UpdateDialog(update, onUpdate = vm::downloadUpdate, onInstall = vm::installUpdate, onDismiss = vm::dismissUpdate)

        val target by vm.playlistTarget.collectAsStateWithLifecycle()
        val playlists by vm.playlists.collectAsStateWithLifecycle()
        target?.let { song ->
            AddToPlaylistDialog(
                playlists = playlists,
                onDismiss = { vm.playlistTarget.value = null },
                onSelect = { vm.addToPlaylist(it, song) },
                onCreate = { vm.createPlaylistAndAdd(it, song) }
            )
        }
    }
}

@Composable
private fun BottomBar(nav: NavHostController, onHomeAgain: () -> Unit) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val scheme = MaterialTheme.colorScheme
    // Dört eşit sütun; seçili sekme dolu simge ve parlak yazı
    Row(
        Modifier.fillMaxWidth().background(scheme.surfaceContainer).navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 4.dp).selectableGroup()
    ) {
        TABS.forEach { tab ->
            // Açık sayfa hangi sekmeden açıldıysa o sekme seçili görünür
            val owner = remember(entry) {
                listOf("search", "radio", "library").firstOrNull { runCatching { nav.getBackStackEntry(it) }.isSuccess } ?: "home"
            }
            val selected = owner == tab.route
            val color = if (selected) scheme.onSurface else scheme.onSurfaceVariant
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .selectable(selected = selected, role = Role.Tab, onClick = {
                        if (tab.route == "home" && nav.currentDestination?.route == "home") onHomeAgain() else nav.navigateTab(tab.route)
                    })
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(if (selected) tab.selectedIcon else tab.icon, null, Modifier.size(26.dp), tint = color)
                Text(
                    tab.label, color = color, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

/** Ana sayfanın üstünde, durum çubuğunun arkasından başlayan yumuşak renk geçişi (marka moru + vurgu rengi). */
@Composable
private fun HomeGlow(accent: Color, strength: () -> Float) {
    val bg = MaterialTheme.colorScheme.background
    val dark = bg.luminance() < 0.5f
    val a = if (dark) 0.42f else 0.20f
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(380.dp).graphicsLayer { alpha = strength() }) {
        fun blob(c: Color, x: Float, y: Float, r: Float) = drawRect(
            androidx.compose.ui.graphics.Brush.radialGradient(
                listOf(c.copy(alpha = a), Color.Transparent), androidx.compose.ui.geometry.Offset(size.width * x, size.height * y), size.width * r
            )
        )
        blob(com.novay.sound.ui.theme.BrandViolet, 0.15f, 0f, 0.95f)
        blob(accent, 1f, 0.12f, 0.75f)
        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, bg), startY = size.height * 0.45f))
    }
}

private fun NavHostController.navigateTab(route: String) {
    // Zaten açık olan sekme yeniden yüklenmesin: ekran titriyordu
    if (currentDestination?.route == route) return
    // Sekmenin içinde bir sayfa açık (Kitaplık > liste, Ara > sanatçı, Ana sayfa > Ayarlar): sekmenin ilk sayfasına dön.
    // navigate + restoreState burada aynı iç sayfayı geri açardı.
    if (popBackStack(route, inclusive = false)) return
    if (route == "home") { navigate("home") { launchSingleTop = true }; return }
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun UpdateDialog(update: UpdateUi, onUpdate: () -> Unit, onInstall: () -> Unit, onDismiss: () -> Unit) {
    val info = when (update) {
        UpdateUi.None -> return
        is UpdateUi.Available -> update.info
        is UpdateUi.Downloading -> update.info
        is UpdateUi.Ready -> update.info
    }
    AlertDialog(
        onDismissRequest = { if (update !is UpdateUi.Downloading) onDismiss() },
        title = { Text("Yeni sürüm: v${info.version}") },
        text = {
            Column {
                if (info.notes.isNotBlank()) Text(info.notes.take(600), style = MaterialTheme.typography.bodyMedium)
                if (update is UpdateUi.Downloading) {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(progress = { update.progress }, modifier = Modifier.fillMaxWidth())
                    Text("%${(update.progress * 100).toInt()} indirildi", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            when (update) {
                is UpdateUi.Available -> TextButton(onClick = onUpdate) { Text("Güncelle") }
                is UpdateUi.Ready -> TextButton(onClick = onInstall) { Text("Kur") }
                else -> {}
            }
        },
        dismissButton = {
            if (update !is UpdateUi.Downloading) TextButton(onClick = onDismiss) { Text("Sonra") }
        }
    )
}

/** Android 13+: bildirim panelindeki oynatıcı kontrolleri için izin iste. */
@Composable
private fun NotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
