package com.novay.sound.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novay.sound.data.model.Song
import com.novay.sound.data.smart.Mood
import com.novay.sound.ui.components.Artwork
import com.novay.sound.ui.theme.BrandBlue
import com.novay.sound.ui.theme.BrandSky
import com.novay.sound.ui.theme.BrandViolet
import kotlinx.coroutines.delay

/** Ana sayfanın üstündeki kayan büyük bant: öne çıkan şarkılar, "Şimdi Dinle" ve "Keşfet". */
@Composable
fun HeroBanner(songs: List<Song>, onPlay: (Int) -> Unit, onExplore: () -> Unit) {
    if (songs.isEmpty()) return
    val pager = rememberPagerState { songs.size }
    // 6 sn'de bir sonraki şarkıya kay
    LaunchedEffect(songs.size) {
        while (true) {
            delay(6_000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % songs.size)
        }
    }
    Column {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val s = songs[page]
            Box(
                Modifier.fillMaxWidth().aspectRatio(1.55f).clip(RoundedCornerShape(22.dp))
                    .border(1.dp, Brush.linearGradient(listOf(BrandSky.copy(alpha = 0.7f), BrandViolet.copy(alpha = 0.5f))), RoundedCornerShape(22.dp))
            ) {
                Artwork(s.thumbnailUrl, Modifier.fillMaxSize(), corner = 0.dp, large = true)
                // Mavi-mor parıltı + soldan koyu geçiş (yazı okunsun)
                Box(Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(0f to Color(0xF2050814), 0.55f to Color(0x99050814), 1f to Color(0x22050814))
                ))
                Box(Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(BrandBlue.copy(alpha = 0.30f), Color.Transparent, BrandViolet.copy(alpha = 0.35f)))
                ))
                Column(Modifier.align(Alignment.CenterStart).padding(20.dp).fillMaxWidth(0.72f)) {
                    Text("Senin için öne çıkan", color = BrandSky, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(s.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
                        lineHeight = 27.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(s.artist, color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HeroButton("Şimdi Dinle", Icons.Default.PlayArrow, filled = true) { onPlay(page) }
                        HeroButton("Keşfet", Icons.Default.Explore, filled = false, onClick = onExplore)
                    }
                }
            }
        }
        // Sayfa noktaları
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center) {
            repeat(songs.size) { i ->
                val on = i == pager.currentPage
                Box(Modifier.padding(horizontal = 3.dp).size(width = if (on) 18.dp else 7.dp, height = 7.dp)
                    .clip(CircleShape).background(if (on) BrandBlue else MaterialTheme.colorScheme.outline))
            }
        }
    }
}

@Composable
private fun HeroButton(label: String, icon: ImageVector, filled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .then(if (filled) Modifier.background(Brush.horizontalGradient(listOf(BrandSky, BrandBlue)))
                  else Modifier.background(Color.White.copy(alpha = 0.12f)).border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50)))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

/** "Ana Sayfa · Keşfet · Radyo" çipleri. */
@Composable
fun HomeTabs(onExplore: () -> Unit, onRadio: () -> Unit) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TabChip("Ana Sayfa", Icons.Default.Home, selected = true) {}
        TabChip("Keşfet", Icons.Default.Explore, selected = false, onClick = onExplore)
        TabChip("Radyo", Icons.Default.Radio, selected = false, onClick = onRadio)
    }
}

@Composable
private fun TabChip(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape)
            .then(if (selected) Modifier.background(Brush.horizontalGradient(listOf(BrandSky, BrandBlue)))
                  else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val c = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
        Icon(icon, null, tint = c, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = c, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}

/** Ruh hali listeleri: büyük renkli kartlar (görseldeki "Popüler Çalma Listeleri" gibi). */
@Composable
fun MoodCards(onMood: (Mood) -> Unit) {
    val palettes = listOf(
        listOf(Color(0xFF3FA9FF), Color(0xFF2F3BD6)),
        listOf(Color(0xFF7A3CF0), Color(0xFF2F6BFF)),
        listOf(Color(0xFFE0457B), Color(0xFF7A3CF0)),
        listOf(Color(0xFF1FB6C9), Color(0xFF2F6BFF)),
        listOf(Color(0xFFFF8A3D), Color(0xFFE0457B)),
        listOf(Color(0xFF2F6BFF), Color(0xFF0B1535))
    )
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(Mood.entries.toList()) { m ->
            val p = palettes[m.ordinal % palettes.size]
            Box(
                Modifier.size(width = 132.dp, height = 132.dp).clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(p))
                    .clickable { onMood(m) }
            ) {
                Text(m.emoji, fontSize = 54.sp, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0x99050814))))
                Text(m.label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    maxLines = 2, modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
            }
        }
    }
}
