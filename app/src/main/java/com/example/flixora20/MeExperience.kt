package com.example.flixora20

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.io.File
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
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
import com.example.flixora20.data.FlixoraMediaItem
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val MeGold = Color(0xFFD6AD45)
private val MeGoldLight = Color(0xFFFFE7A0)
private val MeCharcoal = Color(0xFF252525)
private val MeMuted = Color(0xFFAAAAAA)

internal data class FlixoraWatchRecord(
    val item: FlixoraMediaItem,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val season: Int = 0,
    val episode: Int = 0
) {
    val percent: Int get() = if (durationMs > 0L) ((positionMs * 100L) / durationMs).toInt().coerceIn(0, 100) else 0
}

internal object FlixoraWatchHistory {
    private const val PREFS = "flixora_watch_history"
    private const val KEY = "records"

    fun all(context: Context): List<FlixoraWatchRecord> {
        val raw = context.getSharedPreferences(PREFS, 0).getString(KEY, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    val item = FlixoraMediaItem(
                        id = id,
                        title = o.optString("title"),
                        isSeries = o.optBoolean("isSeries"),
                        detailPath = o.optString("detailPath"),
                        cover = o.optString("cover"),
                        backdrop = o.optString("backdrop"),
                        rating = o.optString("rating"),
                        year = o.optString("year"),
                        genre = o.optString("genre"),
                        country = o.optString("country"),
                        description = o.optString("description"),
                        durationMin = o.optInt("durationMin"),
                        subjectType = o.optInt("subjectType"),
                        language = o.optString("language"),
                        sourceSection = o.optString("sourceSection"),
                        releaseDate = o.optString("releaseDate"),
                        source = o.optString("source")
                    )
                    add(FlixoraWatchRecord(
                        item, o.optLong("position"), o.optLong("duration"), o.optLong("updated"),
                        o.optInt("season", 0).coerceAtLeast(0),
                        o.optInt("episode", 0).coerceAtLeast(0)
                    ))
                }
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    fun find(context: Context, itemId: String): FlixoraWatchRecord? =
        all(context).firstOrNull { it.item.id == itemId }

    @Synchronized fun update(
        context: Context, item: FlixoraMediaItem, positionMs: Long, durationMs: Long,
        season: Int = 1, episode: Int = 1
    ) {
        if (positionMs <= 0L || durationMs <= 0L) return
        val records = all(context).filterNot { it.item.id == item.id }.toMutableList()
        records.add(0, FlixoraWatchRecord(
            item, positionMs.coerceAtMost(durationMs), durationMs, System.currentTimeMillis(),
            season.coerceAtLeast(1), episode.coerceAtLeast(1)
        ))
        val array = JSONArray()
        records.take(100).forEach { record ->
            val media = record.item
            array.put(JSONObject()
                .put("id", media.id).put("title", media.title).put("isSeries", media.isSeries)
                .put("detailPath", media.detailPath).put("cover", media.cover).put("backdrop", media.backdrop)
                .put("rating", media.rating).put("year", media.year).put("genre", media.genre)
                .put("country", media.country).put("description", media.description)
                .put("durationMin", media.durationMin).put("subjectType", media.subjectType)
                .put("language", media.language).put("sourceSection", media.sourceSection)
                .put("releaseDate", media.releaseDate).put("source", media.source).put("position", record.positionMs)
                .put("duration", record.durationMs).put("updated", record.updatedAt)
                .put("season", record.season).put("episode", record.episode))
        }
        context.getSharedPreferences(PREFS, 0).edit().putString(KEY, array.toString()).apply()
    }

    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS, 0).edit().putString(KEY, "[]").apply()
    }

    fun clear(context: Context, id: String) {
        val array = JSONArray()
        all(context).filterNot { it.item.id == id }.forEach { record ->
            val m = record.item
            array.put(JSONObject().put("id", m.id).put("title", m.title).put("isSeries", m.isSeries)
                .put("detailPath", m.detailPath).put("cover", m.cover).put("backdrop", m.backdrop)
                .put("rating", m.rating).put("year", m.year).put("genre", m.genre)
                .put("country", m.country).put("description", m.description).put("durationMin", m.durationMin)
                .put("subjectType", m.subjectType).put("language", m.language).put("sourceSection", m.sourceSection)
                .put("releaseDate", m.releaseDate).put("source", m.source).put("position", record.positionMs)
                .put("duration", record.durationMs).put("updated", record.updatedAt)
                .put("season", record.season).put("episode", record.episode))
        }
        context.getSharedPreferences(PREFS, 0).edit().putString(KEY, array.toString()).apply()
    }
}


internal object FlixoraEpisodeResume {
    private const val PREFS = "flixora_episode_resume"
    private fun key(itemId: String, season: Int, episode: Int): String = "resume:$itemId:s$season:e$episode"
    fun find(context: Context, itemId: String, season: Int, episode: Int): Long =
        context.getSharedPreferences(PREFS, 0).getLong(key(itemId, season, episode), 0L).coerceAtLeast(0L)
    fun update(context: Context, itemId: String, season: Int, episode: Int, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        context.getSharedPreferences(PREFS, 0).edit()
            .putLong(key(itemId, season, episode), positionMs.coerceIn(0L, durationMs)).apply()
    }
}

private object MePreferences {
    private const val PREFS = "flixora_me_preferences"
    fun get(context: Context, key: String, fallback: Boolean = false) =
        context.getSharedPreferences(PREFS, 0).getBoolean(key, fallback)
    fun set(context: Context, key: String, value: Boolean) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean(key, value).apply()
    }
    fun language(context: Context) = context.getSharedPreferences(PREFS, 0).getString("language", "English") ?: "English"
    fun setLanguage(context: Context, value: String) {
        context.getSharedPreferences(PREFS, 0).edit().putString("language", value).apply()
    }
    fun avatar(context: Context) = context.getSharedPreferences(PREFS, 0).getString("avatar_uri", "") ?: ""
    fun setAvatar(context: Context, value: String) {
        context.getSharedPreferences(PREFS, 0).edit().putString("avatar_uri", value).apply()
    }
}

@Composable
internal fun FlixoraMeScreen(
    savedItems: List<FlixoraMediaItem>,
    onOpenSaved: () -> Unit,
    onOpenItem: (FlixoraMediaItem) -> Unit,
    onOpenSettings: () -> Unit,
    onFeedback: () -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onConnectTv: () -> Unit,
    accountMode: String,
    username: String,
    onUsernameChanged: (String) -> Unit
) {
    val context = LocalContext.current
    var avatarUri by remember { mutableStateOf(MePreferences.avatar(context)) }
    val avatarScope = rememberCoroutineScope()
    var showUsernameEditor by remember { mutableStateOf(false) }
    var editedUsername by remember(username) { mutableStateOf(username) }
    var usernameBusy by remember { mutableStateOf(false) }
    LaunchedEffect(accountMode) {
        if (accountMode == "signed_in") {
            avatarUri = ""
            FlixoraAuthRepository.loadProfileAvatar(context)?.let { savedAvatar ->
                avatarUri = savedAvatar
                MePreferences.setAvatar(context, savedAvatar)
            }
        }
    }
    var studyMode by remember { mutableStateOf(MePreferences.get(context, "study_mode")) }
    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            avatarUri = uri.toString()
            MePreferences.setAvatar(context, avatarUri)
            if (accountMode == "signed_in") {
                avatarScope.launch {
                    FlixoraAuthRepository.uploadProfileAvatar(context, uri)
                        .onSuccess { savedAvatar ->
                            avatarUri = savedAvatar
                            MePreferences.setAvatar(context, savedAvatar)
                            Toast.makeText(context, "Profile picture saved to your account", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure { error ->
                            Toast.makeText(context, error.message ?: "Could not save profile picture", Toast.LENGTH_LONG).show()
                        }
                }
            }
        }
    }
    var history by remember { mutableStateOf(FlixoraWatchHistory.all(context)) }
    var showAllHistory by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { history = FlixoraWatchHistory.all(context) }

    BackHandler(enabled = showAllHistory) { showAllHistory = false }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = Color(0xFF17130C),
            title = { Text("Clear Watch History?", color = MeGoldLight, fontWeight = FontWeight.Bold) },
            text = { Text("This will remove all saved watch progress from this device.", color = MeMuted) },
            confirmButton = {
                TextButton(onClick = {
                    FlixoraWatchHistory.clearAll(context)
                    history = emptyList()
                    showClearHistoryDialog = false
                    Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show()
                }) { Text("CLEAR ALL", color = MeGoldLight) }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) { Text("CANCEL", color = MeMuted) }
            }
        )
    }

    if (showUsernameEditor) {
        AlertDialog(
            onDismissRequest = { if (!usernameBusy) showUsernameEditor = false },
            containerColor = Color(0xFF17130C),
            title = { Text("Edit Username", color = MeGoldLight, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = editedUsername,
                        onValueChange = { editedUsername = it.filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(24) },
                        singleLine = true,
                        label = { Text("New Username", color = MeMuted) },
                        supportingText = { Text("3-24 characters • letters, numbers, underscore", color = MeMuted, fontSize = 10.sp) },
                        enabled = !usernameBusy,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MeGold,
                            unfocusedBorderColor = Color(0xFF66552D),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = MeGoldLight
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !usernameBusy && editedUsername.trim() != username && editedUsername.trim().matches(Regex("^[a-zA-Z0-9_]{3,24}$")),
                    onClick = {
                        usernameBusy = true
                        avatarScope.launch {
                            FlixoraAuthRepository.updateUsername(context, editedUsername)
                                .onSuccess { updated ->
                                    onUsernameChanged(updated)
                                    showUsernameEditor = false
                                    Toast.makeText(context, "Username updated successfully", Toast.LENGTH_SHORT).show()
                                }
                                .onFailure { error ->
                                    Toast.makeText(context, error.message ?: "Could not update username", Toast.LENGTH_LONG).show()
                                }
                            usernameBusy = false
                        }
                    }
                ) { Text(if (usernameBusy) "Saving..." else "SAVE", color = MeGoldLight) }
            },
            dismissButton = {
                TextButton(enabled = !usernameBusy, onClick = { showUsernameEditor = false }) {
                    Text("CANCEL", color = MeMuted)
                }
            }
        )
    }

    if (showAllHistory) {
        Column(
            Modifier.fillMaxSize().background(Color(0xFF080808)).statusBarsPadding().navigationBarsPadding()
        ) {
            Box(Modifier.fillMaxWidth().height(58.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Watch History",
                    color = MeGoldLight,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "‹",
                    modifier = Modifier.align(Alignment.CenterStart).clickable { showAllHistory = false }
                        .padding(start = 16.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
                    color = MeGoldLight,
                    fontSize = 32.sp
                )
                if (history.isNotEmpty()) {
                    Text(
                        "Clear All",
                        modifier = Modifier.align(Alignment.CenterEnd).clickable { showClearHistoryDialog = true }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        color = MeGoldLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (history.isEmpty()) {
                MeEmptyPanel("Your watch history will appear here")
            } else {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(history) { record ->
                         Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenItem(record.item) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.width(76.dp).aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(9.dp)).background(MeCharcoal)
                            ) {
                                if (record.item.cover.isNotBlank()) {
                                    AsyncImage(
                                        record.item.cover,
                                        record.item.title,
                                        Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                                Box(
                                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                        .height(4.dp).background(Color(0xFF4C4C4C))
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth((record.percent.coerceIn(0, 100)) / 100f)
                                            .fillMaxHeight().background(MeGold)
                                    )
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    record.item.title,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if ((record.item.isSeries || record.item.subjectType == 2 || record.item.subjectType == 6) && record.season > 0 && record.episode > 0) {
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        "Season ${record.season} • Episode ${record.episode}",
                                        color = MeGoldLight,
                                        fontSize = 12.sp,
                                        maxLines = 1
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "${record.percent}% watched",
                                    color = MeGoldLight,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Text(
                                "×",
                                modifier = Modifier.padding(start = 8.dp).clip(CircleShape)
                                    .clickable {
                                        FlixoraWatchHistory.clear(context, record.item.id)
                                        history = FlixoraWatchHistory.all(context)
                                        Toast.makeText(context, "Removed from Watch History", Toast.LENGTH_SHORT).show()
                                    }.padding(horizontal = 10.dp, vertical = 8.dp),
                                color = MeGoldLight,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    } else {
    Column(
        Modifier.fillMaxSize().background(Color(0xFF080808)).statusBarsPadding()
            .padding(bottom = 86.dp).verticalScroll(rememberScrollState())
    ) {
        Text(
            "FLIXORA WORLD",
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 16.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            fontSize = 25.sp,
            fontWeight = FontWeight.ExtraBold,
            style = androidx.compose.ui.text.TextStyle(
                brush = Brush.linearGradient(listOf(Color(0xFFFFF1B8), MeGoldLight, MeGold, Color(0xFFB8860B)))
            )
        )

        Box(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                .aspectRatio(1080f / 600f)
                .clip(RoundedCornerShape(20.dp))
        ) {
            Image(
                painter = androidx.compose.ui.res.painterResource(id = R.drawable.me_header_background),
                contentDescription = "Me profile header background",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(
                Modifier.fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.42f))))
            )
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(84.dp).clip(CircleShape).background(Color(0xFF393126))
                            .clickable { galleryPicker.launch(arrayOf("image/*")) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarUri.isNotBlank()) {
                            AsyncImage(avatarUri, contentDescription = "Profile avatar", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else {
                            Text("👤", fontSize = 42.sp)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    if (accountMode == "signed_in") {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.Top
                        ) {
                            MeShiningUsername(username, Modifier.weight(1f))
                            Text(
                                "✎",
                                modifier = Modifier.padding(start = 5.dp, top = 1.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { editedUsername = username; showUsernameEditor = true }
                                    .padding(horizontal = 5.dp, vertical = 3.dp),
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.width(10.dp))
                    MeLogoutButton(onClick = onLogout)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF303030))
                .clickable(onClick = onConnectTv)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(Modifier.size(30.dp)) {
                val scale = size.width / 30f
                fun point(x: Float, y: Float) = Offset(x * scale, y * scale)
                val line = 2.1.dp.toPx()
                val color = MeGoldLight
                // QR scanner corner brackets
                drawLine(color, point(3f, 11f), point(3f, 3f), line, cap = StrokeCap.Round)
                drawLine(color, point(3f, 3f), point(11f, 3f), line, cap = StrokeCap.Round)
                drawLine(color, point(19f, 3f), point(27f, 3f), line, cap = StrokeCap.Round)
                drawLine(color, point(27f, 3f), point(27f, 11f), line, cap = StrokeCap.Round)
                drawLine(color, point(3f, 19f), point(3f, 27f), line, cap = StrokeCap.Round)
                drawLine(color, point(3f, 27f), point(11f, 27f), line, cap = StrokeCap.Round)
                drawLine(color, point(19f, 27f), point(27f, 27f), line, cap = StrokeCap.Round)
                drawLine(color, point(27f, 27f), point(27f, 19f), line, cap = StrokeCap.Round)
                // QR pattern in the center
                val module = 3.2f * scale
                listOf(13f to 13f, 19f to 13f, 13f to 19f, 22f to 19f, 19f to 22f).forEach { (x, y) ->
                    drawRect(color, topLeft = point(x, y), size = androidx.compose.ui.geometry.Size(module, module))
                }
            }
            Spacer(Modifier.width(13.dp))
            Text(
                "Sign in on TV",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(Modifier.height(22.dp))
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Watch History",
                color = MeGoldLight,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            if (history.isNotEmpty()) {
                Text(
                    "Clear",
                    modifier = Modifier.clickable { showClearHistoryDialog = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    color = MeGoldLight,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                "All",
                modifier = Modifier.clickable { showAllHistory = true }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                color = MeGoldLight,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (history.isEmpty()) {
            MeEmptyPanel("Your watch history will appear here")
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(history) { record ->
                    Column(Modifier.width(112.dp).clickable { onOpenItem(record.item) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(MeCharcoal)) {
                            if (record.item.cover.isNotBlank()) AsyncImage(record.item.cover, record.item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp).background(Color(0xFF4C4C4C))) {
                                Box(Modifier.fillMaxWidth(record.percent / 100f).fillMaxHeight().background(MeGold))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(record.item.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if ((record.item.isSeries || record.item.subjectType == 2 || record.item.subjectType == 6) && record.season > 0 && record.episode > 0) {
                            Text("S${record.season} • E${record.episode}", color = MeGoldLight, fontSize = 10.sp)
                        }
                        Text("${record.percent}% watched", color = MeGoldLight, fontSize = 11.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        Spacer(Modifier.height(4.dp))
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                .clip(RoundedCornerShape(13.dp)).background(MeCharcoal)
        ) {
            MeGroupedActionRow("My List", "Your saved movies and series", "bookmark", onOpenSaved)
            MeGroupDivider()
            MeGroupedActionRow("Settings", "App preferences and support", "settings", onOpenSettings)
            MeGroupDivider()
            MeGroupedActionRow(
                "Study Mode", "Turn study mode on or off", "book",
                onClick = {
                    studyMode = !studyMode
                    MePreferences.set(context, "study_mode", studyMode)
                    Toast.makeText(context, if (studyMode) "Study Mode On" else "Study Mode Off", Toast.LENGTH_SHORT).show()
                },
                trailing = {
                    Switch(
                        checked = studyMode,
                        onCheckedChange = {
                            studyMode = it
                            MePreferences.set(context, "study_mode", it)
                            Toast.makeText(context, if (it) "Study Mode On" else "Study Mode Off", Toast.LENGTH_SHORT).show()
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF161616),
                            checkedTrackColor = MeGold,
                            uncheckedThumbColor = Color.LightGray,
                            uncheckedTrackColor = Color(0xFF555555)
                        )
                    )
                }
            )
            MeGroupDivider()
            MeGroupedActionRow("Feedback", "Share your feedback with FLIXORA", "message", onFeedback)
        }
        Spacer(Modifier.height(18.dp))
    }
    }
}

@Composable
internal fun FlixoraSettingsScreen(
    onBack: () -> Unit,
    accountMode: String,
    onLogout: () -> Unit,
    onLogin: () -> Unit,
    onNotificationToggle: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var language by remember { mutableStateOf(MePreferences.language(context)) }
    var languageExpanded by remember { mutableStateOf(false) }
    var detailPage by remember { mutableStateOf<String?>(null) }
    var privacyDetail by remember { mutableStateOf<String?>(null) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showClearDownloadsDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    val appVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "Unknown"
    }
    BackHandler(enabled = detailPage != null) {
        if (privacyDetail != null) privacyDetail = null else detailPage = null
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF080808)).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = MeGoldLight, fontSize = 30.sp, modifier = Modifier.clickable { if (detailPage != null) detailPage = null else onBack() })
            Spacer(Modifier.weight(1f))
            Text(privacyDetail ?: detailPage ?: "Settings", color = MeGoldLight, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(18.dp))
        }

        if (detailPage == "About Us") {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
                MeAboutUsContent(appVersion = appVersion)
                Spacer(Modifier.height(28.dp))
            }
        } else if (detailPage == "Privacy Policy") {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
                MePrivacyPolicyContent()
                Spacer(Modifier.height(28.dp))
            }
        } else if (detailPage == "User Agreement") {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
                MeUserAgreementContent()
                Spacer(Modifier.height(28.dp))
            }
        } else if (detailPage == "Privacy Settings" && privacyDetail == null) {
            MePrivacySettingsHome { selected ->
                if (selected == "Privacy Policy" || selected == "Agreement") {
                    detailPage = if (selected == "Agreement") "User Agreement" else "Privacy Policy"
                } else {
                    privacyDetail = selected
                }
            }
        } else if (detailPage == "Privacy Settings" && privacyDetail != null) {
            MePrivacyDetailScreen(
                title = privacyDetail!!,
                onClearHistory = { showClearHistoryDialog = true },
                onClearDownloads = { showClearDownloadsDialog = true },
                onContact = { MeOpenPrivacyEmail(context) }
            )
        } else if (detailPage != null) {
            Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
                Text(detailPage!!, color = MeGoldLight, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text(
                    if (detailPage == "User Agreement") "By using FLIXORA, you agree to use the app lawfully and respect content rights and applicable terms." else "Manage the privacy choices available in FLIXORA.",
                    color = Color(0xFFCCCCCC), fontSize = 14.sp, lineHeight = 21.sp
                )
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 14.dp).verticalScroll(rememberScrollState())) {
                MeSettingsHeader("Your App and Preferences")
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(MeCharcoal)
                ) {
                    MeSettingsToggle("Notifications", "Receive app notifications", "notifications", onToggle = onNotificationToggle)
                    MeGroupDivider()
                    Row(
                        Modifier.fillMaxWidth().clickable { languageExpanded = true }.padding(horizontal = 15.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("文", color = MeGoldLight, fontSize = 21.sp)
                        Spacer(Modifier.width(13.dp))
                        Column(Modifier.weight(1f)) {
                            Text("App Language", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(language, color = MeMuted, fontSize = 11.sp)
                        }
                        Text("Change  ▾", color = MeGoldLight, fontSize = 12.sp)
                        DropdownMenu(expanded = languageExpanded, onDismissRequest = { languageExpanded = false }) {
                            listOf("English", "বাংলা", "हिन्दी", "اردو").forEach { option ->
                                DropdownMenuItem(text = { Text(option) }, onClick = {
                                    language = option
                                    MePreferences.setLanguage(context, option)
                                    languageExpanded = false
                                })
                            }
                        }
                    }
                    MeGroupDivider()
                    MeSettingsToggle("Family Mode", "Enable family-friendly experience", "family_mode")
                    MeGroupDivider()
                    MeSettingsToggle("Download in Background", "Keep downloads running in background", "background_download", true)
                    MeGroupDivider()
                    MeSettingsToggle("Auto-save Downloads", "Save completed videos to your phone's file manager", "auto_save_downloads")
                    MeGroupDivider()
                    MeSettingsAction("Privacy Settings", "Manage privacy options") { detailPage = "Privacy Settings" }
                }

                Spacer(Modifier.height(20.dp))
                MeSettingsHeader("Account")
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(MeCharcoal)
                ) {
                    if (accountMode == "signed_in") {
                        MeSettingsAction("Log Out", "Sign out of your FLIXORA account") {
                            showLogoutDialog = true
                        }
                    } else {
                        MeSettingsAction("Sign in / Create account", "Leave Guest Mode and access your account") {
                            onLogin()
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))
                MeSettingsHeader("More Info or Support")
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(MeCharcoal)
                ) {
                    MeSettingsAction("Check Updates", "Check for the latest FLIXORA version") {
                        showUpdateDialog = true
                    }
                    MeGroupDivider()
                    MeSettingsAction("About Us", "About FLIXORA") { detailPage = "About Us" }
                    MeGroupDivider()
                    MeSettingsAction("Privacy Policy", "Read our privacy policy") { detailPage = "Privacy Policy" }
                    MeGroupDivider()
                    MeSettingsAction("User Agreement", "Read the user agreement") { detailPage = "User Agreement" }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showUpdateDialog) {
        FlixoraAppUpdateDialog(onDismiss = { showUpdateDialog = false })
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Log out of FLIXORA?") },
            text = { Text("You will return to the Login screen. Your downloaded videos and watch history will remain on this device.") },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutDialog = false
                    onLogout()
                }) { Text("Log Out", color = MeGold) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("Cancel") }
            },
            containerColor = MeCharcoal,
            titleContentColor = Color.White,
            textContentColor = MeMuted
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear Watch History?") },
            text = { Text("This will remove all locally stored watch progress from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    FlixoraWatchHistory.clearAll(context)
                    showClearHistoryDialog = false
                    Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show()
                }) { Text("Clear", color = MeGold) }
            },
            dismissButton = { TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") } },
            containerColor = MeCharcoal,
            titleContentColor = Color.White,
            textContentColor = MeMuted
        )
    }
    if (showClearDownloadsDialog) {
        AlertDialog(
            onDismissRequest = { showClearDownloadsDialog = false },
            title = { Text("Delete Downloaded Content?") },
            text = { Text("All downloaded files and their download records on this device will be deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    FlixoraDownloadStore.all(context).forEach { FlixoraDownloadStore.delete(context, it.id) }
                    showClearDownloadsDialog = false
                    Toast.makeText(context, "Downloaded content deleted", Toast.LENGTH_SHORT).show()
                }) { Text("Delete", color = Color(0xFFFF8A80)) }
            },
            dismissButton = { TextButton(onClick = { showClearDownloadsDialog = false }) { Text("Cancel") } },
            containerColor = MeCharcoal,
            titleContentColor = Color.White,
            textContentColor = MeMuted
        )
    }
}

@Composable
private fun MeSettingsToggle(
    title: String,
    subtitle: String,
    key: String,
    default: Boolean = false,
    onToggle: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checked by remember(key) { mutableStateOf(MePreferences.get(context, key, default)) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = MeMuted, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = { enabled ->
                checked = enabled
                MePreferences.set(context, key, enabled)
                if (key == "notifications") onToggle?.invoke(enabled)
                if (key == "auto_save_downloads" && enabled) {
                    scope.launch(Dispatchers.IO) {
                        FlixoraDownloadStore.all(context)
                            .filter { it.status == "Completed" && File(it.filePath).exists() }
                            .forEach { FlixoraDownloadStore.saveCompleted(context, it) }
                    }
                }
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF161616),
                checkedTrackColor = MeGold,
                uncheckedThumbColor = Color.LightGray,
                uncheckedTrackColor = Color(0xFF555555)
            )
        )
    }
}

@Composable
private fun MePremiumIcon(kind: String, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "premium-icon-shine")
    val sweep by transition.animateFloat(
        initialValue = -42f,
        targetValue = 78f,
        animationSpec = infiniteRepeatable(animation = tween(2600), repeatMode = RepeatMode.Restart),
        label = "icon-sweep"
    )
    val goldBrush = Brush.linearGradient(
        colors = listOf(Color(0xFF9B7028), Color(0xFFFFE9A6), Color(0xFFD6AD45), Color(0xFFFFF7D8)),
        start = Offset(sweep, 0f), end = Offset(sweep + 42f, 42f)
    )
    Box(modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFF3A3020)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(23.dp)) {
            val w = size.width
            val h = size.height
            val sw = w * 0.075f
            val stroke = Stroke(width = sw, cap = StrokeCap.Round)
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(goldBrush, Offset(x1*w,y1*h), Offset(x2*w,y2*h), sw, cap = StrokeCap.Round)
            when (kind) {
                "bookmark" -> {
                    val p = Path().apply { moveTo(w*.27f,h*.12f); lineTo(w*.73f,h*.12f); lineTo(w*.73f,h*.88f); lineTo(w*.5f,h*.70f); lineTo(w*.27f,h*.88f); close() }
                    drawPath(p, goldBrush, style = stroke)
                }
                "settings" -> {
                    drawCircle(goldBrush, radius=w*.24f, center=Offset(w*.5f,h*.5f), style=stroke)
                    drawCircle(goldBrush, radius=w*.07f, center=Offset(w*.5f,h*.5f))
                    for (a in 0 until 8) {
                        val angle = a * (Math.PI / 4.0)
                        val x1 = (.5 + .31*kotlin.math.cos(angle)).toFloat()
                        val y1 = (.5 + .31*kotlin.math.sin(angle)).toFloat()
                        val x2 = (.5 + .43*kotlin.math.cos(angle)).toFloat()
                        val y2 = (.5 + .43*kotlin.math.sin(angle)).toFloat()
                        line(x1,y1,x2,y2)
                    }
                }
                "book" -> {
                    line(.5f,.2f,.5f,.84f); line(.5f,.25f,.22f,.16f); line(.22f,.16f,.22f,.78f); line(.22f,.78f,.5f,.86f)
                    line(.5f,.25f,.78f,.16f); line(.78f,.16f,.78f,.78f); line(.78f,.78f,.5f,.86f)
                    line(.3f,.35f,.43f,.39f); line(.3f,.49f,.43f,.53f); line(.57f,.39f,.7f,.35f); line(.57f,.53f,.7f,.49f)
                }
                "message" -> {
                    val p = Path().apply { moveTo(w*.16f,h*.2f); lineTo(w*.84f,h*.2f); lineTo(w*.84f,h*.68f); lineTo(w*.48f,h*.68f); lineTo(w*.28f,h*.86f); lineTo(w*.3f,h*.68f); lineTo(w*.16f,h*.68f); close() }
                    drawPath(p,goldBrush,style=stroke); line(.25f,.36f,.75f,.36f); line(.25f,.5f,.62f,.5f)
                }
                "shield" -> {
                    val p = Path().apply { moveTo(w*.5f,h*.08f); lineTo(w*.84f,h*.22f); lineTo(w*.8f,h*.58f); lineTo(w*.5f,h*.9f); lineTo(w*.2f,h*.58f); lineTo(w*.16f,h*.22f); close() }
                    drawPath(p,goldBrush,style=stroke); line(.32f,.48f,.45f,.61f); line(.45f,.61f,.7f,.35f)
                }
                "account" -> {
                    drawCircle(goldBrush,radius=w*.18f,center=Offset(w*.5f,h*.32f),style=stroke)
                    drawArc(goldBrush,180f,180f,false,Offset(w*.16f,h*.48f),androidx.compose.ui.geometry.Size(w*.68f,h*.48f),style=stroke)
                }
                "data" -> {
                    for (i in 0..2) {
                        val y=.22f+i*.24f
                        drawOval(goldBrush,Offset(w*.18f,h*y),androidx.compose.ui.geometry.Size(w*.64f,h*.22f),style=stroke)
                        if(i<2) { line(.18f,y+.1f,.18f,y+.24f); line(.82f,y+.1f,.82f,y+.24f) }
                    }
                }
                "history" -> {
                    drawCircle(goldBrush,radius=w*.37f,center=Offset(w*.5f,h*.5f),style=stroke)
                    line(.5f,.27f,.5f,.52f); line(.5f,.52f,.68f,.62f)
                }
                "download" -> {
                    line(.5f,.12f,.5f,.62f); line(.31f,.45f,.5f,.64f); line(.5f,.64f,.69f,.45f)
                    line(.2f,.76f,.2f,.88f); line(.2f,.88f,.8f,.88f); line(.8f,.88f,.8f,.76f)
                }
                "delete" -> {
                    line(.25f,.28f,.75f,.28f); line(.38f,.2f,.62f,.2f); line(.32f,.34f,.36f,.84f); line(.68f,.34f,.64f,.84f)
                    line(.36f,.84f,.64f,.84f); line(.44f,.4f,.45f,.72f); line(.56f,.4f,.55f,.72f)
                }
                "policy" -> {
                    val p = Path().apply { moveTo(w*.25f,h*.1f); lineTo(w*.62f,h*.1f); lineTo(w*.78f,h*.27f); lineTo(w*.78f,h*.9f); lineTo(w*.25f,h*.9f); close() }
                    drawPath(p,goldBrush,style=stroke); line(.62f,.1f,.62f,.28f); line(.62f,.28f,.78f,.28f)
                    line(.36f,.48f,.66f,.48f); line(.36f,.62f,.66f,.62f); line(.36f,.76f,.6f,.76f)
                }
                "mail" -> {
                    val p = Path().apply { moveTo(w*.12f,h*.24f); lineTo(w*.88f,h*.24f); lineTo(w*.88f,h*.76f); lineTo(w*.12f,h*.76f); close() }
                    drawPath(p,goldBrush,style=stroke); line(.14f,.28f,.5f,.56f); line(.5f,.56f,.86f,.28f)
                }
            }
        }
    }
}

@Composable
private fun MePrivacySettingsHome(onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Privacy & Security", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.width(8.dp))
            Text("✓", color = Color(0xFF42D982), fontSize = 20.sp, fontWeight = FontWeight.Black)
        }
        Text("Manage your privacy and account preferences", color = MeMuted, fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MeCharcoal)) {
            MePrivacyOptionRow("Account Privacy","Manage your account information","account") { onOpen("Account Privacy") }
            MeGroupDivider()
            MePrivacyOptionRow("Data Collection","Learn how your data is used","data") { onOpen("Data Collection") }
            MeGroupDivider()
            MePrivacyOptionRow("Watch History","Manage your viewing activity","history") { onOpen("Watch History") }
            MeGroupDivider()
            MePrivacyOptionRow("Download Privacy","Manage downloaded content information","download") { onOpen("Download Privacy") }
            MeGroupDivider()
            MePrivacyOptionRow("Delete Account","Permanently delete your account and associated data","delete") { onOpen("Delete Account") }
            MeGroupDivider()
            MePrivacyOptionRow("Privacy Policy","Read our Privacy Policy","policy") { onOpen("Privacy Policy") }
            MeGroupDivider()
            MePrivacyOptionRow("Agreement","Read our Terms & Conditions","policy") { onOpen("Agreement") }
            MeGroupDivider()
            MePrivacyOptionRow("Contact Privacy Support","flixora.verify@gmail.com","mail") { onOpen("Contact Privacy Support") }
        }
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
private fun MePrivacyOptionRow(title: String, subtitle: String, icon: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=onClick).padding(horizontal=14.dp,vertical=13.dp), verticalAlignment=Alignment.CenterVertically) {
        MePremiumIcon(icon, Modifier.size(36.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title,color=Color.White,fontSize=14.sp,fontWeight=FontWeight.SemiBold)
            Text(subtitle,color=MeMuted,fontSize=11.sp,lineHeight=15.sp)
        }
        Text("›",color=MeGoldLight,fontSize=23.sp)
    }
}

private fun MeOpenPrivacyEmail(context: Context) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:flixora.verify@gmail.com")))
    }.onFailure {
        Toast.makeText(context,"No email app found",Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun MePrivacyDetailScreen(
    title: String,
    onClearHistory: () -> Unit,
    onClearDownloads: () -> Unit,
    onContact: () -> Unit
) {
    val context = LocalContext.current
    val downloads = remember { FlixoraDownloadStore.all(context) }
    val history = remember { FlixoraWatchHistory.all(context) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=12.dp)) {
        when(title) {
            "Account Privacy" -> {
                MeAboutSectionHeader("ACCOUNT PRIVACY")
                MeAboutBody("Your FLIXORA profile avatar and app preferences are stored locally on this device. The current app build does not have an active account sign-in or account deletion service connected.")
                Spacer(Modifier.height(14.dp))
                MeAboutInfoRow("Account access","Guest / local profile")
                MeAboutInfoRow("Profile image",if(MePreferences.avatar(context).isBlank()) "Not set" else "Saved on this device")
                Spacer(Modifier.height(10.dp))
                MePrivacyOptionRow("Contact support","Request account assistance","mail",onContact)
            }
            "Data Collection" -> {
                MeAboutSectionHeader("DATA COLLECTION")
                MeAboutBody("FLIXORA uses limited information needed to operate app features. In this build, the following information is stored locally on your device:")
                listOf("Watch progress and viewing history, so you can resume playback.","Saved movie identifiers and details for My List.","App preferences such as language, Study Mode and download options.","Download records and local file paths needed to manage downloaded videos.","Your selected profile avatar location, if you choose an image.").forEach { MePrivacyBullet(it) }
                Spacer(Modifier.height(10.dp))
                MeAboutBody("The current app build does not connect these settings to a remote account privacy dashboard.")
            }
            "Watch History" -> {
                MeAboutSectionHeader("WATCH HISTORY")
                MeAboutBody("Your viewing activity is stored on this device to support Resume Watching and Watch History.")
                MeAboutInfoRow("Saved entries",history.size.toString())
                Spacer(Modifier.height(14.dp))
                Button(onClick=onClearHistory,colors=ButtonDefaults.buttonColors(containerColor=MeGold,contentColor=Color.Black),modifier=Modifier.fillMaxWidth()) { Text("Clear Watch History") }
            }
            "Download Privacy" -> {
                MeAboutSectionHeader("DOWNLOAD PRIVACY")
                MeAboutBody("Download information is stored locally so FLIXORA can track progress, manage files and play completed downloads offline.")
                MeAboutInfoRow("Download records",downloads.size.toString())
                Spacer(Modifier.height(12.dp))
                MeSettingsToggle("Auto-save Downloads","Save completed videos to your phone's file manager","auto_save_downloads")
                Spacer(Modifier.height(12.dp))
                Button(onClick=onClearDownloads,colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF8B3434),contentColor=Color.White),modifier=Modifier.fillMaxWidth()) { Text("Delete Downloaded Content") }
            }
            "Delete Account" -> {
                MeAboutSectionHeader("DELETE ACCOUNT")
                MeAboutBody("The current FLIXORA build uses a local guest profile and does not have a connected account registration or remote account deletion service. No remote account can be deleted from this screen at this time.")
                Spacer(Modifier.height(12.dp))
                MeAboutBody("For account or personal-data deletion requests, contact the FLIXORA support team using the official email below.")
                Spacer(Modifier.height(12.dp))
                MePrivacyOptionRow("Contact Privacy Support","flixora.verify@gmail.com","mail",onContact)
            }
            "Contact Privacy Support" -> {
                MeAboutSectionHeader("CONTACT PRIVACY SUPPORT")
                MeAboutBody("For privacy questions, data requests or account assistance, email the FLIXORA support team.")
                Spacer(Modifier.height(12.dp))
                MePrivacyOptionRow("Email FLIXORA","flixora.verify@gmail.com","mail",onContact)
            }
        }
    }
}

@Composable
private fun MeSettingsHeader(title: String) {
    Text(title, modifier = Modifier.padding(top = 8.dp, bottom = 9.dp), color = MeGoldLight, fontSize = 16.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun MeSettingsAction(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = MeMuted, fontSize = 11.sp)
        }
        Text("›", color = MeGoldLight, fontSize = 24.sp)
    }
}

@Composable
private fun MePrivacyPolicyContent() {
    val context = LocalContext.current
    Text("FLIXORA – Privacy Policy", color = MeGoldLight, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 29.sp)
    Spacer(Modifier.height(16.dp))
    MeAboutBody("Welcome to FLIXORA!\n\nAt FLIXORA, your privacy is important to us. We are committed to protecting your personal information and providing you with a safe, secure, and enjoyable entertainment experience.\n\nThis Privacy Policy explains how FLIXORA collects, uses, stores, and protects information when you use our application and services.\n\nBy using FLIXORA, you agree to the terms described in this Privacy Policy.")

    Spacer(Modifier.height(20.dp))
    MeAboutSectionHeader("1. INFORMATION WE COLLECT")
    MeAboutBody("FLIXORA may collect limited information necessary to provide and improve its services. Depending on how you use the application, this may include:")
    MePrivacyBullet("Account Information", "If you register using your Google account, we may receive basic account information such as your email address and account identifier.")
    MePrivacyBullet("Guest Account", "You can access supported features using a Guest Account without registering with an email address.")
    MePrivacyBullet("Device Information", "Basic technical information, such as device type, operating system, and app version, may be processed for compatibility and troubleshooting.")
    MePrivacyBullet("Usage Information", "Certain app activity, such as playback progress or account synchronization information, may be processed to provide features like Resume Watching and Android–TV Login Sync.")
    MeAboutBody("We do not intend to collect unnecessary personal information.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("2. HOW WE USE YOUR INFORMATION")
    MeAboutBody("Information may be used for the following purposes:")
    listOf("To provide and maintain FLIXORA services.","To manage user accounts and login synchronization.","To improve video playback and application performance.","To provide features such as Resume Watching.","To troubleshoot bugs and technical issues.","To improve user experience and application stability.","To provide important service-related notifications.").forEach { MePrivacyBullet(it) }

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("3. ACCOUNT & LOGIN")
    MeAboutBody("FLIXORA supports different ways to access the application, including Google Sign-In and Guest Account access.\n\nIf you choose Google Sign-In, certain account information may be processed to authenticate your account and provide account-related features.\n\nIf you use a Guest Account, you may access supported features without providing Google account information.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("4. VIDEO DOWNLOADS & STORAGE")
    MeAboutBody("FLIXORA provides video downloading functionality where supported.\n\nUsers may have the option to control whether downloaded videos are automatically handled by the device's file manager.\n\nAny storage or file access required for downloading is limited to providing the relevant functionality.\n\nFLIXORA does not claim ownership of files stored on your personal device.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("5. PERMISSIONS")
    MeAboutBody("FLIXORA aims to request only the permissions necessary for its functionality.\n\nIf notification permission is requested, it is used to deliver relevant app notifications.\n\nWe do not intentionally request unnecessary device permissions.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("6. THIRD-PARTY SERVICES & CONTENT")
    MeAboutBody("FLIXORA may use third-party services, content providers, or external platforms to provide certain features and content.\n\nThese third-party services may have their own privacy policies and terms of service.\n\nFLIXORA does not control the privacy practices of external websites or services. We encourage users to review their respective privacy policies when accessing them.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("7. DATA SECURITY")
    MeAboutBody("We take reasonable measures to protect information against unauthorized access, alteration, disclosure, or destruction.\n\nHowever, no internet-based service or electronic storage system can guarantee absolute security.\n\nWe continuously aim to improve the security and reliability of our services.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("8. DATA RETENTION & DELETION")
    MeAboutBody("We retain information only for as long as necessary to provide our services or fulfill legitimate operational requirements.\n\nUsers may contact our support team to request assistance regarding their account information or applicable data deletion requests.\n\nCertain information may need to be retained where required by applicable laws.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("9. CHILDREN'S PRIVACY")
    MeAboutBody("FLIXORA is not intentionally designed to collect personal information from children without appropriate authorization.\n\nIf we become aware that personal information has been collected from a child without appropriate consent, we will take reasonable steps to address the situation.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("10. CHANGES TO THIS PRIVACY POLICY")
    MeAboutBody("We may update this Privacy Policy from time to time to reflect changes in our application, services, or legal requirements.\n\nAny updates will be published on this page with a revised Last Updated date.\n\nWe encourage users to review this page periodically.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("11. CONTACT US")
    MeAboutBody("If you have any questions, concerns, or requests regarding this Privacy Policy or your personal information, please contact the FLIXORA support team.")
    Spacer(Modifier.height(10.dp))
    MeAboutInfoRow("App Name", "FLIXORA")
    Row(Modifier.fillMaxWidth().clickable {
        runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:flixora.verify@gmail.com"))) }
    }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Email", color = MeMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("flixora.verify@gmail.com", color = MeGoldLight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
    Row(Modifier.fillMaxWidth().clickable {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://flixora-web-site.vercel.app/"))) }
    }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Website", color = MeMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("flixora-web-site.vercel.app", color = MeGoldLight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }

    Spacer(Modifier.height(20.dp))
    MeAboutBody("Thank you for choosing FLIXORA! ❤️\n\nYour privacy matters to us. We are continuously working to make your entertainment experience better, safer, and more enjoyable.")
    Spacer(Modifier.height(10.dp))
    Text("Team FLIXORA", color = MeGoldLight, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
}

@Composable
private fun MeUserAgreementContent() {
    val context = LocalContext.current
    Text("FLIXORA – USER AGREEMENT", color = MeGoldLight, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 29.sp)
    Spacer(Modifier.height(6.dp))
    Text("Terms & Conditions", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(5.dp))
    Text("Last Updated: December 4, 2026", color = MeMuted, fontSize = 11.sp)
    Spacer(Modifier.height(18.dp))
    MeAboutBody("Welcome to FLIXORA!\n\nThank you for choosing FLIXORA. These Terms & Conditions govern your access to and use of the FLIXORA application, website, and related services.\n\nBy downloading, installing, accessing, or using FLIXORA, you acknowledge that you have read, understood, and agreed to these Terms & Conditions.\n\nIf you do not agree with any part of these terms, please discontinue using our services.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("1. ABOUT FLIXORA")
    MeAboutBody("FLIXORA is an entertainment application designed to provide users with access to movies, web series, dramas, anime, TV shows, and other entertainment-related content.\n\nOur goal is to provide a convenient and enjoyable entertainment experience across supported Android devices and Android TV platforms.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("2. ACCEPTANCE OF TERMS")
    MeAboutBody("By using FLIXORA, you agree to:")
    listOf("Use the application responsibly and lawfully.","Follow all applicable laws and regulations.","Respect intellectual property rights.","Avoid activities that may negatively affect the application or other users.","Comply with these Terms & Conditions.").forEach { MePrivacyBullet(it) }

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("3. USER ACCOUNTS")
    MeAboutBody("FLIXORA provides different account access options, including Google Sign-In and Guest Account access.\n\nUsers are responsible for maintaining the security of their accounts and any activity performed through them.\n\nUsers must not attempt to access another person's account without authorization.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("4. APPLICATION USAGE")
    MeAboutBody("Users are permitted to use FLIXORA for personal entertainment purposes.\n\nYou agree not to:")
    listOf("Reverse engineer, modify, or attempt to exploit the application.","Distribute modified or unauthorized versions of FLIXORA.","Attempt to disrupt, damage, or interfere with our services.","Use automated tools to abuse or misuse application functionality.","Engage in any illegal activities through the application.").forEach { MePrivacyBullet(it) }

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("5. CONTENT & COPYRIGHT")
    MeAboutBody("FLIXORA respects the intellectual property rights of content creators, production companies, and copyright holders.\n\nAll trademarks, logos, copyrighted materials, and other intellectual property belong to their respective owners.\n\nFLIXORA does not claim ownership of third-party content unless explicitly stated.\n\nWhere applicable, content availability may depend on third-party sources and services.\n\nUsers must respect the rights and applicable usage restrictions associated with all content.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("6. VIDEO DOWNLOADING")
    MeAboutBody("FLIXORA may provide downloading functionality for supported content.\n\nUsers are responsible for ensuring that their use of downloaded content complies with applicable copyright laws and content licensing restrictions.\n\nDownloading, copying, redistributing, or commercially exploiting copyrighted content without proper authorization is prohibited.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("7. THIRD-PARTY SERVICES")
    MeAboutBody("FLIXORA may integrate or provide access to third-party services, websites, or content providers.\n\nWe are not responsible for the availability, accuracy, policies, or practices of external services.\n\nUsers access third-party services at their own discretion and are encouraged to review their respective terms and policies.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("8. APPLICATION UPDATES")
    MeAboutBody("We may periodically release updates to improve:")
    listOf("Application performance and stability.","Video playback quality.","Security and reliability.","Existing features and functionality.","Overall user experience.").forEach { MePrivacyBullet(it) }
    MeAboutBody("We reserve the right to modify, add, or discontinue certain features when necessary.\n\nUsers are encouraged to use the latest available version of FLIXORA.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("9. SERVICE AVAILABILITY")
    MeAboutBody("We aim to provide a smooth and reliable experience. However, uninterrupted service cannot be guaranteed.\n\nTemporary interruptions may occur due to:")
    listOf("Server maintenance.","Technical issues.","Internet or network connectivity problems.","Third-party service interruptions.","Application updates or other operational requirements.").forEach { MePrivacyBullet(it) }
    MeAboutBody("We will make reasonable efforts to resolve technical issues and maintain service quality.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("10. USER RESPONSIBILITIES")
    MeAboutBody("Users are responsible for:")
    listOf("Using FLIXORA in accordance with applicable laws.","Maintaining the confidentiality of their account credentials.","Avoiding unauthorized distribution or commercial use of content.","Not attempting to compromise application security.","Respecting the rights of other users and content owners.").forEach { MePrivacyBullet(it) }

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("11. LIMITATION OF LIABILITY")
    MeAboutBody("FLIXORA is provided on an \"AS IS\" and \"AS AVAILABLE\" basis.\n\nTo the extent permitted by applicable law, FLIXORA and its team shall not be liable for indirect damages, losses, or interruptions resulting from:")
    listOf("Third-party services or content.","Internet or network failures.","Temporary service unavailability.","Unauthorized use of user accounts.","User misuse of the application.").forEach { MePrivacyBullet(it) }
    MeAboutBody("Nothing in these terms excludes liability that cannot legally be excluded under applicable law.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("12. SUSPENSION OR TERMINATION")
    MeAboutBody("We reserve the right to restrict, suspend, or terminate access to FLIXORA if a user:")
    listOf("Violates these Terms & Conditions.","Engages in abusive or fraudulent activities.","Attempts to damage or exploit the application.","Uses the service for unlawful purposes.").forEach { MePrivacyBullet(it) }
    MeAboutBody("Where appropriate, we may take action without prior notice.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("13. CHANGES TO THIS AGREEMENT")
    MeAboutBody("We reserve the right to update or modify these Terms & Conditions at any time.\n\nUpdated terms will be published through our official website or application.\n\nContinued use of FLIXORA after changes become effective indicates acceptance of the updated terms, to the extent permitted by applicable law.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("14. GOVERNING LAW")
    MeAboutBody("These Terms & Conditions shall be interpreted in accordance with applicable laws and regulations.\n\nAny disputes arising from the use of FLIXORA shall be handled in accordance with applicable legal requirements.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("15. CONTACT INFORMATION")
    MeAboutBody("For any questions, feedback, complaints, copyright concerns, or other inquiries regarding FLIXORA or these Terms & Conditions, please contact our official support team.")
    Spacer(Modifier.height(10.dp))
    MeAboutInfoRow("Application Name", "FLIXORA")
    Row(Modifier.fillMaxWidth().clickable {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://flixora-web-site.vercel.app/"))) }
    }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Official Website", color = MeMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("flixora-web-site.vercel.app", color = MeGoldLight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
    Row(Modifier.fillMaxWidth().clickable {
        runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:flixora.verify@gmail.com"))) }
    }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Official Email", color = MeMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text("flixora.verify@gmail.com", color = MeGoldLight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
    MeAboutBody("We value your feedback and are always happy to hear from our users. We will make reasonable efforts to respond to inquiries and address concerns.")

    Spacer(Modifier.height(20.dp))
    MeAboutSectionHeader("THANK YOU FOR CHOOSING FLIXORA! ❤️")
    MeAboutBody("We appreciate your trust, love, and continued support.\n\nOur mission is to make entertainment more accessible, convenient, and enjoyable for everyone.\n\nWe are continuously working to improve FLIXORA and provide our users with a better entertainment experience.")
    Spacer(Modifier.height(12.dp))
    Text("Stay Connected. Stay Entertained.", color = MeGoldLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text("Team FLIXORA", color = MeGoldLight, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
}

@Composable
private fun MePrivacyBullet(title: String, description: String? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 9.dp), verticalAlignment = Alignment.Top) {
        Text("•", color = MeGoldLight, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            if (description == null) {
                MeAboutBody(title)
            } else {
                Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                MeAboutBody(description)
            }
        }
    }
}

@Composable
private fun MeAboutUsContent(appVersion: String) {
    Text(
        "Your World of Entertainment",
        color = MeGoldLight,
        fontSize = 23.sp,
        fontWeight = FontWeight.ExtraBold,
        lineHeight = 29.sp
    )
    Spacer(Modifier.height(7.dp))
    Text(
        "Discover what FLIXORA is, what it offers and the vision behind it.",
        color = MeMuted,
        fontSize = 13.sp,
        lineHeight = 19.sp
    )
    Spacer(Modifier.height(22.dp))

    MeAboutSectionHeader("ABOUT FLIXORA")
    MeAboutBody(
        "Your World of Entertainment\n\nWelcome to FLIXORA — a modern entertainment platform designed to bring movies, discovery and community together in one place. FLIXORA aims to provide users with a smooth, convenient and enjoyable entertainment experience through a clean interface, organized movie collections and easy-to-use features. Whether you want to discover something new, explore movie details, save your favorites or connect with other movie lovers, FLIXORA is designed to make your experience simple and enjoyable."
    )

    Spacer(Modifier.height(20.dp))
    MeAboutSectionHeader("WHAT FLIXORA OFFERS")
    val offers = listOf(
        "Explore Movies" to "Discover movies from different genres and categories. Explore a growing collection of entertainment content in one place.",
        "Detailed Movie Information" to "Explore movie posters, backdrops, ratings, release dates, descriptions and other available details to help you choose what to watch.",
        "Personalized Experience" to "Enjoy a modern, user-friendly interface designed to make browsing and exploring content easier.",
        "Community" to "Connect with other FLIXORA members, share your thoughts, create posts and take part in entertainment discussions.",
        "Private Messaging" to "Communicate privately with other community members through the messaging feature.",
        "Saved Movies" to "Keep your favorite movies saved so you can easily find them again.",
        "Continuous Improvements" to "We continuously aim to improve the platform with better performance, useful features and an enhanced user experience."
    )
    offers.forEachIndexed { index, offer ->
        MeAboutNumberedItem(index + 1, offer.first, offer.second)
    }

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("OUR MISSION")
    MeAboutBody("Our mission is to make entertainment discovery easier and more enjoyable by bringing movie exploration, personal collections and community interaction together in one platform.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("OUR VISION")
    MeAboutBody("Our vision is to grow FLIXORA into a modern, user-focused entertainment platform that values simplicity, innovation, reliability and user experience.\n\nWe believe entertainment is better when discovery and connection come together.")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("APP INFORMATION")
    MeAboutInfoRow("Application Name", "FLIXORA")
    MeAboutInfoRow("Version", appVersion)
    MeAboutInfoRow("Platform", "Android")
    MeAboutInfoRow("Application Type", "Entertainment")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("DEVELOPER INFORMATION")
    MeAboutBody("Developed & Maintained By")
    Spacer(Modifier.height(8.dp))
    MeShiningDeveloperName()
    Spacer(Modifier.height(7.dp))
    MeAboutBody("Founder & Developer of FLIXORA")

    Spacer(Modifier.height(18.dp))
    MeAboutSectionHeader("COMMUNITY & PROMOTION TEAM")
    MeAboutBody("Sakib Shorno\nMubin Dewan")

    Spacer(Modifier.height(18.dp))
    MeAboutBody("Thank you for being a part of FLIXORA. Your support motivates us to keep improving and building a better entertainment experience.")
    Spacer(Modifier.height(16.dp))
    Text("FLIXORA", color = MeGoldLight, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
    Text("Entertainment Beyond Boundaries.", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    Text("© FLIXORA. All Rights Reserved.", color = MeMuted, fontSize = 11.sp)
    Spacer(Modifier.height(8.dp))
    Text("FLIXORA  •  Entertainment Beyond Boundaries.", color = MeGoldLight, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun MeAboutSectionHeader(title: String) {
    Text(
        title,
        style = androidx.compose.ui.text.TextStyle(
            brush = Brush.linearGradient(
                listOf(Color(0xFFFFF4C7), Color(0xFFFFD76A), MeGold, Color(0xFFB8860B))
            ),
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            shadow = androidx.compose.ui.graphics.Shadow(color = Color(0x99D6AD45), blurRadius = 8f)
        )
    )
    Spacer(Modifier.height(9.dp))
}

@Composable
private fun MeAboutBody(text: String) {
    Text(text, color = Color(0xFFCCCCCC), fontSize = 13.sp, lineHeight = 20.sp)
}

@Composable
private fun MeAboutNumberedItem(number: Int, title: String, description: String) {
    Row(Modifier.fillMaxWidth().padding(bottom = 11.dp), verticalAlignment = Alignment.Top) {
        Text("$number.", color = MeGoldLight, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(3.dp))
            MeAboutBody(description)
        }
    }
}

@Composable
private fun MeAboutInfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MeMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MeShiningDeveloperName() {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition()
    val shine by transition.animateFloat(
        initialValue = 0f,
        targetValue = 620f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(2400),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart
        )
    )
    Text(
        "MD : SHOHANUR ISLAM SHRABON",
        style = androidx.compose.ui.text.TextStyle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFFFF7D6), Color(0xFFFFD34E), Color(0xFFFFFFFF), MeGold, Color(0xFFFFF0B0)),
                start = androidx.compose.ui.geometry.Offset(shine, 0f),
                end = androidx.compose.ui.geometry.Offset(shine + 260f, 0f)
            ),
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            shadow = androidx.compose.ui.graphics.Shadow(color = Color(0xCCD6AD45), blurRadius = 12f)
        )
    )
}
@Composable
private fun MeSectionHeading(title: String) {
    Text(title, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), color = MeGoldLight, fontSize = 17.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun MeEmptyPanel(message: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(RoundedCornerShape(12.dp)).background(MeCharcoal).padding(18.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MeMuted, fontSize = 12.sp)
    }
}

@Composable
private fun MeShiningUsername(username: String, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "profile-username-shine")
    val shine by transition.animateFloat(
        initialValue = -220f,
        targetValue = 520f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600),
            repeatMode = RepeatMode.Restart
        ),
        label = "profile-username-shine-offset"
    )
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            username.ifBlank { "Account" },
            modifier = Modifier.weight(1f).padding(horizontal = 2.dp, vertical = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = androidx.compose.ui.text.TextStyle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFFFF4C7),
                        Color(0xFFFFD34E),
                        Color.White,
                        MeGold,
                        Color(0xFFFFF0B0)
                    ),
                    start = Offset(shine, 0f),
                    end = Offset(shine + 190f, 55f)
                ),
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                shadow = androidx.compose.ui.graphics.Shadow(
                    color = Color(0xCCD6AD45),
                    blurRadius = 10f
                )
            )
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "✦",
            color = MeGoldLight,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
private fun MeLogoutButton(onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF8A6422), Color(0xFFFFE7A0), Color(0xFFD6AD45))
                )
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "LOGOUT",
            color = Color(0xFF17120A),
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
private fun MeGroupDivider() {
    Box(
        Modifier.fillMaxWidth().padding(start = 48.dp, end = 14.dp)
            .height(1.dp).background(Color(0xFF484848))
    )
}

@Composable
private fun MeGroupedActionRow(
    title: String,
    subtitle: String,
    icon: String,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {
        Text("›", color = MeGoldLight, fontSize = 23.sp)
    }
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MePremiumIcon(icon, Modifier.size(34.dp))
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = MeMuted, fontSize = 11.sp)
        }
        trailing()
    }
}

@Composable
private fun MeActionRow(title: String, subtitle: String, icon: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(RoundedCornerShape(13.dp)).background(MeCharcoal).clickable(onClick = onClick).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(when (icon) { "bookmark" -> "▣"; "settings" -> "⚙"; "book" -> "▤"; else -> "✉" }, color = MeGoldLight, fontSize = 21.sp)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = MeMuted, fontSize = 11.sp)
        }
        Text("›", color = MeGoldLight, fontSize = 23.sp)
    }
}

@Composable
private fun MeSmallAction(text: String, onClick: () -> Unit, gold: Boolean = false) {
    Text(text, modifier = Modifier.clip(RoundedCornerShape(18.dp))
        .background(if (gold) MeGold else Color(0xFF343434))
        .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        color = if (gold) Color(0xFF111111) else MeGoldLight, fontSize = 11.sp, fontWeight = FontWeight.Bold)
}
