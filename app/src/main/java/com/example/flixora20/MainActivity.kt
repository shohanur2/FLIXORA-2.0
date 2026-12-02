package com.example.flixora20

import com.example.flixora20.data.FlixoraHomeSection
import com.example.flixora20.data.FlixoraMediaItem
import com.example.flixora20.data.SparkBoxCoreRepository
import com.example.flixora20.data.ComingSoonRequestRepository
import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import java.util.Calendar
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

private val RobotoFont = FontFamily.SansSerif
private val OpenSansFont = FontFamily(
    Font(R.font.open_sans_variable, FontWeight.W300),
    Font(R.font.open_sans_variable, FontWeight.W400),
    Font(R.font.open_sans_variable, FontWeight.W500),
    Font(R.font.open_sans_variable, FontWeight.W600),
    Font(R.font.open_sans_variable, FontWeight.W700),
    Font(R.font.open_sans_variable, FontWeight.W800)
)

private val Background = Color(0xFF080808)
private val Panel = Color(0xFF191919)
private val Accent = Color(0xFFFFFFFF)
private val MainText = Color(0xFFFFFFFF)
private val MutedText = Color(0xFF9A9A9A)
private val NavigationPanel = Color(0xFF181818)
private val NavigationGold = Color(0xFFD6AD45)
private val NavigationGoldLight = Color(0xFFF2CF75)
private val NavigationInactive = Color(0x99FFFFFF)
private val NavigationDivider = Color(0x1AFFFFFF)

private suspend fun preloadHomeArtwork(context: Context, sections: List<FlixoraHomeSection>) {
    val contentSections = sections.filter { !it.isBanner && it.items.isNotEmpty() }
    val featuredSections = contentSections.filter { section ->
        section.ranked || listOf("trending", "popular", "featured", "hot", "top")
            .any { section.title.contains(it, ignoreCase = true) }
    }
    val heroItems = buildList {
        sections.filter { it.isBanner }.forEach { addAll(it.items) }
        featuredSections.forEach { addAll(it.items) }
        contentSections.forEach { addAll(it.items) }
    }.distinctBy { it.id }.filter { it.backdrop.isNotBlank() }

    // Hero carousel uses landscape backdrops only; portrait covers stay in poster rows.
    val heroRequests = heroItems.take(3).map { item ->
        item.backdrop to (960 to 540)
    }
    val posterRequests = contentSections.asSequence()
        .flatMap { it.items.asSequence() }
        .filter { it.cover.isNotBlank() }
        .map { it.cover to (360 to 540) }
        .distinctBy { it.first }
        .take(24)
        .toList()
    val requests = (heroRequests + posterRequests).distinctBy { it.first }.take(27)
    if (requests.isEmpty()) return

    val imageLoader = context.imageLoader
    val permits = Semaphore(6)
    coroutineScope {
        requests.map { (url, dimensions) ->
            async(Dispatchers.IO) {
                permits.withPermit {
                    val request = ImageRequest.Builder(context)
                        .data(url)
                        .size(dimensions.first, dimensions.second)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .build()
                    runCatching { imageLoader.execute(request) }
                }
            }
        }.awaitAll()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                    CompositionLocalProvider(
                        androidx.compose.material3.LocalTextStyle provides
                            androidx.compose.material3.LocalTextStyle.current.copy(fontFamily = RobotoFont)
                    ) {
                        HomeScreen()
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen() {
    val categories = listOf("Movies", "Anime", "Web Series", "Drama", "TV Shows")
    var selectedCategory by remember { mutableIntStateOf(-1) }
    var selectedBrowseCategory by remember { mutableStateOf<String?>(null) }
    var selectedNavigation by remember { mutableIntStateOf(0) }
    var searchText by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var homeSections by remember { mutableStateOf<List<FlixoraHomeSection>>(emptyList()) }
    var feedError by remember { mutableStateOf<String?>(null) }
    var selectedItem by remember { mutableStateOf<FlixoraMediaItem?>(null) }
    var selectedComingSoon by remember { mutableStateOf(false) }
    var showPlayer by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<FlixoraMediaItem>?>(null) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val appContext = LocalContext.current.applicationContext
    val navPulseTransition = rememberInfiniteTransition(label = "flixoraLogoPulse")
    val navPulse by navPulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "flixoraLogoPulseValue"
    )
    val navigateToSector: (Int) -> Unit = { index ->
        selectedNavigation = index.coerceIn(0, 3)
        selectedBrowseCategory = if (selectedNavigation == 1) "All" else null
        selectedCategory = -1
        showSearch = false
        searchText = ""
        searchResults = null
        searchLoading = false
        searchError = null
        keyboard?.hide()
    }

    BackHandler(
        enabled = showPlayer || selectedItem != null || showSearch || searchText.isNotBlank() ||
            selectedCategory >= 0 || selectedBrowseCategory != null || selectedNavigation != 0
    ) {
        when {
            showPlayer -> showPlayer = false
            selectedItem != null -> { selectedItem = null; selectedComingSoon = false }
            showSearch -> { showSearch = false; keyboard?.hide() }
            searchText.isNotBlank() -> {
                searchText = ""
                searchResults = null
                searchError = null
                searchLoading = false
                keyboard?.hide()
            }
            selectedBrowseCategory != null -> { selectedBrowseCategory = null; selectedNavigation = 0 }
            selectedCategory >= 0 -> selectedCategory = -1
            selectedNavigation != 0 -> {
                selectedNavigation = 0
                selectedBrowseCategory = null
            }
        }
    }


    LaunchedEffect(Unit) {
        val cached = SparkBoxCoreRepository.loadCachedHome(appContext)
        if (cached.isNotEmpty()) {
            homeSections = cached
            feedError = null
            launch { preloadHomeArtwork(appContext, cached) }
        }
        runCatching {
            SparkBoxCoreRepository.setSafeContentFilter()
            SparkBoxCoreRepository.refreshHome(appContext)
        }
            .onSuccess {
                homeSections = it
                feedError = null
                launch { preloadHomeArtwork(appContext, it) }
            }
            .onFailure {
                if (homeSections.isEmpty()) {
                    feedError = it.message ?: "Unable to load content"
                }
            }
    }

    if (selectedItem != null) {
        val currentItem = selectedItem!!
        if (selectedComingSoon) {
            val recommendations = remember(homeSections, currentItem.id) {
                homeSections.filter { !it.isBanner }.flatMap { section ->
                    section.items.map { if (it.sourceSection.isBlank()) it.copy(sourceSection = section.title) else it }
                }.distinctBy { it.id }
                    .filter { it.id != currentItem.id && !isComingSoonItem(it) }
            }
            ComingSoonScreen(
                item = currentItem,
                recommendations = recommendations,
                onBack = { selectedItem = null; selectedComingSoon = false },
                onItemClick = { next ->
                    selectedItem = next
                    selectedComingSoon = isComingSoonItem(next)
                    showPlayer = false
                }
            )
        } else if (showPlayer) {
            MovieBoxPlayerScreen(item = currentItem, onBack = { showPlayer = false })
        } else {
            MovieBoxDetailsScreen(
                item = currentItem,
                onBack = { selectedItem = null; selectedComingSoon = false },
                onPlay = { showPlayer = true }
            )
        }
        return
    }

    if (selectedBrowseCategory != null) {
        BrowseSectorScreen(
            sections = homeSections,
            initialCategory = selectedBrowseCategory!!,
            onBack = { selectedBrowseCategory = null; selectedNavigation = 0 },
            onItemClick = { selectedBrowseCategory = null; selectedItem = it; selectedComingSoon = isComingSoonItem(it); showPlayer = false },
            navigationBar = {
                BottomNavigationBar(selectedNavigation = selectedNavigation, pulse = navPulse, onNavigate = navigateToSector)
            }
        )
        return
    }

    if (showSearch) {
        SearchScreen(
            sections = homeSections,
            searchText = searchText,
            onSearchTextChange = { value ->
                searchText = value
                searchResults = null
                searchError = null
            },
            searchResults = searchResults,
            searchLoading = searchLoading,
            searchError = searchError,
            onSearch = { query ->
                if (query.isNotBlank()) scope.launch {
                    searchLoading = true
                    searchError = null
                    runCatching { SparkBoxCoreRepository.searchItems(query) }
                        .onSuccess { searchResults = it }
                        .onFailure { searchError = it.message ?: "Search failed" }
                    searchLoading = false
                }
            },
            onItemClick = { selectedItem = it; selectedComingSoon = isComingSoonItem(it); showPlayer = false; showSearch = false },
            onBack = { showSearch = false; keyboard?.hide() },
            navigationBar = {
                BottomNavigationBar(selectedNavigation = selectedNavigation, pulse = navPulse, onNavigate = navigateToSector)
            }
        )
        return
    }

    if (selectedNavigation == 2 || selectedNavigation == 3) {
        NavigationSectorScreen(
            title = if (selectedNavigation == 2) "Saved" else "Me",
            selectedNavigation = selectedNavigation,
            pulse = navPulse,
            onNavigate = navigateToSector
        )
        return
    }

    if (selectedCategory >= 0) {
        CategoryScreen(
            category = categories[selectedCategory],
            sections = homeSections,
            onBack = { selectedCategory = -1 },
            onItemClick = { selectedItem = it; selectedComingSoon = isComingSoonItem(it); showPlayer = false }
        )
        return
    }

    val contentSections = remember(homeSections) { buildHomeDisplaySections(homeSections) }
    val heroItems = remember(homeSections) {
        val featuredSections = contentSections.filter { section ->
            section.ranked || listOf("trending", "popular", "featured", "hot", "top")
                .any { section.title.contains(it, ignoreCase = true) }
        }
        buildList {
            homeSections.filter { it.isBanner }.forEach { addAll(it.items) }
            featuredSections.forEach { addAll(it.items) }
            contentSections.forEach { addAll(it.items) }
        }.distinctBy { it.id }.filter { it.backdrop.isNotBlank() }
    }
    var heroIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(heroItems.size) {
        heroIndex = 0
        if (heroItems.size > 1) {
            while (true) {
                delay(5_000)
                heroIndex = (heroIndex + 1) % heroItems.size
            }
        }
    }
    val heroItem = heroItems.getOrNull(heroIndex)
    val visibleSections = contentSections.filter { section ->
        val title = section.title.lowercase()
        if (selectedCategory < 0) true else when (selectedCategory) {
            0 -> title.contains("movie") || section.items.any { !it.isSeries }
            1 -> title.contains("anime") || section.items.any { it.genre.contains("anime", ignoreCase = true) }
            2 -> title.contains("series") && !title.contains("anime") && !title.contains("drama")
            3 -> title.contains("drama") || section.items.any { it.genre.contains("drama", ignoreCase = true) }
            else -> title.contains("tv") || title.contains("show")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "FLIXORA",
                    color = Accent,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = OpenSansFont
                )
                Spacer(Modifier.width(12.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Panel)
                        .clickable { showSearch = true }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("⌕", color = MutedText, fontSize = 20.sp)
                    Spacer(Modifier.width(8.dp))
                    Text("Search movies, series, anime...", color = MutedText, fontSize = 13.sp)
                }
            }

            Spacer(Modifier.height(16.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Panel)
                    .padding(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Background)
                        .border(
                            BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
                            RoundedCornerShape(12.dp)
                        )
                        .pointerInput(heroItems.size) {
                            var dragDistance = 0f
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (kotlin.math.abs(dragDistance) > 48f && heroItems.size > 1) {
                                        heroIndex = if (dragDistance < 0f) {
                                            (heroIndex + 1) % heroItems.size
                                        } else {
                                            (heroIndex - 1 + heroItems.size) % heroItems.size
                                        }
                                    }
                                    dragDistance = 0f
                                },
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    dragDistance += amount
                                }
                            )
                        }
                        .clickable(enabled = heroItem != null) {
                            heroItem?.let { selectedItem = it; selectedComingSoon = isComingSoonItem(it); showPlayer = false }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (heroItem != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(appContext)
                                .data(heroItem.backdrop)
                                .size(960, 540)
                                .crossfade(false)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .build(),
                            contentDescription = heroItem.title,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        )

                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("▧", color = Color(0xFF555555), fontSize = 34.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (feedError == null) "Discover something to watch" else "Featured content unavailable",
                                color = MutedText,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                if (heroItems.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        heroItems.forEachIndexed { index, _ ->
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (index == heroIndex) Accent else Color(0xFF666666))
                                    .width(if (index == heroIndex) 18.dp else 6.dp)
                                    .height(6.dp)
                                    .clickable { heroIndex = index }
                            )
                        }
                    }
                }
                if (heroItem != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        heroItem.title,
                        color = MainText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = OpenSansFont
                    )
                    if (heroItem.description.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            heroItem.description,
                            color = MutedText,
                            fontSize = 12.sp,
                            maxLines = 2
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HeroAction("▶  Watch", enabled = heroItem != null) { heroItem?.let { selectedItem = it; selectedComingSoon = isComingSoonItem(it); showPlayer = !selectedComingSoon } }
                    HeroAction("＋  Save", enabled = false)
                    HeroAction("ⓘ  Info", enabled = heroItem != null) { heroItem?.let { selectedItem = it; selectedComingSoon = isComingSoonItem(it); showPlayer = false } }
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionHeading("Live Sports")
            EmptyContentRow()

            if (visibleSections.isEmpty()) {
                if (feedError != null) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "Content could not be loaded. Diagnostic details:",
                            color = MutedText,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            feedError.orEmpty(),
                            color = Color(0xFFFFC857),
                            fontSize = 11.sp
                        )
                    }
                }
                if (feedError == null && homeSections.isNotEmpty()) {
                    Text("No ${(categories.getOrNull(selectedCategory) ?: "Home")} content found in the current MovieBox feed.", color = MutedText, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                Spacer(Modifier.height(18.dp))
                SectionHeading(categories.getOrNull(selectedCategory) ?: "Content")
                EmptyContentRow()
            } else {
                visibleSections.forEach { section ->
                    Spacer(Modifier.height(18.dp))
                    SectionHeading(section.title)
                    ContentRow(section.items, onComingSoonBell = { item ->
                        scope.launch {
                            runCatching { ComingSoonRequestRepository.submit(appContext, item.id) }
                            selectedItem = item
                            selectedComingSoon = true
                            showPlayer = false
                        }
                    }) { selectedItem = it; selectedComingSoon = isComingSoonItem(it); showPlayer = false }
                    if (section.title.equals("Trending Now", ignoreCase = true)) {
                        BrowseCategoryStrip(sections = homeSections) {
                            selectedNavigation = 1
                            selectedBrowseCategory = it
                        }
                    }
                }
            }
        }

        BottomNavigationBar(selectedNavigation = selectedNavigation, pulse = navPulse, onNavigate = navigateToSector)

    }
}

@Composable
private fun CategoryScreen(
    category: String,
    sections: List<FlixoraHomeSection>,
    onBack: () -> Unit,
    onItemClick: (FlixoraMediaItem) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val gridState = rememberLazyGridState()
    val categoryItems = remember(category, sections) {
        sections.asSequence()
            .filter { !it.isBanner && it.items.isNotEmpty() }
            .flatMap { section ->
                val sectionTitle = section.title.lowercase()
                val sectionIsAnime = sectionTitle.contains("anime")
                val sectionIsDrama = sectionTitle.contains("drama")
                section.items.asSequence().filter { item ->
                    val genre = item.genre.lowercase()
                    val isAnime = sectionIsAnime ||
                        genre.contains("anime") || genre.contains("animation")
                    val isDrama = sectionIsDrama || genre.contains("drama")
                    val isMovie = item.subjectType == 1 ||
                        (item.subjectType == 0 && !item.isSeries)
                    val isWebSeries = item.subjectType == 2 ||
                        (item.subjectType == 0 && item.isSeries)
                    when (category) {
                        "Movies" -> isMovie
                        "Anime" -> isAnime
                        "Web Series" -> isWebSeries && !isAnime && !isDrama
                        "Drama" -> isDrama
                        "TV Shows" -> item.subjectType == 6
                        else -> false
                    }
                }
            }
            .distinctBy { it.id }
            .toList()
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Background).statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(Panel)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Text("‹", color = MainText, fontSize = 30.sp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(category, color = MainText, fontSize = 21.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
                Text("Browse all $category", color = MutedText, fontSize = 12.sp)
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 14.dp, end = 14.dp, top = 8.dp, bottom = 24.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            gridItems(categoryItems, key = { it.id }) { item ->
                Column(Modifier.fillMaxWidth().clickable { onItemClick(item) }) {
                    Box(
                        modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(12.dp)).background(Panel),
                        contentAlignment = Alignment.Center
                    ) {
                        if (item.cover.isNotBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(item.cover)
                                    .size(360, 540).crossfade(false)
                                    .diskCachePolicy(CachePolicy.ENABLED)
                                    .memoryCachePolicy(CachePolicy.ENABLED).build(),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else Text("▧", color = MutedText, fontSize = 24.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(item.title, color = MainText, fontSize = 11.sp, maxLines = 2,
                        fontWeight = FontWeight.Medium, fontFamily = OpenSansFont)
                }
            }
            if (categoryItems.isEmpty()) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text("No $category content found in the current MovieBox home feed",
                        color = MutedText, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}


private fun browseKind(item: FlixoraMediaItem): String {
    val section = item.sourceSection.lowercase()
    val genre = item.genre.lowercase()
    val anime = section.contains("anime") || genre.contains("anime") || genre.contains("animation")
    val drama = section.contains("drama") || genre.contains("drama")
    return when {
        anime -> "Anime"
        drama -> "Drama"
        item.subjectType == 1 || (item.subjectType == 0 && !item.isSeries) -> "Movies"
        item.subjectType == 2 || (item.subjectType == 0 && item.isSeries) -> "Web Series"
        item.subjectType == 6 -> "TV Shows"
        else -> "Other"
    }
}

private fun buildHomeDisplaySections(source: List<FlixoraHomeSection>): List<FlixoraHomeSection> {
    val merged = linkedMapOf<String, FlixoraHomeSection>()
    source.filter { !it.isBanner && it.items.isNotEmpty() }.forEach { section ->
        val normalized = section.title.trim().replace(Regex("\\s+"), " ").lowercase()
        val key = section.isBanner.toString() + ":" + normalized
        val previous = merged[key]
        merged[key] = if (previous == null) section.copy(title = section.title.trim(),
            items = section.items.distinctBy { it.id })
        else previous.copy(items = (previous.items + section.items).distinctBy { it.id },
            ranked = previous.ranked || section.ranked)
    }
    val originalSections = merged.values.toList()
    val result = originalSections.toMutableList()
    val allItems = originalSections.flatMap { it.items }.distinctBy { it.id }
    val animeItems = allItems.filter { browseKind(it) == "Anime" }
    fun addIfMissing(title: String, items: List<FlixoraMediaItem>, ranked: Boolean = false) {
        if (items.isEmpty() || result.any { it.title.equals(title, ignoreCase = true) }) return
        result.add(FlixoraHomeSection(title, items.distinctBy { it.id }, ranked, false))
    }
    addIfMissing("New Anime Releases", animeItems.sortedByDescending { it.year.toIntOrNull() ?: 0 })
    val ratedAnime = animeItems.mapNotNull { item -> item.rating.toDoubleOrNull()?.let { item to it } }
        .sortedByDescending { it.second }.map { it.first }
    addIfMissing("Top Rated Anime", ratedAnime, ranked = true)
    val theaters = originalSections.filter { it.title.contains("theater", true) ||
        it.title.contains("theatre", true) || it.title.contains("cinema", true) }
        .flatMap { it.items }.distinctBy { it.id }
    addIfMissing("Now In Theaters", theaters)
    val latest = originalSections.filter { it.title.contains("latest", true) ||
        it.title.contains("release", true) || it.title.contains("new", true) }
        .flatMap { it.items }.distinctBy { it.id }
    addIfMissing("Latest Releases", latest)
    return result
}

@Composable
private fun BrowseCategoryStrip(
    sections: List<FlixoraHomeSection>,
    onSelect: (String) -> Unit
) {
    val items = remember(sections) {
        sections.filter { !it.isBanner }.flatMap { section ->
            section.items.map { if (it.sourceSection.isBlank()) it.copy(sourceSection = section.title) else it }
        }.distinctBy { it.id }
    }
    val choices = listOf(
        "All" to "All",
        "All Movies" to "Movies",
        "All Drama" to "Drama",
        "All Anime" to "Anime",
        "All Web Series" to "Web Series"
    )
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        choices.forEach { (label, type) ->
            val poster = when (type) {
                "All" -> items.firstOrNull()
                else -> items.firstOrNull { browseKind(it) == type }
            } ?: items.firstOrNull()
            Box(
                modifier = Modifier.width(112.dp).height(58.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Panel)
                    .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)), RoundedCornerShape(13.dp))
                    .clickable { onSelect(type) },
                contentAlignment = Alignment.Center
            ) {
                if (poster != null && poster.cover.isNotBlank()) {
                    AsyncImage(
                        model = poster.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(16.dp).graphicsLayer { alpha = 0.82f }
                    )
                }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.52f)))
                Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun BrowseFilterDropdown(
    label: String,
    selected: String,
    options: List<String>,
    onSelect: (String) -> Unit
) {
    var expanded by remember(label) { mutableStateOf(false) }
    Box {
        Box(
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Panel)
                .clickable { expanded = true }.padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Text(if (selected == "All") label else "$label: $selected",
                color = MainText, fontSize = 11.sp, maxLines = 1)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            (listOf("All") + options.filter { it.isNotBlank() && it != "All" }.distinct().sorted()).forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = { onSelect(option); expanded = false }
                )
            }
        }
    }
}

@Composable
private fun BrowseSectorScreen(
    sections: List<FlixoraHomeSection>,
    initialCategory: String,
    onBack: () -> Unit,
    onItemClick: (FlixoraMediaItem) -> Unit,
    navigationBar: @Composable () -> Unit
) {
    var activeType by remember(initialCategory) { mutableStateOf(initialCategory) }
    var query by remember { mutableStateOf("") }
    var remoteResults by remember { mutableStateOf<List<FlixoraMediaItem>>(emptyList()) }
    var genre by remember { mutableStateOf("All") }
    var country by remember { mutableStateOf("All") }
    var year by remember { mutableStateOf("All") }
    var language by remember { mutableStateOf("All") }
    var sortBy by remember { mutableStateOf("Popular") }
    var minimumRating by remember { mutableStateOf("All") }
    val context = LocalContext.current
    val gridState = rememberLazyGridState()
    val homeItems = remember(sections) {
        sections.filter { !it.isBanner }.flatMap { section ->
            section.items.map { if (it.sourceSection.isBlank()) it.copy(sourceSection = section.title) else it }
        }.distinctBy { it.id }
    }

    LaunchedEffect(query) {
        if (query.isBlank()) {
            remoteResults = emptyList()
        } else {
            delay(450)
            runCatching { SparkBoxCoreRepository.searchItems(query.trim(), 1, 60) }
                .onSuccess { remoteResults = it }
                .onFailure { remoteResults = emptyList() }
        }
    }

    val allItems = remember(homeItems, remoteResults, activeType, query) {
        // Search results do not carry a source-section label. Keep them in the
        // unfiltered All view only so unknown anime/drama items cannot leak
        // into a specific media-type sector.
        val queryItems = if (activeType == "All" && query.isNotBlank()) remoteResults else emptyList()
        (homeItems + queryItems).distinctBy { it.id }
    }
    val genres = remember(allItems) {
        allItems.flatMap { it.genre.split(",", "/", "|", ";") }.map { it.trim() }
            .filter { it.isNotBlank() }.distinct().sorted()
    }
    val countries = remember(allItems) {
        allItems.map { it.country.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val years = remember(allItems) {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val availableYears = allItems.mapNotNull { it.year.trim().toIntOrNull() }.toSet()
        ((currentYear downTo 1900).toList() + availableYears)
            .distinct().sortedDescending().map(Int::toString)
    }
    val languages = remember(allItems) {
        allItems.flatMap { it.language.split(",", "/", "|", ";") }.map { it.trim() }
            .filter { it.isNotBlank() }.distinct().sorted()
    }
    val filtered = remember(allItems, activeType, query, genre, country, year, language, minimumRating, sortBy) {
        val matches = allItems.filter { item ->
            val kind = browseKind(item)
            val genreParts = item.genre.split(",", "/", "|", ";").map { it.trim() }
            val languageParts = item.language.split(",", "/", "|", ";").map { it.trim() }
            (activeType == "All" || kind == activeType) &&
                (query.isBlank() || item.title.contains(query, ignoreCase = true)) &&
                (genre == "All" || genreParts.any { it.equals(genre, ignoreCase = true) }) &&
                (country == "All" || item.country.equals(country, ignoreCase = true)) &&
                (year == "All" || item.year == year) &&
                (language == "All" || languageParts.any { it.equals(language, ignoreCase = true) }) &&
                (minimumRating == "All" || (item.rating.toDoubleOrNull() ?: 0.0) >= (minimumRating.toDoubleOrNull() ?: 0.0))
        }
        when (sortBy) {
            "Rating" -> matches.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
            "Newest" -> matches.sortedByDescending { it.year.toIntOrNull() ?: 0 }
            "Oldest" -> matches.sortedBy { it.year.toIntOrNull() ?: Int.MAX_VALUE }
            "A-Z" -> matches.sortedBy { it.title.lowercase() }
            else -> matches
        }
    }

    Column(Modifier.fillMaxSize().background(Background).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Panel).clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Text("‹", color = MainText, fontSize = 30.sp) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Browse", color = MainText, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
                Text("Discover movies, anime and series", color = MutedText, fontSize = 11.sp)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(44.dp)
                .clip(RoundedCornerShape(22.dp)).background(Panel).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("⌕", color = MutedText, fontSize = 20.sp)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (query.isBlank()) Text("Search movies, anime, series...", color = MutedText, fontSize = 13.sp)
                BasicTextField(
                    value = query, onValueChange = { query = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = MainText, fontSize = 13.sp, fontFamily = RobotoFont),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotBlank()) {
                Text("×", color = MainText, modifier = Modifier.clickable { query = "" }, fontSize = 18.sp)
            }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("All", "Movies", "Drama", "Anime", "Web Series").forEach { type ->
                val selected = activeType == type
                Box(Modifier.clip(RoundedCornerShape(18.dp))
                    .background(if (selected) Accent else Panel)
                    .clickable { activeType = type }
                    .padding(horizontal = 14.dp, vertical = 9.dp)) {
                    Text(type, color = if (selected) Background else MainText, fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            BrowseFilterDropdown("Genre", genre, genres) { genre = it }
            BrowseFilterDropdown("Country", country, countries) { country = it }
            BrowseFilterDropdown("Year", year, years) { year = it }
            if (languages.isNotEmpty()) {
                BrowseFilterDropdown("Language", language, languages) { language = it }
            }
            BrowseFilterDropdown("Sort", sortBy, listOf("Popular", "Rating", "Newest", "Oldest", "A-Z")) { sortBy = it }
            BrowseFilterDropdown("Rating", minimumRating, listOf("5", "6", "7", "8", "9")) { minimumRating = it }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 14.dp, end = 14.dp, top = 8.dp, bottom = 24.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            gridItems(filtered, key = { it.id }) { item ->
                Column(Modifier.fillMaxWidth().clickable { onItemClick(item) }) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(12.dp)).background(Panel),
                        contentAlignment = Alignment.Center
                    ) {
                        if (item.cover.isNotBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(item.cover).size(360, 540)
                                    .crossfade(false).diskCachePolicy(CachePolicy.ENABLED)
                                    .memoryCachePolicy(CachePolicy.ENABLED).build(),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else Text("▧", color = MutedText, fontSize = 24.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(item.title, color = MainText, fontSize = 11.sp, maxLines = 2,
                        fontWeight = FontWeight.Medium, fontFamily = OpenSansFont)
                }
            }
            if (filtered.isEmpty()) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text("No matching content found in the available MovieBox feed",
                        color = MutedText, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        navigationBar()
    }
}


@Composable
private fun BottomNavigationBar(selectedNavigation: Int, pulse: Float, onNavigate: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NavigationPanel)
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(70.dp)
                .drawBehind {
                    drawLine(
                        color = NavigationDivider,
                        start = androidx.compose.ui.geometry.Offset(0f, 0f),
                        end = androidx.compose.ui.geometry.Offset(size.width, 0f),
                        strokeWidth = 0.5.dp.toPx()
                    )
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            OriginalBottomNavItem(
                modifier = Modifier.weight(1f),
                selected = selectedNavigation == 1,
                label = "Browser",
                iconLabel = "OTT",
                onClick = { onNavigate(1) }
            )
            // Keep the original History position empty so the FLIXORA Home button
            // remains at the exact center position used by the original five-slot bar.
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(70.dp)
                        .clickable { onNavigate(0) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .graphicsLayer {
                                val scale = 1f + pulse * 0.065f
                                scaleX = scale
                                scaleY = scale
                            }
                            .shadow(
                                elevation = (if (selectedNavigation == 0) 12f + pulse * 10f else 7f + pulse * 5f).dp,
                                shape = CircleShape,
                                ambientColor = NavigationGoldLight.copy(
                                    alpha = if (selectedNavigation == 0) 0.28f + pulse * 0.30f
                                    else 0.14f + pulse * 0.12f
                                ),
                                spotColor = NavigationGoldLight.copy(
                                    alpha = if (selectedNavigation == 0) 0.28f + pulse * 0.30f
                                    else 0.14f + pulse * 0.12f
                                )
                            )
                            .clip(CircleShape)
                            .background(NavigationPanel)
                            .border(
                                width = 2.7.dp,
                                color = NavigationGoldLight,
                                shape = CircleShape
                            )
                            .padding(3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.flixora_logo),
                            contentDescription = "FLIXORA Home",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(7.dp)
                        )
                        if (selectedNavigation == 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .drawBehind {
                                        drawRect(
                                            brush = Brush.linearGradient(
                                                colorStops = arrayOf(
                                                    0.0f to Color.Transparent,
                                                    0.38f to Color.White.copy(alpha = 0.02f),
                                                    0.52f to Color.White.copy(alpha = 0.30f),
                                                    1.0f to Color.Transparent
                                                ),
                                                start = androidx.compose.ui.geometry.Offset(
                                                    size.width * (-1.2f + pulse * 2.4f),
                                                    -size.height
                                                ),
                                                end = androidx.compose.ui.geometry.Offset(
                                                    size.width * (0.2f + pulse * 2.4f),
                                                    size.height
                                                )
                                            )
                                        )
                                    }
                            )
                        }
                    }
                    Spacer(Modifier.height(1.dp))
                    Text(
                        "Flixora",
                        color = NavigationGoldLight,
                        fontFamily = FontFamily.Serif,
                        fontSize = 10.5.sp,
                        lineHeight = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.05.sp,
                        style = androidx.compose.ui.text.TextStyle(
                            shadow = androidx.compose.ui.graphics.Shadow(
                                color = NavigationGold.copy(alpha = 0.55f),
                                blurRadius = 4f
                            )
                        )
                    )
                }
            }
            OriginalBottomNavItem(
                modifier = Modifier.weight(1f),
                selected = selectedNavigation == 2,
                label = "Saved",
                iconLabel = "Library",
                onClick = { onNavigate(2) }
            )
            OriginalBottomNavItem(
                modifier = Modifier.weight(1f),
                selected = selectedNavigation == 3,
                label = "Me",
                iconLabel = "Profile",
                onClick = { onNavigate(3) }
            )
        }
    }
}

@Composable
private fun OriginalBottomNavItem(
    modifier: Modifier = Modifier,
    selected: Boolean,
    label: String,
    iconLabel: String,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .height(56.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(22.dp),
            contentAlignment = Alignment.Center
        ) {
            NavigationGlyph(label = iconLabel, selected = selected)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = if (selected) NavigationGold else NavigationInactive,
            fontSize = 11.sp,
            lineHeight = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun NavigationGlyph(label: String, selected: Boolean) {
    val iconColor = if (selected) NavigationGold else NavigationInactive
    val backgroundColor = NavigationPanel
    Canvas(Modifier.size(22.dp)) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        fun point(x: Float, y: Float) =
            androidx.compose.ui.geometry.Offset(x * sx, y * sy)
        val line = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)

        when (label) {
            "OTT" -> {
                if (selected) {
                    val tv = Path().apply {
                        moveTo(13.41f * sx, 6f * sy)
                        lineTo(16.7f * sx, 2.71f * sy)
                        lineTo(16f * sx, 2f * sy)
                        lineTo(12f * sx, 6f * sy)
                        lineTo(8f * sx, 2f * sy)
                        lineTo(7.29f * sx, 2.71f * sy)
                        lineTo(10.59f * sx, 6f * sy)
                        lineTo(3f * sx, 6f * sy)
                        cubicTo(1.9f * sx, 6f * sy, 1f * sx, 6.9f * sy, 1f * sx, 8f * sy)
                        lineTo(1f * sx, 19f * sy)
                        cubicTo(1f * sx, 20.1f * sy, 1.9f * sx, 21f * sy, 3f * sx, 21f * sy)
                        lineTo(21f * sx, 21f * sy)
                        cubicTo(22.1f * sx, 21f * sy, 23f * sx, 20.1f * sy, 23f * sx, 19f * sy)
                        lineTo(23f * sx, 8f * sy)
                        cubicTo(23f * sx, 6.9f * sy, 22.1f * sx, 6f * sy, 21f * sx, 6f * sy)
                        close()
                    }
                    drawPath(tv, iconColor)
                } else {
                    val tv = Path().apply {
                        moveTo(13.41f * sx, 6f * sy)
                        lineTo(16.7f * sx, 2.71f * sy)
                        lineTo(16f * sx, 2f * sy)
                        lineTo(12f * sx, 6f * sy)
                        lineTo(8f * sx, 2f * sy)
                        lineTo(7.29f * sx, 2.71f * sy)
                        lineTo(10.59f * sx, 6f * sy)
                        lineTo(3f * sx, 6f * sy)
                        cubicTo(1.9f * sx, 6f * sy, 1f * sx, 6.9f * sy, 1f * sx, 8f * sy)
                        lineTo(1f * sx, 19f * sy)
                        cubicTo(1f * sx, 20.1f * sy, 1.9f * sx, 21f * sy, 3f * sx, 21f * sy)
                        lineTo(21f * sx, 21f * sy)
                        cubicTo(22.1f * sx, 21f * sy, 23f * sx, 20.1f * sy, 23f * sx, 19f * sy)
                        lineTo(23f * sx, 8f * sy)
                        cubicTo(23f * sx, 6.9f * sy, 22.1f * sx, 6f * sy, 21f * sx, 6f * sy)
                        close()
                    }
                    drawPath(tv, iconColor, style = line)
                    drawLine(iconColor, point(3f, 8f), point(21f, 8f), strokeWidth = 1.5.dp.toPx())
                    drawLine(iconColor, point(3f, 19f), point(21f, 19f), strokeWidth = 1.5.dp.toPx())
                }
            }
            "Library" -> {
                if (selected) {
                    drawRect(iconColor, topLeft = point(2f, 6f), size = androidx.compose.ui.geometry.Size(16f * sx, 16f * sy))
                    drawRect(iconColor, topLeft = point(6f, 2f), size = androidx.compose.ui.geometry.Size(16f * sx, 16f * sy))
                    val play = Path().apply {
                        moveTo(11f * sx, 6f * sy)
                        lineTo(17f * sx, 10f * sy)
                        lineTo(11f * sx, 14f * sy)
                        close()
                    }
                    drawPath(play, backgroundColor)
                } else {
                    drawLine(iconColor, point(4f, 6f), point(2f, 6f), strokeWidth = 1.9.dp.toPx())
                    drawLine(iconColor, point(2f, 6f), point(2f, 19f), strokeWidth = 1.9.dp.toPx())
                    drawLine(iconColor, point(2f, 19f), point(4f, 21f), strokeWidth = 1.9.dp.toPx())
                    drawLine(iconColor, point(4f, 21f), point(18f, 21f), strokeWidth = 1.9.dp.toPx())
                    drawRect(iconColor, topLeft = point(6f, 2f), size = androidx.compose.ui.geometry.Size(16f * sx, 16f * sy), style = line)
                    val play = Path().apply {
                        moveTo(11f * sx, 6f * sy)
                        lineTo(17f * sx, 10f * sy)
                        lineTo(11f * sx, 14f * sy)
                        close()
                    }
                    drawPath(play, iconColor, style = line)
                }
            }
            else -> {
                if (selected) {
                    drawCircle(iconColor, 4f * sx, point(12f, 8f))
                    val person = Path().apply {
                        moveTo(4f * sx, 21f * sy)
                        lineTo(4f * sx, 19f * sy)
                        cubicTo(4f * sx, 16.2f * sy, 7.6f * sx, 14f * sy, 12f * sx, 14f * sy)
                        cubicTo(16.4f * sx, 14f * sy, 20f * sx, 16.2f * sy, 20f * sx, 19f * sy)
                        lineTo(20f * sx, 21f * sy)
                        close()
                    }
                    drawPath(person, iconColor)
                } else {
                    drawCircle(iconColor, 4f * sx, point(12f, 8f), style = line)
                    val person = Path().apply {
                        moveTo(4f * sx, 21f * sy)
                        lineTo(4f * sx, 19f * sy)
                        cubicTo(4f * sx, 16.2f * sy, 7.6f * sx, 14f * sy, 12f * sx, 14f * sy)
                        cubicTo(16.4f * sx, 14f * sy, 20f * sx, 16.2f * sy, 20f * sx, 19f * sy)
                        lineTo(20f * sx, 21f * sy)
                    }
                    drawPath(person, iconColor, style = line)
                }
            }
        }
    }
}

@Composable
private fun NavigationSectorScreen(
    title: String,
    selectedNavigation: Int,
    pulse: Float,
    onNavigate: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
    ) {
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                title,
                color = MainText,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = OpenSansFont
            )
        }
        BottomNavigationBar(
            selectedNavigation = selectedNavigation,
            pulse = pulse,
            onNavigate = onNavigate
        )
    }
}

@Composable
private fun SearchScreen(
    sections: List<FlixoraHomeSection>,
    searchText: String,
    onSearchTextChange: (String) -> Unit,
    searchResults: List<FlixoraMediaItem>?,
    searchLoading: Boolean,
    searchError: String?,
    onSearch: (String) -> Unit,
    onItemClick: (FlixoraMediaItem) -> Unit,
    onBack: () -> Unit,
    navigationBar: @Composable () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val keyboard = LocalSoftwareKeyboardController.current
    var history by remember { mutableStateOf<List<String>>(emptyList()) }
    var showResultsPage by remember { mutableStateOf(false) }
    var remoteSuggestions by remember { mutableStateOf<List<FlixoraMediaItem>>(emptyList()) }
    val allItems = remember(sections) {
        sections.filter { !it.isBanner }.flatMap { section ->
            section.items.map { if (it.sourceSection.isBlank()) it.copy(sourceSection = section.title) else it }
        }.distinctBy { it.id }
    }
    LaunchedEffect(searchText, showResultsPage) {
        val query = searchText.trim()
        if (showResultsPage || query.length < 2) {
            remoteSuggestions = emptyList()
        } else {
            delay(350)
            runCatching { SparkBoxCoreRepository.searchItems(query, 1, 10) }
                .onSuccess { remoteSuggestions = it }
                .onFailure { remoteSuggestions = emptyList() }
        }
    }
    val recommendedItems = remember(allItems, searchText, remoteSuggestions) {
        if (searchText.isBlank()) {
            val trending = allItems.filter { it.sourceSection.contains("trending", true) ||
                it.sourceSection.contains("popular", true) || it.sourceSection.contains("featured", true) }
            (trending + allItems).distinctBy { it.id }.take(12)
        } else (allItems.filter { it.title.contains(searchText.trim(), ignoreCase = true) } +
            remoteSuggestions).distinctBy { it.id }.take(10)
    }
    val recommendedSearches = remember(allItems) {
        val trending = allItems.filter { it.sourceSection.contains("trending", true) ||
            it.sourceSection.contains("popular", true) }
        (trending + allItems).map { it.title.trim() }.filter { it.isNotBlank() }.distinct().take(12)
    }
    LaunchedEffect(Unit) {
        history = context.getSharedPreferences("flixora_search_history", Context.MODE_PRIVATE)
            .getString("queries", "").orEmpty().split("\n")
            .map { it.trim() }.filter { it.isNotBlank() }.distinct().take(20)
    }
    fun submitSearch(value: String) {
        val query = value.trim()
        if (query.isBlank()) return
        onSearchTextChange(query)
        history = (listOf(query) + history.filterNot { it.equals(query, ignoreCase = true) }).take(20)
        context.getSharedPreferences("flixora_search_history", Context.MODE_PRIVATE)
            .edit().putString("queries", history.joinToString("\n")).apply()
        keyboard?.hide()
        showResultsPage = true
        onSearch(query)
    }
    Column(Modifier.fillMaxSize().background(Background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Panel)
                .clickable { if (showResultsPage) showResultsPage = false else onBack() },
                contentAlignment = Alignment.Center) { Text("‹", color = MainText, fontSize = 30.sp) }
            Spacer(Modifier.width(10.dp))
            Text(if (showResultsPage) "Search Results" else "Search", color = MainText,
                fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(48.dp)
            .clip(RoundedCornerShape(24.dp)).background(Panel).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("⌕", color = MutedText, fontSize = 21.sp)
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f)) {
                if (searchText.isBlank()) Text("Search movies, web series, drama, anime...", color = MutedText, fontSize = 12.sp)
                BasicTextField(value = searchText, onValueChange = { value ->
                    showResultsPage = false
                    onSearchTextChange(value)
                }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submitSearch(searchText) }),
                    textStyle = androidx.compose.ui.text.TextStyle(color = MainText, fontSize = 14.sp, fontFamily = RobotoFont),
                    modifier = Modifier.fillMaxWidth())
            }
            if (searchText.isNotBlank()) Text("×", color = MainText, fontSize = 20.sp,
                modifier = Modifier.clickable {
                    showResultsPage = false
                    onSearchTextChange("")
                }.padding(horizontal = 4.dp))
            Text("Go", color = Color(0xFFD6AD55), fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { submitSearch(searchText) }.padding(start = 8.dp))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 14.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showResultsPage) {
                item {
                    SectionHeading("Results for \"$searchText\"")
                }
            } else if (searchText.isNotBlank()) {
                item {
                    SectionHeading("Recommended Searches")
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(recommendedItems, key = { _, item -> "suggest-" + item.id }) { _, item ->
                            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Panel)
                                .clickable { submitSearch(item.title) }.padding(horizontal = 13.dp, vertical = 9.dp)) {
                                Text(item.title, color = MainText, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            } else {
                if (history.isNotEmpty()) item {
                    SectionHeading("Search History")
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(history, key = { index, query -> "history-$index-$query" }) { _, query ->
                            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Panel)
                                .clickable { submitSearch(query) }.padding(horizontal = 13.dp, vertical = 9.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("◷", color = MutedText, fontSize = 12.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(query, color = MainText, fontSize = 12.sp, maxLines = 1)
                                    Spacer(Modifier.width(8.dp))
                                    Text("×", color = MutedText, fontSize = 16.sp,
                                        modifier = Modifier.clickable {
                                            history = history.filterNot { it.equals(query, ignoreCase = true) }
                                            context.getSharedPreferences("flixora_search_history", Context.MODE_PRIVATE)
                                                .edit().putString("queries", history.joinToString("\n")).apply()
                                        })
                                }
                            }
                        }
                    }
                }
                item {
                    SectionHeading("Recommended Searches")
                    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(recommendedSearches, key = { index, query -> "recommended-$index-$query" }) { _, query ->
                            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Panel)
                                .clickable { submitSearch(query) }.padding(horizontal = 13.dp, vertical = 9.dp)) {
                                Text(query, color = MainText, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
            if (showResultsPage && searchLoading) item {
                Text("Searching MovieBox…", color = MutedText, fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
            if (showResultsPage && searchError != null) item {
                Text(searchError, color = Color(0xFFFFC857), fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
            if (showResultsPage && searchResults != null) {
                if (searchResults.isEmpty()) item {
                    Text("No results found", color = MutedText, fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp))
                } else item {
                    TwoRowPosterRail("Search Results", searchResults, onItemClick = onItemClick)
                }
            }
            if (!showResultsPage) {
                item { SectionHeading("For You") }
                item { ForYouSections(items = allItems, onItemClick = onItemClick) }
            }
        }
        navigationBar()
    }
}

@Composable
private fun ForYouSections(
    items: List<FlixoraMediaItem>,
    onItemClick: (FlixoraMediaItem) -> Unit,
    onComingSoonBell: ((FlixoraMediaItem) -> Unit)? = null
) {
    val groups = remember(items) {
        listOf("Movies", "Web Series", "Drama", "Anime", "TV Shows").mapNotNull { type ->
            val matching = items.filter { browseKind(it) == type }.distinctBy { it.id }
            if (matching.isEmpty()) null else type to matching
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        groups.forEach { (title, groupItems) ->
            Column {
                SectionHeading(title)
                TwoRowPosterRail(title, groupItems, onItemClick, onComingSoonBell)
            }
        }
    }
}

@Composable
private fun TwoRowPosterRail(
    title: String,
    items: List<FlixoraMediaItem>,
    onItemClick: (FlixoraMediaItem) -> Unit,
    onComingSoonBell: ((FlixoraMediaItem) -> Unit)? = null
) {
    val context = LocalContext.current
    val columns = remember(items) { items.chunked(2) }
    LazyRow(Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(columns, key = { _, pair -> pair.first().id }) { _, pair ->
            Column(Modifier.width(116.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { item ->
                    Column(Modifier.fillMaxWidth().clickable { onItemClick(item) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(Panel),
                            contentAlignment = Alignment.Center) {
                            if (item.cover.isNotBlank()) AsyncImage(
                                model = ImageRequest.Builder(context).data(item.cover).size(360, 540)
                                    .crossfade(false).diskCachePolicy(CachePolicy.ENABLED)
                                    .memoryCachePolicy(CachePolicy.ENABLED).build(),
                                contentDescription = item.title, contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize())
                            else Text("▧", color = MutedText, fontSize = 22.sp)
                            if (isComingSoonItem(item) && onComingSoonBell != null) {
                                Box(Modifier.align(Alignment.TopEnd).padding(4.dp).clip(CircleShape)
                                    .background(Color(0xCC111111)).clickable { onComingSoonBell(item) }.padding(5.dp)) {
                                    Text("🔔", fontSize = 10.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(item.title, color = MainText, fontSize = 10.sp, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Medium, fontFamily = OpenSansFont)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationGlyph(label: String, selected: Boolean) {
    val iconColor = if (selected) Accent else MutedText
    val cutoutColor = Background
    Canvas(Modifier.size(24.dp)) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        fun p(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * sx, y * sy)
        val stroke = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round)
        when (label) {
            "Browser" -> {
                drawRoundRect(
                    iconColor,
                    topLeft = p(2.5f, 5f),
                    size = androidx.compose.ui.geometry.Size(19f * sx, 13.5f * sy),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5f * sx, 2.5f * sy),
                    style = if (selected) androidx.compose.ui.graphics.drawscope.Fill else stroke
                )
                if (selected) {
                    drawLine(cutoutColor, p(8f, 12f), p(16f, 12f), strokeWidth = 1.5.dp.toPx())
                }
                drawLine(iconColor, p(8f, 18.5f), p(16f, 18.5f), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(10f, 18.5f), p(9f, 21f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(14f, 18.5f), p(15f, 21f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(8f, 5f), p(5f, 2.5f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(16f, 5f), p(19f, 2.5f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            }
            "Saved" -> {
                drawRoundRect(
                    iconColor,
                    topLeft = p(4f, 4f),
                    size = androidx.compose.ui.geometry.Size(16f * sx, 16f * sy),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f * sx, 2f * sy),
                    style = if (selected) androidx.compose.ui.graphics.drawscope.Fill else stroke
                )
                drawRoundRect(
                    if (selected) cutoutColor else iconColor,
                    topLeft = p(1.5f, 7f),
                    size = androidx.compose.ui.geometry.Size(3f * sx, 11f * sy),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(1f * sx, 1f * sy),
                    style = if (selected) androidx.compose.ui.graphics.drawscope.Fill else stroke
                )
                val play = Path().apply {
                    moveTo(10f * sx, 8f * sy)
                    lineTo(16f * sx, 12f * sy)
                    lineTo(10f * sx, 16f * sy)
                    close()
                }
                drawPath(play, if (selected) cutoutColor else iconColor)
            }
            else -> {
                if (selected) {
                    drawCircle(iconColor, 4f * sx, p(12f, 7.5f))
                    val shoulders = Path().apply {
                        moveTo(4f * sx, 20f * sy)
                        cubicTo(4.5f * sx, 15.5f * sy, 8f * sx, 13.5f * sy, 12f * sx, 13.5f * sy)
                        cubicTo(16f * sx, 13.5f * sy, 19.5f * sx, 15.5f * sy, 20f * sx, 20f * sy)
                        close()
                    }
                    drawPath(shoulders, iconColor)
                } else {
                    drawCircle(iconColor, 4f * sx, p(12f, 7.5f), style = stroke)
                    val shoulders = Path().apply {
                        moveTo(4f * sx, 20f * sy)
                        cubicTo(4.5f * sx, 15.5f * sy, 8f * sx, 13.5f * sy, 12f * sx, 13.5f * sy)
                        cubicTo(16f * sx, 13.5f * sy, 19.5f * sx, 15.5f * sy, 20f * sx, 20f * sy)
                    }
                    drawPath(shoulders, iconColor, style = stroke)
                }
            }
        }
    }
}

@Composable
private fun HeroAction(label: String, enabled: Boolean, onClick: () -> Unit = {}) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (enabled) Accent else Color(0xFF303030))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp)
    ) {
        Text(label, color = if (enabled) Background else MutedText, fontSize = 12.sp)
    }
}

@Composable
private fun SectionHeading(title: String) {
    Text(
        title,
        color = MainText,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = OpenSansFont,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun ContentRow(
    items: List<FlixoraMediaItem>,
    onComingSoonBell: ((FlixoraMediaItem) -> Unit)? = null,
    onItemClick: (FlixoraMediaItem) -> Unit
) {
    val listState = rememberLazyListState()
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 16.dp,
            vertical = 10.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            Column(
                modifier = Modifier
                    .width(104.dp)
                    .clickable { onItemClick(item) }
                    .graphicsLayer {
                        val visibleItem = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == index }
                        if (visibleItem != null) {
                            val itemCenter = visibleItem.offset + visibleItem.size / 2f
                            val viewportCenter =
                                (listState.layoutInfo.viewportStartOffset +
                                    listState.layoutInfo.viewportEndOffset) / 2f
                            val halfViewport = (
                                listState.layoutInfo.viewportEndOffset -
                                    listState.layoutInfo.viewportStartOffset
                                ).coerceAtLeast(1) / 2f
                            val distance = ((itemCenter - viewportCenter) / halfViewport)
                                .coerceIn(-1f, 1f)
                            rotationY = -distance * 10f
                            val scale = 1f - abs(distance) * 0.055f
                            scaleX = scale
                            scaleY = scale
                            cameraDistance = 10f * density
                        }
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        .background(Panel)
                        .border(
                            BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
                            RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.cover.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(item.cover)
                                .size(360, 540)
                                .crossfade(false)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .build(),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text("▧", color = Color(0xFF555555), fontSize = 25.sp)
                    }
                    if (isComingSoonItem(item)) {
                        Column(modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
                            horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xCC171717))
                                .clickable { onComingSoonBell?.invoke(item) }
                                .padding(horizontal = 5.dp, vertical = 3.dp)) { Text("🔔", fontSize = 11.sp) }
                            if (item.releaseDate.isNotBlank()) {
                                Box(Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xCC171717))
                                    .padding(horizontal = 5.dp, vertical = 3.dp)) {
                                    Text(item.releaseDate, color = Color.White, fontSize = 8.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                        .background(Color(0xFF292929))
                        .padding(horizontal = 5.dp, vertical = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(item.title, color = MainText, fontSize = 10.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium, fontFamily = OpenSansFont)
                }
            }
        }
    }

}

private fun isComingSoonItem(item: FlixoraMediaItem): Boolean =
    item.sourceSection.contains("coming soon", ignoreCase = true) ||
        item.sourceSection.contains("upcoming", ignoreCase = true)

@Composable
private fun ComingSoonScreen(
    item: FlixoraMediaItem,
    recommendations: List<FlixoraMediaItem>,
    onBack: () -> Unit,
    onItemClick: (FlixoraMediaItem) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var requestCount by remember(item.id) { mutableIntStateOf(0) }
    var requested by remember(item.id) { mutableStateOf(false) }
    var loading by remember(item.id) { mutableStateOf(true) }
    var sending by remember(item.id) { mutableStateOf(false) }
    var requestError by remember(item.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(item.id) {
        loading = true
        runCatching { ComingSoonRequestRepository.getStatus(context, item.id) }
            .onSuccess {
                requestCount = it.requestCount.toInt()
                requested = it.requested
            }
            .onFailure { requestError = it.message ?: "Could not load request status" }
        loading = false
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Background)
            .statusBarsPadding().verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("‹  Back", color = MainText,
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 10.dp))
            Spacer(Modifier.weight(1f))
            Text("FLIXORA", color = Accent, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
        }
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Panel)
        ) {
            AsyncImage(
                model = item.backdrop.ifBlank { item.cover },
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = item.cover,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.width(88.dp).aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, color = MainText, fontSize = 19.sp,
                    fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
                Spacer(Modifier.height(8.dp))
                Text(
                    listOf(
                        item.rating.takeIf { it.isNotBlank() }?.let { "★ $it" },
                        when (item.subjectType) {
                            1 -> "Movie"
                            2 -> "Web Series"
                            3 -> "Drama"
                            4 -> "Anime"
                            6 -> "TV Show"
                            else -> if (item.isSeries) "Series" else "Movie"
                        }
                    ).filterNotNull().joinToString("  •  "),
                    color = MutedText, fontSize = 12.sp
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .border(BorderStroke(1.dp, Color(0xFFD6AD55)), RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Text("Coming soon", color = Color(0xFFD6AD55),
                fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = OpenSansFont)
            Spacer(Modifier.height(10.dp))
            Text("Tap Give Me it to tell us how much you want it.",
                color = MainText, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Text("We will find it for you asap:)",
                color = MutedText, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (requested) Color(0xFF38332A) else Color(0xFFD6AD55))
                    .clickable(enabled = !sending) {
                        scope.launch {
                            sending = true
                            requestError = null
                            runCatching { ComingSoonRequestRepository.submit(context, item.id) }
                                .onSuccess {
                                    requestCount = it.requestCount.toInt()
                                    requested = it.requested
                                }
                                .onFailure { requestError = it.message ?: "Request could not be sent" }
                            sending = false
                        }
                    }.padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    when {
                        sending -> "Sending…"
                        requested -> "Requested ✓"
                        else -> "Give Me It"
                    },
                    color = if (requested) Color(0xFFD6AD55) else Color(0xFF080808),
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (loading) "Loading requests…" else "$requestCount people requested this",
                color = MutedText, fontSize = 11.sp
            )
            requestError?.let {
                Text(it, color = Color(0xFFFF8A80), fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(24.dp))
        SectionHeading("For You")
        ForYouSections(
            items = recommendations,
            onItemClick = onItemClick,
            onComingSoonBell = { next ->
                scope.launch { runCatching { ComingSoonRequestRepository.submit(context, next.id) } }
            }
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun EmptyContentRow() {
    // Do not render fake dark poster cards while real Home content is unavailable.
    Spacer(Modifier.height(8.dp))
}