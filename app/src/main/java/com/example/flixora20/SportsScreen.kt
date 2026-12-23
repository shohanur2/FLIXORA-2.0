package com.example.flixora20

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class SportsDestination(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val url: String,
    val mark: String
)

private val SportsGold = Color(0xFFD6AD45)
private val SportsBackground = Color(0xFF080808)
private val SportsPanel = Color(0xFF191919)

private val sportsDestinations = listOf(
    SportsDestination(
        id = "tsports",
        name = "T Sports",
        category = "Cricket",
        description = "Bangladesh sports broadcaster • Official live page",
        url = "https://www.youtube.com/@TSportsbd/live",
        mark = "T"
    ),
    SportsDestination(
        id = "icc",
        name = "ICC.tv",
        category = "Cricket",
        description = "Official ICC live cricket and match coverage",
        url = "https://www.icc-cricket.com/icc-tv",
        mark = "ICC"
    ),
    SportsDestination(
        id = "fifaplus",
        name = "FIFA+",
        category = "Football",
        description = "Free selected live football matches and replays",
        url = "https://www.fifa.com/fifaplus/en/live",
        mark = "F+"
    ),
    SportsDestination(
        id = "eurovision",
        name = "Eurovision Sport",
        category = "Multi-sport",
        description = "Free live events, replays and highlights",
        url = "https://eurovisionsport.com/en/live",
        mark = "ES"
    )
)

@Composable
internal fun SportsScreen(navigationBar: @Composable () -> Unit) {
    val context = LocalContext.current
    var selectedCategory by remember { mutableStateOf("All") }
    val categories = listOf("All", "Cricket", "Football", "Multi-sport")
    val visibleDestinations = remember(selectedCategory) {
        if (selectedCategory == "All") sportsDestinations
        else sportsDestinations.filter { it.category == selectedCategory }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SportsBackground)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text(
                    "SPORTS",
                    color = SportsGold,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "Live sports • Official broadcasters",
                    color = Color(0xFFAAAAAA),
                    fontSize = 12.sp
                )
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(Color(0xFF342713), Color(0xFF17130D), Color(0xFF191919))
                        )
                    )
                    .padding(18.dp)
            ) {
                Text("YOUR SPORTS HUB", color = SportsGold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Watch the game.",
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    "Choose an official sports broadcaster below. No playlist import or provider login needed.",
                    color = Color(0xFFCCCCCC),
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }

            Text(
                "Sports Categories",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 10.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { category ->
                    val selected = selectedCategory == category
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (selected) SportsGold else SportsPanel)
                            .clickable { selectedCategory = category }
                            .padding(horizontal = 13.dp, vertical = 9.dp)
                    ) {
                        Text(
                            category,
                            color = if (selected) Color.Black else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Text(
                "Official Sports Channels",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, top = 22.dp, bottom = 10.dp)
            )

            visibleDestinations.forEach { destination ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 5.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SportsPanel)
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(destination.url))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                        .padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF302817)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            destination.mark,
                            color = SportsGold,
                            fontSize = if (destination.mark.length > 2) 12.sp else 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            destination.name,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            destination.description,
                            color = Color(0xFFAAAAAA),
                            fontSize = 10.sp,
                            lineHeight = 15.sp
                        )
                        Text(
                            destination.category.uppercase(),
                            color = SportsGold,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 5.dp)
                        )
                    }
                    Text(
                        "WATCH  ↗",
                        color = SportsGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF121212))
                    .padding(12.dp)
            ) {
                Text("Stream availability", color = SportsGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text(
                    "Live matches depend on each broadcaster's schedule and country rights. Some services may require their own free account or app. FLIXORA only lists official viewing destinations; it does not rebroadcast their protected streams.",
                    color = Color(0xFF999999),
                    fontSize = 10.sp,
                    lineHeight = 15.sp
                )
            }
            Spacer(Modifier.height(12.dp))
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            navigationBar()
        }
    }
}
