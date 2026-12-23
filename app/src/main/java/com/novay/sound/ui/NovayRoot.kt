package com.novay.sound.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.outlined.Radio
import com.novay.sound.ui.radio.RadioScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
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
    Tab("home", "Ana sayfa", Icons.Outlined.Home, Icons.Filled.Home),
    Tab("search", "Ara", Icons.Outlined.Search, Icons.Filled.Search),
    Tab("radio", "Radyo", Icons.Outlined.Radio, Icons.Filled.Radio),
    Tab("library", "Kitaplık", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic)
)

@Composable
fun NovayRoot(vm: MainViewModel, darkTheme: Boolean) {
    val state by vm.playerState.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val accent by rememberArtworkAccent(state.song?.thumbnailUrl, settings.artworkColors, darkTheme, settings.accentColor)

    NovayTheme(darkTheme = darkTheme, pureBlack = settings.pureBlack, accent = accent) {
        val nav = rememberNavController()
        val snackbar = remember { SnackbarHostState() }
        var showPlayer by rememberSaveable { mutableStateOf(false) }
        val actions = vm.actions
        val currentId = state.song?.id

        val downloads by vm.downloadItems.collectAsStateWithLifecycle()
        val followed by vm.followedArtists.collectAsStateWithLifecycle()
        val pendingFilter by vm.pendingSearchFilter.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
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
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    if (nav.currentBackStackEntryAsState().value?.destination?.route !in setOf("car", "wrapped")) Column {
                        MiniPlayer(state, onOpen = { showPlayer = true },
                            onToggle = vm.player::togglePlay, onNext = vm.player::next, onPrevious = vm.player::previous,
                            onClose = vm.player::close)
                        BottomBar(nav)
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
private fun BottomBar(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val scheme = MaterialTheme.colorScheme
    // Dört eşit sütun: simge ve yazı her telefonda ortalı, seçili sekme dolu simge + vurgu rengi
    Row(
        Modifier.fillMaxWidth().background(scheme.surfaceContainerLow).navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp).selectableGroup()
    ) {
        TABS.forEach { tab ->
            val owner = when {
                route == null -> "home"
                route == "search" -> "search"
                route == "radio" -> "radio"
                route == "library" || route.startsWith("playlist") -> "library"
                else -> "home" // ayarlar, istatistik, sanatçı, akıllı liste… ana sayfa sekmesine ait
            }
            val selected = owner == tab.route
            val color by animateColorAsState(if (selected) scheme.primary else scheme.onSurfaceVariant, label = "sekme")
            val pill by animateColorAsState(if (selected) scheme.primaryContainer else Color.Transparent, label = "zemin")
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .selectable(selected = selected, role = Role.Tab, onClick = { nav.navigateTab(tab.route) })
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.size(width = 56.dp, height = 30.dp).background(pill, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                    Icon(if (selected) tab.selectedIcon else tab.icon, null, Modifier.size(24.dp),
                        tint = if (selected) scheme.onPrimaryContainer else color)
                }
                Text(
                    tab.label, color = color, maxLines = 1, softWrap = false,
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}

private fun NavHostController.navigateTab(route: String) {
    // Ana sayfa: üstte ne açıksa (Ayarlar, İstatistik, Sanatçı…) kapat, ana sayfaya dön.
    // Ana sayfanın kayıtlı durumu geri yüklenmez; yoksa Ayarlar tekrar açılırdı.
    if (route == "home") {
        if (!popBackStack("home", inclusive = false)) navigate("home") { launchSingleTop = true }
        return
    }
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
