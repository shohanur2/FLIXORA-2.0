package com.example.flixora20

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import androidx.compose.ui.unit.sp

private val Background = Color(0xFF1E2761)
private val Panel = Color(0xFF7A2048)
private val Accent = Color(0xFF408EC6)
private val MainText = Color(0xFFF5F5F5)
private val MutedText = Color(0xFF999999)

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
    var selectedCategory by remember { mutableIntStateOf(0) }
    var selectedNavigation by remember { mutableIntStateOf(0) }
    var searchText by remember { mutableStateOf("") }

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
                            onValueChange = { searchText = it },
                            singleLine = true,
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

            Spacer(Modifier.height(16.dp))

            // Hero content is intentionally empty until SparkBox/MovieBox data is connected.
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
                        .height(150.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Background),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Featured poster loading", color = MutedText, fontSize = 13.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HeroAction("▶  Watch", enabled = false)
                    HeroAction("＋  Save", enabled = false)
                    HeroAction("ⓘ  Info", enabled = false)
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionHeading("Live Sports")
            EmptyContentRow()

            listOf("Movies", "Web Series", "Anime", "Drama", "TV Shows").forEach { title ->
                Spacer(Modifier.height(18.dp))
                SectionHeading(title)
                EmptyContentRow()
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Background.copy(alpha = 0.92f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            navigation.forEachIndexed { index, label ->
                val selected = selectedNavigation == index
                val bubbleScale by animateFloatAsState(
                    targetValue = if (selected) 1f else 0.88f,
                    animationSpec = spring(dampingRatio = 0.48f, stiffness = 420f),
                    label = "navigationBubbleScale"
                )
                val labelAlpha by animateFloatAsState(
                    targetValue = if (selected) 1f else 0.72f,
                    animationSpec = spring(stiffness = 500f),
                    label = "navigationLabelAlpha"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(26.dp))
                        .clickable { selectedNavigation = index }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .graphicsLayer {
                                scaleX = bubbleScale
                                scaleY = bubbleScale
                            }
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) Accent else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when (label) {
                                "Home" -> "⌂"
                                "Browse" -> "▦"
                                "Schedule" -> "▤"
                                else -> "●"
                            },
                            color = if (selected) Background else MutedText,
                            fontSize = 19.sp
                        )
                    }
                    Text(
                        label,
                        color = if (selected) Accent else MutedText,
                        fontSize = 11.sp,
                        modifier = Modifier.graphicsLayer { alpha = labelAlpha }
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroAction(label: String, enabled: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (enabled) Accent else Color(0xFF303030))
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
private fun EmptyContentRow() {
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
        itemsIndexed(listOf(0, 1, 2, 3)) { index, _ ->
            Box(
                modifier = Modifier
                    .width(104.dp)
                    .height(145.dp)
                    .graphicsLayer {
                        val item = listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == index }
                        if (item != null) {
                            val itemCenter = item.offset + item.size / 2f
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
                    .clip(RoundedCornerShape(12.dp))
                    .background(Background),
                contentAlignment = Alignment.Center
            ) {
                Text("Poster loading", color = MutedText, fontSize = 10.sp)
            }
        }
    }
}
