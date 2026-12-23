package com.example.flixora20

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
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import com.example.flixora20.data.FlixoraHomeSection
import com.example.flixora20.data.FlixoraMediaItem

private data class PlatformBrand(
    val name: String,
    val iconSlug: String,
    val tint: String,
    val colors: List<Color>,
    val categories: List<String>
)

private val platformBrands = listOf(
    PlatformBrand("Netflix", "netflix", "E50914", listOf(Color(0xFF280508), Color(0xFFE50914)),
        listOf("Top Movies", "New Movies", "Action", "Comedy", "Drama", "Sci-Fi", "Anime", "Popular Series")),
    PlatformBrand("Prime Video", "primevideo", "00A8E1", listOf(Color(0xFF061C35), Color(0xFF0878D1)),
        listOf("Top Movies", "New Movies", "Action & Adventure", "Thriller", "Drama", "Sci-Fi", "Comedy", "Popular Series")),
    PlatformBrand("Disney+", "disneyplus", "FFFFFF", listOf(Color(0xFF07112F), Color(0xFF244A9B)),
        listOf("Top Movies", "Family", "Animation", "Adventure", "Sci-Fi", "Fantasy", "Comedy", "Popular Series")),
    PlatformBrand("Apple TV+", "appletv", "FFFFFF", listOf(Color(0xFF17171B), Color(0xFF55555D)),
        listOf("Top Movies", "New Movies", "Drama", "Sci-Fi", "Thriller", "Comedy", "Documentary", "Popular Series")),
    PlatformBrand("Hulu", "hulu", "1CE783", listOf(Color(0xFF062619), Color(0xFF159B5B)),
        listOf("Top Movies", "New Movies", "Drama", "Comedy", "Crime", "Horror", "Sci-Fi", "Popular Series")),
    PlatformBrand("Max", "hbo", "FFFFFF", listOf(Color(0xFF17122D), Color(0xFF5540A0)),
        listOf("Top Movies", "New Movies", "Drama", "Crime", "Action", "Thriller", "Comedy", "Popular Series")),
    PlatformBrand("Paramount+", "paramountplus", "FFFFFF", listOf(Color(0xFF071A3A), Color(0xFF1269B0)),
        listOf("Top Movies", "Action", "Adventure", "Comedy", "Drama", "Family", "Sci-Fi", "Popular Series")),
    PlatformBrand("Peacock", "peacock", "F9C80E", listOf(Color(0xFF171717), Color(0xFF4A4A4A)),
        listOf("Top Movies", "New Movies", "Comedy", "Drama", "Crime", "Reality", "Thriller", "Popular Series")),
    PlatformBrand("Crunchyroll", "crunchyroll", "F47521", listOf(Color(0xFF351600), Color(0xFFF47521)),
        listOf("Anime", "Top Anime", "Action Anime", "Adventure Anime", "Fantasy Anime", "Romance Anime", "New Anime", "Anime Series")),
    PlatformBrand("ZEE5", "zee5", "8230C6", listOf(Color(0xFF26103D), Color(0xFF8230C6)),
        listOf("Top Movies", "New Movies", "Drama", "Comedy", "Action", "Thriller", "Romance", "Popular Series")),
    PlatformBrand("hoichoi", "hoichoi", "F4A900", listOf(Color(0xFF351F00), Color(0xFFB87500)),
        listOf("Top Movies", "New Movies", "Bengali Drama", "Thriller", "Crime", "Comedy", "Romance", "Popular Series")),
    PlatformBrand("Sony LIV", "sonyliv", "FFFFFF", listOf(Color(0xFF16102E), Color(0xFF6542B8)),
        listOf("Top Movies", "New Movies", "Action", "Drama", "Crime", "Thriller", "Comedy", "Popular Series")),
    PlatformBrand("JioHotstar", "hotstar", "1D9BF0", listOf(Color(0xFF071A36), Color(0xFF1465B8)),
        listOf("Top Movies", "New Movies", "Action", "Drama", "Comedy", "Family", "Animation", "Popular Series")),
    PlatformBrand("Pika Show", "pika", "D6AD45", listOf(Color(0xFF29231A), Color(0xFF9B772D)),
        listOf("Top Movies", "New Movies", "Action", "Comedy", "Drama", "Sci-Fi", "Anime", "Popular Series"))
)

@Composable
internal fun PlatformLogoStrip(onPlatformClick: (String) -> Unit) {
    val context = LocalContext.current
    val imageLoader = remember {
        ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build()
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(platformBrands, key = { it.name }) { brand ->
            Box(
                Modifier.size(width = 72.dp, height = 64.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.linearGradient(brand.colors))
                    .border(1.dp, Color.White.copy(alpha = 0.13f), RoundedCornerShape(13.dp))
                    .clickable { onPlatformClick(brand.name) },
                contentAlignment = Alignment.Center
            ) {
                if (brand.iconSlug == "pika") {
                    Text("PIKA", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                } else {
                    AsyncImage(
                        model = "https://cdn.simpleicons.org/${brand.iconSlug}/${brand.tint}",
                        contentDescription = "${brand.name} logo",
                        imageLoader = imageLoader,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth(.72f).height(34.dp)
                    )
                }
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
    val imageLoader = remember {
        ImageLoader.Builder(context).components { add(SvgDecoder.Factory()) }.build()
    }
    val brand = remember(platform) { platformBrands.firstOrNull { it.name == platform } ?: platformBrands.first() }
    val allItems = remember(sections) { sections.flatMap { it.items }.distinctBy { it.id } }
    val movies = remember(allItems) { allItems.filter { !it.isSeries } }
    val shows = remember(allItems) { allItems.filter { it.isSeries } }
    val hero = remember(allItems, brand) {
        val preferred = when {
            brand.name == "Crunchyroll" -> allItems.filter { it.genre.contains("anime", true) || it.sourceSection.contains("anime", true) }
            brand.name == "Disney+" -> allItems.filter { it.genre.contains("animation", true) || it.genre.contains("family", true) }
            brand.name == "hoichoi" -> allItems.filter { it.country.contains("India", true) || it.language.contains("Bengali", true) }
            else -> allItems
        }
        preferred.firstOrNull { it.backdrop.isNotBlank() } ?: preferred.firstOrNull()
            ?: allItems.firstOrNull { it.backdrop.isNotBlank() } ?: allItems.firstOrNull()
    }
    val topMovies = remember(movies) { movies.sortedByDescending { it.rating.toFloatOrNull() ?: 0f }.take(10) }
    val topShows = remember(shows) { shows.sortedByDescending { it.rating.toFloatOrNull() ?: 0f }.take(10) }
    val newMovies = remember(movies) {
        movies.sortedByDescending { it.releaseDate.ifBlank { it.year } }.take(14)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentPadding = PaddingValues(bottom = 30.dp)
    ) {
        item {
            Box(Modifier.fillMaxWidth().height(500.dp).background(Color(0xFF101010))) {
                hero?.let { item ->
                    AsyncImage(
                        model = item.backdrop.ifBlank { item.cover },
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Black.copy(.12f), Color.Black.copy(.28f), Color.Black.copy(.92f), Color.Black))
                ))
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("‹", color = Color.White, fontSize = 34.sp,
                        modifier = Modifier.clickable(onClick = onBack).padding(end = 16.dp))
                    if (brand.iconSlug != "pika") {
                        AsyncImage(
                            model = "https://cdn.simpleicons.org/${brand.iconSlug}/${brand.tint}",
                            contentDescription = "${brand.name} logo",
                            imageLoader = imageLoader,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.width(70.dp).height(30.dp)
                        )
                    } else {
                        Text("PIKA SHOW", color = Color(0xFFD6AD45), fontWeight = FontWeight.Black, fontSize = 16.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("⌕", color = Color.White, fontSize = 28.sp)
                }
                if (hero != null) {
                    Column(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 28.dp)
                    ) {
                        Text(hero.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black, maxLines = 2)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            listOf(if (hero.isSeries) "Series" else "Film", hero.year, hero.rating.takeIf { it.isNotBlank() }?.let { "★ $it" })
                                .filterNotNull().filter { it.isNotBlank() }.joinToString("  ·  "),
                            color = Color.White.copy(.9f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                        )
                        if (hero.description.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(hero.description, color = Color.White.copy(.86f), fontSize = 12.sp,
                                maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
                        }
                        Spacer(Modifier.height(14.dp))
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp)).background(brand.colors.last())
                                .clickable { onItemClick(hero) }.padding(horizontal = 28.dp, vertical = 12.dp)
                        ) { Text("▶   Play", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
        item { PlatformPosterRow("Top Movies", topMovies, onItemClick, ranked = true) }
        item { PlatformPosterRow("New Movies", newMovies, onItemClick) }
        item { PlatformPosterRow("Top Series & Shows", topShows, onItemClick, ranked = true) }

        items(brand.categories, key = { "${brand.name}:category:$it" }) { category ->
            val matching = remember(category, brand, allItems) {
                val key = category.lowercase()
                when (key) {
                    "top movies" -> movies.sortedByDescending { it.rating.toFloatOrNull() ?: 0f }.take(12)
                    "new movies" -> newMovies
                    "popular series" -> topShows
                    "anime", "top anime", "new anime" -> allItems.filter {
                        it.genre.contains("anime", true) || it.sourceSection.contains("anime", true)
                    }.let { if (key == "new anime") it.sortedByDescending { m -> m.releaseDate.ifBlank { m.year } } else it }
                    "anime series" -> shows.filter { it.genre.contains("anime", true) || it.sourceSection.contains("anime", true) }
                    "action anime" -> allItems.filter { it.isSeries && it.genre.contains("action", true) && (it.genre.contains("anime", true) || it.sourceSection.contains("anime", true)) }
                    "adventure anime" -> allItems.filter { it.isSeries && it.genre.contains("adventure", true) && (it.genre.contains("anime", true) || it.sourceSection.contains("anime", true)) }
                    "fantasy anime" -> allItems.filter { it.genre.contains("fantasy", true) && (it.genre.contains("anime", true) || it.sourceSection.contains("anime", true)) }
                    "romance anime" -> allItems.filter { it.genre.contains("romance", true) && (it.genre.contains("anime", true) || it.sourceSection.contains("anime", true)) }
                    else -> {
                        val tokens = key.split(" ", "&", "/", "-").filter { it.length > 2 && it !in setOf("and", "new", "top", "popular") }
                        allItems.filter { item ->
                            val metadata = "${item.genre} ${item.sourceSection} ${item.title}".lowercase()
                            tokens.any { metadata.contains(it) }
                        }
                    }
                }.distinctBy { it.id }.take(14)
            }
            if (matching.isNotEmpty()) PlatformPosterRow(category, matching, onItemClick)
        }
        items(sections.filter { it.items.isNotEmpty() && !it.ranked }, key = { "${brand.name}:source:${it.title}" }) { section ->
            val categoryItems = section.items.distinctBy { it.id }
            if (categoryItems.isNotEmpty()) PlatformPosterRow(section.title, categoryItems, onItemClick)
        }
    }
}

@Composable
private fun PlatformPosterRow(
    title: String,
    items: List<FlixoraMediaItem>,
    onItemClick: (FlixoraMediaItem) -> Unit,
    ranked: Boolean = false
) {
    if (items.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(items, key = { _, item -> "${title}:${item.id}" }) { index, item ->
                Column(Modifier.width(if (ranked) 128.dp else 116.dp).clickable { onItemClick(item) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(11.dp)).background(Color(0xFF171717))) {
                        AsyncImage(item.cover.ifBlank { item.backdrop }, item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        if (ranked) {
                            Text((index + 1).toString(), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Black,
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
