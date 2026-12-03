package com.example.flixora20

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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

private val MeGold = Color(0xFFD6AD45)
private val MeGoldLight = Color(0xFFFFE7A0)
private val MeCharcoal = Color(0xFF252525)
private val MeMuted = Color(0xFFAAAAAA)

internal data class FlixoraWatchRecord(
    val item: FlixoraMediaItem,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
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
                        releaseDate = o.optString("releaseDate")
                    )
                    add(FlixoraWatchRecord(item, o.optLong("position"), o.optLong("duration"), o.optLong("updated")))
                }
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    @Synchronized fun update(context: Context, item: FlixoraMediaItem, positionMs: Long, durationMs: Long) {
        if (positionMs <= 0L || durationMs <= 0L) return
        val records = all(context).filterNot { it.item.id == item.id }.toMutableList()
        records.add(0, FlixoraWatchRecord(item, positionMs.coerceAtMost(durationMs), durationMs, System.currentTimeMillis()))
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
                .put("releaseDate", media.releaseDate).put("position", record.positionMs)
                .put("duration", record.durationMs).put("updated", record.updatedAt))
        }
        context.getSharedPreferences(PREFS, 0).edit().putString(KEY, array.toString()).apply()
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
                .put("releaseDate", m.releaseDate).put("position", record.positionMs)
                .put("duration", record.durationMs).put("updated", record.updatedAt))
        }
        context.getSharedPreferences(PREFS, 0).edit().putString(KEY, array.toString()).apply()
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
    onLogin: () -> Unit
) {
    val context = LocalContext.current
    var avatarUri by remember { mutableStateOf(MePreferences.avatar(context)) }
    var studyMode by remember { mutableStateOf(MePreferences.get(context, "study_mode")) }
    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            avatarUri = uri.toString()
            MePreferences.setAvatar(context, avatarUri)
        }
    }
    var history by remember { mutableStateOf(FlixoraWatchHistory.all(context)) }
    LaunchedEffect(Unit) { history = FlixoraWatchHistory.all(context) }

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

        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).clip(RoundedCornerShape(20.dp))) {
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF4A3B20), Color(0xFF171717), Color(0xFF242424)))).padding(16.dp)) {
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
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("Visitor", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    MeLoginButton(onClick = onLogin)
                }
                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF171717))
                        .padding(13.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Text("HOLLYWOOD  •  BOLLYWOOD  •  KOREAN  •  ANIME  •  DRAMA",
                        color = Color(0xFFFFE5A0), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(108.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF725323), Color(0xFF34302A), Color(0xFF171717))))
                .clickable { Toast.makeText(context, "Rewards Center — Coming Soon", Toast.LENGTH_SHORT).show() }
                .padding(16.dp)
        ) {
            Text("✦", modifier = Modifier.align(Alignment.CenterEnd), color = Color.White.copy(alpha = 0.12f), fontSize = 72.sp)
            Column(Modifier.align(Alignment.CenterStart)) {
                Text("Rewards Center", color = MeGoldLight, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Coming Soon", color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(22.dp))
        MeSectionHeading("Watch History")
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

@Composable
internal fun FlixoraSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var language by remember { mutableStateOf(MePreferences.language(context)) }
    var languageExpanded by remember { mutableStateOf(false) }
    var detailPage by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = detailPage != null) { detailPage = null }

    Column(Modifier.fillMaxSize().background(Color(0xFF080808)).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = MeGoldLight, fontSize = 30.sp, modifier = Modifier.clickable { if (detailPage != null) detailPage = null else onBack() })
            Spacer(Modifier.weight(1f))
            Text(detailPage ?: "Settings", color = MeGoldLight, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(18.dp))
        }
        if (detailPage != null) {
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Text(detailPage!!, color = MeGoldLight, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text(
                    when (detailPage) {
                        "About Us" -> "FLIXORA is your entertainment destination for movies, series, anime and dramas."
                        "Privacy Policy" -> "FLIXORA respects your privacy. Account and app data are handled according to the privacy practices published by FLIXORA."
                        "User Agreement" -> "By using FLIXORA, you agree to use the app lawfully and respect content rights and applicable terms."
                        else -> "Manage the privacy choices available in FLIXORA."
                    },
                    color = Color(0xFFCCCCCC), fontSize = 14.sp, lineHeight = 21.sp
                )
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 14.dp).verticalScroll(rememberScrollState())) {
                MeSettingsHeader("Your App and Preferences")
                MeSettingsToggle("Notifications", "Receive app notifications", "notifications")
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(MeCharcoal).clickable { languageExpanded = true }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("App Language", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(language, color = MeMuted, fontSize = 11.sp)
                    }
                    Text("Change  ▾", color = MeGoldLight, fontSize = 12.sp)
                    DropdownMenu(expanded = languageExpanded, onDismissRequest = { languageExpanded = false }) {
                        listOf("English", "বাংলা", "हिन्दी", "اردو").forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = { language = option; MePreferences.setLanguage(context, option); languageExpanded = false })
                        }
                    }
                }
                MeSettingsToggle("Family Mode", "Enable family-friendly experience", "family_mode")
                MeSettingsToggle("Download in Background", "Keep downloads running in background", "background_download", true)
                MeSettingsToggle("Auto-save Downloads", "Save completed videos to your phone's file manager", "auto_save_downloads")
                MeSettingsAction("Privacy Settings", "Manage privacy options") { detailPage = "Privacy Settings" }

                Spacer(Modifier.height(18.dp))
                MeSettingsHeader("More Info or Support")
                MeSettingsAction("Check Updates", "Check for the latest FLIXORA version") {
                    Toast.makeText(context, "You're using the installed version. Update check will connect to releases.", Toast.LENGTH_LONG).show()
                }
                MeSettingsAction("About Us", "About FLIXORA") { detailPage = "About Us" }
                MeSettingsAction("Privacy Policy", "Read our privacy policy") { detailPage = "Privacy Policy" }
                MeSettingsAction("User Agreement", "Read the user agreement") { detailPage = "User Agreement" }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun MeSettingsToggle(title: String, subtitle: String, key: String, default: Boolean = false) {
    val context = LocalContext.current
    var checked by remember(key) { mutableStateOf(MePreferences.get(context, key, default)) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(MeCharcoal).padding(horizontal = 15.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = MeMuted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = { checked = it; MePreferences.set(context, key, it) }, colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF161616), checkedTrackColor = MeGold, uncheckedThumbColor = Color.LightGray, uncheckedTrackColor = Color(0xFF555555)))
    }
}

@Composable
private fun MeSettingsHeader(title: String) {
    Text(title, modifier = Modifier.padding(top = 8.dp, bottom = 9.dp), color = MeGoldLight, fontSize = 16.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun MeSettingsAction(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(MeCharcoal).clickable(onClick = onClick).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = MeMuted, fontSize = 11.sp)
        }
        Text("›", color = MeGoldLight, fontSize = 24.sp)
    }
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
private fun MeLoginButton(onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(6.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFFFFE7A0), Color(0xFFD6AD45), Color(0xFFFFD76A))))
            .clickable(onClick = onClick)
            .padding(horizontal = 17.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text("LOGIN", color = Color(0xFF17120A), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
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
        Text(
            when (icon) { "bookmark" -> "▣"; "settings" -> "⚙"; "book" -> "▤"; else -> "✉" },
            color = MeGoldLight, fontSize = 21.sp
        )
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
