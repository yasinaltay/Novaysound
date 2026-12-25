package com.novay.sound.ui.components

import com.novay.sound.ui.theme.Ph
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.compositionLocalOf
import com.novay.sound.download.DlState
import com.novay.sound.download.DownloadItem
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
import androidx.compose.ui.draw.drawBehind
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
    // Yükseklikler yalnız çizimde okunur: her karede yerleşim hesaplanmaz
    val heights = if (animate) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "eq")
        listOf(0, 180, 360).map { delay ->
            t.animateFloat(
                initialValue = 0.25f, targetValue = 1f,
                animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                    androidx.compose.animation.core.tween(420, delayMillis = delay, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                    androidx.compose.animation.core.RepeatMode.Reverse
                ), label = "bar$delay"
            )
        }
    } else null
    Spacer(modifier.drawBehind {
        val w = 3.dp.toPx()
        val radius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
        repeat(3) { i ->
            val h = size.height * (heights?.get(i)?.value ?: 0.4f)
            drawRoundRect(color, androidx.compose.ui.geometry.Offset(i * 5.dp.toPx(), size.height - h), androidx.compose.ui.geometry.Size(w, h), radius)
        }
    })
}

/** İndirme durumları tüm ekranlara buradan dağıtılır. */
val LocalDownloads = compositionLocalOf<Map<String, DownloadItem>> { emptyMap() }

@Composable
fun Artwork(url: String?, modifier: Modifier = Modifier, corner: Dp = 8.dp, large: Boolean = false, px: Int = if (large) 1080 else 300) {
    // Kare, bantsız kapak; bulunamazsa sıradaki yedeğe geç (eski videolarda hq720 olmayabilir)
    val candidates = remember(url, large, px) {
        val first = com.novay.sound.util.ArtworkUrls.best(url, large, px)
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
            Artwork(song.thumbnailUrl, Modifier.size(56.dp), corner = 6.dp)
            if (isCurrent) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp))
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)))
                EqualizerBars(Modifier.size(18.dp), animate = LocalNowPlaying.current.playing)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                    listOf(song.artist, formatViews(song.views).ifEmpty { formatDuration(song.durationSec * 1000) }).filter { it.isNotBlank() }
                        .joinToString(" • "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Ph.MoreVert, "Seçenekler", tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
            item("Sıradaki olarak çal", Ph.SkipNext) { actions.playNext(song) }
            item("Sıraya ekle", Ph.QueueMusic) { actions.enqueue(song) }
            if (!song.isLocal) item("Benzerlerini çal", Ph.Radio) { actions.radio(song) }
            if (actions.removeLabel != "Favorilerden kaldır") item("Favorilere ekle / çıkar", Ph.Favorite) { actions.toggleLike(song) }
            item("Çalma listesine ekle", Ph.PlaylistAdd) { actions.addToPlaylist(song) }
            if (!song.isLocal) when (download) {
                null, DlState.FAILED -> item("İndir", Ph.Download) { actions.download(song) }
                else -> item("İndirmeyi sil", Ph.DeleteOutline) { actions.removeDownload(song.id) }
            }
            item("Sanatçıya git", Ph.Person) { actions.openArtist(song) }
            if (!song.isLocal) item("Paylaş", Ph.Share) { shareSong(context, song) }
            if (!song.isRadio) {
                item("Bu şarkıyı bir daha önerme", Ph.VisibilityOff) { actions.hideSong(song) }
                if (song.artist.isNotBlank()) item("Bu sanatçıyı bir daha önerme", Ph.PersonOff) { actions.hideArtist(song) }
            }
            // "İndirmeyi sil" zaten yukarıda varsa ikinci kez yazma
            actions.remove?.takeIf { actions.removeLabel != "İndirmeyi sil" || download == null }
                ?.let { remove -> item(actions.removeLabel, Ph.Delete) { remove(song) } }
        }
    }
}

/** Dörtlü sıralar halinde yana kayan şarkı listesi; sonraki sütunun ucu görünür. */
@Composable
fun SongPager(songs: List<Song>, currentId: String?, actions: SongActions) {
    val columns = remember(songs) { songs.chunked(4) }
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.foundation.lazy.LazyRow(
        state = state,
        flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(
            state, androidx.compose.foundation.gestures.snapping.SnapPosition.Start
        )
    ) {
        items(columns.size) { c ->
            Column(if (columns.size == 1) Modifier.fillParentMaxWidth() else Modifier.fillParentMaxWidth(0.92f)) {
                columns[c].forEachIndexed { i, song ->
                    SongRow(song, song.id == currentId, actions, onClick = { actions.play(songs, c * 4 + i) })
                }
            }
        }
    }
}

/** Bölüm başlığı, sağında "Tümünü çal". */
@Composable
fun SectionHeader(title: String, onPlayAll: (() -> Unit)? = null, extra: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        extra()
        if (onPlayAll != null) Text(
            "Tümünü çal", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
            modifier = Modifier.clip(androidx.compose.foundation.shape.CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, androidx.compose.foundation.shape.CircleShape)
                .clickable(onClick = onPlayAll).padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

/** Düz gri düğme (ruh hali, araçlar). */
@Composable
fun PlainChip(text: String, onClick: () -> Unit) = Text(
    text, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
        .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp)
)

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
        DlState.DONE -> Icon(Ph.DownloadDone, "İndirildi", Modifier.size(16.dp).padding(end = 4.dp),
            tint = MaterialTheme.colorScheme.primary)
        DlState.DOWNLOADING, DlState.QUEUED -> CircularProgressIndicator(
            progress = { item.percent / 100f }, modifier = Modifier.size(14.dp).padding(end = 4.dp), strokeWidth = 2.dp
        )
        DlState.FAILED -> Icon(Ph.ErrorOutline, "İndirilemedi", Modifier.size(16.dp).padding(end = 4.dp),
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

    Column(
        modifier = modifier.width(140.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box {
            Artwork(song.thumbnailUrl, Modifier.fillMaxWidth().aspectRatio(1f), corner = 14.dp, large = true, px = com.novay.sound.util.ArtworkUrls.CARD)
            Box(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(36.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                if (current) EqualizerBars(Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary, animate = now.playing)
                else Icon(Ph.PlayArrow, "Çal", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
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

/** 275_000_000 -> "275 Mn dinlenme", 5_200_000 -> "5,2 Mn dinlenme", 322_000 -> "322 B dinlenme". */
fun formatViews(n: Long): String {
    fun short(v: Double) = if (v < 10) String.format(java.util.Locale.forLanguageTag("tr"), "%.1f", v).removeSuffix(",0") else v.toLong().toString()
    return when {
        n < 1_000 -> ""
        n < 1_000_000 -> "${short(n / 1_000.0)} B dinlenme"
        n < 1_000_000_000 -> "${short(n / 1_000_000.0)} Mn dinlenme"
        else -> "${short(n / 1_000_000_000.0)} Mr dinlenme"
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
