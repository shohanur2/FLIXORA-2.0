package com.example.flixora20

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.flixora20.data.FlixoraHomeSection
import com.example.flixora20.data.FlixoraMediaItem

private data class PlatformBrand(val name: String, val mark: String, val colors: List<Color>)

private val platformBrands = listOf(
    PlatformBrand("Netflix", "N", listOf(Color(0xFFB1060E), Color(0xFFE50914))),
    PlatformBrand("Prime Video", "prime", listOf(Color(0xFF0878D1), Color(0xFF153D8A))),
    PlatformBrand("Disney+", "✦", listOf(Color(0xFF101A55), Color(0xFF4267D5))),
    PlatformBrand("Pika Show", "PIKA", listOf(Color(0xFF29231A), Color(0xFF9B772D))),
    PlatformBrand("Play", "▶", listOf(Color(0xFF00A7D8), Color(0xFF0878D1))),
    PlatformBrand("Apple TV", "tv", listOf(Color(0xFF25252B), Color(0xFF55555D)))
)

@Composable
internal fun PlatformLogoStrip(onPlatformClick: (String) -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(platformBrands, key = { it.name }) { brand ->
            Box(
                Modifier.size(width = 66.dp, height = 66.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Brush.linearGradient(brand.colors))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(15.dp))
                    .clickable { onPlatformClick(brand.name) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    brand.mark,
                    color = Color.White,
                    fontSize = when (brand.name) {
                        "Prime Video" -> 14.sp
                        "Pika Show" -> 11.sp
                        "Apple TV" -> 19.sp
                        else -> 31.sp
                    },
                    fontWeight = FontWeight.Black,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun PlatformHubScreen(
    platform: String,
    sections: List<FlixoraHomeSection>,
    onBack: () -> Unit,
    onItemClick: (FlixoraMediaItem) -> Unit
) {
    val context = LocalContext.current
    val brand = remember(platform) { platformBrands.firstOrNull { it.name == platform } ?: platformBrands.first() }
    val allItems = remember(sections) { sections.flatMap { it.items }.distinctBy { it.id } }
    val movies = remember(allItems) { allItems.filter { !it.isSeries } }
    val shows = remember(allItems) { allItems.filter { it.isSeries } }
    val rankedMovies = remember(sections, movies) {
        sections.filter { it.ranked }.flatMap { it.items }.filter { !it.isSeries }
            .distinctBy { it.id }.take(10).ifEmpty { movies.take(10) }
    }
    val rankedShows = remember(sections, shows) {
        sections.filter { it.ranked }.flatMap { it.items }.filter { it.isSeries }
            .distinctBy { it.id }.take(10).ifEmpty { shows.take(10) }
    }
    val recentMovies = remember(movies) {
        movies.sortedWith(compareByDescending<FlixoraMediaItem> { it.releaseDate.ifBlank { it.year } }
            .thenByDescending { it.rating }).take(12)
    }
    val popularShows = remember(shows) { shows.take(12) }
    val hero = remember(allItems) { allItems.firstOrNull { it.backdrop.isNotBlank() } ?: allItems.firstOrNull() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            Box(Modifier.fillMaxWidth().height(490.dp).background(Color(0xFF101010))) {
                hero?.let { item ->
                    AsyncImage(
                        model = item.backdrop.ifBlank { item.cover },
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Black.copy(.10f), Color.Black.copy(.35f), Color.Black, Color.Black))
                ))
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("‹", color = Color.White, fontSize = 34.sp,
                        modifier = Modifier.clickable(onClick = onBack).padding(end = 18.dp))
                    Box(
                        Modifier.size(42.dp).clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(brand.colors)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(brand.mark, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("⌕", color = Color.White, fontSize = 28.sp)
                }
                if (hero != null) {
                    Column(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 28.dp)
                    ) {
                        Text(hero.title, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black, maxLines = 2)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            listOf(if (hero.isSeries) "Series" else "Film", hero.year, hero.rating.takeIf { it.isNotBlank() }?.let { "★ $it" })
                                .filterNotNull().filter { it.isNotBlank() }.joinToString("  ·  "),
                            color = Color.White.copy(.88f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                        )
                        if (hero.description.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(hero.description, color = Color.White.copy(.86f), fontSize = 12.sp,
                                maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
                        }
                        Spacer(Modifier.height(9.dp))
                        Text("FLIXORA COLLECTION", color = brand.colors.last(), fontSize = 9.sp,
                            fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)
                        Spacer(Modifier.height(15.dp))
                        Box(
                            Modifier.clip(RoundedCornerShape(28.dp)).background(brand.colors.last())
                                .clickable { onItemClick(hero) }.padding(horizontal = 24.dp, vertical = 12.dp)
                        ) { Text("▶   Play", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
        item { PlatformRankedRow("Top 10 Movies", rankedMovies, onItemClick) }
        item { PlatformRankedRow("Top 10 Shows", rankedShows, onItemClick) }
        item { PlatformPosterRow("Recently Added Movies", recentMovies, onItemClick) }
        item { PlatformPosterRow("Popular Series & Shows", popularShows, onItemClick) }
        items(sections.filter { it.items.isNotEmpty() && !it.ranked }, key = { "platform:${it.title}" }) { section ->
            PlatformPosterRow(section.title, section.items, onItemClick)
        }
    }
}

@Composable
private fun PlatformRankedRow(title: String, items: List<FlixoraMediaItem>, onItemClick: (FlixoraMediaItem) -> Unit) {
    PlatformPosterRow(title, items, onItemClick, ranked = true)
}

@Composable
private fun PlatformPosterRow(
    title: String,
    items: List<FlixoraMediaItem>,
    onItemClick: (FlixoraMediaItem) -> Unit,
    ranked: Boolean = false
) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(items, key = { _, item -> "${title}:${item.id}" }) { index, item ->
                Column(Modifier.width(if (ranked) 128.dp else 116.dp).clickable { onItemClick(item) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(11.dp)).background(Color(0xFF171717))) {
                        AsyncImage(item.cover.ifBlank { item.backdrop }, item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        if (ranked) {
                            Text((index + 1).toString(), color = Color.White,
                                fontSize = 40.sp, fontWeight = FontWeight.Black,
                                modifier = Modifier.align(Alignment.BottomStart).padding(start = 4.dp, bottom = 1.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(item.title, color = Color.White, fontSize = 11.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    if (item.year.isNotBlank()) Text(item.year, color = Color(0xFF9A9A9A), fontSize = 10.sp)
                }
            }
        }
    }
}
