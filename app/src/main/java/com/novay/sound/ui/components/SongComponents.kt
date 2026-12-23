package com.novay.sound.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.compositionLocalOf
import com.novay.sound.download.DlState
import com.novay.sound.download.DownloadItem
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.novay.sound.data.model.Song

/** Tüm ekranlarda ortak şarkı işlemleri (MainViewModel sağlar). */
@Immutable
data class SongActions(
    val play: (List<Song>, Int) -> Unit,
    val playNext: (Song) -> Unit,
    val enqueue: (Song) -> Unit,
    val radio: (Song) -> Unit,
    val toggleLike: (Song) -> Unit,
    val addToPlaylist: (Song) -> Unit,
    val download: (Song) -> Unit = {},
    val removeDownload: (String) -> Unit = {},
    val downloadAll: (List<Song>) -> Unit = {},
    val openArtist: (Song) -> Unit = {},
    val hideSong: (Song) -> Unit = {},
    val hideArtist: (Song) -> Unit = {},
    val remove: ((Song) -> Unit)? = null,
    val removeLabel: String = "Listeden kaldır"
)

/** Çalan şarkı (id + çalıyor mu): kart ve satırlarda ekolayzer animasyonu için. */
data class NowPlaying(val id: String? = null, val playing: Boolean = false)
val LocalNowPlaying = compositionLocalOf { NowPlaying() }

/** Çalan şarkının kapağı üstünde zıplayan 3 çubuk. */
@Composable
fun EqualizerBars(modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.White, animate: Boolean = true) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "eq")
    val heights = listOf(0, 180, 360).map { delay ->
        if (animate) t.animateFloat(
            initialValue = 0.25f, targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(420, delayMillis = delay, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                androidx.compose.animation.core.RepeatMode.Reverse
            ), label = "bar$delay"
        ).value else 0.4f
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        heights.forEach { h ->
            Box(
                Modifier.width(3.dp).fillMaxHeight(h)
                    .clip(RoundedCornerShape(2.dp)).background(color)
            )
        }
    }
}

/** İndirme durumları tüm ekranlara buradan dağıtılır. */
val LocalDownloads = compositionLocalOf<Map<String, DownloadItem>> { emptyMap() }

@Composable
fun Artwork(url: String?, modifier: Modifier = Modifier, corner: Dp = 8.dp, large: Boolean = false) {
    // Kare, bantsız kapak; bulunamazsa sıradaki yedeğe geç (eski videolarda hq720 olmayabilir)
    val candidates = remember(url, large) {
        val first = com.novay.sound.util.ArtworkUrls.best(url, large)
        (listOf(first) + com.novay.sound.util.ArtworkUrls.candidates(url)).filterNotNull().distinct()
    }
    var index by remember(candidates) { mutableStateOf(0) }
    AsyncImage(
        model = candidates.getOrNull(index),
        onError = { if (index < candidates.lastIndex) index++ },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song,
    isCurrent: Boolean,
    actions: SongActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { menu = true }, onLongClickLabel = "Seçenekler")
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            Artwork(song.thumbnailUrl, Modifier.size(56.dp), corner = 10.dp)
            if (isCurrent) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)))
                EqualizerBars(Modifier.size(18.dp), animate = LocalNowPlaying.current.playing)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadBadge(song.id)
                Text(
                    listOf(song.artist, formatDuration(song.durationSec * 1000)).filter { it.isNotBlank() }
                        .joinToString(" • "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, "Seçenekler", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SongMenu(song, actions, menu) { menu = false }
        }
    }
}

/** Alttan açılan şarkı menüsü: satırlar büyük, tek elle uzanılır. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SongMenu(song: Song, actions: SongActions, expanded: Boolean, onDismiss: () -> Unit) {
    if (!expanded) return
    val context = LocalContext.current
    val download = LocalDownloads.current[song.id]?.state
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(song.thumbnailUrl, Modifier.size(56.dp), corner = 10.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(top = 8.dp, bottom = 24.dp)) {
            @Composable
            fun item(text: String, icon: ImageVector, action: () -> Unit) = Row(
                Modifier.fillMaxWidth().clickable { onDismiss(); action() }.padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(20.dp))
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
            item("Sıradaki olarak çal", Icons.Default.SkipNext) { actions.playNext(song) }
            item("Sıraya ekle", Icons.AutoMirrored.Filled.QueueMusic) { actions.enqueue(song) }
            if (!song.isLocal) item("Benzerlerini çal", Icons.Default.Radio) { actions.radio(song) }
            if (actions.removeLabel != "Favorilerden kaldır") item("Favorilere ekle / çıkar", Icons.Default.Favorite) { actions.toggleLike(song) }
            item("Çalma listesine ekle", Icons.AutoMirrored.Filled.PlaylistAdd) { actions.addToPlaylist(song) }
            if (!song.isLocal) when (download) {
                null, DlState.FAILED -> item("İndir", Icons.Default.Download) { actions.download(song) }
                else -> item("İndirmeyi sil", Icons.Default.DeleteOutline) { actions.removeDownload(song.id) }
            }
            item("Sanatçıya git", Icons.Default.Person) { actions.openArtist(song) }
            if (!song.isLocal) item("Paylaş", Icons.Default.Share) { shareSong(context, song) }
            if (!song.isRadio) {
                item("Bu şarkıyı bir daha önerme", Icons.Default.VisibilityOff) { actions.hideSong(song) }
                if (song.artist.isNotBlank()) item("Bu sanatçıyı bir daha önerme", Icons.Default.PersonOff) { actions.hideArtist(song) }
            }
            // "İndirmeyi sil" zaten yukarıda varsa ikinci kez yazma
            actions.remove?.takeIf { actions.removeLabel != "İndirmeyi sil" || download == null }
                ?.let { remove -> item(actions.removeLabel, Icons.Default.Delete) { remove(song) } }
        }
    }
}

/** Ana ekrandaki tek dokunuşluk kutu: kapak ya da simge + başlık. */
@Composable
fun QuickTile(
    title: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    artwork: String? = null, icon: ImageVector? = null, current: Boolean = false
) {
    Row(
        modifier.height(58.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Box(Modifier.size(58.dp).background(com.novay.sound.ui.theme.BrandGradient), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = androidx.compose.ui.graphics.Color.White)
        } else Artwork(artwork, Modifier.size(58.dp), corner = 0.dp)
        Text(
            title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
        )
    }
}

fun shareSong(context: android.content.Context, song: Song) {
    val text = "${song.title} – ${song.artist}\n${song.shareUrl}"
    context.startActivity(
        android.content.Intent.createChooser(
            android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, text),
            "Şarkıyı paylaş"
        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
fun DownloadBadge(id: String) {
    val item = LocalDownloads.current[id] ?: return
    when (item.state) {
        DlState.DONE -> Icon(Icons.Default.DownloadDone, "İndirildi", Modifier.size(16.dp).padding(end = 4.dp),
            tint = MaterialTheme.colorScheme.primary)
        DlState.DOWNLOADING, DlState.QUEUED -> CircularProgressIndicator(
            progress = { item.percent / 100f }, modifier = Modifier.size(14.dp).padding(end = 4.dp), strokeWidth = 2.dp
        )
        DlState.FAILED -> Icon(Icons.Default.ErrorOutline, "İndirilemedi", Modifier.size(16.dp).padding(end = 4.dp),
            tint = MaterialTheme.colorScheme.error)
    }
}

/** Yatay listelerde kare kart. */
@Composable
fun SongCard(song: Song, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.94f else 1f, label = "press")
    val now = LocalNowPlaying.current
    val current = now.id == song.id
    // İlk görünüşte hafif belirme
    val appear = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, androidx.compose.animation.core.tween(350)) }

    Column(
        modifier = modifier.width(140.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = appear.value }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box {
            Artwork(song.thumbnailUrl, Modifier.fillMaxWidth().aspectRatio(1f), corner = 14.dp, large = true)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(36.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                if (current) EqualizerBars(Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary, animate = now.playing)
                else Icon(Icons.Default.PlayArrow, "Çal", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
            }
        }
        Text(song.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            song.artist, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp)
    )
}

@Composable
fun EmptyState(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return ""
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
