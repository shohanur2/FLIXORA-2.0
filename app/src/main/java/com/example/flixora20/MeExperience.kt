package com.example.flixora20

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloat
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
                    Spacer(Modifier.weight(1f))
                    MeLoginButton(onClick = onLogin)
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
    val appVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "Unknown"
    }
    BackHandler(enabled = detailPage != null) { detailPage = null }

    Column(Modifier.fillMaxSize().background(Color(0xFF080808)).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = MeGoldLight, fontSize = 30.sp, modifier = Modifier.clickable { if (detailPage != null) detailPage = null else onBack() })
            Spacer(Modifier.weight(1f))
            Text(detailPage ?: "Settings", color = MeGoldLight, fontSize = 21.sp, fontWeight = FontWeight.Bold)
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
                    MeSettingsToggle("Notifications", "Receive app notifications", "notifications")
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
                MeSettingsHeader("More Info or Support")
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(MeCharcoal)
                ) {
                    MeSettingsAction("Check Updates", "Check for the latest FLIXORA version") {
                        Toast.makeText(context, "You're using the installed version. Update check will connect to releases.", Toast.LENGTH_LONG).show()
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
}

@Composable
private fun MeSettingsToggle(title: String, subtitle: String, key: String, default: Boolean = false) {
    val context = LocalContext.current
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
            onCheckedChange = { checked = it; MePreferences.set(context, key, it) },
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
