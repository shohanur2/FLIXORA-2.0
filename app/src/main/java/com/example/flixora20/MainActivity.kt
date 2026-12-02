package com.example.flixora20

import com.example.flixora20.data.FlixoraHomeSection
import com.example.flixora20.data.FlixoraMediaItem
import com.example.flixora20.data.SparkBoxCoreRepository
import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

private val Background = Color(0xFF080808)
private val Panel = Color(0xFF191919)
private val Accent = Color(0xFFFFFFFF)
private val MainText = Color(0xFFFFFFFF)
private val MutedText = Color(0xFF9A9A9A)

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
                    HomeScreen()
                }
            }
        }
    }
}

@Composable
private fun HomeScreen() {
    val categories = listOf("Movies", "Anime", "Web Series", "Drama", "TV Shows")
    val navigation = listOf("Home", "Browse", "Schedule", "Me")
    var selectedCategory by remember { mutableIntStateOf(-1) }
    var selectedNavigation by remember { mutableIntStateOf(0) }
    val navigationHistory = remember { mutableListOf<Int>() }
    var searchText by remember { mutableStateOf("") }
    var homeSections by remember { mutableStateOf<List<FlixoraHomeSection>>(emptyList()) }
    var feedError by remember { mutableStateOf<String?>(null) }
    var selectedItem by remember { mutableStateOf<FlixoraMediaItem?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<FlixoraMediaItem>?>(null) }
    var searchLoading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val appContext = LocalContext.current.applicationContext

    BackHandler(
        enabled = showPlayer || selectedItem != null || searchText.isNotBlank() ||
            selectedCategory >= 0 || navigationHistory.isNotEmpty() || selectedNavigation != 0
    ) {
        when {
            showPlayer -> showPlayer = false
            selectedItem != null -> selectedItem = null
            searchText.isNotBlank() -> {
                searchText = ""
                searchResults = null
                searchError = null
                searchLoading = false
                keyboard?.hide()
            }
            selectedCategory >= 0 -> selectedCategory = -1
            navigationHistory.isNotEmpty() -> {
                selectedNavigation = navigationHistory.removeAt(navigationHistory.lastIndex)
            }
            selectedNavigation != 0 -> selectedNavigation = 0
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
        if (showPlayer) {
            MovieBoxPlayerScreen(item = currentItem, onBack = { showPlayer = false })
        } else {
            MovieBoxDetailsScreen(
                item = currentItem,
                onBack = { selectedItem = null },
                onPlay = { showPlayer = true }
            )
        }
        return
    }

    if (selectedCategory >= 0) {
        CategoryScreen(
            category = categories[selectedCategory],
            onBack = { selectedCategory = -1 },
            onItemClick = { selectedItem = it; showPlayer = false }
        )
        return
    }

    val contentSections = homeSections.filter { !it.isBanner && it.items.isNotEmpty() }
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
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(12.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Panel)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("⌕", color = MutedText, fontSize = 20.sp)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (searchText.isEmpty()) {
                            Text("Search", color = MutedText, fontSize = 14.sp)
                        }
                        BasicTextField(
                            value = searchText,
                            onValueChange = { value ->
                                searchText = value
                                if (value.isBlank()) { searchResults = null; searchError = null }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                keyboard?.hide()
                                if (searchText.isNotBlank()) scope.launch {
                                    searchLoading = true
                                    searchError = null
                                    runCatching { SparkBoxCoreRepository.searchItems(searchText) }
                                        .onSuccess { searchResults = it }
                                        .onFailure { searchError = it.message ?: "Search failed" }
                                    searchLoading = false
                                }
                            }),
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = MainText,
                                fontSize = 14.sp
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEachIndexed { index, category ->
                    val active = selectedCategory == index
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (active) Accent else Panel)
                            .clickable { selectedCategory = index }
                            .padding(horizontal = 15.dp, vertical = 10.dp)
                    ) {
                        Text(
                            category,
                            color = if (active) Background else MainText,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

                        if (searchText.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                SectionHeading("Search Results")
                when {
                    searchLoading -> Text("Searching MovieBox…", color = MutedText, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
                    searchError != null -> Text(searchError.orEmpty(), color = Color(0xFFFFC857), fontSize = 12.sp, modifier = Modifier.padding(16.dp))
                    searchResults != null && searchResults!!.isEmpty() -> Text("No results found", color = MutedText, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
                    searchResults != null -> ContentRow(searchResults!!) { selectedItem = it; showPlayer = false }
                    else -> Text("Press search to find movies and series", color = MutedText, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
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
                            heroItem?.let { selectedItem = it; showPlayer = false }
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
                        fontWeight = FontWeight.Bold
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
                    HeroAction("▶  Watch", enabled = heroItem != null) { heroItem?.let { selectedItem = it; showPlayer = true } }
                    HeroAction("＋  Save", enabled = false)
                    HeroAction("ⓘ  Info", enabled = heroItem != null) { heroItem?.let { selectedItem = it; showPlayer = false } }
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
                    ContentRow(section.items) { selectedItem = it; showPlayer = false }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 12.dp)
                .shadow(18.dp, RoundedCornerShape(32.dp))
                .clip(RoundedCornerShape(32.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xD92B2B2B),
                            Color(0xCC111111),
                            Color(0xE6090909)
                        )
                    )
                )
                .border(
                    BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                    RoundedCornerShape(32.dp)
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            navigation.forEachIndexed { index, label ->
                val selected = selectedNavigation == index
                val bubbleScale by animateFloatAsState(
                    targetValue = if (selected) 1.08f else 0.88f,
                    animationSpec = spring(dampingRatio = 0.42f, stiffness = 380f),
                    label = "navigationBubbleScale"
                )
                val labelAlpha by animateFloatAsState(
                    targetValue = if (selected) 1f else 0.68f,
                    animationSpec = spring(stiffness = 480f),
                    label = "navigationLabelAlpha"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable {
                            if (selectedNavigation != index) {
                                navigationHistory.add(selectedNavigation)
                                selectedNavigation = index
                            }
                        }
                        .padding(vertical = 1.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .graphicsLayer {
                                scaleX = bubbleScale
                                scaleY = bubbleScale
                            }
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (selected) Color.White.copy(alpha = 0.14f)
                                else Color.Transparent
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        NavigationGlyph(label = label, selected = selected)
                    }
                    Text(
                        label,
                        color = if (selected) Color.White else MutedText,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.graphicsLayer { alpha = labelAlpha }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryScreen(
    category: String,
    onBack: () -> Unit,
    onItemClick: (FlixoraMediaItem) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val gridState = rememberLazyGridState()
    var categoryItems by remember(category) { mutableStateOf<List<FlixoraMediaItem>>(emptyList()) }
    var page by remember(category) { mutableIntStateOf(1) }
    var hasMore by remember(category) { mutableStateOf(true) }
    var loading by remember(category) { mutableStateOf(false) }
    var loadError by remember(category) { mutableStateOf<String?>(null) }

    fun matches(item: FlixoraMediaItem): Boolean {
        val genre = item.genre.lowercase()
        return when (category) {
            "Movies" -> item.subjectType == 1 || (!item.isSeries && item.subjectType != 6)
            "Anime" -> genre.contains("anime") || genre.contains("animation")
            "Web Series" -> item.subjectType == 2 && !genre.contains("anime") && !genre.contains("drama")
            "Drama" -> genre.contains("drama")
            "TV Shows" -> item.subjectType == 6
            else -> false
        }
    }

    suspend fun loadPage(nextPage: Int, replace: Boolean) {
        if (loading || (!hasMore && !replace)) return
        loading = true
        loadError = null
        runCatching { SparkBoxCoreRepository.categoryPage(nextPage, 30) }
            .onSuccess { (results, more) ->
                val matching = results.filter(::matches)
                categoryItems = if (replace) matching.distinctBy { it.id }
                    else (categoryItems + matching).distinctBy { it.id }
                page = nextPage
                hasMore = more && results.isNotEmpty()
            }
            .onFailure { loadError = it.message ?: "Could not load $category" }
        loading = false
    }

    LaunchedEffect(category) {
        categoryItems = emptyList()
        page = 1
        hasMore = true
        loadPage(1, true)
    }

    LaunchedEffect(gridState, categoryItems.size, hasMore, loading) {
        if (!loading && hasMore && categoryItems.isNotEmpty()) {
            snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
                .distinctUntilChanged()
                .collect { lastVisible ->
                    if (lastVisible >= categoryItems.size - 7 && !loading && hasMore) {
                        loadPage(page + 1, false)
                    }
                }
        }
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
                Text(category, color = MainText, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("Browse all $category", color = MutedText, fontSize = 12.sp)
            }
            Text(categoryItems.size.toString(), color = MutedText, fontSize = 12.sp)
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
                        fontWeight = FontWeight.Medium)
                }
            }
            if (loading) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text("Loading more…", color = MutedText, fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            if (loadError != null && categoryItems.isEmpty()) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text(loadError.orEmpty(), color = Color(0xFFFFC857), fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth().padding(18.dp))
                }
            }
            if (!loading && categoryItems.isEmpty() && loadError == null) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text("No $category content found", color = MutedText, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun NavigationGlyph(label: String, selected: Boolean) {
    val iconColor = if (selected) Color.White else Color(0xFFB8B8B8)
    Canvas(Modifier.size(24.dp)) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        fun p(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * sx, y * sy)
        val stroke = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round)
        when (label) {
            "Home" -> {
                val roof = Path().apply {
                    moveTo(3f * sx, 10.5f * sy)
                    lineTo(12f * sx, 3f * sy)
                    lineTo(21f * sx, 10.5f * sy)
                }
                drawPath(roof, iconColor, style = stroke)
                val house = Path().apply {
                    moveTo(5.5f * sx, 9.5f * sy)
                    lineTo(5.5f * sx, 20.5f * sy)
                    lineTo(18.5f * sx, 20.5f * sy)
                    lineTo(18.5f * sx, 9.5f * sy)
                }
                drawPath(house, iconColor, style = stroke)
                drawLine(iconColor, p(10f, 20.5f), p(10f, 14f), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(14f, 14f), p(14f, 20.5f), strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
            }
            "Browse" -> {
                drawRoundRect(
                    iconColor,
                    topLeft = p(2.5f, 3.5f),
                    size = androidx.compose.ui.geometry.Size(19f * sx, 17f * sy),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5f * sx, 2.5f * sy),
                    style = stroke
                )
                drawLine(iconColor, p(2.5f, 8f), p(21.5f, 8f), strokeWidth = 1.6.dp.toPx())
                drawCircle(iconColor, 0.8f * sx, p(5.2f, 5.8f))
                drawCircle(iconColor, 0.8f * sx, p(8f, 5.8f))
                drawLine(iconColor, p(7f, 12f), p(17f, 12f), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(7f, 15.5f), p(14f, 15.5f), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
            }
            "Schedule" -> {
                drawRoundRect(
                    iconColor,
                    topLeft = p(3f, 4.5f),
                    size = androidx.compose.ui.geometry.Size(18f * sx, 17f * sy),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5f * sx, 2.5f * sy),
                    style = stroke
                )
                drawLine(iconColor, p(3.5f, 9f), p(20.5f, 9f), strokeWidth = 1.7.dp.toPx())
                drawLine(iconColor, p(8f, 2.5f), p(8f, 6.5f), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                drawLine(iconColor, p(16f, 2.5f), p(16f, 6.5f), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                listOf(7f to 12f, 12f to 12f, 7f to 16f, 12f to 16f).forEach { (x, y) ->
                    drawRoundRect(
                        iconColor,
                        topLeft = p(x, y),
                        size = androidx.compose.ui.geometry.Size(2.5f * sx, 2.5f * sy),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(0.5f * sx, 0.5f * sy)
                    )
                }
            }
            else -> {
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
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun ContentRow(items: List<FlixoraMediaItem>, onItemClick: (FlixoraMediaItem) -> Unit) {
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(Panel)
                        .border(
                            BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
                            RoundedCornerShape(12.dp)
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
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    item.title,
                    color = MainText,
                    fontSize = 11.sp,
                    maxLines = 2,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun EmptyContentRow() {
    // Do not render fake dark poster cards while real Home content is unavailable.
    Spacer(Modifier.height(8.dp))
}
